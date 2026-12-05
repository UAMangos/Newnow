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
import androidx.compose.ui.graphics.drawscope.Stroke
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

/** Всего шаров: 22. Мелкие в глубине (дальний план, тусклее), крупные спереди (ближний план, ярче). */
private const val BUBBLE_COUNT = 22

/**
 * AGSL: один шар = непрозрачная тёмно-глянцевая 3D-сфера #070B14 (передние шары честно перекрывают задние)
 * с неоновым ободком Френеля, внутренним вращающимся энергетическим ядром и наклонным вращающимся кольцом.
 * Сверху мягкий стеклянный блик. Снаружи шар окружён аддитивным неоновым свечением; в момент натяжения
 * перед лопаньем вспыхивает (uF 0..1). Цвета считаются в half (fp16), геометрия в float.
 * Две краски шара приходят уже готовыми из таблицы палитры.
 *
 * uC — центр, px; uP = (радиус px, фаза, прозрачность, ближний план 0..1);
 * uD = (cos, sin направления движения, растяжение вдоль движения, покачивание); uT — время, с; uF — вспышка.
 */
private const val BUBBLE_AGSL = """
uniform float2 uC;
uniform float4 uP;
uniform float4 uD;
uniform float3 uCa;
uniform float3 uCb;
uniform float uT;
uniform float uF;

float2 rot2(float2 v, float a) {
    float c = cos(a);
    float s = sin(a);
    return float2(v.x * c - v.y * s, v.x * s + v.y * c);
}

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
    float fl = uF;
    half3 ca = half3(uCa);
    half3 cb = half3(uCb);

    // аддитивное неоновое свечение вокруг шара (при вспышке сильнее)
    float gl = exp(-max(d - 1.0, 0.0) * 5.5) * (1.0 - smoothstep(1.04, 1.62, d)) * (1.0 - cov);
    half3 glowRGB = mix(ca, cb, half(clamp(0.5 + 0.5 * q.y, 0.0, 1.0))) * half(gl * (0.34 + 0.30 * nearK + 0.90 * fl) * al);
    if (cov <= 0.0) {
        return half4(glowRGB, half(gl * 0.02));
    }

    float z = sqrt(max(1.0 - d * d, 0.0));
    float f = 1.0 - z;
    float f2 = f * f;
    float fres = f2 * (0.75 + 0.25 * f);

    // переливы жидкого неона по ободку
    float s1 = sin(dot(q, float2(3.1, 2.3)) + uT * 1.1 + uP.y * 6.2831);
    float s2 = sin(dot(q, float2(-2.4, 4.0)) - uT * 0.8 + uP.y * 3.0);
    float flow = clamp(0.5 + 0.25 * s1 + 0.25 * s2, 0.0, 1.0);
    half3 rim = mix(ca, cb, half(flow));

    // тёмная глянцевая непрозрачная сердцевина #070B14
    half3 col = half3(0.027, 0.043, 0.078);
    // лёгкий объём: чуть светлее у верхнего левого края
    col += half3(0.020, 0.030, 0.050) * half(smoothstep(0.2, 1.0, dot(q, float2(-0.55, -0.83)) + 0.3) * z);

    // внутреннее энергетическое ядро: пульсирует, внутри вращается рисунок
    float pulse = 0.78 + 0.22 * sin(uT * 3.2 + uP.y * 6.2831);
    float2 c0 = q - float2(0.0, 0.04);
    float dc = length(c0);
    float2 rc = rot2(c0, uT * 2.2 + uP.y * 6.2831);
    float swirl = 0.55 + 0.45 * sin(rc.x * 15.0 + rc.y * 4.0);
    float mask = 1.0 - smoothstep(0.10, 0.36, dc);
    float coreGlow = exp(-dc * dc * 30.0) * pulse;
    float hot = exp(-dc * dc * 140.0);
    half3 coreCol = mix(cb, ca, half(0.5 + 0.5 * sin(uT * 1.3 + uP.y * 6.2831)));
    col += coreCol * half(0.60 * coreGlow + 0.55 * mask * swirl * pulse);
    col += mix(coreCol, half3(1.0), half(0.65)) * half(0.95 * hot * pulse);

    // наклонное вращающееся энергетическое кольцо вокруг ядра (дальняя половина тусклее)
    float2 rr = rot2(q, uT * 1.3 + uP.y * 4.0);
    float ee = length(float2(rr.x / 0.60, rr.y / 0.17));
    float rd = abs(ee - 1.0) * 0.17;
    float band = exp(-rd * rd * 1800.0);
    float front = 0.35 + 0.65 * smoothstep(-0.05, 0.05, rr.y);
    col += mix(ca, half3(1.0), half(0.30)) * half(0.95 * band * front * (1.0 - smoothstep(0.80, 0.97, d)));

    // насыщенный ободок Френеля и тонкая светлая кромка
    col += rim * half(1.45 * fres + 0.9 * f2 * f2 * f);
    col += mix(rim, half3(1.0), half(0.35)) * half(smoothstep(0.93, 0.995, d) * 0.85);
    // цветной рефлекс снизу
    float refl = smoothstep(0.30, 0.95, dot(q, float2(0.18, 0.98))) * smoothstep(0.55, 0.92, d);
    col += cb * half(0.55 * refl);

    // стеклянный блик сверху-слева
    float2 qn = q / max(d, 0.0001);
    float cosA = dot(qn, float2(-0.46, -0.89));
    float bandH = 1.0 - smoothstep(0.0, 0.12, abs(d - 0.80));
    float hl = bandH * smoothstep(0.05, 0.75, cosA) * (0.35 + 0.65 * smoothstep(0.55, 0.93, cosA));
    col += half3(1.0) * half(1.2 * hl);
    float dotD = length(q - float2(-0.36, -0.52));
    col += half3(1.0) * half((1.0 - smoothstep(0.0, 0.10, dotD)) * 1.1);

    // дальний план глуше
    col *= half(0.58 + 0.42 * nearK);

    // вспышка натяжения: шар белеет и светится изнутри
    col = mix(col, half3(1.0), half(0.55 * fl)) + rim * half(1.1 * fl);

    half a = half(cov * al);
    return half4(col * a + glowRGB, a + half(gl * 0.02));
}
"""

