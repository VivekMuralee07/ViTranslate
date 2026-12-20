package com.vitranslate.pipeline

import kotlin.math.log10
import kotlin.math.sqrt

object AudioLevel {
    /** RMS loudness mapped from -60..-10 dBFS onto 0..1. */
    fun of(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0.0
        for (s in samples) sum += s * s
        val rms = sqrt(sum / samples.size)
        if (rms <= 1e-6) return 0f
        val db = 20 * log10(rms)
        return ((db + 60) / 50).toFloat().coerceIn(0f, 1f)
    }
}
