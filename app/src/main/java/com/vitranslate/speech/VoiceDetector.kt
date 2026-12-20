package com.vitranslate.speech

import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.vitranslate.audio.MicRecorder

/**
 * Silero VAD through sherpa-onnx. It reports speech/no-speech per chunk with a short
 * hang-over; the turn-level silence rule lives in [TurnEndDetector].
 */
class VoiceDetector(modelPath: String) : AutoCloseable {
    private val vad = Vad(
        assetManager = null,
        config = VadModelConfig(
            sileroVadModelConfig = SileroVadModelConfig(
                model = modelPath,
                threshold = 0.5f,
                minSilenceDuration = 0.1f,
                minSpeechDuration = 0.15f,
                windowSize = 512,
                maxSpeechDuration = 30f,
            ),
            sampleRate = MicRecorder.SAMPLE_RATE,
            numThreads = 1,
            provider = "cpu",
        ),
    )

    /** Feeds a chunk and returns whether the speaker is talking at its end. */
    fun accept(samples: FloatArray): Boolean {
        vad.acceptWaveform(samples)
        // Segments are not needed (the recogniser gets the raw audio); drop them so they don't pile up.
        while (!vad.empty()) vad.pop()
        return vad.isSpeechDetected()
    }

    fun reset() = vad.reset()

    override fun close() = vad.release()
}
