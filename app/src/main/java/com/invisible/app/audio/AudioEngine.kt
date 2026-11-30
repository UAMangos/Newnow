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

    /** Пиковая громкость сердцебиения: на ~28% ниже прежних 0.88, чтобы динамик не хрипел. */
    private const val HEART_LEVEL = 0.63

    /** Активные дорожки заставки: только их глушит плавный fade-out при выходе на главный экран. */
    private val splashTracks = ArrayList<AudioTrack>()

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
                cached("heart", HEART_LEVEL) { genHeartbeat() }
                cached("hoho") { genHoHo() }
                cachedStereo("icq") { genIcqStereo() }
                cached("wifisearch", 0.60) { genWifiSearch() }
                cached("gpslink", 0.55) { genGpsLink() }
                cached("share", 0.60) { genShareChime() }
                cached("sota", 0.55) { genSotaPulse() }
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
     * Звук кнопок Wi-Fi («Сканирование сети Wi-Fi», «Кто в моей сети»): воздушный радиопоиск.
     * Мягкий «эфир» (полосовой шум с плывущей частотой), тихие поисковые тоны и спокойный аккорд
     * «сеть найдена». Всё ниже ~2 кГц, без писка.
     */
    fun softScan() {
        if (enabled) play(cached("wifisearch", 0.60) { genWifiSearch() })
    }

    /** Обмен сигналами GPS: космический перелив (плавные глиссандо и каскад пентатоники). */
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

    /** Передача сигнала SOTA: плавный радиоимпульс от вышки и мягкий «приём» на телефоне. */
    fun dataTransfer() {
        if (enabled) play(cached("sota", 0.55) { genSotaPulse() })
    }

    /** Тёплый удар сердца (два удара, 110-220 Гц): помечен как звук заставки для fade-out. */
    fun heartbeat() {
        if (enabled) play(cached("heart", HEART_LEVEL) { genHeartbeat() }, splash = true)
    }

    /**
     * Плавно (косинусная кривая) гасит громкость всех звуков заставки за [durationMs] мс
     * и затем останавливает их. Звуки главного экрана не затрагиваются.
     */
    fun fadeOutSplash(durationMs: Long = 900L) {
        Thread {
            try {
                val steps = (durationMs / 30L).toInt().coerceAtLeast(1)
                for (s in 1..steps) {
                    val p = s.toDouble() / steps
                    val g = (0.5 * (1.0 + cos(PI * p))).toFloat()
                    val snap = synchronized(splashTracks) { ArrayList(splashTracks) }
                    for (tr in snap) runCatching { tr.setVolume(g) }
                    Thread.sleep(30L)
                }
                val snap = synchronized(splashTracks) { ArrayList(splashTracks) }
                for (tr in snap) runCatching { tr.setVolume(0f); tr.stop() }
            } catch (_: Exception) {
            }
        }.start()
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
            val env = (1.0 - exp(-t * 350.0)) * exp(-decay * t)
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

    /**
     * Фильтр верхних частот: два каскада биквада Баттерворта (2-й порядок, Q = 0.707),
     * итого 24 дБ/окт. Срезает саб-бас, который маленький динамик телефона превращает в хрип.
     */
    private fun highpass(x: DoubleArray, cutoffHz: Double, passes: Int = 2) {
        val w0 = TWO_PI * cutoffHz / SR
        val cw = cos(w0)
        val alpha = sin(w0) * 0.70710678
        val a0 = 1.0 + alpha
        val b0 = (1.0 + cw) / 2.0 / a0
        val b1 = -(1.0 + cw) / a0
        val b2 = b0
        val a1 = -2.0 * cw / a0
        val a2 = (1.0 - alpha) / a0
        repeat(passes) {
            var x1 = 0.0
            var x2 = 0.0
            var y1 = 0.0
            var y2 = 0.0
            for (i in x.indices) {
                val xi = x[i]
                val y = b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1
                x1 = xi
                y2 = y1
                y1 = y
                x[i] = y
            }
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

    /** Кнопка «Назад»: мягкий нисходящий аккорд (C5 A4 F4 C4, арпеджио сверху вниз). */
    private fun genBack(): DoubleArray {
        val buf = DoubleArray((1.5 * SR).toInt())
        val notes = doubleArrayOf(523.25, 440.00, 349.23, 261.63)
        for (k in notes.indices) {
            addVelvet(buf, 0.075 * k, notes[k], 1.0, 0.26 + 0.02 * k, 0.018, 0.12, 0.45, 0.55)
        }
        val r = reverb(buf, 0.40, 0.9, 0.76)
        softLowpass(r, 1900.0, 2)
        return r
    }

    /**
     * Тёплое сердцебиение для динамика телефона: базовая частота 110-180 Гц и гармоника 220 Гц
     * (саб-баса нет), мягкое насыщение, Highpass 85 Гц и срез верхнего «дребезга».
     */
    private fun genHeartbeat(): DoubleArray {
        val buf = DoubleArray((1.1 * SR).toInt())
        addThump(buf, 0.00, 165.0, 128.0, 0.30, 1.00, 13.0)   // «туп»
        addThump(buf, 0.00, 220.0, 208.0, 0.24, 0.45, 17.0)   // гармоника 220 Гц
        addThump(buf, 0.27, 140.0, 112.0, 0.30, 0.85, 14.0)   // «тук»
        addThump(buf, 0.27, 220.0, 204.0, 0.24, 0.40, 18.0)
        for (i in buf.indices) buf[i] = tanh(1.4 * buf[i])
        val r = reverb(buf, 0.22, 0.6, 0.70)
        highpass(r, 85.0)
        lowpass(r, 2400.0)
        return r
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
        doubleArrayOf(440.00, 554.37, 659.25),           // SOTA: A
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

    /**
     * Плавный радиоимпульс SOTA (цикл ~3 с, как анимация вышки): две мягкие глиссандо-волны
     * уходят вверх от вышки, в момент «долёта» звучит тихий двойной тон приёма. Без писка.
     */
    private fun genSotaPulse(): DoubleArray {
        val buf = DoubleArray((3.0 * SR).toInt())
        addGlide(buf, 0.00, 220.0, 523.25, 1.75, 0.42, 0.55, 0.45)
        addGlide(buf, 0.10, 330.0, 659.25, 1.65, 0.15, 0.60, 0.45)
        addVelvet(buf, 1.62, 392.00, 1.2, 0.22, 0.05, 0.15, 0.50, 0.80)   // G4
        addVelvet(buf, 1.66, 587.33, 1.1, 0.14, 0.05, 0.15, 0.50, 0.80)   // D5
        val r = reverb(buf, 0.40, 0.9, 0.74)
        softLowpass(r, 2000.0, 2)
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

    /** Плавное глиссандо чистого синуса: sin²-атака, косинусный release, лёгкое «дыхание» громкости. */
    private fun addGlide(
        out: DoubleArray, startSec: Double, fa: Double, fb: Double, durSec: Double,
        vol: Double, attack: Double, release: Double
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            val p = i.toDouble() / n
            phase += TWO_PI * (fa + (fb - fa) * smooth(p)) / SR
            var env = sin(0.5 * PI * min(1.0, t / attack)).let { it * it }
            if (t > durSec - release) {
                env *= 0.5 * (1.0 + cos(PI * (t - (durSec - release)) / release))
            }
            val breath = 1.0 + 0.10 * sin(TWO_PI * 5.0 * t)
            val w = sin(phase) + 0.50 * sin(1.004 * phase) + 0.18 * sin(2.0 * phase) * exp(-2.0 * t)
            out[idx] += vol * env * breath * w
        }
    }

    /** «Эфир»: полосовой шум (фильтр Чемберлина), центральная частота плавно плывёт от fa к fb. */
    private fun addAirSweep(
        out: DoubleArray, startSec: Double, durSec: Double, fa: Double, fb: Double, vol: Double
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        var low = 0.0
        var band = 0.0
        var seed = 987654321L
        val q = 0.35
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val p = i.toDouble() / n
            val fc = fa + (fb - fa) * smooth(p)
            val f = 2.0 * sin(PI * fc / SR)
            seed = (seed * 1103515245L + 12345L) and 0x7fffffffL
            val noise = (seed.toDouble() / 2147483647.0) * 2.0 - 1.0
            low += f * band
            val high = noise - low - q * band
            band += f * high
            val env = sin(PI * p).let { it * it }
            out[idx] += vol * env * band
        }
    }

    /**
     * Wi-Fi: воздушный радиопоиск. Эфир плывёт вверх, три тихих поисковых тона,
     * затем спокойный аккорд «сеть найдена» и мягкий спад эфира. Всё ниже ~2 кГц.
     */
    private fun genWifiSearch(): DoubleArray {
        val buf = DoubleArray((2.8 * SR).toInt())
        addAirSweep(buf, 0.00, 1.7, 500.0, 1500.0, 0.35)
        addAirSweep(buf, 1.45, 1.1, 1200.0, 700.0, 0.20)
        addVelvet(buf, 0.30, 440.00, 0.7, 0.16, 0.03, 0.12, 0.40, 0.45)   // A4
        addVelvet(buf, 0.62, 587.33, 0.7, 0.16, 0.03, 0.12, 0.40, 0.45)   // D5
        addVelvet(buf, 0.94, 659.25, 0.7, 0.16, 0.03, 0.12, 0.40, 0.45)   // E5
        addVelvet(buf, 1.45, 220.00, 1.2, 0.12, 0.06, 0.20, 0.45, 0.80)   // A3
        addVelvet(buf, 1.45, 440.00, 1.2, 0.20, 0.06, 0.20, 0.45, 0.80)   // A4
        addVelvet(buf, 1.48, 659.25, 1.1, 0.15, 0.06, 0.20, 0.45, 0.80)   // E5
        val r = reverb(buf, 0.50, 1.0, 0.78)
        softLowpass(r, 2300.0, 2)
        return r
    }

    /**
     * GPS: космический перелив (цикл 3.4 с, как анимация): глиссандо «отправка» вверх,
     * каскад пентатоники D вверх, приход в центр радара и ответный каскад вниз. Без высоких частот.
     */
    private fun genGpsLink(): DoubleArray {
        val buf = DoubleArray((3.4 * SR).toInt())
        addGlide(buf, 0.00, 196.0, 392.0, 1.5, 0.30, 0.45, 0.60)
        addGlide(buf, 1.30, 392.0, 246.94, 1.8, 0.24, 0.30, 0.90)
        val up = doubleArrayOf(293.66, 369.99, 440.00, 587.33, 739.99, 880.00)
        for (k in up.indices) {
            addVelvet(buf, 0.18 + 0.10 * k, up[k], 0.9, 0.11, 0.03, 0.12, 0.40, 0.55)
        }
        addVelvet(buf, 1.22, 293.66, 1.6, 0.20, 0.06, 0.25, 0.45, 0.90)   // приход в центр
        val down = doubleArrayOf(880.00, 739.99, 587.33, 440.00, 369.99, 293.66)
        for (k in down.indices) {
            addVelvet(buf, 1.55 + 0.13 * k, down[k], 1.0, 0.09, 0.03, 0.12, 0.40, 0.60)
        }
        val r = reverb(buf, 0.55, 1.2, 0.82)
        softLowpass(r, 2200.0, 2)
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

    private fun play(samples: ShortArray, stereo: Boolean = false, splash: Boolean = false) {
        Thread {
            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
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
                if (splash) synchronized(splashTracks) { splashTracks.add(track) }
                track.play()
                val frames = if (stereo) samples.size / 2 else samples.size
                Thread.sleep(frames * 1000L / SR + 200L)
            } catch (_: Exception) {
                // звук не критичен, приложение не должно падать
            } finally {
                val tr = track
                if (tr != null) {
                    if (splash) synchronized(splashTracks) { splashTracks.remove(tr) }
                    runCatching { tr.release() }
                }
            }
        }.start()
    }
}
