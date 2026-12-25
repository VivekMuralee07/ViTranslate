package com.vitranslate.camera

import com.vitranslate.core.Language

/** The ML Kit text reader a language is written in. */
enum class OcrScript { LATIN, CHINESE, DEVANAGARI, JAPANESE, KOREAN }

/** Pure helpers for camera translation, kept apart from CameraX and ML Kit so they can be tested. */
object CameraText {
    /** ML Kit has no reader for Arabic or Thai script, so those can't be the language read. */
    fun scriptFor(language: Language): OcrScript? = when (language) {
        Language.ENGLISH, Language.SPANISH, Language.FRENCH, Language.GERMAN, Language.ITALIAN -> OcrScript.LATIN
        Language.HINDI -> OcrScript.DEVANAGARI
        Language.MANDARIN_TAIWAN -> OcrScript.CHINESE
        Language.JAPANESE -> OcrScript.JAPANESE
        Language.KOREAN -> OcrScript.KOREAN
        Language.ARABIC, Language.THAI -> null
    }

    val readable: List<Language> = Language.entries.filter { scriptFor(it) != null }

    /**
     * One block of text from its lines. Chinese and Japanese join without spaces; a word split
     * by a hyphen at a line end is joined back together.
     */
    fun joinLines(lines: List<String>, language: Language): String = joinLines(lines, noSpaces(language))

    /** Chinese and Japanese are written without spaces between words. */
    fun noSpaces(language: Language) = language == Language.MANDARIN_TAIWAN || language == Language.JAPANESE

    fun joinLines(lines: List<String>, noSpaces: Boolean): String {
        val out = StringBuilder()
        lines.map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            when {
                out.isEmpty() -> out.append(line)
                out.endsWith("-") && out.length > 1 && out[out.length - 2].isLetter() && line.first().isLowerCase() ->
                    out.setLength(out.length - 1).also { out.append(line) }
                noSpaces -> out.append(line)
                else -> out.append(' ').append(line)
            }
        }
        return out.toString()
    }

    /** Worth translating: at least two letters (prices, page numbers and stray marks are not). */
    fun isWorthTranslating(text: String): Boolean = text.count { it.isLetter() } >= 2

    /**
     * The cache key for a block. The reader gets the same sign slightly differently from frame
     * to frame (case, spacing, punctuation), so those don't count.
     */
    fun key(text: String): String =
        text.lowercase().filter { it.isLetterOrDigit() || it.isWhitespace() }.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
}

/** Translations by [CameraText.key], least recently used dropped first. */
class TranslationCache(private val capacity: Int = 300) {
    private val map = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > capacity
    }

    @Synchronized operator fun get(key: String): String? = map[key]

    @Synchronized operator fun set(key: String, value: String) {
        map[key] = value
    }

    @Synchronized fun clear() = map.clear()

    @Synchronized fun size() = map.size
}
