package com.invisible.app.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.components.NeonBackground
import com.invisible.app.ui.components.NeonCanvas
import com.invisible.app.ui.theme.neonColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

private const val SPHERE_POINTS = 280
private const val BEAT_S = 1.4f
private const val SPLASH_TOTAL_S = 60f
private const val SKIP_AFTER_S = 7f          // полоса заполняется ровно за 7 секунд
private const val SOUND_FADE_MS = 900L
private const val TWO_PI = (2.0 * PI).toFloat()

/** Линии между соседними точками шара (каркас). */
private const val SHOW_SPHERE_LINES = true

private fun beat(p: Float, center: Float, width: Float): Float {
    val d = (p - center) / width
    return exp(-d * d)
}

/** Прогресс ударной волны: 0..1 в течение 'life' после удара, иначе -1. */
private fun waveProgress(phase: Float, hit: Float, life: Float): Float {
    val age = ((phase - hit) % 1f + 1f) % 1f
    return if (age < life) age / life else -1f
}

/**
 * Заставка до 60 секунд. Вращающийся объёмный шар из точек и линий, дыхание, два удара сердца,
 * плавные волны. Внизу неоновая полоса загрузки: заполняется ровно за 7 секунд, после чего
 * нажатие в любом месте переводит на главный экран, а заполненная полоса красиво пульсирует.
 *
 * Все анимации считаются от единого покадрового времени (withFrameNanos), поэтому ход
 * синхронизирован с частотой дисплея (60/90/120 Гц) и не имеет «скачков» на перезапуске циклов.
 * Время читается только на этапе рисования — рекомпозиций на каждый кадр нет.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    var time by remember { mutableStateOf(0f) }
    var done by remember { mutableStateOf(false) }
    var canSkip by remember { mutableStateOf(false) }
    val onFinishedState by rememberUpdatedState(onFinished)

    // защита от двойного вызова (тап + конец таймера)
    val finish: () -> Unit = {
        if (!done) {
            done = true
            AudioEngine.fadeOutSplash(SOUND_FADE_MS)
            onFinishedState()
        }
    }

    LaunchedEffect(Unit) {
        var start = -1L
        var lastBeat = -1
        while (!done) {
            var fireBeat = false
            var timeUp = false
            withFrameNanos { now ->
                if (start < 0L) start = now
                val t = (now - start) / 1_000_000_000f
                time = t
                if (!canSkip && t >= SKIP_AFTER_S) canSkip = true
                val idx = floor((t - 0.11f) / BEAT_S).toInt()
                if (idx > lastBeat) {
                    lastBeat = idx
                    fireBeat = true
                }
                if (t >= SPLASH_TOTAL_S) timeUp = true
            }
            if (fireBeat && !done) AudioEngine.heartbeat()
            if (timeUp) finish()
        }
    }

    // Точки на сфере (спираль Фибоначчи) и связи между ближайшими
    val px = remember { FloatArray(SPHERE_POINTS) }
    val py = remember { FloatArray(SPHERE_POINTS) }
    val pd = remember { FloatArray(SPHERE_POINTS) }
    val order = remember { IntArray(SPHERE_POINTS) { it } }
    val pts = remember {
        Array(SPHERE_POINTS) { i ->
            val y = 1f - 2f * (i + 0.5f) / SPHERE_POINTS
            val r = sqrt(1f - y * y)
            val th = i * 2.3999632f
            floatArrayOf(cos(th) * r, y, sin(th) * r)
        }
    }
    val edges = remember {
        val list = ArrayList<IntArray>()
        for (i in 0 until SPHERE_POINTS) {
            for (j in i + 1 until SPHERE_POINTS) {
                val dx = pts[i][0] - pts[j][0]
                val dy = pts[i][1] - pts[j][1]
                val dz = pts[i][2] - pts[j][2]
                if (dx * dx + dy * dy + dz * dz < 0.13f) list.add(intArrayOf(i, j))
            }
        }
        list
    }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(canSkip) {
                if (canSkip) detectTapGestures { finish() }
            }
    ) {
        NeonBackground(grid = false) // без сетки и горизонта под шаром

        NeonCanvas(Modifier.fillMaxSize(), 20.dp) { glow ->
            val t = time

            // --- фазы, все непрерывные (синусоиды / пилы без разрывов) ---
            val phase = (t / BEAT_S) % 1f
            val spin = (t / 14f % 1f) * TWO_PI
            val colorT = (t / 6f) % 1f
            val breath = 0.5f - 0.5f * cos(t / 4.2f * TWO_PI)          // 0..1, плавно туда-обратно
            val breath2 = 0.5f - 0.5f * cos(t / 6.3f * TWO_PI + 1.3f)  // медленная вторая гармоника

            val b1 = beat(phase, 0.10f, 0.070f)
            val b2 = beat(phase, 0.27f, 0.070f)
            val intensity = maxOf(b1, 0.8f * b2)
            val scale = 1f + 0.035f * breath + 0.075f * b1 + 0.05f * b2

            val c = Offset(size.width / 2f, size.height * 0.40f)
            val radius = size.minDimension * 0.30f * scale
            val cs = cos(spin)
            val sn = sin(spin)
            val tilt = 0.42f + 0.05f * sin(t / 9f * TWO_PI) // лёгкое покачивание оси
            val ct = cos(tilt)
            val st = sin(tilt)

            val core = neonColor(colorT)
            val shell = neonColor(colorT + 0.45f)

            // проекция точек с перспективой
            for (i in 0 until SPHERE_POINTS) {
                val p = pts[i]
                val x1 = p[0] * cs + p[2] * sn
                val z1 = -p[0] * sn + p[2] * cs
                val y2 = p[1] * ct - z1 * st
                val z2 = p[1] * st + z1 * ct
                val persp = 1f / (1.05f - z2 * 0.32f)
                px[i] = c.x + x1 * radius * persp
                py[i] = c.y + y2 * radius * persp
                pd[i] = (z2 + 1f) / 2f
            }
            // сортировка «дальние → ближние» (почти отсортировано между кадрами, вставками дёшево)
            for (i in 1 until SPHERE_POINTS) {
                val k = order[i]
                val v = pd[k]
                var j = i - 1
                while (j >= 0 && pd[order[j]] > v) {
                    order[j + 1] = order[j]
                    j--
                }
                order[j + 1] = k
            }

            // многослойное свечение: восемь мягких радиальных слоёв, каждый со своей фазой дыхания
            val layers = 8
            if (!glow) for (k in layers - 1 downTo 0) {
                val f = k / (layers - 1f)
                val localBreath = (1f - f) * breath + f * breath2
                val rad = radius * (0.80f + 2.05f * f) * (1f + 0.08f * localBreath * (f + 0.3f))
                val col = neonColor(colorT + 0.06f * k + 0.12f * breath)
                val a = ((0.18f - 0.11f * f) * (0.65f + 0.55f * localBreath) + 0.16f * intensity * (1f - 0.5f * f))
                    .coerceIn(0f, 0.7f)
                val inner = lerp(col, Color.White, 0.35f * (1f - f))
                drawCircle(
                    Brush.radialGradient(
                        0f to inner.copy(alpha = a),
                        0.30f to col.copy(alpha = a * 0.80f),
                        0.55f to col.copy(alpha = a * 0.38f),
                        0.78f to col.copy(alpha = a * 0.10f),
                        1f to Color.Transparent,
                        center = c,
                        radius = rad
                    ),
                    rad,
                    c
                )
            }

            // объём тела шара: мягкая «стеклянная» заливка + затемнение к краю
            if (!glow) {
                val bodyR = radius * 1.03f
                drawCircle(
                    Brush.radialGradient(
                        0f to shell.copy(alpha = 0.10f + 0.05f * intensity),
                        0.65f to shell.copy(alpha = 0.05f),
                        0.92f to core.copy(alpha = 0.14f + 0.06f * intensity),
                        1f to Color.Transparent,
                        center = c,
                        radius = bodyR
                    ),
                    bodyR,
                    c
                )
            }

            // ударные волны от двух ударов
            val w1 = waveProgress(phase, 0.10f, 0.60f).let { if (it < 0f) it else FastOutSlowInEasing.transform(it) }
            val w2 = waveProgress(phase, 0.27f, 0.50f).let { if (it < 0f) it else FastOutSlowInEasing.transform(it) }
            if (w1 >= 0f) {
                drawCircle(
                    core.copy(alpha = (1f - w1) * (1f - w1) * (if (glow) 0.9f else 0.7f)),
                    radius * (1.0f + 1.1f * w1),
                    c,
                    style = Stroke(((if (glow) 9f else 3f) * (1f - w1) + 1f).dp.toPx())
                )
            }
            if (w2 >= 0f) {
                drawCircle(
                    shell.copy(alpha = (1f - w2) * (1f - w2) * (if (glow) 0.8f else 0.55f)),
                    radius * (1.0f + 0.8f * w2),
                    c,
                    style = Stroke(((if (glow) 7f else 2f) * (1f - w2) + 1f).dp.toPx())
                )
            }

            // обод шара
            drawCircle(
                shell.copy(alpha = if (glow) 0.8f else 0.7f + 0.3f * intensity),
                radius * 1.03f,
                c,
                style = Stroke(if (glow) 8.dp.toPx() else 1.8.dp.toPx())
            )

            // линии между соседними точками
            if (SHOW_SPHERE_LINES) for (e in edges) {
                val a = e[0]
                val b = e[1]
                val depth = (pd[a] + pd[b]) / 2f
                val col = lerp(core, shell, ((py[a] - (c.y - radius)) / (2f * radius)).coerceIn(0f, 1f))
                val alpha = (0.08f + 0.67f * depth * depth) * (0.75f + 0.5f * intensity)
                drawLine(
                    col.copy(alpha = alpha.coerceIn(0f, 1f)),
                    Offset(px[a], py[a]),
                    Offset(px[b], py[b]),
                    (if (glow) 3f else 1.1f).dp.toPx() * (0.6f + 0.6f * depth)
                )
            }

            // точки со свечением, от дальних к ближним
            for (n in 0 until SPHERE_POINTS) {
                val i = order[n]
                val d = pd[i]
                val col = lerp(core, shell, ((py[i] - (c.y - radius)) / (2f * radius)).coerceIn(0f, 1f))
                val r = (1.2f + 2.6f * d) * scale
                if (glow) {
                    drawCircle(col.copy(alpha = 0.35f + 0.5f * d), (r * 3.2f).dp.toPx(), Offset(px[i], py[i]))
                } else {
                    drawCircle(col.copy(alpha = 0.18f + 0.45f * d), (r * 2.6f).dp.toPx(), Offset(px[i], py[i]))
                    drawCircle(col.copy(alpha = 0.30f + 0.45f * d), (r * 1.6f).dp.toPx(), Offset(px[i], py[i]))
                    drawCircle(
                        lerp(col, Color.White, 0.55f * d + 0.2f * intensity),
                        r.dp.toPx(),
                        Offset(px[i], py[i])
                    )
                }
            }

            // блик сверху-слева — даёт ощущение объёмного стекла
            if (!glow) {
                val hc = Offset(c.x - radius * 0.38f, c.y - radius * 0.42f)
                val hr = radius * 0.70f
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.White.copy(alpha = 0.16f + 0.08f * intensity),
                        0.5f to Color.White.copy(alpha = 0.04f),
                        1f to Color.Transparent,
                        center = hc,
                        radius = hr
                    ),
                    hr,
                    hc
                )
            }

            // --- неоновая полоса загрузки под шаром ---
            val barW = size.width * 0.56f
            val barH = 6.dp.toPx()
            val bx = (size.width - barW) / 2f
            val by = max(size.height * 0.80f, c.y + radius * 1.45f)
            val progress = (t / SKIP_AFTER_S).coerceIn(0f, 1f) // линейно: ровно 7 секунд
            val full = t >= SKIP_AFTER_S
            // после заполнения — плавная пульсация (период 1.6 с, старт с нуля без скачка)
            val pulseRaw = if (full) 0.5f - 0.5f * cos((t - SKIP_AFTER_S) / 1.6f * TWO_PI) else 0f
            val pulse = pulseRaw * pulseRaw * (3f - 2f * pulseRaw)
            val fillAlpha = if (full) 0.55f + 0.45f * pulse else 1f
            val glowBoost = if (full) 0.35f + 0.65f * pulse else 0.55f

            val corner = CornerRadius(barH / 2f, barH / 2f)

            // трек
            if (!glow) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.07f),
                    topLeft = Offset(bx, by),
                    size = Size(barW, barH),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = shell.copy(alpha = 0.35f),
                    topLeft = Offset(bx, by),
                    size = Size(barW, barH),
                    cornerRadius = corner,
                    style = Stroke(1.dp.toPx())
                )
            }

            val fw = barW * progress
            if (fw > 1f) {
                val brush = Brush.horizontalGradient(
                    colors = listOf(core, shell),
                    startX = bx,
                    endX = bx + barW
                )
                if (glow) {
                    val extra = barH * 2.4f
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(bx, by - extra / 2f + barH / 2f),
                        size = Size(fw, extra),
                        cornerRadius = CornerRadius(extra / 2f, extra / 2f),
                        alpha = (glowBoost * fillAlpha).coerceIn(0f, 1f)
                    )
                } else {
                    drawRoundRect(
                        brush = brush,
                        topLeft = Offset(bx, by),
                        size = Size(fw, barH),
                        cornerRadius = corner,
                        alpha = fillAlpha.coerceIn(0f, 1f)
                    )
                    // светлая сердцевина полосы
                    drawRoundRect(
                        color = Color.White.copy(alpha = (0.28f * fillAlpha).coerceIn(0f, 1f)),
                        topLeft = Offset(bx, by + barH * 0.28f),
                        size = Size(fw, barH * 0.30f),
                        cornerRadius = CornerRadius(barH * 0.15f, barH * 0.15f)
                    )
                    // яркая «искра» на переднем крае, пока идёт загрузка
                    if (!full) {
                        val hx = bx + fw
                        val hy = by + barH / 2f
                        drawCircle(
                            Brush.radialGradient(
                                0f to Color.White.copy(alpha = 0.9f),
                                0.4f to shell.copy(alpha = 0.5f),
                                1f to Color.Transparent,
                                center = Offset(hx, hy),
                                radius = barH * 2.2f
                            ),
                            barH * 2.2f,
                            Offset(hx, hy)
                        )
                    }
                }
            }
        }
    }
}
