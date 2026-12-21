package com.vitranslate.speech

import com.vitranslate.core.DeviceTier
import com.vitranslate.core.Language
import com.vitranslate.models.ModelKind
import com.vitranslate.models.ModelSpec
import com.vitranslate.models.ModelStore

class RecognizerFactory(private val store: ModelStore, private val tier: DeviceTier) {
    /** Loading a model takes a second or two; call off the main thread. */
    fun create(spec: ModelSpec, language: Language): Recognizer {
        check(store.isInstalled(spec)) { "${spec.displayName} is not downloaded" }
        val threads = tier.recogniserThreads
        val resolve = { file: String -> store.path(spec, file) }
        return when (val kind = spec.kind) {
            is ModelKind.StreamingTransducer -> StreamingTransducerRecognizer(language, kind, resolve, threads)
            is ModelKind.Whisper -> ClipRecognizer.whisper(language, kind, resolve, threads)
            is ModelKind.SenseVoice -> ClipRecognizer.senseVoice(language, kind, resolve, threads)
            is ModelKind.SileroVad, is ModelKind.Kokoro -> error("${spec.id} is not a recogniser")
        }
    }

    fun createVoiceDetector(spec: ModelSpec): VoiceDetector {
        val kind = spec.kind as ModelKind.SileroVad
        check(store.isInstalled(spec)) { "${spec.displayName} is not downloaded" }
        return VoiceDetector(store.path(spec, kind.model))
    }
}
