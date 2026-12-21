package com.vitranslate.pipeline

import android.os.SystemClock
import android.util.Log
import com.vitranslate.audio.MicRecorder
import com.vitranslate.core.ChineseScript
import com.vitranslate.core.Language
import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Side
import com.vitranslate.data.TranscriptRepository
import com.vitranslate.models.ModelSpec
import com.vitranslate.speech.Recognizer
import com.vitranslate.speech.RecognizerFactory
import com.vitranslate.speech.TextCleanup
import com.vitranslate.speech.TurnEnd
import com.vitranslate.speech.TurnEndDetector
import com.vitranslate.speech.VoiceDetector
import com.vitranslate.translate.TextTranslator
import com.vitranslate.online.RelayClient
import com.vitranslate.online.RelayEvent
import com.vitranslate.online.RelayTurn
import com.vitranslate.online.OnlineRoute
import com.vitranslate.audio.PcmPlayer
import com.vitranslate.tts.SpeechOutput
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

enum class Phase { LOADING, READY, LISTENING, RECOGNISING, TRANSLATING, SPEAKING, FAILED }

/** Latency of one turn, all measured from the moment the speaker stopped talking. */
data class TurnLatency(
    val recognitionMs: Long,
    val translationMs: Long,
    val firstSoundMs: Long? = null,
) {
    val captionMs get() = recognitionMs + translationMs
}

data class Line(
    val id: Long,
    val side: Side,
    val source: Language,
    val target: Language,
    val sourceText: String,
    val translatedText: String,
    val latency: TurnLatency?,
    val cutAtMaxLength: Boolean = false,
    /** Translated by the online service rather than on the phone. */
    val online: Boolean = false,
)

data class EngineState(
    val phase: Phase = Phase.LOADING,
    val activeSide: Side? = null,
    /** Words recognised so far in the current turn, shown greyed out. */
    val partial: String = "",
    /** Mic loudness for the current chunk, 0..1, for the listening animation. */
    val level: Float = 0f,
    val lines: List<Line> = emptyList(),
    val message: String? = null,
    /** A relay is set up in Settings, so online mode can be switched on. */
    val onlineAvailable: Boolean = false,
    /** Online mode is on for this conversation. */
    val online: Boolean = false,
)

data class EngineConfig(
    val pair: LanguagePair,
    val vadModel: ModelSpec,
    val recognisers: Map<Language, ModelSpec>,
    val endSilenceMs: Int,
    val maxTurnSeconds: Int,
    val speakTranslations: Boolean,
    val relayUrl: String = "",
    val relayToken: String = "",
    val codeMixHindi: Boolean = false,
)

/**
 * The offline pipeline for one conversation: mic → voice detection → recognition →
 * translation → speech. One turn runs at a time; the mic is closed while the phone
 * speaks, so the app never translates its own voice.
 */
