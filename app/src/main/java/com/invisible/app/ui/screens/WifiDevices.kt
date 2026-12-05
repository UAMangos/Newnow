package com.invisible.app.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.components.HexPrism3D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Четыре устройства для разделов Wi-Fi и «Кто в моей сети».
 *
 *  Wi-Fi, первое сканирование ........ «Радар-маяк»: кристалл на подставке, спит приглушённо, при поиске
 *                                       оживает: вращающиеся антенны, луч, волны, столбики сигнала.
 *  Wi-Fi, «сканировать ещё раз» ....... «Боевая радар-станция»: броня, быстрая тарелка, шестиугольные волны, захват цели.
 *  Кто в сети, первый поиск .......... «Дрон-сфера»: парящая сфера с глазом, кольца, лучи к найденным устройствам.
 *  Кто в сети, «дополнительный поиск» . «Неоновая медуза»: купол мягко пульсирует, щупальца тянутся к узлам сети и ощупывают их.
 *
 * Все устройства рисуются на Canvas. [scanning] = false: спокойный сон; true: пробуждение и анимация (5 секунд).
 */

private const val DEV_TAU = (2.0 * PI).toFloat()

private val devPath = Path()

/** Одна призма на все узлы медузы (кэш по плотности экрана): ничего не создаётся в кадре. */
private var jellyPrismCache: HexPrism3D? = null

private fun jellyPrism(u: Float): HexPrism3D {
    val cur = jellyPrismCache
    if (cur != null && cur.u == u) return cur
    val created = HexPrism3D(u)
    jellyPrismCache = created
    return created
}
private val devPath2 = Path()

private fun frac(x: Float): Float = x - floor(x)

