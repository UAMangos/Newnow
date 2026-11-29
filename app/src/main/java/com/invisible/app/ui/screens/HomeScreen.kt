package com.invisible.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.theme.BgSurface
import com.invisible.app.ui.theme.BgVoid
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.CaptionStyle
import com.invisible.app.ui.theme.DisplayStyle
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.NeonElectricBlue
import com.invisible.app.ui.theme.NeonGreen
import com.invisible.app.ui.theme.NeonMagenta
import com.invisible.app.ui.theme.NeonPurple
import com.invisible.app.ui.theme.TitleStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

private val cyclePalette = listOf(NeonCyan, NeonMagenta, NeonElectricBlue, NeonPurple)

/** Плавно переливающийся неоновый цвет: t от 0 до 1 по кругу палитры. */
private fun cycleColor(t: Float): Color {
    val x = (((t % 1f) + 1f) % 1f) * cyclePalette.size
    val i = x.toInt() % cyclePalette.size
    val f = x - x.toInt()
    return lerp(cyclePalette[i], cyclePalette[(i + 1) % cyclePalette.size], f)
}

@Composable
fun HomeScreen(onNavigate: (String) -> Unit) {
    var soundOn by remember { mutableStateOf(AudioEngine.enabled) }
    val t = rememberInfiniteTransition(label = "cycle")
    val phase by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "cyclePhase"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgVoid)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "INVISIBLE", style = DisplayStyle.copy(color = NeonCyan, letterSpacing = 3.sp))
            val shape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(BgSurface)
                    .border(1.dp, NeonCyan, shape)
                    .clickable {
                        soundOn = !soundOn
                        AudioEngine.enabled = soundOn
                        if (soundOn) AudioEngine.click()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (soundOn) "Звук: ВКЛ" else "Звук: ВЫКЛ",
                    style = CaptionStyle.copy(color = Color.White, fontSize = 13.sp)
                )
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val gap = 14.dp
            val byWidth: Dp = (maxWidth - gap) / 2
            val byHeight: Dp = (maxHeight - gap * 2) / 3
            val side: Dp = minOf(byWidth, byHeight)

            Column(
                verticalArrangement = Arrangement.spacedBy(gap),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    NeonTile("Мой телефон", 0, cycleColor(phase), side) { onNavigate("device") }
                    NeonTile("Wi-Fi", 1, cycleColor(phase + 0.2f), side) { onNavigate("wifi") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    NeonTile("Bluetooth", 2, cycleColor(phase + 0.4f), side) { onNavigate("bluetooth") }
                    NeonTile("GPS", 3, cycleColor(phase + 0.6f), side) { onNavigate("gps") }
                }
                NeonTile("Сотовая вышка", 4, cycleColor(phase + 0.8f), side) { onNavigate("cellular") }
            }
        }
    }
}

@Composable
private fun NeonTile(title: String, kind: Int, color: Color, side: Dp, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shown = if (pressed) NeonGreen else color

    Box(
        modifier = Modifier
            .size(side)
            .clip(RoundedCornerShape(24.dp))
            .clickable {
                if (!pressed) {
                    pressed = true
                    AudioEngine.click()
                    scope.launch {
                        delay(350)
                        onClick()
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = 8.dp.toPx()
            val tl = Offset(inset, inset)
            val sz = Size(size.width - inset * 2, size.height - inset * 2)
            val cr = CornerRadius(22.dp.toPx())
            drawRoundRect(shown.copy(alpha = if (pressed) 0.55f else 0.14f), tl, sz, cr)
            // свечение
            drawRoundRect(shown.copy(alpha = 0.10f), tl, sz, cr, style = Stroke(14.dp.toPx()))
            drawRoundRect(shown.copy(alpha = 0.18f), tl, sz, cr, style = Stroke(9.dp.toPx()))
            drawRoundRect(shown.copy(alpha = 0.35f), tl, sz, cr, style = Stroke(5.dp.toPx()))
            drawRoundRect(shown, tl, sz, cr, style = Stroke(2.5.dp.toPx()))
            drawTileIcon(kind, shown, Offset(size.width / 2f, size.height * 0.42f), size.minDimension * 0.30f)
        }
        Text(
            text = title,
            style = TitleStyle.copy(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 22.dp)
        )
    }
}

private fun DrawScope.drawTileIcon(kind: Int, color: Color, c: Offset, s: Float) {
    val sw = 3.dp.toPx()
    when (kind) {
        0 -> { // телефон
            val w = s * 0.62f
            val h = s * 1.05f
            drawRoundRect(
                color,
                Offset(c.x - w / 2f, c.y - h / 2f),
                Size(w, h),
                CornerRadius(s * 0.12f),
                style = Stroke(sw)
            )
            drawLine(
                color,
                Offset(c.x - w * 0.15f, c.y + h * 0.36f),
                Offset(c.x + w * 0.15f, c.y + h * 0.36f),
                sw,
                cap = StrokeCap.Round
            )
        }
        1 -> { // Wi-Fi
            val base = Offset(c.x, c.y + s * 0.45f)
            for (i in 1..3) {
                val r = s * 0.34f * i
                drawArc(
                    color = color,
                    startAngle = -135f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(base.x - r, base.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(sw, cap = StrokeCap.Round)
                )
            }
            drawCircle(color, 4.dp.toPx(), base)
        }
        2 -> { // Bluetooth
            val u = s * 0.5f
            val p = Path().apply {
                moveTo(c.x - u, c.y - u * 0.6f)
                lineTo(c.x + u, c.y + u * 0.6f)
                lineTo(c.x, c.y + u * 1.4f)
                lineTo(c.x, c.y - u * 1.4f)
                lineTo(c.x + u, c.y - u * 0.6f)
                lineTo(c.x - u, c.y + u * 0.6f)
            }
            drawPath(p, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        3 -> { // GPS
            val r = s * 0.6f
            drawCircle(color, r, c, style = Stroke(sw))
            drawCircle(color, r * 0.3f, c)
            drawLine(color, Offset(c.x, c.y - r * 1.35f), Offset(c.x, c.y - r * 0.6f), sw, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x, c.y + r * 0.6f), Offset(c.x, c.y + r * 1.35f), sw, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x - r * 1.35f, c.y), Offset(c.x - r * 0.6f, c.y), sw, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x + r * 0.6f, c.y), Offset(c.x + r * 1.35f, c.y), sw, cap = StrokeCap.Round)
        }
        else -> { // вышка
            val top = Offset(c.x, c.y - s * 0.55f)
            val bl = Offset(c.x - s * 0.5f, c.y + s * 0.65f)
            val br = Offset(c.x + s * 0.5f, c.y + s * 0.65f)
            drawLine(color, top, bl, sw, cap = StrokeCap.Round)
            drawLine(color, top, br, sw, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x - s * 0.25f, c.y + s * 0.1f), Offset(c.x + s * 0.25f, c.y + s * 0.1f), sw)
            drawCircle(color, 4.dp.toPx(), top)
            for (i in 1..2) {
                val r = s * 0.28f * i
                drawArc(
                    color = color,
                    startAngle = -50f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(top.x - r, top.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(sw * 0.8f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = color,
                    startAngle = 130f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(top.x - r, top.y - r),
                    size = Size(r * 2f, r * 2f),
                    style = Stroke(sw * 0.8f, cap = StrokeCap.Round)
                )
            }
        }
    }
}
