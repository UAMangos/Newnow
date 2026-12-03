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

/**
 * Эффект «Разбитый экран»: удар в точке кнопки «ВЫХОД», от него расходятся трещины (лучи, кольца,
 * ответвления, стеклянные грани), потом ≈5 секунд «умирающий» экран (новые трещины, мёртвые полосы,
 * чернильные пятна, помехи), мерцание и чёрный экран. Затем выход из приложения.
 */
@Composable
fun ExitOverlayCrack(onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(CRACK_TOTAL_MS, easing = LinearEasing))
        kotlinx.coroutines.delay(200)
        onDone()
    }
    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        drawCrack(crackTime(progress.value * CRACK_TOTAL_MS / 1000f))
    }
}

/** Перевод реального времени (0..10 с) во внутреннее время сценария (0..5.7): трещины быстро, пауза растянута. */
private fun crackTime(sec: Float): Float =
    if (sec < 1.0f) sec else 1.0f + (sec - 1.0f) * (4.7f / 9.0f)

/** Точка k-го уровня на луче i (с неровностью, одинаковая в каждом кадре). */
private fun crackPt(o: Offset, maxR: Float, i: Int, k: Int): Offset {
    if (k <= 0) return o
    val step = CRACK_TWO_PI / CRACK_RAYS
    val ii = i % CRACK_RAYS
    val base = (k.toFloat() / CRACK_LEVELS).pow(1.7f)
    val r = maxR * base * (1f + 0.16f * (exitHash01(ii * 31 + k, 21) - 0.5f))
    val ang = (ii + 0.35f * (exitHash01(ii, 22) - 0.5f)) * step +
        0.30f * (exitHash01(ii * 31 + k, 23) - 0.5f) * step
    return Offset(o.x + cos(ang) * r, o.y + sin(ang) * r)
}

