package com.invisible.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.invisible.app.audio.MusicPulse
import com.invisible.app.ui.theme.neonColor
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private val CubesBackground = Color(0xFF05070C)

/**
 * Заставка «Неоновые кубики»: сетка объёмных кубиков на тёмном фоне. Кубики всегда на экране: по ним бегут
 * волны, кубики то выдвигаются вперёд, то прячутся, а цвет неона плавно переливается. На ударах музыки
 * (см. [MusicPulse]) все кубики разом подпрыгивают и вспыхивают. Касание экрана закрывает заставку.
 */
@Composable
fun NeonCubesScreensaver(onTap: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "cubes")
    val time = inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing)),
        label = "cubesTime"
    )
    // один Path на всю заставку: в кадре новые объекты не создаются
    val path = remember { Path() }

    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }
    ) {
        drawCubes(time.value, MusicPulse.pulse.floatValue, path)
    }
}

private fun DrawScope.drawCubes(t: Float, beat: Float, path: Path) {
    val w = size.width
    val h = size.height
    drawRect(CubesBackground)

    val cell = 46.dp.toPx()
    val cols = (w / cell).toInt().coerceAtLeast(3)
    val rows = (h / cell).toInt().coerceAtLeast(3)
    val stepX = w / cols
    val stepY = h / rows
    val face = min(stepX, stepY) * 0.66f
    val tau = (2.0 * PI).toFloat()
    val line = 1.6.dp.toPx()
    val glowLine = 5.dp.toPx()

    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val cx = (c + 0.5f) * stepX
            val cy = (r + 0.5f) * stepY
            val dx = c - cols / 2f
            val dy = r - rows / 2f
            val dist = sqrt(dx * dx + dy * dy)

            // волна света бежит от центра к краям; на ударе музыки все кубики выдвигаются сильнее
            val wave = 0.5f + 0.5f * sin(tau * t * 3f - dist * 0.55f)
            val depth = face * (0.12f + 0.38f * wave + 0.30f * beat)
            val hue = neonColor(t * 2f + dist * 0.035f)
            val glow = (0.25f + 0.75f * wave + 0.5f * beat).coerceIn(0f, 1f)

            // основание куба и его верхняя грань, сдвинутая вверх-влево на глубину
            val x0 = cx - face / 2f
            val y0 = cy - face / 2f
            val x1 = x0 + face
            val y1 = y0 + face
            val ox = -depth * 0.55f
            val oy = -depth * 0.80f

            // мягкое неоновое гало вокруг куба
            val halo = face * 0.18f
            drawRect(
                color = hue.copy(alpha = 0.06f + 0.12f * glow),
                topLeft = Offset(x0 + ox - halo, y0 + oy - halo),
                size = Size(face + halo * 2f - ox, face + halo * 2f - oy)
            )

            // нижняя боковая грань
            path.reset()
            path.moveTo(x0, y1)
            path.lineTo(x1, y1)
            path.lineTo(x1 + ox, y1 + oy)
            path.lineTo(x0 + ox, y1 + oy)
            path.close()
            drawPath(path, lerp(Color.Black, hue, 0.20f + 0.10f * glow))

            // правая боковая грань, светлее нижней
            path.reset()
            path.moveTo(x1, y0)
            path.lineTo(x1, y1)
            path.lineTo(x1 + ox, y1 + oy)
            path.lineTo(x1 + ox, y0 + oy)
            path.close()
            drawPath(path, lerp(Color.Black, hue, 0.32f + 0.14f * glow))

            // верхняя грань: тёмная заливка с цветным свечением и яркой неоновой рамкой
            val top = Offset(x0 + ox, y0 + oy)
            val faceSize = Size(face, face)
            drawRect(lerp(Color(0xFF0A1018), hue, 0.16f + 0.30f * glow), top, faceSize)
            drawRect(hue.copy(alpha = 0.18f + 0.22f * glow), top, faceSize, style = Stroke(glowLine))
            drawRect(hue, top, faceSize, style = Stroke(line))

            // белый блик по верхней и левой кромке: кажется, что грань стеклянная
            val shine = Color.White.copy(alpha = 0.20f + 0.45f * glow)
            drawLine(shine, top, Offset(top.x + face, top.y), line)
            drawLine(shine, top, Offset(top.x, top.y + face), line)
        }
    }
}
