package com.vitranslate.speech

import com.k2fsa.sherpa.onnx.SpokenLanguageIdentification
import com.k2fsa.sherpa.onnx.SpokenLanguageIdentificationConfig
import com.k2fsa.sherpa.onnx.SpokenLanguageIdentificationWhisperConfig
import com.vitranslate.audio.MicRecorder

/** Which language a clip is in, as a Whisper language code ("en", "hi", "zh", …). */
class LanguageIdentifier(encoder: String, decoder: String, numThreads: Int) : AutoCloseable {
    private val lid = SpokenLanguageIdentification(
        assetManager = null,
        config = SpokenLanguageIdentificationConfig(
            whisper = SpokenLanguageIdentificationWhisperConfig(encoder = encoder, decoder = decoder),
            numThreads = numThreads,
            provider = "cpu",
        ),
    )

    fun identify(samples: FloatArray): String = synchronized(this) {
        val stream = lid.createStream()
        try {
            stream.acceptWaveform(samples, MicRecorder.SAMPLE_RATE)
            lid.compute(stream)
        } finally {
            stream.release()
        }
    }

    override fun close() = lid.release()
}
