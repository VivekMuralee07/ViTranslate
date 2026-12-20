package com.vitranslate.speech

import com.vitranslate.core.Language
import com.vitranslate.models.ModelKind
import com.vitranslate.models.ModelSpec
import com.vitranslate.models.ModelStore

class RecognizerFactory(private val store: ModelStore) {
    /** Loading a model takes a second or two; call off the main thread. */
    fun create(spec: ModelSpec, language: Language): Recognizer {
        check(store.isInstalled(spec)) { "${spec.displayName} is not downloaded" }
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4)
        val resolve = { file: String -> store.path(spec, file) }
        return when (val kind = spec.kind) {
            is ModelKind.StreamingTransducer -> StreamingTransducerRecognizer(language, kind, resolve, threads)
            is ModelKind.Whisper -> ClipRecognizer.whisper(language, kind, resolve, threads)
            is ModelKind.SenseVoice -> ClipRecognizer.senseVoice(language, kind, resolve, threads)
            is ModelKind.SileroVad -> error("${spec.id} is not a recogniser")
        }
    }

    fun createVoiceDetector(spec: ModelSpec): VoiceDetector {
        val kind = spec.kind as ModelKind.SileroVad
        check(store.isInstalled(spec)) { "${spec.displayName} is not downloaded" }
        return VoiceDetector(store.path(spec, kind.model))
    }
}
