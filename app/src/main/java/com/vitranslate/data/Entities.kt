package com.vitranslate.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    /** Language of the phone owner (bottom half). */
    val nearLanguage: String,
    /** Language of the other person (top half). */
    val farLanguage: String,
)

/** One spoken turn. Only text is stored; audio is never kept. */
@Entity(
    tableName = "utterances",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class UtteranceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val createdAt: Long,
    /** "NEAR" or "FAR": who spoke. */
    val side: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val sourceText: String,
    val translatedText: String,
    /** Speech end to final recognised text, in ms. */
    @ColumnInfo(defaultValue = "NULL") val recognitionMs: Long?,
    /** Final text to translated text, in ms. */
    @ColumnInfo(defaultValue = "NULL") val translationMs: Long?,
)

data class ConversationSummary(
    val id: Long,
    val startedAt: Long,
    val nearLanguage: String,
    val farLanguage: String,
    val utteranceCount: Int,
    val firstLine: String?,
)
