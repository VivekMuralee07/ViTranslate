package com.vitranslate.online

import com.vitranslate.core.Language
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RelayClientTest {
    private val server = MockWebServer()

    @Before fun start() = server.start()
    @After fun stop() = server.close()

    /** A fake relay: records what the phone sends and answers "end" with a scripted reply. */
    private inner class FakeRelay : WebSocketListener() {
        val texts = mutableListOf<String>()
        var audioBytes = 0

        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send("""{"type":"ready","providers":["gemini"]}""")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            texts += text
            if (JSONObject(text).getString("type") == "end") {
                webSocket.send("""{"type":"source","text":"सीधे जाइए"}""")
                webSocket.send("""{"type":"translation","text":"Go straight"}""")
                webSocket.send(byteArrayOf(1, 2, 3, 4).toByteString())
                webSocket.send("""{"type":"translation","text":", then left."}""")
                webSocket.send("""{"type":"done"}""")
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            audioBytes += bytes.size
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }
    }

    @Test fun runsATurnAndSendsTheToken() = runBlocking {
        val relay = FakeRelay()
        server.enqueue(MockResponse.Builder().webSocketUpgrade(relay).build())
        val url = server.url("/").toString()

        val turn = RelayClient().startTurn(url, "secret-token", Language.HINDI, Language.ENGLISH, "gemini")
        turn.send(ByteArray(3200))
        turn.end()
        val events = withTimeout(5_000) { turn.events.toList() }

        val request = server.takeRequest()
        assertEquals("/v1/translate", request.url.encodedPath)
        assertEquals("Bearer secret-token", request.headers["Authorization"])
        val start = JSONObject(relay.texts.first())
        assertEquals("start", start.getString("type"))
        assertEquals("hi", start.getString("source"))
        assertEquals("en", start.getString("target"))
        assertEquals("gemini", start.getString("provider"))
        assertEquals(3200, relay.audioBytes)

        assertEquals(RelayEvent.Source("सीधे जाइए"), events[0])
        assertEquals(RelayEvent.Translation("Go straight"), events[1])
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), (events[2] as RelayEvent.Audio).pcm16)
        assertEquals(RelayEvent.Translation(", then left."), events[3])
        assertEquals(RelayEvent.Done, events.last())
    }

    @Test fun reportsARefusedToken() = runBlocking {
        server.enqueue(MockResponse.Builder().code(401).build())
        val turn = RelayClient().startTurn(server.url("/").toString(), "wrong", Language.ENGLISH, Language.HINDI, "gemini")
        val events = withTimeout(5_000) { turn.events.toList() }
        assertEquals(listOf(RelayEvent.Failed("The relay refused the token")), events)
    }

    @Test fun checkListsTheRelaysServices() = runBlocking {
        server.enqueue(MockResponse.Builder().webSocketUpgrade(FakeRelay()).build())
        assertEquals("Connected: Gemini", RelayClient().check(server.url("/").toString(), "t"))
    }

    @Test fun normalisesTheRelayAddress() {
        assertEquals("wss://r.example/v1/translate", OnlineRoute.endpoint("r.example"))
        assertEquals("wss://r.example/v1/translate", OnlineRoute.endpoint("https://r.example/"))
        assertEquals("ws://10.0.2.2:8080/v1/translate", OnlineRoute.endpoint("http://10.0.2.2:8080"))
        assertEquals("wss://r.example/v1/translate", OnlineRoute.endpoint("wss://r.example/v1/translate"))
    }

    @Test fun routesMixedHindiToSarvamOnlyWhenAsked() {
        assertEquals("sarvam", OnlineRoute.providerFor(Language.HINDI, Language.ENGLISH, codeMixHindi = true))
        assertEquals("gemini", OnlineRoute.providerFor(Language.HINDI, Language.ENGLISH, codeMixHindi = false))
        assertEquals("gemini", OnlineRoute.providerFor(Language.ENGLISH, Language.HINDI, codeMixHindi = true))
        assertEquals("gemini", OnlineRoute.providerFor(Language.HINDI, Language.MANDARIN_TAIWAN, codeMixHindi = true))
    }

    @Test fun parsesFrames() {
        assertNull(RelayEvent.parse("""{"type":"ready"}"""))
        assertEquals(RelayEvent.Failed("busy"), RelayEvent.parse("""{"type":"error","message":"busy"}"""))
        assertTrue(RelayEvent.parse("not json") is RelayEvent.Failed)
        assertEquals(listOf("gemini", "sarvam"), parseReady("""{"type":"ready","providers":["gemini","sarvam"]}"""))
    }
}
