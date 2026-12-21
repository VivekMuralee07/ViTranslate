package com.vitranslate.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TranscriptDao {
    @Insert
    suspend fun insertConversation(conversation: ConversationEntity): Long

    @Insert
    suspend fun insertUtterance(utterance: UtteranceEntity): Long

    @Query(
        """
        SELECT c.id, c.startedAt, c.nearLanguage, c.farLanguage,
               COUNT(u.id) AS utteranceCount,
               MAX(u.createdAt) AS lastAt,
               MAX(u.online) AS anyOnline,
               (SELECT sourceText FROM utterances WHERE conversationId = c.id ORDER BY createdAt LIMIT 1) AS firstLine
        FROM conversations c LEFT JOIN utterances u ON u.conversationId = c.id
        GROUP BY c.id
        HAVING utteranceCount > 0
        ORDER BY c.startedAt DESC
        """
    )
    fun conversations(): Flow<List<ConversationSummary>>

    /** Conversations with a line containing [query], in either language. */
    @Query(
        """
        SELECT DISTINCT conversationId FROM utterances
        WHERE sourceText LIKE '%' || :query || '%' OR translatedText LIKE '%' || :query || '%'
        """
    )
    fun search(query: String): Flow<List<Long>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun conversation(id: Long): ConversationEntity?

    @Query("SELECT * FROM utterances WHERE conversationId = :conversationId ORDER BY createdAt")
    fun utterances(conversationId: Long): Flow<List<UtteranceEntity>>

    @Query("SELECT * FROM conversations WHERE id IN (SELECT DISTINCT conversationId FROM utterances) ORDER BY startedAt")
    suspend fun allConversations(): List<ConversationEntity>

    @Query("SELECT * FROM utterances WHERE conversationId = :conversationId ORDER BY createdAt")
    suspend fun utterancesOnce(conversationId: Long): List<UtteranceEntity>

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversation(id: Long)

    /** Drops conversations in which nobody said anything. */
    @Query("DELETE FROM conversations WHERE id NOT IN (SELECT DISTINCT conversationId FROM utterances)")
    suspend fun deleteEmptyConversations()
}
