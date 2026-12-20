package com.vitranslate.pipeline

import com.vitranslate.core.Language
import com.vitranslate.models.ModelCatalog
import com.vitranslate.models.ModelSpec

/**
 * Watches recognition time per language and suggests a smaller model when the phone keeps
 * missing the plan's 2.5 s worst case, as long sessions warm the phone and slow it down.
 * Suggests once per language per conversation.
 */
class SlowRecognitionAdvisor(
    private val limitMs: Long = 2_500,
    private val window: Int = 3,
) {
    private val recent = mutableMapOf<Language, ArrayDeque<Long>>()
    private val warned = mutableSetOf<Language>()

    /** Returns a message to show, or null. */
    fun record(language: Language, recognitionMs: Long, model: ModelSpec): String? {
        val times = recent.getOrPut(language) { ArrayDeque() }
        times.addLast(recognitionMs)
        if (times.size > window) times.removeFirst()
        if (language in warned || times.size < window || times.any { it <= limitMs }) return null
        val smaller = ModelCatalog.smallerThan(model) ?: return null
        warned += language
        return "${language.englishName} recognition is slow on this phone. " +
            "Try ${smaller.displayName.substringBefore(',')} in Settings."
    }
}
