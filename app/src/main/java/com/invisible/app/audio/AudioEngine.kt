package com.invisible.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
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
                cached("hoho") { genHoHo() }
                cached("icq") { genIcq() }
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

    /** Голос Деда Мороза: «Хо-Хо!» и бубенцы саней. */
    fun hoHo() {
        if (enabled) play(cached("hoho") { genHoHo() })
    }

    /** Звук отправки письма в духе старых мессенджеров: «ой-ой». */
    fun icq() {
        if (enabled) play(cached("icq") { genIcq() })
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

    // ------------------------------------------------------- голос и бубенцы

    /** Приводит максимум громкости к заданному уровню. */
    private fun normalize(x: DoubleArray, target: Double) {
        var peak = 0.0
        for (v in x) peak = max(peak, abs(v))
        if (peak > 0.0) {
            val g = target / peak
            for (i in x.indices) x[i] *= g
        }
    }

    /**
     * Гласный звук: пилообразный источник голоса + три формантных резонатора.
     * f0a -> f0b: как меняется высота тона; f1..f3: форманты («о», «а» и т.д.);
     * breath: шумовое придыхание в начале («х»).
     */
    private fun addVoice(
        out: DoubleArray, startSec: Double, durSec: Double,
        f0a: Double, f0b: Double,
        f1: Double, f2: Double, f3: Double,
        vol: Double, vibrato: Double, breath: Double
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        val fr = doubleArrayOf(f1, f2, f3)
        val bw = doubleArrayOf(90.0, 110.0, 170.0)
        val gain = doubleArrayOf(1.0, 0.8, 0.5)
        val b1 = DoubleArray(3)
        val b2 = DoubleArray(3)
        val a = DoubleArray(3)
        for (k in 0 until 3) {
            val r = exp(-PI * bw[k] / SR)
            b1[k] = 2.0 * r * cos(TWO_PI * fr[k] / SR)
            b2[k] = -r * r
            a[k] = 1.0 - r
        }
        val y1 = DoubleArray(3)
        val y2 = DoubleArray(3)
        var phase = 0.0
        var seed = 12345L
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            val p = i.toDouble() / n
            val f0 = (f0a + (f0b - f0a) * p) * (1.0 + vibrato * sin(TWO_PI * 5.5 * t))
            phase += TWO_PI * f0 / SR
            if (phase > TWO_PI) phase -= TWO_PI
            val saw = phase / PI - 1.0
            seed = (seed * 1103515245L + 12345L) and 0x7fffffffL
            val noise = (seed.toDouble() / 2147483647.0) * 2.0 - 1.0
            val hn = if (t < 0.07) breath * noise * (1.0 - t / 0.07) else 0.0
            val x = saw + hn
            var s = 0.0
            for (k in 0 until 3) {
                val y = a[k] * x + b1[k] * y1[k] + b2[k] * y2[k]
                y2[k] = y1[k]
                y1[k] = y
                s += gain[k] * y
            }
            val env = min(1.0, t / 0.03) * min(1.0, (durSec - t) / 0.07) * (0.6 + 0.4 * exp(-6.0 * t))
            out[idx] += vol * env * s
        }
    }

    /** «Хо-Хо!»: два низких басовых слога и звон бубенцов. */
    private fun genHoHo(): DoubleArray {
        val buf = DoubleArray((1.9 * SR).toInt())
        addVoice(buf, 0.00, 0.46, 150.0, 118.0, 470.0, 820.0, 2500.0, 1.0, 0.025, 0.9)
        addVoice(buf, 0.58, 0.70, 132.0, 82.0, 450.0, 780.0, 2450.0, 1.0, 0.03, 0.9)
        normalize(buf, 0.80)
        val bells = doubleArrayOf(3136.0, 3951.0, 4186.0, 3520.0, 4699.0, 2794.0, 3951.0, 4186.0, 3136.0, 4699.0)
        for (k in bells.indices) {
            val at = 0.03 * k + (if (k >= 5) 0.45 else 0.0)
            addBell(buf, at, bells[k], 0.45, 0.09, 1.41, 2.0, 11.0)
        }
        return reverb(buf, 0.35, 0.8, 0.75)
    }

    /** Звук отправки: быстрое «а-ой» с падающей интонацией. */
    private fun genIcq(): DoubleArray {
        val buf = DoubleArray((0.9 * SR).toInt())
        addVoice(buf, 0.00, 0.17, 330.0, 400.0, 640.0, 1190.0, 2400.0, 1.0, 0.0, 0.0)
        addVoice(buf, 0.21, 0.40, 430.0, 250.0, 450.0, 800.0, 2500.0, 1.0, 0.012, 0.0)
        normalize(buf, 0.85)
        return reverb(buf, 0.12, 0.5, 0.6)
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
