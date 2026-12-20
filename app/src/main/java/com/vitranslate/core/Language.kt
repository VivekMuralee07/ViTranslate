package com.vitranslate.core

import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale

/**
 * A language the app can listen to, translate and speak.
 *
 * English, Hindi and Taiwan Mandarin. Kannada and Tamil come in Phase 2 once the
 * Phase 0 benchmarks have picked a recogniser for each; adding one is a new entry
 * here plus an entry in [com.vitranslate.models.ModelCatalog].
 */
enum class Language(
    /** BCP-47 tag; the stored identifier. */
    val code: String,
    /** Language code the recognisers (Whisper, SenseVoice) expect. */
    val asrCode: String,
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
    /** Shown on an empty half, in this language. */
    val emptyHint: String,
    /** Show and speak Traditional characters; recognisers and ML Kit produce Simplified. */
    val traditionalChinese: Boolean = false,
) {
    ENGLISH(
        code = "en",
        asrCode = "en",
        englishName = "English",
        nativeName = "English",
        mlKitCode = TranslateLanguage.ENGLISH,
        ttsLocale = Locale.US,
        translatingNotice = "This conversation is being translated on this phone",
        tapToSpeak = "Tap to speak",
        listening = "Listening…",
        emptyHint = "Tap the microphone and speak English",
    ),
    HINDI(
        code = "hi",
        asrCode = "hi",
        englishName = "Hindi",
        nativeName = "हिन्दी",
        mlKitCode = TranslateLanguage.HINDI,
        ttsLocale = Locale.forLanguageTag("hi-IN"),
        translatingNotice = "इस बातचीत का अनुवाद इस फ़ोन पर हो रहा है",
        tapToSpeak = "बोलने के लिए दबाएँ",
        listening = "सुन रहा है…",
        emptyHint = "माइक दबाएँ और हिन्दी में बोलें",
    ),
    MANDARIN_TAIWAN(
        code = "zh-TW",
        asrCode = "zh",
        englishName = "Mandarin (Taiwan)",
        nativeName = "中文（台灣）",
        mlKitCode = TranslateLanguage.CHINESE,
        ttsLocale = Locale.TAIWAN,
        translatingNotice = "這段對話正在這支手機上翻譯",
        tapToSpeak = "按一下說話",
        listening = "正在聆聽…",
        emptyHint = "按下麥克風，用中文說話",
        traditionalChinese = true,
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
