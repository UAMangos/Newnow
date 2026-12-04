package com.invisible.app.ui.screens

import android.graphics.RuntimeShader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import com.invisible.app.audio.AudioEngine
import com.invisible.app.audio.MusicPulse
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Плазменный шар, нарисованный AGSL-шейдером (проект работает только на Android 13+).
 *
 * Шейдер считает каждый пиксель на GPU: тёмное НЕпрозрачное стекло с Френелем и бликом, яркое ядро,
 * внутри текучие переливы трёх цветов со светящимися лентами, по краю шара острые огненные языки.
 * Язычки пламени мягко дышат в такт музыке (сглаженный пульс, без рывков), сам шар пульсирует медленно (3,6 с).
 * Если шейдер не собрался или упал при рисовании (экзотический драйвер), SplashScreen рисует прежний Canvas-вариант.
 *
 * Оптимизация под Adreno 618 (Mi 11 Lite): цвет и яркость считаются в half (fp16), фазы синусов остаются во float
 * (время растёт без предела, в half они бы дрожали), atan считается только там, где нужен угол,
 * pow с целой степенью заменены умножением, шейдер рисуется только в квадрате 2,2 радиуса вокруг шара (clipRect),
 * на uniform уходит 5 вызовов вместо 9.
 */
private const val PULSE_PERIOD_S = 3.6f
private const val PLASMA_FULL_S = 30f
private const val TWO_PI = (2.0 * PI).toFloat()

/** Должно совпадать с порогом `r > 2.2` в шейдере. */
private const val CLIP_RADII = 2.2f

