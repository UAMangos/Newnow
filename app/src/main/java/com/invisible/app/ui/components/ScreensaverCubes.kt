package com.invisible.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.invisible.app.audio.MusicPulse
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private val CubesBackground = Color(0xFF04060B)
private val CubeDark = Color(0xFF03050A)

/** Нежный неон, без белого: циан, синий, фиолетовый, розовый, мята. */
private val SoftNeon = arrayOf(
    Color(0xFF22D3EE),
    Color(0xFF5B8CFF),
    Color(0xFFA070FF),
    Color(0xFFFF5CC8),
    Color(0xFF2EE6A8)
)

private const val COLS = 15                     // кубиков в ряду по ширине экрана (мелкие, их много)
private const val SQ3 = 1.7320508f
private const val RIPPLES = 6
private const val RIPPLE_LIFE = 1.4f           // секунд

private fun softNeon(x: Float): Color {
    val n = SoftNeon.size
    val f = (x - floor(x)) * n
    val i = f.toInt().coerceIn(0, n - 1)
    return lerp(SoftNeon[i], SoftNeon[(i + 1) % n], f - i)
}

/** Состояние между кадрами: время, мягкий удар музыки, касания. */
private class WallState {
    var lastNs = 0L
    var clock = 0f
    var peak = 0.3f
    var beat = 0f
    // палец на экране и круги от его движения
    var touching = false
    var tx = 0f
    var ty = 0f
    var touchGain = 0f
    val rx = FloatArray(RIPPLES)
    val ry = FloatArray(RIPPLES)
    val rt = FloatArray(RIPPLES) { -100f }
    var rNext = 0
    fun addRipple(x: Float, y: Float) {
        rx[rNext] = x
        ry[rNext] = y
        rt[rNext] = clock
        rNext = (rNext + 1) % RIPPLES
    }
}

/**
 * Заставка «Неоновые кубики»: стена из объёмных кубиков заполняет весь экран. Кубики не вращаются и стоят
 * на месте (плотная «изометрическая» укладка без пустот). Цвет переливается волной по всей стене, как
 * неоновая подсветка. Ряды кубиков плавно поднимаются и опускаются волной (в ритме музыки: чем громче бас,
 * тем больше размах), цвета переливаются сами. Палец, который ведёт по экрану, зажигает кубики и пускает круги.
 * Короткое касание (без движения) закрывает заставку.
 */
@Composable
fun NeonCubesScreensaver(onTap: () -> Unit) {
    val inf = rememberInfiniteTransition(label = "cubes")
    val time = inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(60000, easing = LinearEasing)),
        label = "cubesTime"
    )
    val face = remember { Path() }
    val edge = remember { Path() }
    val state = remember { WallState() }

    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var moved = false
                    var lastX = down.position.x
                    var lastY = down.position.y
                    val step = 70f
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull() ?: break
                        if (!ch.pressed) break
                        val dx = ch.position.x - down.position.x
                        val dy = ch.position.y - down.position.y
                        if (!moved && sqrt(dx * dx + dy * dy) > viewConfiguration.touchSlop) moved = true
                        if (moved) {
                            state.touching = true
                            state.tx = ch.position.x
                            state.ty = ch.position.y
                            val sx = ch.position.x - lastX
                            val sy = ch.position.y - lastY
                            if (sqrt(sx * sx + sy * sy) > step) {
                                state.addRipple(ch.position.x, ch.position.y)
                                lastX = ch.position.x
                                lastY = ch.position.y
                            }
                            ch.consume()
                        }
                    }
                    state.touching = false
                    if (!moved) onTap()
                }
            }
    ) {
        drawCubeWall(time.value, MusicPulse.pulse.floatValue, face, edge, state)
    }
}

