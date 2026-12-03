package com.invisible.app.ui.components

import androidx.compose.ui.graphics.nativeCanvas

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import com.invisible.app.ui.theme.NeonMagenta
import com.invisible.app.ui.theme.NeonRed
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/**
 * Эффект «Отключение модулей»: терминал печатает строки, и модули приложения один за другим
 * переключаются ON → OFF (на каждом — тихий щелчок). В конце текст сплющивается в линию, линия — в точку.
 */
@Composable
fun ExitOverlayLog(onDone: () -> Unit) {
    val paint = remember {
        Paint().apply {
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
        }
    }
    LaunchedEffect(Unit) {
        var prev = 0L
        for (i in LOG_MODULES.indices) {
            val at = (2400f * (LOG_START + i * LOG_STEP + 0.04f)).toLong()
            delay((at - prev).coerceAtLeast(0L))
            prev = at
            AudioEngine.click()
        }
    }
    ExitCanvas(onDone = onDone) { p -> drawLogExit(p, paint) }
}

private val LOG_MODULES = listOf(
    "WI-FI RADAR", "LAN SCANNER", "GPS SONAR", "SATELLITES",
    "WEATHER", "BLUETOOTH", "CELLULAR", "AUDIO ENGINE"
)
private const val LOG_START = 0.08f
private const val LOG_STEP = 0.074f

/** Часть строки, «напечатанная» к моменту f (0..1). */
private fun typed(s: String, f: Float): String =
    s.substring(0, (s.length * f.coerceIn(0f, 1f)).toInt())

private fun DrawScope.drawLogExit(p: Float, paint: Paint) {
    val w = size.width
    val h = size.height
    val u = 1.dp.toPx()
    val cx = w / 2f
    val cy = h / 2f

    drawRect(Color.Black.withA(if (p < 0.78f) 0.94f * exitSmooth(p / 0.08f) else 1f))

    // текст терминала; в конце сплющивается по вертикали
    val collapse = exitSmooth((p - 0.78f) / 0.10f)
    if (collapse < 0.999f) {
        val sy = (1f - collapse).coerceAtLeast(0.004f)
        scale(scaleX = 1f, scaleY = sy, pivot = Offset(cx, cy)) {
            val nc = drawContext.canvas.nativeCanvas
            val ts = 15.dp.toPx()
            paint.textSize = ts
            val x0 = 22.dp.toPx()
            val lh = ts * 1.75f
            var y = h * 0.20f

            if (p >= 0.02f) {
                paint.color = NeonCyan.toArgb()
                nc.drawText(typed(">> SEEALL // SHUTDOWN SEQUENCE", (p - 0.02f) / 0.04f), x0, y, paint)
            }
            y += lh * 1.4f

            for (i in LOG_MODULES.indices) {
                val t0 = LOG_START + i * LOG_STEP
                if (p >= t0) {
                    val label = (LOG_MODULES[i] + " ").padEnd(20, '.') + " "
                    paint.color = Color(0xFFB8C7D6).toArgb()
                    nc.drawText(typed(label, (p - t0) / 0.02f), x0, y, paint)
                    if (p >= t0 + 0.02f) {
                        val off = p >= t0 + 0.04f
                        paint.color = (if (off) NeonRed else NeonGreen).toArgb()
                        nc.drawText(if (off) "[ OFF ]" else "[ ON ]", x0 + paint.measureText(label), y, paint)
                    }
                }
                y += lh
            }

            if (p >= 0.68f) {
                paint.color = NeonMagenta.toArgb()
                val cursor = if (((p * 30f).toInt() % 2) == 0) "_" else ""
                nc.drawText(typed(">> SEEALL OFF", (p - 0.68f) / 0.05f) + cursor, x0, y + lh * 0.4f, paint)
            }
        }
    }

    // линия -> точка -> вспышка
    if (p >= 0.80f) {
        val c = exitSmooth((p - 0.80f) / 0.14f)
        val fade = 1f - exitSmooth((p - 0.94f) / 0.06f)
        val half = (w / 2f) * (1f - c) + 3f * u
        val th = 2.5f * u * (1f - 0.4f * c) + u
        drawLine(NeonCyan.withA(0.35f * fade), Offset(cx - half, cy), Offset(cx + half, cy), th * 5f, StrokeCap.Round)
        drawLine(Color.White.withA(fade), Offset(cx - half, cy), Offset(cx + half, cy), th, StrokeCap.Round)
        val r = 22f * u * (0.5f + c)
        drawCircle(
            Brush.radialGradient(
                listOf(Color.White.withA(fade), NeonCyan.withA(0.6f * fade), Color.Transparent),
                center = Offset(cx, cy),
                radius = r
            ),
            r,
            Offset(cx, cy)
        )
        if (p >= 0.94f) {
            val d = (p - 0.94f) / 0.06f
            val fl = sin(PI.toFloat() * d)
            val rr = kotlin.math.max(1f, 60f * u * fl)
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White.withA(fl), NeonMagenta.withA(0.4f * fl), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = rr
                ),
                rr,
                Offset(cx, cy)
            )
        }
    }
}
