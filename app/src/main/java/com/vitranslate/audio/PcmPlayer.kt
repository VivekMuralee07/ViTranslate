package com.vitranslate.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import kotlinx.coroutines.delay

/**
 * Streams mono audio to the speaker as it arrives: Kokoro's generated samples or the
 * online relay's translated speech. Writes block, so call from a background dispatcher.
 */
class PcmPlayer(val sampleRate: Int) {
    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .setAudioFormat(
            AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build(),
        )
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(
            maxOf(
                AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT),
                sampleRate * 4 / 4, // 250 ms
            ),
        )
        .build()

    private var framesWritten = 0L
    @Volatile private var stopped = false

    fun write(samples: FloatArray) {
        if (stopped || samples.isEmpty()) return
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
        track.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING)
        framesWritten += samples.size
    }

    /** 16-bit little-endian PCM, as the relay sends it. */
    fun writePcm16(bytes: ByteArray) = write(pcm16ToFloat(bytes))

    /** Returns once everything written has been heard, or the player was stopped. */
    suspend fun drain() {
        if (stopped || framesWritten == 0L) return
        // In stream mode stop() plays out what is buffered, then stops.
        track.stop()
        val deadline = SystemClock.elapsedRealtime() + framesWritten * 1000 / sampleRate + 1000
        while (!stopped && SystemClock.elapsedRealtime() < deadline) {
            val played = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            if (played >= framesWritten) break
            delay(20)
        }
    }

    /** Cuts the sound off at once. */
    fun stop() {
        stopped = true
        runCatching {
            track.pause()
            track.flush()
        }
    }

    fun release() {
        stopped = true
        track.release()
    }

    companion object {
        fun pcm16ToFloat(bytes: ByteArray): FloatArray {
            val out = FloatArray(bytes.size / 2)
            for (i in out.indices) {
                val lo = bytes[2 * i].toInt() and 0xFF
                val hi = bytes[2 * i + 1].toInt()
                out[i] = ((hi shl 8) or lo) / 32768f
            }
            return out
        }

        fun floatToPcm16(samples: FloatArray): ByteArray {
            val out = ByteArray(samples.size * 2)
            for (i in samples.indices) {
                val v = (samples[i].coerceIn(-1f, 1f) * 32767f).toInt()
                out[2 * i] = v.toByte()
                out[2 * i + 1] = (v shr 8).toByte()
            }
            return out
        }
    }
}
