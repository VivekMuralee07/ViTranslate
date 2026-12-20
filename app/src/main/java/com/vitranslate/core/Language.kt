package com.vitranslate.core

import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale

/**
 * A language the app can listen to, translate and speak.
 *
 * Phase 1 ships English and Hindi. Mandarin, Kannada and Tamil come in Phase 2 once
 * the Phase 0 benchmarks have picked a recogniser for each; adding one is a new entry
 * here plus an entry in [com.vitranslate.models.ModelCatalog].
 */
enum class Language(
    /** BCP-47 tag, also used as the Whisper language code. */
    val code: String,
    /** English name, for settings and history. */
    val englishName: String,
    /** The language's own name, shown to the person who speaks it. */
    val nativeName: String,
    val mlKitCode: String,
    val ttsLocale: Locale,
    /** Shown on the half of the split screen that faces this person. */
    val translatingNotice: String,
    val tapToSpeak: String,
    val listening: String,
) {
    ENGLISH(
        code = "en",
        englishName = "English",
        nativeName = "English",
        mlKitCode = TranslateLanguage.ENGLISH,
        ttsLocale = Locale.US,
        translatingNotice = "This conversation is being translated on this phone",
        tapToSpeak = "Tap to speak",
        listening = "Listening…",
    ),
    HINDI(
        code = "hi",
        englishName = "Hindi",
        nativeName = "हिन्दी",
        mlKitCode = TranslateLanguage.HINDI,
        ttsLocale = Locale.forLanguageTag("hi-IN"),
        translatingNotice = "इस बातचीत का अनुवाद इस फ़ोन पर हो रहा है",
        tapToSpeak = "बोलने के लिए दबाएँ",
        listening = "सुन रहा है…",
    );

    companion object {
        fun fromCode(code: String): Language = entries.firstOrNull { it.code == code } ?: ENGLISH
    }
}

/** Which half of the split screen a turn belongs to. [NEAR] is the phone owner, at the bottom. */
enum class Side { NEAR, FAR }

data class LanguagePair(val near: Language, val far: Language) {
    fun languageOf(side: Side) = if (side == Side.NEAR) near else far
    fun otherSide(side: Side) = if (side == Side.NEAR) Side.FAR else Side.NEAR
    fun swapped() = LanguagePair(near = far, far = near)
}
