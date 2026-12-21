package com.vitranslate.translate

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.vitranslate.core.Language
import kotlinx.coroutines.tasks.await
import java.util.Locale

/**
 * Offline text translation with ML Kit. Each language is a ~30 MB model, downloaded once.
 * Models are named by ML Kit code, so Urdu (how Whisper writes spoken Hindi) can be used
 * without being one of the app's languages.
 */
class TextTranslator {
    private val translators = mutableMapOf<Pair<String, String>, Translator>()
    private val modelManager = RemoteModelManager.getInstance()

    private fun translator(from: String, to: String): Translator = synchronized(translators) {
        translators.getOrPut(from to to) {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build())
        }
    }

    suspend fun translate(text: String, from: Language, to: Language): String {
        if (from == to) return text
        return translate(text, from.mlKitCode, from.ttsLocale, to.mlKitCode, Sentences.joinsWithoutSpaces(to))
    }

    /** Hindi speech that Whisper wrote in Urdu script: translate it as Urdu, which ML Kit reads well. */
    suspend fun translateUrduScript(text: String, to: Language): String =
        translate(text, TranslateLanguage.URDU, URDU_LOCALE, to.mlKitCode, Sentences.joinsWithoutSpaces(to))

    private suspend fun translate(text: String, from: String, fromLocale: Locale, to: String, noSpaces: Boolean): String {
        if (from == to || text.isBlank()) return text
        val client = translator(from, to)
        val sentences = Sentences.split(text, fromLocale)
        if (sentences.size == 1) return client.translate(text).await()
        return Sentences.join(sentences.map { client.translate(it).await().trim() }, noSpaces)
    }

    /** English is built into ML Kit; every other model has to be on the phone. */
    suspend fun isDownloaded(mlKitCode: String): Boolean =
        mlKitCode == TranslateLanguage.ENGLISH ||
            modelManager.isModelDownloaded(TranslateRemoteModel.Builder(mlKitCode).build()).await()

    suspend fun download(mlKitCode: String) {
        modelManager.download(
            TranslateRemoteModel.Builder(mlKitCode).build(),
            DownloadConditions.Builder().build(),
        ).await()
    }

    suspend fun isDownloaded(language: Language): Boolean = isDownloaded(language.mlKitCode)

    suspend fun download(language: Language) = download(language.mlKitCode)

    fun close() = synchronized(translators) {
        translators.values.forEach { it.close() }
        translators.clear()
    }

    companion object {
        val URDU_LOCALE: Locale = Locale.forLanguageTag("ur")
    }
}