private const val AGSL = """
uniform float3 iCR;   // xy = центр шара в пикселях, z = радиус
uniform float4 iP;    // x = время (с), y = пульс, z = плазма, w = пламя
uniform float3 iColA;
uniform float3 iColB;
uniform float3 iColC;

half4 main(float2 fragCoord) {
    float2 p = (fragCoord - iCR.xy) / iCR.z;
    float r = length(p);
    if (r > 2.2) {
        return half4(0.0);
    }

    // Фазы синусов остаются во float: время растёт без предела, в half фазы «дрожали» бы.
    // Всё, что связано с цветом и яркостью, считается в half (fp16 на Adreno).
    float t = iP.x;
    half pu = half(iP.y);
    half fl = half(iP.w);
    half gain = half(0.35 + 0.65 * iP.z);
    half3 colA = half3(iColA);
    half3 colB = half3(iColB);
    half3 colC = half3(iColC);

    half inside = half(1.0 - smoothstep(1.0 - 1.5 / iCR.z, 1.0, r));

    // внешнее свечение: цветное и мягкое, к r = 2.2 затухает в ноль (дальше шейдер не считается)
    half gl = half(exp(-max(r - 1.0, 0.0) * 3.6) * (1.0 - smoothstep(1.3, 3.0, r)) * (1.0 - smoothstep(1.9, 2.2, r)))
        * (0.22 + 0.16 * pu);
    half3 outCol = mix(colB, colA, 0.35) * gl;

    // угол нужен только огню и телу шара, на «пустом» свечении atan не считаем
    if (r > 0.94 && r < 1.8) {
        float th = atan(p.y, p.x);
        float tw = sin(th * 17.0 + t * 3.1 + r * 22.0) * 0.012 + sin(th * 9.0 - t * 2.3 + r * 12.0) * 0.014;
        half s1 = half(sin(th * 3.0 + t * 0.9 + 1.2 * sin(th * 2.0 - t * 0.5)));
        half s2 = half(sin(th * 5.0 - t * 1.3 + 1.5 * sin(th * 3.0 + t * 0.4)));
        half s3 = half(sin(th * 8.0 + t * 1.9 + 1.0 * sin(th * 4.0 - t * 0.7)));
        half l1 = pow(1.0 - abs(s1), 1.6);
        half l2 = pow(1.0 - abs(s2), 1.8);
        half l3 = (1.0 - abs(s3)) * (1.0 - abs(s3));
        half drive = 0.60 + 0.80 * fl;
        half h = (0.10 + 0.42 * l1 + 0.20 * l2 + 0.10 * l3) * drive * (0.55 + 0.45 * gain);
        half x = half(r + tw - 0.97) / max(h, half(0.02));
        half dens = 1.0 - smoothstep(0.0, 1.0, x);
        dens = dens * dens;
        dens *= 0.80 + 0.20 * half(sin(th * 40.0 + r * 30.0 - t * 5.0));
        half xc = clamp(x, 0.0, 1.0);
        half3 fc = mix(half3(1.0, 0.72, 0.16), half3(1.0, 0.36, 0.05), smoothstep(0.0, 0.35, xc));
        fc = mix(fc, half3(0.90, 0.08, 0.10), smoothstep(0.30, 0.85, xc));
        fc = mix(fc, colA, 0.35 * smoothstep(0.60, 1.0, xc));
        outCol += fc * dens * (1.10 + 0.50 * fl) * gain;
    }

    half3 body = half3(0.0);
    if (r < 1.02) {
        float th = atan(p.y, p.x);
        half hr = half(r);
        half r2 = hr * hr;
        half z = sqrt(max(half(0.0), 1.0 - r2));

        // тёмное стекло с глубиной, светотень снизу справа
        half2 hpos = half2(p);
        half3 base = mix(half3(0.035, 0.015, 0.11), half3(0.10, 0.045, 0.26), r2);
        base *= 1.0 - 0.38 * smoothstep(-0.1, 1.0, dot(hpos, half2(0.60, 0.80)));

        // переливы цвета внутри: медленные текучие волны трёх цветов (фазы во float)
        float2 q = p * 1.6;
        float tt = t * 0.35;
        half f1 = half(sin(q.x * 2.2 + tt + 1.7 * sin(q.y * 1.9 - tt * 1.3)));
        half f2 = half(sin(q.y * 2.6 - tt * 0.8 + 1.5 * sin(q.x * 2.1 + tt * 1.1)));
        half f3 = half(sin((q.x + q.y) * 1.8 + tt * 0.6 + 2.0 * sin(length(q) * 3.5 - tt * 1.5)));
        half f = (f1 + f2 + f3) / 3.0 * 0.5 + 0.5;
        half ring = half(0.5 + 0.5 * sin((th + 0.9 * sin(r * 3.0 - t * 0.4) + t * 0.12) * 3.0 + r * 5.0 - t * 0.8));
        half3 flowCol = mix(mix(colA, colB, smoothstep(0.30, 0.70, f)), colC, smoothstep(0.25, 0.75, ring));
        half depth = 0.55 + 0.45 * (1.0 - r2);
        half3 lit = base + flowCol * (0.46 + 0.20 * pu) * depth * gain;
        // светящиеся ленты там, где две волны совпадают
        half rb = (f1 - f2) * 4.0;
        half ribbon = exp(-rb * rb);
        lit += mix(flowCol, half3(1.0), 0.12) * ribbon * 0.30 * depth * gain;

        // ядро: мягкое свечение в центре, дышит
        half coreSize = 0.0045 + 0.0030 * pu;
        half growth = 0.45 + 0.55 * half(iP.z);
        half3 ab = mix(colA, colB, 0.3);
        lit += mix(half3(1.0), ab, 0.30) * exp(-r2 / coreSize) * (1.1 + 0.6 * pu) * growth;
        lit += ab * exp(-hr * 3.2) * (0.45 + 0.35 * pu) * growth;

        // Френель: светлый ободок по краю
        half omz = 1.0 - z;
        half fres = omz * omz * omz;
        lit += mix(colB, half3(1.0), 0.30) * fres * (0.65 + 0.30 * pu);
        lit += colB * smoothstep(0.93, 1.0, hr) * 0.35;

        // блик сверху слева: большой мягкий и маленький яркий
        half2 hp = (hpos - half2(-0.36, -0.42)) * half2(1.0, 1.7);
        lit += half3(0.85, 0.92, 1.0) * exp(-dot(hp, hp) / 0.030) * 0.22;
        half2 hq = hpos - half2(-0.43, -0.50);
        lit += half3(1.0) * exp(-dot(hq, hq) / 0.0022) * 0.60;

        body = 1.0 - exp(-lit * 1.6);
    }

    half3 outc = body * inside + outCol * (1.0 - inside);
    half ga = clamp(max(outCol.r, max(outCol.g, outCol.b)), 0.0, 1.0);
    half outA = clamp(inside + ga * (1.0 - inside), 0.0, 1.0);
    return half4(outc, outA);
}
"""

private val TRI = arrayOf(Color(0xFFFF5CDD), Color(0xFF9B5CFF), Color(0xFF3DD9FF))

private fun triColor(x: Float): Color {
    val v = (x - floor(x)) * 3f
    val i = v.toInt().coerceIn(0, 2)
    val f = v - i
    val sm = f * f * (3f - 2f * f)
    return lerp(TRI[i], TRI[(i + 1) % 3], sm)
}

/**
 * Обёртка над шейдером. [RuntimeShader] и [ShaderBrush] создаются один раз; каждый кадр обновляются только uniform.
 * [createOrNull] возвращает null, если шейдер не скомпилировался.
 */
