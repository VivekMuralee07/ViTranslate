package com.vitranslate.tts

import com.vitranslate.core.AppSettings
import com.vitranslate.core.DeviceTier
import com.vitranslate.core.Language
import com.vitranslate.models.ModelCatalog
import com.vitranslate.models.ModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

/**
 * Speaks English with Kokoro when the owner turned it on and its pack is downloaded,
 * and everything else with the phone's own voices. Kokoro is loaded on first use and
 * kept for the life of the app; if it fails, the phone's voice speaks instead.
 */
class VoiceRouter(
    private val system: Speaker,
    private val settings: AppSettings,
    private val store: ModelStore,
    private val tier: DeviceTier,
) : SpeechOutput {
    private val loadLock = Mutex()
    private var kokoro: KokoroVoice? = null
    private var kokoroFailed = false

    private fun wantsKokoro(language: Language) =
        language == Language.ENGLISH &&
            settings.current.naturalEnglishVoice &&
            tier.canRunKokoro &&
            !kokoroFailed &&
            store.isInstalled(ModelCatalog.kokoroEnglish)

    private suspend fun kokoro(): KokoroVoice? = loadLock.withLock {
        kokoro ?: withContext(Dispatchers.Default) { runCatching { KokoroVoice(store, ModelCatalog.kokoroEnglish, tier.recogniserThreads) }
            .onFailure { kokoroFailed = true }
            .getOrNull() }
            ?.also { kokoro = it }
    }

    override suspend fun speak(text: String, language: Language, onStart: () -> Unit): Boolean {
        if (wantsKokoro(language)) {
            val voice = kokoro()
            val prepared = voice?.prepare(text)
            if (prepared != null) return voice.speak(prepared, onStart)
        }
        return system.speak(text, language, onStart)
    }

    override fun stop() {
        kokoro?.stop()
        system.stop()
    }
}
