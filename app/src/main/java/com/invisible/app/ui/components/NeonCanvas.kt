package com.invisible.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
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

/** Кэш Bluetooth-сцены: ярусы, сферы, руна, Stroke. Строится один раз на размер и цвет. */
private class BtCache(
    val u: Float,
    val w: Float,
    val floorY: Float,
    val tiers: Array<Tier3D>,
    val orb: Sphere3D,
    val mini: Sphere3D,
    val orbR: Float,
    val orbY: Float,
    val rune: Path,
    val runeSide: Stroke,
    val runeFace: Stroke,
    val runeGlow: Stroke,
    val ringWide: Stroke,
    val ringThin: Stroke,
    val ringDepth: Stroke,
    val floorGlow: Brush
)

private fun Density.buildBtCache(w: Float, h: Float, color: Color): BtCache {
    val u = 1.dp.toPx()
    val cx = w / 2f
    val floorY = h * 0.80f
    val thk = h * 0.032f
    val sq = 0.28f
    val tiers = arrayOf(
        Tier3D(cx, floorY, w * 0.40f, sq, thk, Color(0xFF4F6A84), Color(0xFF16222F), Color(0xFF060B11), Color(0xFF2B4058), u),
        Tier3D(cx, floorY - thk * 0.9f, w * 0.28f, sq, thk, Color(0xFF6B88A3), Color(0xFF223446), Color(0xFF080E16), Color(0xFF3A536C), u)
    )
    val orbR = w * 0.17f
    val orbY = tiers[1].topY - orbR * 1.30f
    val s = orbR * 0.40f
    // руна Bluetooth вокруг (0,0): строится один раз, на кадре сдвигается через translate
    val rune = Path().apply {
        moveTo(-s, -s * 0.6f)
        lineTo(s, s * 0.6f)
        lineTo(0f, s * 1.4f)
        lineTo(0f, -s * 1.4f)
        lineTo(s, -s * 0.6f)
        lineTo(-s, s * 0.6f)
    }
    return BtCache(
        u = u, w = w, floorY = floorY, tiers = tiers,
        orb = Sphere3D(orbR, lerp(Color(0xFF223A55), color, 0.40f), color, u),
        mini = Sphere3D(w * 0.032f, lerp(Color(0xFF2A4258), color, 0.55f), color, u),
        orbR = orbR, orbY = orbY, rune = rune,
        runeSide = Stroke(4.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
        runeFace = Stroke(3.6f * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
        runeGlow = Stroke(11f * u, cap = StrokeCap.Round, join = StrokeJoin.Round),
        ringWide = Stroke(12f * u),
        ringThin = Stroke(2f * u),
        ringDepth = Stroke(3f * u),
        floorGlow = Brush.radialGradient(
            listOf(color, Color.Transparent),
            center = Offset(cx, floorY),
            radius = w * 0.5f
        )
    )
}

/** Мини-сфера на орбите вокруг ядра. [front] выбирает полуорбиту (за ядром или перед ним). */
private fun DrawScope.drawBtOrbiters(c: BtCache, t: Float, act: Float, color: Color, front: Boolean) {
    val cx = c.w / 2f
    val orbitRx = c.w * 0.34f
    val orbitRy = c.w * 0.085f
    val orbitY = c.tiers[1].topY - c.orbR * 0.95f
    for (k in 0..2) {
        val ang = t * (0.7f + 0.9f * act) + k * 2.0943952f
        val sn = sin(ang)
        if ((sn >= 0f) != front) continue
        val persp = 0.8f + 0.4f * (0.5f + 0.5f * sn)
        val p = Offset(cx + cos(ang) * orbitRx, orbitY + sn * orbitRy)
        scale(persp, p) {
            c.mini.drawHalo(this, p, 0.25f + 0.45f * act)
            c.mini.draw(this, p, 0.85f, color, 0.35f + 0.5f * act)
        }
    }
}

/**
 * Bluetooth-сцена в псевдо-3D: парящее стеклянное ядро с выдавленной руной на двухъярусной платформе,
 * отражение на крышке, три орбитальных спутника (с правильной глубиной: задние до ядра, передние после)
 * и расходящиеся по полу кольца с «толщиной». Кисти и пути кэшируются в drawWithCache.
 */
@Composable
fun WavesView(active: Boolean, color: Color, modifier: Modifier = Modifier) {
    val clock = frameSeconds()
    val act = animateFloatAsState(if (active) 1f else 0f, tween(600), label = "btAct")
    Spacer(
        modifier = modifier
            .aspectRatio(1f)
            .drawWithCache {
                val c = buildBtCache(size.width, size.height, color)
                onDrawBehind { drawBtScene(c, clock.value, act.value, color) }
            }
    )
}

private fun DrawScope.drawBtScene(c: BtCache, t: Float, act: Float, color: Color) {
    val u = c.u
    val w = c.w
    val cx = w / 2f
    val floorY = c.floorY
    val p = loopPhase(t, 2.6f)
    val pulse = 0.5f + 0.5f * sin(t * 4.2f)

    // свечение на полу
    drawOval(
        brush = c.floorGlow,
        topLeft = Offset(cx - w * 0.5f, floorY - w * 0.18f),
        size = Size(w, w * 0.36f),
        alpha = 0.14f + 0.22f * act
    )

    // кольца на плоскости пола: выходят из-под платформы и расходятся
    if (act > 0.01f) {
        for (k in 0 until 4) {
            val ph = (p + k / 4f) % 1f
            val a = act * (1f - ph) * (1f - ph) * (ph * 6f).coerceAtMost(1f)
            if (a <= 0.01f) continue
            val rr = w * (0.12f + 0.36f * ph)
            val tl = Offset(cx - rr, floorY - rr * 0.28f)
            val sz = Size(rr * 2f, rr * 0.56f)
            val col = neonColor(0.55f + 0.2f * ph)
            drawOval(p3Shade(col, 0.6f).copy(alpha = 0.40f * a), Offset(tl.x, tl.y + 3f * u), sz, style = c.ringDepth)
            drawOval(col.copy(alpha = 0.10f * a), tl, sz, style = c.ringWide)
            drawOval(p3Tint(col, 0.3f).copy(alpha = 0.90f * a), tl, sz, style = c.ringThin)
        }
    }
    // в покое — два мягких «дышащих» кольца
    val idle = 1f - act
    if (idle > 0.01f) {
        for (k in 0..1) {
            val rr = w * (0.44f - 0.07f * k) * (1f + 0.015f * sin(t * 1.6f + k))
            drawOval(
                color.copy(alpha = (0.20f + 0.12f * pulse) * idle),
                Offset(cx - rr, floorY - rr * 0.28f),
                Size(rr * 2f, rr * 0.56f),
                style = c.ringThin
            )
        }
    }

    // задние орбиты → платформа
    drawBtOrbiters(c, t, act, color, false)
    c.tiers[0].draw(this, color, 0.30f + 0.50f * act)
    c.tiers[1].draw(this, color, 0.35f + 0.55f * act)

    // ядро плавает; отражение на верхней крышке
    val bob = sin(t / 3.0f * 6.2831855f) * 3f * u
    val orbC = Offset(cx, c.orbY + bob)
    val r = c.orbR
    run {
        val t1 = c.tiers[1]
        scale(1f, -0.22f, Offset(cx, t1.topY)) {
            c.orb.draw(this, orbC, 0.22f, color, 0.4f)
        }
        drawOval(
            color.copy(alpha = 0.10f + 0.22f * (0.4f + 0.6f * act)),
            Offset(cx - t1.rx * 0.8f, t1.topY - t1.rx * 0.8f * 0.28f),
            Size(t1.rx * 1.6f, t1.rx * 1.6f * 0.28f)
        )
    }
    c.orb.drawHalo(this, orbC, 0.25f + 0.55f * act * (0.6f + 0.4f * pulse))
    c.orb.draw(this, orbC, 1f, color, 0.35f + 0.5f * act)

    // руна: выдавленный объём (слои со смещением вниз-вправо) + светящаяся лицевая грань
    translate(orbC.x, orbC.y) {
        drawPath(c.rune, color.copy(alpha = 0.30f + 0.20f * act), style = c.runeGlow)
        for (i in 6 downTo 1) {
            translate(i * 0.8f * u, i * 0.8f * u) {
                drawPath(c.rune, p3Shade(color, 0.35f + 0.08f * i), style = c.runeSide)
            }
        }
        drawPath(c.rune, Color.White.copy(alpha = 0.78f + 0.22f * act), style = c.runeFace)
    }
    // искра на блике сферы
    val sp = 0.5f + 0.5f * sin(t * 2.4f)
    val sc = Offset(orbC.x - r * 0.38f, orbC.y - r * 0.46f)
    val sl = r * (0.10f + 0.12f * sp)
    drawLine(Color.White.copy(alpha = 0.35f + 0.5f * sp), Offset(sc.x - sl, sc.y), Offset(sc.x + sl, sc.y), 1.2f * u, StrokeCap.Round)
    drawLine(Color.White.copy(alpha = 0.35f + 0.5f * sp), Offset(sc.x, sc.y - sl), Offset(sc.x, sc.y + sl), 1.2f * u, StrokeCap.Round)

    // передние орбиты — поверх ядра
    drawBtOrbiters(c, t, act, color, true)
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
