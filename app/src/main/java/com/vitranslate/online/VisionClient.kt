package com.vitranslate.online

import com.vitranslate.core.Language
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit

/** A block Gemini read from a photo: box is [ymin, xmin, ymax, xmax], 0 to 1000 across the picture. */
data class VisionBlock(val text: String, val translation: String, val language: String, val box: List<Int>)

class VisionException(message: String) : IOException(message)

/**
 * The camera page's online mode: one photo, or one piece of text to explain, sent to the relay
 * only when the owner taps for it. See relay/README.md for the protocol.
 */
class VisionClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(85, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun readImage(relayUrl: String, token: String, jpeg: ByteArray, source: Language?, target: Language): List<VisionBlock> {
        val body = JSONObject()
            .put("image", Base64.getEncoder().encodeToString(jpeg))
            .put("mimeType", "image/jpeg")
            .put("source", source?.code ?: "auto")
            .put("target", target.code)
        return parseBlocks(post(relayUrl, token, "image", body))
    }

    /** The pieces of one picture, translated together so each has the others as context. */
    /** Null for a piece the relay couldn't translate this time (the caller keeps its own translation). */
    suspend fun translateTexts(relayUrl: String, token: String, texts: List<String>, source: Language?, target: Language): List<String?> {
        val body = JSONObject()
            .put("texts", org.json.JSONArray(texts))
            .put("source", source?.code ?: "auto")
            .put("target", target.code)
        val out = JSONObject(post(relayUrl, token, "texts", body)).optJSONArray("translations")
            ?: throw VisionException("No translations came back")
        if (out.length() != texts.size) throw VisionException("The relay sent the wrong number of translations")
        return (0 until out.length()).map { i -> if (out.isNull(i)) null else out.optString(i).ifBlank { null } }
    }

    suspend fun explain(relayUrl: String, token: String, text: String, source: Language?, target: Language): String {
        val body = JSONObject().put("text", text).put("source", source?.code ?: "auto").put("target", target.code)
        return JSONObject(post(relayUrl, token, "explain", body)).optString("explanation").ifBlank {
            throw VisionException("No explanation came back")
        }
    }

    private suspend fun post(relayUrl: String, token: String, path: String, body: JSONObject): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(endpoint(relayUrl, path))
            .header("Authorization", "Bearer $token")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        try {
            http.newCall(request).execute().use { res ->
                val text = res.body.string()
                if (res.isSuccessful) return@withContext text
                val why = when (res.code) {
                    401 -> "The relay refused the token"
                    404 -> "This relay is too old for photos. Redeploy it from the latest code."
                    413 -> "The picture is too large"
                    503 -> runCatching { JSONObject(text).optString("error") }.getOrNull()?.ifBlank { null } ?: "The relay is busy"
                    else -> runCatching { JSONObject(text).optString("error") }.getOrNull()?.ifBlank { null } ?: "Relay error ${res.code}"
                }
                throw VisionException(why)
            }
        } catch (e: VisionException) {
            throw e
        } catch (e: java.io.InterruptedIOException) {
            // Connecting timed out: the relay is asleep or unreachable. Otherwise the answer was too slow.
            if (e.message.orEmpty().contains("connect", ignoreCase = true)) {
                throw VisionException("Could not reach the relay. A sleeping free relay can take a minute to wake; try again.")
            }
            throw VisionException("The online service took too long to answer; try again.")
        } catch (e: IOException) {
            throw VisionException("Could not reach the relay. A sleeping free relay can take a minute to wake; try again.")
        }
    }

    companion object {
        /** The relay's https address from the address saved in Settings (wss://, https:// or bare). */
        fun endpoint(relayUrl: String, path: String): String {
            var url = relayUrl.trim().trimEnd('/').removeSuffix("/v1/translate")
            url = when {
                url.startsWith("wss://") -> "https://" + url.removePrefix("wss://")
                url.startsWith("ws://") -> "http://" + url.removePrefix("ws://")
                url.startsWith("https://") || url.startsWith("http://") -> url
                else -> "https://$url"
            }
            return "$url/v1/$path"
        }

        fun parseBlocks(text: String): List<VisionBlock> {
            val arr = JSONObject(text).optJSONArray("blocks") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val b = arr.optJSONObject(i) ?: return@mapNotNull null
                val box = b.optJSONArray("box") ?: return@mapNotNull null
                if (box.length() != 4) return@mapNotNull null
                VisionBlock(b.optString("text"), b.optString("translation"), b.optString("language"), List(4) { box.optInt(it) })
            }.filter { it.text.isNotBlank() }
        }
    }
}
