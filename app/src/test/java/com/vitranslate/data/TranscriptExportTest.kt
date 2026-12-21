package com.vitranslate.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class TranscriptExportTest {
    @Test fun exportsBothLanguagesPerLine() {
        val utc = TimeZone.getTimeZone("UTC")
        val conversation = ConversationEntity(id = 1, startedAt = 0, nearLanguage = "en", farLanguage = "hi")
        val lines = listOf(
            UtteranceEntity(1, 1, 5_000, "NEAR", "en", "hi", "Where is the station?", "स्टेशन कहाँ है?", 300, 120),
            UtteranceEntity(2, 1, 9_000, "FAR", "hi", "en", "सीधे जाइए", "Go straight", null, null),
        )
        val expected = """
            ViTranslate conversation, 1970-01-01 00:00
            English (me) and Hindi

            [00:00:05] Me
              English: Where is the station?
              Hindi: स्टेशन कहाँ है?
            [00:00:09] Them
              Hindi: सीधे जाइए
              English: Go straight

        """.trimIndent()
        assertEquals(expected, TranscriptExport.toText(conversation, lines, utc))
    }

    @Test fun exportsAllConversationsAndMarksOnlineLines() {
        val utc = TimeZone.getTimeZone("UTC")
        val a = ConversationEntity(id = 1, startedAt = 0, nearLanguage = "en", farLanguage = "hi")
        val b = ConversationEntity(id = 2, startedAt = 60_000, nearLanguage = "en", farLanguage = "zh-TW")
        val text = TranscriptExport.allToText(
            listOf(
                a to listOf(UtteranceEntity(1, 1, 5_000, "NEAR", "en", "hi", "Hi", "नमस्ते", null, null, online = true)),
                b to listOf(UtteranceEntity(2, 2, 65_000, "NEAR", "en", "zh-TW", "Thanks", "謝謝", 200, 100)),
            ),
            utc,
        )
        assertTrue(text.contains("  Hindi: नमस्ते  (online)"))
        assertTrue(text.contains("  Mandarin (Taiwan): 謝謝\n"))
        assertEquals(2, Regex("ViTranslate conversation").findAll(text).count())
        assertTrue(text.contains("-".repeat(40)))
    }
}
