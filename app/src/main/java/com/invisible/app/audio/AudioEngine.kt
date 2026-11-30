package com.invisible.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Все звуки синтезируются программно (без аудиофайлов):
 * мягкие синусоиды с ADSR, затухающие обертоны и реверберация.
 */
object AudioEngine {

    private const val SR = 44100
    private const val TWO_PI = 2.0 * PI

    @Volatile
    var enabled: Boolean = true

    private val cache = HashMap<String, ShortArray>()

    private fun cached(name: String, level: Double = 0.88, gen: () -> DoubleArray): ShortArray =
        synchronized(cache) {
            cache.getOrPut(name) { toPcm(gen(), level) }
        }

    private fun cachedStereo(
        name: String,
        level: Double = 0.85,
        gen: () -> Pair<DoubleArray, DoubleArray>
    ): ShortArray =
        synchronized(cache) {
            cache.getOrPut(name) {
                val (l, r) = gen()
                toPcmStereo(l, r, level)
            }
        }

    /** Заранее создаёт звуки в фоне, чтобы первое нажатие не тормозило. */
    fun warmUp() {
        Thread {
            try {
                cached("click") { genClick() }
                cached("back") { genBack() }
                cachedStereo("sonar", 0.80) { genSonarStereo() }
                cached("heart") { genHeartbeat() }
                cached("hoho") { genHoHo() }
                cachedStereo("icq") { genIcqStereo() }
                cached("velvet", 0.60) { genVelvet() }
                cached("gpslink", 0.55) { genGpsLink() }
                cached("share", 0.60) { genShareChime() }
                cached("data", 0.55) { genDataTransfer() }
                for (k in TILE_CHORDS.indices) cached("tile$k", 0.50) { genTile(k) }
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

    /** Глубокий мягкий стерео-импульс сонара: низкий тон, плавная атака, длинное затухание. */
    fun sonar() {
        if (enabled) play(cachedStereo("sonar", 0.80) { genSonarStereo() }, true)
    }

    /**
     * Бархатный звук кнопок Wi-Fi («Сканирование сети Wi-Fi», «Кто в моей сети»):
     * низко-средние частоты, синус и треугольник, мягкий lowpass, плавная ADSR-огибающая.
     */
    fun softScan() {
        if (enabled) play(cached("velvet", 0.60) { genVelvet() })
    }

    /** Атмосферный отклик GPS: спутник посылает пакеты данных в центр радара и получает ответ. */
    fun gpsLink() {
        if (enabled) play(cached("gpslink", 0.55) { genGpsLink() })
    }

    /** Мелодичный мягкий звук кнопки «Поделиться координатами». */
    fun shareChime() {
        if (enabled) play(cached("share", 0.60) { genShareChime() })
    }

    /** Мягкий уникальный аккорд для плитки главного экрана (kind = 0..5). */
    fun tile(kind: Int) {
        if (!enabled) return
        val k = kind.coerceIn(0, TILE_CHORDS.size - 1)
        play(cached("tile$k", 0.50) { genTile(k) })
    }

    /** Тихая «передача данных»: бегущие мягкие блипы и спокойный звук приёма. */
    fun dataTransfer() {
        if (enabled) play(cached("data", 0.55) { genDataTransfer() })
    }

    /** Глухой удар сердца: два быстрых удара. */
    fun heartbeat() {
        if (enabled) play(cached("heart") { genHeartbeat() })
    }

    /** Дед Мороз: низкое «Хо-Хо-Хо!» (синтез голоса, без речи и без «Happy New Year»). */
    fun hoHo() {
        if (enabled) play(cached("hoho") { genHoHo() })
    }

    /** Звук отправки письма: мягкое стерео «а-ой». */
    fun icq() {
        if (enabled) play(cachedStereo("icq") { genIcqStereo() }, true)
    }

    // ---------------------------------------------------------------- синтез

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

    /** Мягкая «капля»: чистые синусы, плавная атака, тёплое затухание. */
    private fun addSoft(
        out: DoubleArray, startSec: Double, freq: Double, durSec: Double,
        vol: Double, decay: Double
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            val env = (1.0 - exp(-t * 180.0)) * exp(-decay * t)
            val s = sin(TWO_PI * freq * t) +
                0.28 * sin(TWO_PI * freq * 2.0 * t) * exp(-decay * 1.5 * t) +
                0.10 * sin(TWO_PI * freq * 0.5 * t)
            out[idx] += vol * env * s
        }
    }

    /** Однополюсный фильтр нижних частот: убирает резкость. */
    private fun lowpass(x: DoubleArray, cutoffHz: Double) {
        val a = 1.0 - exp(-TWO_PI * cutoffHz / SR)
        var y = 0.0
        for (i in x.indices) {
            y += a * (x[i] - y)
            x[i] = y
        }
    }

    private fun genClick(): DoubleArray {
        val buf = DoubleArray((1.4 * SR).toInt())
        addSoft(buf, 0.00, 523.25, 0.9, 0.40, 5.5)   // C5
        addSoft(buf, 0.07, 783.99, 0.9, 0.32, 5.5)   // G5
        addSoft(buf, 0.14, 1046.50, 0.9, 0.22, 6.0)  // C6
        val r = reverb(buf, 0.45, 0.9, 0.78)
        lowpass(r, 5200.0)
        return r
    }

    private fun genBack(): DoubleArray {
        val buf = DoubleArray((1.2 * SR).toInt())
        addSoft(buf, 0.00, 783.99, 0.8, 0.36, 6.0)   // G5
        addSoft(buf, 0.08, 523.25, 0.9, 0.38, 5.5)   // C5
        val r = reverb(buf, 0.45, 0.9, 0.78)
        lowpass(r, 5000.0)
        return r
    }

    /** Глубокое сердцебиение: низкий бас плюс гармоники, чтобы было слышно и на динамике телефона. */
    private fun genHeartbeat(): DoubleArray {
        val buf = DoubleArray((1.1 * SR).toInt())
        addThump(buf, 0.00, 70.0, 42.0, 0.30, 1.00, 13.0)    // «туп»: саб-бас
        addThump(buf, 0.00, 125.0, 62.0, 0.22, 0.90, 18.0)
        addThump(buf, 0.27, 62.0, 40.0, 0.30, 0.85, 14.0)    // «тук»
        addThump(buf, 0.27, 108.0, 58.0, 0.22, 0.75, 19.0)
        // мягкое насыщение даёт верхние гармоники: громче и плотнее
        for (i in buf.indices) buf[i] = tanh(2.6 * buf[i])
        return reverb(buf, 0.22, 0.6, 0.70)
    }

    // ------------------------------------------------------------------ голос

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
        vol: Double, vibrato: Double, breath: Double, soft: Boolean = false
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
        var lp = 0.0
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
            lp += 0.12 * (saw - lp)
            val x = (if (soft) lp * 3.0 else saw) + hn
            var s = 0.0
            for (k in 0 until 3) {
                val y = a[k] * x + b1[k] * y1[k] + b2[k] * y2[k]
                y2[k] = y1[k]
                y1[k] = y
                s += gain[k] * y
            }
            val env = min(1.0, t / (if (soft) 0.05 else 0.03)) * min(1.0, (durSec - t) / 0.08) * (0.6 + 0.4 * exp(-6.0 * t))
            out[idx] += vol * env * s
        }
    }

