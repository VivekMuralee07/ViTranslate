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
import com.vitranslate.speech.LanguageIdentifier
import com.vitranslate.speech.Punctuator
import com.vitranslate.speech.Recognizer
import com.vitranslate.speech.Script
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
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
    /** The language-detection pack is on the phone, so hands-free mode can be switched on. */
    val handsFreeAvailable: Boolean = false,
    /** Hands-free: the phone listens all the time and works out who is speaking. */
    val handsFree: Boolean = false,
    /** Hands-free and someone is speaking right now. */
    val hearing: Boolean = false,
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
    /** Punctuation for languages whose recogniser writes none (English Zipformer). */
    val punctuation: Map<Language, ModelSpec> = emptyMap(),
    /** Whisper model for hands-free language detection; null when it isn't on the phone. */
    val languageId: ModelSpec? = null,
    /** Start the conversation hands-free. */
    val handsFree: Boolean = false,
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
        EngineState(
            onlineAvailable = relay != null && config.relayUrl.isNotBlank() && config.relayToken.isNotBlank(),
            handsFreeAvailable = config.languageId != null,
        ),
    )
    val state: StateFlow<EngineState> = _state.asStateFlow()

    private var vad: VoiceDetector? = null
    private val recognisers = mutableMapOf<Language, Recognizer>()
    private var turnJob: Job? = null
    private var speakJob: Job? = null
    private val stopRequested = AtomicBoolean(false)
    private var nextLineId = 1L
    private val slowRecognition = SlowRecognitionAdvisor()
    private val punctuators = mutableMapOf<Language, Punctuator>()
    private var languageId: LanguageIdentifier? = null
    private var handsFreeJob: Job? = null
    private var lastSide: Side? = null

    fun load() {
        scope.launch(Dispatchers.Default) {
            try {
                vad = factory.createVoiceDetector(config.vadModel)
                for (lang in listOf(config.pair.near, config.pair.far).distinct()) {
                    val spec = config.recognisers.getValue(lang)
                    _state.update { it.copy(message = "Loading ${lang.englishName} speech model…") }
                    recognisers[lang] = factory.create(spec, lang)
                }
                // Optional extras: the conversation works without them if they fail to load.
                config.punctuation.forEach { (lang, spec) ->
                    runCatching { factory.createPunctuator(spec) }
                        .onSuccess { punctuators[lang] = it }
                        .onFailure { Log.w(TAG, "Punctuation unavailable", it) }
                }
                _state.update { it.copy(phase = Phase.READY, message = null) }
                if (config.handsFree) launch(Dispatchers.Main) { setHandsFree(true) }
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
            Phase.LISTENING -> when {
                s.activeSide == side -> stopRequested.set(true)
                // Hands-free is waiting for anyone: a talk button still works, and listening resumes after.
                s.activeSide == null && s.handsFree -> {
                    val listening = handsFreeJob
                    handsFreeJob = null
                    scope.launch {
                        listening?.cancelAndJoin()
                        startTurn(side)
                        resumeHandsFreeAfter(turnJob)
                    }
                }
            }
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

    /** Hands-free mode: listen continuously and pick the speaker from the language they speak. */
    fun setHandsFree(on: Boolean) {
        val s = _state.value
        if (on && (config.languageId == null || s.handsFree)) return
        if (!on && !s.handsFree) return
        _state.update { it.copy(handsFree = on, hearing = false) }
        handsFreeJob?.cancel()
        handsFreeJob = null
        if (on) {
            startHandsFree()
        } else if (s.phase == Phase.LISTENING && s.activeSide == null) {
            finishTurn()
        }
    }

    private fun resumeHandsFreeAfter(job: Job?) {
        job?.invokeOnCompletion {
            scope.launch { if (_state.value.handsFree && handsFreeJob == null) startHandsFree() }
        }
    }

    private fun startHandsFree() {
        val spec = config.languageId ?: return
        handsFreeJob = scope.launch(Dispatchers.Default) {
            try {
                val lid = languageId ?: run {
                    _state.update { it.copy(message = "Loading language detection…") }
                    factory.createLanguageIdentifier(spec).also { languageId = it }
                }
                _state.update { if (it.message == "Loading language detection…") it.copy(message = null) else it }
                while (isActive && _state.value.handsFree) {
                    _state.first { it.phase == Phase.READY }
                    listenForAnyone(lid)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                _state.update { it.copy(handsFree = false) }
                finishTurn(message = "Microphone permission is needed")
            } catch (e: Throwable) {
                Log.e(TAG, "Hands-free failed", e)
                _state.update { it.copy(handsFree = false) }
                finishTurn(message = "Hands-free stopped: ${e.message}")
            }
        }
    }

    /** One hands-free turn: wait for speech, cut it at the pause, detect the language, translate. */
    private suspend fun listenForAnyone(lid: LanguageIdentifier) {
        val detector = vad ?: return
        detector.reset()
        val segmenter = SpeechSegmenter(config.endSilenceMs, config.maxTurnSeconds * 1000)
        _state.update { it.copy(phase = Phase.LISTENING, activeSide = null, partial = "", hearing = false) }
        var segment: SpeechSegmenter.Segment? = null
        var lastSpeechAt = SystemClock.elapsedRealtime()
        mic.chunks().transformWhile { chunk ->
            val speaking = detector.accept(chunk)
            if (speaking) lastSpeechAt = SystemClock.elapsedRealtime()
            segment = segmenter.accept(chunk, speaking, chunk.size * 1000 / MicRecorder.SAMPLE_RATE)
            val level = AudioLevel.of(chunk)
            _state.update {
                if (it.phase == Phase.LISTENING && it.activeSide == null) it.copy(level = level, hearing = segmenter.hearing) else it
            }
            emit(Unit)
            segment == null
        }.collect()
        val heard = segment ?: return
        _state.update { it.copy(phase = Phase.RECOGNISING, level = 0f, hearing = false) }
        val detected = lid.identify(heard.samples)
        val side = SideChooser.choose(detected, config.pair, lastSide)
        Log.i(TAG, "hands-free: heard $detected, ${heard.speechMs} ms of speech → $side")
        try {
            translateClip(side, heard.samples, lastSpeechAt, heard.cut)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Log.e(TAG, "Hands-free turn failed", e)
            finishTurn(message = e.message ?: "Something went wrong")
        }
    }

    /** Translates recorded speech whose speaker is now known, online when that is on. */
    private suspend fun translateClip(side: Side, samples: FloatArray, lastSpeechAt: Long, cut: Boolean) {
        lastSide = side
        val lang = config.pair.languageOf(side)
        val target = config.pair.languageOf(config.pair.otherSide(side))
        val recogniser = recognisers[lang] ?: return
        _state.update { it.copy(activeSide = side, phase = Phase.RECOGNISING) }
        var note: String? = null
        if (_state.value.online) {
            val online = OnlineTurn(openRelay(lang, target), lang)
            val failure = coroutineScope {
                val collector = launch { online.collect() }
                val pcm = PcmPlayer.floatToPcm16(samples)
                val step = MicRecorder.SAMPLE_RATE // half a second of 16-bit audio
                var i = 0
                while (i < pcm.size) {
                    online.relay?.send(pcm.copyOfRange(i, minOf(pcm.size, i + step)))
                    i += step
                }
                completeOnline(online, side, lang, target, lastSpeechAt, cut).also { collector.cancel() }
            }
            if (failure == null) return
            note = "$failure. Translated offline."
        }
        recogniser.begin()
        recogniser.accept(samples)
        completeOffline(side, lang, target, recogniser, lastSpeechAt, cut, note)
    }

    /** Online mode for this conversation: chosen by the owner, never switched on silently. */
    fun setOnline(on: Boolean) {
        _state.update { it.copy(online = on && it.onlineAvailable) }
    }

    private fun startTurn(side: Side) {
        lastSide = side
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
                            val p = readablePartial(recogniser.partial(), lang)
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
                        val p = readablePartial(recogniser.partial(), lang)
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

        val heardRaw = TextCleanup.clean(online.source.toString())
        val heard = if (lang == Language.HINDI && Script.of(heardRaw) == Script.ARABIC) {
            runCatching { translator.translateUrduScript(heardRaw, Language.HINDI) }.getOrDefault(heardRaw)
        } else {
            ChineseScript.forReader(heardRaw, lang)
        }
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
        val recognised = TextCleanup.clean(recogniser.finish()).let { raw ->
            punctuators[lang]?.let { p -> runCatching { p.punctuate(raw) }.getOrDefault(raw) } ?: raw
        }
        // Whisper writes Hindi in Urdu script (see ClipRecognizer.whisperLanguage): translate it as
        // Urdu, and show the speaker their words in Devanagari.
        val urduScript = lang == Language.HINDI && Script.of(recognised) == Script.ARABIC
        val translation = if (urduScript) {
            scope.async(Dispatchers.Default) { translator.translateUrduScript(recognised, target) }
        } else {
            null
        }
        val text = if (urduScript) {
            runCatching { translator.translateUrduScript(recognised, Language.HINDI) }
                .onFailure { Log.w(TAG, "Urdu to Hindi script failed", it) }
                .getOrDefault(recognised)
        } else {
            ChineseScript.forReader(recognised, lang)
        }
        val recognisedAt = SystemClock.elapsedRealtime()
        if (text.isBlank()) {
            translation?.cancel()
            finishTurn(message = note ?: "Didn't catch that, try again")
            return
        }
        val slowNote = slowRecognition.record(lang, recognisedAt - lastSpeechAt, config.recognisers.getValue(lang))

        _state.update { it.copy(phase = Phase.TRANSLATING, partial = text) }
        val translated = ChineseScript.forReader(
            translation?.await() ?: translator.translate(recognised, lang, target),
            target,
        )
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

    /** Live captions; Hindi in Urdu script is hidden until it is converted at the end of the turn. */
    private fun readablePartial(raw: String, lang: Language): String {
        val p = TextCleanup.clean(raw)
        if (lang == Language.HINDI && Script.of(p) == Script.ARABIC) return ""
        return ChineseScript.forReader(p, lang)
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
        val s = _state.value
        val waitingForAnyone = s.handsFree && s.phase == Phase.LISTENING && s.activeSide == null
        if (waitingForAnyone) {
            // A replay while hands-free waits: stop listening (the phone must not hear itself), resume after.
            handsFreeJob?.cancel()
            handsFreeJob = null
        } else if (s.phase == Phase.LISTENING || s.phase == Phase.RECOGNISING || s.phase == Phase.LOADING) {
            return
        }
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
        if (waitingForAnyone) resumeHandsFreeAfter(speakJob)
    }

    private fun finishTurn(message: String? = null) {
        _state.update { it.copy(phase = Phase.READY, activeSide = null, partial = "", level = 0f, message = message) }
    }

    fun close() {
        handsFreeJob?.cancel()
        turnJob?.cancel()
        speakJob?.cancel()
        speaker.stop()
        // Release native models off the main thread once any running turn has stopped.
        val job = turnJob
        val listening = handsFreeJob
        releaseScope.launch(Dispatchers.Default) {
            job?.join()
            listening?.join()
            punctuators.values.forEach { it.close() }
            punctuators.clear()
            languageId?.close()
            languageId = null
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
