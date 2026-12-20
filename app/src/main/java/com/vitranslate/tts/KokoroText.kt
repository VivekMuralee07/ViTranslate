package com.vitranslate.tts

/**
 * Kokoro in sherpa-onnx reads English through a pronunciation lexicon and silently skips
 * anything missing from it: digits, most names, some plurals. For a translator a dropped
 * price or street name is worse than a plainer voice, so numbers are spelled out first and
 * any line that still has an unknown word is spoken by the phone's own voice instead.
 */
object KokoroText {
    private val number = Regex("""\d[\d,]*(?:\.\d+)?""")
    private val word = Regex("""[A-Za-z]+(?:'[A-Za-z]+)*""")

    /** Spells out numbers: "250" → "two hundred fifty", "2.5" → "two point five". Long digit runs are read digit by digit. */
    fun normalize(text: String): String = number.replace(text) { m ->
        val raw = m.value.trimEnd(',')
        val trailing = m.value.substring(raw.length)
        val digitsOnly = raw.replace(",", "")
        val spoken = when {
            '.' in digitsOnly -> {
                val (whole, frac) = digitsOnly.split('.', limit = 2)
                "${integerWords(whole)} point ${frac.map { ONES[it - '0'] }.joinToString(" ")}"
            }
            // Phone numbers, PINs and the like.
            digitsOnly.length > 9 || (digitsOnly.length > 1 && digitsOnly.startsWith('0')) ->
                digitsOnly.map { ONES[it - '0'] }.joinToString(" ")
            else -> integerWords(digitsOnly)
        }
        spoken + trailing
    }

    /** Words in [text] that [isKnown] does not recognise, lower-cased. */
    fun unknownWords(text: String, isKnown: (String) -> Boolean): List<String> =
        word.findAll(text).map { it.value.lowercase() }.filterNot(isKnown).distinct().toList()

    private fun integerWords(digits: String): String {
        val n = digits.toLongOrNull() ?: return digits.map { ONES[it - '0'] }.joinToString(" ")
        if (n == 0L) return "zero"
        val parts = mutableListOf<String>()
        var rest = n
        for ((size, name) in SCALES) {
            if (rest >= size) {
                parts += "${below1000((rest / size).toInt())} $name"
                rest %= size
            }
        }
        if (rest > 0) parts += below1000(rest.toInt())
        return parts.joinToString(" ")
    }

    private fun below1000(n: Int): String {
        val parts = mutableListOf<String>()
        if (n >= 100) parts += "${ONES[n / 100]} hundred"
        val r = n % 100
        when {
            r == 0 -> Unit
            r < 20 -> parts += ONES[r]
            else -> parts += TENS[r / 10] + if (r % 10 != 0) " ${ONES[r % 10]}" else ""
        }
        return parts.joinToString(" ")
    }

    private val SCALES = listOf(1_000_000_000L to "billion", 1_000_000L to "million", 1_000L to "thousand")
    private val ONES = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val TENS = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
}
