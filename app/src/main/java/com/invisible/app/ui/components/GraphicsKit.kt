package com.invisible.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.max

// ============================================================================
// 1. Единый кадровый таймер
// ============================================================================

/** Время в секундах (Float) от старта таймера. Читать нужно внутри draw-лямбды: тогда перерисовка без рекомпозиции. */
val LocalFrameSeconds = staticCompositionLocalOf<State<Float>?> { null }

/** Один цикл withFrameNanos на всё поддерево. Оборачивается один раз на корне (setContent). */
@Composable
fun ProvideFrameClock(content: @Composable () -> Unit) {
    val clock = rememberFrameSeconds()
    CompositionLocalProvider(LocalFrameSeconds provides clock, content = content)
}

@Composable
fun rememberFrameSeconds(): State<Float> {
    val state = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var t0 = -1L
        while (true) {
            withFrameNanos { n ->
                if (t0 < 0L) t0 = n
                state.floatValue = (n - t0) / 1_000_000_000f
            }
        }
    }
    return state
}

/** Общий таймер, если он предоставлен корнем; иначе (превью, тесты) собственный. */
@Composable
fun frameSeconds(): State<Float> = LocalFrameSeconds.current ?: rememberFrameSeconds()

/** Доля периода 0..1 для зацикленной линейной анимации. */
fun loopPhase(timeSeconds: Float, periodSeconds: Float): Float =
    (timeSeconds % periodSeconds) / periodSeconds

// ============================================================================
// 2. Хелперы кэша на drawWithCache
// ============================================================================

/**
 * Кисти и пути собираются один раз на размер/ключи, а не на каждый кадр.
 * build возвращает лямбду рисования, которая использует уже готовые объекты.
 */
fun Modifier.neonDrawCache(build: CacheDrawScope.() -> (DrawScope.() -> Unit)): Modifier =
    drawWithCache {
        val block = build()
        onDrawBehind { block() }
    }

/**
 * Кэш одной кисти внутри draw-лямбды, когда в Modifier перейти нельзя
 * (кисть зависит от геометрии, которая считается в самой лямбде).
 * Ключ: три Float и цвет. Пока ключ не менялся, возвращается та же кисть.
 */
class CachedBrush {
    @PublishedApi internal var a = Float.NaN
    @PublishedApi internal var b = Float.NaN
    @PublishedApi internal var c = Float.NaN
    @PublishedApi internal var d = 0L
    @PublishedApi internal var brush: Brush? = null

    inline fun get(ka: Float, kb: Float, kc: Float, color: Color, build: () -> Brush): Brush {
        val kd = color.value.toLong()
        val cur = brush
        if (cur != null && ka == a && kb == b && kc == c && kd == d) return cur
        val nb = build()
        a = ka; b = kb; c = kc; d = kd; brush = nb
        return nb
    }
}

/** Горизонтальный градиент двух цветов с кэшем (полосы загрузки, индикаторы). */
class HGradientCache {
    private var sx = Float.NaN
    private var ex = Float.NaN
    private var c0 = Color.Unspecified
    private var c1 = Color.Unspecified
    private var brush: Brush? = null

    fun get(from: Color, to: Color, startX: Float, endX: Float): Brush {
        val cur = brush
        if (cur != null && startX == sx && endX == ex && from == c0 && to == c1) return cur
        val nb = Brush.horizontalGradient(listOf(from, to), startX = startX, endX = endX)
        sx = startX; ex = endX; c0 = from; c1 = to; brush = nb
        return nb
    }
}

// ============================================================================
// 3. Полоса загрузки заставки (бывший код из PlasmaBallLayer, кисть теперь в кэше)
// ============================================================================

private const val TWO_PI_F = 6.2831855f

private fun quant(c: Color): Color = Color(
    red = Math.round(c.red * 64f) / 64f,
    green = Math.round(c.green * 64f) / 64f,
    blue = Math.round(c.blue * 64f) / 64f,
    alpha = 1f
)

fun DrawScope.drawSplashLoadingBar(
    cache: HGradientCache,
    t: Float,
    skipAfterS: Float,
    core: Color,
    shell: Color,
    cy: Float,
    radius: Float
) {
    val barW = size.width * 0.56f
    val barH = 2.5.dp.toPx()
    val bx = (size.width - barW) / 2f
    val by = max(size.height * 0.93f, cy + radius * 1.62f)
    val progress = (t / skipAfterS).coerceIn(0f, 1f)
    val full = t >= skipAfterS
    val pRaw = if (full) 0.5f - 0.5f * cos((t - skipAfterS) / 1.6f * TWO_PI_F) else 0f
    val bp = pRaw * pRaw * (3f - 2f * pRaw)
    val fillAlpha = if (full) 0.55f + 0.45f * bp else 1f
    val glowBoost = if (full) 0.35f + 0.65f * bp else 0.55f
    val bh = if (full) barH * (1f + 0.5f * bp) else barH
    val bTop = by + barH / 2f - bh / 2f

    drawRoundRect(
        color = shell.copy(alpha = 0.14f),
        topLeft = Offset(bx, by),
        size = Size(barW, barH),
        cornerRadius = CornerRadius(barH / 2f, barH / 2f)
    )
    val fw = barW * progress
    if (fw > 1f) {
        // цвета плывут каждый кадр: для кисти квантуем их (64 уровня), тогда кисть пересоздаётся редко
        val brush = cache.get(quant(core), quant(shell), bx, bx + barW)
        val extra = barH * 4.5f
        drawRoundRect(
            brush = brush,
            topLeft = Offset(bx, by + barH / 2f - extra / 2f),
            size = Size(fw, extra),
            cornerRadius = CornerRadius(extra / 2f, extra / 2f),
            alpha = (glowBoost * fillAlpha * 0.35f).coerceIn(0f, 1f)
        )
        drawRoundRect(
            brush = brush,
            topLeft = Offset(bx, bTop),
            size = Size(fw, bh),
            cornerRadius = CornerRadius(bh / 2f, bh / 2f),
            alpha = fillAlpha.coerceIn(0f, 1f)
        )
        if (!full) {
            drawCircle(
                color = lerp(shell, Color.White, 0.5f).copy(alpha = 0.9f),
                radius = barH * 1.6f,
                center = Offset(bx + fw, by + barH / 2f)
            )
        }
    }
}
