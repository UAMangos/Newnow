package com.invisible.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Звуки генерируются программно (без аудиофайлов).
 */
object AudioEngine {

    private const val SR = 22050

    @Volatile
    var enabled: Boolean = true

    private fun tone(freq: Double, ms: Int, volume: Double): ShortArray {
        val n = SR * ms / 1000
        val out = ShortArray(n)
        var phase = 0.0
        for (i in 0 until n) {
            val p = i.toDouble() / n
            phase += 2.0 * PI * freq / SR
            val env = min(1.0, p * 25.0) * (1.0 - p) * (1.0 - p)
            out[i] = (sin(phase) * env * volume * 32767.0).toInt().toShort()
        }
        return out
    }

    private fun play(samples: ShortArray) {
        Thread {
            try {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep(samples.size * 1000L / SR + 150L)
                track.release()
            } catch (_: Exception) {
                // звук не критичен, приложение не должно падать
            }
        }.start()
    }

    /** Мягкий сигнал при нажатии. */
    fun click() {
        if (!enabled) return
        play(tone(784.0, 70, 0.35) + tone(1175.0, 140, 0.35))
    }

    /** Звук сонара, как на подводной лодке: пинг и два затухающих эха. */
    fun sonar() {
        if (!enabled) return
        val total = SR * 1800 / 1000
        val buf = DoubleArray(total)
        fun addPing(startMs: Int, volume: Double) {
            val start = SR * startMs / 1000
            val n = SR * 420 / 1000
            var phase = 0.0
            for (i in 0 until n) {
                val p = i.toDouble() / n
                val f = 1250.0 - 350.0 * p
                phase += 2.0 * PI * f / SR
                val env = min(1.0, p * 40.0) * exp(-5.0 * p)
                val idx = start + i
                if (idx < total) buf[idx] += sin(phase) * env * volume
            }
        }
        addPing(0, 0.55)
        addPing(520, 0.22)
        addPing(1000, 0.09)
        play(ShortArray(total) { (buf[it].coerceIn(-1.0, 1.0) * 32767.0).toInt().toShort() })
    }
}
