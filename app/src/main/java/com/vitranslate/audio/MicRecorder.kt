package com.vitranslate.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive

/**
 * The phone microphone at 16 kHz mono float, in [chunkMs] chunks. Collecting the flow
 * opens the mic; cancelling it closes the mic. Audio is never written anywhere.
 */
class MicRecorder(private val context: Context, private val chunkMs: Int = 100) {

    /** Throws [SecurityException] if the microphone permission is missing or was revoked. */
    @SuppressLint("MissingPermission") // checked on the first line of the flow
    fun chunks(): Flow<FloatArray> = flow {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Microphone permission is not granted")
        }
        val chunkSamples = SAMPLE_RATE * chunkMs / 1000
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT
        )
        val record = AudioRecord(
            // VOICE_RECOGNITION is tuned for ASR: no AGC pumping, flat response.
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
            maxOf(minBuffer, chunkSamples * 4 * 4),
        )
        check(record.state == AudioRecord.STATE_INITIALIZED) { "Microphone is unavailable" }

        // Platform clean-up where the phone offers it (the plan's "Clean-up" stage).
        val effects = buildList {
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(record.audioSessionId)?.let(::add)
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(record.audioSessionId)?.let(::add)
        }
        effects.forEach { it.enabled = true }

        try {
            record.startRecording()
            val buf = FloatArray(chunkSamples)
            while (currentCoroutineContext().isActive) {
                val n = record.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                if (n < 0) error("Microphone read failed: $n")
                if (n > 0) emit(buf.copyOf(n))
            }
        } finally {
            runCatching { record.stop() }
            record.release()
            effects.forEach { it.release() }
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        const val SAMPLE_RATE = 16_000
    }
}
