package com.vitranslate.tts

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.vitranslate.core.Language
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/** The phone's own text-to-speech voices (the plan's Phase 1 default, zero app size). */
class Speaker(context: Context) : SpeechOutput {
    private val ready = CompletableDeferred<Boolean>()
    private val pending = ConcurrentHashMap<String, Callbacks>()

    private class Callbacks(val onStart: () -> Unit, val onEnd: (Boolean) -> Unit)

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready.complete(status == TextToSpeech.SUCCESS)
    }.apply {
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {
                pending[id]?.onStart?.invoke()
            }
            override fun onDone(id: String) {
                pending.remove(id)?.onEnd?.invoke(true)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String) {
                pending.remove(id)?.onEnd?.invoke(false)
            }
            override fun onError(id: String, errorCode: Int) {
                pending.remove(id)?.onEnd?.invoke(false)
            }
            override fun onStop(id: String, interrupted: Boolean) {
                pending.remove(id)?.onEnd?.invoke(false)
            }
        })
    }

    enum class VoiceStatus { READY, NEEDS_DOWNLOAD, UNSUPPORTED, ENGINE_UNAVAILABLE }

    suspend fun voiceStatus(language: Language): VoiceStatus {
        if (!ready.await()) return VoiceStatus.ENGINE_UNAVAILABLE
        return when (tts.isLanguageAvailable(language.ttsLocale)) {
            TextToSpeech.LANG_AVAILABLE,
            TextToSpeech.LANG_COUNTRY_AVAILABLE,
            TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE -> {
                // A voice may be listed yet still need its data downloaded.
                val voice = tts.voices?.firstOrNull { it.locale.language == language.ttsLocale.language }
                if (voice != null && voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true) {
                    VoiceStatus.NEEDS_DOWNLOAD
                } else {
                    VoiceStatus.READY
                }
            }
            TextToSpeech.LANG_MISSING_DATA -> VoiceStatus.NEEDS_DOWNLOAD
            else -> VoiceStatus.UNSUPPORTED
        }
    }

    /**
     * Speaks [text] and returns when it has finished (true) or was stopped or failed (false).
     * [onStart] fires when sound begins, for latency measurement. Cancelling stops the voice.
     */
    override suspend fun speak(text: String, language: Language, onStart: () -> Unit): Boolean {
        if (!ready.await() || text.isBlank()) return false
        return suspendCancellableCoroutine { cont ->
            val id = UUID.randomUUID().toString()
            pending[id] = Callbacks(onStart) { ok -> if (cont.isActive) cont.resume(ok) }
            cont.invokeOnCancellation {
                pending.remove(id)
                tts.stop()
            }
            tts.language = language.ttsLocale
            val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), id)
            if (result != TextToSpeech.SUCCESS) {
                pending.remove(id)
                if (cont.isActive) cont.resume(false)
            }
        }
    }

    override fun stop() {
        tts.stop()
    }

    fun shutdown() = tts.shutdown()
}
