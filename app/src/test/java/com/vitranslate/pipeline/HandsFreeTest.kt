package com.vitranslate.pipeline

import com.vitranslate.core.Language
import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Side
import com.vitranslate.models.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandsFreeTest {
    private val chunk = FloatArray(1600) { 0.1f } // 100 ms

    private fun SpeechSegmenter.feed(pattern: String): List<SpeechSegmenter.Segment> =
        pattern.mapNotNull { accept(chunk, it == 'S', 100) }

    @Test
    fun cutsAtThePauseAndKeepsPreroll() {
        val seg = SpeechSegmenter(endSilenceMs = 500, maxSpeechMs = 15_000)
        val out = seg.feed("....SSSSSSSS.....")
        assertEquals(1, out.size)
        assertEquals(800, out[0].speechMs)
        assertFalse(out[0].cut)
        // 3 chunks of pre-roll + 8 of speech + 5 of trailing silence.
        assertEquals(16 * 1600, out[0].samples.size)
        assertFalse(seg.hearing)
    }

    @Test
    fun dropsShortNoisesAndCutsLongSpeech() {
        val seg = SpeechSegmenter(endSilenceMs = 500, maxSpeechMs = 2_000)
        assertTrue(seg.feed("SS.....").isEmpty()) // 200 ms: a cough
        val long = seg.feed("S".repeat(25))
        assertEquals(1, long.size)
        assertTrue(long[0].cut)
    }

    @Test
    fun choosesTheSideByLanguage() {
        val pair = LanguagePair(Language.ENGLISH, Language.HINDI)
        assertEquals(Side.NEAR, SideChooser.choose("en", pair, Side.NEAR))
        assertEquals(Side.FAR, SideChooser.choose("hi", pair, Side.FAR))
        assertEquals(Side.FAR, SideChooser.choose("ur", pair, Side.NEAR)) // Whisper often says Urdu for Hindi
        // Neither language: assume they take turns.
        assertEquals(Side.FAR, SideChooser.choose("ru", pair, Side.NEAR))
        assertEquals(Side.NEAR, SideChooser.choose("ru", pair, Side.FAR))
        assertEquals(Side.NEAR, SideChooser.choose("ru", pair, null))
        val zh = LanguagePair(Language.ENGLISH, Language.MANDARIN_TAIWAN)
        assertEquals(Side.FAR, SideChooser.choose("zh", zh, Side.FAR))
    }

    @Test
    fun handsFreeAndPunctuationPacks() {
        val enHi = LanguagePair(Language.ENGLISH, Language.HINDI)
        val packs = ModelCatalog.packsFor(enHi, emptyMap(), com.vitranslate.core.DeviceTier.MID, handsFree = true)
        assertTrue(ModelCatalog.punctuationEn in packs)
        // Hindi and English both use Vosk, so hands-free needs Whisper Tiny to tell them apart.
        assertTrue(ModelCatalog.whisperTiny in packs)
        // A Hindi Whisper model the owner picked does that job itself: no extra download.
        val whisperHindi = mapOf(Language.HINDI to ModelCatalog.whisperBase.id)
        assertFalse(ModelCatalog.whisperTiny in ModelCatalog.packsFor(enHi, whisperHindi, com.vitranslate.core.DeviceTier.MID, true))
        val enZh = LanguagePair(Language.ENGLISH, Language.MANDARIN_TAIWAN)
        assertTrue(ModelCatalog.whisperTiny in ModelCatalog.packsFor(enZh, emptyMap(), com.vitranslate.core.DeviceTier.MID, true))
        assertFalse(ModelCatalog.whisperTiny in ModelCatalog.packsFor(enZh, emptyMap(), com.vitranslate.core.DeviceTier.MID, false))
        assertNull(ModelCatalog.punctuationFor(Language.HINDI, ModelCatalog.whisperBase))
        assertNotNull(ModelCatalog.punctuationFor(Language.ENGLISH, ModelCatalog.zipformerEn))
        assertNotNull(ModelCatalog.punctuationFor(Language.ENGLISH, ModelCatalog.voskEnIn))
    }
}
