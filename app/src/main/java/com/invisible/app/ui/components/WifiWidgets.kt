package com.invisible.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.invisible.app.data.system.NetKind
import com.invisible.app.data.system.WifiTools
import com.invisible.app.ui.theme.NeonGreen
import com.invisible.app.ui.theme.NeonRed
import com.invisible.app.ui.theme.neonColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Цвет уровня сигнала: зелёный лучше -60 dBm, оранжевый -60..-75, красный хуже -75. */
fun signalColor(rssi: Int): Color = when {
    rssi > -60 -> NeonGreen
    rssi >= -75 -> Color(0xFFFF9F1A)
    else -> NeonRed
}

/** Четыре полоски уровня сигнала, закрашенные цветом по силе сигнала. */
@Composable
fun SignalBars(rssi: Int, modifier: Modifier = Modifier) {
    val filled = WifiTools.barsFromRssi(rssi)
    val color = signalColor(rssi)
    Canvas(modifier.size(width = 26.dp, height = 18.dp)) {
        val bw = size.width / 7f
        for (i in 0 until 4) {
            val h = size.height * (0.30f + 0.70f * (i + 1) / 4f)
            val x = i * bw * 1.75f
            drawRoundRect(
                color = if (i < filled) color else Color.White.copy(alpha = 0.18f),
                topLeft = Offset(x, size.height - h),
                size = Size(bw, h),
                cornerRadius = CornerRadius(bw * 0.35f)
            )
        }
    }
}

