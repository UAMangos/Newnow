package com.invisible.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.CaptionStyle
import com.invisible.app.ui.theme.NeonCyan
import com.invisible.app.ui.theme.TextSecondary

/** Неоновый текст: белая сердцевина и цветное свечение. */
@Composable
fun NeonText(
    text: String,
    color: Color,
    fontSize: TextUnit = 28.sp,
    letterSpacing: TextUnit = 2.sp,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = Color.White,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = letterSpacing,
            shadow = Shadow(color.copy(alpha = 0.95f), Offset.Zero, 28f)
        )
    )
}

@Composable
fun NeonButton(text: String, color: Color = NeonCyan, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .shadow(14.dp, shape, ambientColor = color, spotColor = color)
            .clip(shape)
            .background(
                Brush.horizontalGradient(listOf(color.copy(alpha = 0.34f), color.copy(alpha = 0.10f)))
            )
            .border(
                1.6.dp,
                Brush.linearGradient(listOf(color, Color.White.copy(alpha = 0.8f), color)),
                shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = BodyStyle.copy(
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                shadow = Shadow(color.copy(alpha = 0.9f), Offset.Zero, 14f)
            )
        )
    }
}

/** Круглая неоновая кнопка с короткой надписью внутри. */
@Composable
fun RoundNeonButton(text: String, color: Color = NeonCyan, diameter: Dp = 92.dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(diameter)
            .shadow(16.dp, CircleShape, ambientColor = color, spotColor = color)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(listOf(color.copy(alpha = 0.42f), color.copy(alpha = 0.10f)))
            )
            .border(
                1.8.dp,
                Brush.linearGradient(listOf(color, Color.White.copy(alpha = 0.85f), color)),
                CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = BodyStyle.copy(
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                shadow = Shadow(color.copy(alpha = 0.9f), Offset.Zero, 14f)
            )
        )
    }
}

@Composable
fun NeonCard(
    color: Color = NeonCyan,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(16.dp, shape, ambientColor = color, spotColor = color)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(color.copy(alpha = 0.20f), Color(0xFF13131E), Color(0xFF0E0E17))
                )
            )
            .border(
                1.4.dp,
                Brush.linearGradient(listOf(color, color.copy(alpha = 0.18f), color.copy(alpha = 0.7f))),
                shape
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = Color.White) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = CaptionStyle.copy(fontSize = 14.sp),
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = BodyStyle.copy(color = valueColor, fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1.4f)
        )
    }
}

@Composable
fun NeonBar(fraction: Float, color: Color) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(shape)
            .background(Color(0x22FFFFFF))
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(shape)
                .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color, Color.White)))
        )
    }
}

@Composable
fun SectionTitle(text: String, color: Color = NeonCyan) {
    Text(
        text = text,
        style = BodyStyle.copy(
            color = Color.White,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            shadow = Shadow(color.copy(alpha = 0.95f), Offset.Zero, 18f)
        )
    )
}

@Composable
fun HintText(text: String) {
    Text(text = text, style = CaptionStyle.copy(color = TextSecondary, fontSize = 13.sp))
}

/**
 * Общий каркас экрана: живой фон, заголовок и кнопка «Назад».
 * header — необязательный свой Composable вместо текстового заголовка (например, спутник на орбите).
 */
@Composable
fun ScreenScaffold(
    title: String,
    onBack: () -> Unit,
    accent: Color = NeonCyan,
    titleSize: TextUnit = 24.sp,
    titleGap: Dp = 34.dp,
    header: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        NeonBackground()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                NeonButton(text = "← Назад", color = accent) {
                    AudioEngine.back()
                    onBack()
                }
                if (header != null) {
                    Spacer(Modifier.width(12.dp))
                    Box(Modifier.weight(1f)) { header() }
                } else if (title.isNotEmpty()) {
                    Spacer(Modifier.width(titleGap))
                    NeonText(text = title, color = accent, fontSize = titleSize)
                }
            }
            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content
            )
        }
    }
}
