package com.vitranslate.camera

import com.vitranslate.core.Language

/** Telling the language of a sign from its writing, before asking ML Kit's language identifier. */
object ScriptGuess {
    /**
     * The language [text] must be in, judging by its script alone; null for Latin script, which
     * needs the identifier. Han characters without kana are Chinese unless the trip is to Japan.
     */
    fun fromScript(text: String, hint: Language): Language? {
        var han = 0; var kana = 0; var hangul = 0; var deva = 0; var arabic = 0; var thai = 0; var latin = 0
        text.forEach { ch ->
            when (Character.UnicodeScript.of(ch.code)) {
                Character.UnicodeScript.HAN -> han++
                Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA -> kana++
                Character.UnicodeScript.HANGUL -> hangul++
                Character.UnicodeScript.DEVANAGARI -> deva++
                Character.UnicodeScript.ARABIC -> arabic++
                Character.UnicodeScript.THAI -> thai++
                Character.UnicodeScript.LATIN -> latin++
                else -> Unit
            }
        }
        val scores = listOf(
            "kana" to kana, "hangul" to hangul, "deva" to deva, "arabic" to arabic, "thai" to thai, "han" to han,
        )
        val (best, count) = scores.maxBy { it.second }
        // A Latin brand name in a Chinese sign stays Chinese; a stray character in English stays English.
        if (count == 0 || (best != "han" && count * 3 < latin) || (best == "han" && count * 4 < latin)) return null
        return when (best) {
            "kana" -> Language.JAPANESE
            "hangul" -> Language.KOREAN
            "deva" -> Language.HINDI
            "arabic" -> Language.ARABIC
            "thai" -> Language.THAI
            else -> if (kana > 0 || hint == Language.JAPANESE) Language.JAPANESE else Language.MANDARIN_TAIWAN
        }
    }

    /** ML Kit's language identifier answers with a BCP-47 code; the languages the app translates. */
    fun fromIdentifier(code: String): Language? = when (code.substringBefore('-').lowercase()) {
        "en" -> Language.ENGLISH
        "es" -> Language.SPANISH
        "fr" -> Language.FRENCH
        "de" -> Language.GERMAN
        "it" -> Language.ITALIAN
        "hi" -> Language.HINDI
        "zh" -> Language.MANDARIN_TAIWAN
        "ja" -> Language.JAPANESE
        "ko" -> Language.KOREAN
        "ar" -> Language.ARABIC
        "th" -> Language.THAI
        else -> null
    }

    /**
     * Short Latin text ("Menu", "Open") is too short to identify; it is taken as the trip's
     * language if that is written in Latin script, else as English.
     */
    fun latinFallback(hint: Language): Language =
        if (CameraText.scriptFor(hint) == OcrScript.LATIN) hint else Language.ENGLISH
}
