package com.invisible.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val CRACK_TOTAL_MS = 10000
private const val CRACK_RAYS = 16
private const val CRACK_LEVELS = 9
private const val CRACK_TWO_PI = 6.2831855f
private const val CRACK_HITS = 3

/** Моменты трёх ударов, секунды от начала эффекта. */
private val CRACK_HIT_SEC = floatArrayOf(0f, 2.6f, 5.2f)

/**
 * Эффект «Разбитый экран»: три удара подряд в разных местах экрана (первый у кнопки «ВЫХОД»). От каждого
 * расходятся трещины (лучи, кольца, ответвления, стеклянные грани). Между ударами и после них экран
 * «умирает»: темнеет, появляются новые трещины, мёртвые полосы, чернильные пятна и помехи. В конце экран
 * мигает и гаснет. Всего 10 секунд, затем выход из приложения.
 */
@Composable
fun ExitOverlayCrack(
    onDone: () -> Unit,
    loop: Boolean = false,
    onTap: (() -> Unit)? = null,
    durationMs: Int = CRACK_TOTAL_MS
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (loop) {
            // режим заставки: эффект повторяется, пока пользователь не коснётся экрана
            while (true) {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(CRACK_TOTAL_MS, easing = LinearEasing))
                kotlinx.coroutines.delay(600)
            }
        } else {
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
        drawCrack(progress.value * CRACK_TOTAL_MS / 1000f)
    }
}

/** Точка удара номер [hit]: первая у кнопки, остальные в других частях экрана. */
private fun DrawScope.hitPoint(hit: Int): Offset = when (hit) {
    0 -> Offset(size.width * 0.20f, size.height - 64.dp.toPx())
    1 -> Offset(size.width * 0.78f, size.height * 0.30f)
    else -> Offset(size.width * 0.30f, size.height * 0.26f)
}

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

/** Линия трещины: тень, тёмная сердцевина и светлый блик стекла. */
private fun DrawScope.crackLine(a: Offset, b: Offset, widthDp: Float) {
    val u = 1.dp.toPx()
    val sw = widthDp * u
    drawLine(Color.Black.withA(0.45f), a, b, sw * 2.6f, StrokeCap.Round)
    drawLine(Color(0xFF04060A).withA(0.95f), a, b, sw, StrokeCap.Round)
    drawLine(
        Color.White.withA(0.55f),
        Offset(a.x - 0.9f * u, a.y - 0.9f * u),
        Offset(b.x - 0.9f * u, b.y - 0.9f * u),
        sw * 0.45f,
        StrokeCap.Round
    )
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
            val col = if (hv < 0.22f) Color.Black.withA(0.28f * f) else Color.White.withA((0.02f + 0.10f * hv) * f)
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
            val wd = 2.6f * (1f - 0.65f * (k - 1).toFloat() / CRACK_LEVELS)
            crackLine(a, crackLerp(a, b, f), wd)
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
            crackLine(a, crackLerp(a, m, min(f * 2f, 1f)), 1.5f)
            if (f > 0.5f) crackLine(m, crackLerp(m, b, (f - 0.5f) * 2f), 1.5f)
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
        crackLine(start, crackLerp(start, full1, min(g * 2f, 1f)), 1.3f)
        if (g > 0.5f) {
            val ang2 = ang1 + (exitHash01(nn, 37) - 0.5f) * 1.2f
            val len2 = len1 * 0.8f
            val full2 = Offset(full1.x + cos(ang2) * len2, full1.y + sin(ang2) * len2)
            crackLine(full1, crackLerp(full1, full2, (g - 0.5f) * 2f), 1.0f)
        }
    }

    // вспышка удара, ударная волна и тёмная «воронка» в точке удара
    val fl = 1f - exitSmooth(lt / 0.22f)
    if (fl > 0.01f) {
        drawRect(Color.White.withA(0.34f * fl))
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

private fun DrawScope.drawCrack(sec: Float) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()

    // 1. экран постепенно темнеет
    val dark = 0.55f * exitSmooth((sec - 0.5f) / 8.0f)
    if (dark > 0.005f) drawRect(Color.Black.withA(dark))

    // 2. три удара, каждый со своими трещинами
    var hitsSoFar = 0
    for (hit in 0 until CRACK_HITS) {
        val lt = sec - CRACK_HIT_SEC[hit]
        if (lt <= 0f) continue
        hitsSoFar++
        drawHit(hit, lt)
    }

    // 3. «умирающая» матрица: цветные мёртвые полосы (больше ударов, больше полос)
    if (sec > 2.8f) {
        val n = min(8, ((sec - 2.8f) / 0.8f).toInt() + 1)
        val stripeCols = listOf(NeonMagenta, NeonCyan, Color(0xFF00FF66), Color.White)
        val tick = (sec * 14f).toInt()
        for (s in 0 until n) {
            val x = w * exitHash01(s, 41)
            val sw = (1.5f + 3.5f * exitHash01(s, 42)) * u
            val y0 = h * 0.5f * exitHash01(s, 43)
            val y1 = min(h, y0 + h * (0.4f + 0.6f * exitHash01(s, 48)))
            val fk = 0.45f + 0.55f * exitHash01(tick + s * 7, 44)
            drawLine(stripeCols[s % stripeCols.size].withA(0.55f * fk), Offset(x, y0), Offset(x, y1), sw)
        }
    }

    // 4. чернильные пятна растекаются от мест ударов
    for (b in 0 until 9) {
        val hit = b % 3
        val st = CRACK_HIT_SEC[hit] + 0.9f + (b / 3) * 0.6f
        val g = exitSmooth((sec - st) / 1.8f)
        if (g <= 0.01f) continue
        val o = hitPoint(hit)
        val ang = CRACK_TWO_PI * exitHash01(b, 45)
        val dist = hitMaxR(hit, o) * 0.45f * exitHash01(b, 46)
        val c = Offset(o.x + cos(ang) * dist, o.y + sin(ang) * dist)
        val r = (12f + 46f * exitHash01(b, 47)) * u * g + 1f
        drawCircle(
            Brush.radialGradient(
                listOf(Color.Black.withA(0.92f), Color(0xFF2A0A4A).withA(0.55f), Color.Transparent),
                center = c,
                radius = r
            ),
            r,
            c
        )
    }

    // 5. цветные помехи-полосы: чем больше ударов, тем чаще
    if (sec > 2.0f && sec < 9.0f) {
        val gt = (sec * 9f).toInt()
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

    // 6. в конце экран мигает и гаснет в чёрный
    if (sec > 8.9f) {
        val p5 = exitSmooth((sec - 9.1f) / 0.8f)
        val flick = if (((sec * 18f).toInt() % 3) == 0) 0.30f else 0f
        drawRect(Color.Black.withA(max(p5, flick * (1f - p5))))
    }
}
