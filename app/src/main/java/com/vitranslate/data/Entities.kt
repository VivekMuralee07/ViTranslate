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
    /** Translated by the online service (through the relay) rather than on the phone. */
    @ColumnInfo(defaultValue = "0") val online: Boolean = false,
)

/** A saved phrase card: something the owner says often, kept in the owner's language. */
@Entity(tableName = "phrases", indices = [Index("language")])
data class PhraseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Language code of [text]. */
    val language: String,
    val text: String,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "0") val lastUsedAt: Long = 0,
)

data class ConversationSummary(
    val id: Long,
    val startedAt: Long,
    val nearLanguage: String,
    val farLanguage: String,
    val utteranceCount: Int,
    val firstLine: String?,
    val lastAt: Long? = null,
    val anyOnline: Boolean = false,
)

/**
 * A picture translated with the camera and kept by its owner: the photo is a JPEG in the app's
 * own storage at [imagePath]; [itemsJson] holds each piece of text, its translation and where it
 * sits (see com.vitranslate.camera.ScanItem).
 */
@Entity(tableName = "scans")
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    /** Language code read, or "auto" when each piece was detected. */
    val fromLanguage: String,
    val toLanguage: String,
    val imagePath: String,
    val imageWidth: Int,
    val imageHeight: Int,
    /** The first translation, for the history list. */
    val title: String,
    val itemsJson: String,
    @ColumnInfo(defaultValue = "0") val online: Boolean = false,
)
