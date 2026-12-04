package com.invisible.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val CRACK_TOTAL_MS = 10000
private const val CRACK_RAYS = 16
private const val CRACK_LEVELS = 9
private const val CRACK_TWO_PI = 6.2831855f
private const val CRACK_HITS = 1

/** Момент удара, секунды от начала эффекта. */
private val CRACK_HIT_SEC = floatArrayOf(0f)

/** В режиме заставки трещины растут до этой секунды, затем экран остаётся треснутым и мерцает. */
private const val CRACK_HOLD_SEC = 8.0f

/**
 * Эффект «Разбитый экран»: один удар у кнопки «ВЫХОД». От него расходятся трещины (лучи, кольца,
 * ответвления, стеклянные грани). Затем экран «умирает»: темнеет, появляются новые ответвления,
 * мёртвые полосы и помехи. В конце экран мигает и гаснет. Звук: хруст стекла и нежный затухающий аккорд.
 */
@Composable
fun ExitOverlayCrack(
    onDone: () -> Unit,
    loop: Boolean = false,
    onTap: (() -> Unit)? = null,
    durationMs: Int = CRACK_TOTAL_MS
) {
    val progress = remember { Animatable(0f) }
    // часы для мерцания треснутого экрана (только в режиме заставки)
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        if (loop) {
            // режим заставки: один удар со звуком, трещины растут, дальше тишина и мерцание, пока не коснутся экрана
            AudioEngine.playCrackHit()
            progress.animateTo(CRACK_HOLD_SEC / (CRACK_TOTAL_MS / 1000f), tween((CRACK_HOLD_SEC * 1000f).toInt(), easing = LinearEasing))
            while (true) {
                androidx.compose.runtime.withFrameMillis { clock.floatValue = it / 1000f }
            }
        } else {
            AudioEngine.playExitCrack()
            // внутреннее время эффекта остаётся «десятисекундным», но проигрывается за durationMs
            progress.animateTo(1f, tween(durationMs, easing = LinearEasing))
            kotlinx.coroutines.delay(200)
            onDone()
        }
    }
    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap?.invoke() }) }
    ) {
        if (loop) drawCrack(progress.value * CRACK_TOTAL_MS / 1000f, clock.floatValue, progress.value >= CRACK_HOLD_SEC / (CRACK_TOTAL_MS / 1000f) - 0.001f)
        else drawCrack(progress.value * CRACK_TOTAL_MS / 1000f, 0f, false)
    }
}

/** Точка удара: у кнопки «ВЫХОД». */
private fun DrawScope.hitPoint(@Suppress("UNUSED_PARAMETER") hit: Int): Offset =
    Offset(size.width * 0.20f, size.height - 64.dp.toPx())

private fun DrawScope.hitMaxR(hit: Int, o: Offset): Float {
    val far = hypot(max(o.x, size.width - o.x), max(o.y, size.height - o.y))
    return far * (if (hit == 0) 1.05f else 0.80f)
}

/** Точка k-го уровня на луче i удара seed (с неровностью, одинаковая в каждом кадре). */
private fun crackPt(o: Offset, maxR: Float, seed: Int, i: Int, k: Int): Offset {
    if (k <= 0) return o
    val step = CRACK_TWO_PI / CRACK_RAYS
    val ii = i % CRACK_RAYS
    val key = ii + seed * 64
    val base = (k.toFloat() / CRACK_LEVELS).pow(1.7f)
    val r = maxR * base * (1f + 0.16f * (exitHash01(key * 31 + k, 21) - 0.5f))
    val ang = (ii + 0.35f * (exitHash01(key, 22) - 0.5f)) * step +
        0.30f * (exitHash01(key * 31 + k, 23) - 0.5f) * step + seed * 0.37f
    return Offset(o.x + cos(ang) * r, o.y + sin(ang) * r)
}

/** Насколько луч i «дорос» к моменту lt (секунды от удара), 0..1. */
private fun crackGrow(lt: Float, seed: Int, i: Int): Float {
    val key = i + seed * 64
    val s = 0.02f + 0.10f * exitHash01(key, 24)
    val d = 0.45f + 0.30f * exitHash01(key, 25)
    val x = ((lt - s) / d).coerceIn(0f, 1f)
    return 1f - (1f - x) * (1f - x)
}

private fun crackLerp(a: Offset, b: Offset, f: Float): Offset =
    Offset(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f)

/**
 * Линия трещины: мягкая тень, тёмная тонкая сердцевина, светлая кромка стекла (преломление) и, у толстых
 * трещин, едва заметная цветная кайма (хроматизм края стекла).
 */
