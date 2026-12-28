package com.vitranslate.ui.text

import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vitranslate.AppContainer
import com.vitranslate.core.ChineseScript
import com.vitranslate.core.Language
import com.vitranslate.core.Side
import com.vitranslate.data.PhraseEntity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** A finished translation, kept on the phone for the Recent list. */
data class RecentTranslation(val from: Language, val to: Language, val source: String, val translated: String) {
    fun toJson(): JSONObject = JSONObject().put("from", from.code).put("to", to.code).put("source", source).put("translated", translated)

    companion object {
        fun fromJson(o: JSONObject): RecentTranslation? {
            val from = Language.entries.firstOrNull { it.code == o.optString("from") } ?: return null
            val to = Language.entries.firstOrNull { it.code == o.optString("to") } ?: return null
            return RecentTranslation(from, to, o.optString("source"), o.optString("translated"))
        }
    }
}

data class TextState(
    val from: Language,
    val to: Language,
    val input: String = "",
    /** The translation of [input], or null while there is none yet. */
    val translated: String? = null,
    val translating: Boolean = false,
    /** A translation model being fetched for the first time. */
    val downloading: Language? = null,
    val error: String? = null,
    /** The typed sentence is already a phrase card. */
    val saved: Boolean = false,
    val recent: List<RecentTranslation> = emptyList(),
    /** Online mode is set up, so a translation can be explained. */
    val online: Boolean = false,
    /** "What does this really say?" for the translation on screen. */
    val meaning: MeaningUi? = null,
) {
    val hasInput: Boolean get() = input.isNotBlank()

    /** The explanation, only while it still belongs to the translation on screen. */
    val currentMeaning: MeaningUi? get() = meaning?.takeIf { it.translation == translated }
}

/** An explanation being fetched (both null), shown, or failed. */
data class MeaningUi(val translation: String, val meaning: com.vitranslate.online.Meaning? = null, val error: String? = null)

/**
 * The Text page: type, paste or say something and read its translation as you go. The two
 * languages are the conversation's pair; the arrow only turns the direction round here.
 */
class TextTranslateViewModel(private val c: AppContainer) : ViewModel() {
    private val prefs = c.app.getSharedPreferences("text_translate", Context.MODE_PRIVATE)
    private var reversed = prefs.getBoolean("reversed", false)
    private val _state = MutableStateFlow(
        directed(TextState(c.settings.current.pair.near, c.settings.current.pair.far, recent = loadRecent(), online = c.settings.current.relayConfigured))
    )
    val state: StateFlow<TextState> = _state.asStateFlow()
    private var translateJob: Job? = null
    private var keepJob: Job? = null

    init {
        viewModelScope.launch {
            c.settings.settings.collect { settings ->
                _state.update { it.copy(online = settings.relayConfigured) }
                val before = _state.value
                val next = directed(before)
                if (next.from != before.from || next.to != before.to) {
                    _state.value = next.copy(translated = null)
                    schedule(0)
                }
            }
        }
    }

    private fun directed(s: TextState): TextState {
        val pair = c.settings.current.pair
        return if (reversed) s.copy(from = pair.far, to = pair.near) else s.copy(from = pair.near, to = pair.far)
    }

    fun onInput(text: String) {
        _state.update { it.copy(input = text, error = null, translated = if (text.isBlank()) null else it.translated) }
        schedule(TYPING_PAUSE_MS)
    }

    /** Text that arrived whole (speech or paste) is translated at once. */
    fun onWholeInput(text: String) {
        _state.update { it.copy(input = text, error = null) }
        schedule(0)
    }

    fun clear() {
        keep()
        translateJob?.cancel()
        _state.update { it.copy(input = "", translated = null, translating = false, error = null, saved = false) }
    }

    fun swap() {
        keep()
        reversed = !reversed
        prefs.edit { putBoolean("reversed", reversed) }
        val s = _state.value
        val nextInput = s.translated ?: ""
        _state.value = directed(s).copy(input = nextInput, translated = if (nextInput.isBlank()) null else s.input.ifBlank { null })
        schedule(0)
    }

    fun setFrom(language: Language) = setLanguage(if (reversed) Side.FAR else Side.NEAR, language)

    fun setTo(language: Language) = setLanguage(if (reversed) Side.NEAR else Side.FAR, language)

    /** The pair is shared with conversations; picking the other side's language swaps them. */
    private fun setLanguage(side: Side, language: Language) {
        c.settings.update { it.copy(pair = it.pair.with(side, language)) }
    }

    private fun schedule(delayMs: Long) {
        translateJob?.cancel()
        val text = _state.value.input.trim()
        if (text.isEmpty()) {
            _state.update { it.copy(translating = false, translated = null, saved = false) }
            return
        }
        translateJob = viewModelScope.launch {
            delay(delayMs)
            translate(text)
        }
    }

