package com.vitranslate.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamingRecognizerTest {
    @Test fun dropsVoskUnknownWordMarkers() {
        assertEquals("मुझे स्टेशन जाना है", StreamingRecognizer.clean("मुझे [unk] स्टेशन जाना है"))
        // Two markers run together, as Vosk printed them for a clip it could not read.
        assertEquals("", StreamingRecognizer.clean("unk][unk]"))
        assertEquals("hello how are you", StreamingRecognizer.clean("hello how are you"))
    }
}
