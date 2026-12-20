package com.vitranslate.tts

import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.vitranslate.audio.PcmPlayer
import com.vitranslate.models.ModelKind
import com.vitranslate.models.ModelSpec
import com.vitranslate.models.ModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Kokoro, on the phone, for English. Audio is generated sentence by sentence and played
 * as each sentence is ready, so the first words are heard before the whole line is done.
 */
class KokoroVoice(store: ModelStore, private val spec: ModelSpec, numThreads: Int) : AutoCloseable {
    private val kind = spec.kind as ModelKind.Kokoro
    private val tts = OfflineTts(
        assetManager = null,
        config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = store.path(spec, kind.model),
                    voices = store.path(spec, kind.voices),
                    tokens = store.path(spec, kind.tokens),
                    dataDir = store.path(spec, kind.dataDir),
                    lexicon = kind.lexicons.joinToString(",") { store.path(spec, it) },
                    lang = "en-us",
                ),
                numThreads = numThreads,
                debug = false,
                provider = "cpu",
            ),
            maxNumSentences = 1,
        ),
    )

    @Volatile private var player: PcmPlayer? = null

    /** Every word the lexicons can pronounce, lower-cased (about 180,000). */
    private val known: Set<String> = buildSet {
        for (lexicon in kind.lexicons) {
            java.io.File(store.path(spec, lexicon)).forEachLine { line ->
                val end = line.indexOf(' ')
                if (end > 0) add(line.substring(0, end).lowercase())
            }
        }
    }

    /**
     * The text as Kokoro should read it, or null if it has a word Kokoro would skip
     * (a name, say), in which case the phone's own voice should say the line.
     */
    fun prepare(text: String): String? {
        val spoken = KokoroText.normalize(text)
        val unknown = KokoroText.unknownWords(spoken) { it in known }
        if (unknown.isNotEmpty()) Log.i("KokoroVoice", "${unknown.size} unknown words; using the phone's voice")
        return spoken.takeIf { unknown.isEmpty() }
    }

    /** Speaks text from [prepare]. */
    suspend fun speak(text: String, onStart: () -> Unit): Boolean = withContext(Dispatchers.Default) {
        val p = PcmPlayer(tts.sampleRate())
        player = p
        var started = false
        val context = currentCoroutineContext()
        try {
            tts.generateWithCallback(text, kind.speakerId, 1.0f) { samples ->
                if (!context.isActive) return@generateWithCallback 0
                if (!started) {
                    started = true
                    onStart()
                }
                p.write(samples)
                1
            }
            ensureActive()
            p.drain()
            started
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Log.e("KokoroVoice", "Kokoro failed", e)
            false
        } finally {
            player = null
            p.release()
        }
    }

    fun stop() {
        player?.stop()
    }

    override fun close() = tts.release()
}
