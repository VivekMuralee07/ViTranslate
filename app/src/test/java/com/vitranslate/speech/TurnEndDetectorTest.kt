package com.vitranslate.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TurnEndDetectorTest {
    private fun run(d: TurnEndDetector, pattern: String, chunkMs: Int = 100): TurnEnd? {
        for (c in pattern) d.update(c == 'S', chunkMs)?.let { return it }
        return null
    }

    @Test fun endsAfterConfiguredSilenceFollowingSpeech() {
        val d = TurnEndDetector(endSilenceMs = 500, maxTurnMs = 15_000)
        assertNull(run(d, "SSSS...."))
        assertEquals(TurnEnd.SILENCE_AFTER_SPEECH, d.update(false, 100))
        assertEquals(400, d.lastSpeechEndMs)
    }

    @Test fun shortPauseInsideSpeechDoesNotEndTurn() {
        val d = TurnEndDetector(endSilenceMs = 500, maxTurnMs = 15_000)
        assertNull(run(d, "SSS....SSS....SS"))
    }

    @Test fun leadingSilenceIsNotAnEnd() {
        val d = TurnEndDetector(endSilenceMs = 500, maxTurnMs = 15_000)
        assertNull(run(d, "..........SS"))
    }

    @Test fun noSpeechTimesOut() {
        val d = TurnEndDetector(endSilenceMs = 500, maxTurnMs = 15_000, noSpeechTimeoutMs = 3_000)
        assertEquals(TurnEnd.NO_SPEECH, run(d, ".".repeat(40)))
        assertEquals(3_000, d.elapsedMs)
    }

    @Test fun longSpeechIsCutAtMaximum() {
        val d = TurnEndDetector(endSilenceMs = 500, maxTurnMs = 2_000)
        assertEquals(TurnEnd.MAX_LENGTH, run(d, "S".repeat(30)))
        assertEquals(2_000, d.elapsedMs)
    }
}
