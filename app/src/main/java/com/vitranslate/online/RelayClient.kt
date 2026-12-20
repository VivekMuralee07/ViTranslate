package com.vitranslate.online

import com.vitranslate.core.Language
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** What the relay sends back during a turn. See relay/README.md for the protocol. */
sealed interface RelayEvent {
    /** Recognised speech; append in order. */
    data class Source(val text: String) : RelayEvent
    /** Translated text; append in order. */
    data class Translation(val text: String) : RelayEvent
    /** Translated speech: 16-bit PCM, 24 kHz mono. */
    class Audio(val pcm16: ByteArray) : RelayEvent
    data object Done : RelayEvent
    data class Failed(val message: String) : RelayEvent

    companion object {
        const val AUDIO_SAMPLE_RATE = 24_000

        /** Parses one text frame; null for frames the phone ignores, such as "ready". */
        fun parse(text: String): RelayEvent? {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return Failed("Bad reply from the relay")
            return when (json.optString("type")) {
                "source" -> Source(json.optString("text"))
                "translation" -> Translation(json.optString("text"))
                "done" -> Done
                "error" -> Failed(json.optString("message", "The relay reported an error"))
                else -> null
            }
        }
    }
}

/** Which online service a turn goes to. */
object OnlineRoute {
    fun providerFor(source: Language, target: Language, codeMixHindi: Boolean): String =
        if (codeMixHindi && source == Language.HINDI && target == Language.ENGLISH) "sarvam" else "gemini"

    /** Accepts "relay.example.com", "https://…" or "wss://…", with or without the path. */
    fun endpoint(relayUrl: String): String {
        var url = relayUrl.trim().trimEnd('/')
        url = when {
            url.startsWith("https://") -> "wss://" + url.removePrefix("https://")
            url.startsWith("http://") -> "ws://" + url.removePrefix("http://")
            url.startsWith("wss://") || url.startsWith("ws://") -> url
            else -> "wss://$url"
        }
        return if (url.endsWith("/v1/translate")) url else "$url/v1/translate"
    }
}

/** One translated turn over the relay. Audio can be sent before the connection opens; it is queued. */
class RelayTurn internal constructor(private val socket: WebSocket, private val channel: Channel<RelayEvent>) {
    val events: Flow<RelayEvent> = channel.receiveAsFlow()

    /** 16-bit little-endian PCM, 16 kHz mono. */
    fun send(pcm16: ByteArray) {
        socket.send(pcm16.toByteString())
    }

    /** The speaker has finished; the relay replies with the rest of the translation, then Done. */
    fun end() {
        socket.send("""{"type":"end"}""")
    }

    fun cancel() {
        socket.send("""{"type":"cancel"}""")
        socket.close(1000, null)
        channel.close()
    }
}

/** Reads the "ready" frame: the services the relay offers. */
internal fun parseReady(text: String): List<String>? = runCatching {
    val json = JSONObject(text)
    if (json.optString("type") != "ready") return null
    val arr = json.optJSONArray("providers") ?: return emptyList()
    List(arr.length()) { arr.getString(it) }
}.getOrNull()

class RelayClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build(),
) {
    /** Connects with the token and reports what the relay offers, as a line for Settings. */
    suspend fun check(relayUrl: String, token: String): String {
        val answer = withTimeoutOrNull(CHECK_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val request = runCatching {
                    Request.Builder().url(OnlineRoute.endpoint(relayUrl)).header("Authorization", "Bearer $token").build()
                }.getOrElse {
                    cont.resume("That address is not valid")
                    return@suspendCancellableCoroutine
                }
                val socket = http.newWebSocket(request, object : WebSocketListener() {
                    override fun onMessage(webSocket: WebSocket, text: String) {
                        val providers = parseReady(text) ?: return
                        webSocket.close(1000, null)
                        val names = providers.joinToString { if (it == "gemini") "Gemini" else it.replaceFirstChar(Char::uppercase) }
                        if (cont.isActive) cont.resume(if (providers.isEmpty()) "Connected, but no services are set up" else "Connected: $names")
                    }
                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        val why = when (response?.code) {
                            401 -> "The relay refused the token"
                            404 -> "No relay at that address"
                            null -> "Could not reach the relay"
                            else -> "Relay error ${response.code}"
                        }
                        if (cont.isActive) cont.resume(why)
                    }
                })
                cont.invokeOnCancellation { socket.cancel() }
            }
        }
        return answer ?: "No answer yet. A sleeping free relay can take a minute to wake; try again."
    }

    fun startTurn(relayUrl: String, token: String, source: Language, target: Language, provider: String): RelayTurn {
        val channel = Channel<RelayEvent>(Channel.UNLIMITED)
        val finished = AtomicBoolean(false)
        fun finish(event: RelayEvent, socket: WebSocket) {
            if (finished.compareAndSet(false, true)) {
                channel.trySend(event)
                channel.close()
                socket.close(1000, null)
            }
        }

        val request = Request.Builder()
            .url(OnlineRoute.endpoint(relayUrl))
            .header("Authorization", "Bearer $token")
            .build()
        val socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                when (val event = RelayEvent.parse(text)) {
                    null -> Unit
                    RelayEvent.Done, is RelayEvent.Failed -> finish(event, webSocket)
                    else -> channel.trySend(event)
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                channel.trySend(RelayEvent.Audio(bytes.toByteArray()))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                val why = when (response?.code) {
                    401 -> "The relay refused the token"
                    404 -> "No relay at that address"
                    503 -> "The relay is busy"
                    null -> "Could not reach the relay"
                    else -> "Relay error ${response.code}"
                }
                finish(RelayEvent.Failed(why), webSocket)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                finish(RelayEvent.Failed("The relay closed the connection"), webSocket)
            }
        })
        val start = JSONObject()
            .put("type", "start")
            .put("source", source.code)
            .put("target", target.code)
            .put("provider", provider)
        socket.send(start.toString())
        return RelayTurn(socket, channel)
    }

    private companion object {
        const val CHECK_TIMEOUT_MS = 20_000L
    }
}
