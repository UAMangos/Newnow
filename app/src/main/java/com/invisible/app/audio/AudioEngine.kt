package com.invisible.app.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.random.Random

/**
 * Все звуки синтезируются программно (без аудиофайлов):
 * мягкие синусоиды с ADSR, затухающие обертоны и реверберация.
 *
 * Правила для всех новых звуков (микродинамик телефона):
 *  - ниже ~115 Гц ничего нет (highpass), самые низкие ноты начинаются от 160 Гц;
 *  - выше ~2.4 кГц ничего нет (lowpass), поэтому нет писка;
 *  - у каждого звука плавные атака и затухание, на конце буфера косинусный fade-out (без щелчков).
 */
object AudioEngine {

    private const val SR = 44100
    private const val TWO_PI = 2.0 * PI

    @Volatile
    var enabled: Boolean = true
        set(value) {
            field = value
            if (!value) stopHomeMusic() // «Звук: ВЫКЛ» сразу гасит фоновую музыку
        }

    /** Пиковая громкость сердцебиения: ещё тише прежних 0.63, чтобы микродинамик не хрипел. */
    private const val HEART_LEVEL = 0.42

    /** Длина бесшовной петли погодных звуков и длина кроссфейда на стыке. */
    private const val LOOP_SEC = 12.0
    private const val LOOP_FADE = 1.5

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

    // Единые точки доступа к кэшу (warmUp и воспроизведение используют один и тот же уровень).
    private fun pcmSleep() = cached("sleep", 0.38) { genSleepAmbient() }
    private fun pcmWifi1() = cached("wifi1", 0.50) { genWifiScan1() }
    private fun pcmWifi2() = cached("wifi2", 0.55) { genWifiScan2() }
    private fun pcmLan1() = cachedStereo("lan1", 0.50) { genLanScan1() }
    private fun pcmLan2() = cachedStereo("lan2", 0.52) { genLanScan2() }
    private fun pcmGps1() = cachedStereo("gpsx1", 0.55) { genGpsExchange1() }
    private fun pcmGps2() = cachedStereo("gpsx2", 0.58) { genGpsExchange2() }
    private fun pcmSotaRx() = cached("sotarx", 0.50) { genSotaReceive() }
    private fun pcmWeather(kind: String) = cached("weather_$kind", 0.34) { genWeather(kind) }
    private fun pcmJoke() = cached("joke", 0.55) { genJokeButton() }
    private fun pcmHomeMusic() = cached("homemusic", HOME_MUSIC_LEVEL) { genHomeMusic() }

