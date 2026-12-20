package com.vitranslate.speech

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.vitranslate.audio.MicRecorder
import com.vitranslate.core.Language
import com.vitranslate.models.ModelKind

/** Streaming Zipformer: words appear while the person is still talking. */
class StreamingTransducerRecognizer(
    override val language: Language,
    kind: ModelKind.StreamingTransducer,
    resolve: (String) -> String,
    numThreads: Int,
) : Recognizer {
    private val recognizer = OnlineRecognizer(
        assetManager = null,
        config = OnlineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = MicRecorder.SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = resolve(kind.encoder),
                    decoder = resolve(kind.decoder),
                    joiner = resolve(kind.joiner),
                ),
                tokens = resolve(kind.tokens),
                numThreads = numThreads,
                provider = "cpu",
            ),
            // Turn ends are decided by Silero VAD, not the recogniser's own endpointing.
            enableEndpoint = false,
            decodingMethod = "greedy_search",
        ),
    )
    private var stream: OnlineStream? = null

    override val partialIsCheap = true

    override fun begin() {
        stream?.release()
        stream = recognizer.createStream()
    }

    override fun accept(samples: FloatArray) {
        val s = stream ?: return
        s.acceptWaveform(samples, MicRecorder.SAMPLE_RATE)
        while (recognizer.isReady(s)) recognizer.decode(s)
    }

    override fun partial(): String = stream?.let { recognizer.getResult(it).text } ?: ""

    override fun finish(): String {
        val s = stream ?: return ""
        // A little trailing silence flushes the last word out of the model's look-ahead.
        s.acceptWaveform(FloatArray(MicRecorder.SAMPLE_RATE * 4 / 10), MicRecorder.SAMPLE_RATE)
        s.inputFinished()
        while (recognizer.isReady(s)) recognizer.decode(s)
        val text = recognizer.getResult(s).text
        s.release()
        stream = null
        return text
    }

    override fun close() {
        stream?.release()
        stream = null
        recognizer.release()
    }
}
