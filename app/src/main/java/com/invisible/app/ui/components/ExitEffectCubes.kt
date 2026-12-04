package com.invisible.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

private val CubesExitBackground = Color(0xFF070A12)

/** Палитра красивого мягкого неона: циан, синий, фиолетовый, розовый, мята, бирюза. */
private val CubePalette = arrayOf(
    Color(0xFF22D3EE),
    Color(0xFF5B8CFF),
    Color(0xFFA070FF),
    Color(0xFFFF5CC8),
    Color(0xFF2EE6A8),
    Color(0xFF19C9D9)
)

/** Плавно переливающийся цвет палитры: x и x + 1 дают один и тот же цвет. */
private fun cubeHue(x: Float): Color {
    val n = CubePalette.size
    val f = exitFract(x) * n
    val i = f.toInt().coerceIn(0, n - 1)
    return lerp(CubePalette[i], CubePalette[(i + 1) % n], f - i)
}

/** Пути для граней и контура: в кадре новые объекты не создаются. */
private val exitCubePath = Path()
private val exitCubeEdge = Path()

/**
 * Эффект «Неоновые кубики»: от кнопки «ВЫХОД» волной вырастают объёмные кубики с тёмными гранями и мягкими
 * неоновыми рёбрами (циан, синий, фиолетовый, розовый, мята). По ним бегут спокойные волны света, расходятся
 * тонкие цветные кольца, вверх плывут искры. Затем кубики плавно гаснут, уменьшаются и улетают, оставляя
 * чёрный экран. Без белых вспышек. Длится около 5 секунд.
 */
@Composable
fun ExitOverlayCubes(onDone: () -> Unit) {
    ExitCanvas(onDone = onDone) { p -> drawCubesExit(p) }
}

/**
 * Один изометрический куб с центром в (cx, cy) и ребром s: тёмные грани оттенка [base] и неоновые рёбра.
 * [alpha] — общая прозрачность (кубик гаснет при уходе).
 */
private fun DrawScope.drawIsoCube(cx: Float, cy: Float, s: Float, base: Color, light: Float, alpha: Float, line: Float) {
    val dx = s * 0.866f
    val dy = s * 0.5f
    val path = exitCubePath
    val topC = lerp(base, Color.Black, 0.62f - 0.22f * light).withA(alpha)
    val leftC = lerp(base, Color.Black, 0.76f - 0.14f * light).withA(alpha)
    val rightC = lerp(base, Color.Black, 0.86f - 0.10f * light).withA(alpha)

    // верхняя грань
    path.reset()
    path.moveTo(cx, cy - s)
    path.lineTo(cx + dx, cy - dy)
    path.lineTo(cx, cy)
    path.lineTo(cx - dx, cy - dy)
    path.close()
    drawPath(path, topC)

    // левая грань
    path.reset()
    path.moveTo(cx - dx, cy - dy)
    path.lineTo(cx, cy)
    path.lineTo(cx, cy + s)
    path.lineTo(cx - dx, cy + dy)
    path.close()
    drawPath(path, leftC)

    // правая грань
    path.reset()
    path.moveTo(cx, cy)
    path.lineTo(cx + dx, cy - dy)
    path.lineTo(cx + dx, cy + dy)
    path.lineTo(cx, cy + s)
    path.close()
    drawPath(path, rightC)

    // неоновый контур: мягкое широкое свечение и тонкая яркая линия цвета кубика
    val e = exitCubeEdge
    e.reset()
    e.moveTo(cx, cy - s)
    e.lineTo(cx + dx, cy - dy)
    e.lineTo(cx + dx, cy + dy)
    e.lineTo(cx, cy + s)
    e.lineTo(cx - dx, cy + dy)
    e.lineTo(cx - dx, cy - dy)
    e.close()
    drawPath(e, base.withA((0.10f + 0.12f * light) * alpha), style = Stroke(line * 3.6f))
    drawPath(e, base.withA((0.55f + 0.35f * light) * alpha), style = Stroke(line))

    // внутренние рёбра потоньше
    val inner = base.withA((0.30f + 0.25f * light) * alpha)
    drawLine(inner, Offset(cx, cy), Offset(cx - dx, cy - dy), line * 0.8f)
    drawLine(inner, Offset(cx, cy), Offset(cx + dx, cy - dy), line * 0.8f)
    drawLine(inner, Offset(cx, cy), Offset(cx, cy + s), line * 0.8f)

    // лёгкий светлый оттенок на верхних рёбрах (без белого)
    val shine = lerp(base, Color.White, 0.35f).withA((0.30f + 0.25f * light) * alpha)
    drawLine(shine, Offset(cx - dx, cy - dy), Offset(cx, cy - s), line * 0.8f)
    drawLine(shine, Offset(cx, cy - s), Offset(cx + dx, cy - dy), line * 0.8f)
}

