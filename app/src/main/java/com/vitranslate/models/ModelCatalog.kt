package com.vitranslate.models

import com.vitranslate.core.DeviceTier
import com.vitranslate.core.Language

/** How a downloaded model is wired into sherpa-onnx. */
sealed interface ModelKind {
    data class SileroVad(val model: String) : ModelKind

    /** Streaming Zipformer transducer: true word-by-word captions. */
    data class StreamingTransducer(
        val encoder: String,
        val decoder: String,
        val joiner: String,
        val tokens: String,
    ) : ModelKind

    /**
     * A Vosk (Kaldi nnet3) model exported to ONNX by sherpa-onnx: streaming, with a word
     * graph trained for one language and accent. The model is the whole directory.
     */
    data object Kaldi : ModelKind

    /** Whisper, decoded per voice segment. Multilingual; the language is locked per side. */
    data class Whisper(val encoder: String, val decoder: String, val tokens: String) : ModelKind

    /** SenseVoice Small, decoded per voice segment: Mandarin, Cantonese, English, Japanese, Korean. */
    data class SenseVoice(val model: String, val tokens: String) : ModelKind

    /** Adds punctuation and capitals to English text from a recogniser that has none. */
    data class Punctuation(val model: String, val vocab: String) : ModelKind

    /** Kokoro text-to-speech. [dataDir] is espeak-ng's data, kept as a directory. */
    data class Kokoro(
        val model: String,
        val voices: String,
        val tokens: String,
        val lexicons: List<String>,
        val dataDir: String,
        val speakerId: Int,
    ) : ModelKind
}

/**
 * A model pack. Files are fetched one by one from [fileBaseUrl] when it is set, which
 * downloads only the int8 files the app needs. If that fails, the whole release archive
 * at [archiveUrl] is streamed and only the needed files are kept.
 */
data class ModelSpec(
    val id: String,
    val displayName: String,
    val approxDownloadMb: Int,
    val kind: ModelKind,
    val files: List<String>,
    val fileBaseUrl: String?,
    val archiveUrl: String?,
    /** Languages this model can recognise, for the settings picker. Empty for non-ASR models. */
    val languages: Set<Language> = emptySet(),
    val licence: String,
    /** Whole directories to keep from the archive, with their contents, e.g. espeak-ng-data. */
    val dirs: List<String> = emptyList(),
)

object ModelCatalog {
    private const val GH = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models"
    private const val HF = "https://huggingface.co/csukuangfj"

    val sileroVad = ModelSpec(
        id = "silero-vad",
        displayName = "Voice detection (Silero VAD)",
        approxDownloadMb = 2,
        kind = ModelKind.SileroVad("silero_vad.onnx"),
        files = listOf("silero_vad.onnx"),
        fileBaseUrl = GH,
        archiveUrl = null,
        licence = "MIT",
    )

    val zipformerEn = run {
        val p = "epoch-99-avg-1-chunk-16-left-128.int8.onnx"
        val kind = ModelKind.StreamingTransducer(
            encoder = "encoder-$p",
            decoder = "decoder-$p",
            joiner = "joiner-$p",
            tokens = "tokens.txt",
        )
        ModelSpec(
            id = "zipformer-en-streaming",
            displayName = "English, streaming Zipformer (int8)",
            approxDownloadMb = 72,
            kind = kind,
            files = listOf(kind.encoder, kind.decoder, kind.joiner, kind.tokens),
            fileBaseUrl = "$HF/sherpa-onnx-streaming-zipformer-en-2023-06-26/resolve/main",
            archiveUrl = "$GH/sherpa-onnx-streaming-zipformer-en-2023-06-26.tar.bz2",
            languages = setOf(Language.ENGLISH),
            licence = "Apache-2.0",
        )
    }

    private fun whisper(size: String, mb: Int): ModelSpec {
        val kind = ModelKind.Whisper(
            encoder = "$size-encoder.int8.onnx",
            decoder = "$size-decoder.int8.onnx",
            tokens = "$size-tokens.txt",
        )
        return ModelSpec(
            id = "whisper-$size",
            displayName = "Whisper ${size.replaceFirstChar { it.uppercase() }}, multilingual (int8)",
            approxDownloadMb = mb,
            kind = kind,
            files = listOf(kind.encoder, kind.decoder, kind.tokens),
            fileBaseUrl = "$HF/sherpa-onnx-whisper-$size/resolve/main",
            archiveUrl = "$GH/sherpa-onnx-whisper-$size.tar.bz2",
            languages = Language.entries.toSet(),
            licence = "MIT",
        )
    }

