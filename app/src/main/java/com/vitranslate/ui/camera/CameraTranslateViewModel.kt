package com.vitranslate.ui.camera

import android.util.Log
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.core.graphics.scale
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.vitranslate.AppContainer
import com.vitranslate.camera.CameraText
import com.vitranslate.camera.ExchangeRates
import com.vitranslate.camera.Fit
import com.vitranslate.camera.Layout
import com.vitranslate.camera.Money
import com.vitranslate.camera.OcrScript
import com.vitranslate.camera.Placement
import com.vitranslate.camera.Prices
import com.vitranslate.camera.RatesRepository
import com.vitranslate.camera.ScanItem
import com.vitranslate.camera.ScriptGuess
import com.vitranslate.camera.SignGlossary
import com.vitranslate.camera.SeenBlock
import com.vitranslate.camera.SignColors
import com.vitranslate.camera.TextPiece
import com.vitranslate.camera.Tracker
import com.vitranslate.core.ChineseScript
import com.vitranslate.core.Language
import com.vitranslate.data.ScanEntity
import com.vitranslate.online.VisionBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume

/** A piece of text on screen: where it is, what it says, and its translation once ready. */
data class OverlayItem(
    val id: Long,
    val placement: Placement,
    val original: String,
    /** The language it is written in: chosen, or detected piece by piece. Null if the app can't translate it. */
    val source: Language?,
    /** Null while translating. For [untouched] text, the original. */
    val translated: String?,
    /** Already in the language translated into, so left as it is (but its prices still convert). */
    val untouched: Boolean = false,
    val colors: SignColors? = null,
    /** "NT$120 ≈ ₹340" for each price in it. */
    val prices: List<String> = emptyList(),
    /** Read and translated by Gemini through the relay. */
    val online: Boolean = false,
) {
    val visible: Boolean get() = translated != null && (!untouched || prices.isNotEmpty())
}

/** A closer explanation of one piece (what a dish is, what a notice means), from Gemini. */
data class Explanation(val itemId: Long, val text: String? = null, val error: String? = null)

data class CameraState(
    /** Detect each piece's language; [from] then only picks the script reader (it also reads Latin). */
    val auto: Boolean = true,
    val from: Language,
    val to: Language,
    val items: List<OverlayItem> = emptyList(),
    /** The picture is held still (or is a photo) so the translations can be read and tapped. */
    val frozen: Boolean = false,
    /** Showing a photo from the gallery or another app, not the camera. */
    val photo: Boolean = false,
    val torch: Boolean = false,
    /** A one-line note: a download in progress, or why nothing can be read. */
    val message: String? = null,
    val busy: Boolean = false,
    /** The piece opened for a closer look. */
    val selectedId: Long? = null,
    /** All the text as a list, for long notices and menus. */
    val document: Boolean = false,
    /** Online mode is set up, so photos can be read and pieces explained by Gemini. */
    val onlineAvailable: Boolean = false,
    val onlineBusy: Boolean = false,
    /** The items on screen came from the online service. */
    val onlineUsed: Boolean = false,
    val explanation: Explanation? = null,
    /** Reading every translation aloud, in order. */
    val reading: Boolean = false,
    /** Held still on its own once everything on screen was translated. */
    val held: Boolean = false,
    /** A held picture is being read and translated. */
    val translating: Boolean = false,
    /** The held picture's pieces are being translated online, together. */
    val contextBusy: Boolean = false,
    /** Live: text is in view (the picture is taken once it stays steady). */
    val seeing: Boolean = false,
    val home: Money = Money.USD,
    /** Where the exchange rates come from and how old they are. */
    val ratesNote: String = "",
) {
    /** The script reader: the chosen language's, or in auto mode the trip language's, else Latin. */
    val script: OcrScript? get() = CameraText.scriptFor(from) ?: if (auto) OcrScript.LATIN else null

    val selected: OverlayItem? get() = items.firstOrNull { it.id == selectedId }

    /** A chosen language the phone can't read: only the online service can. */
    val needsOnline: Boolean get() = !auto && CameraText.scriptFor(from) == null

    /** Visible pieces top to bottom, then left to right within a row. */
    val readingOrder: List<OverlayItem>
        get() {
            val visible = items.filter { it.visible }
            val row = visible.map { it.placement.height }.sorted().getOrNull(visible.size / 2)?.coerceAtLeast(1f) ?: 1f
            return visible.sortedWith(compareBy({ (it.placement.top / (row * 0.8f)).toInt() }, { it.placement.left }))
        }
}

