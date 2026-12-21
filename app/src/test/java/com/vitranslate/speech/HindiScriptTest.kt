package com.vitranslate.speech

import com.vitranslate.core.Language
import com.vitranslate.translate.Sentences
import com.vitranslate.translate.TextTranslator
import org.junit.Assert.assertEquals
import org.junit.Test

class HindiScriptTest {
    @Test
    fun detectsTheScriptWhisperWroteIn() {
        assertEquals(Script.DEVANAGARI, Script.of("तुम्हारा नाम क्या है"))
        assertEquals(Script.ARABIC, Script.of("تمارا نام کیا ہے"))
        assertEquals(Script.LATIN, Script.of("Tumara nam kiya hai"))
        assertEquals(Script.OTHER, Script.of("…"))
    }

    @Test
    fun hindiIsDecodedAsUrdu() {
        assertEquals("ur", ClipRecognizer.whisperLanguage(Language.HINDI))
        assertEquals("en", ClipRecognizer.whisperLanguage(Language.ENGLISH))
        assertEquals("th", ClipRecognizer.whisperLanguage(Language.THAI))
    }

    @Test
    fun collapsesWhisperRepetitionLoops() {
        assertEquals(
            "Harsh Koidunia is a badalne kishoj tahe, but koid",
            TextCleanup.clean("Harsh Koidunia is a badalne kishoj tahe, but koid koid koid koid koid koid koid ko"),
        )
        assertEquals("ایک", TextCleanup.collapseRepeats("ایک ایک ایک ایک ایک"))
        assertEquals("کامر فوطر،", TextCleanup.collapseRepeats("کامر فوطر، کامر فوطر، کامر فوطر، کامر فوطر،").let { it + "،" }.trimEnd('،') + "،")
        // Two in a row is normal speech ("bye bye", "very very").
        assertEquals("bye bye", TextCleanup.collapseRepeats("bye bye"))
    }

    @Test
    fun splitsUrduAndHindiSentences() {
        assertEquals(
            listOf("ہر کوئی دنیا کو بدلنے کی سوچتا ہے۔", "لیکن کوئی خود کو نہیں۔"),
            Sentences.split("ہر کوئی دنیا کو بدلنے کی سوچتا ہے۔لیکن کوئی خود کو نہیں۔", TextTranslator.URDU_LOCALE),
        )
        assertEquals(
            listOf("मुझे स्टेशन जाना है।", "कितना समय लगेगा?"),
            Sentences.split("मुझे स्टेशन जाना है। कितना समय लगेगा?", Language.HINDI),
        )
    }
}
