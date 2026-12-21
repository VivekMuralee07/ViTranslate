package com.vitranslate.translate

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.vitranslate.core.Language
import kotlinx.coroutines.tasks.await

/** Offline text translation with ML Kit. Each language is a ~30 MB model, downloaded once. */
class TextTranslator {
    private val translators = mutableMapOf<Pair<Language, Language>, Translator>()
    private val modelManager = RemoteModelManager.getInstance()

    private fun translator(from: Language, to: Language): Translator = synchronized(translators) {
        translators.getOrPut(from to to) {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(from.mlKitCode)
                    .setTargetLanguage(to.mlKitCode)
                    .build()
            )
        }
    }

    suspend fun translate(text: String, from: Language, to: Language): String {
        if (from == to || text.isBlank()) return text
        val client = translator(from, to)
        val sentences = Sentences.split(text, from)
        if (sentences.size == 1) return client.translate(text).await()
        return Sentences.join(sentences.map { client.translate(it).await().trim() }, to)
    }

    /** English is built into ML Kit; every other language needs its model on the phone. */
    suspend fun isDownloaded(language: Language): Boolean =
        modelManager.isModelDownloaded(TranslateRemoteModel.Builder(language.mlKitCode).build()).await()

    suspend fun download(language: Language) {
        modelManager.download(
            TranslateRemoteModel.Builder(language.mlKitCode).build(),
            DownloadConditions.Builder().build(),
        ).await()
    }

    fun close() = synchronized(translators) {
        translators.values.forEach { it.close() }
        translators.clear()
    }
}
