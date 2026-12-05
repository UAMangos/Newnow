package com.invisible.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.invisible.app.audio.AudioEngine
import com.invisible.app.ui.theme.BodyStyle
import com.invisible.app.ui.theme.NeonCyan

/**
 * Добавка к высоте ВСЕХ кнопок приложения (~1 мм на экране). Распределяется поровну на верхний и нижний отступ,
 * поэтому полная высота кнопки растёт ровно на это значение. Общие кнопки берут её отсюда.
 */
val ButtonExtraHeight: Dp = 6.dp

/**
 * Объёмная неоновая кнопка: выпуклая грань с градиентом, бликом и свечением стоит на тёмной боковой стенке.
 * При нажатии грань продавливается вниз и закрывает стенку.
 */
@Composable
fun Neon3DButton(
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    depth: Dp = 6.dp,
    cornerRadius: Dp = 14.dp,
    horizontalPadding: Dp = 14.dp,
    verticalPadding: Dp = 9.dp,
    fillWidth: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium),
        label = "btn3dPress"
    )
    Box(
        modifier = modifier
            .padding(bottom = depth)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
    ) {
        // боковая стенка
        Box(
            Modifier
                .matchParentSize()
                .offset(y = depth)
                .clip(shape)
                .background(lerp(Color.Black, color, 0.40f))
                .border(1.dp, color.copy(alpha = 0.55f), shape)
        )
        // выпуклая грань
        Box(
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .offset(y = depth * press)
                .shadow(
                    elevation = 10.dp * (1f - 0.7f * press),
                    shape = shape,
                    ambientColor = color,
                    spotColor = color
                )
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(lerp(Color(0xFF202A3A), color, 0.55f), lerp(Color(0xFF0A0F18), color, 0.18f))
                    )
                )
                .border(1.6.dp, color, shape)
                .drawWithContent {
                    drawContent()
                    // блик по верхней кромке
                    val inset = cornerRadius.toPx() * 0.7f
                    drawLine(
                        color = Color.White.copy(alpha = 0.55f),
                        start = Offset(inset, 2.5.dp.toPx()),
                        end = Offset(size.width - inset, 2.5.dp.toPx()),
                        strokeWidth = 1.6.dp.toPx()
                    )
                }
                .padding(horizontal = horizontalPadding, vertical = verticalPadding + ButtonExtraHeight / 2),
            contentAlignment = Alignment.Center,
            content = content
        )
    }
}

/** Объёмная кнопка с текстом. */
@Composable
fun Neon3DTextButton(
    text: String,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fontSize: Int = 13
) {
    Neon3DButton(color = color, onClick = onClick, modifier = modifier) {
        Text(
            text = text,
            style = BodyStyle.copy(color = Color.White, fontSize = fontSize.sp, fontWeight = FontWeight.SemiBold)
        )
    }
}

/** Объёмная кнопка «Назад» для всех экранов: сама проигрывает звук возврата. */
@Composable
fun Back3DButton(onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = NeonCyan) {
    Neon3DButton(
        color = color,
        onClick = {
            AudioEngine.back()
            onClick()
        },
        modifier = modifier,
        horizontalPadding = 14.dp,
        verticalPadding = 8.dp
    ) {
        Text(
            text = "‹  Назад",
            style = BodyStyle.copy(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        )
    }
}