/**
 * Всё, что нужно эффекту и что создаётся один раз (drawWithCache): два RuntimeShader с кистями (рисуются по очереди,
 * поэтому кисть на каждом шаре получает свежие uniform-ы), набор готовых Stroke для ударного кольца,
 * порядок лопанья шаров и заранее выделенные массивы для эффектов лопания.
 */
@SuppressLint("NewApi")
private class BubbleGfx(u: Float) {
    val shaders = arrayOf(RuntimeShader(BUBBLE_AGSL), RuntimeShader(BUBBLE_AGSL))
    val brushes = arrayOf(ShaderBrush(shaders[0]), ShaderBrush(shaders[1]))
    var flip = 0

    // толщины ударного кольца (px): в кадре Stroke не создаются, берётся готовый по индексу
    val ringW = floatArrayOf(1.5f * u, 2.5f * u, 3.5f * u, 5f * u, 7f * u, 9f * u, 12f * u, 16f * u)
    val ringStroke = Array(ringW.size) { Stroke(ringW[it]) }

    // место шара в очереди лопанья 0..N-1 (случайный порядок, фиксирован): моменты лопанья равномерно «расслоены»
    val rank = IntArray(BUBBLE_COUNT).also { r ->
        val order = (0 until BUBBLE_COUNT).sortedBy { exitHash01(it, 102) }
        for ((pos, n) in order.withIndex()) r[n] = pos
    }

