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

/** Приятная палитра кубиков: васильковый, сирень, розовый, персик, песочный, мята, небесный. */
private val CubePalette = arrayOf(
    Color(0xFF7AA2FF),
    Color(0xFFB69CFF),
    Color(0xFFFF8FC0),
    Color(0xFFFFB38A),
    Color(0xFFFFD98A),
    Color(0xFF7BE0B8),
    Color(0xFF6CCBFF)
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
 * Эффект «Объёмные кубики»: от кнопки «ВЫХОД» волной вырастают объёмные кубики (светлая верхняя грань,
 * средняя левая, тёмная правая, блики на рёбрах) в мягких переливающихся цветах. По ним бегут волны света,
 * в ритме кубики вспыхивают, расходятся мягкие кольца и лучи, вверх плывут искры. Затем кубики белеют,
 * подпрыгивают, уменьшаются и улетают, оставляя чёрный экран. Длится около 5 секунд.
 */
@Composable
fun ExitOverlayCubes(onDone: () -> Unit) {
    ExitCanvas(onDone = onDone) { p -> drawCubesExit(p) }
}

/** Один изометрический куб с центром в (cx, cy) и ребром s: три грани с разной яркостью и блики на рёбрах. */
private fun DrawScope.drawIsoCube(cx: Float, cy: Float, s: Float, base: Color, light: Float, white: Float, line: Float) {
    val dx = s * 0.866f
    val dy = s * 0.5f
    val path = exitCubePath
    val topC = lerp(lerp(base, Color.White, 0.30f + 0.20f * light), Color.White, white)
    val leftC = lerp(lerp(base, Color.Black, 0.20f - 0.08f * light), Color.White, white)
    val rightC = lerp(lerp(base, Color.Black, 0.45f - 0.10f * light), Color.White, white)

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

    // тонкий тёмный контур, чтобы кубик читался на любом фоне
    val e = exitCubeEdge
    e.reset()
    e.moveTo(cx, cy - s)
    e.lineTo(cx + dx, cy - dy)
    e.lineTo(cx + dx, cy + dy)
    e.lineTo(cx, cy + s)
    e.lineTo(cx - dx, cy + dy)
    e.lineTo(cx - dx, cy - dy)
    e.close()
    drawPath(e, Color.Black.withA(0.30f), style = Stroke(line * 0.8f))

    // блики на двух верхних рёбрах
    val shine = Color.White.withA(0.45f + 0.35f * light)
    drawLine(shine, Offset(cx - dx, cy - dy), Offset(cx, cy - s), line)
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

    // мягкий «удар» ритма несколько раз в секунду
    val s0 = sin(tau * p * 9f)
    val pulse = if (s0 > 0f) s0 * s0 * s0 * s0 else 0f

    // 2. кубики лежат «сотами»: ряды сдвинуты на полкубика, поэтому грани складываются в объёмный узор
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
            val light = (0.30f + 0.55f * wave + 0.30f * pulse).coerceIn(0f, 1f)
            val white = (leave * 2f).coerceAtMost(1f) * 0.85f + 0.10f * pulse * k
            val base = cubeHue(p * 0.8f + dn * 0.7f + rnd1 * 0.12f)

            // небольшие зазоры между кубиками, лёгкое «дыхание» и взлёт при уходе
            val sz = edge * 0.90f * (0.30f + 0.70f * appear) * (0.25f + 0.75f * k)
            val bob = (wave - 0.5f) * edge * 0.30f * appear * k
            val lift = leave * leave * edge * (4f + 9f * rnd2)
            val x = cx + (rnd1 - 0.5f) * edge * 6f * leave
            val y = cy - lift - bob

            // мягкое свечение под кубиком
            drawCircle(base.withA((0.06f + 0.10f * light) * (1f - leave * 0.6f)), sz * 1.45f, Offset(x, y))
            drawIsoCube(x, y, sz, base, light, white, line)
        }
    }

    // 3. расходящиеся мягкие кольца от кнопки
    if (p > 0.03f && p < 0.80f) {
        for (kk in 0..2) {
            val ph = exitFract(p * 2.4f - kk * 0.33f)
            val rr = maxD * ph
            val col = cubeHue(0.05f + kk * 0.28f + p * 0.5f)
            val a = 1f - ph
            drawCircle(col.withA(0.10f * a), rr, origin, style = Stroke(26f * u))
            drawCircle(col.withA(0.40f * a), rr, origin, style = Stroke(6f * u * a + 1f * u))
            drawCircle(Color.White.withA(0.55f * a), rr, origin, style = Stroke(1.4f * u))
        }
    }

    // 4. лучи света бегут по экрану
    if (p > 0.12f && p < 0.88f) {
        val by = h * exitFract(p * 3.2f)
        val bc = cubeHue(p * 1.5f)
        drawRect(bc.withA(0.08f), Offset(0f, by - 30f * u), Size(w, 60f * u))
        drawRect(bc.withA(0.28f), Offset(0f, by - 6f * u), Size(w, 12f * u))
        drawRect(Color.White.withA(0.70f), Offset(0f, by - 1f * u), Size(w, 2f * u))
        val bx = w * exitFract(p * 2.3f + 0.4f)
        val vc = cubeHue(p * 1.5f + 0.5f)
        drawRect(vc.withA(0.08f), Offset(bx - 30f * u, 0f), Size(60f * u, h))
        drawRect(vc.withA(0.28f), Offset(bx - 6f * u, 0f), Size(12f * u, h))
        drawRect(Color.White.withA(0.70f), Offset(bx - 1f * u, 0f), Size(2f * u, h))
    }

    // 5. искры плывут вверх
    if (p > 0.08f && p < 0.92f) {
        val sparkA = exitSmooth((p - 0.08f) / 0.08f) * (1f - exitSmooth((p - 0.84f) / 0.08f))
        for (n in 0 until 60) {
            val sx = w * exitHash01(n, 81)
            val sp = 0.5f + 1.5f * exitHash01(n, 82)
            val sy = h * (1f - exitFract(p * sp + exitHash01(n, 83)))
            val sz = (2.5f + 5f * exitHash01(n, 84)) * u
            val sc = cubeHue(exitHash01(n, 85) + p * 0.6f)
            val tw = 0.5f + 0.5f * sin(tau * (p * 8f + exitHash01(n, 86)))
            drawCircle(sc.withA(0.14f * sparkA * tw), sz * 3f, Offset(sx, sy))
            drawRect(sc.withA(sparkA), Offset(sx - sz / 2f, sy - sz / 2f), Size(sz, sz))
            drawRect(
                Color.White.withA(0.8f * sparkA),
                Offset(sx - sz * 0.22f, sy - sz * 0.22f),
                Size(sz * 0.44f, sz * 0.44f)
            )
        }
    }

    // 6. тонкие вспышки света на ударах ритма
    if (pulse > 0.05f && p > 0.10f && p < 0.85f) {
        val tick = (p * 9f).toInt()
        for (q in 0 until 3) {
            val x1 = w * exitHash01(tick * 5 + q, 91)
            val x2 = w * exitHash01(tick * 5 + q, 92)
            val col = cubeHue(exitHash01(tick * 5 + q, 93))
            drawLine(col.withA(0.28f * pulse), Offset(x1, 0f), Offset(x2, h), 7f * u)
            drawLine(Color.White.withA(0.65f * pulse), Offset(x1, 0f), Offset(x2, h), 1.4f * u)
        }
        drawRect(Color.White.withA(0.07f * pulse))
    }

    // 7. финал: гарантированно чёрный экран
    if (p > 0.93f) {
        drawRect(Color.Black.withA(exitSmooth((p - 0.93f) / 0.05f)))
    }
}