private fun smooth01(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun hash01(n: Int): Float {
    var x = n * 374761393
    x = (x xor (x ushr 13)) * 1274126177.toInt()
    x = x xor (x ushr 16)
    return (x and 0xFFFF) / 65535f
}

/** Шестиугольник (плоский, сжатый по вертикали на [squash]) в заданный путь. */
private fun hexPath(cx: Float, cy: Float, r: Float, squash: Float, p: Path) {
    p.reset()
    for (j in 0..5) {
        val a = j * DEV_TAU / 6f
        val x = cx + cos(a) * r
        val y = cy + sin(a) * r * squash
        if (j == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
}

@Composable
private fun rememberDevClock(): State<Float> {
    val s = remember { mutableStateOf(0f) }
    LaunchedEffect(Unit) {
        var start = -1L
        while (true) {
            withFrameNanos { now ->
                if (start < 0L) start = now
                s.value = (now - start) / 1_000_000_000f
            }
        }
    }
    return s
}

/**
 * Общая основа: [ext] плавно растёт 0→1 при пробуждении, [t] — часы в секундах, [st] — секунды с начала сканирования.
 */
@Composable
private fun DeviceCanvas(
    scanning: Boolean,
    baseHeight: Dp,
    modifier: Modifier,
    render: DrawScope.(Float, Float, Float) -> Unit
) {
    val ext = animateFloatAsState(
        targetValue = if (scanning) 1f else 0f,
        animationSpec = tween(1100, easing = FastOutSlowInEasing),
        label = "devExt"
    )
    val clock = rememberDevClock()
    val startAt = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(scanning) {
        if (scanning) startAt.floatValue = clock.value
    }
    Canvas(modifier.fillMaxWidth().height(baseHeight)) {
        val t = clock.value
        this.render(ext.value, t, (t - startAt.floatValue).coerceAtLeast(0f))
    }
}

@Composable
internal fun WifiBeaconDevice(
    scanning: Boolean,
    color: Color,
    color2: Color,
    modifier: Modifier = Modifier,
    baseHeight: Dp = 290.dp
) = DeviceCanvas(scanning, baseHeight, modifier) { e, t, s -> drawBeacon(e, t, s, color, color2) }

@Composable
internal fun WifiWarStationDevice(
    scanning: Boolean,
    color: Color,
    color2: Color,
    modifier: Modifier = Modifier,
    baseHeight: Dp = 290.dp
) = DeviceCanvas(scanning, baseHeight, modifier) { e, t, s -> drawWarStation(e, t, s, color, color2) }

@Composable
internal fun LanOrbDevice(
    scanning: Boolean,
    color: Color,
    color2: Color,
    modifier: Modifier = Modifier,
    baseHeight: Dp = 290.dp
) = DeviceCanvas(scanning, baseHeight, modifier) { e, t, s -> drawOrb(e, t, s, color, color2) }

@Composable
internal fun LanJellyfishDevice(
    scanning: Boolean,
    color: Color,
    color2: Color,
    modifier: Modifier = Modifier,
    baseHeight: Dp = 290.dp
) = DeviceCanvas(scanning, baseHeight, modifier) { e, t, s -> drawJellyfish(e, t, s, color, color2) }

// ============================================================================
//  1. Радар-маяк
// ============================================================================

private fun DrawScope.drawBeacon(ext: Float, t: Float, st: Float, color: Color, color2: Color) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val pw = w * 0.46f
    val ph = pw * 0.28f
    val baseY = h * 0.80f
    val thk = h * 0.045f
    val floorC = Offset(cx, baseY + ph / 2f)
    val breath = 0.5f - 0.5f * cos(t / 4f * DEV_TAU)
    val glowK = 0.30f + 0.70f * ext
    val sq = 0.30f

    // свечение пола
    drawOval(
        Brush.radialGradient(
            listOf(color.copy(alpha = 0.10f + 0.18f * ext), Color.Transparent),
            center = floorC,
            radius = pw * 1.1f
        ),
        Offset(cx - pw * 1.1f, floorC.y - ph),
        Size(pw * 2.2f, ph * 2f)
    )
    // волны по полу и вращающийся луч
    if (ext > 0.01f) {
        for (k in 0..3) {
            val tt = frac(t / 2.6f + k / 4f)
            val rr = pw * (0.55f + 0.75f * tt)
            val a = ext * (1f - tt) * (1f - tt) * (tt * 6f).coerceAtMost(1f)
            if (a > 0.01f) {
                val tl = Offset(cx - rr, floorC.y - rr * sq)
                val sz = Size(rr * 2f, rr * 2f * sq)
                drawOval(color.copy(alpha = 0.10f * a), tl, sz, style = Stroke(10f * u))
                drawOval(color.copy(alpha = 0.75f * a), tl, sz, style = Stroke(1.8f * u))
            }
        }
        scale(1f, sq, floorC) {
            rotate((t * 70f) % 360f, floorC) {
                drawCircle(
                    Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.78f to Color.Transparent,
                        1f to color.copy(alpha = 0.50f * ext),
                        center = floorC
                    ),
                    pw * 0.95f,
                    floorC
                )
            }
        }
    }

    // подставка
    drawOval(Color(0xFF05090F), Offset(cx - pw / 2f, baseY + thk), Size(pw, ph))
    drawRect(
        Brush.horizontalGradient(
            listOf(Color(0xFF0A121C), Color(0xFF2B4058), Color(0xFF0A121C)),
            startX = cx - pw / 2f,
            endX = cx + pw / 2f
        ),
        Offset(cx - pw / 2f, baseY + ph / 2f),
        Size(pw, thk)
    )
    drawOval(
        Brush.verticalGradient(listOf(Color(0xFF4A6279), Color(0xFF1C2C40)), startY = baseY, endY = baseY + ph),
        Offset(cx - pw / 2f, baseY),
        Size(pw, ph)
    )
    drawOval(color.copy(alpha = 0.25f + 0.55f * glowK), Offset(cx - pw / 2f, baseY), Size(pw, ph), style = Stroke(1.5f * u))
    drawOval(Color.Black.copy(alpha = 0.45f), Offset(cx - pw * 0.26f, baseY + ph * 0.22f), Size(pw * 0.52f, ph * 0.56f))
    drawOval(
        color.copy(alpha = ((0.12f + 0.40f * glowK) * (0.75f + 0.25f * breath)).coerceIn(0f, 1f)),
        Offset(cx - pw * 0.26f, baseY + ph * 0.22f),
        Size(pw * 0.52f, ph * 0.56f),
        style = Stroke(1.6f * u)
    )

    // кристалл
    val r0 = pw * 0.16f
    val bob = sin(t / 3.2f * DEV_TAU) * h * 0.012f * (1f - 0.5f * ext)
    val cyc = baseY + ph * 0.5f - h * 0.20f - h * 0.07f * ext + bob
    val c = Offset(cx, cyc)
    val doneK = smooth01((st - 4.2f) / 0.4f) * (1f - smooth01((st - 4.7f) / 0.3f))
    val glow = ((0.18f + 0.30f * breath) * (1f - ext) + ext * (0.60f + 0.20f * sin(t * 4f)) + 0.35f * doneK).coerceIn(0f, 1f)

    // луч вверх и дуги «Wi-Fi» над кристаллом
    if (ext > 0.01f) {
        val p = devPath
        p.reset()
        p.moveTo(cx - r0 * 0.25f, cyc - r0 * 1.2f)
        p.lineTo(cx + r0 * 0.25f, cyc - r0 * 1.2f)
        p.lineTo(cx + r0 * 1.7f, 0f)
        p.lineTo(cx - r0 * 1.7f, 0f)
        p.close()
        drawPath(
            p,
            Brush.verticalGradient(
                listOf(color.copy(alpha = 0.22f * ext), Color.Transparent),
                startY = cyc - r0 * 1.2f,
                endY = 0f
            )
        )
        for (k in 0..2) {
            val rad = r0 * (2.2f + 0.85f * k)
            val pl = 0.5f + 0.5f * sin(DEV_TAU * (t / 1.5f - k * 0.22f))
            val pulse = pl * pl
            val a = ext * (0.20f + 0.80f * pulse)
            val tl = Offset(cx - rad, cyc - rad)
            val sz = Size(2f * rad, 2f * rad)
            drawArc(color.copy(alpha = 0.10f * a), -135f, 90f, false, tl, sz, style = Stroke(10f * u, cap = StrokeCap.Round))
            drawArc(
                lightenColor(color, 0.2f * pulse).copy(alpha = 0.85f * a),
                -135f, 90f, false, tl, sz,
                style = Stroke(2.6f * u, cap = StrokeCap.Round)
            )
        }
    }

    val pTop = Offset(cx, cyc - r0 * 1.25f)
    val pUr = Offset(cx + r0, cyc - r0 * 0.45f)
    val pLr = Offset(cx + r0 * 0.8f, cyc + r0 * 0.6f)
    val pBot = Offset(cx, cyc + r0 * 1.25f)
    val pLl = Offset(cx - r0 * 0.8f, cyc + r0 * 0.6f)
    val pUl = Offset(cx - r0, cyc - r0 * 0.45f)
    val gem = devPath
    gem.reset()
    gem.moveTo(pTop.x, pTop.y)
    gem.lineTo(pUr.x, pUr.y)
    gem.lineTo(pLr.x, pLr.y)
    gem.lineTo(pBot.x, pBot.y)
    gem.lineTo(pLl.x, pLl.y)
    gem.lineTo(pUl.x, pUl.y)
    gem.close()
    drawPath(gem, Color(0xFF0B1420))
    val k = 0.35f + 0.65f * glow
    fun facet(a: Offset, b: Offset, col: Color) {
        val p = devPath2
        p.reset()
        p.moveTo(a.x, a.y)
        p.lineTo(b.x, b.y)
        p.lineTo(c.x, c.y)
        p.close()
        drawPath(p, col)
    }
    facet(pTop, pUl, lightenColor(color, 0.35f).copy(alpha = 0.55f * k))
    facet(pTop, pUr, lightenColor(color, 0.15f).copy(alpha = 0.45f * k))
    facet(pUr, pLr, darkenColor(color, 0.30f).copy(alpha = 0.60f * k))
    facet(pLr, pBot, darkenColor(color, 0.45f).copy(alpha = 0.65f * k))
    facet(pBot, pLl, darkenColor(color, 0.35f).copy(alpha = 0.60f * k))
    facet(pLl, pUl, color.copy(alpha = 0.50f * k))
    drawCircle(
        Brush.radialGradient(
            listOf(lightenColor(color, 0.5f).copy(alpha = 0.85f * glow), color.copy(alpha = 0.25f * glow), Color.Transparent),
            center = c,
            radius = r0 * 1.5f
        ),
        r0 * 1.5f,
        c
    )
    drawPath(gem, color.copy(alpha = 0.45f + 0.45f * glowK), style = Stroke(1.4f * u))
    if (doneK > 0.01f) {
        drawCircle(color.copy(alpha = 0.5f * doneK), r0 * (1.8f + 3f * (1f - doneK)), c, style = Stroke(2f * u))
    }

    // орбита и вращающиеся антенны-тарелки
    val rx = r0 * 2.3f
    val ry = r0 * 0.62f
    drawOval(color.copy(alpha = 0.10f + 0.22f * ext), Offset(cx - rx, cyc - ry), Size(2f * rx, 2f * ry), style = Stroke(1.2f * u))
    for (kk in 0..1) {
        val ang = t * (0.35f + 1.9f * ext) + kk * PI.toFloat()
        val pos = Offset(cx + cos(ang) * rx, cyc + sin(ang) * ry)
        val depth = 0.55f + 0.45f * (0.5f + 0.5f * sin(ang))
        if (ext < 0.99f) {
            drawCircle(lightenColor(color, 0.4f).copy(alpha = (1f - ext) * 0.6f * depth), 2.4f * u, pos)
        }
        if (ext > 0.05f) {
            val rod = r0 * 0.95f * ext
            val tip = Offset(pos.x, pos.y - rod)
            drawLine(Color(0xFF8FA9C2).copy(alpha = depth), pos, tip, 2.2f * u, StrokeCap.Round)
            val d = r0 * 0.42f * ext
            val ctr = Offset(tip.x, tip.y - d * 0.85f)
            drawArc(
                lightenColor(color, 0.3f).copy(alpha = depth),
                15f, 150f, false,
                Offset(ctr.x - d, ctr.y - d),
                Size(2f * d, 2f * d),
                style = Stroke(2.6f * u, cap = StrokeCap.Round)
            )
            val feed = Offset(ctr.x, ctr.y + d * 0.15f)
            drawCircle(
                Brush.radialGradient(listOf(color2.copy(alpha = 0.9f * depth * ext), Color.Transparent), center = feed, radius = 9f * u),
                9f * u,
                feed
            )
        }
    }

    // столбики уровня сигнала
    val bw = 7f * u
    val gap = 4f * u
    val x0 = w * 0.80f
    val yb = baseY + ph * 0.55f
    for (i in 0..4) {
        val bh = (14f + 11f * i) * u
        val fill = ext * smooth01((st - 0.9f - i * 0.6f) / 0.5f) * (0.88f + 0.12f * sin(t * 3f + i))
        val x = x0 + i * (bw + gap)
        drawRoundRect(color.copy(alpha = 0.12f), Offset(x, yb - bh), Size(bw, bh), CornerRadius(2f * u))
        if (fill > 0.01f) {
            val fh = bh * fill
            drawRoundRect(
                androidx.compose.ui.graphics.lerp(color, color2, i / 4f).copy(alpha = 0.9f),
                Offset(x, yb - fh),
                Size(bw, fh),
                CornerRadius(2f * u)
            )
        }
    }
}

// ============================================================================
//  2. Боевая радар-станция
// ============================================================================

private fun DrawScope.drawWarStation(ext: Float, t: Float, st: Float, color: Color, color2: Color) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val gy = h * 0.86f
    val hw = w * 0.30f
    val hh = h * 0.12f
    val hot = 0.25f + 0.75f * ext
    val gc = Offset(cx, gy - hh * 0.2f)

    // свечение пола, шестиугольные ударные волны и два вращающихся луча
    drawOval(
        Brush.radialGradient(listOf(color.copy(alpha = 0.12f + 0.25f * ext), Color.Transparent), center = Offset(cx, gy), radius = hw * 1.5f),
        Offset(cx - hw * 1.5f, gy - hh * 0.9f),
        Size(hw * 3f, hh * 1.8f)
    )
    if (ext > 0.01f) {
        for (k in 0..4) {
            val tt = frac(t / 1.5f + k / 5f)
            val r = hw * (0.5f + 1.2f * tt)
            val a = ext * (1f - tt) * (tt * 8f).coerceAtMost(1f)
            if (a > 0.01f) {
                hexPath(gc.x, gc.y, r, 0.30f, devPath)
                drawPath(devPath, color.copy(alpha = 0.12f * a), style = Stroke(9f * u))
                drawPath(devPath, color2.copy(alpha = 0.85f * a), style = Stroke(2f * u))
            }
        }
        scale(1f, 0.30f, gc) {
            rotate((t * 210f) % 360f, gc) {
                drawCircle(
                    Brush.sweepGradient(0f to Color.Transparent, 0.70f to Color.Transparent, 1f to color.copy(alpha = 0.75f * ext), center = gc),
                    hw * 1.45f,
                    gc
                )
            }
            rotate((t * 210f + 180f) % 360f, gc) {
                drawCircle(
                    Brush.sweepGradient(0f to Color.Transparent, 0.75f to Color.Transparent, 1f to color2.copy(alpha = 0.60f * ext), center = gc),
                    hw * 1.45f,
                    gc
                )
            }
        }
    }

    // шипы-антенны на крыше корпуса
    for (i in 0..6) {
        val fx = i / 6f
        val x = cx - hw * 0.72f + fx * hw * 1.44f
        val len = h * (0.10f + 0.06f * hash01(i + 5)) * ext * (0.85f + 0.15f * sin(t * 10f + i))
        if (len > 2f * u) {
            val p = devPath
            p.reset()
            p.moveTo(x - 3.5f * u, gy - hh)
            p.lineTo(x + 3.5f * u, gy - hh)
            p.lineTo(x + (fx - 0.5f) * 16f * u, gy - hh - len)
            p.close()
            drawPath(p, Color(0xFF1B1D26))
            drawPath(p, (if (i % 2 == 0) color else color2).copy(alpha = 0.55f), style = Stroke(1.2f * u))
            val tip = Offset(x + (fx - 0.5f) * 16f * u, gy - hh - len)
            val fl = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 11f + i * 1.9f))
            drawCircle(
                Brush.radialGradient(listOf((if (i % 2 == 0) color else color2).copy(alpha = 0.9f * ext * fl), Color.Transparent), center = tip, radius = 9f * u),
                9f * u,
                tip
            )
            drawCircle(Color.White.copy(alpha = 0.7f * ext * fl), 1.8f * u, tip)
        }
    }

    // корпус: трапеция с броней и предупреждающими полосами
    val hull = devPath
    hull.reset()
    hull.moveTo(cx - hw, gy)
    hull.lineTo(cx + hw, gy)
    hull.lineTo(cx + hw * 0.72f, gy - hh)
    hull.lineTo(cx - hw * 0.72f, gy - hh)
    hull.close()
    drawPath(hull, Brush.verticalGradient(listOf(Color(0xFF2E1823), Color(0xFF0B070D)), startY = gy - hh, endY = gy))
    drawPath(hull, color.copy(alpha = 0.35f + 0.5f * hot), style = Stroke(1.8f * u))
    val sh = hh * 0.24f
    val sw = hw * 2f / 10f * 0.5f
    for (i in 0..9) {
        if (i % 2 != 0) continue
        val x0 = cx - hw + i * (hw * 2f / 10f)
        val skew = sh * 0.6f
        val p = devPath2
        p.reset()
        p.moveTo(x0, gy - sh)
        p.lineTo(x0 + sw, gy - sh)
        p.lineTo(x0 + sw + skew, gy)
        p.lineTo(x0 + skew, gy)
        p.close()
        drawPath(p, color2.copy(alpha = 0.30f + 0.50f * hot * (0.6f + 0.4f * sin(t * 6f + i))))
    }
    for (i in 0..4) {
        val vx = cx - hw * 0.5f + i * hw * 0.25f
        val a = 0.15f + 0.85f * ext * (0.5f + 0.5f * sin(t * 12f + i * 1.3f))
        drawRoundRect(
            (if (i % 2 == 0) color else color2).copy(alpha = a),
            Offset(vx, gy - hh * 0.68f),
            Size(hw * 0.12f, hh * 0.16f),
            CornerRadius(1.5f * u)
        )
    }

    // башня, мачта и быстро вращающаяся тарелка
    val tTop = gy - hh * 1.5f
    drawRoundRect(Color(0xFF1F2733), Offset(cx - hw * 0.25f, tTop), Size(hw * 0.5f, hh * 0.5f), CornerRadius(3f * u))
    drawRoundRect(color.copy(alpha = 0.45f), Offset(cx - hw * 0.25f, tTop), Size(hw * 0.5f, hh * 0.5f), CornerRadius(3f * u), style = Stroke(1.2f * u))
    val mastH = h * 0.12f * (0.4f + 0.6f * ext)
    val pd = Offset(cx, tTop - mastH - h * 0.06f)
    drawLine(Color(0xFF2B3A4A), Offset(cx, tTop), pd, 6f * u, StrokeCap.Round)

    val theta = t * (1.2f + 3.0f * ext)
    val cs = cos(theta)
    val sn = sin(theta)
    val dR = h * 0.16f
    val dw = dR * max(abs(cs), 0.10f)
    val dh = dR * 0.92f
    val feedEnd = Offset(pd.x + sn * dR * 0.75f, pd.y)
    fun feed() {
        drawLine(Color(0xFFB9C7D6), pd, feedEnd, 3f * u, StrokeCap.Round)
        drawCircle(
            Brush.radialGradient(listOf(color2.copy(alpha = 0.9f * hot), Color.Transparent), center = feedEnd, radius = 10f * u),
            10f * u,
            feedEnd
        )
        drawCircle(Color.White.copy(alpha = 0.8f * hot), 2.2f * u, feedEnd)
    }
    if (cs < 0f) feed()
    val dishBrush = if (cs > 0f) {
        Brush.radialGradient(listOf(Color(0xFF8FA6BC), Color(0xFF2A3A4C), Color(0xFF10181F)), center = pd, radius = dR)
    } else {
        Brush.radialGradient(listOf(Color(0xFF22303F), Color(0xFF0B1118)), center = pd, radius = dR)
    }
    drawOval(dishBrush, Offset(pd.x - dw, pd.y - dh), Size(2f * dw, 2f * dh))
    drawOval(color.copy(alpha = 0.45f + 0.5f * ext), Offset(pd.x - dw, pd.y - dh), Size(2f * dw, 2f * dh), style = Stroke(2f * u))
    if (cs > 0f) {
        drawOval(color2.copy(alpha = 0.35f * ext), Offset(pd.x - dw * 0.62f, pd.y - dh * 0.62f), Size(dw * 1.24f, dh * 1.24f), style = Stroke(1.2f * u))
    }
    if (cs >= 0f) feed()

    // расходящиеся от тарелки волны
    if (ext > 0.05f) {
        for (k in 0..2) {
            val tt = frac(t * 1.6f + k / 3f)
            val r = dR * (1.0f + 1.6f * tt)
            val ww = r * max(abs(cs), 0.15f)
            val a = ext * (1f - tt) * (0.3f + 0.7f * max(cs, 0f))
            drawOval(color2.copy(alpha = 0.6f * a), Offset(pd.x - ww, pd.y - r * 0.9f), Size(2f * ww, 2f * r * 0.9f), style = Stroke(2.2f * u))
        }
    }

    // две стенки столбиков сигнала по бокам: прыгают, как на пике нагрузки
    val bw = 7f * u
    val gp = 3f * u
    val maxH = h * 0.30f
    for (side in 0..1) {
        val xStart = if (side == 0) w * 0.03f else w * 0.97f - 6f * (bw + gp)
        for (i in 0..5) {
            val bh = maxH * (0.35f + 0.65f * i / 5f)
            val target = smooth01((st - 0.6f - i * 0.35f) / 0.4f)
            val jit = 0.85f + 0.15f * sin(t * 14f + i * 2.1f + side * 1.3f)
            val fill = ext * target * jit
            val x = xStart + i * (bw + gp)
            drawRoundRect(color.copy(alpha = 0.12f), Offset(x, gy - bh), Size(bw, bh), CornerRadius(2f * u))
            if (fill > 0.01f) {
                drawRoundRect(
                    androidx.compose.ui.graphics.lerp(color, color2, i / 5f).copy(alpha = 0.92f),
                    Offset(x, gy - bh * fill),
                    Size(bw, bh * fill),
                    CornerRadius(2f * u)
                )
            }
        }
    }

    // захват цели: сжимающийся прицел
    val lock = smooth01((st - 3.3f) / 0.9f)
    if (lock > 0.01f && ext > 0.5f) {
        val rr = dR * (3.0f - 1.8f * lock)
        drawCircle(color.copy(alpha = 0.8f * lock), rr, pd, style = Stroke(1.8f * u))
        for (j in 0..3) {
            val a = j * PI.toFloat() / 2f + t * 1.5f
            drawLine(
                color2.copy(alpha = 0.9f * lock),
                Offset(pd.x + cos(a) * rr * 0.82f, pd.y + sin(a) * rr * 0.82f),
                Offset(pd.x + cos(a) * rr * 1.18f, pd.y + sin(a) * rr * 1.18f),
                2f * u
            )
        }
    }

    // короткие помехи
    if (ext > 0.5f && sin(t * 23f) > 0.90f) {
        val n = (t * 20f).toInt()
        drawRect(color2.copy(alpha = 0.16f), Offset((hash01(n) * 2f - 1f) * 20f * u, h * hash01(n + 7)), Size(w, 3f * u))
    }
}

