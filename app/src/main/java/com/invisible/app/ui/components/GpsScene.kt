package com.invisible.app.ui.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.NeonCyan
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Длина одного цикла обмена данными. Звук запускается в начале каждого цикла. */
private const val LINK_PERIOD_SEC = 3.2f
private const val ORBIT_PERIOD_SEC = 28f
private const val SWEEP_PERIOD_SEC = 5.2f

/**
 * Сцена GPS: в центре радар (точка местоположения пользователя), вокруг него по орбите
 * плывёт спутник. Между спутником и центром радара бегут неоновые пакеты данных:
 * вниз голубые, обратно мягкие ответные. Пакеты всегда идут от одной точки к другой,
 * в пустоту ничего не уходит.
 *
 * Анимация и звук идут от одних часов: в начале каждого цикла вызывается [onLinkPulse]
 * (пока [active] = true), поэтому пакеты и звук синхронны.
 */
@Composable
fun GpsLinkScene(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    onLinkPulse: () -> Unit = {}
) {
    val clock = remember { mutableFloatStateOf(0f) }
    val pulse by rememberUpdatedState(onLinkPulse)
    val isActive by rememberUpdatedState(active)

    LaunchedEffect(Unit) {
        var start = -1L
        var lastCycle = -1
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (start < 0L) start = now
                val sec = (now - start) / 1_000_000_000f
                clock.floatValue = sec
                val cycle = floor(sec / LINK_PERIOD_SEC).toInt()
                if (cycle != lastCycle) {
                    lastCycle = cycle
                    if (isActive) pulse()
                }
            }
        }
    }

    NeonCanvas(modifier.aspectRatio(1f), 12.dp) { glow ->
        val sec = clock.floatValue
        val ph = (sec % LINK_PERIOD_SEC) / LINK_PERIOD_SEC
        val s = size.minDimension
        val c = center
        val r = s * 0.24f
        val cyan = NeonCyan

        // ---------- радар в центре
        if (!glow) {
            drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = 0.18f), Color.Transparent), center = c, radius = r),
                r,
                c
            )
            for (i in 1..3) {
                drawCircle(color.copy(alpha = 0.24f), r * i / 3f, c, style = Stroke(1.dp.toPx()))
            }
            for (k in 0 until 4) {
                val a = Math.toRadians(k * 45.0)
                val dx = (r * cos(a)).toFloat()
                val dy = (r * sin(a)).toFloat()
                drawLine(color.copy(alpha = 0.14f), Offset(c.x - dx, c.y - dy), Offset(c.x + dx, c.y + dy), 1.dp.toPx())
            }
        }
        if (active) {
            val sweepDeg = (sec % SWEEP_PERIOD_SEC) / SWEEP_PERIOD_SEC * 360f
            rotate(degrees = sweepDeg, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.62f to Color.Transparent,
                        0.86f to color.copy(alpha = if (glow) 0.22f else 0.08f),
                        1f to color.copy(alpha = if (glow) 0.80f else 0.42f),
                        center = c
                    ),
                    radius = r,
                    center = c
                )
            }
        }

        // ---------- орбита и спутник
        val ox = s * 0.46f
        val oy = s * 0.22f
        val tilt = (-18.0 * PI / 180.0).toFloat()
        val ct = cos(tilt)
        val st = sin(tilt)
        fun orbitPoint(a: Float): Offset {
            val x = ox * cos(a)
            val y = oy * sin(a)
            return Offset(c.x + x * ct - y * st, c.y + x * st + y * ct)
        }
        if (!glow) {
            val path = Path()
            for (i in 0..72) {
                val pt = orbitPoint((2.0 * PI * i / 72.0).toFloat())
                if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            path.close()
            drawPath(
                path,
                color.copy(alpha = 0.28f),
                style = Stroke(1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 10f)))
            )
        }
        val oa = (2.0 * PI * (sec % ORBIT_PERIOD_SEC) / ORBIT_PERIOD_SEC).toFloat()
        val sat = orbitPoint(oa)
        val u = s * 0.036f * (1f + 0.18f * sin(oa))

        // ---------- связь: тонкая линия и пакеты данных
        if (!glow) {
            drawLine(cyan.copy(alpha = 0.10f), sat, c, 1.dp.toPx())
        }
        // вниз: спутник -> центр радара
        for (i in 0 until 3) {
            val up = (ph - 0.07f * i) / 0.36f
            if (up in 0f..1f) dataPacket(sat, c, up, cyan, glow)
        }
        // ответ: центр радара -> спутник
        for (i in 0 until 2) {
            val up = (ph - 0.60f - 0.06f * i) / 0.34f
            if (up in 0f..1f) dataPacket(c, sat, up, color, glow)
        }
        // мягкие кольца там, где пакеты приходят в центр
        for (i in 0 until 3) {
            val age = (ph - (0.36f + 0.07f * i)) / 0.26f
            if (age in 0f..1f) {
                val e = LinearOutSlowInEasing.transform(age)
                val a = (1f - age) * (1f - age)
                drawCircle(
                    color = cyan.copy(alpha = a * (if (glow) 0.85f else 0.65f)),
                    radius = 5.dp.toPx() + r * 0.62f * e,
                    center = c,
                    style = Stroke(((if (glow) 7f else 2.2f) * (0.5f + a)).dp.toPx())
                )
            }
        }

        // вспышка у спутника в момент отправки
        val sendGlow = (1f - ph / 0.2f).coerceIn(0f, 1f)
        if (sendGlow > 0f) {
            drawCircle(cyan.copy(alpha = (if (glow) 0.7f else 0.22f) * sendGlow), u * 2.3f, sat)
        }
        drawSatellite(sat, u, cyan, glow, sec * 2f)

        // ---------- точка местоположения в центре
        val breath = 0.5f + 0.5f * sin(sec * 2f)
        drawCircle(color.copy(alpha = if (glow) 0.85f else 0.28f), (9f + 2.5f * breath).dp.toPx(), c)
        if (!glow) {
            drawCircle(color, 3.6.dp.toPx(), c)
            drawCircle(Color.White, 1.8.dp.toPx(), c)
        }
    }
}

