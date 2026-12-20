package com.vitranslate.data

import com.vitranslate.core.Language
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Plain-text export of a conversation, both languages per line. */
object TranscriptExport {
    fun toText(
        conversation: ConversationEntity,
        utterances: List<UtteranceEntity>,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String {
        val near = Language.fromCode(conversation.nearLanguage)
        val far = Language.fromCode(conversation.farLanguage)
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { this.timeZone = timeZone }
        val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT).apply { this.timeZone = timeZone }
        return buildString {
            appendLine("ViTranslate conversation, ${date.format(Date(conversation.startedAt))}")
            appendLine("${near.englishName} (me) and ${far.englishName}")
            appendLine()
            utterances.forEach { u ->
                val who = if (u.side == "NEAR") "Me" else "Them"
                val src = Language.fromCode(u.sourceLanguage)
                val dst = Language.fromCode(u.targetLanguage)
                appendLine("[${time.format(Date(u.createdAt))}] $who")
                appendLine("  ${src.englishName}: ${u.sourceText}")
                appendLine("  ${dst.englishName}: ${u.translatedText}${if (u.online) "  (online)" else ""}")
            }
        }
    }

    fun allToText(
        conversations: List<Pair<ConversationEntity, List<UtteranceEntity>>>,
        timeZone: TimeZone = TimeZone.getDefault(),
    ): String = conversations.joinToString("\n${"-".repeat(40)}\n\n") { (c, u) -> toText(c, u, timeZone) }
}
