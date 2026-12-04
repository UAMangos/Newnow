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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.invisible.app.audio.MusicPulse
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

private val CubesBackground = Color(0xFF04060B)

/** Нежный неон, без белого: циан, синий, фиолетовый, розовый, мята. */
private val SoftNeon = arrayOf(
    Color(0xFF22D3EE),
    Color(0xFF5B8CFF),
    Color(0xFFA070FF),
    Color(0xFFFF5CC8),
    Color(0xFF2EE6A8)
)

private const val GRID = 10                 // сетка 10 x 10 = 100 кубиков
private const val CUBES = GRID * GRID
private const val GROUP = 5                // каждые 5 кубиков в ряду — одна связка
private const val GROUPS = CUBES / GROUP   // 20 связок
private const val CUBE_HALF = 0.27f        // половина ребра кубика в клетках (кубики совсем маленькие)
private const val ELEV = 0.62f             // наклон камеры вниз, радианы

private fun softNeon(x: Float): Color {
    val n = SoftNeon.size
    val f = (x - floor(x)) * n
    val i = f.toInt().coerceIn(0, n - 1)
    return lerp(SoftNeon[i], SoftNeon[(i + 1) % n], f - i)
}

/** Состояние между кадрами: вспышка каждой связки, порядок отрисовки и временные буферы. */
private class CubeState {
    val env = FloatArray(GROUPS)
    var peak = 0.3f
    var lastNs = 0L
    val order = IntArray(CUBES) { it }
    val xr = FloatArray(CUBES)
    val zr = FloatArray(CUBES)
    val px = FloatArray(4)
    val pyB = FloatArray(4)
    val pyT = FloatArray(4)
    val pz = FloatArray(4)
    val px2 = FloatArray(4)
}