    // лопнувшие в этом кадре шары: эффекты рисуются после всех шаров
    var popN = 0
    val pcx = FloatArray(BUBBLE_COUNT)
    val pcy = FloatArray(BUBBLE_COUNT)
    val pr = FloatArray(BUBBLE_COUNT)
    val pq = FloatArray(BUBBLE_COUNT)
    val pph = FloatArray(BUBBLE_COUNT)
    val pnorm = FloatArray(BUBBLE_COUNT)
    val pseed = IntArray(BUBBLE_COUNT)

    fun ringIndex(w: Float): Int {
        var best = 0
        for (i in ringW.indices) if (ringW[i] <= w) best = i
        return best
    }
}

/**
 * Эффект «Неоновые 3D-шары», 7 секунд. Первая половина (p 0..0.5): от кнопки «ВЫХОД» вылетают упругие шары
 * (22 шт.: крупные спереди, мелкие в глубине), растут и заполняют экран. Вторая половина (p 0.5..1): шары лопаются
 * в 4 фазы за ~0,45 с, темп лопанья и сами хлопки ускоряются к концу таймера. Лопнул последний шар, экран гаснет в чёрный.
 * Время перелива и вращения ядра идёт от единого кадрового таймера frameSeconds(); ход эффекта p — от Animatable.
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
                val gfx = BubbleGfx(1.dp.toPx())
                onDrawBehind { drawBubblesExit(progress.value, clock.value, gfx) }
            }
    )
}

private const val SPAWN_END = 0.46f   // до этого момента шары появляются (наполнение экрана)
private const val POP_START = 0.50f   // с этого момента начинается лопанье
private const val POP_SPAN = 0.40f    // окно, в котором выбираются моменты лопанья (последний хлопок закончится до 0.95)
private const val POP_LEN = 0.0643f   // полная длительность лопания: 0,45 с при 7 с; к концу таймера короче

// Фазы лопания в долях длительности хлопка (0,45 с):
//  1) натяжение +25% и вспышка                 0.00 – 0.08 с   -> 0.000 – 0.178
//  2) разрыв: ударное кольцо и 8 осколков      0.08 – 0.23 с   -> 0.178 – 0.511
//  3) затухающий след (идёт под фазой 2)       0.08 – 0.43 с   -> 0.178 – 0.956
//  4) полное исчезновение                      0.43 – 0.45 с   -> 0.956 – 1.000
private const val Q_TENSION = 0.178f
private const val Q_BURST = 0.511f
private const val Q_TRAIL = 0.956f
private const val SHARDS = 8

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

    // 2. шары от дальнего (n = 0) к ближнему (n = N-1); передние непрозрачны и закрывают задние
    for (n in 0 until BUBBLE_COUNT) {
        val z = n / (BUBBLE_COUNT - 1f)           // глубина: 0 — далеко, 1 — рядом
        val nearK = z

        val h1 = exitHash01(n, 101)
        val tb = SPAWN_END * (0.90f + 0.10f * z) * h1.pow(1.15f)
        // момент лопанья: расслоённый ранг + степень 0.42 сдвигает основную массу к концу, темп нарастает
        val norm = ((gfx.rank[n] + 0.15f + 0.7f * exitHash01(n, 112)) / BUBBLE_COUNT).coerceIn(0f, 1f).pow(0.42f)
        val tPop = POP_START + POP_SPAN * norm
        val popLen = POP_LEN * (1f - 0.35f * norm)
        if (p < tb || p > tPop + popLen) continue
        val age = p - tb

        val hr = exitHash01(n, 105)
        val rBase = (15f + 55f * z.pow(1.3f)) * (0.88f + 0.24f * hr) * u
        val grow = exitSmooth(age / 0.07f)
        var r = rBase * (0.20f + 0.80f * grow)

        // путь: быстрый вылет от кнопки в свою точку экрана, затем покачивание и лёгкий подъём (ближний план — размашистее)
        val sx0 = origin.x + (exitHash01(n, 107) - 0.5f) * 30f * u
        val sy0 = origin.y + (exitHash01(n, 108) - 0.5f) * 20f * u
        val tx = w * (0.06f + 0.88f * exitHash01(n, 103))
        val ty = h * (0.05f + 0.90f * exitHash01(n, 104))
        val fly = exitSmooth(age / 0.16f)
        val e = 1f - (1f - fly) * (1f - fly)
        val swayAmp = (6f + 12f * z) * u
        val sway = sin(BUBBLE_TAU * (p * 1.5f + exitHash01(n, 109))) * swayAmp * fly
        val cxp = sx0 + (tx - sx0) * e + sway
        val cyp = sy0 + (ty - sy0) * e - (20f + 40f * z) * u * age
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
            drawBubble(gfx, cxp, cyp, r, ph, a, nearK, cdir, sdir, st, wob, 0f)
        } else {
            val q = ((p - tPop) / popLen).coerceIn(0f, 1f)
            if (q < Q_TENSION) {
                // фаза 1: натяжение +25% и нарастающая вспышка, плёнка дрожит
                val s = exitSmooth(q / Q_TENSION)
                r *= 1f + 0.25f * s
                val tremble = 0.03f * s * sin(q * 520f)
                drawBubble(gfx, cxp, cyp, r, ph, 1f, nearK, 0f, 0f, 0f, tremble, s * s)
            } else {
                // фаза 2: разрыв — оболочка гаснет за ~0,03 с, на её месте ударное кольцо и осколки
                r *= 1.25f
                val k0 = exitSmooth((q - Q_TENSION) / 0.07f)
                val a = 1f - k0
                if (a > 0f) drawBubble(gfx, cxp, cyp, r, ph, a, nearK, 0f, 0f, 0f, 0f, 1f - k0)
            }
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

    // 3. вспышки, ударные кольца, осколки и следы лопнувших шаров поверх всего (аддитивно)
    drawPops(gfx, u)

    // 4. финал: плавно гаснем в чёрный, когда лопнул последний шар
    if (p > 0.965f) {
        drawRect(Color.Black.withA(exitSmooth((p - 0.965f) / 0.035f)))
    }
}

/** Один шар: обновляем uniform-ы и рисуем круг с запасом под свечение; шейдеры идут по очереди (A, B, A, B...). */
private fun DrawScope.drawBubble(
    gfx: BubbleGfx, cx: Float, cy: Float, r: Float, ph: Float, a: Float, nearK: Float,
    cdir: Float, sdir: Float, st: Float, wob: Float, flash: Float
) {
    if (r < 0.8f || a <= 0f) return
    val i = gfx.flip
    gfx.flip = i xor 1
    val sh = gfx.shaders[i]
    val ca = lut(ph)
    val cb = lut(ph + 0.5f)
    // направление (0, 0) = нет движения: берём (1, 0), чтобы не вырождалось вращение
    val c0 = if (cdir == 0f && sdir == 0f) 1f else cdir
    sh.setFloatUniform("uC", cx, cy)
    sh.setFloatUniform("uP", r, ph, a, nearK)
    sh.setFloatUniform("uD", c0, sdir, st, wob)
    sh.setFloatUniform("uCa", ca.red, ca.green, ca.blue)
    sh.setFloatUniform("uCb", cb.red, cb.green, cb.blue)
    sh.setFloatUniform("uF", flash)
    drawCircle(gfx.brushes[i], r * 1.7f, Offset(cx, cy))
}