    /** Заранее создаёт звуки в фоне, чтобы первое нажатие не тормозило. */
    fun warmUp() {
        Thread {
            try {
                // синтез идёт в фоне с минимальным приоритетом, чтобы не мешать анимации заставки
                Thread.currentThread().priority = Thread.MIN_PRIORITY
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
                // новые звуки
                pcmSleep()
                pcmWifi1()
                pcmWifi2()
                pcmLan1()
                pcmLan2()
                pcmGps1()
                pcmGps2()
                pcmSotaRx()
                pcmJoke()
                pcmHomeMusic()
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

    /**
     * Нежное сердцебиение для динамика телефона: два удара, тон только в диапазоне 130-240 Гц,
     * всё ниже 110 Гц вырезано, плавная атака, тихий пик (HEART_LEVEL).
     * Помечено как звук заставки для fade-out.
     */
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

    // ------------------------------------------------------- новые публичные звуки

    /**
     * Спящее устройство (роутер спит): два медленных «вдоха-выдоха» тёплого эмбиента, ~8 с.
     * Начало и конец в нуле, поэтому повторные вызовы подряд стыкуются без щелчка.
     */
    fun playSleepAmbient() {
        if (enabled) play(pcmSleep())
    }

    /** Пробуждение и первичное сканирование Wi-Fi: три мягких воздушных импульса в среднем регистре. */
    fun playWifiScan1() {
        if (enabled) play(pcmWifi1())
    }

    /** Повторное усиленное сканирование Wi-Fi: глубокий тёплый гармонический перелив. */
    fun playWifiScan2() {
        if (enabled) play(pcmWifi2())
    }

    /** «Кто в моей сети», первый поиск: мягкие цифровые переливы-«капельки» в стерео. */
    fun playLanScan1() {
        if (enabled) play(pcmLan1(), true)
    }

    /** «Кто в моей сети», дополнительный поиск: быстрый зигзаг в другой тональности + тёплая подложка. */
    fun playLanScan2() {
        if (enabled) play(pcmLan2(), true)
    }

    /** GPS: первичный обмен сигналами, ровно 4 секунды (космический стерео-перелив). */
    fun playGpsExchange1() {
        if (enabled) play(pcmGps1(), true)
    }

    /** GPS: усиленный обмен сигналами, ровно 5 секунд (глубже, с пинг-понг эхом). */
    fun playGpsExchange2() {
        if (enabled) play(pcmGps2(), true)
    }

    /** Получение сигнала SOTA: мягкий округлый радиоимпульс. */
    fun playSotaReceive() {
        if (enabled) play(pcmSotaRx())
    }

    /** Кнопка «нажми» (шутки на экране «Погода»): мягкий мелодичный перелив вверх, без резких звуков. */
    fun playJokeButton() {
        if (enabled) play(pcmJoke())
    }

    // ------------------------------------------------------- музыка главного экрана

    private const val HOME_MUSIC_LEVEL = 0.30
    private const val HOME_BEAT_SEC = 0.8                 // 75 ударов в минуту
    private const val HOME_LOOP_SEC = 12.8                // 4 такта по 4 доли
    private const val HOME_TAIL_SEC = 4.2                 // хвост последних нот сворачивается в начало петли

    private val homeLock = Any()
    private var homeTrack: AudioTrack? = null
    private var homeActive = false
    private var homeGen = 0

    /**
     * Тихая спокойная ритмичная музыка главного экрана: бесшовная петля 12.8 с, мягкий пульс на каждую долю,
     * тёплый пэд, редкие приглушённые «капли»; весь звук пропущен через Lowpass 500 Гц.
     * Повторный вызов, пока музыка уже играет, ничего не делает. Громкость нарастает плавно (~2.4 с).
     */
    fun playHomeMusic() {
        if (!enabled) return
        val gen = synchronized(homeLock) {
            if (homeActive) -1 else {
                homeGen++
                homeActive = true
                homeGen
            }
        }
        if (gen < 0) return
        Thread {
            var track: AudioTrack? = null
            try {
                val samples = pcmHomeMusic()
                val tr = buildTrack(samples, false)
                track = tr
                tr.write(samples, 0, samples.size)
                tr.setLoopPoints(0, samples.size, -1)
                tr.setVolume(0f)
                val ok = synchronized(homeLock) {
                    if (gen == homeGen) {
                        homeTrack = tr
                        true
                    } else false
                }
                if (!ok) {
                    runCatching { tr.release() }
                    return@Thread
                }
                tr.play()
                val steps = 60
                for (s in 1..steps) {
                    val alive = synchronized(homeLock) { gen == homeGen }
                    if (!alive) break
                    val g = (0.5 * (1.0 - cos(PI * s.toDouble() / steps))).toFloat()
                    runCatching { tr.setVolume(g) }
                    Thread.sleep(40L)
                }
            } catch (_: Exception) {
                runCatching { track?.release() }
                synchronized(homeLock) {
                    if (gen == homeGen) {
                        homeActive = false
                        if (homeTrack === track) homeTrack = null
                    }
                }
            }
        }.start()
    }

    /** Плавно (≈0.9 с) гасит и освобождает музыку главного экрана. Безопасно вызывать сколько угодно раз. */
    fun stopHomeMusic() {
        val tr = synchronized(homeLock) {
            homeGen++
            homeActive = false
            val t = homeTrack
            homeTrack = null
            t
        }
        if (tr != null) fadeAndRelease(tr, 900L)
    }

    // ------------------------------------------------------------------ погода

    private val weatherLock = Any()
    private var weatherTrack: AudioTrack? = null
    private var weatherKind: String? = null
    private var weatherGen = 0

    /**
     * Бесшовный погодный фон (петля) с плавным нарастанием. [type] можно передавать как угодно:
     * "rain" / "drizzle" / "thunderstorm" / "дождь" -> тихий дождь и капли;
     * "wind" / "clouds" / "fog" / "ветер" / "облачно" -> лёгкий ветер;
     * "snow" / "снег" -> тихая позёмка, хруст и стеклянный звон;
     * всё остальное ("clear", "sun", "ясно"...) -> спокойный солнечный эмбиент.
     * Повторный вызов с тем же типом ничего не перезапускает; с другим типом — плавная смена.
     */
    fun playWeatherSound(type: String) {
        if (!enabled) return
        val kind = weatherKindOf(type)
        val gen = synchronized(weatherLock) {
            if (weatherKind == kind) -1 else {
                weatherGen++
                weatherKind = kind
                weatherGen
            }
        }
        if (gen < 0) return
        Thread {
            var track: AudioTrack? = null
            try {
                val samples = pcmWeather(kind)
                val tr = buildTrack(samples, false)
                track = tr
                tr.write(samples, 0, samples.size)
                tr.setLoopPoints(0, samples.size, -1)
                tr.setVolume(0f)
                var old: AudioTrack? = null
                val ok = synchronized(weatherLock) {
                    if (gen == weatherGen) {
                        old = weatherTrack
                        weatherTrack = tr
                        true
                    } else false
                }
                if (!ok) {
                    runCatching { tr.release() }
                    return@Thread
                }
                old?.let { fadeAndRelease(it, 700L) }
                tr.play()
                val steps = 50
                for (s in 1..steps) {
                    val alive = synchronized(weatherLock) { gen == weatherGen }
                    if (!alive) break
                    val g = (0.5 * (1.0 - cos(PI * s.toDouble() / steps))).toFloat()
                    runCatching { tr.setVolume(g) }
                    Thread.sleep(30L)
                }
            } catch (_: Exception) {
                runCatching { track?.release() }
                synchronized(weatherLock) {
                    if (gen == weatherGen) {
                        weatherKind = null
                        if (weatherTrack === track) weatherTrack = null
                    }
                }
            }
        }.start()
    }

    /** Плавно (≈0.8 с) гасит и освобождает погодный фон. Безопасно вызывать сколько угодно раз. */
    fun stopWeatherSound() {
        val tr = synchronized(weatherLock) {
            weatherGen++
            weatherKind = null
            val t = weatherTrack
            weatherTrack = null
            t
        }
        if (tr != null) fadeAndRelease(tr, 800L)
    }

    private fun fadeAndRelease(tr: AudioTrack, durationMs: Long) {
        Thread {
            try {
                val steps = (durationMs / 30L).toInt().coerceAtLeast(1)
                for (s in 1..steps) {
                    val g = (0.5 * (1.0 + cos(PI * s.toDouble() / steps))).toFloat()
                    runCatching { tr.setVolume(g) }
                    Thread.sleep(30L)
                }
            } catch (_: Exception) {
            } finally {
                runCatching { tr.stop() }
                runCatching { tr.release() }
            }
        }.start()
    }

    private fun has(s: String, vararg keys: String): Boolean = keys.any { s.contains(it) }

    private fun weatherKindOf(type: String): String {
        val s = type.trim().lowercase()
        return when {
            has(s, "snow", "sleet", "blizzard", "снег", "снеж", "метел") -> "snow"
            has(s, "rain", "drizzle", "shower", "storm", "thunder", "drop",
                "дожд", "ливен", "ливн", "морос", "гроз", "капл") -> "rain"
            has(s, "wind", "cloud", "overcast", "fog", "mist", "haze",
                "ветер", "ветр", "облач", "пасмур", "туман") -> "wind"
            else -> "sun"
        }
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

    /**
     * Бархатный «толчок» сердца: частота плавно падает от f0 к f1 (обе в тёплом диапазоне),
     * атака sin² (~28 мс, никакого щелчка), мягкое затухание и косинусный хвост.
     */
    private fun addVelvetThump(
        out: DoubleArray, startSec: Double, f0: Double, f1: Double,
        durSec: Double, vol: Double, decay: Double, attack: Double = 0.028
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        val tail = min(0.08, durSec * 0.3)
        var phase = 0.0
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            val p = i.toDouble() / n
            phase += TWO_PI * (f0 + (f1 - f0) * smooth(p)) / SR
            var env = sin(0.5 * PI * min(1.0, t / attack)).let { it * it } * exp(-decay * t)
            if (t > durSec - tail) env *= 0.5 * (1.0 + cos(PI * (t - (durSec - tail)) / tail))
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
     * Нежное сердцебиение, переделано с нуля: чистые синусы только в диапазоне 146-280 Гц.
     *  «туп»: 168 → 148 Гц + тихий тон 252 → 240 Гц;  «тук»: 196 → 170 Гц + тихий тон 276 → 262 Гц.
     * Атака 60 мс (sin², без щелчка), мягкое затухание, каждый тон продублирован с лёгкой расстройкой
     * (+0.6%) для бархатной «тёплой» плотности. Всё, что ниже 130 Гц, срезано до и после реверберации
     * (24 дБ/окт), всё выше ~300 Гц мягко приглушено: никаких хрипов, низкого гула и острых гармоник.
     */
    private fun genHeartbeat(): DoubleArray {
        val buf = DoubleArray((1.2 * SR).toInt())
        // «туп»
        addVelvetThump(buf, 0.00, 168.0, 148.0, 0.50, 1.00, 6.5, 0.060)
        addVelvetThump(buf, 0.00, 168.0 * 1.006, 148.0 * 1.006, 0.50, 0.45, 6.5, 0.060)
        addVelvetThump(buf, 0.00, 252.0, 240.0, 0.40, 0.20, 8.5, 0.060)
        // «тук»
        addVelvetThump(buf, 0.30, 196.0, 170.0, 0.50, 0.80, 7.0, 0.060)
        addVelvetThump(buf, 0.30, 196.0 * 1.006, 170.0 * 1.006, 0.50, 0.36, 7.0, 0.060)
        addVelvetThump(buf, 0.30, 276.0, 262.0, 0.40, 0.16, 9.0, 0.060)
        highpass(buf, 130.0, 2)
        val r = reverb(buf, 0.16, 0.55, 0.66)
        highpass(r, 130.0, 2)
        softLowpass(r, 300.0, 2)
        fadeEnd(r, 0.15)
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
     * [subMix] — примесь треугольника на октаву ниже; для нот ниже 220 Гц ставьте 0.0,
     * чтобы под-октава не уходила в хрип микродинамика.
     */
    private fun addVelvet(
        out: DoubleArray, startSec: Double, freq: Double, durSec: Double, vol: Double,
        attack: Double, decay: Double, sustain: Double, release: Double,
        subMix: Double = 0.22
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
                subMix * triangleWave(TWO_PI * freq * 0.5 * t)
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
        out: DoubleArray, startSec: Double, durSec: Double, fa: Double, fb: Double, vol: Double,
        seed0: Long = 987654321L
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        var low = 0.0
        var band = 0.0
        var seed = seed0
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

    // ------------------------------------------------- вспомогательное для новых звуков

    /** Косинусное затухание последних [sec] секунд: конец буфера всегда приходит в ноль. */
    private fun fadeEnd(x: DoubleArray, sec: Double) {
        val m = (sec * SR).toInt().coerceIn(1, x.size)
        for (i in 0 until m) {
            x[x.size - m + i] *= 0.5 * (1.0 + cos(PI * i / m))
        }
    }

    /**
     * Финальная обработка под микродинамик: срез ниже [lowCut] Гц (24 дБ/окт), мягкий срез
     * выше [highCut] Гц и затухание на конце буфера.
     */
    private fun finishSoft(
        x: DoubleArray, lowCut: Double = 115.0, highCut: Double = 2200.0,
        passes: Int = 2, fade: Double = 0.30
    ) {
        highpass(x, lowCut, 2)
        softLowpass(x, highCut, passes)
        fadeEnd(x, fade)
    }

    /**
     * Кладёт звук в стерео-пару: [gen] рисует ноту в отдельный буфер длиной [durSec]
     * (начало 0.0), затем он ставится в [startSec] с панорамой [pan] (0 = лево, 1 = право).
     */
    private fun placed(
        l: DoubleArray, r: DoubleArray, startSec: Double, durSec: Double, pan: Double,
        gen: (DoubleArray) -> Unit
    ) {
        val n = (durSec * SR).toInt()
        val tmp = DoubleArray(n)
        gen(tmp)
        val a = pan.coerceIn(0.0, 1.0) * PI / 2.0
        val gl = cos(a)
        val gr = sin(a)
        val s = (startSec * SR).toInt()
        for (i in 0 until n) {
            val idx = s + i
            if (idx >= l.size || idx >= r.size) break
            l[idx] += tmp[i] * gl
            r[idx] += tmp[i] * gr
        }
    }

    private fun placedVelvet(
        l: DoubleArray, r: DoubleArray, startSec: Double, pan: Double, freq: Double,
        durSec: Double, vol: Double, attack: Double = 0.04, release: Double = durSec * 0.55
    ) = placed(l, r, startSec, durSec, pan) {
        addVelvet(it, 0.0, freq, durSec, vol, attack, 0.14, 0.45, release, if (freq < 220.0) 0.0 else 0.22)
    }

    private fun placedGlide(
        l: DoubleArray, r: DoubleArray, startSec: Double, pan: Double, fa: Double, fb: Double,
        durSec: Double, vol: Double, attack: Double, release: Double
    ) = placed(l, r, startSec, durSec, pan) {
        addGlide(it, 0.0, fa, fb, durSec, vol, attack, release)
    }

    private fun placedPluck(
        l: DoubleArray, r: DoubleArray, startSec: Double, pan: Double, freq: Double,
        durSec: Double, vol: Double, decay: Double, bell: Double = 0.0
    ) = placed(l, r, startSec, durSec, pan) {
        addPluck(it, 0.0, freq, durSec, vol, decay, bell)
    }

    /**
     * Мягкая «цифровая капелька»: sin² атака 12 мс, быстрое экспоненциальное затухание,
     * тихий октавный обертон и (по желанию) стеклянный неоктавный обертон [bell].
     */
    private fun addPluck(
        out: DoubleArray, startSec: Double, freq: Double, durSec: Double, vol: Double,
        decay: Double, bell: Double = 0.0
    ) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        val rel = min(0.25, durSec * 0.4)
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            var env = sin(0.5 * PI * min(1.0, t / 0.012)).let { it * it } * exp(-decay * t)
            if (t > durSec - rel) env *= 0.5 * (1.0 + cos(PI * (t - (durSec - rel)) / rel))
            val w = sin(TWO_PI * freq * t) +
                0.28 * sin(TWO_PI * freq * 2.0 * t) * exp(-decay * 1.5 * t) +
                bell * sin(TWO_PI * freq * 2.76 * t) * exp(-decay * 2.0 * t)
            out[idx] += vol * env * w
        }
    }

    /** Тёплый «вдох»: чистые синусы с плавным нарастанием и спадом по sin² (без под-баса). */
    private fun addSwell(out: DoubleArray, startSec: Double, durSec: Double, freq: Double, vol: Double) {
        val start = (startSec * SR).toInt()
        val n = (durSec * SR).toInt()
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            val env = sin(PI * i.toDouble() / n).let { it * it }
            val w = sin(TWO_PI * freq * t) + 0.5 * sin(TWO_PI * freq * 1.003 * t)
            out[idx] += vol * env * w
        }
    }

    // ------------------------------------------------- новые звуки событий

    /**
     * Спящее устройство, ~8 с: два медленных «вдоха-выдоха» (мягкий воздушный шум 330-520 Гц)
     * на тёплом мягком аккорде A→G, вдали два тихих колокольчика. Нет резких атак и писка.
     */
    private fun genSleepAmbient(): DoubleArray {
        val buf = DoubleArray((8.0 * SR).toInt())
        addAirSweep(buf, 0.10, 3.60, 340.0, 520.0, 0.22, 301L)
        addAirSweep(buf, 4.00, 3.80, 330.0, 480.0, 0.18, 302L)
        addSwell(buf, 0.00, 4.0, 220.00, 0.16)    // A3
        addSwell(buf, 0.00, 4.0, 329.63, 0.10)    // E4
        addSwell(buf, 0.10, 4.0, 261.63, 0.07)    // C4
        addSwell(buf, 3.80, 4.2, 196.00, 0.14)    // G3
        addSwell(buf, 3.80, 4.2, 293.66, 0.09)    // D4
        addSwell(buf, 3.90, 4.1, 246.94, 0.06)    // B3
        addVelvet(buf, 2.40, 493.88, 1.8, 0.035, 0.12, 0.25, 0.40, 1.00)   // далёкий звон B4
        addVelvet(buf, 5.90, 392.00, 1.8, 0.030, 0.12, 0.25, 0.40, 1.00)   // G4
        val r = reverb(buf, 0.50, 1.3, 0.80)
        finishSoft(r, 115.0, 1500.0, 2, 0.40)
        return r
    }

    /**
     * Пробуждение Wi-Fi (~2.8 с): три мягких воздушных импульса в среднем регистре
     * (всё выше и ярче, но не выше ~1 кГц) и тихие тоны «просыпания» D4 → G4 → A4.
     */
    private fun genWifiScan1(): DoubleArray {
        val buf = DoubleArray((2.8 * SR).toInt())
        addAirSweep(buf, 0.00, 0.65, 520.0, 780.0, 0.30, 11L)
        addAirSweep(buf, 0.50, 0.65, 600.0, 900.0, 0.26, 23L)
        addAirSweep(buf, 1.00, 0.75, 700.0, 1050.0, 0.22, 37L)
        addVelvet(buf, 0.08, 293.66, 0.9, 0.13, 0.05, 0.15, 0.40, 0.55)   // D4
        addVelvet(buf, 0.58, 392.00, 0.9, 0.13, 0.05, 0.15, 0.40, 0.55)   // G4
        addVelvet(buf, 1.08, 440.00, 1.0, 0.14, 0.05, 0.15, 0.40, 0.60)   // A4
        addVelvet(buf, 1.55, 587.33, 1.2, 0.07, 0.08, 0.20, 0.40, 0.80)   // D5, лёгкий отклик
        val r = reverb(buf, 0.50, 1.0, 0.78)
        finishSoft(r, 115.0, 1900.0)
        return r
    }

    /**
     * Усиленное сканирование Wi-Fi (~3.6 с): глубокая тёплая подложка, два плавных глиссандо,
     * широкий эфир ниже ~900 Гц, восходящий и нисходящий перелив пентатоники D.
     */
    private fun genWifiScan2(): DoubleArray {
        val buf = DoubleArray((3.6 * SR).toInt())
        addSwell(buf, 0.00, 3.6, 196.00, 0.14)    // G3
        addSwell(buf, 0.00, 3.6, 293.66, 0.12)    // D4
        addSwell(buf, 0.05, 3.5, 369.99, 0.08)    // F#4
        addGlide(buf, 0.00, 196.00, 293.66, 1.6, 0.22, 0.50, 0.60)
        addGlide(buf, 0.60, 293.66, 440.00, 1.6, 0.12, 0.45, 0.60)
        addAirSweep(buf, 0.00, 1.4, 400.0, 900.0, 0.24, 41L)
        addAirSweep(buf, 1.40, 1.5, 900.0, 500.0, 0.16, 43L)
        val up = doubleArrayOf(293.66, 369.99, 440.00, 587.33, 739.99)
        for (k in up.indices) {
            addVelvet(buf, 0.50 + 0.17 * k, up[k], 1.0, 0.11, 0.04, 0.14, 0.40, 0.60)
        }
        val down = doubleArrayOf(587.33, 440.00, 369.99, 293.66)
        for (k in down.indices) {
            addVelvet(buf, 1.90 + 0.20 * k, down[k], 1.1, 0.10, 0.04, 0.14, 0.40, 0.65)
        }
        val r = reverb(buf, 0.55, 1.2, 0.82)
        finishSoft(r, 115.0, 1900.0, 2, 0.35)
        return r
    }

    /**
     * «Кто в моей сети», первый поиск (~3.2 с): мягкие цифровые «капельки» (пентатоника A moll)
     * прыгают из канала в канал, затем спокойный аккорд «найдено» и два тихих отклика.
     */
    private fun genLanScan1(): Pair<DoubleArray, DoubleArray> {
        val n = (3.2 * SR).toInt()
        val l = DoubleArray(n)
        val r = DoubleArray(n)
        val scale = doubleArrayOf(220.00, 261.63, 293.66, 329.63, 392.00, 440.00, 523.25, 587.33, 659.25)
        val order = intArrayOf(0, 2, 4, 3, 5, 7, 6, 8)
        for (k in order.indices) {
            val pan = if (k % 2 == 0) 0.22 else 0.78
            placedPluck(l, r, 0.14 * k, pan, scale[order[k]], 1.1, 0.26 - 0.01 * k, 4.0, 0.10)
        }
        placedVelvet(l, r, 1.35, 0.40, 329.63, 1.5, 0.12)
        placedVelvet(l, r, 1.35, 0.50, 440.00, 1.5, 0.12)
        placedVelvet(l, r, 1.38, 0.60, 659.25, 1.4, 0.09)
        placedPluck(l, r, 1.70, 0.30, 523.25, 1.0, 0.10, 3.5, 0.10)
        placedPluck(l, r, 1.95, 0.70, 392.00, 1.0, 0.09, 3.5, 0.10)
        val lr = reverb(l, 0.45, 1.0, 0.78)
        val rr = reverb(r, 0.45, 1.2, 0.78)
        finishSoft(lr, 115.0, 2300.0)
        finishSoft(rr, 115.0, 2300.0)
        return Pair(lr, rr)
    }

    /**
     * «Кто в моей сети», дополнительный поиск (~3.4 с): другая тональность (E moll), быстрый
     * зигзаг «пинг-понг» между каналами, тёплая низкая подложка и нисходящий хвост.
     * Заметно отличается от Wi-Fi и от первого поиска.
     */
    private fun genLanScan2(): Pair<DoubleArray, DoubleArray> {
        val n = (3.4 * SR).toInt()
        val l = DoubleArray(n)
        val r = DoubleArray(n)
        val e = doubleArrayOf(164.81, 329.63, 392.00, 440.00, 493.88, 587.33, 659.25)
        val zig = intArrayOf(1, 3, 2, 4, 3, 5, 4, 6, 5, 4, 3, 2, 3, 1)
        placedVelvet(l, r, 0.00, 0.50, 164.81, 2.8, 0.16, 0.30, 1.20)   // E3
        placedVelvet(l, r, 0.10, 0.50, 246.94, 2.6, 0.10, 0.30, 1.20)   // B3
        for (k in zig.indices) {
            val pan = if (k % 2 == 0) 0.15 else 0.85
            val vol = 0.18 + 0.05 * sin(PI * k / zig.size)
            placedPluck(l, r, 0.105 * k, pan, e[zig[k]], 0.9, vol, 5.5, 0.16)
        }
        placedVelvet(l, r, 1.70, 0.35, 329.63, 1.6, 0.14)
        placedVelvet(l, r, 1.70, 0.50, 493.88, 1.6, 0.13)
        placedVelvet(l, r, 1.72, 0.65, 659.25, 1.6, 0.09)
        val tail = doubleArrayOf(659.25, 493.88, 392.00, 329.63)
        for (k in tail.indices) {
            val pan = if (k % 2 == 0) 0.25 else 0.75
            placedPluck(l, r, 2.20 + 0.20 * k, pan, tail[k], 0.6, 0.09, 4.0, 0.10)
        }
        val lr = reverb(l, 0.50, 1.1, 0.80)
        val rr = reverb(r, 0.50, 1.3, 0.80)
        finishSoft(lr, 115.0, 2400.0)
        finishSoft(rr, 115.0, 2400.0)
        return Pair(lr, rr)
    }

    /**
     * GPS, первичный обмен сигналами, ровно 4.0 с: «отправка» (глиссандо вверх + каскад пентатоники
     * D слева направо), приход в центре и «ответ» (глиссандо вниз + каскад справа налево).
     */
    private fun genGpsExchange1(): Pair<DoubleArray, DoubleArray> {
        val n = (4.0 * SR).toInt()
        val l = DoubleArray(n)
        val r = DoubleArray(n)
        placedGlide(l, r, 0.00, 0.15, 196.0, 392.0, 1.7, 0.28, 0.50, 0.70)
        placedGlide(l, r, 0.30, 0.40, 261.63, 523.25, 1.5, 0.10, 0.45, 0.70)
        val up = doubleArrayOf(293.66, 369.99, 440.00, 587.33, 739.99)
        for (k in up.indices) {
            placedVelvet(l, r, 0.20 + 0.16 * k, 0.10 + 0.20 * k, up[k], 0.9, 0.10, 0.03, 0.50)
        }
        placedVelvet(l, r, 1.75, 0.50, 293.66, 1.4, 0.18, 0.06, 0.80)
        placedVelvet(l, r, 1.78, 0.50, 440.00, 1.3, 0.13, 0.06, 0.80)
        placedGlide(l, r, 1.90, 0.70, 392.0, 246.94, 1.8, 0.18, 0.40, 0.80)
        val down = doubleArrayOf(739.99, 587.33, 440.00, 369.99, 293.66)
        for (k in down.indices) {
            placedVelvet(l, r, 2.15 + 0.17 * k, 0.90 - 0.20 * k, down[k], 0.9, 0.09, 0.03, 0.50)
        }
        placedVelvet(l, r, 2.90, 0.50, 293.66, 1.1, 0.10, 0.10, 0.70)
        val lr = reverb(l, 0.55, 1.3, 0.82)
        val rr = reverb(r, 0.55, 1.6, 0.82)
        finishSoft(lr, 115.0, 2100.0, 2, 0.30)
        finishSoft(rr, 115.0, 2100.0, 2, 0.30)
        return Pair(lr, rr)
    }

    /**
     * GPS, усиленный обмен, ровно 5.0 с: глубокая подложка G/D, две «отправки», пинг-понг эхо
     * между каналами, аккорд прихода, два ответных глиссандо и длинный каскад вниз.
     */
    private fun genGpsExchange2(): Pair<DoubleArray, DoubleArray> {
        val n = (5.0 * SR).toInt()
        val l = DoubleArray(n)
        val r = DoubleArray(n)
        placed(l, r, 0.00, 4.6, 0.50) { addSwell(it, 0.0, 4.6, 196.00, 0.16) }   // G3
        placed(l, r, 0.00, 4.6, 0.50) { addSwell(it, 0.0, 4.6, 293.66, 0.12) }   // D4
        placedGlide(l, r, 0.00, 0.15, 196.00, 392.00, 1.6, 0.30, 0.50, 0.70)
        placedGlide(l, r, 0.35, 0.30, 246.94, 493.88, 1.75, 0.14, 0.50, 0.70)
        val up = doubleArrayOf(293.66, 369.99, 440.00, 587.33, 739.99, 880.00)
        for (k in up.indices) {
            placedVelvet(l, r, 0.15 + 0.13 * k, 0.08 + 0.16 * k, up[k], 0.9, 0.10, 0.03, 0.50)
        }
        for (e in 0 until 4) {
            val pan = if (e % 2 == 0) 0.20 else 0.80
            placedVelvet(l, r, 1.90 + 0.28 * e, pan, 587.33, 0.8, 0.14 * exp(-0.5 * e), 0.03, 0.45)
        }
        val chord = doubleArrayOf(293.66, 369.99, 440.00, 587.33)
        for (k in chord.indices) {
            placedVelvet(l, r, 1.70 + 0.02 * k, 0.5, chord[k], 1.8, 0.14 / (1.0 + 0.15 * k), 0.06, 1.00)
        }
        placedGlide(l, r, 2.00, 0.75, 392.00, 246.94, 2.0, 0.18, 0.45, 0.90)
        placedGlide(l, r, 2.30, 0.60, 493.88, 293.66, 1.9, 0.10, 0.45, 0.90)
        val down = doubleArrayOf(880.00, 739.99, 587.33, 440.00, 369.99, 293.66, 246.94)
        for (k in down.indices) {
            placedVelvet(l, r, 2.40 + 0.15 * k, 0.92 - 0.14 * k, down[k], 0.9, 0.09, 0.03, 0.50)
        }
        placedVelvet(l, r, 3.60, 0.50, 293.66, 1.4, 0.16, 0.10, 0.90)
        placedVelvet(l, r, 3.62, 0.50, 440.00, 1.38, 0.11, 0.10, 0.90)
        val lr = reverb(l, 0.58, 1.4, 0.84)
        val rr = reverb(r, 0.58, 1.7, 0.84)
        finishSoft(lr, 115.0, 2100.0, 2, 0.35)
        finishSoft(rr, 115.0, 2100.0, 2, 0.35)
        return Pair(lr, rr)
    }

    /**
     * Получение сигнала SOTA (~2 с): короткий мягкий «эфир», округлая волна-глиссандо
     * и тёплый двойной тон приёма с долгим мягким хвостом. Без острых атак.
     */
    private fun genSotaReceive(): DoubleArray {
        val buf = DoubleArray((2.0 * SR).toInt())
        addAirSweep(buf, 0.00, 0.50, 650.0, 1000.0, 0.14, 71L)
        addGlide(buf, 0.00, 293.66, 392.00, 0.95, 0.34, 0.12, 0.35)
        addVelvet(buf, 0.38, 392.00, 1.5, 0.26, 0.05, 0.20, 0.50, 0.90)   // G4
        addVelvet(buf, 0.40, 587.33, 1.4, 0.13, 0.05, 0.20, 0.50, 0.90)   // D5
        addVelvet(buf, 0.38, 196.00, 1.5, 0.14, 0.06, 0.20, 0.50, 0.90, 0.0)   // G3, тёплое тело
        val r = reverb(buf, 0.45, 0.9, 0.76)
        finishSoft(r, 115.0, 1700.0, 2, 0.30)
        return r
    }

    /**
     * Кнопка «нажми»: четыре мягкие «капли» арпеджио Cmaj7 вверх (C5 E5 G5 B5) на тёплой подложке C4,
     * лёгкий стеклянный обертон, реверберация. Всё ниже ~2.4 кГц, без резких атак.
     */
    private fun genJokeButton(): DoubleArray {
        val buf = DoubleArray((1.5 * SR).toInt())
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 987.77)
        for (k in notes.indices) {
            addPluck(buf, 0.07 * k, notes[k], 1.0, 0.30 - 0.03 * k, 5.0, 0.06)
        }
        addVelvet(buf, 0.00, 261.63, 1.1, 0.10, 0.03, 0.15, 0.40, 0.60, 0.0)
        val r = reverb(buf, 0.36, 0.9, 0.76)
        highpass(r, 140.0, 2)
        softLowpass(r, 2400.0, 2)
        fadeEnd(r, 0.25)
        return r
    }

    /**
     * Музыка главного экрана (петля 12.8 с, 75 BPM, 4 такта: Cmaj9 → Am7 → Fmaj7 → G6).
     *  - пульс: мягкий «толчок» корня аккорда на каждую долю (акценты 1 > 3 > 2 = 4), нижняя нота ~125 Гц;
     *  - тёплый пэд из чистых синусов, «дышит» в такт пульса (мягкая sidechain-пульсация);
     *  - редкие приглушённые «капли» арпеджио и едва слышный шелест на слабых долях;
     *  - реверберация, Highpass 118 Гц и Lowpass 500 Гц (3 каскада): никаких резких высоких нот.
     * Петля бесшовная: хвосты нот свёрнуты в начало, а фильтры прогнаны на двух повторах петли.
     */
    private fun genHomeMusic(): DoubleArray {
        val bar = HOME_BEAT_SEC * 4.0
        val loopN = (HOME_LOOP_SEC * SR).toInt()
        val tailN = (HOME_TAIL_SEC * SR).toInt()
        val buf = DoubleArray(loopN + tailN)
        val pad = DoubleArray(loopN + tailN)

        val roots = doubleArrayOf(130.81, 164.81, 174.61, 196.00)
        val padNotes = arrayOf(
            doubleArrayOf(196.00, 261.63, 293.66, 329.63),
            doubleArrayOf(196.00, 220.00, 261.63, 329.63),
            doubleArrayOf(220.00, 261.63, 329.63, 349.23),
            doubleArrayOf(196.00, 246.94, 293.66, 329.63)
        )
        val arpNotes = arrayOf(
            doubleArrayOf(261.63, 329.63, 392.00),
            doubleArrayOf(220.00, 261.63, 329.63),
            doubleArrayOf(220.00, 261.63, 349.23),
            doubleArrayOf(246.94, 293.66, 392.00)
        )

        // пэд: по такту на аккорд, соседние «вдохи» перекрываются
        for (b in 0 until 4) {
            for (f in padNotes[b]) addSwell(pad, b * bar, bar + 0.9, f, 0.05)
        }
        // пульсация пэда в такт доле (после удара чуть приседает и возвращается)
        for (i in pad.indices) {
            val bp = ((i.toDouble() / SR) % HOME_BEAT_SEC) / HOME_BEAT_SEC
            pad[i] *= 1.0 - 0.30 * exp(-bp * 5.5)
        }
        for (i in buf.indices) buf[i] += pad[i]

        // пульс на каждую долю
        val accent = doubleArrayOf(0.90, 0.42, 0.68, 0.42)
        for (beatIdx in 0 until 16) {
            val t0 = beatIdx * HOME_BEAT_SEC
            val root = roots[beatIdx / 4]
            val v = accent[beatIdx % 4]
            addVelvetThump(buf, t0, root, root * 0.96, 0.62, 0.52 * v, 5.5, 0.040)
            addVelvetThump(buf, t0, root * 2.0, root * 1.94, 0.45, 0.12 * v, 7.0, 0.040)
        }

        // приглушённое арпеджио на восьмых (с паузами) и тихий шелест на слабых восьмых
        val stepVol = doubleArrayOf(0.50, 0.0, 0.35, 0.30, 0.45, 0.0, 0.30, 0.25)
        val stepNote = intArrayOf(0, 1, 2, 1, 2, 1, 0, 1)
        val rnd = Random(7)
        for (b in 0 until 4) {
            for (k in 0 until 8) {
                val t = b * bar + k * (HOME_BEAT_SEC / 2.0)
                if (stepVol[k] > 0.0) {
                    addPluck(buf, t, arpNotes[b][stepNote[k]], 1.1, stepVol[k] * 0.085, 4.5, 0.0)
                }
                if (k % 2 == 1) {
                    val start = (t * SR).toInt()
                    val n = (0.06 * SR).toInt()
                    for (i in 0 until n) {
                        val idx = start + i
                        if (idx >= buf.size) break
                        val env = sin(0.5 * PI * min(1.0, i / (0.008 * SR))).let { it * it } * exp(-i / (0.018 * SR))
                        buf[idx] += 0.025 * env * (rnd.nextDouble() * 2.0 - 1.0)
                    }
                }
            }
        }

        // сворачиваем хвост в начало: петля становится периодической
        val loop = DoubleArray(loopN)
        for (i in 0 until loopN) loop[i] = buf[i]
        for (i in 0 until tailN) if (i < loopN) loop[i] += buf[loopN + i]

        // фильтры и реверберация на двух повторах; берём второй (установившееся состояние)
        val twice = DoubleArray(loopN * 2)
        for (i in 0 until loopN) {
            twice[i] = loop[i]
            twice[loopN + i] = loop[i]
        }
        val r = reverb(twice, 0.30, 1.0, 0.78)
        highpass(r, 118.0, 2)
        softLowpass(r, 500.0, 3)
        val out = DoubleArray(loopN)
        for (i in 0 until loopN) out[i] = r[loopN + i]
        return out
    }

    // ------------------------------------------------- погодные фоны (петли 12 с)

    private fun genWeather(kind: String): DoubleArray = makeLoop(
        when (kind) {
            "rain" -> genRain()
            "wind" -> genWind()
            "snow" -> genSnow()
            else -> genSun()
        }
    )

    /** Бесшовная петля: хвост (после LOOP_SEC) подмешивается в начало равномерной по мощности кривой. */
    private fun makeLoop(x: DoubleArray): DoubleArray {
        val len = (LOOP_SEC * SR).toInt()
        val fade = (LOOP_FADE * SR).toInt()
        val out = DoubleArray(len)
        for (i in 0 until len) out[i] = x[i]
        for (i in 0 until fade) {
            val a = 0.5 * PI * i / fade
            out[i] = x[i] * sin(a) + x[len + i] * cos(a)
        }
        return out
    }

    /** Частота, подогнанная под целое число периодов за LOOP_SEC: фаза на стыке петли совпадает. */
    private fun periodic(freq: Double): Double = round(freq * LOOP_SEC) / LOOP_SEC

    private fun weatherLen(): Int = ((LOOP_SEC + LOOP_FADE) * SR).toInt()

    /** Полосовой шум (фильтр Чемберлина) с частотой, меняющейся во времени. */
    private inline fun bandNoise(n: Int, seed: Int, q: Double, fcAt: (Double) -> Double): DoubleArray {
        val rnd = Random(seed)
        val out = DoubleArray(n)
        var low = 0.0
        var band = 0.0
        for (i in 0 until n) {
            val fc = fcAt(i.toDouble() / SR)
            val f = 2.0 * sin(PI * fc / SR)
            val noise = rnd.nextDouble() * 2.0 - 1.0
            low += f * band
            val high = noise - low - q * band
            band += f * high
            out[i] = band
        }
        return out
    }

    /** Капля: короткий синус с лёгким подъёмом тона, sin² атака 4 мс. */
    private fun addDrop(out: DoubleArray, startSec: Double, freq: Double, vol: Double, decay: Double) {
        val start = (startSec * SR).toInt()
        val n = (0.16 * SR).toInt()
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val t = i.toDouble() / SR
            val ph = TWO_PI * (freq * t + 0.18 * freq * (t - (1.0 - exp(-50.0 * t)) / 50.0))
            val env = sin(0.5 * PI * min(1.0, t / 0.004)).let { it * it } * exp(-decay * t)
            out[idx] += vol * env * sin(ph)
        }
    }

    /** Тихий «хруст снега»: коротенький полосовой шум 320-1500 Гц с гладкой огибающей. */
    private fun addCrunch(out: DoubleArray, startSec: Double, vol: Double, rnd: Random) {
        val start = (startSec * SR).toInt()
        val n = ((0.035 + 0.04 * rnd.nextDouble()) * SR).toInt()
        val a1 = 1.0 - exp(-TWO_PI * 1500.0 / SR)
        val a2 = 1.0 - exp(-TWO_PI * 320.0 / SR)
        var l1 = 0.0
        var l2 = 0.0
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= out.size) break
            val x = rnd.nextDouble() * 2.0 - 1.0
            l1 += a1 * (x - l1)
            l2 += a2 * (x - l2)
            val p = i.toDouble() / n
            val env = sin(PI * p).let { it * it }
            out[idx] += vol * env * (l1 - l2) * 3.0
        }
    }

