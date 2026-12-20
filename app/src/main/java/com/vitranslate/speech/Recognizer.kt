package com.vitranslate.speech

import com.vitranslate.core.Language

/** One speech recogniser for one language, used for one turn at a time. */
interface Recognizer : AutoCloseable {
    val language: Language

    /** Cheap partials can be asked for after every chunk; costly ones on a slower timer. */
    val partialIsCheap: Boolean

    fun begin()
    fun accept(samples: FloatArray)
    fun partial(): String
    fun finish(): String
}
