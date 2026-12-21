package com.vitranslate.pipeline

import com.vitranslate.core.Language
import com.vitranslate.models.ModelCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlowRecognitionAdvisorTest {
    @Test fun suggestsASmallerModelAfterThreeSlowTurnsOnce() {
        val a = SlowRecognitionAdvisor()
        val base = ModelCatalog.whisperBase
        assertNull(a.record(Language.HINDI, 3000, base))
        assertNull(a.record(Language.HINDI, 2000, base)) // one quick turn resets the run
        assertNull(a.record(Language.HINDI, 3000, base))
        assertNull(a.record(Language.HINDI, 3100, base))
        assertEquals(
            "Hindi recognition is slow on this phone. Try Whisper Tiny in Settings.",
            a.record(Language.HINDI, 3200, base),
        )
        assertNull(a.record(Language.HINDI, 4000, base))
    }

    @Test fun staysQuietWhenThereIsNothingSmaller() {
        val a = SlowRecognitionAdvisor()
        repeat(5) { assertNull(a.record(Language.ENGLISH, 5000, ModelCatalog.zipformerEn)) }
    }
}
