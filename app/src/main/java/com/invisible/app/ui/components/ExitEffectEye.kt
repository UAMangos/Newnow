package com.invisible.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import com.invisible.app.ui.theme.NeonRed
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Эффект «Закрывающийся глаз» (SEEALL = «видеть всё»).
 * Экран темнеет, из светящейся линии раскрывается неоновый глаз с радарной радужкой: он обводит экран
 * сканирующим взглядом, моргает, замирает и медленно закрывается. На месте века остаётся тонкая линия,
 * она сжимается и гаснет. Звук выхода: нисходящее глиссандо, удар в момент закрытия глаза (p ≈ 0.52).
 */
@Composable
fun ExitOverlayEye(onDone: () -> Unit) {
    ExitCanvas(onDone = onDone) { p -> drawEyeExit(p) }
}

private val D2R = (PI / 180.0).toFloat()

/** Контур глаза-миндалины: halfW — половина ширины, hh — половина высоты (раскрытие века). */
private fun eyePath(cx: Float, cy: Float, halfW: Float, hh: Float): Path {
    val k = hh * 1.333f
    val path = Path()
    path.moveTo(cx - halfW, cy)
    path.cubicTo(cx - halfW * 0.45f, cy - k, cx + halfW * 0.45f, cy - k, cx + halfW, cy)
    path.cubicTo(cx + halfW * 0.45f, cy + k, cx - halfW * 0.45f, cy + k, cx - halfW, cy)
    path.close()
    return path
}

/** 0 — закрыт, 1 — открыт: раскрытие, быстрое моргание (p 0.36–0.46), медленное закрытие (p 0.52–0.66). */
private fun eyeOpenness(p: Float): Float {
    val open = exitSmooth(p / 0.16f)
    val blink = if (p >= 0.36f && p <= 0.46f) {
        val x = (p - 0.36f) / 0.10f
        1f - 0.97f * sin(PI.toFloat() * x)
    } else {
        1f
    }
    val close = if (p >= 0.52f) 1f - exitSmooth((p - 0.52f) / 0.14f) else 1f
    return (open * blink * close).coerceIn(0f, 1f)
}

