package com.vitranslate.core

import android.app.ActivityManager
import android.content.Context

/**
 * How capable the phone is, so model choices fit it (the plan's "models by phone tier").
 * Decided once from memory and core count; the user can still pick any model in Settings.
 */
enum class DeviceTier(val label: String) {
    LOW("Entry-level"),
    MID("Mid-range"),
    HIGH("High-end"),
    ;

    /** Threads for one recogniser: leave room for the UI, audio and the other side's model. */
    val recogniserThreads: Int get() = if (this == HIGH) 4 else 2

    /** Kokoro runs at about real time on a fast phone and too slowly on an entry-level one. */
    val canRunKokoro: Boolean get() = this != LOW
}

data class DeviceProfile(val tier: DeviceTier, val ramGb: Double, val cores: Int) {
    val summary: String get() = "${tier.label} · %.0f GB memory · $cores cores".format(ramGb)

    companion object {
        /** Pure so it can be unit-tested. A phone sold as 8 GB reports a little under that. */
        fun classify(ramBytes: Long, cores: Int, lowRamDevice: Boolean): DeviceTier {
            val gb = ramBytes / GIB
            return when {
                lowRamDevice || gb < 3.5 || cores < 6 -> DeviceTier.LOW
                gb >= 7.0 && cores >= 8 -> DeviceTier.HIGH
                else -> DeviceTier.MID
            }
        }

        fun detect(context: Context): DeviceProfile {
            val am = context.getSystemService(ActivityManager::class.java)
            val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
            val cores = Runtime.getRuntime().availableProcessors()
            val tier = classify(info.totalMem, cores, am.isLowRamDevice)
            return DeviceProfile(tier, info.totalMem / GIB, cores)
        }

        private const val GIB = 1024.0 * 1024 * 1024
    }
}