private fun DrawScope.drawCubeWall(t: Float, beatRaw: Float, face: Path, edge: Path, st: WallState) {
    val w = size.width
    val h = size.height
    drawRect(CubesBackground)

    val u = 1.dp.toPx()
    val tau = (2.0 * PI).toFloat()

    // время кадра
    val now = System.nanoTime()
    val dt = if (st.lastNs == 0L) 0.016f else ((now - st.lastNs) / 1_000_000_000f).coerceIn(0f, 0.1f)
    st.lastNs = now
    st.clock += dt

    // музыка: нормируем и сглаживаем (быстро не дёргается), даёт только лёгкую добавку к свечению
    st.peak = max(0.25f, max(st.peak - dt * 0.05f, beatRaw))
    val target = (beatRaw / st.peak).coerceIn(0f, 1f)
    val rate = if (target > st.beat) 3.0f else 1.2f
    st.beat += (target - st.beat) * min(1f, dt * rate)
    val music = st.beat * 0.16f

    // палец: плавно включается и выключается
    st.touchGain += ((if (st.touching) 1f else 0f) - st.touchGain) * min(1f, dt * 6f)

    // геометрия укладки: шестиугольные «соты», в каждой куб (верх + две боковые грани)
    val rad = w / (COLS * SQ3)                 // радиус соты
    val dx = w / COLS                          // шаг по горизонтали
    val dy = rad * 1.5f                        // шаг по вертикали
    val rows = ceil(h / dy).toInt() + 2

    val sigma = w * 0.07f                      // ширина кольца-волны от пальца
    val holdR = w * 0.16f                      // радиус свечения под пальцем
    val strokeGlow = 2.4f * u
    val strokeThin = 0.9f * u

    for (r in -1..rows) {
        val odd = (r and 1) == 1
        // ряд плавно поднимается и опускается волной сверху вниз (период 4 с), музыка усиливает размах
        val rowWave = sin(tau * 15f * t - r * 0.55f)
        val lift = rad * 0.55f * rowWave * (0.45f + 0.55f * st.beat)
        for (c in -1..COLS) {
            val cx = c * dx + dx * 0.5f + (if (odd) dx * 0.5f else 0f)
            val cy = r * dy + rad - lift
            val nx = cx / w
            val ny = cy / h

            // волна яркости идёт по диагонали; без скачка на стыке цикла (30 периодов за 60 с)
            val wave = 0.5f + 0.5f * sin(tau * 30f * t - (nx * 1.6f + ny * 2.4f) * tau * 0.6f)
            // мягкое «сердцебиение»: период 2,4 с, чуть запаздывает по экрану, фаза сглажена
            val hb0 = 0.5f + 0.5f * sin(tau * 25f * t - (nx + ny) * 0.8f)
            val hb = hb0 * hb0 * (3f - 2f * hb0)

            // касания: свечение под пальцем и расходящиеся круги
            var flare = 0f
            if (st.touchGain > 0.01f) {
                val ddx = cx - st.tx
                val ddy = cy - st.ty
                flare += st.touchGain * exp(-(ddx * ddx + ddy * ddy) / (holdR * holdR))
            }
            for (k in 0 until RIPPLES) {
                val age = st.clock - st.rt[k]
                if (age < 0f || age > RIPPLE_LIFE) continue
                val ddx = cx - st.rx[k]
                val ddy = cy - st.ry[k]
                val d = sqrt(ddx * ddx + ddy * ddy)
                val ringR = age * w * 0.40f
                val z = (d - ringR) / sigma
                flare += exp(-z * z) * (1f - age / RIPPLE_LIFE)
            }
            flare = flare.coerceIn(0f, 1f)

            val glow = (0.30f + 0.26f * wave + 0.16f * hb + 0.10f * rowWave + music + 0.55f * flare).coerceIn(0f, 1f)
            val hue = softNeon(t * 10f - (nx * 0.90f + ny * 0.60f) + r * 0.07f)

            // размер дышит: между кубиками остаётся тонкий тёмный зазор
            val rs = rad * min(0.97f, 0.86f + 0.06f * hb + 0.04f * flare + 0.10f * music)
            val rc = rs * SQ3 * 0.5f

            val ptX = cx
            val ptY = cy - rs
            val urX = cx + rc
            val urY = cy - rs * 0.5f
            val lrX = cx + rc
            val lrY = cy + rs * 0.5f
            val bX = cx
            val bY = cy + rs
            val llX = cx - rc
            val llY = cy + rs * 0.5f
            val ulX = cx - rc
            val ulY = cy - rs * 0.5f

            // верхняя грань (самая светлая)
            face.reset()
            face.moveTo(ptX, ptY); face.lineTo(urX, urY); face.lineTo(cx, cy); face.lineTo(ulX, ulY); face.close()
            drawPath(face, lerp(CubeDark, hue, 0.22f + 0.40f * glow))
            // левая грань
            face.reset()
            face.moveTo(cx, cy); face.lineTo(ulX, ulY); face.lineTo(llX, llY); face.lineTo(bX, bY); face.close()
            drawPath(face, lerp(CubeDark, hue, 0.10f + 0.26f * glow))
            // правая грань (самая тёмная)
            face.reset()
            face.moveTo(cx, cy); face.lineTo(urX, urY); face.lineTo(lrX, lrY); face.lineTo(bX, bY); face.close()
            drawPath(face, lerp(CubeDark, hue, 0.05f + 0.16f * glow))

            // неоновые рёбра: внешний контур
            edge.reset()
            edge.moveTo(ptX, ptY); edge.lineTo(urX, urY); edge.lineTo(lrX, lrY)
            edge.lineTo(bX, bY); edge.lineTo(llX, llY); edge.lineTo(ulX, ulY); edge.close()
            val glowCol = hue.copy(alpha = 0.08f + 0.18f * glow)
            val thinCol = hue.copy(alpha = (0.45f + 0.50f * glow).coerceIn(0f, 1f))
            drawPath(edge, glowCol, style = Stroke(strokeGlow, join = StrokeJoin.Round))
            drawPath(edge, thinCol, style = Stroke(strokeThin, join = StrokeJoin.Round))
            // внутренние рёбра «Y»
            edge.reset()
            edge.moveTo(ulX, ulY); edge.lineTo(cx, cy); edge.lineTo(urX, urY)
            edge.moveTo(cx, cy); edge.lineTo(bX, bY)
            drawPath(edge, glowCol, style = Stroke(strokeGlow, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(edge, thinCol, style = Stroke(strokeThin, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