private fun DrawScope.crackLine(a: Offset, b: Offset, widthDp: Float) {
    val u = 1.dp.toPx()
    val sw = widthDp * u
    if (widthDp > 1.4f) {
        drawLine(NeonCyan.withA(0.10f), Offset(a.x - 1.4f * u, a.y), Offset(b.x - 1.4f * u, b.y), sw * 1.6f, StrokeCap.Round)
        drawLine(NeonMagenta.withA(0.08f), Offset(a.x + 1.4f * u, a.y + 0.6f * u), Offset(b.x + 1.4f * u, b.y + 0.6f * u), sw * 1.6f, StrokeCap.Round)
    }
    drawLine(Color.Black.withA(0.38f), a, b, sw * 2.2f, StrokeCap.Round)
    drawLine(Color(0xFF03050A).withA(0.95f), a, b, sw * 0.85f, StrokeCap.Round)
    drawLine(
        Color(0xFFDCEBFF).withA(0.60f),
        Offset(a.x - 0.8f * u, a.y - 0.8f * u),
        Offset(b.x - 0.8f * u, b.y - 0.8f * u),
        sw * 0.38f,
        StrokeCap.Round
    )
}

/**
 * Неровная трещина от [a] к [b]: три коротких звена со смещением в стороны (настоящее стекло трескается
 * зигзагом, а не по линейке). [f] — какая часть трещины уже выросла, [key] делает излом одинаковым в каждом кадре.
 * Ширина к концу трещины уменьшается.
 */
private fun DrawScope.crackSeg(a: Offset, b: Offset, f: Float, key: Int, widthDp: Float) {
    if (f <= 0f) return
    val dx = b.x - a.x
    val dy = b.y - a.y
    val len = hypot(dx, dy)
    if (len < 0.5f) return
    val nx = -dy / len
    val ny = dx / len
    val amp = len * 0.17f
    val j1 = (exitHash01(key, 301) - 0.5f) * amp
    val j2 = (exitHash01(key, 302) - 0.5f) * amp
    val p1 = Offset(a.x + dx / 3f + nx * j1, a.y + dy / 3f + ny * j1)
    val p2 = Offset(a.x + dx * 2f / 3f + nx * j2, a.y + dy * 2f / 3f + ny * j2)
    crackLine(a, crackLerp(a, p1, (f * 3f).coerceIn(0f, 1f)), widthDp)
    if (f > 1f / 3f) crackLine(p1, crackLerp(p1, p2, ((f - 1f / 3f) * 3f).coerceIn(0f, 1f)), widthDp * 0.88f)
    if (f > 2f / 3f) crackLine(p2, crackLerp(p2, b, ((f - 2f / 3f) * 3f).coerceIn(0f, 1f)), widthDp * 0.76f)
}

/**
 * Место удара: стекло раздроблено в «пыль». Вокруг точки удара выбиты тёмные осколки, густая сетка
 * мелких трещин и неровные кольца, плотные у центра и редеющие к краям.
 */
private fun DrawScope.drawImpactZone(o: Offset, lt: Float) {
    if (lt < 0.02f) return
    val u = 1.dp.toPx()
    val g = exitSmooth((lt - 0.02f) / 0.25f)
    val tri = Path()

    // выбитые осколки: чёрные «дыры», сквозь которые виден тёмный корпус
    for (i in 0 until 7) {
        val ang = CRACK_TWO_PI * (i + 0.6f * exitHash01(i, 71)) / 7f
        val spread = 0.20f + 0.18f * exitHash01(i, 74)
        val r1 = (15f + 20f * exitHash01(i, 73)) * u * g
        val a1 = ang - spread
        val a2 = ang + spread
        tri.rewind()
        tri.moveTo(o.x, o.y)
        tri.lineTo(o.x + cos(a1) * r1, o.y + sin(a1) * r1)
        tri.lineTo(o.x + cos(ang) * r1 * 1.25f, o.y + sin(ang) * r1 * 1.25f)
        tri.lineTo(o.x + cos(a2) * r1, o.y + sin(a2) * r1)
        tri.close()
        drawPath(tri, Color(0xFF02030A).withA(0.88f * g))
        drawPath(tri, Color(0xFFDCEBFF).withA(0.35f * g), style = Stroke(0.8f * u))
    }

    // густая сетка мелких трещин вокруг удара
    for (i in 0 until 26) {
        val ang = CRACK_TWO_PI * exitHash01(i, 75)
        val len = (10f + 34f * exitHash01(i, 76)) * u * g
        val r0 = (3f + 4f * exitHash01(i, 77)) * u
        crackLine(
            Offset(o.x + cos(ang) * r0, o.y + sin(ang) * r0),
            Offset(o.x + cos(ang) * (r0 + len), o.y + sin(ang) * (r0 + len)),
            0.8f
        )
    }

    // неровные кольца вокруг центра
    for (ring in 0 until 3) {
        val rr = (12f + 13f * ring + 3f * ring * ring) * u * g
        val n = 14
        val rg = 0.75f * g
        for (i in 0 until n) {
            val a1 = CRACK_TWO_PI * i / n
            val a2 = CRACK_TWO_PI * (i + 1) / n
            val r1 = rr * (1f + 0.22f * (exitHash01(i + ring * 40, 78) - 0.5f))
            val r2 = rr * (1f + 0.22f * (exitHash01((i + 1) % n + ring * 40, 78) - 0.5f))
            val pa = Offset(o.x + cos(a1) * r1, o.y + sin(a1) * r1)
            val pb = Offset(o.x + cos(a2) * r2, o.y + sin(a2) * r2)
            if (exitHash01(i + ring * 40, 79) > 0.78f) continue
            drawLine(Color(0xFF03050A).withA(0.80f * rg), pa, pb, 0.9f * u, StrokeCap.Round)
            drawLine(Color(0xFFDCEBFF).withA(0.28f * rg), Offset(pa.x - 0.7f * u, pa.y - 0.7f * u), Offset(pb.x - 0.7f * u, pb.y - 0.7f * u), 0.4f * u)
        }
    }
}

