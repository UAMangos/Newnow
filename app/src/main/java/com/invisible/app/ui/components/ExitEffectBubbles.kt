package com.invisible.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private val BubblesBackground = Color(0xFF070A12)

/** Неоновая плёнка пузырей: циан, розовый, фиолетовый, мята, синий. Насыщенные цвета, без белого. */
private val FilmColors = arrayOf(
    Color(0xFF22D3EE),
    Color(0xFFFF4FD8),
    Color(0xFFA070FF),
    Color(0xFF3DFFB0),
    Color(0xFF5B8CFF)
)

private const val BUBBLE_COUNT = 420
private const val BUBBLE_TAU = 6.2831855f

private fun filmColor(x: Float): Color {
    val n = FilmColors.size
    val f = exitFract(x) * n
    val i = f.toInt().coerceIn(0, n - 1)
    return lerp(FilmColors[i], FilmColors[(i + 1) % n], f - i)
}

/**
 * Эффект «Мыльные шары», рассчитан на 7 секунд (durationMs = 7000 в ExitCanvas, ход эффекта p = 0..1).
 * Первая половина (p 0..0.5, ~3,5 с): от кнопки «ВЫХОД» быстро вылетают объёмные неоновые шары, растут,
 * покачиваются и заполняют весь экран. Вторая половина (p 0.5..1, ~3,5 с): шары лопаются, сначала редкие
 * хлопки, к концу каскад. Лопнул последний шар, экран гаснет в чёрный.
 */
@Composable
fun ExitOverlayBubbles(onDone: () -> Unit) {
    ExitCanvas(durationMs = 7000, onDone = onDone) { p -> drawBubblesExit(p) }
}

/**
 * Один объёмный неоновый пузырь с центром [c] и радиусом [r]. [a] — общая прозрачность, [ph] — фаза переливов.
 * Объём: свет падает сверху-слева — там тонкий цветной блик, снизу-справа плотная «каустика» (свет,
 * прошедший сквозь плёнку); край плотнее центра (эффект Френеля); вокруг мягкое неоновое свечение.
 */
