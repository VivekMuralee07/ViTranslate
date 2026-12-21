package com.vitranslate.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class KokoroTextTest {
    @Test fun spellsOutNumbers() {
        assertEquals("It costs two hundred fifty rupees.", KokoroText.normalize("It costs 250 rupees."))
        assertEquals("one thousand two hundred, then three", KokoroText.normalize("1,200, then 3"))
        assertEquals("two point five km", KokoroText.normalize("2.5 km"))
        assertEquals("twelve million", KokoroText.normalize("12000000"))
        assertEquals("Call nine eight four zero nine five zero nine five zero", KokoroText.normalize("Call 9840950950"))
        assertEquals("Gate zero seven", KokoroText.normalize("Gate 07"))
    }

    @Test fun findsWordsTheLexiconLacks() {
        val known = setOf("i", "am", "at", "the", "station", "o", "k", "don't")
        assertEquals(listOf("vivek"), KokoroText.unknownWords("I am Vivek, at the station. O.K.? Don't", known::contains))
        assertEquals(emptyList<String>(), KokoroText.unknownWords("I am at the station", known::contains))
    }
}