    val whisperTiny = whisper("tiny", 100)
    val whisperBase = whisper("base", 160)
    val whisperSmall = whisper("small", 360)

    /**
     * The plan's pick for the Taiwan use case. The 2024-07-17 build is used: on the
     * sherpa-onnx test clips the 2025-09-09 int8 build dropped words and misidentified the language.
     */
    val senseVoice = run {
        val kind = ModelKind.SenseVoice(model = "model.int8.onnx", tokens = "tokens.txt")
        ModelSpec(
            id = "sense-voice-2024-07-17",
            displayName = "SenseVoice Small, Mandarin, Japanese, Korean and English (int8)",
            approxDownloadMb = 230,
            kind = kind,
            files = listOf(kind.model, kind.tokens),
            fileBaseUrl = "$HF/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main",
            archiveUrl = "$GH/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2024-07-17.tar.bz2",
            languages = setOf(Language.MANDARIN_TAIWAN, Language.JAPANESE, Language.KOREAN, Language.ENGLISH),
            licence = "FunASR model licence; check before publishing",
        )
    }

    /**
     * Kokoro v1.0 for a natural English voice (af_heart). Its Hindi and Mandarin voices are not
     * used: sherpa-onnx 2.0.4 has no Hindi lexicon for it, and its author grades the Mandarin
     * voices D. English words missing from the US lexicon (such as plurals) are in the UK one.
     */
    val kokoroEnglish = run {
        val kind = ModelKind.Kokoro(
            model = "model.int8.onnx",
            voices = "voices.bin",
            tokens = "tokens.txt",
            lexicons = listOf("lexicon-us-en.txt", "lexicon-gb-en.txt"),
            dataDir = "espeak-ng-data",
            speakerId = 3,
        )
        ModelSpec(
            id = "kokoro-en-v1_0",
            displayName = "Kokoro natural English voice (int8)",
            approxDownloadMb = 132,
            kind = kind,
            files = listOf(kind.model, kind.voices, kind.tokens) + kind.lexicons,
            fileBaseUrl = null,
            archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2",
            languages = emptySet(),
            licence = "Apache-2.0",
            dirs = listOf(kind.dataDir),
        )
    }

    /**
     * CNN-BiLSTM punctuation and casing for English. The streaming Zipformer writes lower-case
     * words with no punctuation, which ML Kit translates poorly; this restores sentences first.
     */
    val punctuationEn = run {
        val kind = ModelKind.Punctuation(model = "model.int8.onnx", vocab = "bpe.vocab")
        ModelSpec(
            id = "punct-en-2024-08-06",
            displayName = "English punctuation and capitals (int8)",
            approxDownloadMb = 8,
            kind = kind,
            files = listOf(kind.model, kind.vocab),
            fileBaseUrl = "$HF/sherpa-onnx-online-punct-en-2024-08-06/resolve/main",
            archiveUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/punctuation-models/sherpa-onnx-online-punct-en-2024-08-06.tar.bz2",
            licence = "Apache-2.0",
        )
    }

    private val kaldiDirs = listOf("am", "conf", "graph", "ivector")

    /**
     * Vosk small Indian English, streaming. On Indian-accented test sentences it heard "two cups
     * of tea please" where the Zipformer heard "two cups of deep leaves".
     */
    val voskEnIn = ModelSpec(
        id = "vosk-en-in-small-0.4",
        displayName = "Indian English, streaming Vosk small (int8)",
        approxDownloadMb = 28,
        kind = ModelKind.Kaldi,
        files = emptyList(),
        fileBaseUrl = null,
        archiveUrl = "$GH/vosk-model-small-en-in-0.4-onnx-int8.zip",
        languages = setOf(Language.ENGLISH),
        licence = "Apache-2.0",
        dirs = kaldiDirs,
    )

    /**
     * Vosk small Hindi (Apache 2.0), streaming, writing Devanagari. sherpa-onnx does not publish
     * an ONNX build of it, so this repository's models/ folder carries one, converted with
     * sherpa-onnx's own exporter. On 60 FLEURS Hindi sentences its word error rate was 17%,
     * against 62% for Whisper Small and 135% for Whisper Base, and it ran 17 times faster
     * than Small.
     */
    val voskHi = ModelSpec(
        id = "vosk-hi-small-0.22",
        displayName = "Hindi, streaming Vosk small (int8)",
        approxDownloadMb = 33,
        kind = ModelKind.Kaldi,
        files = emptyList(),
        fileBaseUrl = null,
        archiveUrl = "https://raw.githubusercontent.com/VivekMuralee07/ViTranslate/main/models/vosk-model-small-hi-0.22-onnx-int8.zip",
        languages = setOf(Language.HINDI),
        licence = "Apache-2.0",
        dirs = kaldiDirs,
    )