    /** Тихий дождь: мягкий шум 200-2200 Гц, медленно «дышащий», и редкие округлые капли. */
    private fun genRain(): DoubleArray {
        val n = weatherLen()
        val total = LOOP_SEC + LOOP_FADE
        val rnd = Random(77)
        val x = DoubleArray(n) { rnd.nextDouble() * 2.0 - 1.0 }
        softLowpass(x, 2200.0, 2)
        highpass(x, 200.0, 1)
        normalize(x, 1.0)
        for (i in 0 until n) {
            val t = i.toDouble() / SR
            x[i] *= 0.30 * (0.75 + 0.25 * sin(TWO_PI * t / LOOP_SEC * 2.0 + 0.7))
        }
        repeat((total * 6.0).toInt()) {
            val start = rnd.nextDouble() * (total - 0.2)
            val f = 520.0 * exp(rnd.nextDouble() * ln(2.6))
            addDrop(x, start, f, 0.05 + 0.10 * rnd.nextDouble(), 28.0 + 20.0 * rnd.nextDouble())
        }
        return reverb(x, 0.25, 0.8, 0.72)
    }

    /** Лёгкий ветер: два «плывущих» полосовых шума и медленные порывы (периоды кратны петле). */
    private fun genWind(): DoubleArray {
        val n = weatherLen()
        val a = bandNoise(n, 101, 0.55) { t ->
            300.0 + 170.0 * (0.5 + 0.5 * sin(TWO_PI * t / LOOP_SEC * 2.0)) +
                60.0 * sin(TWO_PI * t / LOOP_SEC * 3.0)
        }
        val b = bandNoise(n, 202, 0.70) { t -> 620.0 + 180.0 * sin(TWO_PI * t / LOOP_SEC * 2.0 + 1.0) }
        normalize(a, 1.0)
        normalize(b, 1.0)
        val x = DoubleArray(n)
        for (i in 0 until n) {
            val t = i.toDouble() / SR
            val g1 = 0.5 + 0.5 * sin(TWO_PI * t / LOOP_SEC * 2.0 - 1.2)
            val g2 = 0.5 + 0.5 * sin(TWO_PI * t / LOOP_SEC * 3.0 + 0.4)
            val gust = 0.30 + 0.70 * smooth(g1 * 0.7 + g2 * 0.3)
            x[i] = gust * (a[i] + 0.35 * b[i] * g2)
        }
        softLowpass(x, 1300.0, 2)
        highpass(x, 160.0, 1)
        return reverb(x, 0.20, 1.0, 0.75)
    }