private fun DrawScope.drawSoapBubble(c: Offset, r: Float, a: Float, ph: Float, wob: Float) {
    val u = 1.dp.toPx()
    val tint = filmColor(ph)
    val tint2 = filmColor(ph + 0.5f)
    // лёгкое покачивание формы: пузырь чуть сплющивается то по вертикали, то по горизонтали
    scale(1f + wob, 1f - wob, c) {
        // неоновое свечение вокруг (мягкий ореол); у самых мелких пузырей слои пропускаются ради плавности
        if (r > 11f * u) drawCircle(
            Brush.radialGradient(
                0.55f to tint.withA(0.0f),
                0.74f to tint.withA(0.22f * a),
                1.0f to Color.Transparent,
                center = c,
                radius = r * 1.55f
            ),
            r * 1.55f,
            c
        )
        // тело: шар не пустой, залит цветом, к краю плёнка плотнее
        drawCircle(
            Brush.radialGradient(
                0.0f to tint2.withA(0.20f * a),
                0.55f to tint.withA(0.26f * a),
                0.86f to tint2.withA(0.42f * a),
                1.0f to tint.withA(0.60f * a),
                center = c,
                radius = r
            ),
            r,
            c
        )
        // внутренний объём: цветной свет, собравшийся в нижней-правой части шара
        val cc = Offset(c.x + r * 0.34f, c.y + r * 0.38f)
        if (r > 11f * u) drawCircle(
            Brush.radialGradient(
                0.0f to tint2.withA(0.42f * a),
                0.6f to tint2.withA(0.14f * a),
                1.0f to Color.Transparent,
                center = cc,
                radius = r * 0.78f
            ),
            r * 0.78f,
            cc
        )
        // радужный неоновый обод: разноцветная дуга медленно вращается
        rotate(ph * 360f, c) {
            drawCircle(
                Brush.sweepGradient(
                    listOf(
                        FilmColors[0].withA(0.95f * a),
                        FilmColors[1].withA(0.95f * a),
                        FilmColors[2].withA(0.70f * a),
                        FilmColors[3].withA(0.95f * a),
                        FilmColors[4].withA(0.80f * a),
                        FilmColors[0].withA(0.95f * a)
                    ),
                    c
                ),
                r,
                c,
                style = Stroke(max(1.4f * u, r * 0.06f))
            )
            // широкий мягкий слой под ободом: неоновый «тубус» света
            drawCircle(
                Brush.sweepGradient(
                    listOf(
                        FilmColors[0].withA(0.20f * a),
                        FilmColors[1].withA(0.20f * a),
                        FilmColors[2].withA(0.20f * a),
                        FilmColors[3].withA(0.20f * a),
                        FilmColors[4].withA(0.20f * a),
                        FilmColors[0].withA(0.20f * a)
                    ),
                    c
                ),
                r,
                c,
                style = Stroke(max(4f * u, r * 0.20f))
            )
        }
        // тонкий внутренний контур — вторая поверхность плёнки
        drawCircle(tint2.withA(0.30f * a), r * 0.88f, c, style = Stroke(1f * u))

        // каустика: яркий серп в нижней-правой части
        val hr = r * 0.80f
        drawArc(
            tint2.withA(0.80f * a), 20f, 52f, false,
            Offset(c.x - hr, c.y - hr), Size(hr * 2f, hr * 2f),
            style = Stroke(max(1.6f * u, r * 0.09f), cap = StrokeCap.Round)
        )
        // блик окна: светлая (но цветная) дуга сверху-слева и точка
        val hl = lerp(tint, Color.White, 0.50f)
        val hr2 = r * 0.72f
        drawArc(
            hl.withA(0.85f * a), 200f, 56f, false,
            Offset(c.x - hr2, c.y - hr2), Size(hr2 * 2f, hr2 * 2f),
            style = Stroke(max(1.6f * u, r * 0.085f), cap = StrokeCap.Round)
        )
        drawCircle(hl.withA(0.80f * a), max(1.6f * u, r * 0.06f), Offset(c.x - r * 0.42f, c.y - r * 0.50f))
    }
}

/** Лопнувший пузырь: тонкое расходящееся кольцо и капельки. [q] — ход «лопанья» 0..1. */
private fun DrawScope.drawPop(c: Offset, r: Float, q: Float, ph: Float, seed: Int) {
    val u = 1.dp.toPx()
    val fade = 1f - q
    val col = filmColor(ph)
    drawCircle(col.withA(0.55f * fade), r * (1f + 0.45f * exitSmooth(q)), c, style = Stroke(max(1f * u, r * 0.04f * fade)))
    val drops = 9
    for (i in 0 until drops) {
        val ang = BUBBLE_TAU * (i + 0.5f * exitHash01(seed + i, 7)) / drops
        val dist = r * (0.9f + 1.5f * exitSmooth(q) * (0.6f + 0.6f * exitHash01(seed + i, 8)))
        val dc = filmColor(ph + i * 0.11f)
        val dr = (1.2f + 2.4f * exitHash01(seed + i, 9)) * u * (1f - 0.6f * q)
        drawCircle(dc.withA(0.75f * fade), dr, Offset(c.x + cos(ang) * dist, c.y + sin(ang) * dist))
    }
}

private const val SPAWN_END = 0.46f   // до этого момента шары появляются (наполнение экрана)
private const val POP_START = 0.50f   // с этого момента начинается лопанье
private const val POP_SPAN = 0.455f   // окно, в котором выбираются моменты лопанья
private const val POP_LEN = 0.045f    // длительность одного хлопка (~0,3 с при 7 с)

