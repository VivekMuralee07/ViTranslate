package com.vitranslate.speech

import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KaldiModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.vitranslate.audio.MicRecorder
import com.vitranslate.core.Language
import com.vitranslate.models.ModelKind

/** A streaming recogniser: words appear while the person is still talking. */
class StreamingRecognizer private constructor(
    override val language: Language,
    config: OnlineRecognizerConfig,
) : Recognizer {
    private val recognizer = OnlineRecognizer(assetManager = null, config = config)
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

    override fun partial(): String = stream?.let { clean(recognizer.getResult(it).text) } ?: ""

    override fun finish(): String {
        val s = stream ?: return ""
        // A little trailing silence flushes the last word out of the model's look-ahead.
        s.acceptWaveform(FloatArray(MicRecorder.SAMPLE_RATE * 4 / 10), MicRecorder.SAMPLE_RATE)
        s.inputFinished()
        while (recognizer.isReady(s)) recognizer.decode(s)
        val text = clean(recognizer.getResult(s).text)
        s.release()
        stream = null
        return text
    }

    override fun close() {
        stream?.release()
        stream = null
        recognizer.release()
    }

    companion object {
        /** Vosk writes "[unk]" for words outside its vocabulary; they carry nothing to translate. */
        internal fun clean(text: String): String =
            if ("unk]" in text) text.replace(Regex("""\[?unk]\[?"""), " ").replace(Regex("""\s+"""), " ").trim() else text

        // Turn ends are decided by Silero VAD, not the recogniser's own endpointing.
        private fun config(model: OnlineModelConfig, feat: FeatureConfig = FeatureConfig()) = OnlineRecognizerConfig(
            featConfig = feat,
            modelConfig = model,
            enableEndpoint = false,
            decodingMethod = "greedy_search",
        )

        /** Streaming Zipformer transducer. */
        fun transducer(language: Language, kind: ModelKind.StreamingTransducer, resolve: (String) -> String, numThreads: Int) =
            StreamingRecognizer(
                language,
                config(
                    OnlineModelConfig(
                        transducer = OnlineTransducerModelConfig(
                            encoder = resolve(kind.encoder),
                            decoder = resolve(kind.decoder),
                            joiner = resolve(kind.joiner),
                        ),
                        tokens = resolve(kind.tokens),
                        numThreads = numThreads,
                        provider = "cpu",
                    ),
                    FeatureConfig(sampleRate = MicRecorder.SAMPLE_RATE, featureDim = 80),
                ),
            )

        /** A Vosk model directory; its features, decoder options and words are read from the directory. */
        fun kaldi(language: Language, modelDir: String, numThreads: Int) = StreamingRecognizer(
            language,
            config(
                OnlineModelConfig(
                    kaldi = KaldiModelConfig(modelDir = modelDir),
                    tokens = "",
                    numThreads = numThreads,
                    provider = "cpu",
                ),
            ),
        )
    }
}