class PlasmaBallHandle private constructor(
    private val brush: ShaderBrush,
    private val shader: RuntimeShader
) {
    /** true, если шейдер упал при рисовании: тогда SplashScreen переключается на Canvas-вариант. */
    var failed by mutableStateOf(false)
        private set

    fun draw(scope: DrawScope, t: Float, plasma: Float, pulse: Float, flame: Float, cx: Float, cy: Float,
             radius: Float, colA: Color, colB: Color, colC: Color) {
        if (failed) return
        try {
            shader.setFloatUniform("iCR", cx, cy, radius)
            shader.setFloatUniform("iP", t, pulse, plasma, flame)
            shader.setFloatUniform("iColA", colA.red, colA.green, colA.blue)
            shader.setFloatUniform("iColB", colB.red, colB.green, colB.blue)
            shader.setFloatUniform("iColC", colC.red, colC.green, colC.blue)
            // дальше 2,2 радиуса шейдер всё равно возвращает прозрачность: не гоняем GPU по остальному экрану
            val reach = radius * CLIP_RADII
            with(scope) {
                clipRect(cx - reach, cy - reach, cx + reach, cy + reach) {
                    drawRect(brush = brush)
                }
            }
        } catch (_: Throwable) {
            failed = true
        }
    }

    companion object {
        fun createOrNull(): PlasmaBallHandle? = try {
            val sh = RuntimeShader(AGSL)
            PlasmaBallHandle(ShaderBrush(sh), sh)
        } catch (_: Throwable) {
            null
        }
    }
}

/** Сглаженный «ритм музыки» для языков пламени: 0..1, меняется плавно (без рывков). */
private class FlameState {
    var v = 0.3f
    var lastT = -1f
}

private fun kick(phase: Float, center: Float, width: Float): Float {
    val d = (phase - center) / width
    return exp(-d * d)
}

/**
 * Экран шара на шейдере: сам шар + тонкая полоса загрузки внизу (в режиме заставки по бездействию полосы нет).
 * [time] читается только на этапе рисования, поэтому рекомпозиций каждый кадр нет.
 */
@Composable
fun PlasmaBallLayer(ball: PlasmaBallHandle, time: () -> Float, idle: Boolean, skipAfterS: Float) {
    val ctx = LocalContext.current
    val fs = remember { FlameState() }

    // на заставке по бездействию играет музыка главного экрана: подключаем анализатор и считаем пульс
    // (если разрешения на звук нет, пульс идёт ровным «дыханием»)
    if (idle) {
        LaunchedEffect(Unit) {
            var n = 0
            while (true) {
                if (n % 45 == 0) MusicPulse.tryAttach(ctx)
                MusicPulse.tick()
                n++
                withFrameNanos { }
            }
        }
    }

    Canvas(Modifier.fillMaxSize()) {
        val t = time()

        // ритм для огня: из музыки главного экрана (idle) или из долей музыки запуска (доля 0,6 с)
        val dtF = if (fs.lastT < 0f) 0f else (t - fs.lastT).coerceIn(0f, 0.1f)
        fs.lastT = t
        val drive = if (idle) {
            MusicPulse.pulse.floatValue
        } else if (AudioEngine.isMusicPlaying()) {
            val ph = (t / 0.6f) % 1f
            0.30f + 0.55f * kick(ph, 0.20f, 0.10f) + 0.20f * kick(ph, 0.70f, 0.08f)
        } else {
            0.25f + 0.15f * (0.5f - 0.5f * cos(t / PULSE_PERIOD_S * TWO_PI))
        }
        fs.v += (drive - fs.v) * (1f - exp(-dtF / 0.14f))

        // шар созревает до полной плазмы за 30 с; на заставке по бездействию сразу полный
        val lin = if (idle) 1f else (t / PLASMA_FULL_S).coerceIn(0f, 1f)
        val plasma = lin * lin * (3f - 2f * lin)
        // мягкий пульс: один вдох-выдох за 3,6 с
        val pulse = 0.5f - 0.5f * cos(t / PULSE_PERIOD_S * TWO_PI)
        val triT = t / 12f
        val core = triColor(triT + 0.05f)
        val shell = triColor(triT + 0.55f)
        val third = triColor(triT + 0.30f)

        val cx = size.width / 2f + size.width * 0.014f * sin(t * 0.50f)
        val cy = size.height * 0.40f + size.height * 0.011f * sin(t * 0.80f + 1f)
        val radius = min(size.width, size.height) * 0.30f * (1f + 0.035f * pulse)

        ball.draw(this, t, plasma, pulse, fs.v.coerceIn(0f, 1f), cx, cy, radius, core, shell, third)

        if (idle) return@Canvas

        // --- полоса загрузки у низа экрана: заполняется ровно за skipAfterS секунд, затем пульсирует ---
        val barW = size.width * 0.56f
        val barH = 2.5.dp.toPx()
        val bx = (size.width - barW) / 2f
        val by = max(size.height * 0.93f, cy + radius * 1.62f)
        val progress = (t / skipAfterS).coerceIn(0f, 1f)
        val full = t >= skipAfterS
        val pRaw = if (full) 0.5f - 0.5f * cos((t - skipAfterS) / 1.6f * TWO_PI) else 0f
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
            val brush = Brush.horizontalGradient(listOf(core, shell), startX = bx, endX = bx + barW)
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
}
