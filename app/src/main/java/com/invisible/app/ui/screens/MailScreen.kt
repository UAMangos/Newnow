package com.invisible.app.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.components.HintText
import com.invisible.app.ui.components.NeonBackground
import com.invisible.app.ui.components.NeonButton
import com.invisible.app.ui.components.NeonCard
import com.invisible.app.ui.components.NeonText
import com.invisible.app.ui.components.SectionTitle
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonGreen
import com.invisible.app.ui.theme.neonColor
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sin

private enum class MailPhase { Writing, Sending }

/** Адрес не показывается на экране и собирается из частей. */
private fun targetAddress(): String = listOf("dinamitius", "gmail.com").joinToString("@")

private fun openMail(context: Context, body: String) {
    val intent = Intent(Intent.ACTION_SENDTO).apply {
        data = Uri.parse("mailto:")
        putExtra(Intent.EXTRA_EMAIL, arrayOf(targetAddress()))
        putExtra(Intent.EXTRA_SUBJECT, "Письмо из INVISIBLE")
        putExtra(Intent.EXTRA_TEXT, body)
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "Не нашёл почтовое приложение", Toast.LENGTH_LONG).show()
    }
}

@Composable
fun MailScreen(onBack: () -> Unit, onSent: () -> Unit) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current

    var text by remember { mutableStateOf("") }
    var phase by remember { mutableStateOf(MailPhase.Writing) }
    var typing by remember { mutableStateOf(false) }
    var cardPos by remember { mutableStateOf(Offset.Zero) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val time = remember { mutableFloatStateOf(0f) }
    val grab = remember { Animatable(0f) }
    val fly = remember { Animatable(0f) }

    // общее время для живых движений голубя
    LaunchedEffect(Unit) {
        var start = 0L
        while (true) {
            withFrameNanos { n ->
                if (start == 0L) start = n
                time.floatValue = (n - start) / 1_000_000_000f
            }
        }
    }

    // пока человек печатает, голубь «читает» вместе с ним
    LaunchedEffect(text) {
        if (text.isNotEmpty()) {
            typing = true
            delay(900)
            typing = false
        }
    }

    // отправка: звук, голубь берёт письмо, улетает, потом возврат на главный экран
    LaunchedEffect(phase) {
        if (phase == MailPhase.Sending) {
            AudioEngine.icq()
            grab.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
            fly.animateTo(1f, tween(2300, easing = FastOutLinearInEasing))
            openMail(context, text)
            onSent()
        }
    }

    fun send() {
        if (phase != MailPhase.Writing) return
        if (text.isBlank()) {
            Toast.makeText(context, "Сначала напишите пару слов", Toast.LENGTH_SHORT).show()
            return
        }
        focus.clearFocus()
        phase = MailPhase.Sending
    }

    Box(Modifier.fillMaxSize()) {
        NeonBackground()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NeonButton(text = "← Назад", color = NeonCyan) {
                    if (phase == MailPhase.Writing) {
                        AudioEngine.back()
                        onBack()
                    }
                }
                Spacer(Modifier.width(34.dp))
                NeonText(text = "Письмо", color = NeonCyan, fontSize = 24.sp)
            }
            // место, где сидит голубь
            Spacer(Modifier.height(78.dp))

            NeonCard(
                color = NeonCyan,
                modifier = Modifier
                    .weight(1f)
                    .onGloballyPositioned {
                        cardPos = it.positionInRoot()
                        cardSize = it.size
                    }
                    .graphicsLayer {
                        val g = grab.value
                        scaleX = 1f - 0.4f * g
                        scaleY = 1f - 0.4f * g
                        alpha = 1f - g
                    }
            ) {
                SectionTitle("Напишите мне", NeonCyan)
                HintText("Голубь всё донесёт.")
                BasicTextField(
                    value = text,
                    onValueChange = { if (phase == MailPhase.Writing) text = it.take(3000) },
                    enabled = phase == MailPhase.Writing,
                    textStyle = TextStyle(color = Color.White, fontSize = 17.sp, lineHeight = 24.sp),
                    cursorBrush = SolidColor(NeonCyan),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxSize()) {
                            if (text.isEmpty()) {
                                Text(
                                    text = "Напишите письмо…",
                                    style = BodyStyle.copy(
                                        color = Color.White.copy(alpha = 0.4f),
                                        fontSize = 17.sp
                                    )
                                )
                            }
                            inner()
                        }
                    }
                )
                NeonButton("Отправить", NeonGreen) { send() }
            }
        }

        // голубь рисуется поверх всего экрана, чтобы он мог вылететь за край
        Canvas(Modifier.fillMaxSize()) {
            if (cardSize.width == 0) return@Canvas
            val t = time.floatValue
            val ph = (t % 8f) / 8f
            val irid = neonColor(ph)
            val irid2 = neonColor(ph + 0.35f)
            val u0 = 22.dp.toPx()
            val perch = Offset(cardPos.x + cardSize.width - 84.dp.toPx(), cardPos.y + 3.dp.toPx())
            val sitting = Offset(perch.x, perch.y - 1.15f * u0)

            val g = grab.value
            val f = fly.value
            val flying = f > 0.02f

            // моргание раз в несколько секунд
            val bt = t % 3.4f
            val blink = if (bt > 3.22f) sin((bt - 3.22f) / 0.18f * PI.toFloat()) else 0f

            // взгляд: следит за текстом, а когда человек печатает, кивает ему
            val lookX = -1f + 0.3f * sin(t * 0.8f)
            val lookY = if (typing) 0.8f else 0.3f * sin(t * 0.5f)
            val tilt = when {
                phase == MailPhase.Sending -> -8f * g
                typing -> 6f + 3f * sin(t * 9f)
                else -> 10f * sin(t * 0.7f)
            }
            val bob = when {
                phase == MailPhase.Sending -> 0.28f * g
                typing -> 0.05f * sin(t * 9f)
                else -> 0f
            }

            if (!flying) {
                // тень под лапками
                drawOval(
                    Color.Black.copy(alpha = 0.35f),
                    Offset(perch.x - 1.3f * u0, perch.y - 0.12f * u0),
                    Size(2.6f * u0, 0.35f * u0)
                )
            }

            // письмо летит от карточки к клюву
            if (g > 0f && g < 1f) {
                val beak = Offset(sitting.x - 1.9f * u0, sitting.y + (-0.7f + bob) * u0)
                val cardCenter = Offset(cardPos.x + cardSize.width / 2f, cardPos.y + cardSize.height / 2f)
                val pos = Offset(
                    cardCenter.x + (beak.x - cardCenter.x) * g,
                    cardCenter.y + (beak.y - cardCenter.y) * g - sin(g * PI.toFloat()) * 40.dp.toPx()
                )
                drawEnvelope(pos, u0 * (3.2f - 2.2f * g), -14f * g)
            }

            if (!flying) {
                drawPigeon(
                    sitting, u0, lookX, lookY, tilt, bob, blink,
                    0f, false, 0f, irid, irid2, g >= 1f
                )
            } else {
                // полёт по дуге: вверх и влево за край экрана
                val p0 = sitting
                val p1 = Offset(sitting.x - size.width * 0.10f, sitting.y - size.height * 0.45f)
                val p2 = Offset(-size.width * 0.35f, size.height * 0.04f)
                val m = 1f - f
                val pos = Offset(
                    m * m * p0.x + 2f * m * f * p1.x + f * f * p2.x,
                    m * m * p0.y + 2f * m * f * p1.y + f * f * p2.y
                )
                val dx = 2f * m * (p1.x - p0.x) + 2f * f * (p2.x - p1.x)
                val dy = 2f * m * (p1.y - p0.y) + 2f * f * (p2.y - p1.y)
                var rot = Math.toDegrees((atan2(dy, dx) - PI).toDouble()).toFloat()
                if (rot < -180f) rot += 360f
                val flap = 0.5f + 0.5f * sin(t * 24f)
                drawPigeon(
                    pos, u0 * (1f - 0.35f * f), -1f, 0f, 0f, 0f, 0f,
                    -10f + 75f * flap, true, rot, irid, irid2, true
                )
            }
        }
    }
}