/** Пакет данных: светящаяся точка со шлейфом бежит от [from] к [to], в конце растворяется. */
private fun DrawScope.dataPacket(from: Offset, to: Offset, u: Float, col: Color, glow: Boolean) {
    val fade = sin(PI.toFloat() * u.coerceIn(0f, 1f))
    for (m in 5 downTo 0) {
        val um = u - 0.035f * m
        if (um < 0f) continue
        val e = um * um * (3f - 2f * um)
        val pos = Offset(from.x + (to.x - from.x) * e, from.y + (to.y - from.y) * e)
        val k = 1f - m / 6f
        if (glow) {
            if (m == 0) drawCircle(col.copy(alpha = fade * 0.9f), 7.dp.toPx(), pos)
        } else {
            drawCircle(col.copy(alpha = fade * 0.30f * k), (5.5f * k + 1f).dp.toPx(), pos)
            drawCircle(col.copy(alpha = fade * 0.85f * k), (2.4f * k + 0.6f).dp.toPx(), pos)
            if (m == 0) drawCircle(Color.White.copy(alpha = fade), 1.4.dp.toPx(), pos)
        }
    }
}

/** Спутник: корпус, две солнечные панели с сеткой, антенна-тарелка и мигающий огонёк. */
private fun DrawScope.drawSatellite(c: Offset, u: Float, color: Color, glow: Boolean, blinkPhase: Float) {
    rotate(-18f, c) {
        if (glow) {
            drawCircle(color.copy(alpha = 0.9f), u * 1.6f, c)
            return@rotate
        }
        val panelW = u * 1.9f
        val panelH = u * 0.95f
        val panelC = Color(0xFF2B6BFF)
        for (side in intArrayOf(-1, 1)) {
            val x0 = if (side < 0) c.x - u * 0.62f - panelW else c.x + u * 0.62f
            val top = Offset(x0, c.y - panelH / 2f)
            drawRoundRect(
                Brush.linearGradient(listOf(panelC, Color(0xFF00C2FF)), start = top, end = Offset(top.x + panelW, top.y + panelH)),
                top,
                Size(panelW, panelH),
                CornerRadius(u * 0.08f)
            )
            for (i in 1..3) {
                val gx = x0 + panelW * i / 4f
                drawLine(Color.White.copy(alpha = 0.55f), Offset(gx, top.y), Offset(gx, top.y + panelH), 0.8.dp.toPx())
            }
            drawLine(Color.White.copy(alpha = 0.55f), Offset(x0, c.y), Offset(x0 + panelW, c.y), 0.8.dp.toPx())
            drawRoundRect(Color.White.copy(alpha = 0.8f), top, Size(panelW, panelH), CornerRadius(u * 0.08f), style = Stroke(1.dp.toPx()))
            // штанга панели
            drawLine(Color(0xFFB8C4D6), Offset(c.x + side * u * 0.62f, c.y), Offset(c.x + side * u * 0.62f + side * u * 0.02f, c.y), 1.4.dp.toPx())
        }
        // корпус
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFFE8EEF8), Color(0xFF8D9BB3)), startY = c.y - u * 0.7f, endY = c.y + u * 0.7f),
            Offset(c.x - u * 0.62f, c.y - u * 0.7f),
            Size(u * 1.24f, u * 1.4f),
            CornerRadius(u * 0.2f)
        )
        drawRoundRect(Color(0xFF3B4558), Offset(c.x - u * 0.62f, c.y - u * 0.7f), Size(u * 1.24f, u * 1.4f), CornerRadius(u * 0.2f), style = Stroke(1.dp.toPx()))
        // тарелка-антенна
        drawArc(Color(0xFFDDE6F5), 20f, 140f, false, Offset(c.x - u * 0.5f, c.y + u * 0.45f), Size(u * 1.0f, u * 0.8f), style = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round))
        drawLine(Color(0xFFDDE6F5), Offset(c.x, c.y + u * 0.7f), Offset(c.x, c.y + u * 0.98f), 1.2.dp.toPx())
        // огонёк
        val blink = 0.5f + 0.5f * sin(blinkPhase * 2f)
        drawCircle(Color(0xFFFF3860).copy(alpha = 0.4f + 0.6f * blink), u * 0.12f, Offset(c.x, c.y - u * 0.38f))
    }
}
