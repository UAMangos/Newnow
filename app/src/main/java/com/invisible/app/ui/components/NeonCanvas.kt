package com.invisible.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.NeonGreen
import kotlin.math.cos
import kotlin.math.sin

/** Радар как на корабле: вращающийся луч и точки-сети. blips: угол в градусах и расстояние 0..1. */
@Composable
fun RadarView(
    active: Boolean,
    blips: List<Pair<Float, Float>>,
    color: Color,
    modifier: Modifier = Modifier
) {
    val t = rememberInfiniteTransition(label = "radar")
    val angle by t.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "radarAngle"
    )
    Canvas(modifier.aspectRatio(1f)) {
        val c = center
        val r = size.minDimension / 2f * 0.95f
        for (i in 1..4) {
            drawCircle(color.copy(alpha = 0.28f), r * i / 4f, c, style = Stroke(1.5.dp.toPx()))
        }
        drawLine(color.copy(alpha = 0.22f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.dp.toPx())
        drawLine(color.copy(alpha = 0.22f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.dp.toPx())
        if (active) {
            rotate(degrees = angle, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.7f to Color.Transparent,
                        1f to color.copy(alpha = 0.6f),
                        center = c
                    ),
                    radius = r,
                    center = c
                )
                drawLine(color, c, Offset(c.x + r, c.y), 2.dp.toPx())
            }
        }
        blips.forEach { (deg, frac) ->
            val rad = Math.toRadians(deg.toDouble())
            val p = Offset(
                c.x + (r * frac * cos(rad)).toFloat(),
                c.y + (r * frac * sin(rad)).toFloat()
            )
            drawCircle(color.copy(alpha = 0.25f), 10.dp.toPx(), p)
            drawCircle(NeonGreen, 4.dp.toPx(), p)
        }
        drawCircle(color, 3.dp.toPx(), c)
    }
}

/** Неоновая Bluetooth-волна: расходящиеся круги и значок в центре. */
@Composable
fun WavesView(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "waves")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "wavesPhase"
    )
    Canvas(modifier.aspectRatio(1f)) {
        val c = center
        val maxR = size.minDimension / 2f
        if (active) {
            for (k in 0 until 4) {
                val ph = (p + k / 4f) % 1f
                drawCircle(
                    color = color.copy(alpha = (1f - ph) * 0.85f),
                    radius = maxR * ph,
                    center = c,
                    style = Stroke((1.5f + 3f * (1f - ph)).dp.toPx())
                )
            }
        } else {
            drawCircle(color.copy(alpha = 0.3f), maxR * 0.5f, c, style = Stroke(2.dp.toPx()))
        }
        val s = maxR * 0.16f
        val path = Path().apply {
            moveTo(c.x - s, c.y - s * 0.6f)
            lineTo(c.x + s, c.y + s * 0.6f)
            lineTo(c.x, c.y + s * 1.4f)
            lineTo(c.x, c.y - s * 1.4f)
            lineTo(c.x + s, c.y - s * 0.6f)
            lineTo(c.x - s, c.y + s * 0.6f)
        }
        drawCircle(color.copy(alpha = 0.18f), s * 1.9f, c)
        drawPath(
            path,
            color,
            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

/** Сонар как на подводной лодке: расходящиеся импульсы, сетка, перекрестие. */
@Composable
fun SonarView(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "sonar")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "sonarPhase"
    )
    Canvas(modifier.aspectRatio(1f)) {
        val c = center
        val r = size.minDimension / 2f * 0.95f
        for (i in 1..4) {
            drawCircle(color.copy(alpha = 0.22f), r * i / 4f, c, style = Stroke(1.dp.toPx()))
        }
        for (k in 0 until 8) {
            val a = Math.toRadians(k * 45.0)
            drawLine(
                color.copy(alpha = 0.18f),
                c,
                Offset(c.x + (r * cos(a)).toFloat(), c.y + (r * sin(a)).toFloat()),
                1.dp.toPx()
            )
        }
        if (active) {
            for (k in 0 until 3) {
                val ph = (p + k / 3f) % 1f
                drawCircle(
                    color = color.copy(alpha = (1f - ph) * 0.9f),
                    radius = r * ph,
                    center = c,
                    style = Stroke(3.dp.toPx())
                )
            }
        }
        drawCircle(color.copy(alpha = 0.3f), 12.dp.toPx(), c)
        drawCircle(color, 5.dp.toPx(), c)
    }
}

/** Неоновая сотовая вышка передаёт волны к значку телефона. level 0..4 задаёт силу волн. */
@Composable
fun TowerView(level: Int, color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "tower")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "towerPhase"
    )
    val lv = level.coerceIn(0, 4)
    Canvas(modifier.fillMaxWidth().height(180.dp)) {
        val w = size.width
        val h = size.height
        val tx = w * 0.16f
        val baseY = h * 0.92f
        val topY = h * 0.2f
        val half = 24.dp.toPx()
        val sw = 3.dp.toPx()
        // опоры вышки
        drawLine(color, Offset(tx - half, baseY), Offset(tx, topY), sw, cap = StrokeCap.Round)
        drawLine(color, Offset(tx + half, baseY), Offset(tx, topY), sw, cap = StrokeCap.Round)
        for (i in 1..3) {
            val f = i / 4f
            val yy = baseY - (baseY - topY) * f
            val hw = half * (1f - f)
            drawLine(color, Offset(tx - hw, yy), Offset(tx + hw, yy), 2.dp.toPx())
        }
        drawCircle(color.copy(alpha = 0.3f), 11.dp.toPx(), Offset(tx, topY))
        drawCircle(color, 5.dp.toPx(), Offset(tx, topY))
        // волны к телефону
        val phoneX = w * 0.84f
        val maxR = phoneX - tx - 10.dp.toPx()
        for (k in 0 until 3) {
            val ph = (p + k / 3f) % 1f
            val rad = maxR * ph
            val alpha = (1f - ph) * (0.15f + 0.2f * lv)
            if (rad > 1f) {
                drawArc(
                    color = color.copy(alpha = alpha.coerceIn(0f, 1f)),
                    startAngle = -38f,
                    sweepAngle = 76f,
                    useCenter = false,
                    topLeft = Offset(tx - rad, topY - rad),
                    size = Size(rad * 2f, rad * 2f),
                    style = Stroke((1 + lv).dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        // телефон
        val pw = 34.dp.toPx()
        val ph2 = 62.dp.toPx()
        val py = topY + 6.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(phoneX - pw / 2f, py),
            size = Size(pw, ph2),
            cornerRadius = CornerRadius(7.dp.toPx()),
            style = Stroke(2.5.dp.toPx())
        )
        for (i in 0 until 4) {
            val bh = (6 + i * 5).dp.toPx()
            val bx = phoneX - 12.dp.toPx() + i * 7.dp.toPx()
            val on = i < lv
            drawLine(
                color = if (on) NeonGreen else color.copy(alpha = 0.25f),
                start = Offset(bx, py + ph2 - 10.dp.toPx()),
                end = Offset(bx, py + ph2 - 10.dp.toPx() - bh),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}
