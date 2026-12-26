package com.vitranslate.core

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Settings(
    val pair: LanguagePair = LanguagePair(Language.ENGLISH, Language.HINDI),
    /** Silence after speech that ends a turn. The plan's default is 500 ms. */
    val endSilenceMs: Int = 500,
    /** Speech longer than this is cut and translated. */
    val maxTurnSeconds: Int = 15,
    /** Recogniser model id per language; see ModelCatalog. */
    val asrModel: Map<Language, String> = emptyMap(),
    /** Show per-turn latency under the captions, for checking the Gate 1 and 2 targets. */
    val showLatency: Boolean = true,
    /** Speak translations aloud; off gives captions only. */
    val speakTranslations: Boolean = true,
    /** Download new versions on Wi-Fi and install them (Android may ask to confirm). */
    val autoUpdate: Boolean = true,
    /** Online mode relay, e.g. wss://vitranslate-relay.onrender.com. Empty means online mode is off. */
    val relayUrl: String = "",
    /** Shared secret for the relay (its RELAY_TOKEN). */
    val relayToken: String = "",
    /** Online mode: send Hindi turns to Sarvam, which handles mixed Hindi-English speech. */
    val codeMixHindi: Boolean = false,
    /** Speak English with the downloaded Kokoro voice instead of the phone's own. */
    val naturalEnglishVoice: Boolean = false,
    /** Listen all the time and detect who is speaking, instead of tapping a button per turn. */
    val handsFree: Boolean = false,
    /** Size of the conversation captions, 1 = normal. */
    val captionScale: Float = 1f,
    /** Camera: currency prices are converted into, e.g. "INR". Empty means the phone's own. */
    val homeCurrency: String = "",
    /** Camera: hold the picture still once everything on screen is translated. */
    val cameraAutoHold: Boolean = true,
    /** Camera: with online mode set up, translate each picture's text together online, for context. */
    val cameraOnlineText: Boolean = true,
) {
    val relayConfigured: Boolean get() = relayUrl.isNotBlank() && relayToken.isNotBlank()
}

/** Small settings store on SharedPreferences, exposed as a StateFlow. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    val current: Settings get() = _settings.value

    fun update(transform: (Settings) -> Settings) {
        val next = transform(_settings.value)
        _settings.value = next
        save(next)
    }

    private fun load(): Settings {
        val defaults = Settings()
        return Settings(
            pair = LanguagePair(
                near = Language.fromCode(prefs.getString("near", defaults.pair.near.code)!!),
                far = Language.fromCode(prefs.getString("far", defaults.pair.far.code)!!),
            ),
            endSilenceMs = prefs.getInt("endSilenceMs", defaults.endSilenceMs),
            maxTurnSeconds = prefs.getInt("maxTurnSeconds", defaults.maxTurnSeconds),
            asrModel = Language.entries.mapNotNull { lang ->
                prefs.getString("asr_${lang.code}", null)?.let { lang to it }
            }.toMap(),
            showLatency = prefs.getBoolean("showLatency", defaults.showLatency),
            speakTranslations = prefs.getBoolean("speakTranslations", defaults.speakTranslations),
            autoUpdate = prefs.getBoolean("autoUpdate", defaults.autoUpdate),
            relayUrl = prefs.getString("relayUrl", defaults.relayUrl)!!,
            relayToken = prefs.getString("relayToken", defaults.relayToken)!!,
            codeMixHindi = prefs.getBoolean("codeMixHindi", defaults.codeMixHindi),
            naturalEnglishVoice = prefs.getBoolean("naturalEnglishVoice", defaults.naturalEnglishVoice),
            handsFree = prefs.getBoolean("handsFree", defaults.handsFree),
            captionScale = prefs.getFloat("captionScale", defaults.captionScale),
            homeCurrency = prefs.getString("homeCurrency", defaults.homeCurrency)!!,
            cameraAutoHold = prefs.getBoolean("cameraAutoHold", defaults.cameraAutoHold),
            cameraOnlineText = prefs.getBoolean("cameraOnlineText", defaults.cameraOnlineText),
        )
    }

    private fun save(s: Settings) = prefs.edit {
        putString("near", s.pair.near.code)
        putString("far", s.pair.far.code)
        putInt("endSilenceMs", s.endSilenceMs)
        putInt("maxTurnSeconds", s.maxTurnSeconds)
        s.asrModel.forEach { (lang, id) -> putString("asr_${lang.code}", id) }
        putBoolean("showLatency", s.showLatency)
        putBoolean("speakTranslations", s.speakTranslations)
        putBoolean("autoUpdate", s.autoUpdate)
        putString("relayUrl", s.relayUrl.trim())
        putString("relayToken", s.relayToken.trim())
        putBoolean("codeMixHindi", s.codeMixHindi)
        putBoolean("naturalEnglishVoice", s.naturalEnglishVoice)
        putBoolean("handsFree", s.handsFree)
        putFloat("captionScale", s.captionScale)
        putString("homeCurrency", s.homeCurrency)
        putBoolean("cameraAutoHold", s.cameraAutoHold)
        putBoolean("cameraOnlineText", s.cameraOnlineText)
    }
}
