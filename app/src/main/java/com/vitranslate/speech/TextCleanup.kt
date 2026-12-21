package com.vitranslate.speech

/** Tidies recogniser output for captions and translation. */
object TextCleanup {
    private val spaces = Regex("\\s+")
    private val whisperNoise = Regex("^[\\[(].*[\\])]$") // "[Music]", "(silence)"

    fun clean(raw: String): String {
        var text = collapseRepeats(raw.replace(spaces, " ").trim())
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

    /**
     * Whisper sometimes gets stuck repeating a word or phrase ("koi koi koi koi…") until it
     * runs out of tokens. Keeps one copy of any run of 1 to 4 words repeated 3 or more times.
     */
    fun collapseRepeats(text: String): String {
        var words = text.split(' ')
        for (n in 1..4) {
            val out = ArrayList<String>(words.size)
            var i = 0
            while (i < words.size) {
                if (i + n <= words.size) {
                    val gram = words.subList(i, i + n).map(::bare)
                    var reps = 1
                    while (i + (reps + 1) * n <= words.size &&
                        words.subList(i + reps * n, i + (reps + 1) * n).map(::bare) == gram
                    ) reps++
                    if (reps >= 3 && gram.any { it.isNotEmpty() }) {
                        out.addAll(words.subList(i, i + n))
                        i += reps * n
                        // The loop usually ends mid-word where the token limit hit ("koid koid ko").
                        val next = words.getOrNull(i)?.let(::bare)
                        if (next != null && next.isNotEmpty() && i == words.size - 1 && gram.first().startsWith(next)) i++
                        continue
                    }
                }
                out.add(words[i])
                i++
            }
            words = out
        }
        return words.joinToString(" ").trimEnd(',', '،', ' ')
    }

    private fun bare(word: String) = word.trim { !it.isLetterOrDigit() }.lowercase()
}
