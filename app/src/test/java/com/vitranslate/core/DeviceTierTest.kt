package com.vitranslate.core

import com.vitranslate.models.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceTierTest {
    private val gb = 1024L * 1024 * 1024

    @Test fun classifiesPhones() {
        assertEquals(DeviceTier.LOW, DeviceProfile.classify(3 * gb, 8, lowRamDevice = false))
        assertEquals(DeviceTier.LOW, DeviceProfile.classify(8 * gb, 4, lowRamDevice = false))
        assertEquals(DeviceTier.LOW, DeviceProfile.classify(6 * gb, 8, lowRamDevice = true))
        assertEquals(DeviceTier.MID, DeviceProfile.classify((5.6 * gb).toLong(), 8, lowRamDevice = false))
        // A phone sold as 8 GB reports about 7.4 GB.
        assertEquals(DeviceTier.HIGH, DeviceProfile.classify((7.4 * gb).toLong(), 8, lowRamDevice = false))
    }

    @Test fun picksModelsByTier() {
        assertEquals(ModelCatalog.whisperTiny, ModelCatalog.defaultRecogniser(Language.SPANISH, DeviceTier.LOW))
        assertEquals(ModelCatalog.whisperBase, ModelCatalog.defaultRecogniser(Language.SPANISH, DeviceTier.HIGH))
        assertEquals(ModelCatalog.voskHi, ModelCatalog.defaultRecogniser(Language.HINDI, DeviceTier.LOW))
        assertEquals(ModelCatalog.senseVoice, ModelCatalog.defaultRecogniser(Language.MANDARIN_TAIWAN, DeviceTier.LOW))
        // The owner's own choice wins over the tier default.
        val chosen = mapOf(Language.HINDI to ModelCatalog.whisperSmall.id)
        assertEquals(ModelCatalog.whisperSmall, ModelCatalog.recogniserFor(Language.HINDI, chosen, DeviceTier.LOW))
        assertFalse(DeviceTier.LOW.canRunKokoro)
    }

    @Test fun englishWithAHindiSpeakerGetsTheIndianEnglishModel() {
        val enHi = com.vitranslate.core.LanguagePair(Language.ENGLISH, Language.HINDI)
        val enZh = com.vitranslate.core.LanguagePair(Language.ENGLISH, Language.MANDARIN_TAIWAN)
        assertEquals(ModelCatalog.voskEnIn, ModelCatalog.recogniserFor(Language.ENGLISH, enHi, emptyMap(), DeviceTier.MID))
        assertEquals(ModelCatalog.zipformerEn, ModelCatalog.recogniserFor(Language.ENGLISH, enZh, emptyMap(), DeviceTier.MID))
        // A model the owner picked still wins.
        val chosen = mapOf(Language.ENGLISH to ModelCatalog.zipformerEn.id)
        assertEquals(ModelCatalog.zipformerEn, ModelCatalog.recogniserFor(Language.ENGLISH, enHi, chosen, DeviceTier.MID))
        assertTrue(ModelCatalog.voskEnIn in ModelCatalog.packsFor(enHi, emptyMap(), DeviceTier.MID, false))
        assertTrue(ModelCatalog.punctuationEn in ModelCatalog.packsFor(enHi, emptyMap(), DeviceTier.MID, false))
    }
}