    /**
     * Спокойный солнечный эмбиент: тёплый мажорный аккорд G add9 с медленным дыханием
     * (частоты подогнаны под петлю) и редкие мягкие колокольчики пентатоники G.
     */
    private fun genSun(): DoubleArray {
        val n = weatherLen()
        val total = LOOP_SEC + LOOP_FADE
        val x = DoubleArray(n)
        val chord = doubleArrayOf(196.00, 293.66, 392.00, 493.88, 587.33)   // G3 D4 G4 B4 D5
        for (k in chord.indices) {
            val f1 = periodic(chord[k])
            val f2 = periodic(chord[k] * 1.003)
            val vol = 0.20 / (1.0 + 0.25 * k)
            val cyc = (1 + k % 2).toDouble()
            val ph = k * 1.3
            for (i in 0 until n) {
                val t = i.toDouble() / SR
                val lfo = 0.55 + 0.45 * sin(TWO_PI * t / LOOP_SEC * cyc + ph)
                x[i] += vol * lfo * (sin(TWO_PI * f1 * t) + 0.5 * sin(TWO_PI * f2 * t))
            }
        }
        val rnd = Random(33)
        val bells = doubleArrayOf(392.00, 493.88, 587.33, 783.99)
        repeat((total / 2.6).toInt()) {
            addPluck(
                x, rnd.nextDouble() * (total - 0.5), bells[rnd.nextInt(bells.size)],
                3.0, 0.05 + 0.05 * rnd.nextDouble(), 1.4, 0.12
            )
        }
        val r = reverb(x, 0.50, 1.4, 0.82)
        softLowpass(r, 1900.0, 2)
        highpass(r, 120.0, 1)
        return r
    }

