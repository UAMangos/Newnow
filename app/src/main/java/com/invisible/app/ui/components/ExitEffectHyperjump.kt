package com.invisible.app.ui.components

import androidx.compose.ui.graphics.nativeCanvas

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Эффект «Гиперпрыжок»: экран темнеет, из центра летят звёзды, разгоняются и вытягиваются в неоновые
 * полосы (циан → маджента), затем белая вспышка и тишина с расходящимся кольцом.
 */
@Composable
fun ExitOverlayHyperjump(onDone: () -> Unit) {
    ExitCanvas(onDone = onDone) { p -> drawHyperExit(p) }
}

private fun DrawScope.drawHyperExit(p: Float) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()
    val cx = w / 2f
    val cy = h / 2f
    val maxR = hypot(cx, cy) * 1.15f
    val twoPi = (2.0 * PI).toFloat()

    val speed = exitSmooth(p / 0.62f)
    val travel = 8f * p * p * p

    // фон: затемнение, после вспышки — чёрный
    drawRect(Color.Black.withA(max(0.92f * exitSmooth(p / 0.35f), exitSmooth((p - 0.55f) / 0.10f))))

    // звёзды: растут от центра по перспективе; чем выше скорость, тем длиннее полоса
    val starFade = exitSmooth(p / 0.08f) * (1f - exitSmooth((p - 0.62f) / 0.14f))
    if (starFade > 0.01f) {
        val col = if (speed < 0.5f) {
            lerp(Color.White, NeonCyan, speed * 2f)
        } else {
            lerp(NeonCyan, NeonMagenta, (speed - 0.5f) * 2f)
        }
        val streak = 0.01f + 0.32f * speed * speed
        for (i in 0 until 260) {
            val ang = exitHash01(i, 11) * twoPi
            val sp = 0.6f + 0.8f * exitHash01(i, 12)
            val t = exitFract(exitHash01(i, 13) + travel * sp)
            val tTail = max(t - streak * (0.5f + exitHash01(i, 14)), 0f)
            val rHead = t * t * maxR
            val rTail = tTail * tTail * maxR
            val ca = cos(ang)
            val sa = sin(ang)
            drawLine(
                col.withA((0.25f + 0.75f * t) * starFade),
                Offset(cx + ca * rTail, cy + sa * rTail),
                Offset(cx + ca * rHead, cy + sa * rHead),
                (0.8f + 2.6f * t) * u,
                StrokeCap.Round
            )
        }
        // светящееся ядро в центре туннеля
        val cr = max(1f, maxR * 0.15f * speed + 6f * u)
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.withA(0.5f * speed * starFade), col.withA(0.25f * speed * starFade), Color.Transparent),
                center = Offset(cx, cy),
                radius = cr
            ),
            cr,
            Offset(cx, cy)
        )
    }

    // белая вспышка: нарастает до p≈0.76, затем гаснет до чёрного
    val flash = if (p < 0.78f) exitSmooth((p - 0.60f) / 0.16f) else 1f - exitSmooth((p - 0.78f) / 0.18f)
    if (flash > 0.01f) drawRect(Color.White.withA(flash * 0.95f))

    // после вспышки: расходящееся кольцо и тающая точка
    if (p >= 0.82f) {
        val d = ((p - 0.82f) / 0.18f).coerceIn(0f, 1f)
        drawCircle(
            NeonCyan.withA((1f - d) * 0.60f),
            maxR * exitSmooth(d),
            Offset(cx, cy),
            style = Stroke(4f * u * (1f - d) + 1f * u)
        )
        val dr = max(1f, 16f * u * (1f - d))
        drawCircle(Color.White.withA(1f - d), dr, Offset(cx, cy))
    }
}