// ---------------------------------------------------------------- рисование

/** Конверт: бумага, клапан и красная печать. */
private fun DrawScope.drawEnvelope(center: Offset, w: Float, deg: Float) {
    rotate(deg, center) {
        val tl = Offset(center.x - w / 2f, center.y - w * 0.35f)
        drawRoundRect(Color(0xFFFFF6E0), tl, Size(w, w * 0.7f), CornerRadius(w * 0.06f))
        val flap = Path().apply {
            moveTo(tl.x, tl.y)
            lineTo(center.x, center.y + w * 0.05f)
            lineTo(tl.x + w, tl.y)
        }
        drawPath(flap, Color(0xFFC79A5B), style = Stroke(w * 0.04f, cap = StrokeCap.Round))
        drawCircle(Color(0xFFE53950), w * 0.08f, Offset(center.x, center.y + w * 0.05f))
    }
}

/** Крыло в полёте: поднятое над телом, качается вокруг плеча. */
private fun DrawScope.drawFlyWing(shoulder: Offset, u: Float, deg: Float, color: Color, edge: Color) {
    rotate(deg, shoulder) {
        val sx = shoulder.x
        val sy = shoulder.y
        val w = Path().apply {
            moveTo(sx - 0.4f * u, sy)
            cubicTo(sx - 0.3f * u, sy - 1.7f * u, sx + 1.2f * u, sy - 2.4f * u, sx + 2.2f * u, sy - 2.1f * u)
            cubicTo(sx + 1.5f * u, sy - 1.2f * u, sx + 1.2f * u, sy - 0.6f * u, sx + 0.7f * u, sy + 0.1f * u)
            close()
        }
        drawPath(w, color)
        drawPath(w, edge, style = Stroke(0.07f * u, cap = StrokeCap.Round))
        for (i in 0..2) {
            val k = 0.5f + 0.5f * i
            drawLine(
                edge.copy(alpha = 0.7f),
                Offset(sx + (0.2f + 0.3f * i) * u, sy - 0.5f * u),
                Offset(sx + (0.9f + 0.45f * i) * u, sy - (1.5f + 0.2f * k) * u),
                0.05f * u,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Голубь, смотрит влево. u — условная единица размера (около четверти высоты).
 * lookX/lookY — куда смотрит зрачок, tilt — наклон головы, bob — кивок,
 * flapDeg — взмах крыла, letter — держит ли письмо в клюве.
 */
private fun DrawScope.drawPigeon(
    c: Offset, u: Float, lookX: Float, lookY: Float, tilt: Float, bob: Float,
    blink: Float, flapDeg: Float, flying: Boolean, rotDeg: Float,
    irid: Color, irid2: Color, letter: Boolean
) {
    fun p(x: Float, y: Float) = Offset(x * u, y * u)

    val bodyC = Color(0xFF8795AB)
    val belly = Color(0xFFB9C4D4)
    val wingC = Color(0xFF66748B)
    val wingEdge = Color(0xFF3B4558)
    val tailC = Color(0xFF4A5569)
    val headC = Color(0xFF7F8CA2)

    translate(c.x, c.y) {
        rotate(rotDeg, Offset.Zero) {
            // дальнее крыло
            if (flying) {
                drawFlyWing(p(-0.1f, -0.3f), u, flapDeg * 0.8f + 18f, wingEdge.copy(alpha = 0.85f), wingEdge)
            }

            // хвост
            val tail = Path().apply {
                moveTo(p(0.8f, -0.1f).x, p(0.8f, -0.1f).y)
                lineTo(p(2.2f, 0.35f).x, p(2.2f, 0.35f).y)
                lineTo(p(2.1f, 0.80f).x, p(2.1f, 0.80f).y)
                lineTo(p(0.7f, 0.50f).x, p(0.7f, 0.50f).y)
                close()
            }
            drawPath(tail, tailC)
            drawLine(wingEdge, p(1.85f, 0.25f), p(1.95f, 0.72f), 0.12f * u, cap = StrokeCap.Round)

            // лапки
            val legC = Color(0xFFE0707A)
            if (!flying) {
                for (dx in floatArrayOf(-0.25f, 0.2f)) {
                    drawLine(legC, p(dx, 0.5f), p(dx - 0.03f, 1.15f), 0.09f * u, cap = StrokeCap.Round)
                    drawLine(legC, p(dx - 0.03f, 1.15f), p(dx - 0.33f, 1.18f), 0.07f * u, cap = StrokeCap.Round)
                    drawLine(legC, p(dx - 0.03f, 1.15f), p(dx + 0.12f, 1.18f), 0.07f * u, cap = StrokeCap.Round)
                }
            } else {
                drawLine(legC, p(0.0f, 0.5f), p(0.55f, 0.78f), 0.08f * u, cap = StrokeCap.Round)
                drawLine(legC, p(0.2f, 0.5f), p(0.72f, 0.74f), 0.08f * u, cap = StrokeCap.Round)
            }

            // тело и светлая грудка
            drawOval(bodyC, p(-1.0f, -0.65f), Size(2.4f * u, 1.3f * u))
            drawOval(belly.copy(alpha = 0.75f), p(-1.05f, -0.45f), Size(1.3f * u, 1.0f * u))

            // ближнее крыло
            if (flying) {
                drawFlyWing(p(-0.2f, -0.3f), u, flapDeg, wingC, wingEdge)
            } else {
                val wing = Path().apply {
                    moveTo(p(-0.5f, -0.25f).x, p(-0.5f, -0.25f).y)
                    cubicTo(
                        p(0.1f, -0.7f).x, p(0.1f, -0.7f).y,
                        p(1.2f, -0.2f).x, p(1.2f, -0.2f).y,
                        p(1.5f, 0.35f).x, p(1.5f, 0.35f).y
                    )
                    cubicTo(
                        p(1.0f, 0.5f).x, p(1.0f, 0.5f).y,
                        p(0.2f, 0.45f).x, p(0.2f, 0.45f).y,
                        p(-0.5f, -0.25f).x, p(-0.5f, -0.25f).y
                    )
                    close()
                }
                drawPath(wing, wingC)
                drawPath(wing, wingEdge, style = Stroke(0.06f * u, cap = StrokeCap.Round))
                drawLine(wingEdge, p(0.1f, -0.30f), p(0.45f, 0.10f), 0.07f * u, cap = StrokeCap.Round)
                drawLine(wingEdge, p(0.5f, -0.35f), p(0.85f, 0.10f), 0.07f * u, cap = StrokeCap.Round)
            }

            // шея и голова: наклоняются вокруг основания шеи
            rotate(tilt, p(-0.45f, -0.25f)) {
                val hx = -1.15f
                val hy = -0.85f + bob
                val neckBrush = Brush.linearGradient(
                    listOf(irid, irid2),
                    start = p(-1.5f, -1.3f),
                    end = p(-0.3f, 0.1f)
                )
                drawLine(neckBrush, p(-0.5f, -0.3f), p(hx, hy + 0.1f), 0.95f * u, cap = StrokeCap.Round)
                drawCircle(headC, 0.43f * u, p(hx, hy))

                // клюв
                val beak = Path().apply {
                    moveTo(p(hx - 0.38f, hy - 0.08f).x, p(hx - 0.38f, hy - 0.08f).y)
                    lineTo(p(hx - 0.82f, hy + 0.04f).x, p(hx - 0.82f, hy + 0.04f).y)
                    lineTo(p(hx - 0.38f, hy + 0.16f).x, p(hx - 0.38f, hy + 0.16f).y)
                    close()
                }
                drawPath(beak, Color(0xFFE8D9C6))
                drawCircle(Color.White, 0.07f * u, p(hx - 0.44f, hy - 0.05f))

                // глаз: оранжевое кольцо, зрачок смотрит на текст, веко при моргании
                val open = 1f - 0.92f * blink
                val ec = p(hx - 0.10f, hy - 0.08f)
                val rr = 0.15f * u
                drawOval(Color(0xFFFF8A00), Offset(ec.x - rr, ec.y - rr * open), Size(rr * 2f, rr * 2f * open))
                val pr = 0.085f * u
                val po = Offset(lookX * 0.03f * u, lookY * 0.03f * u)
                drawOval(
                    Color(0xFF111111),
                    Offset(ec.x - pr + po.x, ec.y - pr * open + po.y),
                    Size(pr * 2f, pr * 2f * open)
                )
                if (open > 0.6f) {
                    drawCircle(Color.White, 0.025f * u, Offset(ec.x + po.x - 0.03f * u, ec.y + po.y - 0.03f * u))
                }

                // письмо в клюве
                if (letter) {
                    drawEnvelope(p(hx - 0.78f, hy + 0.14f), u * 1.05f, -10f)
                }
            }
        }
    }
}
