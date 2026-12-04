package com.invisible.app.ui.screens

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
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
 * Плазменный шар, нарисованный AGSL-шейдером (Android 13+, API 33).
 *
 * Шейдер считает каждый пиксель на GPU: тёмное НЕпрозрачное стекло с Френелем и бликом, яркое ядро,
 * внутри текучие переливы трёх цветов со светящимися лентами, по краю шара острые огненные языки.
 * Язычки пламени мягко дышат в такт музыке (сглаженный пульс, без рывков), сам шар пульсирует медленно (3,6 с).
 * На Android ниже 13 (или если шейдер не собрался) SplashScreen рисует прежний Canvas-вариант.
 */
private const val PULSE_PERIOD_S = 3.6f
private const val PLASMA_FULL_S = 30f
private const val TWO_PI = (2.0 * PI).toFloat()

private const val AGSL = """
uniform float2 iCenter;
uniform float  iRadius;
uniform float  iTime;
uniform float  iPulse;
uniform float  iPlasma;
uniform float  iFlame;
uniform float3 iColA;
uniform float3 iColB;
uniform float3 iColC;

const float PI = 3.14159265;
const float TAU = 6.28318531;

half4 main(float2 fragCoord) {
    float2 p = (fragCoord - iCenter) / iRadius;
    float r = length(p);
    float t = iTime;
    float pu = iPulse;
    float fl = iFlame;
    float gain = 0.35 + 0.65 * iPlasma;

    if (r > 3.0) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }

    float aa = 1.5 / iRadius;
    float inside = 1.0 - smoothstep(1.0 - aa, 1.0, r);
    float th = atan(p.y, p.x);

    // внешнее свечение: цветное и мягкое
    float gl = exp(-max(r - 1.0, 0.0) * 3.6) * (0.22 + 0.16 * pu) * (1.0 - smoothstep(1.3, 3.0, r));
    float3 outCol = mix(iColB, iColA, 0.35) * gl;

    // огненные языки по краю шара: острые, колышутся, высота мягко дышит в такт музыки
    if (r > 0.94 && r < 1.8) {
        float tw = sin(th * 17.0 + t * 3.1 + r * 22.0) * 0.012 + sin(th * 9.0 - t * 2.3 + r * 12.0) * 0.014;
        float rr = r + tw;
        float l1 = pow(1.0 - abs(sin(th * 3.0 + t * 0.9 + 1.2 * sin(th * 2.0 - t * 0.5))), 1.6);
        float l2 = pow(1.0 - abs(sin(th * 5.0 - t * 1.3 + 1.5 * sin(th * 3.0 + t * 0.4))), 1.8);
        float l3 = pow(1.0 - abs(sin(th * 8.0 + t * 1.9 + 1.0 * sin(th * 4.0 - t * 0.7))), 2.0);
        float drive = 0.60 + 0.80 * fl;
        float h = (0.10 + 0.42 * l1 + 0.20 * l2 + 0.10 * l3) * drive * (0.55 + 0.45 * gain);
        float x = (rr - 0.97) / max(h, 0.02);
        float dens = 1.0 - smoothstep(0.0, 1.0, x);
        dens = dens * dens;
        dens *= 0.80 + 0.20 * sin(th * 40.0 + r * 30.0 - t * 5.0);
        float xc = clamp(x, 0.0, 1.0);
        float3 fc = mix(float3(1.0, 0.72, 0.16), float3(1.0, 0.36, 0.05), smoothstep(0.0, 0.35, xc));
        fc = mix(fc, float3(0.90, 0.08, 0.10), smoothstep(0.30, 0.85, xc));
        fc = mix(fc, iColA, 0.35 * smoothstep(0.60, 1.0, xc));
        outCol += fc * dens * (1.10 + 0.50 * fl) * gain;
    }

    float3 body = float3(0.0, 0.0, 0.0);
    if (r < 1.02) {
        float z = sqrt(max(0.0, 1.0 - r * r));

        // тёмное стекло с глубиной, светотень снизу справа
        float3 base = mix(float3(0.035, 0.015, 0.11), float3(0.10, 0.045, 0.26), r * r);
        base *= 1.0 - 0.38 * smoothstep(-0.1, 1.0, dot(p, float2(0.60, 0.80)));

        // переливы цвета внутри: медленные текучие волны трёх цветов, без молний
        float2 q = p * 1.6;
        float tt = t * 0.35;
        float f1 = sin(q.x * 2.2 + tt + 1.7 * sin(q.y * 1.9 - tt * 1.3));
        float f2 = sin(q.y * 2.6 - tt * 0.8 + 1.5 * sin(q.x * 2.1 + tt * 1.1));
        float f3 = sin((q.x + q.y) * 1.8 + tt * 0.6 + 2.0 * sin(length(q) * 3.5 - tt * 1.5));
        float f = (f1 + f2 + f3) / 3.0 * 0.5 + 0.5;
        float ang2 = th + 0.9 * sin(r * 3.0 - t * 0.4) + t * 0.12;
        float ring = 0.5 + 0.5 * sin(ang2 * 3.0 + r * 5.0 - t * 0.8);
        float3 flowCol = mix(mix(iColA, iColB, smoothstep(0.30, 0.70, f)), iColC, smoothstep(0.25, 0.75, ring));
        float depth = 0.55 + 0.45 * (1.0 - r * r);
        float3 lit = base + flowCol * (0.46 + 0.20 * pu) * depth * gain;
        // светящиеся ленты там, где две волны совпадают
        float rb = (f1 - f2) * 4.0;
        float ribbon = exp(-rb * rb);
        lit += mix(flowCol, float3(1.0, 1.0, 1.0), 0.12) * ribbon * 0.30 * depth * gain;

        // ядро: мягкое свечение в центре, дышит
        float coreSize = 0.0045 + 0.0030 * pu;
        float growth = 0.45 + 0.55 * iPlasma;
        lit += mix(float3(1.0, 1.0, 1.0), mix(iColA, iColB, 0.3), 0.30) * exp(-(r * r) / coreSize) * (1.1 + 0.6 * pu) * growth;
        lit += mix(iColA, iColB, 0.3) * exp(-r * 3.2) * (0.45 + 0.35 * pu) * growth;

        // Френель: светлый ободок по краю
        float fres = pow(1.0 - z, 3.0);
        lit += mix(iColB, float3(1.0, 1.0, 1.0), 0.30) * fres * (0.65 + 0.30 * pu);
        lit += iColB * smoothstep(0.93, 1.0, r) * 0.35;

        // блик сверху слева: большой мягкий и маленький яркий
        float2 hp = (p - float2(-0.36, -0.42)) * float2(1.0, 1.7);
        lit += float3(0.85, 0.92, 1.0) * exp(-dot(hp, hp) / 0.030) * 0.22;
        float2 hq = p - float2(-0.43, -0.50);
        lit += float3(1.0, 1.0, 1.0) * exp(-dot(hq, hq) / 0.0022) * 0.60;

        body = 1.0 - exp(-lit * 1.6);
    }

    float3 outc = body * inside + outCol * (1.0 - inside);
    float ga = clamp(max(outCol.r, max(outCol.g, outCol.b)), 0.0, 1.0);
    float outA = clamp(inside + ga * (1.0 - inside), 0.0, 1.0);
    return half4(half3(outc), half(outA));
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
 * Обёртка над шейдером. Хранит RuntimeShader как Any, чтобы остальной код не зависел от API 33.
 * [createOrNull] возвращает null на Android ниже 13 или если шейдер не скомпилировался.
 */
class PlasmaBallHandle private constructor(
    private val brush: Brush,
    private val shader: Any
) {
    /** true, если шейдер упал при рисовании: тогда SplashScreen переключается на Canvas-вариант. */
    var failed by mutableStateOf(false)
        private set

    fun draw(scope: DrawScope, t: Float, plasma: Float, pulse: Float, flame: Float, cx: Float, cy: Float,
             radius: Float, colA: Color, colB: Color, colC: Color) {
        if (Build.VERSION.SDK_INT < 33 || failed) return
        try {
            drawApi33(scope, t, plasma, pulse, flame, cx, cy, radius, colA, colB, colC)
        } catch (_: Throwable) {
            failed = true
        }
    }

    @RequiresApi(33)
    private fun drawApi33(scope: DrawScope, t: Float, plasma: Float, pulse: Float, flame: Float, cx: Float,
                          cy: Float, radius: Float, colA: Color, colB: Color, colC: Color) {
        val sh = shader as RuntimeShader
        sh.setFloatUniform("iCenter", cx, cy)
        sh.setFloatUniform("iRadius", radius)
        sh.setFloatUniform("iTime", t)
        sh.setFloatUniform("iPulse", pulse)
        sh.setFloatUniform("iPlasma", plasma)
        sh.setFloatUniform("iFlame", flame)
        sh.setFloatUniform("iColA", colA.red, colA.green, colA.blue)
        sh.setFloatUniform("iColB", colB.red, colB.green, colB.blue)
        sh.setFloatUniform("iColC", colC.red, colC.green, colC.blue)
        scope.drawRect(brush = brush)
    }

    companion object {
        fun createOrNull(): PlasmaBallHandle? {
            if (Build.VERSION.SDK_INT < 33) return null
            return build()
        }

        @RequiresApi(33)
        private fun build(): PlasmaBallHandle? = try {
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
