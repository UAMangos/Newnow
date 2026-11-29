package com.invisible.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Спутник на орбите и наземный радар: между ними бегут пакеты данных
 * (вниз голубые, вверх зелёные). Спутник неспешно плывёт по дуге орбиты.
 */
@Composable
fun SatelliteView(color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "sat")
    val orbit by t.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart),
        label = "satOrbit"
    )
    val packets by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "satPackets"
    )
    val spin by t.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearEasing), RepeatMode.Restart),
        label = "satRadar"
    )

    NeonCanvas(modifier.fillMaxWidth().height(86.dp), 8.dp) { glow ->
        val w = size.width
        val h = size.height

        // орбита: верхняя дуга большого эллипса
        val oc = Offset(w * 0.46f, h * 1.55f)
        val rx = w * 0.46f
        val ry = h * 1.30f
        if (!glow) {
            val steps = 48
            var prev: Offset? = null
            for (i in 0..steps) {
                val a = (-PI * 0.88 + PI * 0.76 * i / steps).toFloat()
                val pt = Offset(oc.x + rx * cos(a), oc.y + ry * sin(a))
                prev?.let {
                    drawLine(color.copy(alpha = 0.35f), it, pt, 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f)))
                }
                prev = pt
            }
        }

        // положение спутника: плавно ходит туда-обратно по дуге
        val a = (-PI / 2.0 + 0.34 * PI * sin(orbit.toDouble())).toFloat()
        val sat = Offset(oc.x + rx * cos(a), oc.y + ry * sin(a))

        // радар на «земле» справа
        val radar = Offset(w * 0.86f, h * 0.80f)
        val rr = 13.dp.toPx()

        // канал связи и пакеты данных
        if (!glow) {
            drawLine(color.copy(alpha = 0.18f), sat, radar, 1.dp.toPx())
        }
        for (k in 0 until 3) {
            val ph = (packets + k / 3f) % 1f
            // вниз: спутник -> радар
            val down = Offset(sat.x + (radar.x - sat.x) * ph, sat.y + (radar.y - sat.y) * ph)
            val da = sin(ph * PI.toFloat())
            drawCircle(Color(0xFF00F3FF).copy(alpha = da * (if (glow) 0.95f else 0.9f)), (if (glow) 6f else 2.6f).dp.toPx(), down)
            // вверх: радар -> спутник, со сдвигом по фазе
            val ph2 = (packets + 0.5f + k / 3f) % 1f
            val up = Offset(radar.x + (sat.x - radar.x) * ph2, radar.y + (sat.y - radar.y) * ph2)
            val ua = sin(ph2 * PI.toFloat())
            drawCircle(Color(0xFF00FF88).copy(alpha = ua * (if (glow) 0.9f else 0.85f)), (if (glow) 5f else 2f).dp.toPx(), up)
        }

        // радар: кольца и вращающийся луч
        drawCircle(color.copy(alpha = if (glow) 0.6f else 0.14f), rr, radar)
        if (!glow) {
            drawCircle(color.copy(alpha = 0.7f), rr, radar, style = Stroke(1.4.dp.toPx()))
            drawCircle(color.copy(alpha = 0.4f), rr * 0.55f, radar, style = Stroke(1.dp.toPx()))
            val bx = radar.x + rr * cos(spin)
            val by = radar.y + rr * sin(spin)
            drawLine(Color.White.copy(alpha = 0.9f), radar, Offset(bx, by), 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(Color.White, 2.dp.toPx(), radar)
        }

        // сам спутник
        drawSatellite(sat, 11.dp.toPx(), color, glow, spin)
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
