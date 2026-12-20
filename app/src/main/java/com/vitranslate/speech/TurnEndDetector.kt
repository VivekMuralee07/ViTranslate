package com.vitranslate.speech

enum class TurnEnd {
    /** The speaker stopped: speech, then [TurnEndDetector.endSilenceMs] of silence. */
    SILENCE_AFTER_SPEECH,
    /** Speech ran past the maximum turn length and is cut so it can be translated. */
    MAX_LENGTH,
    /** Nobody spoke after the button was pressed. */
    NO_SPEECH,
}

/**
 * Decides when a push-to-talk turn is over from per-chunk voice-detection results.
 * Pure logic, so the end-of-speech rules can be tested without audio or models.
 */
class TurnEndDetector(
    val endSilenceMs: Int,
    private val maxTurnMs: Int,
    private val noSpeechTimeoutMs: Int = 8_000,
) {
    var heardSpeech = false
        private set
    var elapsedMs = 0
        private set

    /** Time from turn start to the end of the last chunk that had speech in it. */
    var lastSpeechEndMs = 0
        private set

    private var silenceMs = 0

    fun update(isSpeech: Boolean, chunkMs: Int): TurnEnd? {
        elapsedMs += chunkMs
        if (isSpeech) {
            heardSpeech = true
            silenceMs = 0
            lastSpeechEndMs = elapsedMs
        } else {
            silenceMs += chunkMs
        }
        return when {
            heardSpeech && silenceMs >= endSilenceMs -> TurnEnd.SILENCE_AFTER_SPEECH
            elapsedMs >= maxTurnMs -> if (heardSpeech) TurnEnd.MAX_LENGTH else TurnEnd.NO_SPEECH
            !heardSpeech && elapsedMs >= noSpeechTimeoutMs -> TurnEnd.NO_SPEECH
            else -> null
        }
    }
}
