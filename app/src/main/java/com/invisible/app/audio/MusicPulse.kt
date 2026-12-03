package com.invisible.app.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.core.content.ContextCompat
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Пульс музыки для заставок: число 0..1, которое подскакивает на каждом ударе баса и плавно затухает.
 *
 * Источник: системный [Visualizer], подключённый к плееру фоновой музыки. Он читает только уровни звука
 * самого приложения, микрофон не записывается, но Android требует для него разрешение RECORD_AUDIO.
 * Если разрешения нет или анализатор не запустился, пульс идёт ровным «дыханием» без привязки к ритму.
 */
object MusicPulse {

    /** Текущий пульс 0..1. Обновляется каждый кадр через [tick]; читать в отрисовке или в graphicsLayer. */
    val pulse = mutableFloatStateOf(0f)

    @Volatile
    var isLive: Boolean = false
        private set

    @Volatile private var onsetNs = 0L
    @Volatile private var onsetStrength = 0f
    @Volatile private var level = 0f

    private var visualizer: Visualizer? = null
    private var avg = 0f
    private var peak = 1e-3f
    private var lastBeatNs = 0L

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /** Пробует подключить анализатор к играющей музыке. Безопасно вызывать повторно. */
    @Synchronized
    fun tryAttach(context: Context) {
        if (isLive || !hasPermission(context)) return
        val session = AudioEngine.homeSessionId() ?: return
        try {
            val vz = Visualizer(session)
            vz.enabled = false
            val range = Visualizer.getCaptureSizeRange()
            vz.captureSize = 1024.coerceIn(range[0], range[1])
            vz.setDataCaptureListener(
                object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) = Unit

                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft != null) onFft(fft, samplingRate)
                    }
                },
                Visualizer.getMaxCaptureRate(),
                false,
                true
            )
            vz.enabled = true
            visualizer = vz
            isLive = true
        } catch (_: Throwable) {
            // нет доступа или звуковой эффект недоступен: остаётся ровное «дыхание»
            visualizer = null
            isLive = false
        }
    }

    /** Басовая энергия из спектра; удар = резкий скачок энергии над её скользящим средним. */
    private fun onFft(fft: ByteArray, samplingRateMilliHz: Int) {
        val n = fft.size
        val fs = samplingRateMilliHz / 1000f
        if (n < 8 || fs <= 0f) return
        val kMin = max(1, (40f * n / fs).toInt())
        val kMax = min(n / 2 - 1, max(kMin, (160f * n / fs).toInt()))
        var e = 0f
        for (k in kMin..kMax) {
            val re = fft[2 * k].toFloat()
            val im = fft[2 * k + 1].toFloat()
            e += sqrt(re * re + im * im)
        }
        peak = max(e, peak * 0.995f)
        level = (e / peak).coerceIn(0f, 1f)
        val now = System.nanoTime()
        if (e > avg * 1.3f && e > peak * 0.25f && now - lastBeatNs > 250_000_000L) {
            lastBeatNs = now
            onsetStrength = (0.55f + (e / max(avg, 1e-3f) - 1.3f) * 0.5f).coerceIn(0.55f, 1f)
            onsetNs = now
        }
        avg = avg * 0.88f + e * 0.12f
    }

    /** Вызывается каждый кадр: считает пульс по последнему удару (или «дыхание», если анализатора нет). */
    fun tick() {
        val now = System.nanoTime()
        pulse.floatValue = if (isLive) {
            val dt = (now - onsetNs) / 1e9f
            max(onsetStrength * exp(-dt * 6f), 0.3f * level).coerceIn(0f, 1f)
        } else {
            val t = now / 1e9
            (0.35 * (0.5 + 0.5 * sin(2.0 * PI * t / 3.5))).toFloat()
        }
    }

    /** Отключает анализатор и обнуляет пульс. */
    @Synchronized
    fun release() {
        runCatching { visualizer?.enabled = false }
        runCatching { visualizer?.release() }
        visualizer = null
        isLive = false
        onsetStrength = 0f
        level = 0f
        avg = 0f
        peak = 1e-3f
        pulse.floatValue = 0f
    }
}