/** Крошечные осколки стекла: разлетаются от удара, замедляются и падают вниз (сила тяжести). */
private fun DrawScope.drawGlassSpecks(o: Offset, lt: Float) {
    if (lt <= 0.01f || lt > 2.2f) return
    val u = 1.dp.toPx()
    val fade = 1f - lt / 2.2f
    for (i in 0 until 34) {
        val ang = CRACK_TWO_PI * exitHash01(i, 81)
        val sp = (90f + 380f * exitHash01(i, 82)) * u
        val dist = sp * (1f - exp(-lt * 3f)) / 3f
        val x = o.x + cos(ang) * dist
        val y = o.y + sin(ang) * dist + 0.5f * 420f * u * lt * lt
        val sz = (0.8f + 1.8f * exitHash01(i, 83)) * u
        val tw = 0.5f + 0.5f * sin(lt * 18f + i)
        drawCircle(Color(0xFFCFE8FF).withA(0.70f * fade * (0.4f + 0.6f * tw)), sz, Offset(x, y))
    }
}

/** Один удар: трещины, грани, вспышка и воронка в точке удара. [lt] — секунды от этого удара. */
private fun DrawScope.drawHit(hit: Int, lt: Float) {
    val u = 1.dp.toPx()
    val o = hitPoint(hit)
    val maxR = hitMaxR(hit, o)
    val ray = FloatArray(CRACK_RAYS) { crackGrow(lt, hit, it) * CRACK_LEVELS }
    val facet = Path()

    // стеклянные грани между соседними лучами и кольцами
    for (i in 0 until CRACK_RAYS) {
        val j = (i + 1) % CRACK_RAYS
        val reach = min(ray[i], ray[j])
        for (k in 0 until CRACK_LEVELS) {
            val f = ((reach - (k + 1)) / 0.6f).coerceIn(0f, 1f)
            if (f <= 0f) continue
            val a0 = crackPt(o, maxR, hit, i, k)
            val a1 = crackPt(o, maxR, hit, i, k + 1)
            val b1 = crackPt(o, maxR, hit, j, k + 1)
            val b0 = crackPt(o, maxR, hit, j, k)
            val hv = exitHash01(i * 53 + k + hit * 5000, 27)
            val sheen = max(0f, sin(lt * 1.6f - (i * 0.9f + k * 0.6f)))
            val col = if (hv < 0.22f) Color.Black.withA(0.30f * f) else Color(0xFFDCEBFF).withA((0.02f + 0.09f * hv + 0.07f * sheen) * f)
            facet.rewind()
            facet.moveTo(a0.x, a0.y)
            facet.lineTo(a1.x, a1.y)
            facet.lineTo(b1.x, b1.y)
            facet.lineTo(b0.x, b0.y)
            facet.close()
            drawPath(facet, col)
        }
    }

    // радиальные трещины
    for (i in 0 until CRACK_RAYS) {
        val kf = ray[i]
        for (k in 1..CRACK_LEVELS) {
            if (kf <= (k - 1).toFloat()) break
            val a = crackPt(o, maxR, hit, i, k - 1)
            val b = crackPt(o, maxR, hit, i, k)
            val f = (kf - (k - 1)).coerceIn(0f, 1f)
            val wd = 2.2f * (1f - 0.70f * (k - 1).toFloat() / CRACK_LEVELS)
            crackSeg(a, b, f, hit * 1000 + i * 20 + k, wd)
        }
    }

    // кольцевые трещины («паутина»)
    for (i in 0 until CRACK_RAYS) {
        val j = (i + 1) % CRACK_RAYS
        val reach = min(ray[i], ray[j])
        for (k in 2..CRACK_LEVELS) {
            if (exitHash01(i * 17 + k + hit * 4000, 26) > 0.62f) continue
            val f = ((reach - k) / 0.8f).coerceIn(0f, 1f)
            if (f <= 0f) continue
            val a = crackPt(o, maxR, hit, i, k)
            val b = crackPt(o, maxR, hit, j, k)
            val m = Offset(
                (a.x + b.x) / 2f + (exitHash01(i * 17 + k + hit * 4000, 28) - 0.5f) * 10f * u,
                (a.y + b.y) / 2f + (exitHash01(i * 17 + k + hit * 4000, 29) - 0.5f) * 10f * u
            )
            crackSeg(a, m, min(f * 2f, 1f), 5000 + hit * 1000 + i * 20 + k, 1.2f)
            if (f > 0.5f) crackSeg(m, b, (f - 0.5f) * 2f, 7000 + hit * 1000 + i * 20 + k, 1.2f)
        }
    }

    // ответвления: часть сразу, остальные появляются медленно
    for (n in 0 until 36) {
        val nn = n + hit * 100
        val ts = if (n < 12) 0.20f + 0.55f * exitHash01(nn, 31) else 0.9f + 2.4f * exitHash01(nn, 31)
        val g = ((lt - ts) / 0.5f).coerceIn(0f, 1f)
        if (g <= 0f) continue
        val i = (exitHash01(nn, 32) * CRACK_RAYS).toInt().coerceIn(0, CRACK_RAYS - 1)
        val k = 2 + (exitHash01(nn, 33) * (CRACK_LEVELS - 4)).toInt()
        if (ray[i] < k) continue
        val start = crackPt(o, maxR, hit, i, k)
        val sgn = if (exitHash01(nn, 34) < 0.5f) -1f else 1f
        val base = atan2(start.y - o.y, start.x - o.x)
        val ang1 = base + sgn * (0.5f + 0.7f * exitHash01(nn, 35))
        val len1 = (18f + 40f * exitHash01(nn, 36)) * u
        val full1 = Offset(start.x + cos(ang1) * len1, start.y + sin(ang1) * len1)
        crackSeg(start, full1, min(g * 2f, 1f), 9000 + nn, 1.1f)
        if (g > 0.5f) {
            val ang2 = ang1 + (exitHash01(nn, 37) - 0.5f) * 1.2f
            val len2 = len1 * 0.8f
            val full2 = Offset(full1.x + cos(ang2) * len2, full1.y + sin(ang2) * len2)
            crackSeg(full1, full2, (g - 0.5f) * 2f, 9500 + nn, 0.9f)
        }
    }

    // раздробленная зона удара и разлетающиеся осколки
    drawImpactZone(o, lt)
    drawGlassSpecks(o, lt)

    // вспышка удара, ударная волна и тёмная «воронка» в точке удара
    val fl = 1f - exitSmooth(lt / 0.22f)
    if (fl > 0.01f) {
        drawRect(Color.White.withA(0.20f * fl))
        val r = maxR * 0.30f * exitSmooth(lt / 0.18f) + 20f * u
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.withA(0.9f * fl), Color.White.withA(0.25f * fl), Color.Transparent),
                center = o,
                radius = r
            ),
            r,
            o
        )
    }
    val sr = lt / 0.7f
    if (sr in 0f..1f) {
        drawCircle(
            Color.White.withA((1f - sr) * 0.45f),
            maxR * 0.55f * exitSmooth(sr),
            o,
            style = Stroke((3f * (1f - sr) + 1f) * u)
        )
    }
    if (lt > 0.03f) {
        val cr = 26f * u
        drawCircle(
            Brush.radialGradient(
                listOf(Color.Black.withA(0.75f), Color.Black.withA(0.35f), Color.Transparent),
                center = o,
                radius = cr
            ),
            cr,
            o
        )
    }
}

