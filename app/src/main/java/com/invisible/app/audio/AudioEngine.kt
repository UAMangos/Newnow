package com.invisible.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * Все звуки синтезируются программно (без аудиофайлов):
 * FM-колокольчики, затухающие обертоны и реверберация.
 */
object AudioEngine {

    private const val SR = 44100
    private const val TWO_PI = 2.0 * PI

    @Volatile
    var enabled: Boolean = true

    private val cache = HashMap<String, ShortArray>()

    private fun cached(name: String, gen: () -> DoubleArray): ShortArray =
        synchronized(cache) {
            cache.getOrPut(name) { toPcm(gen()) }
        }

    /** Заранее создаёт звуки в фоне, чтобы первое нажатие не тормозило. */
    fun warmUp() {
        Thread {
            try {
                cached("click") { genClick() }
                cached("back") { genBack() }
                cached("sonar") { genSonar() }
                cached("heart") { genHeartbeat() }
            } catch (_: Exception) {
            }
        }.start()
    }

    fun click() {
        if (enabled) play(cached("click") { genClick() })
    }

    fun back() {
        if (enabled) play(cached("back") { genBack() })
    }

    /** Звук сонара подводной лодки. */
    fun sonar() {
        if (enabled) play(cached("sonar") { genSonar() })
    }

    /** Глухой удар сердца: два быстрых удара. */
    fun heartbeat() {
        if (enabled) play(cached("heart") { genHeartbeat() })
    }

    // ---------------------------------------------------------------- синтез

    /** Стеклянный FM-колокольчик с быстрой атакой и экспоненциальным затуханием. */
    private fun addBell(
        out: DoubleArray, startSec: Double, freq: Double, durSec: Double,
        vol: Double, ratio: Double = 2.0, index: Double = 1.6, decay: Double = 7.0
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            val env = (1.0 - exp(-t * 1200.0)) * exp(-decay * t)
            val mod = index * exp(-decay * 0.8 * t)
            val s = sin(TWO_PI * freq * t + mod * sin(TWO_PI * freq * ratio * t))
            // тихий второй обертон для «воздуха»
            val air = 0.25 * sin(TWO_PI * freq * 2.0 * t) * exp(-decay * 1.6 * t)
            out[idx] += vol * env * (s + air)
        }
    }

    /** Мягкий низкий «толчок» с падающей частотой. */
    private fun addThump(
        out: DoubleArray, startSec: Double, f0: Double, f1: Double,
        durSec: Double, vol: Double, decay: Double
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val p = i.toDouble() / n
            val f = f0 + (f1 - f0) * p
            phase += TWO_PI * f / SR
            val t = i.toDouble() / SR
            val env = (1.0 - exp(-t * 600.0)) * exp(-decay * t)
            out[idx] += vol * env * sin(phase)
        }
    }

    /** Реверберация по схеме Шрёдера: 4 гребёнки и 2 all-pass фильтра. */
    private fun reverb(x: DoubleArray, wet: Double, room: Double, feedback: Double): DoubleArray {
        val combs = intArrayOf(1557, 1617, 1491, 1422).map { (it * room).toInt().coerceAtLeast(8) }
        val acc = DoubleArray(x.size)
        for (d in combs) {
            val buf = DoubleArray(d)
            var p = 0
            for (i in x.indices) {
                val y = buf[p]
                buf[p] = x[i] + y * feedback
                acc[i] += y
                p++
                if (p == d) p = 0
            }
        }
        for (d in intArrayOf(225, 556)) {
            val buf = DoubleArray(d)
            var p = 0
            for (i in acc.indices) {
                val inp = acc[i]
                val bo = buf[p]
                acc[i] = -inp + bo
                buf[p] = inp + bo * 0.5
                p++
                if (p == d) p = 0
            }
        }
        val res = DoubleArray(x.size)
        for (i in x.indices) res[i] = x[i] * (1.0 - wet * 0.5) + acc[i] * 0.22 * wet
        return res
    }

    private fun genClick(): DoubleArray {
        val buf = DoubleArray((1.5 * SR).toInt())
        addThump(buf, 0.0, 130.0, 55.0, 0.12, 0.55, 30.0)
        addBell(buf, 0.00, 659.25, 0.9, 0.42, 2.0, 1.4, 7.5)   // E5
        addBell(buf, 0.07, 987.77, 0.9, 0.38, 2.0, 1.4, 7.0)   // B5
        addBell(buf, 0.14, 1318.5, 0.9, 0.34, 3.0, 1.1, 6.5)   // E6
        return reverb(buf, 0.55, 0.9, 0.80)
    }

    private fun genBack(): DoubleArray {
        val buf = DoubleArray((1.2 * SR).toInt())
        addThump(buf, 0.0, 110.0, 50.0, 0.10, 0.45, 32.0)
        addBell(buf, 0.00, 987.77, 0.7, 0.36, 2.0, 1.2, 8.0)   // B5
        addBell(buf, 0.08, 659.25, 0.8, 0.36, 2.0, 1.2, 7.5)   // E5
        return reverb(buf, 0.5, 0.9, 0.78)
    }

    private fun genSonar(): DoubleArray {
        val buf = DoubleArray((3.4 * SR).toInt())
        fun ping(startSec: Double, f: Double, vol: Double) {
            val start = (startSec * SR).toInt()
            val n = (2.0 * SR).toInt()
            for (i in 0 until n) {
                val idx = start + i
                if (idx >= buf.size) break
                val t = i.toDouble() / SR
                val env = (1.0 - exp(-t * 2500.0)) * exp(-2.7 * t)
                val glide = f * (1.0 + 0.012 * exp(-t * 25.0))
                buf[idx] += vol * env * (sin(TWO_PI * glide * t) + 0.16 * sin(TWO_PI * glide * 2.0 * t) * exp(-3.0 * t))
            }
        }
        ping(0.0, 1250.0, 0.80)
        ping(1.25, 1180.0, 0.22)   // эхо от дна
        ping(2.15, 1130.0, 0.07)   // дальнее эхо
        return reverb(buf, 0.65, 1.7, 0.86)
    }

    private fun genHeartbeat(): DoubleArray {
        val buf = DoubleArray((0.9 * SR).toInt())
        addThump(buf, 0.00, 125.0, 62.0, 0.20, 0.95, 20.0)   // «туп»
        addThump(buf, 0.24, 108.0, 58.0, 0.20, 0.70, 22.0)   // «тук»
        return reverb(buf, 0.25, 0.6, 0.70)
    }

    // ------------------------------------------------------------- вывод звука

    private fun toPcm(x: DoubleArray): ShortArray {
        var peak = 0.0
        for (v in x) peak = max(peak, abs(v))
        val g = if (peak > 0.0) 0.88 / peak else 1.0
        return ShortArray(x.size) { (x[it] * g * 32767.0).toInt().coerceIn(-32767, 32767).toShort() }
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
                Thread.sleep(samples.size * 1000L / SR + 200L)
                track.release()
            } catch (_: Exception) {
                // звук не критичен, приложение не должно падать
            }
        }.start()
    }
}