private fun DrawScope.drawCubesExit(p: Float) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()
    val tau = (2.0 * PI).toFloat()
    val origin = Offset(w * 0.20f, h - 64.dp.toPx())
    val maxD = hypot(max(origin.x, w - origin.x), max(origin.y, h - origin.y))

    // 1. фон темнеет и скрывает экран под эффектом
    drawRect(CubesExitBackground.withA(exitSmooth(p / 0.10f)))

    // очень мягкий ритм
    val s0 = sin(tau * p * 9f)
    val pulse = if (s0 > 0f) s0 * s0 * s0 * s0 else 0f

    // 2. кубики лежат «сотами»: ряды сдвинуты на полкубика
    val edge = 18.dp.toPx()
    val stepX = edge * 0.866f * 2f
    val stepY = edge * 1.5f
    val cols = (w / stepX).toInt() + 2
    val rows = (h / stepY).toInt() + 2
    val line = 1.2f * u

    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val id = r * cols + c
            val rnd1 = exitHash01(id, 71)
            val rnd2 = exitHash01(id, 72)
            val cx = c * stepX + (if (r % 2 == 1) stepX / 2f else 0f)
            val cy = r * stepY + edge
            val dist = hypot(cx - origin.x, cy - origin.y)
            val dn = dist / maxD

            // кубик вырастает волной от кнопки, а в конце так же волной улетает
            val appear = exitSmooth((p - (0.03f + 0.30f * dn + 0.04f * rnd1)) / 0.12f)
            if (appear <= 0f) continue
            val leave = exitSmooth((p - (0.60f + 0.22f * dn + 0.03f * rnd2)) / 0.10f)
            if (leave >= 1f) continue
            val k = 1f - leave

            val wave = 0.5f + 0.5f * sin(tau * p * 6f - dist / edge * 0.35f)
            val light = (0.25f + 0.55f * wave + 0.15f * pulse).coerceIn(0f, 1f)
            val base = cubeHue(p * 0.8f + dn * 0.7f + rnd1 * 0.12f)

            // небольшие зазоры между кубиками, лёгкое «дыхание» и взлёт при уходе
            val sz = edge * 0.90f * (0.30f + 0.70f * appear) * (0.25f + 0.75f * k)
            val bob = (wave - 0.5f) * edge * 0.30f * appear * k
            val lift = leave * leave * edge * (4f + 9f * rnd2)
            val x = cx + (rnd1 - 0.5f) * edge * 6f * leave
            val y = cy - lift - bob
            val alpha = appear * k

            // мягкое свечение под кубиком
            drawCircle(base.withA((0.04f + 0.08f * light) * alpha), sz * 1.45f, Offset(x, y))
            drawIsoCube(x, y, sz, base, light, alpha, line)
        }
    }

    // 3. расходящиеся тонкие кольца от кнопки
    if (p > 0.03f && p < 0.80f) {
        for (kk in 0..2) {
            val ph = exitFract(p * 2.4f - kk * 0.33f)
            val rr = maxD * ph
            val col = cubeHue(0.05f + kk * 0.28f + p * 0.5f)
            val a = 1f - ph
            drawCircle(col.withA(0.06f * a), rr, origin, style = Stroke(22f * u))
            drawCircle(col.withA(0.26f * a), rr, origin, style = Stroke(4f * u * a + 1f * u))
        }
    }

    // 4. мягкие полосы света бегут по экрану
    if (p > 0.12f && p < 0.88f) {
        val by = h * exitFract(p * 3.2f)
        val bc = cubeHue(p * 1.5f)
        drawRect(bc.withA(0.05f), Offset(0f, by - 30f * u), Size(w, 60f * u))
        drawRect(bc.withA(0.16f), Offset(0f, by - 5f * u), Size(w, 10f * u))
        drawRect(lerp(bc, Color.White, 0.30f).withA(0.35f), Offset(0f, by - 0.8f * u), Size(w, 1.6f * u))
        val bx = w * exitFract(p * 2.3f + 0.4f)
        val vc = cubeHue(p * 1.5f + 0.5f)
        drawRect(vc.withA(0.05f), Offset(bx - 30f * u, 0f), Size(60f * u, h))
        drawRect(vc.withA(0.16f), Offset(bx - 5f * u, 0f), Size(10f * u, h))
        drawRect(lerp(vc, Color.White, 0.30f).withA(0.35f), Offset(bx - 0.8f * u, 0f), Size(1.6f * u, h))
    }

    // 5. цветные искры плывут вверх
    if (p > 0.08f && p < 0.92f) {
        val sparkA = exitSmooth((p - 0.08f) / 0.08f) * (1f - exitSmooth((p - 0.84f) / 0.08f))
        for (n in 0 until 60) {
            val sx = w * exitHash01(n, 81)
            val sp = 0.5f + 1.5f * exitHash01(n, 82)
            val sy = h * (1f - exitFract(p * sp + exitHash01(n, 83)))
            val sz = (2.5f + 4f * exitHash01(n, 84)) * u
            val sc = cubeHue(exitHash01(n, 85) + p * 0.6f)
            val tw = 0.5f + 0.5f * sin(tau * (p * 8f + exitHash01(n, 86)))
            drawCircle(sc.withA(0.10f * sparkA * tw), sz * 3f, Offset(sx, sy))
            drawRect(sc.withA(0.75f * sparkA), Offset(sx - sz / 2f, sy - sz / 2f), Size(sz, sz))
            drawRect(
                lerp(sc, Color.White, 0.35f).withA(0.45f * sparkA),
                Offset(sx - sz * 0.22f, sy - sz * 0.22f),
                Size(sz * 0.44f, sz * 0.44f)
            )
        }
    }

    // 6. тонкие цветные лучи на ударах ритма
    if (pulse > 0.05f && p > 0.10f && p < 0.85f) {
        val tick = (p * 9f).toInt()
        for (q in 0 until 3) {
            val x1 = w * exitHash01(tick * 5 + q, 91)
            val x2 = w * exitHash01(tick * 5 + q, 92)
            val col = cubeHue(exitHash01(tick * 5 + q, 93))
            drawLine(col.withA(0.16f * pulse), Offset(x1, 0f), Offset(x2, h), 6f * u)
            drawLine(lerp(col, Color.White, 0.30f).withA(0.30f * pulse), Offset(x1, 0f), Offset(x2, h), 1.2f * u)
        }
    }

    // 7. финал: гарантированно чёрный экран
    if (p > 0.93f) {
        drawRect(Color.Black.withA(exitSmooth((p - 0.93f) / 0.05f)))
    }
}
