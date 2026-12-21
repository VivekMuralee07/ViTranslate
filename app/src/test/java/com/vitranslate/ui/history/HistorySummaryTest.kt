package com.vitranslate.ui.history

import com.vitranslate.data.ConversationSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistorySummaryTest {
    private val start = 1_000_000L

    @Test fun shortConversation() {
        val c = ConversationSummary(1, start, "en", "hi", 1, "Hi", start + 20_000)
        assertEquals("under a minute · 1 line", summaryMeta(c))
    }

    @Test fun longerConversation() {
        val c = ConversationSummary(1, start, "en", "hi", 12, "Hi", start + 7 * 60_000 + 5_000)
        assertEquals("7 min · 12 lines", summaryMeta(c))
    }

    @Test fun noLinesYet() {
        val c = ConversationSummary(1, start, "en", "hi", 0, null, null)
        assertEquals("under a minute · 0 lines", summaryMeta(c))
    }

    @Test fun matchesEnglishOrNativeLanguageName() {
        val c = ConversationSummary(1, start, "en", "zh-TW", 3, "Hi")
        assertTrue(matchesLanguage(c, "mandarin"))
        assertTrue(matchesLanguage(c, "english"))
        assertFalse(matchesLanguage(c, "hindi"))
        assertTrue(matchesLanguage(ConversationSummary(2, start, "en", "hi", 3, "Hi"), "हिन्दी".take(3)))
    }
}
