package com.vitranslate.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class TextCleanupTest {
    @Test fun allCapsBecomesSentenceCase() {
        assertEquals("Where is the station I'm lost", TextCleanup.clean(" WHERE IS THE  STATION I'M LOST "))
    }

    @Test fun mixedCaseAndDevanagariAreKept() {
        assertEquals("Hello, how are you?", TextCleanup.clean("Hello, how are you?"))
        assertEquals("स्टेशन कहाँ है", TextCleanup.clean("  स्टेशन   कहाँ है "))
    }

    @Test fun whisperNoiseTagsAreDropped() {
        assertEquals("", TextCleanup.clean("[Music]"))
        assertEquals("", TextCleanup.clean("(silence)"))
    }
}
