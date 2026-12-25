package com.vitranslate.camera

import com.vitranslate.core.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraTextTest {
    @Test fun eachReadableLanguageHasAReader() {
        assertEquals(OcrScript.CHINESE, CameraText.scriptFor(Language.MANDARIN_TAIWAN))
        assertEquals(OcrScript.DEVANAGARI, CameraText.scriptFor(Language.HINDI))
        assertEquals(OcrScript.LATIN, CameraText.scriptFor(Language.GERMAN))
        assertNull(CameraText.scriptFor(Language.ARABIC))
        assertNull(CameraText.scriptFor(Language.THAI))
        assertEquals(9, CameraText.readable.size)
    }

    @Test fun joinsLines() {
        assertEquals("Please keep the door closed", CameraText.joinLines(listOf("Please keep ", "the door closed"), Language.ENGLISH))
        assertEquals("出口在左邊", CameraText.joinLines(listOf("出口", "在左邊"), Language.MANDARIN_TAIWAN))
        assertEquals("information desk", CameraText.joinLines(listOf("infor-", "mation desk"), Language.ENGLISH))
        // A hyphen before a capital is a real hyphen (a name or a list), so the space stays.
        assertEquals("Taipei- Main Station", CameraText.joinLines(listOf("Taipei-", "Main Station"), Language.ENGLISH))
        assertEquals("", CameraText.joinLines(listOf(" ", ""), Language.ENGLISH))
    }

    @Test fun skipsNumbersAndStrayMarks() {
        assertFalse(CameraText.isWorthTranslating("$ 4.50"))
        assertFalse(CameraText.isWorthTranslating("3F"))
        assertTrue(CameraText.isWorthTranslating("出口"))
        assertTrue(CameraText.isWorthTranslating("Exit"))
    }

    @Test fun keyIgnoresCaseSpacingAndPunctuation() {
        assertEquals(CameraText.key("No smoking!"), CameraText.key("NO  SMOKING"))
        assertEquals("禁止吸菸", CameraText.key("禁止吸菸。"))
    }

    @Test fun cacheDropsTheLeastRecentlyUsed() {
        val cache = TranslationCache(capacity = 2)
        cache["a"] = "A"
        cache["b"] = "B"
        cache["a"]
        cache["c"] = "C"
        assertEquals("A", cache["a"])
        assertNull(cache["b"])
        assertEquals(2, cache.size())
    }
}

class CameraDefaultsTest {
    private fun initial(near: Language, far: Language) =
        com.vitranslate.ui.camera.CameraTranslateViewModel.initialState(near, far)

    @Test fun readsTheOtherPersonsLanguageIntoYours() {
        val s = initial(Language.ENGLISH, Language.MANDARIN_TAIWAN)
        assertEquals(Language.MANDARIN_TAIWAN, s.from)
        assertEquals(Language.ENGLISH, s.to)
    }

    @Test fun unreadableScriptFallsBackToYourLanguage() {
        // ML Kit can't read Thai, so a Hindi speaker in Thailand reads Hindi into Thai by default.
        val s = initial(Language.HINDI, Language.THAI)
        assertEquals(Language.HINDI, s.from)
        assertEquals(Language.THAI, s.to)
        assertTrue(s.canRead)
    }

    @Test fun englishWithArabicStillPicksSomethingReadable() {
        val s = initial(Language.ENGLISH, Language.ARABIC)
        assertTrue(s.canRead)
        assertTrue(s.from != s.to)
    }
}
