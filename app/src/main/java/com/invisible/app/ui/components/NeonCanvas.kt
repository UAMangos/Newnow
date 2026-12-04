package com.invisible.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.NeonGreen
import com.invisible.app.ui.theme.neonColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Холст с неоновым свечением. Рисунок рисуется дважды: мягким слоем (glow = true) и чётким поверх (glow = false).
 * Мягкий слой записывается в Offscreen-слой уменьшенного размера и растягивается обратно с билинейной
 * фильтрацией. Это даёт размытие без RenderEffect: GPU заливает в 9-25 раз меньше пикселей.
 * Свечение, как и раньше, может выходить за границы холста (запас pad = blur).
 */
@Composable
fun NeonCanvas(
    modifier: Modifier = Modifier,
    blur: Dp = 14.dp,
    withGlow: Boolean = true,
    draw: DrawScope.(Boolean) -> Unit
) {
    val k = when {
        blur >= 13.dp -> 5f
        blur >= 10.dp -> 4f
        else -> 3f
    }
    Box(modifier) {
        if (withGlow) {
            val layer = rememberGraphicsLayer().also { it.compositingStrategy = CompositingStrategy.Offscreen }
            Canvas(Modifier.matchParentSize()) {
                val full = size
                if (full.width < 1f || full.height < 1f) return@Canvas
                val pad = blur.toPx()
                val lw = ((full.width + 2f * pad) / k).toInt().coerceAtLeast(1)
                val lh = ((full.height + 2f * pad) / k).toInt().coerceAtLeast(1)
                layer.record(density = this, layoutDirection = layoutDirection, size = IntSize(lw, lh)) {
                    val saved = drawContext.size
                    // пользовательский код видит полный размер холста, а рисуется в уменьшенный слой
                    drawContext.size = full
                    withTransform({
                        scale(1f / k, 1f / k, Offset.Zero)
                        translate(pad, pad)
                    }) { draw(this, true) }
                    drawContext.size = saved
                }
                withTransform({
                    translate(-pad, -pad)
                    scale(k, k, Offset.Zero)
                }) { drawLayer(layer) }
            }
        }
        Canvas(Modifier.matchParentSize()) {
            draw(this, false)
        }
    }
}

private fun lighter(c: Color): Color =
    Color(
        red = c.red + (1f - c.red) * 0.65f,
        green = c.green + (1f - c.green) * 0.65f,
        blue = c.blue + (1f - c.blue) * 0.65f,
        alpha = 1f
    )

/** Радар как на корабле: вращающийся луч и точки-сети. blips: угол в градусах и расстояние 0..1. */
@Composable
fun RadarView(
    active: Boolean,
    blips: List<Pair<Float, Float>>,
    color: Color,
    modifier: Modifier = Modifier
) {
    val clock = frameSeconds()
    val bgBrush = remember { CachedBrush() }
    val sweepBrush = remember { CachedBrush() }
    NeonCanvas(modifier.aspectRatio(1f), 12.dp) { glow ->
        val time = clock.value
        val angle = loopPhase(time, 2.8f) * 360f
        val pulse = loopPhase(time, 1.4f)
        val c = center
        val r = size.minDimension / 2f * 0.95f
        if (!glow) {
            drawCircle(
                bgBrush.get(c.x, c.y, r, color) {
                    Brush.radialGradient(
                        listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0.03f)),
                        center = c,
                        radius = r
                    )
                },
                r,
                c
            )
        }
        val ringW = if (glow) 5.dp.toPx() else 1.6.dp.toPx()
        for (i in 1..4) {
            drawCircle(color.copy(alpha = if (glow) 0.55f else 0.6f), r * i / 4f, c, style = Stroke(ringW))
        }
        if (!glow) {
            drawLine(color.copy(alpha = 0.3f), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.dp.toPx())
            drawLine(color.copy(alpha = 0.3f), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.dp.toPx())
        }
        if (active) {
            rotate(degrees = angle, pivot = c) {
                drawCircle(
                    brush = sweepBrush.get(c.x, c.y, if (glow) 1f else 0f, color) {
                        Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.65f to Color.Transparent,
                            1f to color.copy(alpha = if (glow) 0.9f else 0.65f),
                            center = c
                        )
                    },
                    radius = r,
                    center = c
                )
                drawLine(
                    if (glow) color else lighter(color),
                    c,
                    Offset(c.x + r, c.y),
                    if (glow) 7.dp.toPx() else 2.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        blips.forEach { (deg, frac) ->
            val rad = Math.toRadians(deg.toDouble())
            val p = Offset(
                c.x + (r * frac * cos(rad)).toFloat(),
                c.y + (r * frac * sin(rad)).toFloat()
            )
            val pr = (5f + 5f * pulse).dp.toPx()
            drawCircle(NeonGreen.copy(alpha = if (glow) 0.8f else 0.25f * (1f - pulse)), pr * 1.8f, p)
            if (!glow) drawCircle(Color.White, 2.5.dp.toPx(), p)
            drawCircle(NeonGreen, 4.dp.toPx(), p)
        }
        drawCircle(lighter(color), 3.5.dp.toPx(), c)
    }
}

