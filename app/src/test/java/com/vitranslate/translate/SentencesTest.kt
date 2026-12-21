package com.vitranslate.translate

import com.vitranslate.core.Language
import org.junit.Assert.assertEquals
import org.junit.Test

class SentencesTest {
    @Test
    fun splitsIntoSentences() {
        assertEquals(
            listOf("Where is the station?", "I need a ticket to Delhi.", "How much is it?"),
            Sentences.split("Where is the station? I need a ticket to Delhi. How much is it?", Language.ENGLISH),
        )
        assertEquals(listOf("Hello there"), Sentences.split("Hello there", Language.ENGLISH))
    }

    @Test
    fun joinsWithoutSpacesForChineseAndJapanese() {
        assertEquals("你好。謝謝。", Sentences.join(listOf("你好。", "謝謝。"), Language.MANDARIN_TAIWAN))
        assertEquals("Hola. Gracias.", Sentences.join(listOf("Hola.", "Gracias."), Language.SPANISH))
    }
}