/**
 * Мерцание треснутого экрана: редкие короткие провалы яркости, блики, пробегающие по трещинам, и
 * слабые цветные помехи. Всё зависит только от времени [f], без звука.
 */
private fun DrawScope.drawFlicker(f: Float) {
    val u = 1.dp.toPx()
    val tick = (f * 8f).toInt()
    // провал яркости, как у умирающей подсветки
    val dip = exitHash01(tick, 61)
    if (dip > 0.72f) drawRect(Color.Black.withA(0.10f + 0.18f * (dip - 0.72f) / 0.28f))
    // блик бежит по одной-двум трещинам
    val o = hitPoint(0)
    val maxR = hitMaxR(0, o)
    val sub = (f * 24f).toInt()
    if (exitHash01(sub, 62) > 0.55f) {
        for (q in 0 until 2) {
            val i = (exitHash01(sub * 3 + q, 63) * CRACK_RAYS).toInt().coerceIn(0, CRACK_RAYS - 1)
            val k0 = 1 + (exitHash01(sub * 3 + q, 64) * 4).toInt()
            val a = crackPt(o, maxR, 0, i, k0)
            val b = crackPt(o, maxR, 0, i, min(k0 + 3, CRACK_LEVELS))
            drawLine(Color.White.withA(0.55f), a, b, 1.6f * u, StrokeCap.Round)
            drawLine(NeonCyan.withA(0.25f), a, b, 4.5f * u, StrokeCap.Round)
        }
    }
    // редкая цветная помеха-полоса
    val g = (f * 6f).toInt()
    if (exitHash01(g, 65) > 0.80f) {
        val y = size.height * exitHash01(g, 66)
        val bh = (2f + 8f * exitHash01(g, 67)) * u
        val dx = (exitHash01(g, 68) - 0.5f) * 30f * u
        val col = if (exitHash01(g, 69) < 0.5f) NeonCyan.withA(0.22f) else NeonMagenta.withA(0.22f)
        drawRect(col, Offset(dx, y), Size(size.width, bh))
    }
}

