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

    private val engine = ConversationEngine(
        config = EngineConfig(
            pair = pair,
            vadModel = ModelCatalog.sileroVad,
            recognisers = listOf(pair.near, pair.far).associateWith {
                ModelCatalog.recogniserFor(it, settings.asrModel, c.device.tier)
            },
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

    /** Replays a line in the language of the person looking at it. */
    fun replay(line: Line, viewer: Side) = engine.speakLine(line, inTarget = line.side != viewer)

    override fun onCleared() {
        engine.close()
    }
}
