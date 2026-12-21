package com.vitranslate.core

import com.vitranslate.models.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageTest {
    @Test
    fun everyLanguageIsComplete() {
        val all = Language.entries
        assertEquals(11, all.size)
        assertEquals(all.size, all.map { it.code }.toSet().size)
        assertEquals(all.size, all.map { it.mlKitCode }.toSet().size)
        all.forEach { lang ->
            assertEquals(lang.name, lang, Language.fromCode(lang.code))
            assertEquals(lang.name, 8, lang.starterPhrases.size)
            listOf(lang.translatingNotice, lang.tapToSpeak, lang.listening, lang.emptyHint, lang.onlineNotice)
                .forEach { assertTrue(lang.name, it.isNotBlank()) }
        }
    }

    @Test
    fun everyLanguageHasARecogniserOnEveryTier() {
        Language.entries.forEach { lang ->
            DeviceTier.entries.forEach { tier ->
                val spec = ModelCatalog.defaultRecogniser(lang, tier)
                assertTrue("$lang on $tier", lang in spec.languages)
            }
            assertTrue(lang.name, ModelCatalog.recognisersFor(lang).isNotEmpty())
        }
    }

    @Test
    fun senseVoiceCoversJapaneseAndKorean() {
        assertEquals(ModelCatalog.senseVoice, ModelCatalog.defaultRecogniser(Language.JAPANESE))
        assertEquals(ModelCatalog.senseVoice, ModelCatalog.defaultRecogniser(Language.KOREAN))
        assertEquals(ModelCatalog.whisperSmall, ModelCatalog.defaultRecogniser(Language.ARABIC, DeviceTier.HIGH))
    }

    @Test
    fun pickingALanguageForOneSide() {
        val pair = LanguagePair(Language.ENGLISH, Language.HINDI)
        assertEquals(LanguagePair(Language.ENGLISH, Language.THAI), pair.with(Side.FAR, Language.THAI))
        assertEquals(LanguagePair(Language.FRENCH, Language.HINDI), pair.with(Side.NEAR, Language.FRENCH))
        assertEquals(pair.swapped(), pair.with(Side.NEAR, Language.HINDI))
        assertEquals(pair, pair.with(Side.FAR, Language.HINDI))
    }
}
