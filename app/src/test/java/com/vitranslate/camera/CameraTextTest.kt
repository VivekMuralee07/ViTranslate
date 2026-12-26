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

    @Test fun detectsByDefaultReadingTheOtherPersonsScriptIntoYours() {
        val s = initial(Language.ENGLISH, Language.MANDARIN_TAIWAN)
        assertTrue(s.auto)
        assertEquals(Language.MANDARIN_TAIWAN, s.from)
        assertEquals(Language.ENGLISH, s.to)
        assertEquals(OcrScript.CHINESE, s.script)
    }

    @Test fun anUnreadableTripLanguageStillReadsLatinInAutoMode() {
        val s = initial(Language.HINDI, Language.THAI)
        assertEquals(OcrScript.LATIN, s.script)
        assertFalse(s.needsOnline)
        assertTrue(s.copy(auto = false).needsOnline)
        assertNull(s.copy(auto = false).script)
    }
}

class SameViewTest {
    @Test fun theSameSignReadSlightlyDifferentlyCountsAsTheSameView() {
        val a = com.vitranslate.ui.camera.CameraTranslateViewModel.grams("前座請繫安全帶 Fasten seat belt")
        val b = com.vitranslate.ui.camera.CameraTranslateViewModel.grams("前座請繫安全 Fasten seat bel")
        val c = com.vitranslate.ui.camera.CameraTranslateViewModel.grams("溪線候車區 Waiting zone")
        assertTrue(com.vitranslate.ui.camera.CameraTranslateViewModel.similarity(a, b) > 0.35f)
        assertTrue(com.vitranslate.ui.camera.CameraTranslateViewModel.similarity(a, c) < 0.35f)
    }
}