private fun DrawScope.drawEyeExit(p: Float) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h * 0.46f
    val u = 1.dp.toPx()

    // фон: затемнение, после закрытия глаза — полный чёрный
    val bg = max(0.90f * exitSmooth(p / 0.15f), exitSmooth((p - 0.58f) / 0.12f))
    drawRect(Color.Black.withA(bg))

    // одно ударное кольцо от кнопки «ВЫХОД» — «взгляд просыпается»
    if (p < 0.30f) {
        val origin = Offset(w * 0.20f, h - 64.dp.toPx())
        val ph = p / 0.30f
        drawCircle(
            NeonRed.withA((1f - ph) * 0.55f),
            max(w, h) * 1.1f * ph,
            origin,
            style = Stroke(6f * u * (1f - ph) + 1f * u)
        )
    }

    val halfW = w * 0.40f
    val maxHH = halfW * 0.46f
    val o = eyeOpenness(p)
    val pulse = 0.85f + 0.15f * sin(p * 60f)

    if (o > 0.012f) {
        val hh = maxHH * o
        val eye = eyePath(cx, cy, halfW, hh)

        // свечение контура
        drawPath(eye, NeonRed.withA(0.20f * pulse), style = Stroke(20f * u))
        drawPath(eye, NeonMagenta.withA(0.35f * pulse), style = Stroke(9f * u))

        // всё, что внутри глаза, обрезается веками
        clipPath(eye) {
            drawRect(
                Color(0xFF020A12).withA(0.96f),
                Offset(cx - halfW, cy - maxHH),
                Size(halfW * 2f, maxHH * 2f)
            )

            // взгляд: влево-вправо во время сканирования (p 0.14–0.34)
            val look = if (p >= 0.14f && p <= 0.34f) {
                sin(2f * PI.toFloat() * (p - 0.14f) / 0.20f) * halfW * 0.10f
            } else {
                0f
            }
            val ic = Offset(cx + look, cy)
            val rI = maxHH * 0.80f

            // радужка
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.Black, NeonCyan.withA(0.12f), NeonCyan.withA(0.50f)),
                    center = ic,
                    radius = rI
                ),
                rI,
                ic
            )
            // радарные кольца и расходящийся «пинг»
            for (k in 1..3) {
                drawCircle(NeonCyan.withA(0.32f), rI * k / 3.2f, ic, style = Stroke(1.2f * u))
            }
            val ping = (p * 5f) % 1f
            drawCircle(NeonCyan.withA((1f - ping) * 0.40f), rI * ping, ic, style = Stroke(1.5f * u))

            // вращающиеся риски по краю радужки
            val sweepDeg = p * 360f * 3.4f
            val tickRot = sweepDeg * 0.25f
            for (k in 0 until 36) {
                val a = (tickRot + k * 10f) * D2R
                val r1 = rI * 0.88f
                val r2 = rI * (if (k % 3 == 0) 0.97f else 0.93f)
                drawLine(
                    NeonCyan.withA(0.55f),
                    Offset(ic.x + cos(a) * r1, ic.y + sin(a) * r1),
                    Offset(ic.x + cos(a) * r2, ic.y + sin(a) * r2),
                    1.4f * u
                )
            }

            // радарный луч со шлейфом
            for (j in 0 until 18) {
                drawArc(
                    color = NeonCyan.withA(0.55f * (1f - j / 18f)),
                    startAngle = sweepDeg - (j + 1) * 3.2f,
                    sweepAngle = 3.4f,
                    useCenter = true,
                    topLeft = Offset(ic.x - rI, ic.y - rI),
                    size = Size(rI * 2f, rI * 2f)
                )
            }
            val sa = sweepDeg * D2R
            drawLine(
                Color.White.withA(0.9f),
                ic,
                Offset(ic.x + cos(sa) * rI, ic.y + sin(sa) * rI),
                1.8f * u
            )

            // зрачок (перед закрытием немного сжимается) и блик
            val contract = exitSmooth((p - 0.44f) / 0.12f)
            val pr = rI * 0.36f * (1f - 0.35f * contract)
            drawCircle(Color.Black, pr, ic)
            drawCircle(NeonMagenta.withA(0.85f), pr, ic, style = Stroke(2.2f * u))
            drawCircle(NeonCyan.withA(0.50f), pr * 0.55f, ic, style = Stroke(1.2f * u))
            drawCircle(Color.White.withA(0.90f), pr * 0.16f, Offset(ic.x - pr * 0.38f, ic.y - pr * 0.38f))
            drawCircle(NeonCyan.withA(0.95f), rI, ic, style = Stroke(2.5f * u))
        }

        // чёткий контур поверх
        drawPath(eye, NeonCyan.withA(0.95f), style = Stroke(3f * u))
        drawPath(eye, Color.White.withA(0.85f), style = Stroke(1.3f * u))
    }

    // светящаяся линия: из неё глаз раскрывается и в неё же закрывается; потом сжимается и гаснет
    val lineA = (1f - o / 0.35f).coerceIn(0f, 1f) *
        exitSmooth(p / 0.03f) *
        (1f - exitSmooth((p - 0.80f) / 0.14f))
    val half = halfW * (1f - exitSmooth((p - 0.70f) / 0.16f))
    if (lineA > 0.01f && half > 2f * u) {
        val brush = Brush.horizontalGradient(
            0f to Color.Transparent,
            0.18f to NeonCyan.withA(lineA),
            0.50f to Color.White.withA(lineA),
            0.82f to NeonCyan.withA(lineA),
            1f to Color.Transparent,
            startX = cx - half,
            endX = cx + half
        )
        drawLine(
            brush = brush,
            start = Offset(cx - half, cy),
            end = Offset(cx + half, cy),
            strokeWidth = 14f * u,
            cap = StrokeCap.Round,
            alpha = 0.35f
        )
        drawLine(
            brush = brush,
            start = Offset(cx - half, cy),
            end = Offset(cx + half, cy),
            strokeWidth = 3f * u,
            cap = StrokeCap.Round
        )
    }

    // последняя искра и тихое кольцо
    if (p >= 0.84f && p < 0.97f) {
        val d = (p - 0.84f) / 0.13f
        val fl = sin(PI.toFloat() * d)
        val r = max(1f, 46f * u * fl)
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.withA(fl), NeonCyan.withA(0.5f * fl), Color.Transparent),
                center = Offset(cx, cy),
                radius = r
            ),
            r,
            Offset(cx, cy)
        )
    }
    if (p >= 0.88f) {
        val d = ((p - 0.88f) / 0.12f).coerceIn(0f, 1f)
        drawCircle(
            NeonCyan.withA((1f - d) * 0.45f),
            w * 0.45f * exitSmooth(d),
            Offset(cx, cy),
            style = Stroke(3f * u * (1f - d) + 1f * u)
        )
    }
}
