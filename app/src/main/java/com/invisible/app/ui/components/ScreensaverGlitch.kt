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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.invisible.app.audio.MusicPulse
import com.invisible.app.ui.theme.neonColor
import kotlin.math.min
import kotlin.math.sin

private val GlitchBackground = Color(0xFF04060A)
private const val GLITCH_CYCLE_MS = 20_000
private const val GLITCH_STEP_MS = 110

private fun gHash(n: Int, salt: Int): Float {
    var x = n * 374761393 + salt * 668265263
    x = (x xor (x ushr 13)) * 1274126177
    x = x xor (x ushr 16)
    return (x and 0xFFFF) / 65535f
}

/**
 * Заставка «Глитч»: цифровые помехи. Неоновые полосы сдвигаются и раздваиваются на красный и голубой каналы,
 * по экрану бегут линии развёртки и мерцают блоки. На ударах музыки помех становится больше и экран вспыхивает.
 * Касание экрана закрывает заставку.
 */
@Composable
fun GlitchScreensaver(onTap: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "glitch")
    val time = inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(GLITCH_CYCLE_MS, easing = LinearEasing)),
        label = "glitchTime"
    )
    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }
    ) {
        drawGlitch(time.value, MusicPulse.pulse.floatValue)
    }
}

private fun DrawScope.drawGlitch(t: Float, beat: Float) {
    val w = size.width
    val h = size.height
    drawRect(GlitchBackground)

    val step = (t * GLITCH_CYCLE_MS / GLITCH_STEP_MS).toInt()
    // периоды затишья и бури сменяют друг друга
    val storm = gHash(step / 7, 3)
    val calm = storm < 0.28f
    val power = ((if (calm) 0.25f else 0.55f + 0.45f * storm) + 0.5f * beat).coerceIn(0f, 1.4f)

    // плавное неоновое свечение снизу вверх, чтобы помехи было на чём «ломать»
    val base = neonColor(t * 3f)
    for (i in 0 until 6) {
        val y = h * (i / 6f)
        drawRect(
            color = neonColor(t * 3f + i * 0.12f).copy(alpha = 0.05f + 0.04f * sin(t * 40f + i)),
            topLeft = Offset(0f, y),
            size = Size(w, h / 6f)
        )
    }

    // рамка в центре с расщеплением цветов, дрожит на ударах
    val box = min(w, h) * 0.46f
    val shake = (gHash(step, 11) - 0.5f) * 14.dp.toPx() * power
    val cx = w / 2f + shake
    val cy = h / 2f
    val tl = Offset(cx - box / 2f, cy - box / 2f)
    val split = (3.dp.toPx() + 8.dp.toPx() * power)
    drawRect(Color(0xFFFF2A6D), Offset(tl.x - split, tl.y), Size(box, box), style = Stroke(3.dp.toPx()), blendMode = BlendMode.Plus)
    drawRect(Color(0xFF05D9E8), Offset(tl.x + split, tl.y), Size(box, box), style = Stroke(3.dp.toPx()), blendMode = BlendMode.Plus)
    drawRect(Color.White.copy(alpha = 0.8f), tl, Size(box, box), style = Stroke(1.6.dp.toPx()))

    // смещённые полосы: каждая рисуется тремя каналами
    val bands = (8 + 22 * power).toInt()
    for (i in 0 until bands) {
        val by = gHash(step * 31 + i, 1) * h
        val bh = (3.dp.toPx() + gHash(step * 17 + i, 2) * 38.dp.toPx() * power)
        val dx = (gHash(step * 13 + i, 4) - 0.5f) * w * 0.55f * power
        val hue = neonColor(gHash(step + i, 5) + t * 2f)
        val bx = gHash(step * 7 + i, 6) * w * 0.4f
        val bw = w * (0.35f + 0.65f * gHash(step * 5 + i, 8))
        drawRect(Color(0xFFFF2A6D).copy(alpha = 0.55f), Offset(bx + dx - 6.dp.toPx(), by), Size(bw, bh), blendMode = BlendMode.Plus)
        drawRect(Color(0xFF05D9E8).copy(alpha = 0.55f), Offset(bx + dx + 6.dp.toPx(), by), Size(bw, bh), blendMode = BlendMode.Plus)
        drawRect(hue.copy(alpha = 0.50f), Offset(bx + dx, by), Size(bw, bh), blendMode = BlendMode.Plus)
        if (gHash(step * 3 + i, 9) > 0.8f) {
            drawRect(Color.White.copy(alpha = 0.65f), Offset(bx + dx, by + bh * 0.4f), Size(bw * 0.6f, 1.5.dp.toPx()))
        }
    }

    // мерцающие квадратные блоки
    val blocks = (4 + 14 * power).toInt()
    for (i in 0 until blocks) {
        val s = (8.dp.toPx() + gHash(step * 19 + i, 12) * 46.dp.toPx())
        drawRect(
            color = neonColor(gHash(step * 23 + i, 13) + t).copy(alpha = 0.35f + 0.4f * gHash(step + i, 14)),
            topLeft = Offset(gHash(step * 29 + i, 15) * (w - s), gHash(step * 37 + i, 16) * (h - s)),
            size = Size(s, s),
            blendMode = BlendMode.Plus
        )
    }

    // линия развёртки бежит сверху вниз
    val sweepY = ((t * 11f) % 1f) * h
    drawRect(base.copy(alpha = 0.18f), Offset(0f, sweepY), Size(w, 36.dp.toPx()), blendMode = BlendMode.Plus)
    drawRect(Color.White.copy(alpha = 0.35f), Offset(0f, sweepY), Size(w, 2.dp.toPx()))

    // мелкие горизонтальные линии, как у старого телевизора
    val lineStep = 4.dp.toPx()
    var y = 0f
    while (y < h) {
        drawRect(Color.Black.copy(alpha = 0.16f), Offset(0f, y), Size(w, 1.2.dp.toPx()))
        y += lineStep
    }

    // вспышка на ударе музыки
    if (beat > 0.05f) drawRect(Color.White.copy(alpha = (0.22f * beat).coerceAtMost(0.3f)))
}
