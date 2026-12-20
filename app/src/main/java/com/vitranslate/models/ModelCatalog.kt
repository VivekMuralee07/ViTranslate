package com.vitranslate.models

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

    /** Whisper, decoded per voice segment. Multilingual; the language is locked per side. */
    data class Whisper(val encoder: String, val decoder: String, val tokens: String) : ModelKind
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

    val all = listOf(sileroVad, zipformerEn, whisperTiny, whisperBase, whisperSmall)

    fun byId(id: String): ModelSpec? = all.firstOrNull { it.id == id }

    fun recognisersFor(language: Language): List<ModelSpec> =
        all.filter { language in it.languages }

    /** Phase 1 defaults; Phase 0 benchmark results should replace these. */
    fun defaultRecogniser(language: Language): ModelSpec = when (language) {
        Language.ENGLISH -> zipformerEn
        Language.HINDI -> whisperBase
    }

    fun recogniserFor(language: Language, chosen: Map<Language, String>): ModelSpec =
        chosen[language]?.let(::byId)?.takeIf { language in it.languages }
            ?: defaultRecogniser(language)
}
