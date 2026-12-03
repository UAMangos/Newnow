package com.invisible.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.invisible.app.ui.theme.neonColor
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Эффект «Распад на частицы»: от кнопки «ВЫХОД» расходится волна — экран рассыпается на квадратики,
 * каждый вспыхивает белым, превращается в неоновую искру и разлетается, оставляя за собой чёрноту.
 */
@Composable
fun ExitOverlayParticles(onDone: () -> Unit, loop: Boolean = false, onTap: (() -> Unit)? = null) {
    ExitCanvas(durationMs = 8000, onDone = onDone, loop = loop, onTap = onTap) { p -> drawParticlesExit(p) }
}

private fun DrawScope.drawParticlesExit(p: Float) {
    val w = size.width
    val h = size.height
    val origin = Offset(w * 0.20f, h - 64.dp.toPx())
    val cols = 22
    val cell = w / cols
    val rows = ceil(h / cell).toInt()
    val maxD = hypot(max(origin.x, w - origin.x), max(origin.y, h - origin.y))
    val twoPi = (2.0 * PI).toFloat()

    // слегка темнеем перед началом распада
    drawRect(Color.Black.withA(0.30f * exitSmooth(p / 0.08f)))

    // проход 1: клетки экрана «исчезают» (становятся чёрными)
    for (iy in 0 until rows) {
        for (ix in 0 until cols) {
            val id = iy * cols + ix
            val cxx = ix * cell + cell / 2f
            val cyy = iy * cell + cell / 2f
            val dist = hypot(cxx - origin.x, cyy - origin.y)
            val delay = 0.05f + 0.52f * (dist / maxD) + 0.10f * exitHash01(id, 1)
            val q = ((p - delay) / 0.30f).coerceIn(0f, 1f)
            if (q <= 0f) continue
            drawRect(
                Color.Black.withA(exitSmooth(q * 3.5f)),
                Offset(ix * cell - 0.5f, iy * cell - 0.5f),
                Size(cell + 1f, cell + 1f)
            )
        }
    }

    // проход 2: искры поверх (чтобы соседние чёрные клетки их не закрывали)
    for (iy in 0 until rows) {
        for (ix in 0 until cols) {
            val id = iy * cols + ix
            val rnd1 = exitHash01(id, 1)
            val rnd2 = exitHash01(id, 2)
            val cxx = ix * cell + cell / 2f
            val cyy = iy * cell + cell / 2f
            val dx = cxx - origin.x
            val dy = cyy - origin.y
            val dist = hypot(dx, dy)
            val delay = 0.05f + 0.52f * (dist / maxD) + 0.10f * rnd1
            val q = ((p - delay) / 0.30f).coerceIn(0f, 1f)
            if (q <= 0f || q >= 1f) continue

            val len = max(dist, 1f)
            val ux = dx / len
            val uy = dy / len
            val ang = rnd2 * twoPi
            val spread = cell * (3f + 9f * rnd1)
            val offX = ux * spread * q * q + cos(ang) * cell * 2f * q
            val offY = uy * spread * q * q + sin(ang) * cell * 2f * q - cell * 4f * q * rnd2
            val sz = cell * 0.78f * (1f - 0.75f * q)
            val col = if (q < 0.12f) Color.White else neonColor(rnd2 + p * 0.5f)
            val fade = 1f - q * q
            val px = cxx + offX
            val py = cyy + offY
            // светящийся хвост за частью искр
            if (rnd1 > 0.45f) {
                val qb = (q - 0.12f).coerceAtLeast(0f)
                val bx = cxx + ux * spread * qb * qb + cos(ang) * cell * 2f * qb
                val by = cyy + uy * spread * qb * qb + sin(ang) * cell * 2f * qb - cell * 4f * qb * rnd2
                drawLine(col.withA(0.45f * fade), Offset(bx, by), Offset(px, py), sz * 0.45f, StrokeCap.Round)
            }
            // мягкое неоновое сияние вокруг искры
            drawCircle(col.withA(0.10f * fade), sz * 1.9f, Offset(px, py))
            drawCircle(col.withA(0.22f * fade), sz * 1.1f, Offset(px, py))
            // сама искра: цветной квадрат с белой горячей сердцевиной
            drawRect(col.withA(fade), Offset(px - sz / 2f, py - sz / 2f), Size(sz, sz))
            drawRect(Color.White.withA(0.85f * fade), Offset(px - sz * 0.22f, py - sz * 0.22f), Size(sz * 0.44f, sz * 0.44f))
        }
    }

    // неоновая волна-фронт, бегущая от кнопки по экрану
    val u = 1.dp.toPx()
    val frontP = ((p - 0.05f) / 0.55f).coerceIn(0f, 1f)
    if (frontP > 0f && frontP < 1f) {
        val fr = maxD * frontP
        val fc = neonColor(p * 1.5f)
        val fa = 1f - frontP
        drawCircle(fc.withA(0.10f * fa), fr, origin, style = Stroke(40f * u))
        drawCircle(fc.withA(0.28f * fa), fr, origin, style = Stroke(12f * u))
        drawCircle(Color.White.withA(0.65f * fa), fr, origin, style = Stroke(2f * u))
    }

    // финал: гарантированно чёрный экран
    if (p > 0.90f) {
        drawRect(Color.Black.withA(exitSmooth((p - 0.90f) / 0.08f)))
    }
}
