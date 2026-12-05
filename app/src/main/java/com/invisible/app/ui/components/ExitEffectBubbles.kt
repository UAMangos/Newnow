package com.invisible.app.ui.components

import android.annotation.SuppressLint
import android.graphics.RuntimeShader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.invisible.app.audio.AudioEngine
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private val BubblesBackground = Color(0xFF070A12)

private const val BUBBLE_TAU = 6.2831855f

/** Неоновая палитра шаров: циан #00F3FF, маджента #FF00FF, электрик-синий, изумруд. */
private val NeonStops = arrayOf(
    Color(0xFF00F3FF),
    Color(0xFFFF00FF),
    Color(0xFF2961FF),
    Color(0xFF1AFF8C)
)

private const val LUT_N = 64

/** Таблица цветов палитры (считается один раз): в кадре никаких lerp и выделений памяти. */
private val NeonLut: Array<Color> = Array(LUT_N) { i ->
    val f = i / LUT_N.toFloat() * NeonStops.size
    val a = f.toInt().coerceIn(0, NeonStops.size - 1)
    val b = (a + 1) % NeonStops.size
    val k = f - a
    val s = k * k * (3f - 2f * k)
    val ca = NeonStops[a]
    val cb = NeonStops[b]
    Color(
        ca.red + (cb.red - ca.red) * s,
        ca.green + (cb.green - ca.green) * s,
        ca.blue + (cb.blue - ca.blue) * s,
        1f
    )
}

private fun lut(x: Float): Color = NeonLut[(exitFract(x) * LUT_N).toInt().coerceIn(0, LUT_N - 1)]

/** Всего шаров: было 420, стало ~315 (−25%): дальний план мелкие и тусклее, ближний план крупные и яркие. */
private const val BUBBLE_FAR = 215
private const val BUBBLE_NEAR = 100
private const val BUBBLE_COUNT = BUBBLE_FAR + BUBBLE_NEAR

/**
 * AGSL: один шар = плотная глянцевая 3D-сфера. Тёмная непрозрачная сердцевина #070B14 (передние шары честно
 * перекрывают задние), насыщенный неоновый ободок Френеля с переливами жидкого неона, яркий изогнутый
 * стеклянный блик сверху (HDR, до 1.5) и цветной рефлекс снизу. Снаружи шар окружён аддитивным свечением.
 * Цвета считаются в half (fp16), геометрия в float. Две краски шара приходят уже готовыми из таблицы палитры.
 *
 * uC — центр, px; uP = (радиус px, фаза, прозрачность, ближний план 0..1);
 * uD = (cos, sin направления движения, растяжение вдоль движения, покачивание); uT — время, с.
 */
