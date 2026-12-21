package com.vitranslate.speech

/** The writing system most of a text's letters are in. */
enum class Script { DEVANAGARI, ARABIC, LATIN, OTHER;

    companion object {
        fun of(text: String): Script {
            var dev = 0
            var arabic = 0
            var latin = 0
            var other = 0
            for (ch in text) {
                if (!ch.isLetter()) continue
                when (ch.code) {
                    in 0x0900..0x097F -> dev++
                    in 0x0600..0x06FF, in 0x0750..0x077F, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> arabic++
                    in 0x0041..0x024F -> latin++
                    else -> other++
                }
            }
            val max = maxOf(dev, arabic, latin, other)
            return when {
                max == 0 -> OTHER
                max == dev -> DEVANAGARI
                max == arabic -> ARABIC
                max == latin -> LATIN
                else -> OTHER
            }
        }
    }
}