    /** «Хо-Хо-Хо!»: три низких басовых слога. */
    private fun genHoHo(): DoubleArray {
        val buf = DoubleArray((2.0 * SR).toInt())
        addVoice(buf, 0.00, 0.42, 150.0, 120.0, 470.0, 820.0, 2500.0, 1.0, 0.025, 0.9, true)
        addVoice(buf, 0.50, 0.42, 140.0, 108.0, 470.0, 820.0, 2500.0, 1.0, 0.025, 0.9, true)
        addVoice(buf, 1.00, 0.80, 130.0, 80.0, 450.0, 780.0, 2450.0, 1.0, 0.03, 0.9, true)
        normalize(buf, 0.80)
        lowpass(buf, 4500.0)
        return reverb(buf, 0.30, 0.8, 0.72)
    }

    /** Звук отправки: быстрое «а-ой» с падающей интонацией. */
    /**
     * Мягкое «а-ой» в стерео: первый слог слева, второй справа,
     * у каналов разная реверберация, поэтому звук объёмный.
     */
    private fun genIcqStereo(): Pair<DoubleArray, DoubleArray> {
        val n = (1.3 * SR).toInt()
        val a = DoubleArray(n)
        val b = DoubleArray(n)
        addVoice(a, 0.00, 0.22, 300.0, 350.0, 600.0, 1100.0, 2400.0, 1.0, 0.0, 0.0, true)
        addVoice(b, 0.24, 0.50, 380.0, 235.0, 450.0, 800.0, 2500.0, 1.0, 0.012, 0.0, true)
        normalize(a, 0.80)
        normalize(b, 0.80)
        val l = DoubleArray(n) { a[it] * 0.90 + b[it] * 0.35 }
        val r = DoubleArray(n) { a[it] * 0.35 + b[it] * 0.90 }
        val lr = reverb(l, 0.40, 0.95, 0.80)
        val rr = reverb(r, 0.40, 1.10, 0.80)
        lowpass(lr, 4200.0)
        lowpass(rr, 4200.0)
        return Pair(lr, rr)
    }