// ============================================================================
//  3. Дрон-сфера
// ============================================================================

private fun DrawScope.drawOrb(ext: Float, t: Float, st: Float, color: Color, color2: Color) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val gy = h * 0.88f
    val rS = min(w * 0.15f, h * 0.20f)
    val bob = sin(t / 2.6f * DEV_TAU) * h * 0.016f
    val cyS = h * 0.42f + bob - h * 0.02f * ext
    val eye = Offset(cx, cyS)
    val sq = 0.22f

    // тень и круги по полу
    val shW = rS * 1.7f
    drawOval(
        Brush.radialGradient(listOf(color.copy(alpha = 0.16f + 0.20f * ext), Color.Transparent), center = Offset(cx, gy), radius = shW * 1.2f),
        Offset(cx - shW * 1.2f, gy - shW * 0.3f),
        Size(shW * 2.4f, shW * 0.6f)
    )
    if (ext > 0.01f) {
        for (k in 0..2) {
            val tt = frac(t / 2.4f + k / 3f)
            val rr = w * (0.10f + 0.36f * tt)
            val a = ext * (1f - tt) * (tt * 6f).coerceAtMost(1f)
            if (a > 0.01f) {
                val tl = Offset(cx - rr, gy - rr * sq)
                val sz = Size(2f * rr, 2f * rr * sq)
                drawOval(color.copy(alpha = 0.08f * a), tl, sz, style = Stroke(9f * u))
                drawOval(color.copy(alpha = 0.70f * a), tl, sz, style = Stroke(1.6f * u))
            }
        }
    }

    // найденные устройства: узлы дугой под сферой, лучи от глаза и бегущие пакеты
    if (ext > 0.01f) {
        for (i in 0..7) {
            val ang = PI.toFloat() * (0.12f + 0.76f * i / 7f)
            val nx = cx + cos(ang) * w * 0.40f
            val ny = cyS + rS * 0.2f + sin(ang) * h * 0.30f
            val appear = smooth01((st - 0.9f - 0.42f * i) / 0.4f) * ext
            if (appear < 0.01f) continue
            val node = Offset(nx, ny)
            drawLine(color.copy(alpha = 0.18f * appear), eye, node, 1f * u)
            val f = frac(t * 1.1f + i * 0.37f)
            val pk = Offset(eye.x + (node.x - eye.x) * f, eye.y + (node.y - eye.y) * f)
            drawCircle(color2.copy(alpha = 0.85f * appear), 2.2f * u, pk)
            val s = 6f * u * (0.6f + 0.4f * appear)
            val p = devPath
            p.reset()
            p.moveTo(node.x, node.y - s)
            p.lineTo(node.x + s, node.y)
            p.lineTo(node.x, node.y + s)
            p.lineTo(node.x - s, node.y)
            p.close()
            drawCircle(
                Brush.radialGradient(listOf(color.copy(alpha = 0.55f * appear), Color.Transparent), center = node, radius = 14f * u),
                14f * u,
                node
            )
            drawPath(p, color.copy(alpha = 0.85f * appear))
            drawPath(p, lightenColor(color, 0.5f).copy(alpha = appear), style = Stroke(1.2f * u))
            val pr = frac(t * 0.9f + i * 0.21f)
            drawCircle(color2.copy(alpha = 0.45f * appear * (1f - pr)), s * (1.2f + 1.6f * pr), node, style = Stroke(1.2f * u))
        }
    }

    // корпус-сфера
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFF8FAAC4), Color(0xFF2A3E55), Color(0xFF0B1420)),
            center = Offset(eye.x - rS * 0.35f, eye.y - rS * 0.4f),
            radius = rS * 1.4f
        ),
        rS,
        eye
    )
    drawCircle(color.copy(alpha = 0.35f + 0.45f * ext), rS, eye, style = Stroke(1.4f * u))

    // глаз: во сне закрыт щелью, при сканировании открывается и водит зрачком
    val open = 0.05f + 0.95f * smooth01(ext)
    val ew = rS * 1.05f * 0.80f
    val eh = rS * (0.05f + 0.55f * open) * 0.85f
    drawOval(Color(0xFF05080F), Offset(eye.x - ew, eye.y - eh), Size(2f * ew, 2f * eh))
    if (ext < 0.2f) {
        drawLine(color.copy(alpha = 0.5f - 1.5f * ext + 0.2f * (0.5f + 0.5f * sin(t / 4f * DEV_TAU))), Offset(eye.x - ew * 0.9f, eye.y), Offset(eye.x + ew * 0.9f, eye.y), 1.6f * u, StrokeCap.Round)
    } else {
        val ir = eh * 0.92f
        val px = eye.x + sin(t * 1.7f) * ew * 0.28f * ext
        val pc = Offset(px, eye.y)
        drawCircle(
            Brush.radialGradient(
                listOf(lightenColor(color, 0.5f).copy(alpha = 0.9f * ext), color.copy(alpha = 0.6f * ext), Color.Transparent),
                center = pc,
                radius = ir * 1.4f
            ),
            ir * 1.4f,
            pc
        )
        drawCircle(Color(0xFF020409).copy(alpha = ext), ir * 0.38f, pc)
        drawCircle(Color.White.copy(alpha = 0.8f * ext), ir * 0.12f, Offset(pc.x - ir * 0.3f, pc.y - ir * 0.3f))
    }

    // два наклонных кольца с «спутниками»
    for (ri in 0..1) {
        val rx = rS * (if (ri == 0) 1.8f else 2.2f)
        val ry = rS * (if (ri == 0) 0.50f else 0.62f)
        val angle = if (ri == 0) -20f + t * (6f + 24f * ext) else 55f - t * (5f + 30f * ext)
        rotate(angle % 360f, eye) {
            drawOval(color.copy(alpha = 0.22f + 0.50f * ext), Offset(eye.x - rx, eye.y - ry), Size(2f * rx, 2f * ry), style = Stroke(1.8f * u))
            val ph = t * (0.9f + 1.6f * ext) + ri * 2.1f
            val dot = Offset(eye.x + cos(ph) * rx, eye.y + sin(ph) * ry)
            drawCircle(
                Brush.radialGradient(listOf(color2.copy(alpha = 0.8f), Color.Transparent), center = dot, radius = 8f * u),
                8f * u,
                dot
            )
            drawCircle(lightenColor(color2, 0.5f), 2.2f * u, dot)
        }
    }
}

