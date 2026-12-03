package com.invisible.app.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.audio.MusicPulse
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonMagenta
import com.invisible.app.ui.theme.NeonRed
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Находит Activity внутри цепочки ContextWrapper (нужна, чтобы закрыть приложение). */
fun Context.findActivity(): Activity? {
    var c: Context = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/**
 * Неоновая кнопка «ВЫХОД»: красно-розовое свечение «дышит», по рамке бежит световой блик,
 * слева значок питания. При нажатии слегка «вдавливается».
 */
@Composable
fun NeonExitButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "exitBtn")
    val spin by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(3000, easing = LinearEasing)),
        label = "exitSpin"
    )
    val pulse by inf.animateFloat(
        initialValue = 0.50f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "exitPulse"
    )
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.92f else 1f, label = "exitScale")
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = sc
                scaleY = sc
            }
            .drawBehind {
                // многослойное неоновое свечение вокруг кнопки
                val r = 14.dp.toPx()
                for ((w, a) in listOf(16f to 0.05f, 10f to 0.09f, 6f to 0.14f)) {
                    drawRoundRect(
                        NeonRed.copy(alpha = a * (0.5f + pulse)),
                        topLeft = Offset(-w.dp.toPx() / 2.4f, -w.dp.toPx() / 2.4f),
                        size = Size(size.width + w.dp.toPx() / 1.2f, size.height + w.dp.toPx() / 1.2f),
                        cornerRadius = CornerRadius(r + w.dp.toPx() / 2f),
                        style = Stroke(w.dp.toPx())
                    )
                }
            }
            .clip(shape)
            .background(Color(0xFF200612).copy(alpha = 0.85f))
            .drawBehind {
                // рамка: градиент, направление которого вращается, получается бегущий блик
                val c = Offset(size.width / 2f, size.height / 2f)
                val rad = max(size.width, size.height) * 0.75f
                val dx = cos(spin) * rad
                val dy = sin(spin) * rad
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(NeonRed, NeonMagenta, Color.White, NeonMagenta, NeonRed),
                        start = Offset(c.x - dx, c.y - dy),
                        end = Offset(c.x + dx, c.y + dy)
                    ),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(2.2.dp.toPx())
                )
            }
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(18.dp)) { drawPowerIcon(Color.White, NeonRed.copy(alpha = 0.4f + 0.6f * pulse)) }
            Spacer(Modifier.width(9.dp))
            Text(
                text = "ВЫХОД",
                style = TextStyle(
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.8.sp,
                    shadow = Shadow(NeonRed, Offset.Zero, 14f)
                )
            )
        }
    }
}

/** Значок питания: незамкнутое кольцо и вертикальная черта. */
private fun DrawScope.drawPowerIcon(core: Color, glow: Color) {
    val w = size.width
    val sw = 2.2.dp.toPx()
    val pad = sw
    val arcSize = Size(w - 2 * pad, w - 2 * pad)
    for ((k, a) in listOf(3f to 0.25f, 2f to 0.5f, 1f to 1f)) {
        val col = if (k == 1f) core else glow.copy(alpha = glow.alpha * a)
        drawArc(col, -55f, 290f, false, Offset(pad, pad), arcSize, style = Stroke(sw * k, cap = StrokeCap.Round))
        drawLine(col, Offset(w / 2f, pad * 0.6f), Offset(w / 2f, w * 0.52f), sw * k, StrokeCap.Round)
    }
}

/**
 * Анимация выхода по кнопке «ВЫХОД» (10 с). Эффекты чередуются по кругу: воронка, распад на частицы,
 * гиперпрыжок, разбитый экран. Номер следующего эффекта запоминается между запусками приложения.
 */
@Composable
fun ExitOverlay(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val idx = remember {
        val prefs = ctx.getSharedPreferences("exit_fx", Context.MODE_PRIVATE)
        val cur = prefs.getInt("next", 0) % 4
        prefs.edit().putInt("next", (cur + 1) % 4).apply()
        cur
    }
    when (idx) {
        0 -> ExitOverlayVortex(onDone)
        1 -> ExitOverlayParticles(onDone)
        2 -> ExitOverlayHyperjump(onDone)
        else -> ExitOverlayCrack(onDone)
    }
}

/**
 * Общая «рамка» для всех эффектов: звук выхода, прогресс 0..1 за [durationMs], холст на весь экран
 * (нажатия блокируются), затем короткая пауза и [onDone].
 */
@Composable
internal fun ExitCanvas(
    durationMs: Int = 10000,
    onDone: () -> Unit,
    loop: Boolean = false,
    onTap: (() -> Unit)? = null,
    render: DrawScope.(Float) -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (loop) {
            // режим заставки: без звука выхода, эффект повторяется, пока пользователь не коснётся экрана
            while (true) {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(durationMs, easing = LinearEasing))
                kotlinx.coroutines.delay(600)
            }
        } else {
            AudioEngine.playExit()
            progress.animateTo(1f, tween(durationMs, easing = LinearEasing))
            kotlinx.coroutines.delay(250)
            onDone()
        }
    }
    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap?.invoke() }) }
    ) {
        if (loop) {
            // заставка: весь эффект слегка «дышит» от центра в такт музыке
            val k = 1f + 0.04f * MusicPulse.pulse.floatValue
            withTransform({ scale(k, k) }) { this.render(progress.value) }
        } else {
            this.render(progress.value)
        }
    }
}

/** Классика: ударные кольца, чёрные шторы, светящаяся линия, точка, вспышка. */
@Composable
fun ExitOverlayCrt(onDone: () -> Unit) {
    ExitCanvas(onDone = onDone) { p -> drawExit(p) }
}

