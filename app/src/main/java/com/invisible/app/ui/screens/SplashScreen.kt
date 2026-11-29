package com.invisible.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.components.NeonBackground
import com.invisible.app.ui.components.NeonCanvas
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import com.invisible.app.ui.theme.neonColor
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

private const val SPHERE_POINTS = 280
private const val BEAT_MS = 1400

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
 * Заставка 5 секунд: вращающийся объёмный шар из точек и линий.
 * Шар «дышит»: многослойное мягкое свечение медленно перетекает между полутонами,
 * поверх дыхания идут два мягких удара сердца, по экрану расходятся плавные волны.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit) {
    val t = rememberInfiniteTransition(label = "heart")
    val phase by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(BEAT_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "heartPhase"
    )
    val spin by t.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
    )
    val colorT by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6000, easing = LinearEasing), RepeatMode.Restart),
        label = "colorT"
    )
    // медленное «дыхание»: ease-in-out вперёд и назад
    val breath by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath"
    )
    val dots by t.animateFloat(
        initialValue = 0f,
        targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
        label = "dots"
    )
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(5000, easing = LinearEasing))
    }
    LaunchedEffect(Unit) {
        delay(5000)
        onFinished()
    }
    LaunchedEffect(Unit) {
        delay(110)
        while (true) {
            AudioEngine.heartbeat()
            delay(BEAT_MS.toLong())
        }
    }

    // Точки на сфере (спираль Фибоначчи) и связи между ближайшими
    val px = remember { FloatArray(SPHERE_POINTS) }
    val py = remember { FloatArray(SPHERE_POINTS) }
    val pd = remember { FloatArray(SPHERE_POINTS) }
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

    Box(Modifier.fillMaxSize()) {
        NeonBackground(grid = true)

        NeonCanvas(Modifier.fillMaxSize(), 20.dp) { glow ->
            val b1 = beat(phase, 0.10f, 0.070f)
            val b2 = beat(phase, 0.27f, 0.070f)
            val intensity = maxOf(b1, 0.8f * b2)
            val scale = 1f + 0.035f * breath + 0.075f * b1 + 0.05f * b2

            val c = Offset(size.width / 2f, size.height * 0.40f)
            val radius = size.minDimension * 0.30f * scale
            val cs = cos(spin)
            val sn = sin(spin)
            val tilt = 0.42f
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

            // многослойное свечение: шесть мягких радиальных слоёв разных оттенков,
            // каждый дышит со своим размахом, полутона плавно перетекают
            val layers = 6
            if (!glow) for (k in layers - 1 downTo 0) {
                val f = k / (layers - 1f)
                val rad = radius * (0.85f + 1.95f * f) * (1f + 0.07f * breath * (f + 0.3f))
                val col = neonColor(colorT + 0.07f * k + 0.12f * breath)
                val a = ((0.20f - 0.12f * f) * (0.65f + 0.55f * breath) + 0.18f * intensity * (1f - 0.5f * f))
                    .coerceIn(0f, 0.7f)
                val inner = lerp(col, Color.White, 0.35f * (1f - f))
                drawCircle(
                    Brush.radialGradient(
                        0f to inner.copy(alpha = a),
                        0.45f to col.copy(alpha = a * 0.55f),
                        0.80f to col.copy(alpha = a * 0.14f),
                        1f to Color.Transparent,
                        center = c,
                        radius = rad
                    ),
                    rad,
                    c
                )
            }

            // ударные волны от двух ударов
            val w1 = waveProgress(phase, 0.10f, 0.60f).let { if (it < 0f) it else FastOutSlowInEasing.transform(it) }
            val w2 = waveProgress(phase, 0.27f, 0.50f).let { if (it < 0f) it else FastOutSlowInEasing.transform(it) }
            if (w1 >= 0f) {
                drawCircle(
                    core.copy(alpha = (1f - w1) * (if (glow) 0.9f else 0.7f)),
                    radius * (1.0f + 1.1f * w1),
                    c,
                    style = Stroke(((if (glow) 9f else 3f) * (1f - w1) + 1f).dp.toPx())
                )
            }
            if (w2 >= 0f) {
                drawCircle(
                    shell.copy(alpha = (1f - w2) * (if (glow) 0.8f else 0.55f)),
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
            for (e in edges) {
                val a = e[0]
                val b = e[1]
                val depth = (pd[a] + pd[b]) / 2f
                val col = lerp(core, shell, ((py[a] - (c.y - radius)) / (2f * radius)).coerceIn(0f, 1f))
                val alpha = (0.10f + 0.65f * depth) * (0.75f + 0.5f * intensity)
                drawLine(
                    col.copy(alpha = alpha.coerceIn(0f, 1f)),
                    Offset(px[a], py[a]),
                    Offset(px[b], py[b]),
                    (if (glow) 3f else 1.1f).dp.toPx() * (0.6f + 0.6f * depth)
                )
            }

            // точки со свечением
            for (i in 0 until SPHERE_POINTS) {
                val d = pd[i]
                val col = lerp(core, shell, ((py[i] - (c.y - radius)) / (2f * radius)).coerceIn(0f, 1f))
                val r = (1.2f + 2.6f * d) * scale
                if (glow) {
                    drawCircle(col.copy(alpha = 0.35f + 0.5f * d), (r * 3.2f).dp.toPx(), Offset(px[i], py[i]))
                } else {
                    drawCircle(col.copy(alpha = 0.25f + 0.5f * d), (r * 2f).dp.toPx(), Offset(px[i], py[i]))
                    drawCircle(
                        lerp(col, Color.White, 0.55f * d + 0.2f * intensity),
                        r.dp.toPx(),
                        Offset(px[i], py[i])
                    )
                }
            }
        }

        // Название и индикатор загрузки
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "инициализация" + ".".repeat(dots.toInt().coerceIn(0, 3)),
                style = BodyStyle.copy(color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, letterSpacing = 3.sp),
                modifier = Modifier.padding(bottom = 18.dp)
            )
            NeonCanvas(Modifier.width(240.dp).height(14.dp), 8.dp) { glow ->
                val h = size.height
                val w = size.width
                drawLine(
                    Color.White.copy(alpha = 0.12f),
                    Offset(0f, h / 2f),
                    Offset(w, h / 2f),
                    3.dp.toPx(),
                    cap = StrokeCap.Round
                )
                val x = w * progress.value
                if (x > 1f) {
                    drawLine(
                        Brush.horizontalGradient(listOf(NeonCyan, NeonMagenta), startX = 0f, endX = w),
                        Offset(0f, h / 2f),
                        Offset(x, h / 2f),
                        (if (glow) 8f else 3f).dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}