private const val BUBBLE_AGSL = """
uniform float2 uC;
uniform float4 uP;
uniform float4 uD;
uniform float3 uCa;
uniform float3 uCb;
uniform float uT;

half4 main(float2 fc) {
    float R = uP.x;
    float2 p = (fc - uC) / R;
    // упругая деформация: растяжение вдоль движения и покачивание, объём сохраняется
    float2 q = float2(p.x * uD.x + p.y * uD.y, p.y * uD.x - p.x * uD.y);
    float sx = 1.0 + uD.z + uD.w;
    float sy = max(0.55, 1.0 - 0.45 * uD.z - uD.w);
    q = float2(q.x / sx, q.y / sy);
    float d = length(q);
    float aa = 1.6 / R;
    float cov = clamp((1.0 - d) / aa, 0.0, 1.0);
    float nearK = uP.w;
    float al = uP.z;
    half3 ca = half3(uCa);
    half3 cb = half3(uCb);

    // аддитивное неоновое свечение вокруг шара
    float gl = exp(-max(d - 1.0, 0.0) * 5.5) * (1.0 - smoothstep(1.04, 1.62, d)) * (1.0 - cov);
    half3 glowRGB = mix(ca, cb, half(clamp(0.5 + 0.5 * q.y, 0.0, 1.0))) * half(gl * (0.34 + 0.30 * nearK) * al);
    if (cov <= 0.0) {
        return half4(glowRGB, half(gl * 0.02));
    }

    float z = sqrt(max(1.0 - d * d, 0.0));
    float f = 1.0 - z;
    float f2 = f * f;
    float fres = f2 * (0.7 + 0.3 * f);

    // переливы жидкого неона по поверхности
    float s1 = sin(dot(q, float2(3.1, 2.3)) + uT * 1.1 + uP.y * 6.2831);
    float s2 = sin(dot(q, float2(-2.4, 4.0)) - uT * 0.8 + uP.y * 3.0);
    float flow = clamp(0.5 + 0.25 * s1 + 0.25 * s2, 0.0, 1.0);
    half3 rim = mix(ca, cb, half(flow));

    // глубокая тёмная непрозрачная сердцевина
    half3 col = half3(0.027, 0.043, 0.078);
    // слабая «жидкость» под поверхностью у края
    col += rim * half(0.16 * smoothstep(0.30, 0.95, d) * (0.6 + 0.4 * s2));
    // насыщенный ободок Френеля
    col += rim * half(1.25 * fres + 0.9 * f2 * f2 * f);
    // тонкая светлая кромка у самого края
    col += mix(rim, half3(1.0), half(0.35)) * half(smoothstep(0.93, 0.995, d) * 0.85);
    // цветной рефлекс снизу: свет, прошедший сквозь стекло
    float refl = smoothstep(0.30, 0.95, dot(q, float2(0.18, 0.98))) * smoothstep(0.45, 0.90, d);
    col += cb * half(0.75 * refl);

    // яркий изогнутый стеклянный блик сверху-слева: дуга вдоль кромки, сужается к концам
    float2 qn = q / max(d, 0.0001);
    float cosA = dot(qn, float2(-0.46, -0.89));
    float band = 1.0 - smoothstep(0.0, 0.13, abs(d - 0.80));
    float hl = band * smoothstep(0.05, 0.75, cosA) * (0.35 + 0.65 * smoothstep(0.55, 0.93, cosA));
    col += half3(1.0) * half(1.5 * hl);
    float dotD = length(q - float2(-0.36, -0.52));
    col += half3(1.0) * half((1.0 - smoothstep(0.0, 0.11, dotD)) * 1.4);
    col += half3(0.75, 0.90, 1.0) * half(0.22 * (1.0 - smoothstep(0.0, 0.35, dotD)));

    // дальний план глуше
    col *= half(0.58 + 0.42 * nearK);

    half a = half(cov * al);
    return half4(col * a + glowRGB, a + half(gl * 0.02));
}
"""

/**
 * Всё, что нужно эффекту и что создаётся один раз (drawWithCache): два RuntimeShader с кистями (рисуются по очереди,
 * поэтому кисть на каждом шаре получает свежие uniform-ы) и заранее выделенные массивы для искр.
 */
@SuppressLint("NewApi")
private class BubbleGfx {
    val shaders = arrayOf(RuntimeShader(BUBBLE_AGSL), RuntimeShader(BUBBLE_AGSL))
    val brushes = arrayOf(ShaderBrush(shaders[0]), ShaderBrush(shaders[1]))
    var flip = 0

    // лопнувшие в этом кадре шары: искры рисуются после всех шаров
    var popN = 0
    val pcx = FloatArray(BUBBLE_COUNT)
    val pcy = FloatArray(BUBBLE_COUNT)
    val pr = FloatArray(BUBBLE_COUNT)
    val pq = FloatArray(BUBBLE_COUNT)
    val pph = FloatArray(BUBBLE_COUNT)
    val pnorm = FloatArray(BUBBLE_COUNT)
    val pseed = IntArray(BUBBLE_COUNT)
}

/**
 * Эффект «Неоновые 3D-шары», 7 секунд. Первая половина (p 0..0.5): от кнопки «ВЫХОД» вылетают упругие шары двух планов,
 * растут и заполняют экран. Вторая половина (p 0.5..1): шары лопаются взрывом из 6–8 неоновых искр, темп лопанья
 * ускоряется к концу. Лопнул последний шар, экран гаснет в чёрный.
 * Время перелива и покачивания идёт от единого кадрового таймера frameSeconds(); ход эффекта p — от Animatable.
 */
@Composable
fun ExitOverlayBubbles(onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val clock = frameSeconds()
    LaunchedEffect(Unit) {
        AudioEngine.playExit()
        progress.animateTo(1f, tween(7000, easing = LinearEasing))
        kotlinx.coroutines.delay(250)
        onDone()
    }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { } }
            .drawWithCache {
                val gfx = BubbleGfx()
                onDrawBehind { drawBubblesExit(progress.value, clock.value, gfx) }
            }
    )
}