class ConversationEngine(
    private val config: EngineConfig,
    private val scope: CoroutineScope,
    private val factory: RecognizerFactory,
    private val translator: TextTranslator,
    private val speaker: SpeechOutput,
    private val session: TranscriptRepository.Session,
    /** Outlives [scope], so native models are freed after the screen's scope is cancelled. */
    private val releaseScope: CoroutineScope,
    private val mic: MicRecorder,
    /** Null when online mode is unavailable, e.g. in tests. */
    private val relay: RelayClient? = null,
) {
    private val _state = MutableStateFlow(
        EngineState(onlineAvailable = relay != null && config.relayUrl.isNotBlank() && config.relayToken.isNotBlank()),
    )
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private var vad: VoiceDetector? = null
    private val recognisers = mutableMapOf<Language, Recognizer>()
    private var turnJob: Job? = null
    private var speakJob: Job? = null
    private val stopRequested = AtomicBoolean(false)
    private var nextLineId = 1L
    private val slowRecognition = SlowRecognitionAdvisor()

    fun load() {
        scope.launch(Dispatchers.Default) {
            try {
                vad = factory.createVoiceDetector(config.vadModel)
                for (lang in listOf(config.pair.near, config.pair.far).distinct()) {
                    val spec = config.recognisers.getValue(lang)
                    _state.update { it.copy(message = "Loading ${lang.englishName} speech model…") }
                    recognisers[lang] = factory.create(spec, lang)
                }
                _state.update { it.copy(phase = Phase.READY, message = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Model load failed", e)
                _state.update { it.copy(phase = Phase.FAILED, message = "Could not load models: ${e.message}") }
            }
        }
    }

    /** The talk button: starts a turn, or ends the current one early if pressed again. */
    fun onTalkPressed(side: Side) {
        val s = _state.value
        when (s.phase) {
            Phase.LISTENING -> if (s.activeSide == side) stopRequested.set(true)
            Phase.SPEAKING -> {
                // Someone started talking: cut the phone's voice off and listen.
                speakJob?.cancel()
                speaker.stop()
                if (s.activeSide != null) turnJob?.cancel() // online speech still playing in the turn
                startTurn(side)
            }
            Phase.READY -> startTurn(side)
            else -> Unit
        }
    }

    /** Online mode for this conversation: chosen by the owner, never switched on silently. */
    fun setOnline(on: Boolean) {
        _state.update { it.copy(online = on && it.onlineAvailable) }
    }

    private fun startTurn(side: Side) {
        val lang = config.pair.languageOf(side)
        val target = config.pair.languageOf(config.pair.otherSide(side))
        val recogniser = recognisers[lang] ?: return
        val detector = vad ?: return
        stopRequested.set(false)
        _state.update { it.copy(phase = Phase.LISTENING, activeSide = side, partial = "", message = null) }

        turnJob = scope.launch(Dispatchers.Default) {
            var partialJob: Job? = null
            val online = if (_state.value.online) OnlineTurn(openRelay(lang, target), lang) else null
            try {
                recogniser.begin()
                detector.reset()
                val turn = TurnEndDetector(config.endSilenceMs, config.maxTurnSeconds * 1000)
                var lastSpeechAt = SystemClock.elapsedRealtime()
                var end: TurnEnd? = null

                if (online != null) {
                    // Captions come from the online service; the local recogniser only keeps the audio in case it fails.
                    partialJob = launch { online.collect() }
                } else if (!recogniser.partialIsCheap) {
                    partialJob = launch {
                        while (isActive) {
                            delay(SLOW_PARTIAL_INTERVAL_MS)
                            val p = ChineseScript.forReader(TextCleanup.clean(recogniser.partial()), lang)
                            _state.update { if (it.phase == Phase.LISTENING) it.copy(partial = p) else it }
                        }
                    }
                }

                mic.chunks().transformWhile { chunk ->
                    recogniser.accept(chunk)
                    online?.relay?.send(PcmPlayer.floatToPcm16(chunk))
                    val level = AudioLevel.of(chunk)
                    _state.update { if (it.phase == Phase.LISTENING) it.copy(level = level) else it }
                    val speaking = detector.accept(chunk)
                    if (speaking) lastSpeechAt = SystemClock.elapsedRealtime()
                    if (online == null && recogniser.partialIsCheap) {
                        val p = ChineseScript.forReader(TextCleanup.clean(recogniser.partial()), lang)
                        _state.update { it.copy(partial = p) }
                    }
                    end = turn.update(speaking, chunk.size * 1000 / MicRecorder.SAMPLE_RATE)
                    emit(Unit)
                    end == null && !stopRequested.get()
                }.collect()
                // Mic is closed here.
                if (online == null) partialJob?.cancel()
                if (stopRequested.get() && !turn.heardSpeech) lastSpeechAt = SystemClock.elapsedRealtime()

                if (end == TurnEnd.NO_SPEECH) {
                    partialJob?.cancel()
                    online?.relay?.cancel()
                    finishTurn(message = "No speech heard")
                    return@launch
                }

                var fallbackNote: String? = null
                if (online != null) {
                    val failure = completeOnline(online, side, lang, target, lastSpeechAt, end == TurnEnd.MAX_LENGTH)
                    partialJob?.cancel()
                    if (failure == null) return@launch
                    fallbackNote = "$failure. Translated offline."
                }
                completeOffline(side, lang, target, recogniser, lastSpeechAt, end == TurnEnd.MAX_LENGTH, fallbackNote)
            } catch (e: CancellationException) {
                partialJob?.cancel()
                online?.relay?.cancel()
                throw e
            } catch (e: SecurityException) {
                // The screen asks for the mic before the first turn, but it can be revoked later.
                partialJob?.cancel()
                online?.relay?.cancel()
                finishTurn(message = "Microphone permission is needed")
            } catch (e: Throwable) {
                partialJob?.cancel()
                online?.relay?.cancel()
                Log.e(TAG, "Turn failed", e)
                finishTurn(message = e.message ?: "Something went wrong")
            }
        }
    }

    private fun openRelay(source: Language, target: Language): RelayTurn? {
        val client = relay ?: return null
        if (config.relayUrl.isBlank() || config.relayToken.isBlank()) return null
        return runCatching {
            client.startTurn(
                config.relayUrl, config.relayToken, source, target,
                OnlineRoute.providerFor(source, target, config.codeMixHindi),
            )
        }.onFailure { Log.w(TAG, "Relay start failed", it) }.getOrNull()
    }

    /** Collects one online turn's replies: captions as they come, translated speech for playing. */
    private inner class OnlineTurn(val relay: RelayTurn?, private val lang: Language) {
        val source = StringBuilder()
        val translation = StringBuilder()
        val audio = Channel<ByteArray>(Channel.UNLIMITED)
        val finished = CompletableDeferred<String?>() // null on success, else why it failed

        suspend fun collect() {
            val r = relay ?: run {
                finished.complete("Online mode is not set up")
                return
            }
            r.events.collect { e ->
                when (e) {
                    is RelayEvent.Source -> {
                        source.append(e.text)
                        val p = ChineseScript.forReader(TextCleanup.clean(source.toString()), lang)
                        _state.update { if (it.activeSide != null) it.copy(partial = p) else it }
                    }
                    is RelayEvent.Translation -> translation.append(e.text)
                    is RelayEvent.Audio -> audio.trySend(e.pcm16)
                    RelayEvent.Done -> finished.complete(null)
                    is RelayEvent.Failed -> finished.complete(e.message)
                }
            }
            finished.complete("The relay stopped answering")
        }
    }

    /**
     * Waits for the online translation, playing its speech as it arrives. Returns null when the
     * turn is complete, or the reason it failed so the caller can translate offline instead.
     */
    private suspend fun completeOnline(
        online: OnlineTurn,
        side: Side,
        lang: Language,
        target: Language,
        lastSpeechAt: Long,
        cut: Boolean,
    ): String? = coroutineScope {
        val relayTurn = online.relay ?: return@coroutineScope "Online mode is not set up"
        relayTurn.end()
        _state.update { it.copy(phase = Phase.TRANSLATING, level = 0f) }

        var firstSoundAt: Long? = null
        val lineId = nextLineId++
        val player = if (config.speakTranslations) launch(Dispatchers.IO) {
            var p: PcmPlayer? = null
            try {
                for (chunk in online.audio) {
                    if (p == null) {
                        p = PcmPlayer(RelayEvent.AUDIO_SAMPLE_RATE)
                        firstSoundAt = SystemClock.elapsedRealtime()
                        _state.update { it.copy(phase = Phase.SPEAKING) }
                    }
                    p.writePcm16(chunk)
                }
                p?.drain()
            } finally {
                p?.stop()
                p?.release()
            }
        } else null

        val failure = withTimeoutOrNull(ONLINE_TIMEOUT_MS) { online.finished.await() } ?: "The online service took too long"
        online.audio.close()
        val doneAt = SystemClock.elapsedRealtime()
        val translated = ChineseScript.forReader(TextCleanup.clean(online.translation.toString()), target)
        if (failure != null || translated.isBlank()) {
            player?.cancel()
            relayTurn.cancel()
            nextLineId--
            return@coroutineScope failure ?: "No translation came back"
        }

        val heard = ChineseScript.forReader(TextCleanup.clean(online.source.toString()), lang)
        val latency = TurnLatency(recognitionMs = doneAt - lastSpeechAt, translationMs = 0)
        val line = Line(
            id = lineId, side = side, source = lang, target = target,
            sourceText = heard.ifBlank { "…" }, translatedText = translated,
            latency = latency, cutAtMaxLength = cut, online = true,
        )
        _state.update { it.copy(lines = it.lines + line, partial = "") }
        session.add(side, line.sourceText, translated, latency.recognitionMs, null, online = true)
        Log.i(TAG, "turn ${line.id}: online, text at ${latency.recognitionMs}ms")

        if (player == null) {
            finishTurn()
            return@coroutineScope null
        }
        // Speech the service sent is playing; if it sent none (Sarvam), use the phone's voice.
        player.join()
        val firstSound = firstSoundAt
        if (firstSound != null) {
            recordFirstSound(line.id, firstSound - lastSpeechAt)
            _state.update { if (it.phase == Phase.SPEAKING) it.copy(phase = Phase.READY, activeSide = null) else it }
        } else {
            _state.update { it.copy(phase = Phase.READY, activeSide = null) }
            speakLine(line, inTarget = true, measureFrom = lastSpeechAt)
        }
        null
    }

    private suspend fun completeOffline(
        side: Side,
        lang: Language,
        target: Language,
        recogniser: Recognizer,
        lastSpeechAt: Long,
        cut: Boolean,
        note: String?,
    ) {
        _state.update { it.copy(phase = Phase.RECOGNISING, level = 0f) }
        // Recognisers write Simplified Chinese; translate that, show Traditional where the reader needs it.
        val recognised = TextCleanup.clean(recogniser.finish())
        val text = ChineseScript.forReader(recognised, lang)
        val recognisedAt = SystemClock.elapsedRealtime()
        if (text.isBlank()) {
            finishTurn(message = note ?: "Didn't catch that, try again")
            return
        }
        val slowNote = slowRecognition.record(lang, recognisedAt - lastSpeechAt, config.recognisers.getValue(lang))

        _state.update { it.copy(phase = Phase.TRANSLATING, partial = text) }
        val translated = ChineseScript.forReader(translator.translate(recognised, lang, target), target)
        val translatedAt = SystemClock.elapsedRealtime()

        val latency = TurnLatency(
            recognitionMs = recognisedAt - lastSpeechAt,
            translationMs = translatedAt - recognisedAt,
        )
        val line = Line(
            id = nextLineId++,
            side = side,
            source = lang,
            target = target,
            sourceText = text,
            translatedText = translated,
            latency = latency,
            cutAtMaxLength = cut,
        )
        _state.update { it.copy(lines = it.lines + line, partial = "", message = note ?: slowNote) }
        Log.i(TAG, "turn ${line.id}: asr=${latency.recognitionMs}ms mt=${latency.translationMs}ms")
        session.add(side, text, translated, latency.recognitionMs, latency.translationMs)

        if (config.speakTranslations) {
            speakLine(line, inTarget = true, measureFrom = lastSpeechAt, keepMessage = true)
        } else {
            finishTurn(message = note ?: slowNote)
        }
    }

    private fun recordFirstSound(lineId: Long, ms: Long) {
        Log.i(TAG, "turn $lineId: first sound at ${ms}ms")
        _state.update { s ->
            s.copy(lines = s.lines.map {
                if (it.id == lineId) it.copy(latency = it.latency?.copy(firstSoundMs = ms)) else it
            })
        }
    }

    /** Plays a line aloud: the translation by default, or the original with [inTarget] false. */
    fun speakLine(line: Line, inTarget: Boolean = true, measureFrom: Long? = null, keepMessage: Boolean = false) {
        val phase = _state.value.phase
        if (phase == Phase.LISTENING || phase == Phase.RECOGNISING || phase == Phase.LOADING) return
        speakJob?.cancel()
        _state.update { it.copy(phase = Phase.SPEAKING, activeSide = null, message = if (keepMessage) it.message else null) }
        speakJob = scope.launch {
            val text = if (inTarget) line.translatedText else line.sourceText
            val lang = if (inTarget) line.target else line.source
            speaker.speak(text, lang, onStart = {
                if (measureFrom != null) recordFirstSound(line.id, SystemClock.elapsedRealtime() - measureFrom)
            })
            _state.update { if (it.phase == Phase.SPEAKING) it.copy(phase = Phase.READY) else it }
        }
    }

    private fun finishTurn(message: String? = null) {
        _state.update { it.copy(phase = Phase.READY, activeSide = null, partial = "", level = 0f, message = message) }
    }

    fun close() {
        turnJob?.cancel()
        speakJob?.cancel()
        speaker.stop()
        // Release native models off the main thread once any running turn has stopped.
        val job = turnJob
        releaseScope.launch(Dispatchers.Default) {
            job?.join()
            recognisers.values.forEach { it.close() }
            recognisers.clear()
            vad?.close()
            vad = null
        }
    }

    companion object {
        private const val TAG = "ConversationEngine"
        const val CHUNK_MS = 100
        private const val SLOW_PARTIAL_INTERVAL_MS = 1500L
        /** From the end of speech to the last of the online translation. */
        private const val ONLINE_TIMEOUT_MS = 20_000L
    }
}
