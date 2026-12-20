package com.vitranslate.online

import com.vitranslate.core.Language
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Talks to a real relay. Skipped unless RELAY_E2E_URL and RELAY_E2E_TOKEN are set, e.g.
 * against `RELAY_MOCK=1 npm start` in relay/.
 */
class RelayEndToEndTest {
    private val url = System.getenv("RELAY_E2E_URL")
    private val token = System.getenv("RELAY_E2E_TOKEN")
    private val provider = System.getenv("RELAY_E2E_PROVIDER") ?: "mock"

    @Test fun oneSecondTurnThroughTheRelay() = runBlocking {
        assumeTrue(url != null && token != null)
        val client = RelayClient()
        assertTrue(client.check(url!!, token!!).startsWith("Connected"))
        val turn = client.startTurn(url, token, Language.HINDI, Language.ENGLISH, provider)
        repeat(10) { turn.send(ByteArray(3200)) } // 1 s of silence in 100 ms chunks
        turn.end()
        val events = withTimeout(30_000) { turn.events.toList() }
        println("relay events: ${events.map { it::class.simpleName }}")
        assertEquals(RelayEvent.Done, events.last())
        if (provider == "mock") {
            assertEquals(RelayEvent.Source("[hi] 1.0 s of speech"), events[0])
            assertEquals(RelayEvent.Translation("[en] translation of 1.0 s of speech"), events[1])
            assertTrue(events[2] is RelayEvent.Audio)
        }
    }
}
