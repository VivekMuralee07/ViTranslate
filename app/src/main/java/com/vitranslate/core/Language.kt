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
    /** Shown on both halves while online mode is on, so each person knows their speech leaves the phone. */
    val onlineNotice: String,
    /** Phrase cards offered before the owner has saved any, in this language. */
    val starterPhrases: List<String>,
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
        onlineNotice = "Online: speech is sent over the internet to be translated",
        starterPhrases = listOf(
            "Hello, I don't speak your language. Can we use this phone to talk?",
            "Where is the toilet?",
            "How much does this cost?",
            "Please write the address here.",
            "I am vegetarian. No meat or fish, please.",
            "Please take me to this address.",
            "Can you help me? I am lost.",
            "Thank you very much.",
        ),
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
        onlineNotice = "ऑनलाइन: अनुवाद के लिए आवाज़ इंटरनेट पर भेजी जा रही है",
        starterPhrases = listOf(
            "नमस्ते, मुझे आपकी भाषा नहीं आती। क्या हम इस फ़ोन से बात कर सकते हैं?",
            "शौचालय कहाँ है?",
            "इसकी कीमत कितनी है?",
            "कृपया पता यहाँ लिख दीजिए।",
            "मैं शाकाहारी हूँ। मांस या मछली नहीं, कृपया।",
            "कृपया मुझे इस पते पर ले चलिए।",
            "क्या आप मेरी मदद कर सकते हैं? मैं रास्ता भूल गया हूँ।",
            "बहुत-बहुत धन्यवाद।",
        ),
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
        onlineNotice = "線上模式：語音會透過網路傳送翻譯",
        starterPhrases = listOf(
            "你好，我不會說你的語言。我們可以用這支手機交談嗎？",
            "請問廁所在哪裡？",
            "這個多少錢？",
            "請把地址寫在這裡。",
            "我吃素，請不要放肉或魚。",
            "請載我到這個地址。",
            "可以幫我一下嗎？我迷路了。",
            "非常感謝。",
        ),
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
