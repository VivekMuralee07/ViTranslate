package com.vitranslate.ui.phrases

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vitranslate.AppContainer
import com.vitranslate.core.ChineseScript
import com.vitranslate.core.Language
import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Side
import com.vitranslate.data.PhraseEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PhraseResult(
    val source: Language,
    val target: Language,
    val sourceText: String,
    val translatedText: String,
    /** Already a saved card, so there is nothing to save. */
    val saved: Boolean,
)

data class PhrasesState(
    val pair: LanguagePair,
    /** Whose words are being typed: the owner (NEAR) by default. */
    val writer: Side = Side.NEAR,
    val input: String = "",
    val busy: Boolean = false,
    val result: PhraseResult? = null,
    val error: String? = null,
) {
    val source: Language get() = pair.languageOf(writer)
    val target: Language get() = pair.languageOf(pair.otherSide(writer))
}

/** The text fallback: type a sentence or pick a phrase card, then show or play the translation. */
class PhrasesViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(PhrasesState(pair = c.settings.current.pair))
    val state: StateFlow<PhrasesState> = _state.asStateFlow()

    private val writerLanguage = MutableStateFlow(_state.value.source)

    @OptIn(ExperimentalCoroutinesApi::class)
    val saved: StateFlow<List<PhraseEntity>> = writerLanguage
        .flatMapLatest { c.phrases.phrases(it.code) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onInput(text: String) = _state.update { it.copy(input = text, error = null) }

    fun switchWriter() {
        _state.update { it.copy(writer = it.pair.otherSide(it.writer), input = "", result = null, error = null) }
        writerLanguage.value = _state.value.source
    }

    fun translateInput() = translate(_state.value.input.trim(), savedId = null)

    fun usePhrase(text: String, savedId: Long?) = translate(text, savedId)

    private fun translate(text: String, savedId: Long?) {
        if (text.isBlank()) return
        val s = _state.value
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            runCatching {
                val raw = c.translator.translate(text, s.source, s.target)
                ChineseScript.forReader(raw, s.target)
            }.onSuccess { translated ->
                val isSaved = savedId != null || c.phrases.count(s.source.code, text) > 0
                savedId?.let { c.phrases.markUsed(it, System.currentTimeMillis()) }
                _state.update {
                    it.copy(busy = false, result = PhraseResult(s.source, s.target, text, translated, isSaved))
                }
            }.onFailure { e ->
                _state.update { it.copy(busy = false, error = e.message ?: "Could not translate") }
            }
        }
    }

    fun play() {
        val r = _state.value.result ?: return
        viewModelScope.launch { c.voices.speak(r.translatedText, r.target) }
    }

    fun saveResult() {
        val r = _state.value.result ?: return
        viewModelScope.launch {
            if (c.phrases.count(r.source.code, r.sourceText) == 0) {
                c.phrases.insert(PhraseEntity(language = r.source.code, text = r.sourceText, createdAt = System.currentTimeMillis()))
            }
            _state.update { it.copy(result = r.copy(saved = true)) }
        }
    }

    fun delete(phrase: PhraseEntity) {
        viewModelScope.launch { c.phrases.delete(phrase.id) }
    }

    fun clearResult() = _state.update { it.copy(result = null) }

    override fun onCleared() {
        c.voices.stop()
    }
}