    val all = listOf(
        sileroVad, zipformerEn, voskEnIn, voskHi, senseVoice, whisperTiny, whisperBase, whisperSmall, kokoroEnglish, punctuationEn,
    )

    fun byId(id: String): ModelSpec? = all.firstOrNull { it.id == id }

    fun recognisersFor(language: Language): List<ModelSpec> =
        all.filter { language in it.languages }

    /**
     * The recogniser to use when the owner has not picked one. Whisper Base takes about a
     * second per 7 s clip on a fast CPU, so entry-level phones get Tiny for Spanish, French, German
     * and Italian. Hindi uses Vosk small, which is light enough for every tier. SenseVoice
     * is quick everywhere (real-time factor 0.06 on a Galaxy S10) and covers Japanese and Korean.
     * Whisper Base is weak on Arabic and Thai, so high tier phones start with Small for those.
     */
    fun defaultRecogniser(language: Language, tier: DeviceTier = DeviceTier.MID, partner: Language? = null): ModelSpec = when (language) {
        // Someone talking with a Hindi speaker in English is most likely Indian.
        Language.ENGLISH -> if (partner == Language.HINDI) voskEnIn else zipformerEn
        Language.MANDARIN_TAIWAN, Language.JAPANESE, Language.KOREAN -> senseVoice
        Language.ARABIC, Language.THAI -> when (tier) {
            DeviceTier.LOW -> whisperTiny
            DeviceTier.MID -> whisperBase
            DeviceTier.HIGH -> whisperSmall
        }
        Language.HINDI -> voskHi
        Language.SPANISH, Language.FRENCH, Language.GERMAN, Language.ITALIAN ->
            if (tier == DeviceTier.LOW) whisperTiny else whisperBase
    }

    fun recogniserFor(
        language: Language,
        chosen: Map<Language, String>,
        tier: DeviceTier = DeviceTier.MID,
        partner: Language? = null,
    ): ModelSpec =
        chosen[language]?.let(::byId)?.takeIf { language in it.languages }
            ?: defaultRecogniser(language, tier, partner)

    /** The recogniser for each side of a pair. */
    fun recogniserFor(language: Language, pair: com.vitranslate.core.LanguagePair, chosen: Map<Language, String>, tier: DeviceTier): ModelSpec =
        recogniserFor(language, chosen, tier, partner = if (language == pair.near) pair.far else pair.near)

    /** The punctuation pack for a recogniser whose output has none, or null. */
    fun punctuationFor(language: Language, recogniser: ModelSpec): ModelSpec? =
        if (language == Language.ENGLISH && (recogniser.kind is ModelKind.StreamingTransducer || recogniser.kind is ModelKind.Kaldi)) {
            punctuationEn
        } else {
            null
        }

    /**
     * The Whisper model that detects who is speaking in hands-free mode. A Whisper model the
     * conversation already uses is reused; otherwise Tiny, which picked the right language in
     * 25 of 30 test clips from 1 s of speech and all of them from 4 s.
     */
    fun languageIdFor(recognisers: Collection<ModelSpec>): ModelSpec =
        recognisers.filter { it.kind is ModelKind.Whisper }.maxByOrNull { it.approxDownloadMb } ?: whisperTiny

    /** Every pack a conversation needs with these settings. */
    fun packsFor(pair: com.vitranslate.core.LanguagePair, chosen: Map<Language, String>, tier: DeviceTier, handsFree: Boolean): List<ModelSpec> {
        val languages = listOf(pair.near, pair.far).distinct()
        val recognisers = languages.map { recogniserFor(it, pair, chosen, tier) }
        val punctuation = languages.mapNotNull { punctuationFor(it, recogniserFor(it, pair, chosen, tier)) }
        val languageId = if (handsFree) listOf(languageIdFor(recognisers)) else emptyList()
        return (listOf(sileroVad) + recognisers + punctuation + languageId).distinctBy { it.id }
    }

    /** A smaller recogniser to suggest when this one is too slow on the phone, or null. */
    fun smallerThan(spec: ModelSpec): ModelSpec? = when (spec.id) {
        whisperSmall.id -> whisperBase
        whisperBase.id -> whisperTiny
        else -> null
    }
}
