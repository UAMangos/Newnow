package com.invisible.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.invisible.app.audio.MusicPulse
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

private val CubesBackground = Color(0xFF05070C)

/** Нежный неон, без белого: циан, синий, фиолетовый, розовый, мята. */
private val SoftNeon = arrayOf(
    Color(0xFF22D3EE),
    Color(0xFF5B8CFF),
    Color(0xFFA070FF),
    Color(0xFFFF5CC8),
    Color(0xFF2EE6A8)
)

private const val CUBE_COLS = 10      // сетка: 10 кубов в ряду
private const val CUBE_GROUP = 5      // каждые 5 кубов — одна «связка», реагирует на музыку вместе
private const val CUBE_MAX_GROUPS = 256

private fun softNeon(x: Float): Color {
    val n = SoftNeon.size
    val f = (x - floor(x)) * n
    val i = f.toInt().coerceIn(0, n - 1)
    return lerp(SoftNeon[i], SoftNeon[(i + 1) % n], f - i)
}

/** Состояние связок между кадрами: «вспышка» каждой связки плавно гаснет после удара. */
private class CubeState {
    val env = FloatArray(CUBE_MAX_GROUPS)
    var peak = 0.3f
    var lastNs = 0L
}

/**
 * Заставка «Неоновые кубики»: ровная сетка из очень маленьких нежных кубиков (10 в ряду). Кубики
 * объединены в связки по 5 штук: связка выглядит как одно целое (тонкая нить между соседями, один цвет)
 * и реагирует на музыку вместе: у каждой связки своя чувствительность и своё время затухания, поэтому
 * сетка «играет» разными голосами. Без музыки кубики тихо дышат. Касание экрана закрывает заставку.
 */
@Composable
fun NeonCubesScreensaver(onTap: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "cubes")
    val time = inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing)),
        label = "cubesTime"
    )
    // один Path и одно состояние на всю заставку: в кадре новые объекты не создаются
    val path = remember { Path() }
    val state = remember { CubeState() }

    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }
    ) {
        drawCubes(time.value, MusicPulse.pulse.floatValue, path, state)
    }
}

private fun DrawScope.drawCubes(t: Float, beatRaw: Float, path: Path, st: CubeState) {
    val w = size.width
    val h = size.height
    drawRect(CubesBackground)

    // время кадра и «нормированный» удар музыки 0..1 (подстраивается под громкость трека)
    val now = System.nanoTime()
    val dt = if (st.lastNs == 0L) 0.016f else ((now - st.lastNs) / 1_000_000_000f).coerceIn(0f, 0.1f)
    st.lastNs = now
    st.peak = max(0.25f, max(st.peak - dt * 0.05f, beatRaw))
    val beat = (beatRaw / st.peak).coerceIn(0f, 1f)

    val tau = (2.0 * PI).toFloat()
    val u = 1.dp.toPx()
    val cols = CUBE_COLS
    val step = w / cols
    val rows = max(3, (h / step).toInt())
    val offY = (h - rows * step) / 2f
    val face = step * 0.19f            // совсем маленькие кубики
    val line = 1.0f * u

    // реакция связок: у каждой своя чувствительность и скорость затухания
    val groups = (rows * cols / CUBE_GROUP).coerceAtMost(CUBE_MAX_GROUPS)
    for (g in 0 until groups) {
        val thr = 0.08f + 0.50f * exitHash01(g, 11)
        val react = ((beat - thr) / (1f - thr)).coerceIn(0f, 1f)
        val decay = 2.2f + 3.5f * exitHash01(g, 12)
        st.env[g] = max(react, st.env[g] - dt * decay)
    }

    // 1. тонкие нити внутри связок (под кубиками)
    for (r in 0 until rows) {
        for (c in 1 until cols) {
            if (c % CUBE_GROUP == 0) continue
            val idx = r * cols + c
            val g = (idx / CUBE_GROUP).coerceAtMost(CUBE_MAX_GROUPS - 1)
            val e = st.env[g]
            val col = softNeon(t * 2f + g * 0.137f)
            val y = offY + (r + 0.5f) * step
            drawLine(
                col.copy(alpha = (0.06f + 0.40f * e).coerceIn(0f, 1f)),
                Offset((c - 0.5f) * step, y),
                Offset((c + 0.5f) * step, y),
                (0.8f + 1.0f * e) * u,
                StrokeCap.Round
            )
        }
    }

    // 2. сами кубики
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val idx = r * cols + c
            val g = (idx / CUBE_GROUP).coerceAtMost(CUBE_MAX_GROUPS - 1)
            val e = st.env[g]
            val cx = (c + 0.5f) * step
            val cy = offY + (r + 0.5f) * step
            val dx = c - cols / 2f
            val dy = r - rows / 2f
            val dist = sqrt(dx * dx + dy * dy)

            // спокойная волна дыхания, на ударе связка вырастает и вспыхивает
            val wave = 0.5f + 0.5f * sin(tau * t * 3f - dist * 0.45f)
            val hue = softNeon(t * 2f + g * 0.137f + (idx % CUBE_GROUP) * 0.012f)
            val s = face * (1f + 0.55f * e)
            val depth = s * (0.30f + 0.25f * wave + 0.55f * e)
            val glow = (0.30f + 0.30f * wave + 0.65f * e).coerceIn(0f, 1f)

            val x0 = cx - s / 2f
            val y0 = cy - s / 2f
            val x1 = x0 + s
            val y1 = y0 + s
            val ox = depth * 0.50f
            val oy = -depth * 0.60f

            // очень мягкое неоновое гало
            drawCircle(hue.copy(alpha = 0.03f + 0.10f * glow), s * (1.5f + 0.8f * e), Offset(cx, cy))

            // правая грань
            path.reset()
            path.moveTo(x1, y0)
            path.lineTo(x1, y1)
            path.lineTo(x1 + ox, y1 + oy)
            path.lineTo(x1 + ox, y0 + oy)
            path.close()
            drawPath(path, lerp(Color.Black, hue, 0.16f + 0.12f * glow))

            // верхняя грань
            path.reset()
            path.moveTo(x0, y0)
            path.lineTo(x1, y0)
            path.lineTo(x1 + ox, y0 + oy)
            path.lineTo(x0 + ox, y0 + oy)
            path.close()
            drawPath(path, lerp(Color.Black, hue, 0.26f + 0.18f * glow))

            // передняя грань: тёмная заливка и тонкая неоновая рамка
            val top = Offset(x0, y0)
            val faceSize = Size(s, s)
            drawRect(lerp(Color(0xFF0A1018), hue, 0.10f + 0.20f * glow), top, faceSize)
            drawRect(hue.copy(alpha = (0.45f + 0.50f * glow).coerceIn(0f, 1f)), top, faceSize, style = Stroke(line))

            // дальние рёбра — тоньше и тише
            val back = hue.copy(alpha = 0.25f + 0.35f * glow)
            drawLine(back, Offset(x1, y0), Offset(x1 + ox, y0 + oy), line * 0.8f)
            drawLine(back, Offset(x0, y0), Offset(x0 + ox, y0 + oy), line * 0.8f)
            drawLine(back, Offset(x1, y1), Offset(x1 + ox, y1 + oy), line * 0.8f)
            drawLine(back, Offset(x0 + ox, y0 + oy), Offset(x1 + ox, y0 + oy), line * 0.8f)
            drawLine(back, Offset(x1 + ox, y0 + oy), Offset(x1 + ox, y1 + oy), line * 0.8f)
        }
    }
}