    // ------------------------------------------------- мягкие тона с ADSR

    /** Аккорды плиток: у каждой плитки свой. */
    private val TILE_CHORDS = arrayOf(
        doubleArrayOf(261.63, 329.63, 392.00),           // Мой телефон: C
        doubleArrayOf(293.66, 369.99, 440.00),           // Wi-Fi: D
        doubleArrayOf(329.63, 392.00, 493.88),           // Bluetooth: Em
        doubleArrayOf(392.00, 493.88, 587.33),           // GPS: G
        doubleArrayOf(440.00, 554.37, 659.25),           // Сотовая станция: A
        doubleArrayOf(349.23, 440.00, 523.25, 659.25)    // Погода: Fmaj7
    )

    /** Плавная ступенька 0..1 (без углов на стыках). */
    private fun smooth(x: Double): Double {
        val c = x.coerceIn(0.0, 1.0)
        return c * c * (3.0 - 2.0 * c)
    }

    /**
     * Чистая синусоида с огибающей ADSR: плавная атака, мягкий спад до уровня
     * удержания, медленное затухание и косинусное release до нуля: щелчков нет.
     */
    private fun addAdsr(
        out: DoubleArray, startSec: Double, freq: Double, durSec: Double, vol: Double,
        attack: Double = 0.035, decay: Double = 0.14, sustain: Double = 0.55, release: Double = 0.40
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            var env = when {
                t < attack -> sin(0.5 * PI * (t / attack)).let { it * it }
                t < attack + decay -> 1.0 - (1.0 - sustain) * smooth((t - attack) / decay)
                else -> sustain * exp(-1.7 * (t - attack - decay))
            }
            if (t > durSec - release) {
                env *= 0.5 * (1.0 + cos(PI * (t - (durSec - release)) / release))
            }
            val w = sin(TWO_PI * freq * t) +
                0.50 * sin(TWO_PI * freq * 1.003 * t) +
                0.16 * sin(TWO_PI * freq * 2.0 * t) * exp(-4.0 * t)
            out[idx] += vol * env * w
        }
    }

    /** Аккорд плитки: лёгкое арпеджио (по 45 мс) и мягкая реверберация. */
    private fun genTile(kind: Int): DoubleArray {
        val chord = TILE_CHORDS[kind.coerceIn(0, TILE_CHORDS.size - 1)]
        val buf = DoubleArray((1.5 * SR).toInt())
        for (k in chord.indices) {
            addAdsr(buf, 0.045 * k, chord[k], 1.0, 0.34 / (1.0 + 0.15 * k))
        }
        val r = reverb(buf, 0.35, 0.9, 0.74)
        lowpass(r, 3600.0)
        return r
    }

    /** Одна «нота» низкого тона с плавающей частотой, плавной атакой и длинным хвостом. */
    private fun addDeep(
        out: DoubleArray, startSec: Double, f0: Double, f1: Double, durSec: Double,
        vol: Double, attack: Double, decay: Double
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            val f = f1 + (f0 - f1) * exp(-3.0 * t)
            phase += TWO_PI * f / SR
            var env = sin(0.5 * PI * min(1.0, t / attack)).let { it * it } * exp(-decay * t)
            val tail = 0.25
            if (t > durSec - tail) env *= 0.5 * (1.0 + cos(PI * (t - (durSec - tail)) / tail))
            val s = sin(phase) +
                0.32 * sin(2.0 * phase) * exp(-1.5 * t) +
                0.10 * sin(3.0 * phase) * exp(-2.5 * t)
            out[idx] += vol * env * s
        }
    }

    /** Сонар: глубокий мягкий импульс и два эха; в каналах разная реверберация, звук объёмный. */
    private fun genSonarStereo(): Pair<DoubleArray, DoubleArray> {
        val n = (4.2 * SR).toInt()
        val l = DoubleArray(n)
        val r = DoubleArray(n)
        addDeep(l, 0.00, 150.0, 104.0, 2.4, 0.90, 0.10, 1.5)
        addDeep(r, 0.02, 150.0, 104.0, 2.4, 0.90, 0.10, 1.5)
        addDeep(l, 1.35, 138.0, 98.0, 2.0, 0.34, 0.12, 1.9)
        addDeep(r, 1.47, 138.0, 98.0, 2.0, 0.34, 0.12, 1.9)
        addDeep(l, 2.55, 128.0, 92.0, 1.6, 0.14, 0.14, 2.3)
        addDeep(r, 2.43, 128.0, 92.0, 1.6, 0.14, 0.14, 2.3)
        val lr = reverb(l, 0.60, 1.5, 0.84)
        val rr = reverb(r, 0.60, 1.8, 0.84)
        lowpass(lr, 1100.0)
        lowpass(rr, 1100.0)
        return Pair(lr, rr)
    }

    /** Данные идут от вышки к телефону: бегущие мягкие блипы, потом спокойный звук приёма. */
    private fun genDataTransfer(): DoubleArray {
        val buf = DoubleArray((2.8 * SR).toInt())
        val notes = doubleArrayOf(880.0, 988.0, 1174.7, 1318.5, 1480.0)
        var t0 = 0.0
        var k = 0
        while (t0 < 1.45) {
            val f = notes[(k * 3 + k / 2) % notes.size]
            addAdsr(buf, t0, f, 0.16, 0.10 + 0.05 * (t0 / 1.45), 0.018, 0.04, 0.5, 0.09)
            t0 += 0.095
            k++
        }
        addAdsr(buf, 1.62, 784.0, 0.9, 0.26, 0.05, 0.15, 0.5, 0.5)
        addAdsr(buf, 1.70, 1174.7, 0.9, 0.18, 0.05, 0.15, 0.5, 0.5)
        val r = reverb(buf, 0.35, 0.8, 0.72)
        lowpass(r, 3200.0)
        return r
    }

    // ------------------------------------------------- бархатные тона (Wi-Fi, GPS)

    private fun triangleWave(phase: Double): Double = (2.0 / PI) * asin(sin(phase))

    /** Нижние частоты без писка: несколько проходов однополюсного фильтра дают крутой спад. */
    private fun softLowpass(x: DoubleArray, cutoffHz: Double, passes: Int = 3) {
        repeat(passes) { lowpass(x, cutoffHz) }
    }

    /**
     * Бархатная нота: чистый синус плюс немного треугольника, лёгкое расстроенное дублирование,
     * ADSR без щелчков (атака sin², спад до sustain, медленное затухание, косинусный release).
     */
    private fun addVelvet(
        out: DoubleArray, startSec: Double, freq: Double, durSec: Double, vol: Double,
        attack: Double, decay: Double, sustain: Double, release: Double
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            var env = when {
                t < attack -> sin(0.5 * PI * (t / attack)).let { it * it }
                t < attack + decay -> 1.0 - (1.0 - sustain) * smooth((t - attack) / decay)
                else -> sustain * exp(-0.9 * (t - attack - decay))
            }
            if (t > durSec - release) {
                env *= 0.5 * (1.0 + cos(PI * (t - (durSec - release)) / release))
            }
            val w = sin(TWO_PI * freq * t) +
                0.55 * sin(TWO_PI * freq * 1.002 * t) +
                0.22 * triangleWave(TWO_PI * freq * 0.5 * t)
            out[idx] += vol * env * w
        }
    }

    /** Глубокий бархатный «вздох»: тихий нижний тон и мягкая квинта, всё ниже ~900 Гц. */
    private fun genVelvet(): DoubleArray {
        val buf = DoubleArray((2.2 * SR).toInt())
        addVelvet(buf, 0.00, 146.83, 1.9, 0.55, 0.16, 0.35, 0.55, 0.95)   // D3
        addVelvet(buf, 0.03, 220.00, 1.8, 0.42, 0.20, 0.35, 0.50, 0.95)   // A3
        addVelvet(buf, 0.10, 293.66, 1.5, 0.22, 0.24, 0.30, 0.45, 0.85)   // D4
        val r = reverb(buf, 0.40, 1.0, 0.78)
        softLowpass(r, 900.0)
        return r
    }

    /**
     * Связь спутник - радар (цикл 3.2 с, как в анимации): мягкий разгон при отправке,
     * три тихих «пакета», приход в центр радара и спокойный ответ. Без высоких частот.
     */
    private fun genGpsLink(): DoubleArray {
        val buf = DoubleArray((3.4 * SR).toInt())
        addVelvet(buf, 0.00, 174.61, 1.3, 0.40, 0.30, 0.30, 0.50, 0.70)   // F3: старт
        addVelvet(buf, 0.10, 261.63, 0.5, 0.10, 0.04, 0.10, 0.50, 0.30)   // пакеты
        addVelvet(buf, 0.32, 329.63, 0.5, 0.10, 0.04, 0.10, 0.50, 0.30)
        addVelvet(buf, 0.54, 392.00, 0.5, 0.10, 0.04, 0.10, 0.50, 0.30)
        addVelvet(buf, 1.22, 196.00, 1.5, 0.34, 0.06, 0.25, 0.45, 0.90)   // приход в центр
        addVelvet(buf, 1.24, 293.66, 1.3, 0.20, 0.06, 0.25, 0.45, 0.80)
        addVelvet(buf, 1.92, 246.94, 1.2, 0.14, 0.10, 0.25, 0.45, 0.80)   // ответ
        val r = reverb(buf, 0.45, 1.1, 0.80)
        softLowpass(r, 1100.0)
        return r
    }

    /** Мелодичное мягкое арпеджио (пентатоника G): синус и треугольник, фильтр срезает верх. */
    private fun genShareChime(): DoubleArray {
        val buf = DoubleArray((2.0 * SR).toInt())
        val notes = doubleArrayOf(392.00, 493.88, 587.33, 783.99)           // G4 B4 D5 G5
        for (k in notes.indices) {
            addVelvet(buf, 0.11 * k, notes[k], 1.2, 0.34 / (1.0 + 0.2 * k), 0.025, 0.12, 0.50, 0.70)
        }
        val r = reverb(buf, 0.40, 1.0, 0.78)
        softLowpass(r, 2400.0)
        return r
    }

    // ------------------------------------------------------------- вывод звука

    private fun toPcm(x: DoubleArray, level: Double = 0.88): ShortArray {
        var peak = 0.0
        for (v in x) peak = max(peak, abs(v))
        val g = if (peak > 0.0) level / peak else 1.0
        return ShortArray(x.size) { (x[it] * g * 32767.0).toInt().coerceIn(-32767, 32767).toShort() }
    }

    /** Стерео: два канала чередуются, громкость выравнивается по обоим сразу. */
    private fun toPcmStereo(l: DoubleArray, r: DoubleArray, level: Double = 0.85): ShortArray {
        var peak = 0.0
        for (v in l) peak = max(peak, abs(v))
        for (v in r) peak = max(peak, abs(v))
        val g = if (peak > 0.0) level / peak else 1.0
        val n = min(l.size, r.size)
        val out = ShortArray(n * 2)
        for (i in 0 until n) {
            out[2 * i] = (l[i] * g * 32767.0).toInt().coerceIn(-32767, 32767).toShort()
            out[2 * i + 1] = (r[i] * g * 32767.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun play(samples: ShortArray, stereo: Boolean = false) {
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
                            .setChannelMask(if (stereo) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(samples, 0, samples.size)
                track.play()
                val frames = if (stereo) samples.size / 2 else samples.size
                Thread.sleep(frames * 1000L / SR + 200L)
                track.release()
            } catch (_: Exception) {
                // звук не критичен, приложение не должно падать
            }
        }.start()
    }
}
