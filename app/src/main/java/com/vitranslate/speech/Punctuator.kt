package com.vitranslate.speech

import com.k2fsa.sherpa.onnx.OnlinePunctuation
import com.k2fsa.sherpa.onnx.OnlinePunctuationConfig
import com.k2fsa.sherpa.onnx.OnlinePunctuationModelConfig

/**
 * Restores punctuation and capitals in English recogniser output, e.g.
 * "where is the station i need a ticket" → "Where is the station? I need a ticket."
 * Sentences help both the reader and ML Kit, which translates run-on text poorly.
 */
class Punctuator(model: String, vocab: String) : AutoCloseable {
    private val punctuation = OnlinePunctuation(
        assetManager = null,
        config = OnlinePunctuationConfig(
            model = OnlinePunctuationModelConfig(cnnBilstm = model, bpeVocab = vocab, numThreads = 1, provider = "cpu"),
        ),
    )

    fun punctuate(text: String): String {
        if (text.isBlank()) return text
        return synchronized(this) { punctuation.addPunctuation(text.lowercase()) }.trim().ifBlank { text }
    }

    override fun close() = punctuation.release()
}
