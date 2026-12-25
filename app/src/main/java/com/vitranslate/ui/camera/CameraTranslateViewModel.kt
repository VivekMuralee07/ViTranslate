package com.vitranslate.ui.camera

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vitranslate.AppContainer
import com.vitranslate.camera.CameraText
import com.vitranslate.camera.TranslationCache
import com.vitranslate.core.ChineseScript
import com.vitranslate.core.Language
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A block of text the camera read, in the preview's own pixels. */
data class SeenBlock(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val lines: List<String>,
)

/** A block on screen: where it is, what it says, and its translation once ready. */
data class OverlayBlock(
    val key: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val original: String,
    val translated: String?,
)

data class CameraState(
    val from: Language,
    val to: Language,
    val blocks: List<OverlayBlock> = emptyList(),
    /** The picture is held still so the translations can be read and tapped. */
    val frozen: Boolean = false,
    val torch: Boolean = false,
    /** A one-line note: a download in progress, or why nothing can be read. */
    val message: String? = null,
    val busy: Boolean = false,
    /** The block opened for a closer look, with a play button. */
    val selected: OverlayBlock? = null,
) {
    val canRead: Boolean get() = CameraText.scriptFor(from) != null
}

/**
 * Camera translation: the screen hands in the blocks ML Kit reads from each frame, and this
 * translates each new block once (offline, ML Kit) and keeps it, so a steady picture costs
 * nothing after the first second.
 */
class CameraTranslateViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(initialState(c.settings.current.pair.near, c.settings.current.pair.far))
    val state: StateFlow<CameraState> = _state.asStateFlow()

    private val cache = TranslationCache()
    private val inFlight = mutableSetOf<String>()
    private var lastSeen: List<SeenBlock> = emptyList()
    private var lastFrameAt = 0L
    private var modelsJob: Job? = null

    init {
        ensureModels()
    }

    /** Called from the camera's analysis thread with every frame's text. */
    fun onFrame(seen: List<SeenBlock>) {
        if (_state.value.frozen) return
        val now = SystemClock.elapsedRealtime()
        // Text moves under a hand-held phone; four updates a second read steadier than every frame.
        if (now - lastFrameAt < MIN_FRAME_GAP_MS && seen.isNotEmpty()) return
        lastFrameAt = now
        lastSeen = seen
        publish(seen)
    }

    private fun publish(seen: List<SeenBlock>) {
        val s = _state.value
        val blocks = seen.mapNotNull { b ->
            val text = CameraText.joinLines(b.lines, s.from)
            if (!CameraText.isWorthTranslating(text)) return@mapNotNull null
            val key = CameraText.key(text)
            val translated = cache[key]
            if (translated == null && !_state.value.busy) request(key, text, s.from, s.to)
            OverlayBlock(key, b.left, b.top, b.right, b.bottom, text, translated)
        }
        _state.update { if (it.frozen) it else it.copy(blocks = blocks) }
    }

    private fun request(key: String, text: String, from: Language, to: Language) {
        synchronized(inFlight) {
            if (key in inFlight || inFlight.size >= MAX_IN_FLIGHT) return
            inFlight += key
        }
        viewModelScope.launch {
            val result = runCatching { ChineseScript.forReader(c.translator.translate(text, from, to), to) }
            synchronized(inFlight) { inFlight -= key }
            val current = _state.value
            if (current.from != from || current.to != to) return@launch
            result.onSuccess { translated ->
                cache[key] = translated
                _state.update { st ->
                    st.copy(
                        blocks = st.blocks.map { if (it.key == key) it.copy(translated = translated) else it },
                        selected = st.selected?.let { if (it.key == key) it.copy(translated = translated) else it },
                    )
                }
            }
        }
    }

    fun toggleFreeze() = _state.update { it.copy(frozen = !it.frozen, selected = null) }

    fun setFrozen(frozen: Boolean) = _state.update { it.copy(frozen = frozen, selected = if (frozen) it.selected else null) }

    fun toggleTorch() = _state.update { it.copy(torch = !it.torch) }

    /** Opening a block holds the picture still, so the block stays where it was tapped. */
    fun select(block: OverlayBlock?) = _state.update { it.copy(selected = block, frozen = it.frozen || block != null) }

    fun speak(block: OverlayBlock) {
        val text = block.translated ?: return
        viewModelScope.launch { c.voices.speak(text, _state.value.to) }
    }

    fun setFrom(language: Language) = changeLanguages(language, _state.value.to.takeIf { it != language } ?: _state.value.from)

    fun setTo(language: Language) = changeLanguages(
        _state.value.from.takeIf { it != language } ?: CameraText.readable.first { it != language },
        language,
    )

    fun swap() {
        val s = _state.value
        if (CameraText.scriptFor(s.to) != null) changeLanguages(s.to, s.from)
    }

    private fun changeLanguages(from: Language, to: Language) {
        cache.clear()
        synchronized(inFlight) { inFlight.clear() }
        _state.update { it.copy(from = from, to = to, blocks = emptyList(), selected = null, frozen = false) }
        ensureModels()
    }

    /** Called when ML Kit's reader for the language is still on its way through Play services. */
    fun readerDownloading(downloading: Boolean) = _state.update {
        when {
            downloading -> it.copy(message = "Getting the ${it.from.englishName} text reader…", busy = true)
            it.message?.startsWith("Getting the") == true -> it.copy(message = null, busy = false)
            else -> it
        }
    }

    private fun ensureModels() {
        modelsJob?.cancel()
        val s = _state.value
        if (!s.canRead) {
            _state.update { it.copy(message = "The camera can't read ${s.from.englishName} yet. Pick another language.", busy = false) }
            return
        }
        modelsJob = viewModelScope.launch {
            val missing = listOf(s.from, s.to).distinct().filterNot { runCatching { c.translator.isDownloaded(it) }.getOrDefault(false) }
            if (missing.isEmpty()) {
                _state.update { it.copy(message = null, busy = false) }
                publish(lastSeen)
                return@launch
            }
            _state.update {
                it.copy(message = "Downloading ${missing.joinToString(" and ") { l -> l.englishName }} for offline translation (about 30 MB each)…", busy = true)
            }
            runCatching { missing.forEach { c.translator.download(it) } }
                .onSuccess {
                    _state.update { it.copy(message = null, busy = false) }
                    publish(lastSeen)
                }
                .onFailure { _state.update { it.copy(message = "Couldn't download the translation model. Check the connection and try again.", busy = false) } }
        }
    }

    fun retry() = ensureModels()

    companion object {
        private const val MIN_FRAME_GAP_MS = 250L
        private const val MAX_IN_FLIGHT = 6

        /** Signs abroad are in the other person's language; translate them into the owner's. */
        fun initialState(near: Language, far: Language): CameraState {
            val from = far.takeIf { CameraText.scriptFor(it) != null }
                ?: near.takeIf { CameraText.scriptFor(it) != null && it != Language.ENGLISH }
                ?: CameraText.readable.first { it != near }
            val to = if (from == near) far else near
            return CameraState(from = from, to = to)
        }
    }
}