internal fun exitSmooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

internal fun exitFract(x: Float): Float = x - kotlin.math.floor(x)

/** Детерминированный «случайный» 0..1 по номеру и соли (одинаков в каждом кадре). */
internal fun exitHash01(n: Int, salt: Int): Float {
    var x = n * 374761393 + salt * 668265263
    x = (x xor (x ushr 13)) * 1274126177
    x = x xor (x ushr 16)
    return (x and 0xFFFF) / 65535f
}

/** Цвет с прозрачностью, безопасно обрезанной до 0..1. */
internal fun Color.withA(alpha: Float): Color = this.copy(alpha = alpha.coerceIn(0f, 1f))

private fun smooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun DrawScope.drawExit(p: Float) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val cy = h / 2f
    val u = 1.dp.toPx()
    val origin = Offset(w * 0.20f, h - 64.dp.toPx())

    // A (0–0.30): затемнение, ударные кольца от кнопки и цветные «помехи»
    val a = (p / 0.30f).coerceIn(0f, 1f)
    drawRect(Color.Black.copy(alpha = 0.60f * smooth(a)))
    for (k in 0..2) {
        val ph = ((p * 3.0f) - k * 0.22f).coerceIn(0f, 1f)
        if (ph in 0.001f..0.999f) {
            val rr = max(w, h) * 1.1f * ph
            val col = when (k) {
                0 -> NeonRed
                1 -> NeonMagenta
                else -> NeonCyan
            }
            drawCircle(col.copy(alpha = (1f - ph) * 0.6f), rr, origin, style = Stroke(8f * u * (1f - ph) + 1f * u))
            drawCircle(Color.White.copy(alpha = (1f - ph) * 0.5f), rr, origin, style = Stroke(1.6f * u))
        }
    }
    if (p < 0.34f) {
        val seed = (p * 40f).toInt()
        for (i in 0 until 9) {
            val yy = ((sin((i * 12.9898f + seed * 78.233f)) * 43758.547f).let { it - kotlin.math.floor(it) }) * h
            val off = (((sin(i * 4.1f + seed * 1.7f) * 0.5f)) * 36f * u)
            val col = if (i % 2 == 0) NeonCyan else NeonMagenta
            drawRect(col.copy(alpha = 0.22f * (1f - a * 0.4f)), Offset(off, yy), Size(w * 0.8f, 2.2f * u))
        }
    }

    // B (0.28–0.62): чёрные шторы сходятся к центру, остаётся светящаяся полоса
    val b = smooth((p - 0.28f) / 0.34f)
    if (p >= 0.28f) {
        val bar = (h / 2f) * b
        drawRect(Color.Black, Offset(0f, 0f), Size(w, bar))
        drawRect(Color.Black, Offset(0f, h - bar), Size(w, bar))
        val gapH = (h - 2f * bar).coerceAtLeast(2.5f * u)
        if (b > 0.80f) {
            val glow = smooth((b - 0.80f) / 0.20f)
            drawRect(NeonCyan.copy(alpha = 0.35f * glow), Offset(0f, cy - gapH / 2f - 6f * u), Size(w, gapH + 12f * u))
            drawRect(Color.White.copy(alpha = 0.95f * glow), Offset(0f, cy - gapH / 2f), Size(w, gapH))
        }
    }

    // C (0.62–0.84): линия сжимается к центру в точку
    if (p >= 0.62f) {
        drawRect(Color.Black)
        val c = smooth((p - 0.62f) / 0.22f)
        val half = (w / 2f) * (1f - c) + 3f * u
        val th = (2.5f * u) * (1f - 0.4f * c) + 1f * u
        drawLine(NeonCyan.copy(alpha = 0.35f), Offset(cx - half, cy), Offset(cx + half, cy), th * 5f, StrokeCap.Round)
        drawLine(Color.White, Offset(cx - half, cy), Offset(cx + half, cy), th, StrokeCap.Round)
        drawCircle(
            Brush.radialGradient(listOf(Color.White, NeonCyan.copy(alpha = 0.6f), Color.Transparent), center = Offset(cx, cy), radius = 22f * u * (0.5f + c)),
            radius = 22f * u * (0.5f + c), center = Offset(cx, cy)
        )
    }

    // D (0.84–1): вспышка точки, лучи и кольцо, затем чёрный экран
    if (p >= 0.84f) {
        drawRect(Color.Black)
        val d = ((p - 0.84f) / 0.16f).coerceIn(0f, 1f)
        val fl = sin(PI.toFloat() * smooth(d))
        val len = max(w, h) * 0.55f * smooth(d)
        for (i in 0 until 12) {
            val ang = (i * 30f + 15f * d) * (PI.toFloat() / 180f)
            val col = if (i % 2 == 0) NeonMagenta else NeonCyan
            drawLine(
                col.copy(alpha = (1f - d) * 0.8f),
                Offset(cx, cy),
                Offset(cx + cos(ang) * len, cy + sin(ang) * len),
                (3f - 2f * d) * u,
                StrokeCap.Round
            )
        }
        drawCircle(NeonRed.copy(alpha = (1f - d) * 0.9f), max(w, h) * 0.45f * smooth(d), Offset(cx, cy), style = Stroke(5f * u * (1f - d) + 1f * u))
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = fl), NeonCyan.copy(alpha = 0.5f * fl), Color.Transparent), center = Offset(cx, cy), radius = 90f * u * fl + 4f * u),
            radius = 90f * u * fl + 4f * u, center = Offset(cx, cy)
        )
    }
}