/**
 * Лопание после натяжения (BlendMode.Plus): яркая вспышка, ударное кольцо, 8 неоновых осколков с хвостами и затухающий след.
 * К концу таймера осколки быстрее и резче. Кольцо и разлёт живут в фазе 2, след осколков доживает до конца фазы 3.
 */
private fun DrawScope.drawPops(gfx: BubbleGfx, u: Float) {
    for (k in 0 until gfx.popN) {
        val c = Offset(gfx.pcx[k], gfx.pcy[k])
        val r = gfx.pr[k]
        val q = gfx.pq[k]
        val ph = gfx.pph[k]
        val seed = gfx.pseed[k]
        val fast = 1f + 0.6f * gfx.pnorm[k]

        if (q < Q_TENSION) {
            // конец натяжения: белая вспышка набирает силу вокруг шара
            val s = exitSmooth(q / Q_TENSION)
            drawCircle(lut(ph).withA(0.28f * s), r * 1.35f, c, blendMode = BlendMode.Plus)
            continue
        }
        if (q >= Q_TRAIL) continue

        val qb = ((q - Q_TENSION) / (Q_BURST - Q_TENSION)).coerceIn(0f, 1f)   // фаза 2: 0..1
        val qt = ((q - Q_TENSION) / (Q_TRAIL - Q_TENSION)).coerceIn(0f, 1f)   // фаза 3: 0..1

        // вспышка в момент разрыва
        if (qb < 0.45f) {
            val f = 1f - qb / 0.45f
            drawCircle(Color.White.withA(0.55f * f), r * (0.55f + 0.9f * (1f - f)), c, blendMode = BlendMode.Plus)
            drawCircle(lut(ph).withA(0.40f * f), r * (1.0f + 0.5f * (1f - f)), c, blendMode = BlendMode.Plus)
        }

        // ударное кольцо: быстро расходится и истончается
        if (qb < 1f) {
            val eb = 1f - (1f - qb) * (1f - qb) * (1f - qb)
            val rr = r * (1.05f + 1.9f * eb)
            val fadeR = (1f - qb) * (1f - qb)
            val wr = (11f - 9f * eb) * u
            val idx = gfx.ringIndex(wr)
            val col = lut(ph + 0.25f)
            drawCircle(col.withA(0.30f * fadeR), rr, c, style = gfx.ringStroke[min(idx + 1, gfx.ringStroke.size - 1)], blendMode = BlendMode.Plus)
            drawCircle(Color.White.withA(0.85f * fadeR), rr, c, style = gfx.ringStroke[idx.coerceAtMost(2)], blendMode = BlendMode.Plus)
            drawCircle(col.withA(0.80f * fadeR), rr, c, style = gfx.ringStroke[idx], blendMode = BlendMode.Plus)
        }

        // 8 неоновых осколков: быстрый старт, длинный хвост, затухающий след
        val e = 1f - (1f - qt) * (1f - qt) * (1f - qt)
        val q0 = max(0f, qt - 0.16f)
        val e0 = 1f - (1f - q0) * (1f - q0) * (1f - q0)
        val fade = (1f - qt) * (1f - qt * 0.5f)
        for (i in 0 until SHARDS) {
            val ang = BUBBLE_TAU * (i + 0.5f * exitHash01(seed + i, 22)) / SHARDS
            val sp = min(2.6f, (1.2f + 0.8f * exitHash01(seed + i, 23)) * fast)
            val d1 = r * (1.0f + 2.4f * sp * e)
            val d0 = r * (1.0f + 2.4f * sp * e0)
            val ca = cos(ang)
            val sa = sin(ang)
            val head = Offset(c.x + ca * d1, c.y + sa * d1)
            val tail = Offset(c.x + ca * d0, c.y + sa * d0)
            val col = lut(ph + i * 0.125f + 0.2f * exitHash01(seed + i, 24))
            drawLine(col.withA(0.30f * fade), tail, head, 6f * u * (1f - 0.6f * qt), StrokeCap.Round, blendMode = BlendMode.Plus)
            drawLine(col.withA(0.95f * fade), tail, head, 2.4f * u * (1f - 0.5f * qt), StrokeCap.Round, blendMode = BlendMode.Plus)
            drawCircle(
                Color.White.withA(0.80f * fade),
                (1.6f + 1.2f * exitHash01(seed + i, 25)) * u * (1f - 0.5f * qt),
                head,
                blendMode = BlendMode.Plus
            )
        }
    }
}
