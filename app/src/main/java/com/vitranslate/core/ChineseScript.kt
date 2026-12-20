package com.vitranslate.core

import android.icu.text.Transliterator
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Converts Simplified Chinese to Traditional for Taiwan readers. SenseVoice, Whisper and
 * ML Kit all write Simplified. Uses ICU's transliterator, built into Android 10 and later;
 * on older phones the text is left Simplified.
 */
object ChineseScript {
    /** Text as [language]'s reader should see it. */
    fun forReader(text: String, language: Language): String {
        if (!language.traditionalChinese || text.isEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return text
        }
        return Icu.toTraditional(text)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private object Icu {
        private val transliterator: Transliterator? by lazy {
            runCatching { Transliterator.getInstance("Hans-Hant") }.getOrNull()
        }

        fun toTraditional(text: String): String =
            transliterator?.let { t -> synchronized(t) { t.transliterate(text) } } ?: text
    }
}
