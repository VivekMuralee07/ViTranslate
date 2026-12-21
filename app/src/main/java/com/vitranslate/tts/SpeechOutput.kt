package com.vitranslate.tts

import com.vitranslate.core.Language

/** Something that can say a line aloud: the phone's voices, Kokoro, or a mix. */
interface SpeechOutput {
    /** Returns true once finished, false if stopped or failed. [onStart] fires at first sound. */
    suspend fun speak(text: String, language: Language, onStart: () -> Unit = {}): Boolean
    fun stop()
}
