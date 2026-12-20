package com.vitranslate.speech

/** Tidies recogniser output for captions and translation. */
object TextCleanup {
    private val spaces = Regex("\\s+")
    private val whisperNoise = Regex("^[\\[(].*[\\])]$") // "[Music]", "(silence)"

    fun clean(raw: String): String {
        var text = raw.replace(spaces, " ").trim()
        if (whisperNoise.matches(text)) return ""
        // Zipformer English models emit ALL CAPS without punctuation; make it sentence case.
        val letters = text.filter { it.isLetter() }
        if (letters.isNotEmpty() && letters.all { it in 'A'..'Z' }) {
            text = text.lowercase()
                .replace(Regex("\\bi\\b"), "I")
                .replace(Regex("\\bi'(m|ll|ve|d)\\b")) { "I'" + it.groupValues[1] }
                .replaceFirstChar { it.uppercase() }
        }
        return text
    }
}