/**
 * Заставка «Неоновый эквалайзер»: настоящая объёмная сетка 10 x 10 из совсем маленьких кубиков
 * парит над тёмной сеткой-полом, камера медленно облетает её по кругу. Кубики собраны в связки по 5
 * (в ряду по две связки): связка поднимается и опускается как одна «планка» эквалайзера, её кубики
 * соединены тонким неоновым стержнем, а на полу под ней загорается подсветка. У каждой связки своя
 * чувствительность и своё затухание, поэтому сетка играет разными голосами. Без музыки кубики тихо
 * покачиваются волной. Касание экрана закрывает заставку.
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
    val path = remember { Path() }
    val state = remember { CubeState() }

    Canvas(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) }
    ) {
        drawLattice(time.value, MusicPulse.pulse.floatValue, path, state)
    }
}

private fun DrawScope.drawLattice(t: Float, beatRaw: Float, path: Path, st: CubeState) {
    val w = size.width
    val h = size.height
    drawRect(CubesBackground)

    val u = 1.dp.toPx()
    val tau = (2.0 * PI).toFloat()

    // время кадра и нормированный удар музыки 0..1 (подстраивается под громкость трека)
    val now = System.nanoTime()
    val dt = if (st.lastNs == 0L) 0.016f else ((now - st.lastNs) / 1_000_000_000f).coerceIn(0f, 0.1f)
    st.lastNs = now
    st.peak = max(0.25f, max(st.peak - dt * 0.05f, beatRaw))
    val beat = (beatRaw / st.peak).coerceIn(0f, 1f)

    // реакция связок: у каждой своя чувствительность и скорость затухания
    for (g in 0 until GROUPS) {
        val thr = 0.08f + 0.50f * exitHash01(g, 11)
        val react = ((beat - thr) / (1f - thr)).coerceIn(0f, 1f)
        val decay = 1.8f + 3.0f * exitHash01(g, 12)
        st.env[g] = max(react, st.env[g] - dt * decay)
    }

    // камера: медленный облёт, один круг за 60 секунд
    val th = tau * t
    val cs = cos(th)
    val sn = sin(th)
    val sinP = sin(ELEV)
    val cosP = cos(ELEV)
    val scale = w * 0.92f / 14.4f           // размер клетки в пикселях
    val cx = w / 2f
    val cy = h * 0.56f
    val wph = tau * t * 8f                  // 8 полных волн за круг: на стыке цикла скачка нет

    // положение центров кубиков после поворота + сортировка «дальние → ближние»
    for (i in 0 until CUBES) {
        val x = (i % GRID) - 4.5f
        val z = (i / GRID) - 4.5f
        st.xr[i] = x * cs + z * sn
        st.zr[i] = -x * sn + z * cs
    }
    for (i in 1 until CUBES) {
        val k = st.order[i]
        val v = st.zr[k]
        var j = i - 1
        while (j >= 0 && st.zr[st.order[j]] > v) {
            st.order[j + 1] = st.order[j]
            j--
        }
        st.order[j + 1] = k
    }

    // 1. пол: тонкая неоновая сетка и подсветка под поднятыми связками
    val floorCol = softNeon(t * 2f + 0.3f)
    for (i in 0..GRID) {
        val o = i - 5f
        // линия вдоль одной оси
        fun fx(x: Float, z: Float) = cx + (x * cs + z * sn) * scale
        fun fy(x: Float, z: Float) = cy + ((-x * sn + z * cs) * sinP) * scale
        drawLine(floorCol.copy(alpha = 0.10f), Offset(fx(o, -5f), fy(o, -5f)), Offset(fx(o, 5f), fy(o, 5f)), 1f * u)
        drawLine(floorCol.copy(alpha = 0.10f), Offset(fx(-5f, o), fy(-5f, o)), Offset(fx(5f, o), fy(5f, o)), 1f * u)
    }
    for (g in 0 until GROUPS) {
        val e = st.env[g]
        if (e < 0.03f) continue
        val gz = (g / 2) - 4.5f
        val gx0 = if (g % 2 == 0) -5f else 0f
        val col = softNeon(t * 2f + (gx0 + 2.5f + 4.5f + (g / 2)) * 0.045f)
        path.reset()
        for (q in 0 until 4) {
            val lx = gx0 + (if (q == 1 || q == 2) 5f else 0f)
            val lz = gz + (if (q >= 2) 0.5f else -0.5f)
            val sx = cx + (lx * cs + lz * sn) * scale
            val sy = cy + ((-lx * sn + lz * cs) * sinP) * scale
            if (q == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
        }
        path.close()
        drawPath(path, col.copy(alpha = 0.05f + 0.22f * e))
    }

    // 2. стержни связок: тонкая неоновая нить через центры пяти кубиков и столбики к полу
    for (i in 0 until CUBES) {
        val ix = i % GRID
        val iz = i / GRID
        val g = iz * 2 + ix / GROUP
        val e = st.env[g]
        val dist = sqrt((ix - 4.5f) * (ix - 4.5f) + (iz - 4.5f) * (iz - 4.5f))
        val lift = 0.35f + 0.18f * (0.5f + 0.5f * sin(wph - dist * 0.55f)) +
            2.6f * e * (0.82f + 0.18f * cos((ix % GROUP) * 0.8f - wph * 3f))
        val col = softNeon(t * 2f + (ix + iz) * 0.045f)
        val sx = cx + st.xr[i] * scale
        val syC = cy + (st.zr[i] * sinP - lift * cosP) * scale
        val syF = cy + (st.zr[i] * sinP) * scale
        // столбик от пола к кубику
        drawLine(col.copy(alpha = 0.05f + 0.22f * e), Offset(sx, syF), Offset(sx, syC), 1f * u)
        // нить к следующему кубику своей связки
        if (ix % GROUP != GROUP - 1) {
            val n = i + 1
            val nlift = 0.35f + 0.18f * (0.5f + 0.5f * sin(wph - sqrt((ix - 3.5f) * (ix - 3.5f) + (iz - 4.5f) * (iz - 4.5f)) * 0.55f)) +
                2.6f * e * (0.82f + 0.18f * cos(((ix + 1) % GROUP) * 0.8f - wph * 3f))
            val nx = cx + st.xr[n] * scale
            val ny = cy + (st.zr[n] * sinP - nlift * cosP) * scale
            drawLine(col.copy(alpha = 0.18f + 0.50f * e), Offset(sx, syC), Offset(nx, ny), (1f + 1.2f * e) * u, StrokeCap.Round)
        }
    }

    // 3. кубики: от дальних к ближним, настоящие грани с учётом поворота камеры
    val a = CUBE_HALF
    for (n in 0 until CUBES) {
        val i = st.order[n]
        val ix = i % GRID
        val iz = i / GRID
        val g = iz * 2 + ix / GROUP
        val e = st.env[g]
        val dist = sqrt((ix - 4.5f) * (ix - 4.5f) + (iz - 4.5f) * (iz - 4.5f))
        val calm = 0.5f + 0.5f * sin(wph - dist * 0.55f)
        val lift = 0.35f + 0.18f * calm + 2.6f * e * (0.82f + 0.18f * cos((ix % GROUP) * 0.8f - wph * 3f))
        val glow = (0.35f + 0.25f * calm + 0.65f * e).coerceIn(0f, 1f)
        val hue = softNeon(t * 2f + (ix + iz) * 0.045f)
        val yb = lift - a
        val yt = lift + a

        // углы квадрата-основания после поворота камеры
        for (k in 0 until 4) {
            val lx = if (k == 1 || k == 2) a else -a
            val lz = if (k >= 2) a else -a
            val rx = st.xr[i] + lx * cs + lz * sn
            val rz = st.zr[i] - lx * sn + lz * cs
            st.px[k] = cx + rx * scale
            st.px2[k] = rx
            st.pz[k] = rz
            st.pyB[k] = cy + (rz * sinP - yb * cosP) * scale
            st.pyT[k] = cy + (rz * sinP - yt * cosP) * scale
        }

        // мягкое неоновое гало
        val ccx = cx + st.xr[i] * scale
        val ccy = cy + (st.zr[i] * sinP - lift * cosP) * scale
        drawCircle(hue.copy(alpha = 0.04f + 0.14f * glow), a * scale * (2.6f + 1.2f * e), Offset(ccx, ccy))

        // боковые грани, обращённые к камере
        for (k in 0 until 4) {
            val k2 = (k + 1) % 4
            val midZ = (st.pz[k] + st.pz[k2]) * 0.5f
            if (midZ <= st.zr[i]) continue
            val midX = (st.px2[k] + st.px2[k2]) * 0.5f
            val side = if (midX > st.xr[i]) 0.12f else 0.20f
            path.reset()
            path.moveTo(st.px[k], st.pyT[k])
            path.lineTo(st.px[k2], st.pyT[k2])
            path.lineTo(st.px[k2], st.pyB[k2])
            path.lineTo(st.px[k], st.pyB[k])
            path.close()
            drawPath(path, lerp(Color(0xFF03050A), hue, side + 0.14f * glow))
            // неоновые рёбра грани
            val ec = hue.copy(alpha = 0.40f + 0.50f * glow)
            drawLine(ec, Offset(st.px[k], st.pyT[k]), Offset(st.px[k], st.pyB[k]), 1f * u)
            drawLine(ec, Offset(st.px[k2], st.pyT[k2]), Offset(st.px[k2], st.pyB[k2]), 1f * u)
            drawLine(ec, Offset(st.px[k], st.pyB[k]), Offset(st.px[k2], st.pyB[k2]), 1f * u)
        }

        // верхняя грань
        path.reset()
        path.moveTo(st.px[0], st.pyT[0])
        path.lineTo(st.px[1], st.pyT[1])
        path.lineTo(st.px[2], st.pyT[2])
        path.lineTo(st.px[3], st.pyT[3])
        path.close()
        drawPath(path, lerp(Color(0xFF05080F), hue, 0.30f + 0.28f * glow))
        drawPath(path, hue.copy(alpha = (0.55f + 0.45f * glow).coerceIn(0f, 1f)), style = Stroke(1.2f * u))
    }
}