    private suspend fun translate(text: String) {
        val s = _state.value
        _state.update { it.copy(translating = true, error = null) }
        try {
            for (language in listOf(s.from, s.to)) {
                if (!c.translator.isDownloaded(language)) {
                    _state.update { it.copy(downloading = language) }
                    c.translator.download(language)
                }
            }
            _state.update { it.copy(downloading = null) }
            val translated = ChineseScript.forReader(c.translator.translate(text, s.from, s.to), s.to)
            val saved = c.phrases.count(s.from.code, text) > 0
            if (_state.value.input.trim() != text) return
            _state.update { it.copy(translated = translated, translating = false, saved = saved) }
            keepJob?.cancel()
            keepJob = viewModelScope.launch {
                delay(KEEP_AFTER_MS)
                keep()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val wasDownloading = _state.value.downloading
            _state.update {
                it.copy(
                    translating = false,
                    downloading = null,
                    error = if (wasDownloading != null) {
                        "Couldn't download ${wasDownloading.englishName}. Check the connection and try again."
                    } else {
                        e.message ?: "Couldn't translate that."
                    },
                )
            }
        }
    }

    fun retry() = schedule(0)

    /** Asks Gemini, through the relay, what the translation really says and how it comes across. */
    fun explain() {
        val s = _state.value
        val translated = s.translated ?: return
        val settings = c.settings.current
        if (!settings.relayConfigured) {
            _state.update { it.copy(meaning = MeaningUi(translated, error = "Explaining needs online mode. Add your relay in Settings → Online.")) }
            return
        }
        _state.update { it.copy(meaning = MeaningUi(translated)) }
        viewModelScope.launch {
            val result = runCatching {
                c.vision.meaning(settings.relayUrl, settings.relayToken, s.input.trim(), translated, s.from, s.to)
            }
            _state.update {
                if (it.meaning?.translation != translated) it
                else it.copy(meaning = MeaningUi(translated, result.getOrNull(), result.exceptionOrNull()?.let { e -> e.message ?: "Couldn't explain it." }))
            }
        }
    }

    fun closeMeaning() = _state.update { it.copy(meaning = null) }

    /** Adds what is on screen to Recent, replacing the shorter versions typed on the way. */
    private fun keep() {
        keepJob?.cancel()
        val s = _state.value
        val translated = s.translated ?: return
        val source = s.input.trim()
        if (source.isEmpty()) return
        val item = RecentTranslation(s.from, s.to, source, translated)
        val rest = s.recent.filterNot { r -> r.from == s.from && r.to == s.to && (source.startsWith(r.source) || r.source == source) }
        val recent = (listOf(item) + rest).take(MAX_RECENT)
        _state.update { it.copy(recent = recent) }
        saveRecent(recent)
    }

    fun useRecent(r: RecentTranslation) {
        keep()
        val pair = c.settings.current.pair
        when {
            r.from == pair.near && r.to == pair.far -> reversed = false
            r.from == pair.far && r.to == pair.near -> reversed = true
            else -> {
                reversed = false
                c.settings.update { it.copy(pair = com.vitranslate.core.LanguagePair(r.from, r.to)) }
            }
        }
        prefs.edit { putBoolean("reversed", reversed) }
        _state.value = directed(_state.value).copy(input = r.source, translated = r.translated, error = null)
        schedule(0)
    }

    fun removeRecent(r: RecentTranslation) {
        val recent = _state.value.recent - r
        _state.update { it.copy(recent = recent) }
        saveRecent(recent)
    }

    fun clearRecent() {
        _state.update { it.copy(recent = emptyList()) }
        saveRecent(emptyList())
    }

    fun speak(text: String, language: Language) {
        viewModelScope.launch { c.voices.speak(text, language) }
    }

    fun save() {
        val s = _state.value
        val text = s.input.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            if (c.phrases.count(s.from.code, text) == 0) {
                c.phrases.insert(PhraseEntity(language = s.from.code, text = text, createdAt = System.currentTimeMillis()))
            }
            _state.update { it.copy(saved = true) }
        }
        keep()
    }

    /** Copying, sharing and showing count as finishing a translation. */
    fun used() = keep()

    private fun loadRecent(): List<RecentTranslation> = runCatching {
        val a = JSONArray(prefs.getString("recent", "[]"))
        (0 until a.length()).mapNotNull { RecentTranslation.fromJson(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun saveRecent(list: List<RecentTranslation>) {
        prefs.edit { putString("recent", JSONArray(list.map { it.toJson() }).toString()) }
    }

    override fun onCleared() {
        keep()
        c.voices.stop()
    }

    companion object {
        const val TYPING_PAUSE_MS = 450L
        const val KEEP_AFTER_MS = 2_500L
        const val MAX_RECENT = 30
    }
}
