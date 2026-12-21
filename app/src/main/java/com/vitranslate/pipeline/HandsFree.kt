package com.vitranslate.pipeline

import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Side
import com.vitranslate.speech.SampleBuffer

/**
 * Cuts a continuous mic stream into speech segments for hands-free mode. It keeps a short
 * pre-roll so the first syllable isn't lost, and ends a segment after [endSilenceMs] of
 * silence or at [maxSpeechMs]. Pure logic: voice detection results come in from outside.
 */
class SpeechSegmenter(
    private val endSilenceMs: Int,
    private val maxSpeechMs: Int,
    private val prerollChunks: Int = 3,
    /** Shorter bursts (a cough, a door) are dropped. */
    private val minSpeechMs: Int = 400,
) {
    class Segment(val samples: FloatArray, val speechMs: Int, val cut: Boolean)

    private val preroll = ArrayDeque<FloatArray>()
    private val buffer = SampleBuffer()
    private var inSpeech = false
    private var speechMs = 0
    private var silenceMs = 0

    /** True once speech has started in the current segment. */
    val hearing: Boolean get() = inSpeech

    /** Feeds one chunk; returns a finished segment, or null. */
    fun accept(chunk: FloatArray, isSpeech: Boolean, chunkMs: Int): Segment? {
        if (!inSpeech) {
            if (!isSpeech) {
                preroll.addLast(chunk)
                if (preroll.size > prerollChunks) preroll.removeFirst()
                return null
            }
            inSpeech = true
            preroll.forEach(buffer::append)
            preroll.clear()
        }
        buffer.append(chunk)
        if (isSpeech) {
            speechMs += chunkMs
            silenceMs = 0
        } else {
            silenceMs += chunkMs
        }
        val cut = speechMs + silenceMs >= maxSpeechMs
        if (silenceMs < endSilenceMs && !cut) return null
        val segment = Segment(buffer.snapshot(), speechMs, cut = cut && silenceMs < endSilenceMs)
        reset()
        return segment.takeIf { it.speechMs >= minSpeechMs }
    }

    fun reset() {
        buffer.clear()
        preroll.clear()
        inSpeech = false
        speechMs = 0
        silenceMs = 0
    }
}

/** Decides who spoke from the language Whisper heard. */
object SideChooser {
    /** Whisper codes that mean one of the app's languages. */
    private val aliases = mapOf("ur" to "hi", "yue" to "zh")

    /**
     * The side whose language matches [detected]. When it matches neither (Whisper can guess a
     * related language on a short clip), people usually take turns, so it is the person who
     * didn't speak last.
     */
    fun choose(detected: String, pair: LanguagePair, lastSide: Side?): Side {
        val code = aliases[detected] ?: detected
        return when (code) {
            pair.near.asrCode -> Side.NEAR
            pair.far.asrCode -> Side.FAR
            else -> lastSide?.let(pair::otherSide) ?: Side.NEAR
        }
    }
}
