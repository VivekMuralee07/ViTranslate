package com.vitranslate.core

import com.google.mlkit.nl.translate.TranslateLanguage
import java.util.Locale

/**
 * A language the app can listen to, translate and speak.
 *
 * English, Hindi, Taiwan Mandarin, Japanese, Korean, Spanish, French, German, Italian,
 * Arabic and Thai. Adding one is a new entry here plus a default recogniser in
 * [com.vitranslate.models.ModelCatalog].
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
    /** Hands-free mode: shown while the phone listens for either person. */
    val listeningAll: String,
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
        listeningAll = "Listening · just speak",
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
        listeningAll = "सुन रहा है · बस बोलिए",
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
        listeningAll = "正在聆聽・直接說話即可",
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
    ),
    JAPANESE(
        code = "ja",
        asrCode = "ja",
        englishName = "Japanese",
        nativeName = "日本語",
        mlKitCode = TranslateLanguage.JAPANESE,
        ttsLocale = Locale.forLanguageTag("ja-JP"),
        translatingNotice = "この会話はこのスマートフォンで翻訳されています",
        tapToSpeak = "タップして話す",
        listening = "聞いています…",
        listeningAll = "聞いています・そのまま話してください",
        emptyHint = "マイクをタップして日本語で話してください",
        onlineNotice = "オンライン：音声はインターネット経由で送信され翻訳されます",
        starterPhrases = listOf(
            "こんにちは。あなたの言葉が話せません。このスマートフォンで話してもいいですか？",
            "トイレはどこですか？",
            "これはいくらですか？",
            "ここに住所を書いてください。",
            "私はベジタリアンです。肉や魚は入れないでください。",
            "この住所までお願いします。",
            "助けてもらえますか？道に迷いました。",
            "どうもありがとうございます。",
        ),
    ),
    KOREAN(
        code = "ko",
        asrCode = "ko",
        englishName = "Korean",
        nativeName = "한국어",
        mlKitCode = TranslateLanguage.KOREAN,
        ttsLocale = Locale.forLanguageTag("ko-KR"),
        translatingNotice = "이 대화는 이 휴대폰에서 번역되고 있습니다",
        tapToSpeak = "눌러서 말하기",
        listening = "듣고 있어요…",
        listeningAll = "듣고 있어요 · 그냥 말씀하세요",
        emptyHint = "마이크를 누르고 한국어로 말하세요",
        onlineNotice = "온라인: 음성이 인터넷으로 전송되어 번역됩니다",
        starterPhrases = listOf(
            "안녕하세요. 저는 당신의 언어를 못해요. 이 휴대폰으로 대화해도 될까요?",
            "화장실이 어디예요?",
            "이거 얼마예요?",
            "여기에 주소를 써 주세요.",
            "저는 채식주의자예요. 고기나 생선은 빼 주세요.",
            "이 주소로 가 주세요.",
            "도와주실 수 있나요? 길을 잃었어요.",
            "정말 감사합니다.",
        ),
    ),
    SPANISH(
        code = "es",
        asrCode = "es",
        englishName = "Spanish",
        nativeName = "Español",
        mlKitCode = TranslateLanguage.SPANISH,
        ttsLocale = Locale.forLanguageTag("es-ES"),
        translatingNotice = "Esta conversación se está traduciendo en este teléfono",
        tapToSpeak = "Toca para hablar",
        listening = "Escuchando…",
        listeningAll = "Escuchando · solo hable",
        emptyHint = "Toca el micrófono y habla en español",
        onlineNotice = "En línea: la voz se envía por internet para traducirla",
        starterPhrases = listOf(
            "Hola, no hablo su idioma. ¿Podemos usar este teléfono para hablar?",
            "¿Dónde está el baño?",
            "¿Cuánto cuesta esto?",
            "Por favor, escriba la dirección aquí.",
            "Soy vegetariano. Sin carne ni pescado, por favor.",
            "Por favor, lléveme a esta dirección.",
            "¿Puede ayudarme? Me he perdido.",
            "Muchas gracias.",
        ),
    ),
    FRENCH(
        code = "fr",
        asrCode = "fr",
        englishName = "French",
        nativeName = "Français",
        mlKitCode = TranslateLanguage.FRENCH,
        ttsLocale = Locale.forLanguageTag("fr-FR"),
        translatingNotice = "Cette conversation est traduite sur ce téléphone",
        tapToSpeak = "Touchez pour parler",
        listening = "À l'écoute…",
        listeningAll = "À l'écoute · parlez simplement",
        emptyHint = "Touchez le micro et parlez en français",
        onlineNotice = "En ligne : la voix est envoyée sur Internet pour être traduite",
        starterPhrases = listOf(
            "Bonjour, je ne parle pas votre langue. Pouvons-nous utiliser ce téléphone pour parler ?",
            "Où sont les toilettes ?",
            "Combien ça coûte ?",
            "Pouvez-vous écrire l'adresse ici, s'il vous plaît ?",
            "Je suis végétarien. Pas de viande ni de poisson, s'il vous plaît.",
            "Emmenez-moi à cette adresse, s'il vous plaît.",
            "Pouvez-vous m'aider ? Je suis perdu.",
            "Merci beaucoup.",
        ),
    ),
    GERMAN(
        code = "de",
        asrCode = "de",
        englishName = "German",
        nativeName = "Deutsch",
        mlKitCode = TranslateLanguage.GERMAN,
        ttsLocale = Locale.forLanguageTag("de-DE"),
        translatingNotice = "Dieses Gespräch wird auf diesem Telefon übersetzt",
        tapToSpeak = "Zum Sprechen tippen",
        listening = "Hört zu…",
        listeningAll = "Hört zu · einfach sprechen",
        emptyHint = "Tippen Sie auf das Mikrofon und sprechen Sie Deutsch",
        onlineNotice = "Online: Die Sprache wird zum Übersetzen über das Internet gesendet",
        starterPhrases = listOf(
            "Hallo, ich spreche Ihre Sprache nicht. Können wir mit diesem Telefon sprechen?",
            "Wo ist die Toilette?",
            "Wie viel kostet das?",
            "Bitte schreiben Sie die Adresse hier auf.",
            "Ich bin Vegetarier. Bitte kein Fleisch und keinen Fisch.",
            "Bitte bringen Sie mich zu dieser Adresse.",
            "Können Sie mir helfen? Ich habe mich verlaufen.",
            "Vielen Dank.",
        ),
    ),
    ITALIAN(
        code = "it",
        asrCode = "it",
        englishName = "Italian",
        nativeName = "Italiano",
        mlKitCode = TranslateLanguage.ITALIAN,
        ttsLocale = Locale.forLanguageTag("it-IT"),
        translatingNotice = "Questa conversazione viene tradotta su questo telefono",
        tapToSpeak = "Tocca per parlare",
        listening = "In ascolto…",
        listeningAll = "In ascolto · parli pure",
        emptyHint = "Tocca il microfono e parla in italiano",
        onlineNotice = "Online: la voce viene inviata via internet per essere tradotta",
        starterPhrases = listOf(
            "Salve, non parlo la sua lingua. Possiamo usare questo telefono per parlare?",
            "Dov'è il bagno?",
            "Quanto costa?",
            "Per favore, scriva l'indirizzo qui.",
            "Sono vegetariano. Niente carne né pesce, per favore.",
            "Per favore, mi porti a questo indirizzo.",
            "Può aiutarmi? Mi sono perso.",
            "Grazie mille.",
        ),
    ),
    ARABIC(
        code = "ar",
        asrCode = "ar",
        englishName = "Arabic",
        nativeName = "العربية",
        mlKitCode = TranslateLanguage.ARABIC,
        ttsLocale = Locale.forLanguageTag("ar"),
        translatingNotice = "تتم ترجمة هذه المحادثة على هذا الهاتف",
        tapToSpeak = "اضغط للتحدث",
        listening = "جارٍ الاستماع…",
        listeningAll = "جارٍ الاستماع · تحدث فقط",
        emptyHint = "اضغط على الميكروفون وتحدث بالعربية",
        onlineNotice = "متصل: يُرسل الصوت عبر الإنترنت لترجمته",
        starterPhrases = listOf(
            "مرحبًا، لا أتحدث لغتك. هل يمكننا استخدام هذا الهاتف للتحدث؟",
            "أين الحمام؟",
            "كم سعر هذا؟",
            "من فضلك اكتب العنوان هنا.",
            "أنا نباتي. بدون لحم أو سمك من فضلك.",
            "من فضلك خذني إلى هذا العنوان.",
            "هل يمكنك مساعدتي؟ أنا تائه.",
            "شكرًا جزيلًا.",
        ),
    ),
    THAI(
        code = "th",
        asrCode = "th",
        englishName = "Thai",
        nativeName = "ไทย",
        mlKitCode = TranslateLanguage.THAI,
        ttsLocale = Locale.forLanguageTag("th-TH"),
        translatingNotice = "บทสนทนานี้กำลังแปลบนโทรศัพท์เครื่องนี้",
        tapToSpeak = "แตะเพื่อพูด",
        listening = "กำลังฟัง…",
        listeningAll = "กำลังฟัง · พูดได้เลย",
        emptyHint = "แตะไมโครโฟนแล้วพูดภาษาไทย",
        onlineNotice = "ออนไลน์: เสียงจะถูกส่งผ่านอินเทอร์เน็ตเพื่อแปล",
        starterPhrases = listOf(
            "สวัสดี ฉันพูดภาษาของคุณไม่ได้ เราใช้โทรศัพท์เครื่องนี้คุยกันได้ไหม",
            "ห้องน้ำอยู่ที่ไหน",
            "อันนี้ราคาเท่าไร",
            "กรุณาเขียนที่อยู่ตรงนี้",
            "ฉันกินมังสวิรัติ ไม่ใส่เนื้อสัตว์หรือปลา",
            "กรุณาพาฉันไปที่อยู่นี้",
            "ช่วยฉันหน่อยได้ไหม ฉันหลงทาง",
            "ขอบคุณมาก",
        ),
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

    /** Sets one side's language. Picking the other side's language swaps the two, so they never match. */
    fun with(side: Side, language: Language): LanguagePair {
        val other = languageOf(otherSide(side))
        return when {
            language == languageOf(side) -> this
            language == other -> swapped()
            side == Side.NEAR -> copy(near = language)
            else -> copy(far = language)
        }
    }
}
