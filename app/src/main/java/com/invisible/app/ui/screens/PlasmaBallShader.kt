package com.invisible.app.ui.screens

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Плазменный шар, нарисованный AGSL-шейдером (Android 13+, API 33).
 *
 * Шейдер считает каждый пиксель на GPU: тёмное НЕпрозрачное стекло с Френелем и бликом, яркое ядро-электрод,
 * живые извивающиеся нити с белой сердцевиной и цветным свечением (цвета складываются, как свет), ответвления.
 * Пульс мягкий: один вдох-выдох за 3,6 с (яркость ядра и длина нитей), без резких ударов.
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
uniform float3 iColA;
uniform float3 iColB;

const float PI = 3.14159265;
const float TAU = 6.28318531;

float hsh(float n) {
    return fract(sin(n * 12.9898 + 4.1414) * 43758.5453);
}

float wob(float r, float t, float s) {
    return 0.50 * sin(r * 6.0 + t * 0.70 + s * 6.1)
         + 0.30 * sin(r * 11.0 - t * 0.55 + s * 2.7)
         + 0.20 * sin(r * 19.0 + t * 1.10 + s * 4.3);
}

// x = яркая сердцевина нити, y = мягкое свечение вокруг неё
float2 strand(float r, float th, float a, float w) {
    float d = abs(mod(th - a + PI, TAU) - PI) * r;
    float q = d / w;
    return float2(exp(-q * q), 0.38 * exp(-d / (w * 4.5)));
}