/** Неоновая Bluetooth-волна: расходящиеся круги и значок в центре. */
@Composable
fun WavesView(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val clock = frameSeconds()
    val path = remember { Path() }
    NeonCanvas(modifier.aspectRatio(1f), 14.dp) { glow ->
        val p = loopPhase(clock.value, 2.6f)
        val c = center
        val maxR = size.minDimension / 2f
        if (active) {
            for (k in 0 until 4) {
                val ph = (p + k / 4f) % 1f
                val col = neonColor(0.55f + 0.2f * ph)
                val a = (1f - ph)
                drawCircle(
                    color = col.copy(alpha = a * if (glow) 0.95f else 0.9f),
                    radius = maxR * ph,
                    center = c,
                    style = Stroke(((if (glow) 8f else 2f) + 3f * a).dp.toPx())
                )
            }
        } else {
            drawCircle(
                color.copy(alpha = 0.5f),
                maxR * 0.5f,
                c,
                style = Stroke(if (glow) 6.dp.toPx() else 2.dp.toPx())
            )
        }
        val s = maxR * 0.17f
        path.rewind()
        path.moveTo(c.x - s, c.y - s * 0.6f)
        path.lineTo(c.x + s, c.y + s * 0.6f)
        path.lineTo(c.x, c.y + s * 1.4f)
        path.lineTo(c.x, c.y - s * 1.4f)
        path.lineTo(c.x + s, c.y - s * 0.6f)
        path.lineTo(c.x - s, c.y + s * 0.6f)
        drawCircle(color.copy(alpha = if (glow) 0.6f else 0.2f), s * 1.9f, c)
        drawPath(
            path,
            if (glow) color else Color.White,
            style = Stroke(
                if (glow) 9.dp.toPx() else 3.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}

/**
 * Сонар как на подводной лодке: широкие мягкие кольца-импульсы, плавный луч-развёртка,
 * сетка и перекрестие. Всё движется непрерывно, без рывков.
 */
@Composable
fun SonarView(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val clock = frameSeconds()
    val bgBrush = remember { CachedBrush() }
    val sweepBrush = remember { CachedBrush() }
    NeonCanvas(modifier.aspectRatio(1f), 12.dp) { glow ->
        val time = clock.value
        val p = loopPhase(time, 3.6f)
        val sweep = loopPhase(time, 5.2f) * 360f
        val c = center
        val r = size.minDimension / 2f * 0.95f
        if (!glow) {
            drawCircle(
                bgBrush.get(c.x, c.y, r, color) {
                    Brush.radialGradient(
                        listOf(color.copy(alpha = 0.20f), Color(0x00000000)),
                        center = c,
                        radius = r
                    )
                },
                r,
                c
            )
            for (i in 1..4) {
                drawCircle(color.copy(alpha = 0.26f), r * i / 4f, c, style = Stroke(1.dp.toPx()))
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
        }
        if (active) {
            rotate(degrees = sweep, pivot = c) {
                // длинный мягкий шлейф луча: много ступеней градиента
                drawCircle(
                    brush = sweepBrush.get(c.x, c.y, if (glow) 1f else 0f, color) {
                        Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.55f to Color.Transparent,
                            0.78f to color.copy(alpha = if (glow) 0.18f else 0.08f),
                            0.93f to color.copy(alpha = if (glow) 0.45f else 0.22f),
                            1f to color.copy(alpha = if (glow) 0.85f else 0.50f),
                            center = c
                        )
                    },
                    radius = r,
                    center = c
                )
            }
            for (k in 0 until 4) {
                val ph = (p + k / 4f) % 1f
                val e = FastOutSlowInEasing.transform(ph)
                val a = (1f - ph) * (1f - ph)
                drawCircle(
                    color = color.copy(alpha = a * 0.95f),
                    radius = r * e,
                    center = c,
                    style = Stroke(((if (glow) 8f else 2.2f) + 3f * a).dp.toPx())
                )
                if (!glow) {
                    drawCircle(
                        Brush.radialGradient(
                            0f to Color.Transparent,
                            0.85f to Color.Transparent,
                            1f to color.copy(alpha = 0.10f * a),
                            center = c,
                            radius = (r * e).coerceAtLeast(1f)
                        ),
                        (r * e).coerceAtLeast(1f),
                        c
                    )
                }
            }
        }
        drawCircle(color.copy(alpha = if (glow) 0.9f else 0.3f), 14.dp.toPx(), c)
        drawCircle(Color.White, 4.dp.toPx(), c)
    }
}

/**
 * Вышка передаёт радиоимпульс к смартфону. onPulse вызывается в момент отправки (для звука).
 * Когда импульс долетает до телефона, значок мягко увеличивается 1.0 -> 1.08 -> 1.0.
 * level 0..4 задаёт силу волн и число зелёных делений на телефоне.
 */
@Composable
fun TowerView(level: Int, color: Color, modifier: Modifier = Modifier, onPulse: () -> Unit = {}) {
    val pulse = remember { Animatable(0f) }
    val phoneScale = remember { Animatable(1f) }
    val flash = remember { Animatable(0f) }
    val latestOnPulse by rememberUpdatedState(onPulse)
    val lv = level.coerceIn(0, 4)

    LaunchedEffect(Unit) {
        while (true) {
            pulse.snapTo(0f)
            flash.snapTo(0f)
            latestOnPulse()
            // импульс идёт к телефону
            pulse.animateTo(1f, tween(1650, easing = CubicBezierEasing(0.30f, 0f, 0.55f, 1f)))
            // долетел: вспышка и «приём сигнала» значком телефона
            launch { flash.animateTo(1f, tween(120)); flash.animateTo(0f, tween(650, easing = FastOutSlowInEasing)) }
            phoneScale.animateTo(1.08f, tween(170, easing = FastOutSlowInEasing))
            phoneScale.animateTo(1f, tween(280, easing = FastOutSlowInEasing))
            pulse.snapTo(0f)
            delay(900)
        }
    }

    NeonCanvas(modifier.fillMaxWidth().height(190.dp), 12.dp) { glow ->
        val w = size.width
        val h = size.height
        val tx = w * 0.16f
        val baseY = h * 0.92f
        val topY = h * 0.2f
        val half = 26.dp.toPx()
        val sw = if (glow) 8.dp.toPx() else 3.dp.toPx()
        val line = if (glow) color else lighter(color)
        // опоры вышки
        drawLine(line, Offset(tx - half, baseY), Offset(tx, topY), sw, cap = StrokeCap.Round)
        drawLine(line, Offset(tx + half, baseY), Offset(tx, topY), sw, cap = StrokeCap.Round)
        for (i in 1..3) {
            val f = i / 4f
            val yy = baseY - (baseY - topY) * f
            val hw = half * (1f - f)
            drawLine(line, Offset(tx - hw, yy), Offset(tx + hw, yy), sw * 0.6f)
        }
        drawCircle(color.copy(alpha = if (glow) 0.9f else 0.3f), 13.dp.toPx(), Offset(tx, topY))
        drawCircle(Color.White, 5.dp.toPx(), Offset(tx, topY))

        // телефон: центр и размеры
        val phoneX = w * 0.84f
        val pw = 36.dp.toPx()
        val ph2 = 64.dp.toPx()
        val py = topY + 6.dp.toPx()
        val phoneC = Offset(phoneX, py + ph2 / 2f)

        // радиоволна от вышки к телефону: несколько дуг-фронтов и яркий «пакет» впереди
        val p = pulse.value
        val maxR = phoneX - pw / 2f - tx - 2.dp.toPx()
        if (p > 0f && p < 1f) {
            val aim = Math.atan2((phoneC.y - topY).toDouble(), (phoneX - tx).toDouble()).toFloat()
            val strength = 0.45f + 0.14f * lv
            for (k in 0 until 4) {
                val rp = p - k * 0.07f
                if (rp <= 0f) continue
                val rad = maxR * rp
                val fade = 1f - ((rp - 0.88f) / 0.12f).coerceIn(0f, 1f)
                val alpha = (1f - 0.22f * k) * strength * fade
                drawArc(
                    color = neonColor(0.6f + 0.15f * rp).copy(alpha = alpha.coerceIn(0f, 1f)),
                    startAngle = -38f,
                    sweepAngle = 76f,
                    useCenter = false,
                    topLeft = Offset(tx - rad, topY - rad),
                    size = Size(rad * 2f, rad * 2f),
                    style = Stroke(((if (glow) 5f else 1.2f) + lv * 0.8f).dp.toPx(), cap = StrokeCap.Round)
                )
            }
            val head = Offset(tx + maxR * p * cos(aim), topY + maxR * p * sin(aim))
            drawCircle(NeonGreen.copy(alpha = if (glow) 0.9f else 0.35f), 9.dp.toPx(), head)
            if (!glow) drawCircle(Color.White, 3.dp.toPx(), head)
        }

        // вспышка приёма вокруг телефона
        val fl = flash.value
        if (fl > 0f) {
            drawCircle(
                NeonGreen.copy(alpha = fl * (if (glow) 0.9f else 0.6f)),
                (34f + 26f * (1f - fl)).dp.toPx(),
                phoneC,
                style = Stroke((2f + 4f * fl).dp.toPx())
            )
        }

        // телефон, который «принимает» сигнал: масштаб 1.0 -> 1.08 -> 1.0
        scale(phoneScale.value, phoneC) {
            drawRoundRect(
                color = line,
                topLeft = Offset(phoneX - pw / 2f, py),
                size = Size(pw, ph2),
                cornerRadius = CornerRadius(8.dp.toPx()),
                style = Stroke(if (glow) 7.dp.toPx() else 2.5.dp.toPx())
            )
            for (i in 0 until 4) {
                val bh = (6 + i * 5).dp.toPx()
                val bx = phoneX - 12.dp.toPx() + i * 8.dp.toPx()
                val on = i < lv
                drawLine(
                    color = if (on) NeonGreen else color.copy(alpha = if (glow) 0f else 0.25f),
                    start = Offset(bx, py + ph2 - 10.dp.toPx()),
                    end = Offset(bx, py + ph2 - 10.dp.toPx() - bh),
                    strokeWidth = 4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}
