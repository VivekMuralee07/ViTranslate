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
            is ModelKind.StreamingTransducer -> StreamingRecognizer.transducer(language, kind, resolve, threads)
            is ModelKind.Kaldi -> StreamingRecognizer.kaldi(language, store.dirFor(spec).absolutePath, threads)
            is ModelKind.Whisper -> ClipRecognizer.whisper(language, kind, resolve, threads)
            is ModelKind.SenseVoice -> ClipRecognizer.senseVoice(language, kind, resolve, threads)
            is ModelKind.SileroVad, is ModelKind.Kokoro, is ModelKind.Punctuation -> error("${spec.id} is not a recogniser")
        }
    }

    fun createPunctuator(spec: ModelSpec): Punctuator {
        val kind = spec.kind as ModelKind.Punctuation
        check(store.isInstalled(spec)) { "${spec.displayName} is not downloaded" }
        return Punctuator(store.path(spec, kind.model), store.path(spec, kind.vocab))
    }

    /** Spoken-language detection with a Whisper model, for hands-free mode. */
    fun createLanguageIdentifier(spec: ModelSpec): LanguageIdentifier {
        val kind = spec.kind as ModelKind.Whisper
        check(store.isInstalled(spec)) { "${spec.displayName} is not downloaded" }
        return LanguageIdentifier(store.path(spec, kind.encoder), store.path(spec, kind.decoder), tier.recogniserThreads)
    }

    fun createVoiceDetector(spec: ModelSpec): VoiceDetector {
        val kind = spec.kind as ModelKind.SileroVad
        check(store.isInstalled(spec)) { "${spec.displayName} is not downloaded" }
        return VoiceDetector(store.path(spec, kind.model))
    }
}