half4 main(float2 fragCoord) {
    float2 p = (fragCoord - iCenter) / iRadius;
    float r = length(p);
    float t = iTime;
    float pu = iPulse;

    if (r > 3.0) {
        return half4(0.0, 0.0, 0.0, 0.0);
    }

    float aa = 1.5 / iRadius;
    float inside = 1.0 - smoothstep(1.0 - aa, 1.0, r);

    // внешнее свечение: цветное и мягкое, складывается со светом фона
    float gl = exp(-max(r - 1.0, 0.0) * 3.4) * (0.34 + 0.26 * pu) * (1.0 - smoothstep(1.3, 3.0, r));
    float3 glowCol = mix(iColB, iColA, 0.35) * gl;

    float3 body = float3(0.0, 0.0, 0.0);
    if (r < 1.02) {
        float z = sqrt(max(0.0, 1.0 - r * r));
        float th = atan(p.y, p.x);

        // тёмное стекло с глубиной, светотень снизу справа
        float3 base = mix(float3(0.035, 0.015, 0.11), float3(0.10, 0.045, 0.26), r * r);
        base *= 1.0 - 0.38 * smoothstep(-0.1, 1.0, dot(p, float2(0.60, 0.80)));
        base += mix(iColB, iColA, 0.5) * 0.11 * (1.0 - r) * (0.7 + 0.5 * pu);

        float3 acc = float3(0.0, 0.0, 0.0);
        float whiteAcc = 0.0;

        for (int i = 0; i < 11; i++) {
            float fi = float(i);
            float on = smoothstep(fi / 11.0 * 0.85, fi / 11.0 * 0.85 + 0.15, iPlasma);
            if (on > 0.0) {
                float h1 = hsh(fi + 1.0);
                float h2 = hsh(fi + 17.0);
                float a0 = TAU * (fi / 11.0 + 0.35 * h1 / 11.0 * 3.0) + 0.7 * sin(t * (0.10 + 0.06 * h2) + fi * 1.7);
                float deep = step(0.5, fract(fi * 0.5));
                float life = 0.70 + 0.30 * sin(t * (0.35 + 0.25 * h2) + fi * 2.3);
                float reach = clamp(0.80 + 0.17 * h2 + 0.14 * (pu - 0.5), 0.5, 0.98);
                float s = fi * 1.37;

                float a = a0 + wob(r, t, s) * (0.06 + 0.42 * r);
                float w = (0.007 + 0.008 * r) * (1.0 + 1.1 * deep);
                float2 st = strand(r, th, a, w);

                // ответвление от середины нити
                float side = step(0.5, h1) * 2.0 - 1.0;
                float bm = smoothstep(0.30, 0.65, r);
                float ab = a + side * bm * (0.30 + 0.25 * h2) + wob(r, t * 1.3, s + 7.0) * 0.10 * bm;
                float2 sb = strand(r, th, ab, w * 0.8);

                float fade = smoothstep(reach + 0.03, reach - 0.07, r);
                float fadeB = smoothstep(reach * 0.9 + 0.03, reach * 0.9 - 0.07, r);
                float e = (r - reach) / 0.05;
                float tip = exp(-e * e);
                float k = on * life * (1.0 - 0.55 * deep);

                float3 sc = mix(iColA, iColB, smoothstep(0.05, 0.95, r));
                acc += sc * (st.y * fade + sb.y * fadeB * 0.7) * k * 1.2;
                whiteAcc += (st.x * fade * (1.0 + 1.2 * tip) + sb.x * fadeB * 0.6) * k;
            }
        }

        // ядро-электрод: бьётся мягко вместе с пульсом
        float coreSize = 0.0045 + 0.0030 * pu;
        float growth = 0.45 + 0.55 * iPlasma;
        whiteAcc += exp(-(r * r) / coreSize) * (1.3 + 0.7 * pu) * growth;
        acc += mix(iColA, iColB, 0.3) * exp(-r * 3.2) * (0.50 + 0.40 * pu) * growth;

        float3 lit = base + acc + mix(float3(1.0, 1.0, 1.0), mix(iColA, iColB, 0.3), 0.30) * whiteAcc;

        // Френель: светлый ободок по краю
        float fres = pow(1.0 - z, 3.0);
        lit += mix(iColB, float3(1.0, 1.0, 1.0), 0.30) * fres * (0.65 + 0.30 * pu);
        lit += iColB * smoothstep(0.93, 1.0, r) * 0.35;

        // блик сверху слева: большой мягкий и маленький яркий
        float2 hp = (p - float2(-0.36, -0.42)) * float2(1.0, 1.7);
        lit += float3(0.85, 0.92, 1.0) * exp(-dot(hp, hp) / 0.030) * 0.22;
        float2 hq = p - float2(-0.43, -0.50);
        lit += float3(1.0, 1.0, 1.0) * exp(-dot(hq, hq) / 0.0022) * 0.60;

        // мягкое ограничение яркости: цвета насыщенные, без грубых пересветов
        body = 1.0 - exp(-lit * 1.6);
    }

    float3 outc = body * inside + glowCol * (1.0 - inside);
    float ga = clamp(max(glowCol.r, max(glowCol.g, glowCol.b)), 0.0, 1.0);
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

    fun draw(scope: DrawScope, t: Float, plasma: Float, pulse: Float, cx: Float, cy: Float, radius: Float,
             colA: Color, colB: Color) {
        if (Build.VERSION.SDK_INT < 33 || failed) return
        try {
            drawApi33(scope, t, plasma, pulse, cx, cy, radius, colA, colB)
        } catch (_: Throwable) {
            failed = true
        }
    }

    @RequiresApi(33)
    private fun drawApi33(scope: DrawScope, t: Float, plasma: Float, pulse: Float, cx: Float, cy: Float,
                          radius: Float, colA: Color, colB: Color) {
        val sh = shader as RuntimeShader
        sh.setFloatUniform("iCenter", cx, cy)
        sh.setFloatUniform("iRadius", radius)
        sh.setFloatUniform("iTime", t)
        sh.setFloatUniform("iPulse", pulse)
        sh.setFloatUniform("iPlasma", plasma)
        sh.setFloatUniform("iColA", colA.red, colA.green, colA.blue)
        sh.setFloatUniform("iColB", colB.red, colB.green, colB.blue)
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

/**
 * Экран шара на шейдере: сам шар + тонкая полоса загрузки внизу (в режиме заставки по бездействию полосы нет).
 * [time] читается только на этапе рисования, поэтому рекомпозиций каждый кадр нет.
 */
@Composable
fun PlasmaBallLayer(ball: PlasmaBallHandle, time: () -> Float, idle: Boolean, skipAfterS: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val t = time()

        // шар созревает до полной плазмы за 30 с; на заставке по бездействию сразу полный
        val lin = if (idle) 1f else (t / PLASMA_FULL_S).coerceIn(0f, 1f)
        val plasma = lin * lin * (3f - 2f * lin)
        // мягкий пульс: один вдох-выдох за 3,6 с
        val pulse = 0.5f - 0.5f * cos(t / PULSE_PERIOD_S * TWO_PI)
        val triT = t / 12f
        val core = triColor(triT + 0.05f)
        val shell = triColor(triT + 0.55f)

        val cx = size.width / 2f + size.width * 0.014f * sin(t * 0.50f)
        val cy = size.height * 0.40f + size.height * 0.011f * sin(t * 0.80f + 1f)
        val radius = min(size.width, size.height) * 0.30f * (1f + 0.035f * pulse)

        ball.draw(this, t, plasma, pulse, cx, cy, radius, core, shell)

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
