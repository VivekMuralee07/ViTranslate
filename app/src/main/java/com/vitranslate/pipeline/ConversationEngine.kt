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
import com.vitranslate.tts.Speaker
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
)

data class EngineConfig(
    val pair: LanguagePair,
    val vadModel: ModelSpec,
    val recognisers: Map<Language, ModelSpec>,
    val endSilenceMs: Int,
    val maxTurnSeconds: Int,
    val speakTranslations: Boolean,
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
    private val speaker: Speaker,
    private val session: TranscriptRepository.Session,
    /** Outlives [scope], so native models are freed after the screen's scope is cancelled. */
    private val releaseScope: CoroutineScope,
    private val mic: MicRecorder,
) {
    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private var vad: VoiceDetector? = null
    private val recognisers = mutableMapOf<Language, Recognizer>()
    private var turnJob: Job? = null
    private var speakJob: Job? = null
    private val stopRequested = AtomicBoolean(false)
    private var nextLineId = 1L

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
                startTurn(side)
            }
            Phase.READY -> startTurn(side)
            else -> Unit
        }
    }

    private fun startTurn(side: Side) {
        val lang = config.pair.languageOf(side)
        val recogniser = recognisers[lang] ?: return
        val detector = vad ?: return
        stopRequested.set(false)
        _state.update { it.copy(phase = Phase.LISTENING, activeSide = side, partial = "", message = null) }

        turnJob = scope.launch(Dispatchers.Default) {
            var partialJob: Job? = null
            try {
                recogniser.begin()
                detector.reset()
                val turn = TurnEndDetector(config.endSilenceMs, config.maxTurnSeconds * 1000)
                var lastSpeechAt = SystemClock.elapsedRealtime()
                var end: TurnEnd? = null

                if (!recogniser.partialIsCheap) {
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
                    val level = AudioLevel.of(chunk)
                    _state.update { if (it.phase == Phase.LISTENING) it.copy(level = level) else it }
                    val speaking = detector.accept(chunk)
                    if (speaking) lastSpeechAt = SystemClock.elapsedRealtime()
                    if (recogniser.partialIsCheap) {
                        val p = ChineseScript.forReader(TextCleanup.clean(recogniser.partial()), lang)
                        _state.update { it.copy(partial = p) }
                    }
                    end = turn.update(speaking, chunk.size * 1000 / MicRecorder.SAMPLE_RATE)
                    emit(Unit)
                    end == null && !stopRequested.get()
                }.collect()
                // Mic is closed here.
                partialJob?.cancel()
                if (stopRequested.get() && !turn.heardSpeech) lastSpeechAt = SystemClock.elapsedRealtime()

                if (end == TurnEnd.NO_SPEECH) {
                    finishTurn(message = "No speech heard")
                    return@launch
                }

                _state.update { it.copy(phase = Phase.RECOGNISING, level = 0f) }
                // Recognisers write Simplified Chinese; translate that, show Traditional where the reader needs it.
                val recognised = TextCleanup.clean(recogniser.finish())
                val text = ChineseScript.forReader(recognised, lang)
                val recognisedAt = SystemClock.elapsedRealtime()
                if (text.isBlank()) {
                    finishTurn(message = "Didn't catch that, try again")
                    return@launch
                }

                _state.update { it.copy(phase = Phase.TRANSLATING, partial = text) }
                val target = config.pair.languageOf(config.pair.otherSide(side))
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
                    cutAtMaxLength = end == TurnEnd.MAX_LENGTH,
                )
                _state.update { it.copy(lines = it.lines + line, partial = "") }
                Log.i(TAG, "turn ${line.id}: asr=${latency.recognitionMs}ms mt=${latency.translationMs}ms")
                session.add(side, text, translated, latency.recognitionMs, latency.translationMs)

                if (config.speakTranslations) {
                    speakLine(line, inTarget = true, measureFrom = lastSpeechAt)
                } else {
                    finishTurn()
                }
            } catch (e: CancellationException) {
                partialJob?.cancel()
                throw e
            } catch (e: SecurityException) {
                // The screen asks for the mic before the first turn, but it can be revoked later.
                partialJob?.cancel()
                finishTurn(message = "Microphone permission is needed")
            } catch (e: Throwable) {
                partialJob?.cancel()
                Log.e(TAG, "Turn failed", e)
                finishTurn(message = e.message ?: "Something went wrong")
            }
        }
    }

    /** Plays a line aloud: the translation by default, or the original with [inTarget] false. */
    fun speakLine(line: Line, inTarget: Boolean = true, measureFrom: Long? = null) {
        val phase = _state.value.phase
        if (phase == Phase.LISTENING || phase == Phase.RECOGNISING || phase == Phase.LOADING) return
        speakJob?.cancel()
        _state.update { it.copy(phase = Phase.SPEAKING, activeSide = null) }
        speakJob = scope.launch {
            val text = if (inTarget) line.translatedText else line.sourceText
            val lang = if (inTarget) line.target else line.source
            speaker.speak(text, lang, onStart = {
                if (measureFrom != null) {
                    val ms = SystemClock.elapsedRealtime() - measureFrom
                    Log.i(TAG, "turn ${line.id}: first sound at ${ms}ms")
                    _state.update { s ->
                        s.copy(lines = s.lines.map {
                            if (it.id == line.id) it.copy(latency = it.latency?.copy(firstSoundMs = ms)) else it
                        })
                    }
                }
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
    }
}