/** Насколько луч i «дорос» к моменту t (0..1). */
private fun crackGrow(t: Float, i: Int): Float {
    val s = 0.02f + 0.10f * exitHash01(i, 24)
    val d = 0.45f + 0.30f * exitHash01(i, 25)
    val x = ((t - s) / d).coerceIn(0f, 1f)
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

private fun DrawScope.drawCrack(t: Float) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()
    val o = Offset(w * 0.20f, h - 64.dp.toPx())
    val maxR = hypot(max(o.x, w - o.x), max(o.y, h - o.y)) * 1.05f
    val ray = FloatArray(CRACK_RAYS) { crackGrow(t, it) * CRACK_LEVELS }

    // 1. экран постепенно темнеет
    val dark = 0.5f * exitSmooth((t - 0.6f) / 4.0f)
    if (dark > 0.005f) drawRect(Color.Black.withA(dark))

    // 2. стеклянные грани: между соседними лучами и кольцами
    for (i in 0 until CRACK_RAYS) {
        val j = (i + 1) % CRACK_RAYS
        val reach = min(ray[i], ray[j])
        for (k in 0 until CRACK_LEVELS) {
            val f = ((reach - (k + 1)) / 0.6f).coerceIn(0f, 1f)
            if (f <= 0f) continue
            val a0 = crackPt(o, maxR, i, k)
            val a1 = crackPt(o, maxR, i, k + 1)
            val b1 = crackPt(o, maxR, j, k + 1)
            val b0 = crackPt(o, maxR, j, k)
            val hv = exitHash01(i * 53 + k, 27)
            val col = if (hv < 0.22f) Color.Black.withA(0.28f * f) else Color.White.withA((0.02f + 0.10f * hv) * f)
            val p = Path()
            p.moveTo(a0.x, a0.y)
            p.lineTo(a1.x, a1.y)
            p.lineTo(b1.x, b1.y)
            p.lineTo(b0.x, b0.y)
            p.close()
            drawPath(p, col)
        }
    }

    // 3. радиальные трещины от точки удара
    for (i in 0 until CRACK_RAYS) {
        val kf = ray[i]
        for (k in 1..CRACK_LEVELS) {
            if (kf <= (k - 1).toFloat()) break
            val a = crackPt(o, maxR, i, k - 1)
            val b = crackPt(o, maxR, i, k)
            val f = (kf - (k - 1)).coerceIn(0f, 1f)
            val wd = 2.6f * (1f - 0.65f * (k - 1).toFloat() / CRACK_LEVELS)
            crackLine(a, crackLerp(a, b, f), wd)
        }
    }

    // 4. кольцевые трещины («паутина») между лучами
    for (i in 0 until CRACK_RAYS) {
        val j = (i + 1) % CRACK_RAYS
        val reach = min(ray[i], ray[j])
        for (k in 2..CRACK_LEVELS) {
            if (exitHash01(i * 17 + k, 26) > 0.62f) continue
            val f = ((reach - k) / 0.8f).coerceIn(0f, 1f)
            if (f <= 0f) continue
            val a = crackPt(o, maxR, i, k)
            val b = crackPt(o, maxR, j, k)
            val m = Offset(
                (a.x + b.x) / 2f + (exitHash01(i * 17 + k, 28) - 0.5f) * 10f * u,
                (a.y + b.y) / 2f + (exitHash01(i * 17 + k, 29) - 0.5f) * 10f * u
            )
            crackLine(a, crackLerp(a, m, min(f * 2f, 1f)), 1.5f)
            if (f > 0.5f) crackLine(m, crackLerp(m, b, (f - 0.5f) * 2f), 1.5f)
        }
    }

    // 5. ответвления: часть сразу, остальные появляются медленно во время паузы
    for (n in 0 until 44) {
        val ts = if (n < 14) 0.20f + 0.55f * exitHash01(n, 31) else 1.0f + 3.2f * exitHash01(n, 31)
        val g = ((t - ts) / 0.5f).coerceIn(0f, 1f)
        if (g <= 0f) continue
        val i = (exitHash01(n, 32) * CRACK_RAYS).toInt().coerceIn(0, CRACK_RAYS - 1)
        val k = 2 + (exitHash01(n, 33) * (CRACK_LEVELS - 4)).toInt()
        if (ray[i] < k) continue
        val start = crackPt(o, maxR, i, k)
        val sgn = if (exitHash01(n, 34) < 0.5f) -1f else 1f
        val base = atan2(start.y - o.y, start.x - o.x)
        val ang1 = base + sgn * (0.5f + 0.7f * exitHash01(n, 35))
        val len1 = (18f + 40f * exitHash01(n, 36)) * u
        val full1 = Offset(start.x + cos(ang1) * len1, start.y + sin(ang1) * len1)
        crackLine(start, crackLerp(start, full1, min(g * 2f, 1f)), 1.3f)
        if (g > 0.5f) {
            val ang2 = ang1 + (exitHash01(n, 37) - 0.5f) * 1.2f
            val len2 = len1 * 0.8f
            val full2 = Offset(full1.x + cos(ang2) * len2, full1.y + sin(ang2) * len2)
            crackLine(full1, crackLerp(full1, full2, (g - 0.5f) * 2f), 1.0f)
        }
    }

    // 6. вспышка удара и тёмная «воронка» в точке удара
    val fl = 1f - exitSmooth(t / 0.22f)
    if (fl > 0.01f) {
        drawRect(Color.White.withA(0.38f * fl))
        val r = maxR * 0.30f * exitSmooth(t / 0.18f) + 20f * u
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
    if (t > 0.03f) {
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

    // 7. «умирающая» матрица: цветные мёртвые полосы
    if (t > 1.4f) {
        val n = min(8, ((t - 1.4f) / 0.45f).toInt() + 1)
        val stripeCols = listOf(NeonMagenta, NeonCyan, Color(0xFF00FF66), Color.White)
        val tick = (t * 14f).toInt()
        for (s in 0 until n) {
            val x = w * exitHash01(s, 41)
            val sw = (1.5f + 3.5f * exitHash01(s, 42)) * u
            val y0 = h * 0.5f * exitHash01(s, 43)
            val y1 = min(h, y0 + h * (0.4f + 0.6f * exitHash01(s, 48)))
            val fk = 0.45f + 0.55f * exitHash01(tick + s * 7, 44)
            drawLine(stripeCols[s % stripeCols.size].withA(0.55f * fk), Offset(x, y0), Offset(x, y1), sw)
        }
    }

    // 8. чернильные пятна растекаются от места удара
    for (b in 0 until 6) {
        val g = exitSmooth((t - 1.8f - b * 0.45f) / 1.6f)
        if (g <= 0.01f) continue
        val ang = CRACK_TWO_PI * exitHash01(b, 45)
        val dist = maxR * 0.55f * exitHash01(b, 46)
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

    // 9. редкие цветные помехи-полосы
    if (t > 1.2f && t < 4.9f) {
        val gt = (t * 9f).toInt()
        if (exitHash01(gt, 51) > 0.72f) {
            for (q in 0 until 3) {
                val y = h * exitHash01(gt * 3 + q, 52)
                val bh = (2f + 10f * exitHash01(gt * 3 + q, 53)) * u
                val dx = (exitHash01(gt * 3 + q, 54) - 0.5f) * 40f * u
                val col = if (q % 2 == 0) NeonCyan.withA(0.30f) else NeonMagenta.withA(0.30f)
                drawRect(col, Offset(dx, y), Size(w, bh))
            }
        }
    }

    // 10. в конце экран мигает и гаснет в чёрный
    if (t > 4.7f) {
        val p5 = exitSmooth((t - 4.9f) / 0.45f)
        val flick = if (((t * 18f).toInt() % 3) == 0) 0.30f else 0f
        drawRect(Color.Black.withA(max(p5, flick * (1f - p5))))
    }
}