// ============================================================================
//  4. Неоновая медуза
// ============================================================================

private fun DrawScope.drawJellyfish(ext: Float, t: Float, st: Float, color: Color, color2: Color) {
    val u = 1.dp.toPx()
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val gy = h * 0.88f
    val gc = Offset(cx, gy)
    val sq = 0.26f
    val reachMax = w * 0.42f

    // мягкая пульсация купола: во сне медленная (3,6 с), при поиске быстрее (2,2 с)
    val period = 3.6f - 1.4f * ext
    val s = sin(t / period * DEV_TAU)
    val bw = w * 0.17f
    val bh = bw * 0.86f
    val bwW = bw * (1f + 0.06f * s)
    val bhH = bh * (1f - 0.10f * s)
    val bob = sin(t / 5.2f * DEV_TAU) * h * 0.012f - s * h * 0.008f
    val rimY = h * 0.40f + bob - h * 0.035f * ext
    val lobeD = bh * 0.20f
    val domeC = Offset(cx, rimY - bhH * 0.5f)
    val dim = 0.45f + 0.55f * ext

    // --- фон: свечение вокруг медузы и пол ---
    drawCircle(
        Brush.radialGradient(
            listOf(color.copy(alpha = 0.10f + 0.24f * ext), Color.Transparent),
            center = domeC,
            radius = bw * 3.0f
        ),
        bw * 3.0f,
        domeC
    )
    drawOval(
        Brush.radialGradient(listOf(color.copy(alpha = 0.10f + 0.20f * ext), Color.Transparent), center = gc, radius = reachMax * 1.3f),
        Offset(cx - reachMax * 1.3f, gy - reachMax * 0.5f),
        Size(reachMax * 2.6f, reachMax * 1.0f)
    )
    for (kk in 1..3) {
        val r = reachMax * kk / 3f
        drawOval(color.copy(alpha = 0.05f + 0.10f * ext), Offset(cx - r, gy - r * sq), Size(2f * r, 2f * r * sq), style = Stroke(1.1f * u))
    }
    if (ext > 0.01f) {
        for (kk in 0..2) {
            val tt = frac(t / 1.6f + kk / 3f)
            val r = reachMax * 1.05f * tt
            val a = ext * (1f - tt)
            drawOval(color2.copy(alpha = 0.50f * a), Offset(cx - r, gy - r * sq), Size(2f * r, 2f * r * sq), style = Stroke(1.8f * u))
        }
    }

    // --- планктон: крошечные огоньки медленно всплывают ---
    for (n in 0 until 26) {
        val tt = frac(hash01(n * 3 + 2) + t * (0.018f + 0.035f * hash01(n * 3 + 3)))
        val px = cx + (hash01(n * 3 + 1) - 0.5f) * w * 0.92f + sin(t * 0.7f + n) * 8f * u
        val py = h * (0.96f - 0.92f * tt)
        val a = sin(PI.toFloat() * tt) * (0.14f + 0.40f * ext)
        val pr = (1.0f + 1.6f * hash01(n * 3 + 4)) * u
        drawCircle(color2.copy(alpha = a), pr, Offset(px, py))
        drawCircle(color2.copy(alpha = a * 0.25f), pr * 3f, Offset(px, py))
    }

    // --- луч света от медузы вниз ---
    if (ext > 0.01f) {
        val p = devPath
        p.reset()
        p.moveTo(cx - bwW * 0.55f, rimY)
        p.lineTo(cx + bwW * 0.55f, rimY)
        p.lineTo(cx + reachMax * 0.55f, gy)
        p.lineTo(cx - reachMax * 0.55f, gy)
        p.close()
        drawPath(
            p,
            Brush.verticalGradient(
                listOf(color.copy(alpha = 0.20f * ext), color.copy(alpha = 0.01f)),
                startY = rimY,
                endY = gy
            )
        )
    }

    // --- щупальца: во сне свисают и качаются, при поиске тянутся к узлам сети и ощупывают их ---
    for (i in 0..9) {
        val fx = i / 9f
        val sx = cx + bwW * (-0.88f + 1.76f * fx)
        val sy = rimY + lobeD * 0.5f
        val node = Offset(cx + (fx - 0.5f) * 2f * reachMax * 0.95f, gy + (hash01(i * 7 + 3) - 0.5f) * h * 0.035f)
        val hangTip = Offset(
            sx + (fx - 0.5f) * w * 0.05f + sin(t * 1.3f + i) * 7f * u,
            sy + h * (0.25f + 0.05f * hash01(i * 5 + 1))
        )
        val reach = ext * smooth01((st - 0.2f - i * 0.36f) / 0.7f)
        val tip = Offset(hangTip.x + (node.x - hangTip.x) * reach, hangTip.y + (node.y - hangTip.y) * reach)
        val dx = tip.x - sx
        val dy = tip.y - sy
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
        val nx = -dy / len
        val ny = dx / len
        val amp = (6f + 7f * ext * (1f - reach)) * u
        val speed = 1.5f + 1.5f * ext

        fun px(uu: Float): Float {
            val off = sin(t * speed + i * 0.9f - uu * 6f) * amp * uu * (1f - 0.8f * reach)
            return sx + dx * uu + nx * off
        }

        fun py(uu: Float): Float {
            val off = sin(t * speed + i * 0.9f - uu * 6f) * amp * uu * (1f - 0.8f * reach)
            return sy + dy * uu + ny * off
        }

        val p = devPath2
        p.reset()
        p.moveTo(sx, sy)
        for (k in 1..16) {
            val uu = k / 16f
            p.lineTo(px(uu), py(uu))
        }
        drawPath(p, color.copy(alpha = (0.10f + 0.12f * ext)), style = Stroke(4.5f * u, cap = StrokeCap.Round))
        drawPath(p, color2.copy(alpha = 0.40f + 0.45f * ext), style = Stroke(1.3f * u, cap = StrokeCap.Round))

        // «пакет данных» бежит по щупальцу
        if (ext > 0.01f) {
            val f = frac(t * 0.9f + i * 0.13f)
            val pk = Offset(px(f), py(f))
            drawCircle(Brush.radialGradient(listOf(color2.copy(alpha = 0.9f * ext), Color.Transparent), center = pk, radius = 6f * u), 6f * u, pk)
            drawCircle(lightenColor(color2, 0.5f).copy(alpha = ext), 1.6f * u, pk)
        }

        // конец щупальца и узел найденного устройства
        val end = Offset(px(1f), py(1f))
        val nodeOn = smooth01((st - 0.8f - i * 0.36f) / 0.3f) * ext
        if (nodeOn > 0.01f) {
            // узел-устройство: объёмная шестигранная призма с боковыми гранями и светящейся крышкой
            jellyPrism(u).draw(
                s = this,
                c = Offset(node.x, node.y + 3f * u),
                r = 6.5f * u * nodeOn,
                hgt = 9f * u * nodeOn,
                sq = 0.55f,
                rot = t * 0.9f + i,
                col = color2,
                lit = 0.6f + 0.4f * sin(t * 3f + i),
                alpha = nodeOn
            )
            val rt = frac(t * 0.8f + i * 0.1f)
            val rr = (4f + 20f * rt) * u
            drawOval(
                color2.copy(alpha = (1f - rt) * nodeOn * 0.5f),
                Offset(node.x - rr, node.y - rr * 0.4f),
                Size(2f * rr, 2f * rr * 0.4f),
                style = Stroke(1.3f * u)
            )
        } else {
            drawCircle(color2.copy(alpha = 0.20f + 0.35f * ext), 2.4f * u, node)
        }
        drawCircle(color2.copy(alpha = (0.35f + 0.5f * ext)), 2.0f * u, end)
    }

    // --- ротовые лопасти под куполом: четыре широкие волнистые ленты ---
    for (j in 0..3) {
        val bx = cx + (j - 1.5f) * bwW * 0.30f
        val armL = h * (0.11f + 0.05f * ext) * (1f + 0.10f * s)
        val p = devPath2
        p.reset()
        p.moveTo(bx, rimY + lobeD * 0.3f)
        for (k in 1..10) {
            val uu = k / 10f
            p.lineTo(bx + sin(t * (1.8f + 0.8f * ext) + j * 1.4f - uu * 5f) * 6f * u * uu, rimY + lobeD * 0.3f + armL * uu)
        }
        drawPath(p, color2.copy(alpha = 0.22f * dim), style = Stroke(6f * u, cap = StrokeCap.Round))
        drawPath(p, color2.copy(alpha = 0.55f * dim), style = Stroke(1.4f * u, cap = StrokeCap.Round))
    }

    // --- купол ---
    val bell = devPath
    bell.reset()
    for (i in 0..28) {
        val th = PI.toFloat() + PI.toFloat() * i / 28f
        val sv = -sin(th)               // 0..1..0
        val x = cx + cos(th) * bwW
        val y = rimY - Math.pow(sv.toDouble(), 0.85).toFloat() * bhH
        if (i == 0) bell.moveTo(x, y) else bell.lineTo(x, y)
    }
    val lobes = 7
    for (j in 1..lobes * 4) {
        val x = cx + bwW - 2f * bwW * j / (lobes * 4f)
        val li = (j - 1) / 4
        val depth = lobeD * (1f + 0.25f * sin(t * 2.2f + li))
        bell.lineTo(x, rimY + depth * abs(sin(PI.toFloat() * j / 4f)))
    }
    bell.close()

    drawPath(
        bell,
        Brush.verticalGradient(
            listOf(
                color2.copy(alpha = 0.52f * dim + 0.10f),
                color.copy(alpha = 0.30f * dim + 0.08f),
                color.copy(alpha = 0.14f * dim + 0.04f)
            ),
            startY = rimY - bhH,
            endY = rimY + lobeD
        )
    )
    // ребра купола
    for (r in -3..3) {
        val topP = Offset(cx + r * bwW * 0.05f, rimY - bhH * 0.96f)
        val midP = Offset(cx + r * bwW * 0.27f, rimY - bhH * 0.50f)
        val botP = Offset(cx + r * bwW * 0.30f, rimY)
        val ra = (0.10f + 0.16f * ext)
        drawLine(color2.copy(alpha = ra), topP, midP, 1f * u)
        drawLine(color2.copy(alpha = ra), midP, botP, 1f * u)
    }
    // «сердце»: четыре светящихся лепестка внутри купола, ярче на расслаблении
    val heart = (0.55f + 0.45f * (0.5f - 0.5f * s)) * (0.45f + 0.55f * ext)
    for (k in 0..3) {
        val a = k * DEV_TAU / 4f + t * 0.25f
        val hc = Offset(domeC.x + cos(a) * bwW * 0.20f, domeC.y + bhH * 0.05f + sin(a) * bhH * 0.16f)
        drawCircle(
            Brush.radialGradient(listOf(lightenColor(color2, 0.35f).copy(alpha = 0.65f * heart), Color.Transparent), center = hc, radius = bwW * 0.26f),
            bwW * 0.26f,
            hc
        )
    }
    drawCircle(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.35f * heart), Color.Transparent), center = domeC, radius = bwW * 0.22f),
        bwW * 0.22f,
        domeC
    )
    // контур с неоновым ореолом
    drawPath(bell, color.copy(alpha = 0.12f + 0.10f * ext), style = Stroke(7f * u))
    drawPath(bell, color2.copy(alpha = 0.50f + 0.45f * ext), style = Stroke(1.6f * u))
    // блик
    drawArc(
        Color.White.copy(alpha = 0.22f * dim + 0.06f), 205f, 48f, false,
        Offset(cx - bwW * 0.80f, rimY - bhH * 0.80f), Size(bwW * 1.6f, bhH * 1.6f),
        style = Stroke(2.2f * u, cap = StrokeCap.Round)
    )

    // финальная вспышка: расходящееся кольцо по полу
    val rf = ((st - 4.3f) / 0.7f).coerceIn(0f, 1f)
    if (rf > 0f && rf < 1f && ext > 0.5f) {
        val r = reachMax * (0.4f + 0.8f * rf)
        drawOval(color2.copy(alpha = 0.8f * (1f - rf)), Offset(cx - r, gy - r * sq), Size(2f * r, 2f * r * sq), style = Stroke(3f * u))
    }
}