    /** Снег: тихая позёмка, редкий мягкий хруст (кластеры по 1-3 зерна) и стеклянный звон. */
    private fun genSnow(): DoubleArray {
        val n = weatherLen()
        val total = LOOP_SEC + LOOP_FADE
        val rnd = Random(55)
        val x = DoubleArray(n) { rnd.nextDouble() * 2.0 - 1.0 }
        softLowpass(x, 900.0, 2)
        highpass(x, 180.0, 1)
        normalize(x, 1.0)
        for (i in 0 until n) {
            val t = i.toDouble() / SR
            x[i] *= 0.14 * (0.70 + 0.30 * sin(TWO_PI * t / LOOP_SEC * 2.0 + 0.3))
        }
        repeat((total * 1.1).toInt()) {
            var s = rnd.nextDouble() * (total - 0.3)
            repeat(1 + rnd.nextInt(3)) {
                addCrunch(x, s, 0.10 + 0.12 * rnd.nextDouble(), rnd)
                s += 0.02 + 0.03 * rnd.nextDouble()
            }
        }
        val bells = doubleArrayOf(587.33, 659.25, 739.99, 880.00)   // D5 E5 F#5 A5
        repeat((total / 3.0).toInt()) {
            addPluck(
                x, rnd.nextDouble() * (total - 0.5), bells[rnd.nextInt(bells.size)],
                3.0, 0.05 + 0.04 * rnd.nextDouble(), 1.2, 0.25
            )
        }
        val r = reverb(x, 0.35, 1.2, 0.80)
        softLowpass(r, 2200.0, 2)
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

    private fun buildTrack(samples: ShortArray, stereo: Boolean): AudioTrack =
        AudioTrack.Builder()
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

    private fun play(samples: ShortArray, stereo: Boolean = false, splash: Boolean = false) {
        Thread {
            var track: AudioTrack? = null
            try {
                track = buildTrack(samples, stereo)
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
