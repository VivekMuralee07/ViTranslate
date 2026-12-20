package com.vitranslate.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PhraseDao {
    /** Most recently used first, then newest. */
    @Query("SELECT * FROM phrases WHERE language = :language ORDER BY lastUsedAt DESC, createdAt DESC")
    fun phrases(language: String): Flow<List<PhraseEntity>>

    @Insert
    suspend fun insert(phrase: PhraseEntity): Long

    @Query("UPDATE phrases SET lastUsedAt = :at WHERE id = :id")
    suspend fun markUsed(id: Long, at: Long)

    @Query("DELETE FROM phrases WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM phrases WHERE language = :language AND text = :text")
    suspend fun count(language: String, text: String): Int
}
