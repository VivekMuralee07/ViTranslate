package com.vitranslate.translate

import com.vitranslate.core.Language
import java.text.BreakIterator
import java.util.Locale

/**
 * Splits text into sentences so ML Kit translates them one at a time. Its on-device models
 * are trained on single sentences and tend to drop or merge parts of long, multi-sentence input.
 */
object Sentences {
    fun split(text: String, language: Language): List<String> = split(text, language.ttsLocale)

    fun split(text: String, locale: Locale): List<String> {
        // Java's break iterator doesn't know the Urdu and Hindi full stops ("۔", "।") or "؟".
        val out = mutableListOf<String>()
        for (piece in text.split(indicEnd)) {
            val it = BreakIterator.getSentenceInstance(locale)
            it.setText(piece)
            var start = it.first()
            var end = it.next()
            while (end != BreakIterator.DONE) {
                piece.substring(start, end).trim().takeIf { s -> s.isNotEmpty() }?.let(out::add)
                start = end
                end = it.next()
            }
        }
        return out.ifEmpty { listOf(text.trim()) }
    }

    private val indicEnd = Regex("(?<=[۔।؟])\\s*")

    /** Chinese and Japanese sentences run on without spaces; the others take one. */
    fun joinsWithoutSpaces(language: Language) = language.asrCode == "zh" || language.asrCode == "ja"

    fun join(sentences: List<String>, language: Language): String = join(sentences, joinsWithoutSpaces(language))

    fun join(sentences: List<String>, noSpaces: Boolean): String = sentences.joinToString(if (noSpaces) "" else " ")
}
