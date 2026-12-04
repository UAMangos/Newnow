package com.invisible.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.neonColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private class Star(
    val x: Float,
    val y: Float,
    val size: Float,
    val speed: Int,
    val freq: Float,
    val phase: Float
)

/**
 * Живой фон: тёмный градиент, плывущие неоновые туманности, мерцающие звёзды
 * и (по желанию) уходящая к горизонту неоновая сетка.
 */
@Composable
fun NeonBackground(modifier: Modifier = Modifier.fillMaxSize(), grid: Boolean = false) {
    val t = rememberInfiniteTransition(label = "bg")
    val time by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart),
        label = "bgTime"
    )
    val stars = remember {
        val rnd = java.util.Random(11)
        List(80) {
            Star(
                x = rnd.nextFloat(),
                y = rnd.nextFloat(),
                size = 0.6f + rnd.nextFloat() * 1.4f,
                speed = 1 + rnd.nextInt(3),
                freq = (2 + rnd.nextInt(5)).toFloat(),
                phase = rnd.nextFloat() * 6.28f
            )
        }
    }

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val a = (2.0 * PI * time).toFloat()

        drawRect(
            Brush.verticalGradient(listOf(Color(0xFF060814), Color(0xFF0C0722), Color(0xFF04060F)))
        )

        val c1 = neonColor(time)
        val c2 = neonColor(time + 0.5f)
        val p1 = Offset(w * (0.20f + 0.12f * sin(a)), h * (0.15f + 0.06f * cos(a)))
        drawCircle(
            Brush.radialGradient(listOf(c1.copy(alpha = 0.22f), Color.Transparent), center = p1, radius = w * 0.95f),
            w * 0.95f,
            p1
        )
        val p2 = Offset(w * (0.85f - 0.12f * cos(a)), h * (0.85f - 0.06f * sin(a)))
        drawCircle(
            Brush.radialGradient(listOf(c2.copy(alpha = 0.20f), Color.Transparent), center = p2, radius = w * 0.95f),
            w * 0.95f,
            p2
        )

        for (s in stars) {
            val x = ((s.x + time * s.speed) % 1f) * w
            val tw = 0.5f + 0.5f * sin(a * s.freq + s.phase)
            drawCircle(
                Color.White.copy(alpha = 0.15f + 0.7f * tw),
                s.size.dp.toPx(),
                Offset(x, s.y * h)
            )
        }

        if (grid) {
            val horizon = h * 0.64f
            val gc = neonColor(time + 0.25f)
            // горизонтальные линии бегут к зрителю
            for (i in 0 until 10) {
                val d = (i + (time * 12f) % 1f) / 10f
                val y = horizon + (h - horizon) * d * d
                drawLine(
                    gc.copy(alpha = 0.10f + 0.40f * d),
                    Offset(0f, y),
                    Offset(w, y),
                    1.4.dp.toPx()
                )
            }
            // лучи сходятся в точке горизонта
            for (k in -9..9) {
                drawLine(
                    gc.copy(alpha = 0.28f),
                    Offset(w / 2f + k * w * 0.02f, horizon),
                    Offset(w / 2f + k * w * 0.20f, h),
                    1.2.dp.toPx()
                )
            }
            drawLine(gc.copy(alpha = 0.7f), Offset(0f, horizon), Offset(w, horizon), 2.dp.toPx())
        }
    }
}
