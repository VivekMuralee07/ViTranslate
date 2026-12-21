package com.vitranslate.ui.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vitranslate.AppContainer
import com.vitranslate.audio.MicRecorder
import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Side
import com.vitranslate.models.ModelCatalog
import com.vitranslate.pipeline.ConversationEngine
import com.vitranslate.pipeline.EngineConfig
import com.vitranslate.pipeline.Line

class ConversationViewModel(private val c: AppContainer) : ViewModel() {
    private val settings = c.settings.current
    val pair: LanguagePair = settings.pair
    val showLatency = settings.showLatency
    val captionScale = settings.captionScale
    private val recogniserSpecs = listOf(pair.near, pair.far).associateWith {
        ModelCatalog.recogniserFor(it, pair, settings.asrModel, c.device.tier)
    }
    /** Hands-free needs a Whisper model for language detection; null until it is on the phone. */
    private val languageIdSpec = ModelCatalog.languageIdFor(recogniserSpecs.values)
        .takeIf(c.modelStore::isInstalled)

    private val engine = ConversationEngine(
        config = EngineConfig(
            pair = pair,
            vadModel = ModelCatalog.sileroVad,
            recognisers = recogniserSpecs,
            punctuation = recogniserSpecs.mapNotNull { (lang, spec) ->
                ModelCatalog.punctuationFor(lang, spec)?.takeIf(c.modelStore::isInstalled)?.let { lang to it }
            }.toMap(),
            languageId = languageIdSpec,
            handsFree = settings.handsFree && languageIdSpec != null,
            endSilenceMs = settings.endSilenceMs,
            maxTurnSeconds = settings.maxTurnSeconds,
            speakTranslations = settings.speakTranslations,
            relayUrl = settings.relayUrl,
            relayToken = settings.relayToken,
            codeMixHindi = settings.codeMixHindi,
        ),
        scope = viewModelScope,
        factory = c.recognizerFactory,
        translator = c.translator,
        speaker = c.voices,
        session = c.transcripts.newSession(pair),
        releaseScope = c.appScope,
        mic = MicRecorder(c.app, ConversationEngine.CHUNK_MS),
        relay = c.relay,
    )

    val state = engine.state
    val updates = c.updates.state

    init {
        engine.load()
    }

    fun onTalk(side: Side) = engine.onTalkPressed(side)

    /** Online mode is per conversation and starts off each time. */
    fun toggleOnline() = engine.setOnline(!state.value.online)

    /**
     * Switches hands-free on or off and remembers the choice. Returns false when the
     * language-detection pack has to be downloaded first.
     */
    fun toggleHandsFree(): Boolean {
        val on = !state.value.handsFree
        c.settings.update { it.copy(handsFree = on) }
        if (on && !state.value.handsFreeAvailable) return false
        engine.setHandsFree(on)
        return true
    }

    /** Replays a line in the language of the person looking at it. */
    fun replay(line: Line, viewer: Side) = engine.speakLine(line, inTarget = line.side != viewer)

    override fun onCleared() {
        engine.close()
    }
}
