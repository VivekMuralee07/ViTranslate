package com.vitranslate.speech

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.vitranslate.audio.MicRecorder
import com.vitranslate.core.Language
import com.vitranslate.models.ModelKind

/**
 * For models that decode a whole clip at once (Whisper, SenseVoice): audio is buffered
 * for the turn and decoded when it ends; partials re-decode the buffer so far. The
 * language is locked to the side's language, which avoids wrong guesses on short phrases.
 */
class ClipRecognizer private constructor(
    override val language: Language,
    modelConfig: OfflineModelConfig,
    /** Per-stream decoder options, e.g. Whisper's token limit. */
    private val streamOptions: Map<String, String> = emptyMap(),
) : Recognizer {
    private val recognizer = OfflineRecognizer(
        assetManager = null,
        config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = MicRecorder.SAMPLE_RATE, featureDim = 80),
            modelConfig = modelConfig,
        ),
    )

    private val lock = Any()
    private val buffer = SampleBuffer()

    override val partialIsCheap = false

    override fun begin() = synchronized(buffer) { buffer.clear() }

    override fun accept(samples: FloatArray) = synchronized(buffer) { buffer.append(samples) }

    override fun partial(): String = decode(synchronized(buffer) { buffer.snapshot() })

    override fun finish(): String = decode(synchronized(buffer) { buffer.snapshot().also { buffer.clear() } })

    private fun decode(samples: FloatArray): String {
        if (samples.size < MicRecorder.SAMPLE_RATE / 4) return ""
        synchronized(lock) {
            val stream = recognizer.createStream()
            try {
                streamOptions.forEach { (k, v) -> stream.setOption(k, v) }
                stream.acceptWaveform(samples, MicRecorder.SAMPLE_RATE)
                recognizer.decode(stream)
                return recognizer.getResult(stream).text
            } finally {
                stream.release()
            }
        }
    }

    override fun close() = synchronized(lock) { recognizer.release() }

    companion object {
        fun whisper(language: Language, kind: ModelKind.Whisper, resolve: (String) -> String, numThreads: Int) =
            ClipRecognizer(
                language,
                OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder = resolve(kind.encoder),
                        decoder = resolve(kind.decoder),
                        language = whisperLanguage(language),
                        task = "transcribe",
                    ),
                    tokens = resolve(kind.tokens),
                    numThreads = numThreads,
                    provider = "cpu",
                ),
                // sherpa-onnx stops Whisper at 6 tokens per second of audio, which cuts Hindi, Thai
                // and Arabic sentences short; TextCleanup removes the loops a higher limit lets through.
                streamOptions = mapOf("max_tokens_per_second" to "15"),
            )

        /**
         * Spoken Hindi and Urdu are one language. Told it is Hindi, Whisper Tiny and Base often write
         * it in Urdu or Latin letters anyway, and cut it short; told it is Urdu, all sizes transcribed
         * the test recording completely, in Urdu script, which ML Kit translates well.
         */
        fun whisperLanguage(language: Language) = if (language == Language.HINDI) "ur" else language.asrCode

        fun senseVoice(language: Language, kind: ModelKind.SenseVoice, resolve: (String) -> String, numThreads: Int) =
            ClipRecognizer(
                language,
                OfflineModelConfig(
                    senseVoice = OfflineSenseVoiceModelConfig(
                        model = resolve(kind.model),
                        language = language.asrCode,
                        // Writes numbers as digits ("9点" rather than "九点"), which suits prices and times.
                        useInverseTextNormalization = true,
                    ),
                    tokens = resolve(kind.tokens),
                    numThreads = numThreads,
                    provider = "cpu",
                ),
            )
    }
}

/** Growable float buffer, to avoid a list of boxed floats. */
internal class SampleBuffer(initial: Int = MicRecorder.SAMPLE_RATE * 4) {
    private var data = FloatArray(initial)
    var size = 0
        private set

    fun append(samples: FloatArray) {
        if (size + samples.size > data.size) data = data.copyOf(maxOf(data.size * 2, size + samples.size))
        samples.copyInto(data, size)
        size += samples.size
    }

    fun snapshot(): FloatArray = data.copyOf(size)

    fun clear() {
        size = 0
    }
}
