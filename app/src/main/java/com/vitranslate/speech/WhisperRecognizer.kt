package com.vitranslate.speech

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.vitranslate.audio.MicRecorder
import com.vitranslate.core.Language
import com.vitranslate.models.ModelKind

/**
 * Whisper decodes a whole clip at once, so audio is buffered for the turn and decoded
 * when it ends; partials re-decode the buffer so far. The language is locked to the
 * side's language, which avoids Whisper guessing wrong on short phrases.
 */
class WhisperRecognizer(
    override val language: Language,
    kind: ModelKind.Whisper,
    resolve: (String) -> String,
    numThreads: Int,
) : Recognizer {
    private val recognizer = OfflineRecognizer(
        assetManager = null,
        config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = MicRecorder.SAMPLE_RATE, featureDim = 80),
            modelConfig = OfflineModelConfig(
                whisper = OfflineWhisperModelConfig(
                    encoder = resolve(kind.encoder),
                    decoder = resolve(kind.decoder),
                    language = language.code,
                    task = "transcribe",
                ),
                tokens = resolve(kind.tokens),
                numThreads = numThreads,
                provider = "cpu",
            ),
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
                stream.acceptWaveform(samples, MicRecorder.SAMPLE_RATE)
                recognizer.decode(stream)
                return recognizer.getResult(stream).text
            } finally {
                stream.release()
            }
        }
    }

    override fun close() = synchronized(lock) { recognizer.release() }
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