private fun DrawScope.drawCrack(sec: Float, flick: Float = 0f, flickering: Boolean = false) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()

    // 1. экран постепенно темнеет
    val dark = 0.55f * exitSmooth((sec - 0.5f) / 8.0f)
    if (dark > 0.005f) drawRect(Color.Black.withA(dark))

    // 2. удар и его трещины
    var hitsSoFar = 0
    for (hit in 0 until CRACK_HITS) {
        val lt = sec - CRACK_HIT_SEC[hit]
        if (lt <= 0f) continue
        hitsSoFar++
        drawHit(hit, lt)
    }

    // 3. «умирающая» матрица: цветные мёртвые полосы
    if (sec > 1.8f) {
        val n = min(8, ((sec - 1.8f) / 0.8f).toInt() + 1)
        val stripeCols = listOf(NeonMagenta, NeonCyan, Color(0xFF00FF66), Color.White)
        val tick = ((sec + flick) * 14f).toInt()
        for (s in 0 until n) {
            val x = w * exitHash01(s, 41)
            val sw = (1.5f + 3.5f * exitHash01(s, 42)) * u
            val y0 = h * 0.5f * exitHash01(s, 43)
            val y1 = min(h, y0 + h * (0.4f + 0.6f * exitHash01(s, 48)))
            val fk = 0.45f + 0.55f * exitHash01(tick + s * 7, 44)
            drawLine(stripeCols[s % stripeCols.size].withA(0.55f * fk), Offset(x, y0), Offset(x, y1), sw)
        }
    }

    // 4. цветные помехи-полосы
    if (sec > 2.0f && sec < 9.0f) {
        val gt = ((sec + flick) * 9f).toInt()
        val thr = 0.86f - 0.07f * hitsSoFar
        if (exitHash01(gt, 51) > thr) {
            for (q in 0 until 3) {
                val y = h * exitHash01(gt * 3 + q, 52)
                val bh = (2f + 10f * exitHash01(gt * 3 + q, 53)) * u
                val dx = (exitHash01(gt * 3 + q, 54) - 0.5f) * 40f * u
                val col = if (q % 2 == 0) NeonCyan.withA(0.30f) else NeonMagenta.withA(0.30f)
                drawRect(col, Offset(dx, y), Size(w, bh))
            }
        }
    }

    // мерцание после того, как трещины выросли (только заставка)
    if (flickering) drawFlicker(flick)

    // 5. в конце экран мигает и гаснет в чёрный
    if (sec > 8.9f) {
        val p5 = exitSmooth((sec - 9.1f) / 0.8f)
        val flick = if (((sec * 18f).toInt() % 3) == 0) 0.30f else 0f
        drawRect(Color.Black.withA(max(p5, flick * (1f - p5))))
    }
}