private fun DrawScope.drawBubblesExit(p: Float) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()
    val origin = Offset(w * 0.20f, h - 64.dp.toPx())

    // 1. фон быстро темнеет и скрывает экран под эффектом
    drawRect(BubblesBackground.withA(exitSmooth(p / 0.06f)))

    // 2. мелкая «пена»: крошечные пузырьки, во второй половине постепенно исчезают
    val foamA = exitSmooth((p - 0.03f) / 0.06f) * (1f - exitSmooth((p - 0.55f) / 0.30f))
    if (foamA > 0f) {
        for (n in 0 until 50) {
            val fx = w * exitHash01(n, 201) + sin(BUBBLE_TAU * (p * 1.3f + exitHash01(n, 202))) * 10f * u
            val sp = 0.35f + 0.9f * exitHash01(n, 203)
            val fy = h * (1.05f - exitFract(p * sp + exitHash01(n, 204)) * 1.1f)
            val fr = (1.5f + 3.5f * exitHash01(n, 205)) * u
            val fc = filmColor(exitHash01(n, 206) + p * 0.4f)
            drawCircle(fc.withA(0.16f * foamA), fr, Offset(fx, fy), style = Stroke(1f * u))
            drawCircle(fc.withA(0.40f * foamA), fr * 0.25f, Offset(fx - fr * 0.35f, fy - fr * 0.35f))
        }
    }

    // 3. большие шары: сначала быстро наполняют экран, потом лопаются (сначала редко, в конце каскадом)
    for (n in 0 until BUBBLE_COUNT) {
        // появление: чуть больше шаров в самом начале, чтобы наполнение было быстрым
        val h1 = exitHash01(n, 101)
        val tb = SPAWN_END * Math.pow(h1.toDouble(), 1.15).toFloat()
        // момент лопанья: sqrt сдвигает большинство шаров к концу, получается нарастающий каскад
        val tPop = POP_START + POP_SPAN * sqrt(exitHash01(n, 102))
        if (p < tb || p > tPop + POP_LEN) continue
        val age = p - tb

        val rBase = (8f + 26f * exitHash01(n, 105) * exitHash01(n, 105) + 5f * exitHash01(n, 106)) * u
        val grow = exitSmooth(age / 0.07f)
        val r = rBase * (0.20f + 0.80f * grow)

        // путь: быстрый вылет от кнопки в свою точку экрана (весь экран), затем покачивание и лёгкий подъём
        val start = Offset(origin.x + (exitHash01(n, 107) - 0.5f) * 30f * u, origin.y + (exitHash01(n, 108) - 0.5f) * 20f * u)
        val tx = w * (0.03f + 0.94f * exitHash01(n, 103))
        val ty = h * (0.03f + 0.94f * exitHash01(n, 104))
        val fly = exitSmooth(age / 0.16f)
        val e = 1f - (1f - fly) * (1f - fly)
        val sway = sin(BUBBLE_TAU * (p * 1.5f + exitHash01(n, 109))) * 14f * u * fly
        val x = start.x + (tx - start.x) * e + sway
        val y = start.y + (ty - start.y) * e - 40f * u * age
        val c = Offset(x, y)
        val ph = exitHash01(n, 110) + p * 0.55f

        if (p < tPop) {
            val a = exitSmooth(age / 0.04f)
            val wob = 0.05f * sin(BUBBLE_TAU * (p * 2.6f + exitHash01(n, 111)))
            drawSoapBubble(c, r, a, ph, wob)
        } else {
            // хлопок: шар на миг раздувается и тает, расходится кольцо и разлетаются капли
            val q = ((p - tPop) / POP_LEN).coerceIn(0f, 1f)
            val a = 1f - exitSmooth(q / 0.40f)
            if (a > 0f) drawSoapBubble(c, r * (1f + 0.14f * exitSmooth(q / 0.35f)), a, ph, 0f)
            drawPop(c, r, q, ph, n * 31)
        }
    }

    // 4. финал: плавно гаснем в чёрный, когда лопнул последний шар
    if (p > 0.965f) {
        drawRect(Color.Black.withA(exitSmooth((p - 0.965f) / 0.035f)))
    }
}