private const val SPAWN_END = 0.46f   // до этого момента шары появляются (наполнение экрана)
private const val POP_START = 0.50f   // с этого момента начинается лопанье
private const val POP_SPAN = 0.455f   // окно, в котором выбираются моменты лопанья
private const val POP_LEN = 0.050f    // длительность одного хлопка (~0,35 с при 7 с), к концу короче

private fun DrawScope.drawBubblesExit(p: Float, time: Float, gfx: BubbleGfx) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()
    val origin = Offset(w * 0.20f, h - 64.dp.toPx())

    // 1. фон быстро темнеет и скрывает экран под эффектом
    drawRect(BubblesBackground.withA(exitSmooth(p / 0.06f)))

    gfx.shaders[0].setFloatUniform("uT", time)
    gfx.shaders[1].setFloatUniform("uT", time)
    gfx.popN = 0

    // 2. шары: сначала дальний план (n < BUBBLE_FAR), затем ближний; передние непрозрачны и закрывают задние
    for (n in 0 until BUBBLE_COUNT) {
        val near = n >= BUBBLE_FAR
        val nearK = if (near) 1f else 0f

        val h1 = exitHash01(n, 101)
        val tb = (if (near) SPAWN_END else SPAWN_END * 0.90f) * h1.pow(1.15f)
        // момент лопанья: степень 0.42 сдвигает основную массу к концу, темп лопанья нарастает
        val norm = exitHash01(n, 102).pow(0.42f)
        val tPop = POP_START + POP_SPAN * norm
        val popLen = POP_LEN * (1f - 0.40f * norm)
        if (p < tb || p > tPop + popLen) continue
        val age = p - tb

        val hr = exitHash01(n, 105)
        val rBase = (if (near) 19f + 19f * hr.pow(1.3f) else 7f + 13f * hr.pow(1.6f)) * u
        val grow = exitSmooth(age / 0.07f)
        var r = rBase * (0.20f + 0.80f * grow)

        // путь: быстрый вылет от кнопки в свою точку экрана, затем покачивание и лёгкий подъём (ближний план — размашистее)
        val sx0 = origin.x + (exitHash01(n, 107) - 0.5f) * 30f * u
        val sy0 = origin.y + (exitHash01(n, 108) - 0.5f) * 20f * u
        val tx = w * (0.03f + 0.94f * exitHash01(n, 103))
        val ty = h * (0.03f + 0.94f * exitHash01(n, 104))
        val fly = exitSmooth(age / 0.16f)
        val e = 1f - (1f - fly) * (1f - fly)
        val swayAmp = (if (near) 16f else 9f) * u
        val sway = sin(BUBBLE_TAU * (p * 1.5f + exitHash01(n, 109))) * swayAmp * fly
        val cxp = sx0 + (tx - sx0) * e + sway
        val cyp = sy0 + (ty - sy0) * e - (if (near) 55f else 28f) * u * age
        val ph = exitHash01(n, 110) + p * 0.45f

        // упругая деформация: на вылете шар вытянут вдоль движения, после посадки затухающая пружина, в покое лёгкое покачивание
        val dx = tx - sx0
        val dy = ty - sy0
        val dl = max(sqrt(dx * dx + dy * dy), 1f)
        val cdir = dx / dl
        val sdir = dy / dl
        val landS = max(0f, age - 0.16f) * 7f
        val st = (0.40f * (1f - fly) + 0.15f * exp(-landS * 4.5f) * cos(landS * 21f)).coerceIn(-0.30f, 0.55f)
        val wob = 0.04f * sin(BUBBLE_TAU * (time * 0.37f + exitHash01(n, 111)))

        if (p < tPop) {
            val a = exitSmooth(age / 0.04f)
            drawBubble(gfx, cxp, cyp, r, ph, a, nearK, cdir, sdir, st, wob)
        } else {
            // хлопок: шар на миг раздувается и гаснет, из центра разлетаются искры
            val q = ((p - tPop) / popLen).coerceIn(0f, 1f)
            val a = 1f - exitSmooth(q / 0.35f)
            r *= 1f + 0.16f * exitSmooth(q / 0.30f)
            if (a > 0f) drawBubble(gfx, cxp, cyp, r, ph, a, nearK, cdir, sdir, 0f, 0.10f * q)
            val k = gfx.popN
            gfx.pcx[k] = cxp
            gfx.pcy[k] = cyp
            gfx.pr[k] = r
            gfx.pq[k] = q
            gfx.pph[k] = ph
            gfx.pnorm[k] = norm
            gfx.pseed[k] = n * 31
            gfx.popN = k + 1
        }
    }

    // 3. искры лопнувших шаров поверх всего (аддитивно)
    drawSparks(gfx, u)

    // 4. финал: плавно гаснем в чёрный, когда лопнул последний шар
    if (p > 0.965f) {
        drawRect(Color.Black.withA(exitSmooth((p - 0.965f) / 0.035f)))
    }
}

