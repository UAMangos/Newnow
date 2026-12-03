package com.invisible.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import com.invisible.app.ui.theme.NeonRed
import com.invisible.app.ui.theme.neonColor
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val CubesExitBackground = Color(0xFF05070C)

/** Один Path на весь эффект: в кадре новые объекты не создаются. */
private val exitCubePath = Path()

/**
 * Эффект «Неоновые кубики»: от кнопки «ВЫХОД» волной выдвигаются объёмные неоновые кубики (их много и они
 * мелкие), по ним в ритме бегут волны света, летят неоновые искры, расходятся светящиеся кольца, ходят лучи
 * и вспыхивают молнии. Затем кубики вспыхивают белым, подпрыгивают, уменьшаются и улетают, оставляя чёрный экран.
 * Длится 10 секунд.
 */
@Composable
fun ExitOverlayCubes(onDone: () -> Unit) {
    ExitCanvas(onDone = onDone) { p -> drawCubesExit(p) }
}

private fun DrawScope.drawCubesExit(p: Float) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()
    val tau = (2.0 * PI).toFloat()
    val origin = Offset(w * 0.20f, h - 64.dp.toPx())
    val maxD = hypot(max(origin.x, w - origin.x), max(origin.y, h - origin.y))

    // 1. фон темнеет и скрывает экран под эффектом
    drawRect(CubesExitBackground.withA(exitSmooth(p / 0.10f)))

    // «удар» ритма: резкая вспышка несколько раз в секунду
    val s = sin(tau * p * 9f)
    val pulse = if (s > 0f) s * s * s * s else 0f

    // 2. сетка мелких кубиков
    val cell = 28.dp.toPx()
    val cols = (w / cell).toInt().coerceAtLeast(4)
    val rows = (h / cell).toInt().coerceAtLeast(4)
    val stepX = w / cols
    val stepY = h / rows
    val face = min(stepX, stepY) * 0.70f
    val line = 1.5f * u
    val glowLine = 5f * u
    val path = exitCubePath

    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val id = r * cols + c
            val rnd1 = exitHash01(id, 71)
            val rnd2 = exitHash01(id, 72)
            val cx = (c + 0.5f) * stepX
            val cy = (r + 0.5f) * stepY
            val dist = hypot(cx - origin.x, cy - origin.y)
            val dn = dist / maxD

            // кубик выдвигается волной от кнопки, а в конце так же волной улетает
            val appear = exitSmooth((p - (0.03f + 0.30f * dn + 0.04f * rnd1)) / 0.12f)
            if (appear <= 0f) continue
            val leave = exitSmooth((p - (0.60f + 0.22f * dn + 0.03f * rnd2)) / 0.10f)
            if (leave >= 1f) continue
            val k = 1f - leave

            val wave = 0.5f + 0.5f * sin(tau * p * 6f - dist / cell * 0.55f)
            val hue = neonColor(p * 2.2f + dn * 0.9f + rnd1 * 0.08f)
            val glow = (0.35f + 0.65f * wave + 0.55f * pulse).coerceIn(0f, 1f)
            val white = (leave * 2f).coerceAtMost(1f) * 0.85f

            val f = face * (0.35f + 0.65f * appear) * (0.25f + 0.75f * k)
            val depth = f * (0.12f + 0.45f * wave + 0.35f * pulse) * appear * k
            val lift = leave * leave * cell * (3f + 7f * rnd2)
            val x0 = cx + (rnd1 - 0.5f) * cell * 5f * leave - f / 2f
            val y0 = cy - lift - f / 2f
            val x1 = x0 + f
            val y1 = y0 + f
            val ox = -depth * 0.55f
            val oy = -depth * 0.80f

            // неоновое гало
            val halo = f * 0.22f
            drawRect(
                color = hue.withA((0.07f + 0.14f * glow) * (1f - leave * 0.5f)),
                topLeft = Offset(x0 + ox - halo, y0 + oy - halo),
                size = Size(f + halo * 2f - ox, f + halo * 2f - oy)
            )

            // нижняя боковая грань
            path.reset()
            path.moveTo(x0, y1)
            path.lineTo(x1, y1)
            path.lineTo(x1 + ox, y1 + oy)
            path.lineTo(x0 + ox, y1 + oy)
            path.close()
            drawPath(path, lerp(lerp(Color.Black, hue, 0.22f + 0.12f * glow), Color.White, white))

            // правая боковая грань, светлее нижней
            path.reset()
            path.moveTo(x1, y0)
            path.lineTo(x1, y1)
            path.lineTo(x1 + ox, y1 + oy)
            path.lineTo(x1 + ox, y0 + oy)
            path.close()
            drawPath(path, lerp(lerp(Color.Black, hue, 0.34f + 0.16f * glow), Color.White, white))

            // верхняя грань: свечение и яркая рамка
            val top = Offset(x0 + ox, y0 + oy)
            val faceSize = Size(f, f)
            drawRect(lerp(lerp(Color(0xFF0A1018), hue, 0.18f + 0.34f * glow), Color.White, white), top, faceSize)
            drawRect(hue.withA(0.22f + 0.28f * glow), top, faceSize, style = Stroke(glowLine))
            drawRect(hue, top, faceSize, style = Stroke(line))

            // блик по верхней и левой кромке
            val shine = Color.White.withA(0.25f + 0.55f * glow)
            drawLine(shine, top, Offset(top.x + f, top.y), line)
            drawLine(shine, top, Offset(top.x, top.y + f), line)
        }
    }

    // 3. расходящиеся неоновые кольца от кнопки
    if (p > 0.03f && p < 0.80f) {
        for (kk in 0..2) {
            val ph = exitFract(p * 2.4f - kk * 0.33f)
            val rr = maxD * ph
            val col = when (kk) {
                0 -> NeonRed
                1 -> NeonMagenta
                else -> NeonCyan
            }
            val a = 1f - ph
            drawCircle(col.withA(0.12f * a), rr, origin, style = Stroke(26f * u))
            drawCircle(col.withA(0.45f * a), rr, origin, style = Stroke(7f * u * a + 1f * u))
            drawCircle(Color.White.withA(0.7f * a), rr, origin, style = Stroke(1.5f * u))
        }
    }

    // 4. неоновые лучи: горизонтальный и вертикальный бегут по экрану
    if (p > 0.12f && p < 0.88f) {
        val by = h * exitFract(p * 3.2f)
        val bc = neonColor(p * 3f)
        drawRect(bc.withA(0.10f), Offset(0f, by - 30f * u), Size(w, 60f * u))
        drawRect(bc.withA(0.35f), Offset(0f, by - 6f * u), Size(w, 12f * u))
        drawRect(Color.White.withA(0.85f), Offset(0f, by - 1f * u), Size(w, 2f * u))
        val bx = w * exitFract(p * 2.3f + 0.4f)
        val vc = neonColor(p * 3f + 0.5f)
        drawRect(vc.withA(0.10f), Offset(bx - 30f * u, 0f), Size(60f * u, h))
        drawRect(vc.withA(0.35f), Offset(bx - 6f * u, 0f), Size(12f * u, h))
        drawRect(Color.White.withA(0.85f), Offset(bx - 1f * u, 0f), Size(2f * u, h))
    }

    // 5. неоновые искры плывут вверх
    if (p > 0.08f && p < 0.92f) {
        val sparkA = exitSmooth((p - 0.08f) / 0.08f) * (1f - exitSmooth((p - 0.84f) / 0.08f))
        for (n in 0 until 70) {
            val sx = w * exitHash01(n, 81)
            val sp = 0.5f + 1.5f * exitHash01(n, 82)
            val sy = h * (1f - exitFract(p * sp + exitHash01(n, 83)))
            val sz = (2.5f + 6f * exitHash01(n, 84)) * u
            val sc = neonColor(exitHash01(n, 85) + p)
            val tw = 0.5f + 0.5f * sin(tau * (p * 8f + exitHash01(n, 86)))
            drawCircle(sc.withA(0.16f * sparkA * tw), sz * 3f, Offset(sx, sy))
            drawRect(sc.withA(sparkA), Offset(sx - sz / 2f, sy - sz / 2f), Size(sz, sz))
            drawRect(
                Color.White.withA(0.8f * sparkA),
                Offset(sx - sz * 0.22f, sy - sz * 0.22f),
                Size(sz * 0.44f, sz * 0.44f)
            )
        }
    }

    // 6. неоновые молнии на ударах ритма
    if (pulse > 0.05f && p > 0.10f && p < 0.85f) {
        val tick = (p * 9f).toInt()
        for (q in 0 until 4) {
            val x1 = w * exitHash01(tick * 5 + q, 91)
            val x2 = w * exitHash01(tick * 5 + q, 92)
            val col = neonColor(exitHash01(tick * 5 + q, 93))
            drawLine(col.withA(0.35f * pulse), Offset(x1, 0f), Offset(x2, h), 7f * u)
            drawLine(Color.White.withA(0.8f * pulse), Offset(x1, 0f), Offset(x2, h), 1.4f * u)
        }
        drawRect(Color.White.withA(0.10f * pulse))
    }

    // 7. финал: гарантированно чёрный экран
    if (p > 0.93f) {
        drawRect(Color.Black.withA(exitSmooth((p - 0.93f) / 0.05f)))
    }
}