/** Плавная центральная анимация: от значка Wi-Fi расходятся радиоволны. */
@Composable
fun WifiWavesView(color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "wifiWaves")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart),
        label = "wifiWavesPhase"
    )
    NeonCanvas(modifier.fillMaxWidth().height(170.dp), 12.dp) { glow ->
        val base = Offset(size.width / 2f, size.height * 0.80f)
        val maxR = size.height * 0.74f
        for (k in 0 until 4) {
            val ph = (p + k / 4f) % 1f
            val e = FastOutSlowInEasing.transform(ph)
            val a = (1f - ph) * (1f - ph)
            val rad = maxR * e
            val col = neonColor(0.45f + 0.25f * ph)
            val w = (if (glow) 9f else 2.5f) + 3f * a
            drawArc(
                color = col.copy(alpha = a * (if (glow) 0.9f else 0.85f)),
                startAngle = -140f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(base.x - rad, base.y - rad),
                size = Size(rad * 2f, rad * 2f),
                style = Stroke(w.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        // центральная точка со свечением и «дыханием»
        val breath = 0.5f + 0.5f * sin(p * 2f * PI.toFloat())
        drawCircle(color.copy(alpha = if (glow) 0.9f else 0.30f), (14f + 4f * breath).dp.toPx(), base)
        if (!glow) drawCircle(Color.White, 4.5.dp.toPx(), base)
    }
}

/** Стилизованное распространение радиоволн от источника (роутера) слева направо. */
@Composable
fun RadioWaveSource(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "radioWave")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart),
        label = "radioWavePhase"
    )
    val ripple by t.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "radioWaveRipple"
    )
    NeonCanvas(modifier.fillMaxWidth().height(190.dp), 12.dp) { glow ->
        val src = Offset(size.width * 0.14f, size.height * 0.5f)
        val maxR = size.width * 0.80f
        val spread = 62f

        if (active) {
            // волновые фронты: дуги с лёгкой «рябью» и мягким затуханием
            for (k in 0 until 5) {
                val ph = (p + k / 5f) % 1f
                val e = FastOutSlowInEasing.transform(ph)
                val rad = maxR * e
                if (rad < 4.dp.toPx()) continue
                val a = (1f - ph) * (1f - ph)
                val col = neonColor(0.5f + 0.3f * ph)
                val path = Path()
                var first = true
                var deg = -spread
                while (deg <= spread + 0.01f) {
                    val ar = deg * PI.toFloat() / 180f
                    val wob = 3.dp.toPx() * a * sin(ar * 7f + ripple + k)
                    val r = rad + wob
                    val pt = Offset(src.x + r * cos(ar), src.y + r * sin(ar))
                    if (first) {
                        path.moveTo(pt.x, pt.y)
                        first = false
                    } else {
                        path.lineTo(pt.x, pt.y)
                    }
                    deg += 4f
                }
                drawPath(
                    path,
                    col.copy(alpha = a * (if (glow) 0.95f else 0.9f)),
                    style = Stroke(((if (glow) 9f else 2.4f) + 3f * a).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
            if (!glow) {
                // мягкая заливка сектора вслед за волнами
                drawCircle(
                    Brush.radialGradient(
                        0f to color.copy(alpha = 0.16f),
                        1f to Color.Transparent,
                        center = src,
                        radius = maxR * 0.9f
                    ),
                    maxR * 0.9f,
                    src
                )
            }
        }

        // источник: роутер с двумя антеннами
        drawRouterGlyph(src, 34.dp.toPx(), if (glow) color else Color.White, if (glow) 7.dp.toPx() else 2.6.dp.toPx())
        drawCircle(color.copy(alpha = if (glow) 0.8f else 0.22f), 20.dp.toPx(), src)
    }
}

/** Импульсы расходятся от иконки телефона по сети; найденные узлы вспыхивают точками. */
@Composable
fun LanPulseView(
    active: Boolean,
    nodes: List<Pair<Float, Float>>,
    color: Color,
    modifier: Modifier = Modifier
) {
    val t = rememberInfiniteTransition(label = "lanPulse")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "lanPulsePhase"
    )
    NeonCanvas(modifier.fillMaxWidth().height(230.dp), 12.dp) { glow ->
        val c = center
        val maxR = size.minDimension / 2f * 0.96f
        if (active) {
            for (k in 0 until 3) {
                val ph = (p + k / 3f) % 1f
                val e = FastOutSlowInEasing.transform(ph)
                val a = (1f - ph) * (1f - ph)
                drawCircle(
                    color = neonColor(0.5f + 0.2f * ph).copy(alpha = a * (if (glow) 0.95f else 0.9f)),
                    radius = maxR * e,
                    center = c,
                    style = Stroke(((if (glow) 8f else 2.2f) + 3f * a).dp.toPx())
                )
            }
        } else {
            drawCircle(color.copy(alpha = 0.25f), maxR * 0.5f, c, style = Stroke(1.4.dp.toPx()))
        }
        // найденные узлы
        for ((deg, frac) in nodes) {
            val ar = deg * PI.toFloat() / 180f
            val pos = Offset(c.x + maxR * frac * cos(ar), c.y + maxR * frac * sin(ar))
            drawLine(color.copy(alpha = if (glow) 0f else 0.22f), c, pos, 1.dp.toPx())
            drawCircle(NeonGreen.copy(alpha = if (glow) 0.8f else 0.30f), 9.dp.toPx(), pos)
            if (!glow) drawCircle(Color.White, 2.6.dp.toPx(), pos)
            drawCircle(NeonGreen, 4.dp.toPx(), pos)
        }
        // телефон по центру
        drawCircle(color.copy(alpha = if (glow) 0.9f else 0.25f), 26.dp.toPx(), c)
        val w = 20.dp.toPx()
        val h = 34.dp.toPx()
        drawRoundRect(
            if (glow) color else Color.White,
            Offset(c.x - w / 2f, c.y - h / 2f),
            Size(w, h),
            CornerRadius(5.dp.toPx()),
            style = Stroke(if (glow) 6.dp.toPx() else 2.4.dp.toPx())
        )
        drawLine(
            if (glow) color else Color.White,
            Offset(c.x - 3.dp.toPx(), c.y + h * 0.33f),
            Offset(c.x + 3.dp.toPx(), c.y + h * 0.33f),
            if (glow) 5.dp.toPx() else 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

/** Значок устройства по типу: роутер, смартфон, ноутбук, гаджет, ТВ, принтер. */
@Composable
fun DeviceIcon(kind: NetKind, color: Color, size: Dp = 40.dp) {
    Canvas(Modifier.width(size).height(size)) {
        val c = center
        val s = this.size.minDimension
        val sw = (s * 0.075f).coerceAtLeast(1.6f)
        when (kind) {
            NetKind.Router, NetKind.Repeater -> drawRouterGlyph(c, s * 0.95f, color, sw)
            NetKind.Phone, NetKind.Hotspot -> {
                val w = s * 0.46f
                val h = s * 0.80f
                drawRoundRect(color, Offset(c.x - w / 2f, c.y - h / 2f), Size(w, h), CornerRadius(s * 0.09f), style = Stroke(sw))
                drawLine(color, Offset(c.x - w * 0.18f, c.y + h * 0.36f), Offset(c.x + w * 0.18f, c.y + h * 0.36f), sw, cap = StrokeCap.Round)
                if (kind == NetKind.Hotspot) {
                    for (i in 1..2) {
                        val r = s * 0.13f * i + s * 0.12f
                        drawArc(
                            color, -60f, 120f, false,
                            Offset(c.x + w * 0.5f - r, c.y - h * 0.15f - r), Size(r * 2f, r * 2f),
                            style = Stroke(sw * 0.8f, cap = StrokeCap.Round)
                        )
                    }
                }
            }
            NetKind.Computer -> {
                val w = s * 0.78f
                val h = s * 0.48f
                drawRoundRect(color, Offset(c.x - w / 2f, c.y - h * 0.85f), Size(w, h), CornerRadius(s * 0.05f), style = Stroke(sw))
                drawLine(color, Offset(c.x - w * 0.62f, c.y + h * 0.42f), Offset(c.x + w * 0.62f, c.y + h * 0.42f), sw * 1.2f, cap = StrokeCap.Round)
            }
            NetKind.Gadget -> {
                // наушники
                val r = s * 0.34f
                drawArc(color, 180f, 180f, false, Offset(c.x - r, c.y - r * 1.15f), Size(r * 2f, r * 2f), style = Stroke(sw, cap = StrokeCap.Round))
                drawRoundRect(color, Offset(c.x - r - s * 0.07f, c.y - r * 0.15f), Size(s * 0.16f, s * 0.30f), CornerRadius(s * 0.05f), style = Stroke(sw))
                drawRoundRect(color, Offset(c.x + r - s * 0.09f, c.y - r * 0.15f), Size(s * 0.16f, s * 0.30f), CornerRadius(s * 0.05f), style = Stroke(sw))
            }
            NetKind.Tv -> {
                val w = s * 0.82f
                val h = s * 0.52f
                drawRoundRect(color, Offset(c.x - w / 2f, c.y - h * 0.8f), Size(w, h), CornerRadius(s * 0.05f), style = Stroke(sw))
                drawLine(color, Offset(c.x - w * 0.22f, c.y + h * 0.62f), Offset(c.x + w * 0.22f, c.y + h * 0.62f), sw, cap = StrokeCap.Round)
            }
            NetKind.Printer -> {
                val w = s * 0.74f
                drawRoundRect(color, Offset(c.x - w / 2f, c.y - s * 0.12f), Size(w, s * 0.36f), CornerRadius(s * 0.06f), style = Stroke(sw))
                drawRect(color, Offset(c.x - w * 0.28f, c.y - s * 0.40f), Size(w * 0.56f, s * 0.28f), style = Stroke(sw))
                drawRect(color, Offset(c.x - w * 0.28f, c.y + s * 0.12f), Size(w * 0.56f, s * 0.26f), style = Stroke(sw))
            }
            NetKind.Unknown -> {
                drawCircle(color, s * 0.34f, c, style = Stroke(sw))
                drawCircle(color, sw * 0.8f, Offset(c.x, c.y + s * 0.12f))
                drawLine(color, Offset(c.x, c.y - s * 0.16f), Offset(c.x, c.y + s * 0.02f), sw, cap = StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawRouterGlyph(c: Offset, s: Float, color: Color, sw: Float) {
    val w = s * 0.78f
    val h = s * 0.28f
    val top = c.y + s * 0.04f
    drawRoundRect(color, Offset(c.x - w / 2f, top), Size(w, h), CornerRadius(h * 0.3f), style = Stroke(sw))
    drawCircle(color, sw * 0.6f, Offset(c.x - w * 0.28f, top + h / 2f))
    drawCircle(color, sw * 0.6f, Offset(c.x - w * 0.10f, top + h / 2f))
    drawLine(color, Offset(c.x - w * 0.32f, top), Offset(c.x - w * 0.40f, top - s * 0.34f), sw, cap = StrokeCap.Round)
    drawLine(color, Offset(c.x + w * 0.32f, top), Offset(c.x + w * 0.40f, top - s * 0.34f), sw, cap = StrokeCap.Round)
}