/** Один шар: обновляем uniform-ы и рисуем круг с запасом под свечение; шейдеры идут по очереди (A, B, A, B...). */
private fun DrawScope.drawBubble(
    gfx: BubbleGfx, cx: Float, cy: Float, r: Float, ph: Float, a: Float, nearK: Float,
    cdir: Float, sdir: Float, st: Float, wob: Float
) {
    if (r < 0.8f || a <= 0f) return
    val i = gfx.flip
    gfx.flip = i xor 1
    val sh = gfx.shaders[i]
    val ca = lut(ph)
    val cb = lut(ph + 0.5f)
    sh.setFloatUniform("uC", cx, cy)
    sh.setFloatUniform("uP", r, ph, a, nearK)
    sh.setFloatUniform("uD", cdir, sdir, st, wob)
    sh.setFloatUniform("uCa", ca.red, ca.green, ca.blue)
    sh.setFloatUniform("uCb", cb.red, cb.green, cb.blue)
    drawCircle(gfx.brushes[i], r * 1.7f, Offset(cx, cy))
}

/** Взрывной разлёт 6–8 ярких неоновых искр (BlendMode.Plus): быстрый старт, шлейф, к концу таймера искры резче и быстрее. */
private fun DrawScope.drawSparks(gfx: BubbleGfx, u: Float) {
    for (k in 0 until gfx.popN) {
        val c = Offset(gfx.pcx[k], gfx.pcy[k])
        val r = gfx.pr[k]
        val q = gfx.pq[k]
        val ph = gfx.pph[k]
        val seed = gfx.pseed[k]
        val fast = 1f + 0.8f * gfx.pnorm[k]
        val cnt = 6 + min(2, (exitHash01(seed, 21) * 3f).toInt())

        // короткая вспышка в центре
        if (q < 0.30f) {
            val f = 1f - q / 0.30f
            drawCircle(lut(ph).withA(0.55f * f), r * (0.5f + 0.9f * (1f - f)), c, blendMode = BlendMode.Plus)
            drawCircle(Color.White.withA(0.30f * f), r * 0.28f, c, blendMode = BlendMode.Plus)
        }

        val e = 1f - (1f - q) * (1f - q)
        val q0 = max(0f, q - 0.10f)
        val e0 = 1f - (1f - q0) * (1f - q0)
        val fade = (1f - q) * (1f - 0.6f * q)
        for (i in 0 until cnt) {
            val ang = BUBBLE_TAU * (i + 0.6f * exitHash01(seed + i, 22)) / cnt
            val sp = min(2.4f, (0.9f + 0.9f * exitHash01(seed + i, 23)) * fast)
            val d1 = r * (0.6f + 1.5f * sp * e)
            val d0 = r * (0.6f + 1.5f * sp * e0)
            val ca = cos(ang)
            val sa = sin(ang)
            val head = Offset(c.x + ca * d1, c.y + sa * d1)
            val tail = Offset(c.x + ca * d0, c.y + sa * d0)
            val col = lut(ph + i * 0.173f + 0.3f * exitHash01(seed + i, 24))
            drawLine(col.withA(0.30f * fade), tail, head, 5.5f * u * (1f - 0.6f * q), StrokeCap.Round, blendMode = BlendMode.Plus)
            drawLine(col.withA(0.95f * fade), tail, head, 2.2f * u * (1f - 0.5f * q), StrokeCap.Round, blendMode = BlendMode.Plus)
            drawCircle(
                Color.White.withA(0.75f * fade),
                (1.4f + 1.2f * exitHash01(seed + i, 25)) * u * (1f - 0.5f * q),
                head,
                blendMode = BlendMode.Plus
            )
        }
    }
}
