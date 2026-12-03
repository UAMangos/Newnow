package com.invisible.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import com.invisible.app.ui.theme.neonColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Эффект «Воронка»: у кнопки «ВЫХОД» раскрывается чёрная дыра с неоновым аккреционным кольцом и
 * закрученными рукавами. Она растёт и проглатывает экран, потом всё схлопывается обратно в точку у кнопки
 * и гаснет вспышкой с волной.
 */
@Composable
fun ExitOverlayVortex(onDone: () -> Unit, loop: Boolean = false, onTap: (() -> Unit)? = null) {
    ExitCanvas(durationMs = 8000, onDone = onDone, loop = loop, onTap = onTap) { p -> drawVortexExit(p) }
}

private fun DrawScope.drawVortexExit(p: Float) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()
    val o = Offset(w * 0.20f, h - 64.dp.toPx())
    val maxR = hypot(max(o.x, w - o.x), max(o.y, h - o.y)) * 1.05f
    val twoPi = (2.0 * PI).toFloat()

    val grow = exitSmooth((p - 0.08f) / 0.62f)
    val shrink = exitSmooth((p - 0.72f) / 0.18f)
    val rad = if (p < 0.72f) maxR * grow else maxR * (1f - shrink)

    // затемнение, затем сама «дыра»; после полного поглощения — сплошной чёрный
    drawRect(Color.Black.withA(0.45f * exitSmooth(p / 0.10f)))
    if (p < 0.70f) {
        if (rad > 0.5f) drawCircle(Color.Black, rad, o)
    } else {
        drawRect(Color.Black)
    }

    val ringA = if (p >= 0.88f) 1f - exitSmooth((p - 0.88f) / 0.06f) else 1f
    if (rad > 1f && ringA > 0.01f) {
        val rot = p * 40f

        // закрученные рукава за кромкой
        for (arm in 0 until 5) {
            val path = Path()
            val steps = 60
            for (s in 0..steps) {
                val f = s / steps.toFloat()
                val r = rad * (1f + 0.55f * f) + 2f * u
                val ang = rot + arm * (twoPi / 5f) + f * 2.4f
                val x = o.x + cos(ang) * r
                val y = o.y + sin(ang) * r
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val col = neonColor(arm * 0.2f + p * 0.8f)
            drawPath(path, col.withA(0.55f * ringA), style = Stroke(5f * u, cap = StrokeCap.Round))
            drawPath(path, Color.White.withA(0.35f * ringA), style = Stroke(1.4f * u, cap = StrokeCap.Round))
        }

        // частицы, падающие по спирали к кромке
        val ringW = 180f * u + 0.25f * rad
        for (i in 0 until 70) {
            val ft = exitFract(i / 70f + p * 4f)
            val base = exitHash01(i, 3)
            val r = rad + ringW * (1f - ft) * (1f - ft)
            val ang = base * twoPi + ft * 3.5f + rot * 0.5f
            val pc = Offset(o.x + cos(ang) * r, o.y + sin(ang) * r)
            drawCircle(neonColor(base + p).withA(0.22f * ft * ringA), (0.4f + ft) * 6.5f * u, pc)
            drawCircle(Color.White.withA(ft * ringA), (0.4f + ft) * 2.2f * u, pc)
        }

        // горизонт событий: свечение, неон и тонкая белая кромка
        drawCircle(NeonMagenta.withA(0.10f * ringA), rad, o, style = Stroke(42f * u))
        drawCircle(NeonMagenta.withA(0.25f * ringA), rad, o, style = Stroke(16f * u))
        drawCircle(NeonCyan.withA(0.22f * ringA), rad, o, style = Stroke(9f * u))
        drawCircle(NeonCyan.withA(0.85f * ringA), rad, o, style = Stroke(3f * u))
        drawCircle(Color.White.withA(0.90f * ringA), rad, o, style = Stroke(1.2f * u))
    }

    // финал: вспышка в точке у кнопки и волна
    if (p >= 0.88f) {
        val d = ((p - 0.88f) / 0.12f).coerceIn(0f, 1f)
        val fl = sin(PI.toFloat() * exitSmooth(d))
        val fr = max(1f, 110f * u * fl + 4f * u)
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.withA(fl), NeonCyan.withA(0.5f * fl), Color.Transparent),
                center = o,
                radius = fr
            ),
            fr,
            o
        )
        drawCircle(
            NeonCyan.withA((1f - d) * 0.7f),
            maxR * 0.5f * exitSmooth(d),
            o,
            style = Stroke(4f * u * (1f - d) + 1f * u)
        )
    }
}
