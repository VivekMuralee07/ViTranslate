package com.vitranslate.data

import com.vitranslate.core.LanguagePair
import com.vitranslate.core.Side
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class TranscriptRepository(private val dao: TranscriptDao) {
    fun conversations() = dao.conversations()
    fun search(query: String) = dao.search(query)
    fun utterances(conversationId: Long) = dao.utterances(conversationId)
    suspend fun conversation(id: Long) = dao.conversation(id)
    suspend fun delete(id: Long) = dao.deleteConversation(id)

    /** Every saved conversation as one text file, oldest first. */
    suspend fun exportAll(): String = TranscriptExport.allToText(
        dao.allConversations().map { it to dao.utterancesOnce(it.id) },
    )

    /** A conversation whose row is written on its first utterance, so silent sessions leave nothing. */
    inner class Session(private val pair: LanguagePair, private val startedAt: Long) {
        private val mutex = Mutex()
        private var id: Long? = null

        suspend fun add(
            side: Side,
            sourceText: String,
            translatedText: String,
            recognitionMs: Long?,
            translationMs: Long?,
            online: Boolean = false,
        ) = mutex.withLock {
            val conversationId = id ?: dao.insertConversation(
                ConversationEntity(
                    startedAt = startedAt,
                    nearLanguage = pair.near.code,
                    farLanguage = pair.far.code,
                )
            ).also { id = it }
            dao.insertUtterance(
                UtteranceEntity(
                    conversationId = conversationId,
                    createdAt = System.currentTimeMillis(),
                    side = side.name,
                    sourceLanguage = pair.languageOf(side).code,
                    targetLanguage = pair.languageOf(pair.otherSide(side)).code,
                    sourceText = sourceText,
                    translatedText = translatedText,
                    recognitionMs = recognitionMs,
                    translationMs = translationMs,
                    online = online,
                )
            )
        }
    }

    fun newSession(pair: LanguagePair) = Session(pair, System.currentTimeMillis())
}
