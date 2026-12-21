package com.vitranslate.translate

import com.vitranslate.core.Language
import java.text.BreakIterator

/**
 * Splits text into sentences so ML Kit translates them one at a time. Its on-device models
 * are trained on single sentences and tend to drop or merge parts of long, multi-sentence input.
 */
object Sentences {
    fun split(text: String, language: Language): List<String> {
        val it = BreakIterator.getSentenceInstance(language.ttsLocale)
        it.setText(text)
        val out = mutableListOf<String>()
        var start = it.first()
        var end = it.next()
        while (end != BreakIterator.DONE) {
            text.substring(start, end).trim().takeIf { s -> s.isNotEmpty() }?.let(out::add)
            start = end
            end = it.next()
        }
        return out.ifEmpty { listOf(text.trim()) }
    }

    /** Chinese and Japanese sentences run on without spaces; the others take one. */
    fun join(sentences: List<String>, language: Language): String =
        sentences.joinToString(if (language.asrCode == "zh" || language.asrCode == "ja") "" else " ")
}