/**
 * Camera translation. The screen hands in the text ML Kit reads from each frame (or a photo);
 * this follows each piece between frames, works out its language, translates it once
 * (offline, ML Kit) and keeps it, converts its prices, and draws on the online service when
 * asked.
 */
class CameraTranslateViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(
        initialState(c.settings.current.pair.near, c.settings.current.pair.far).copy(
            onlineAvailable = c.settings.current.relayConfigured,
            home = homeCurrency(),
        )
    )
    val state: StateFlow<CameraState> = _state.asStateFlow()

    private class Entry(
        val text: String,
        val source: Language?,
        val translated: String?,
        val untouched: Boolean,
        val prices: List<String>,
        val failed: Boolean = false,
        /** Translated online, with the rest of the picture as context. */
        val online: Boolean = false,
    )

    private val entries = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > 400
    }
    private val pending = mutableSetOf<String>()
    private val tracker = Tracker()
    /** The last translation shown for each tracked piece, kept up while a changed reading is translated. */
    private val shown = mutableMapOf<Long, String>()
    private val colors = mutableMapOf<Long, SignColors>()
    private var onlineItems: List<OverlayItem>? = null
    /** Bumped when the languages change, so answers for the old ones are dropped. */
    private var generation = 0
    private var lastFrameAt = 0L
    // Taking the picture by itself: since when text has stayed in view, when the camera went live,
    // and the text of the last picture (so going live again doesn't take the same view at once).
    private var textSince = 0L
    private var noTextSince = 0L
    private var liveSince = SystemClock.elapsedRealtime()
    private var heldGrams: Set<String> = emptySet()
    private var liveGrams: Set<String> = emptySet()
    private val ready = mutableSetOf<Language>()
    private val downloading = mutableSetOf<Language>()
    private var readJob: Job? = null
    private var contextJob: Job? = null
    private var rates: ExchangeRates = c.rates.rates.value
    private val identifier by lazy {
        LanguageIdentification.getClient(LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.5f).build())
    }

    init {
        ensureModels()
        viewModelScope.launch {
            c.rates.rates.collect { r ->
                rates = r
                _state.update { it.copy(ratesNote = ratesNote(r)) }
                repriceEntries()
            }
        }
        viewModelScope.launch {
            c.settings.settings.collect { s ->
                val home = homeCurrency()
                val changed = home != _state.value.home
                _state.update { it.copy(onlineAvailable = s.relayConfigured, home = home) }
                if (changed) repriceEntries()
            }
        }
        viewModelScope.launch { c.rates.refreshIfStale() }
    }

    private fun homeCurrency(): Money =
        Money.of(c.settings.current.homeCurrency) ?: Money.home(Locale.getDefault(), c.settings.current.pair.near)

    private fun ratesNote(r: ExchangeRates) =
        if (r.live) "${RatesRepository.ATTRIBUTION} · ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(r.asOf))}"
        else "Approximate rates until the phone is online"

    // ---- Reading -----------------------------------------------------------------------------

    /** Every analysed camera frame's text, in the preview's own pixels. */
    /**
     * A live frame. Nothing is drawn over the moving picture: once text has stayed in view for a
     * moment the picture is taken, and that still is read and translated (see [capture]).
     */
    fun onFrame(blocks: List<SeenBlock>) {
        val s = _state.value
        if (s.frozen) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastFrameAt < MIN_FRAME_GAP_MS && blocks.isNotEmpty()) return
        lastFrameAt = now
        val pieces = piecesOf(blocks, s)
        if (pieces.isEmpty()) {
            textSince = 0L
            if (noTextSince == 0L) noTextSince = now
            // The camera has left the last picture's text: the next text may be taken again.
            if (now - noTextSince >= REARM_MS) heldGrams = emptySet()
        } else {
            noTextSince = 0L
            if (textSince == 0L) textSince = now
            liveGrams = grams(pieces.joinToString(" ") { it.text })
        }
        val seeing = pieces.isNotEmpty()
        if (seeing != s.seeing) _state.update { it.copy(seeing = seeing) }
        if (seeing && c.settings.current.cameraAutoHold && now - textSince >= STEADY_MS && now - liveSince >= SETTLE_MS &&
            (heldGrams.isEmpty() || similarity(heldGrams, liveGrams) < SAME_VIEW)
        ) {
            capture()
            return
        }
        publish()
    }

    /** Holds the picture; the screen reads the held frame and hands its text to [showPhoto]. */
    fun capture() {
        if (_state.value.frozen) return
        stopReading()
        resetPicture()
        heldGrams = liveGrams
        _state.update {
            it.copy(frozen = true, held = true, translating = true, seeing = false, message = null, selectedId = null, document = false)
        }
    }

    /** A photo is on its way: hold the screen still and say so. */
    fun photoLoading() {
        resetPicture()
        _state.update { it.copy(frozen = true, photo = true, message = "Reading the photo…", busy = true, selectedId = null, document = false) }
    }

    /** The text read from a photo, already in the view's pixels. */
    fun showPhoto(blocks: List<SeenBlock>) {
        tracker.clear()
        tracker.update(piecesOf(blocks, _state.value), SystemClock.elapsedRealtime(), smooth = false)
        if (blocks.isNotEmpty()) heldGrams = grams(blocks.joinToString(" ") { it.text })
        _state.update {
            it.copy(
                message = when {
                    blocks.isNotEmpty() -> it.message?.takeUnless { m -> m.startsWith("Reading the photo") }
                    it.photo -> "No text found in this photo."
                    else -> "No text found. Tap ↻ to look again."
                },
                busy = downloading.isNotEmpty(),
                translating = blocks.isNotEmpty(),
            )
        }
        publish()
    }

    fun photoFailed(why: String) = _state.update { it.copy(message = why, busy = false, translating = false) }

    private fun piecesOf(blocks: List<SeenBlock>, s: CameraState): List<TextPiece> = blocks.flatMap { b ->
        val language = if (s.auto) ScriptGuess.fromScript(b.text, s.from) else s.from
        Layout.pieces(b, language != null && CameraText.noSpaces(language))
    }.filter { CameraText.isWorthTranslating(it.text) || Prices.find(it.text, s.from).isNotEmpty() }

    private fun publish() {
        val s = _state.value
        val online = onlineItems
        val items = if (online != null) {
            online.map { it.copy(colors = colors[it.id]) }
        } else {
            val tracks = tracker.current
            val ids = tracks.mapTo(HashSet()) { it.id }
            shown.keys.retainAll(ids)
            colors.keys.retainAll(ids)
            tracks.map { t ->
                val e = entries[t.key]
                if (e == null) request(t.key, t.text)
                val translated = e?.translated?.also { shown[t.id] = it } ?: if (e?.failed == true) null else shown[t.id]
                OverlayItem(
                    id = t.id,
                    placement = t.placement,
                    original = t.text,
                    source = e?.source ?: if (s.auto) null else s.from,
                    translated = translated,
                    untouched = e?.untouched ?: false,
                    colors = colors[t.id],
                    prices = e?.prices.orEmpty(),
                    online = e?.online == true,
                )
            }
        }
        val stillTranslating = s.translating && online == null && tracker.current.any { t -> entries[t.key] == null }
        if (s.translating && !stillTranslating && online == null) translateInContext()
        _state.update { st ->
            st.copy(
                items = items,
                translating = st.translating && stillTranslating,
                selectedId = st.selectedId?.takeIf { id -> items.any { it.id == id } },
                message = st.message ?: if (st.needsOnline && !st.frozen) cantReadNote(st) else null,
            )
        }
    }

    /**
     * Once the held picture is translated offline, sends all its pieces to the relay in one go, so
     * each is translated with the others as context (place names, timetable words). The offline
     * translations stay on screen until the better ones arrive, and if the relay can't answer.
     */
    private fun translateInContext() {
        val settings = c.settings.current
        val s = _state.value
        if (!settings.relayConfigured || !settings.cameraOnlineText || !s.frozen || contextJob?.isActive == true) return
        val tracks = tracker.current.filter { t -> entries[t.key]?.let { !it.online } == true }
        if (tracks.isEmpty()) return
        val gen = generation
        val keys = tracks.map { it.key }
        val texts = tracks.map { it.text }
        _state.update { it.copy(contextBusy = true) }
        contextJob = viewModelScope.launch {
            runCatching { c.vision.translateTexts(settings.relayUrl, settings.relayToken, texts, if (s.auto) null else s.from, s.to) }
                .onSuccess { out ->
                    if (gen != generation) return@onSuccess
                    keys.forEachIndexed { i, key ->
                        val old = entries[key] ?: return@forEachIndexed
                        val got = out[i] ?: return@forEachIndexed
                        val t = ChineseScript.forReader(got.trim(), s.to)
                        val untouched = t == old.text.trim()
                        entries[key] = Entry(old.text, old.source, t, untouched = untouched && old.untouched, prices = old.prices, online = true)
                    }
                    shown.clear()
                    if (out.any { it == null }) {
                        _state.update { it.copy(message = "Some lines show the offline translation: the online service was busy. Tap ↻ to try again.") }
                    }
                }
                .onFailure { e ->
                    Log.w(TAG, "translating in context failed", e)
                    if (gen == generation) {
                        _state.update { it.copy(message = "Showing the offline translation. Online didn't answer: ${e.message ?: "unknown error"}") }
                    }
                }
            _state.update { it.copy(contextBusy = false) }
            publish()
        }
    }

    private fun request(key: String, text: String) {
        if (key in pending || pending.size >= MAX_IN_FLIGHT) return
        pending += key
        val s = _state.value
        val gen = generation
        viewModelScope.launch {
            val entry = runCatching { resolve(text, s) }.getOrElse { Entry(text, null, null, false, emptyList(), failed = true) }
            pending -= key
            if (gen != generation) return@launch
            entries[key] = entry
            publish()
        }
    }

    /** Works out a piece's language, converts its prices and translates it. */
    private suspend fun resolve(text: String, s: CameraState): Entry {
        val source = if (s.auto) detect(text, s.from) else s.from
        val prices = priceNotes(text, source ?: s.from)
        if (source == null || source == s.to) return Entry(text, source, text, untouched = true, prices = prices)
        if (!ensureModel(source) || !ensureModel(s.to)) return Entry(text, source, null, false, prices, failed = true)
        SignGlossary.lookup(text, source, s.to)?.let { return Entry(text, source, it, untouched = false, prices = prices) }
        val translated = ChineseScript.forReader(c.translator.translate(text, source, s.to), s.to)
        return Entry(text, source, translated, untouched = false, prices = prices)
    }

    private fun priceNotes(text: String, language: Language) = rates.notes(Prices.find(text, language), _state.value.home)

    private fun repriceEntries() {
        entries.keys.toList().forEach { k ->
            val e = entries[k] ?: return@forEach
            entries[k] = Entry(e.text, e.source, e.translated, e.untouched, priceNotes(e.text, e.source ?: _state.value.from), e.failed)
        }
        onlineItems = onlineItems?.map { it.copy(prices = priceNotes(it.original, it.source ?: _state.value.from)) }
        publish()
    }

    /** The script settles most languages; Latin text long enough goes to ML Kit's identifier. */
    private suspend fun detect(text: String, hint: Language): Language? {
        ScriptGuess.fromScript(text, hint)?.let { return it }
        if (text.count { it.isLetter() } < MIN_LETTERS_TO_IDENTIFY) return ScriptGuess.latinFallback(hint)
        val code = identify(text)
        return if (code == null || code == "und") ScriptGuess.latinFallback(hint) else ScriptGuess.fromIdentifier(code)
    }

    private suspend fun identify(text: String): String? = suspendCancellableCoroutine { cont ->
        runCatching {
            identifier.identifyLanguage(text)
                .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }.onFailure { if (cont.isActive) cont.resume(null) }
    }

    // ---- Translation models -----------------------------------------------------------------

    private suspend fun ensureModel(language: Language): Boolean {
        if (language in ready) return true
        if (runCatching { c.translator.isDownloaded(language) }.getOrDefault(false)) {
            ready += language
            return true
        }
        download(language)
        return false
    }

    private fun download(language: Language) {
        if (!downloading.add(language)) return
        showDownloads()
        viewModelScope.launch {
            runCatching { c.translator.download(language) }
                .onSuccess {
                    ready += language
                    downloading -= language
                    entries.values.removeAll { it.failed }
                    showDownloads()
                    publish()
                }
                .onFailure {
                    downloading -= language
                    _state.update {
                        it.copy(message = "Couldn't download ${language.englishName} for translation. Check the connection and try again.", busy = false)
                    }
                }
        }
    }

    private fun showDownloads() = _state.update {
        if (downloading.isEmpty()) {
            if (it.message?.startsWith("Downloading") == true) it.copy(message = null, busy = false) else it
        } else {
            it.copy(message = "Downloading ${downloading.joinToString(" and ") { l -> l.englishName }} for offline translation (about 30 MB each)…", busy = true)
        }
    }

    private fun ensureModels() {
        val s = _state.value
        viewModelScope.launch {
            listOfNotNull(s.from.takeIf { CameraText.scriptFor(it) != null || !s.auto }, s.to).distinct().forEach { ensureModel(it) }
        }
    }

    fun retry() {
        _state.update { it.copy(message = null) }
        entries.values.removeAll { it.failed }
        ensureModels()
        publish()
    }

    // ---- Controls ----------------------------------------------------------------------------

    fun toggleFreeze() = if (_state.value.frozen) setFrozen(false) else capture()

    fun setFrozen(frozen: Boolean) {
        if (frozen) {
            _state.update { it.copy(frozen = true) }
            return
        }
        liveSince = SystemClock.elapsedRealtime()
        textSince = 0L
        noTextSince = 0L
        stopReading()
        resetPicture()
        _state.update {
            it.copy(frozen = false, held = false, translating = false, seeing = false, photo = false, selectedId = null, document = false, explanation = null, onlineUsed = false, message = null, busy = false)
        }
        showDownloads()
    }

    private fun resetPicture() {
        contextJob?.cancel()
        _state.update { it.copy(contextBusy = false) }
        tracker.clear()
        shown.clear()
        colors.clear()
        onlineItems = null
        _state.update { it.copy(items = emptyList(), onlineUsed = false, explanation = null) }
    }

    fun toggleTorch() = _state.update { it.copy(torch = !it.torch) }

    /** Opening a piece holds the picture still, so it stays where it was tapped. */
    fun select(id: Long?) = _state.update {
        it.copy(selectedId = id, frozen = it.frozen || id != null, explanation = it.explanation?.takeIf { e -> e.itemId == id })
    }

    fun showDocument(show: Boolean) = _state.update { it.copy(document = show, frozen = it.frozen || show, selectedId = null) }

    /** Colours read from the picture for pieces on screen. */
    fun setColors(found: Map<Long, SignColors>) {
        if (found.isEmpty()) return
        colors.putAll(found)
        _state.update { st -> st.copy(items = st.items.map { i -> found[i.id]?.let { i.copy(colors = it) } ?: i }) }
    }

    fun speak(item: OverlayItem) {
        val text = item.translated ?: return
        val language = if (item.untouched) item.source ?: _state.value.to else _state.value.to
        viewModelScope.launch { c.voices.speak(text, language) }
    }

    fun readAll() {
        stopReading()
        val s = _state.value
        val texts = s.readingOrder.filter { !it.untouched }.mapNotNull { it.translated }
        if (texts.isEmpty()) return
        readJob = viewModelScope.launch {
            _state.update { it.copy(reading = true) }
            try {
                for (t in texts) if (!c.voices.speak(t, s.to)) break
            } finally {
                _state.update { it.copy(reading = false) }
            }
        }
    }

    fun stopReading() {
        if (readJob?.isActive == true) c.voices.stop()
        readJob?.cancel()
        readJob = null
        _state.update { it.copy(reading = false) }
    }

    fun setAuto() = changeLanguages(auto = true, from = _state.value.from, to = _state.value.to)

    fun setFrom(language: Language) {
        val s = _state.value
        val to = if (s.to == language) (if (s.from != language) s.from else fallbackFor(language)) else s.to
        changeLanguages(auto = false, from = language, to = to)
    }

    fun setTo(language: Language) {
        val s = _state.value
        val from = if (s.from == language) (if (s.to != language) s.to else fallbackFor(language)) else s.from
        changeLanguages(auto = s.auto, from = from, to = language)
    }

    fun swap() {
        val s = _state.value
        changeLanguages(auto = false, from = s.to, to = s.from)
    }

    private fun fallbackFor(language: Language) =
        if (language == Language.ENGLISH) c.settings.current.pair.far.takeIf { it != language } ?: Language.HINDI else Language.ENGLISH

    private fun changeLanguages(auto: Boolean, from: Language, to: Language) {
        generation++
        heldGrams = emptySet()
        entries.clear()
        pending.clear()
        shown.clear()
        onlineItems = null
        _state.update {
            it.copy(auto = auto, from = from, to = to, selectedId = null, explanation = null, onlineUsed = false, message = null, busy = false)
        }
        ensureModels()
        showDownloads()
        publish()
    }

    /** Called while ML Kit's reader for the script is still on its way through Play services. */
    fun readerDownloading(downloading: Boolean) = _state.update {
        when {
            downloading -> it.copy(message = "Getting the text reader for ${scriptName(it.script)}…", busy = true)
            it.message?.startsWith("Getting the text reader") == true -> it.copy(message = null, busy = false)
            else -> it
        }
    }

    // ---- Online ------------------------------------------------------------------------------

    /**
     * Sends the held picture ([jpeg]) to the relay for Gemini to read and translate. [toView]
     * places each answer's box on screen.
     */
    fun readOnline(jpeg: ByteArray, toView: (VisionBlock) -> Placement) {
        val settings = c.settings.current
        if (!settings.relayConfigured || _state.value.onlineBusy) return
        val s = _state.value
        val gen = generation
        _state.update { it.copy(onlineBusy = true, message = "Reading the picture online…", busy = true, selectedId = null) }
        viewModelScope.launch {
            runCatching { c.vision.readImage(settings.relayUrl, settings.relayToken, jpeg, if (s.auto) null else s.from, s.to) }
                .onSuccess { blocks ->
                    if (gen != generation) return@onSuccess
                    colors.clear()
                    onlineItems = blocks.mapIndexed { i, b ->
                        val source = ScriptGuess.fromIdentifier(b.language) ?: ScriptGuess.fromScript(b.text, s.from)
                        val untouched = source == s.to || b.translation.trim() == b.text.trim()
                        OverlayItem(
                            id = -1L - i,
                            placement = toView(b),
                            original = b.text,
                            source = source,
                            translated = if (untouched) b.text else ChineseScript.forReader(b.translation, s.to),
                            untouched = untouched,
                            prices = priceNotes(b.text, source ?: s.from),
                            online = true,
                        )
                    }
                    _state.update {
                        it.copy(onlineBusy = false, onlineUsed = true, busy = false, message = if (blocks.isEmpty()) "No text found online either." else null)
                    }
                    publish()
                }
                .onFailure { e ->
                    _state.update { it.copy(onlineBusy = false, busy = false, message = e.message ?: "Couldn't read the picture online.") }
                }
        }
    }

    fun explain(item: OverlayItem) {
        val settings = c.settings.current
        if (!settings.relayConfigured) return
        val s = _state.value
        _state.update { it.copy(explanation = Explanation(item.id)) }
        viewModelScope.launch {
            val result = runCatching {
                c.vision.explain(settings.relayUrl, settings.relayToken, item.original, item.source ?: s.from.takeUnless { s.auto }, s.to)
            }
            _state.update { st ->
                if (st.explanation?.itemId != item.id) st
                else st.copy(
                    explanation = Explanation(
                        item.id,
                        result.getOrNull(),
                        if (result.isFailure) result.exceptionOrNull()?.message ?: "Couldn't explain it." else null,
                    )
                )
            }
        }
    }

    // ---- History -----------------------------------------------------------------------------

    /** Keeps the held picture with its translations in history. [fit] is how [bitmap] is drawn on screen. */
    fun save(bitmap: Bitmap, fit: Fit) {
        val s = _state.value
        val items = s.items.filter { it.visible }
        if (items.isEmpty()) return
        viewModelScope.launch {
            val id = runCatching {
                withContext(Dispatchers.IO) {
                    val k = minOf(1f, SAVED_MAX_SIDE / maxOf(bitmap.width, bitmap.height).toFloat())
                    val saved = if (k < 1f) bitmap.scale((bitmap.width * k).toInt(), (bitmap.height * k).toInt()) else bitmap
                    val dir = File(c.app.filesDir, "scans").apply { mkdirs() }
                    val file = File(dir, "scan-${System.currentTimeMillis()}.jpg")
                    file.outputStream().use { saved.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                    val scanItems = items.map {
                        ScanItem(fit.toImage(it.placement).scaled(k, k), it.original, it.translated.orEmpty(), it.source, it.colors, it.prices)
                    }
                    c.scans.insert(
                        ScanEntity(
                            createdAt = System.currentTimeMillis(),
                            fromLanguage = if (s.auto) "auto" else s.from.code,
                            toLanguage = s.to.code,
                            imagePath = file.absolutePath,
                            imageWidth = saved.width,
                            imageHeight = saved.height,
                            title = s.readingOrder.firstOrNull { !it.untouched }?.translated ?: items.first().original,
                            itemsJson = ScanItem.toJson(scanItems),
                            online = s.onlineUsed,
                        )
                    )
                }
            }
            _state.update { it.copy(message = if (id.isSuccess) "Saved to history." else "Couldn't save the picture.", busy = false) }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null, busy = downloading.isNotEmpty()) }

    override fun onCleared() {
        runCatching { identifier.close() }
        readJob?.cancel()
    }

    companion object {
        private const val MIN_FRAME_GAP_MS = 60L
        private const val MAX_IN_FLIGHT = 6
        private const val MIN_LETTERS_TO_IDENTIFY = 12
        private const val TAG = "CameraTranslate"
        private const val SAVED_MAX_SIDE = 1600f
        /** Text must stay in view this long, and the camera be live this long (to focus), before the picture is taken. */
        private const val STEADY_MS = 350L
        private const val SETTLE_MS = 600L
        /** After this long without text the same view may be taken again. */
        private const val REARM_MS = 400L
        /** Above this, the text in view is taken to be the picture just held. */
        private const val SAME_VIEW = 0.35f

        /** Pairs of letters, ignoring spaces and case: a rough fingerprint of the text in view. */
        fun grams(text: String): Set<String> {
            val t = text.lowercase().filter { it.isLetterOrDigit() }
            if (t.length < 2) return setOf(t)
            return (0 until t.length - 1).mapTo(HashSet()) { t.substring(it, it + 2) }
        }

        fun similarity(a: Set<String>, b: Set<String>): Float =
            if (a.isEmpty() || b.isEmpty()) 0f else a.count { it in b }.toFloat() / (a.size + b.size - a.count { it in b })

        /** Signs abroad are in the other person's language: detect, reading their script, into the owner's. */
        fun initialState(near: Language, far: Language) = CameraState(auto = true, from = far, to = near)

        fun scriptName(script: OcrScript?) = when (script) {
            OcrScript.CHINESE -> "Chinese"
            OcrScript.DEVANAGARI -> "Devanagari"
            OcrScript.JAPANESE -> "Japanese"
            OcrScript.KOREAN -> "Korean"
            OcrScript.LATIN, null -> "the Latin alphabet"
        }

        fun cantReadNote(s: CameraState) =
            if (s.onlineAvailable) "The phone can't read ${s.from.englishName} script. Hold the picture still to read it online."
            else "The phone can't read ${s.from.englishName} script. Set up online mode in Settings to read it."
    }
}
