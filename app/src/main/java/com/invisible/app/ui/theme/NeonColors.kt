package com.invisible.app.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.cos

/**
 * Настоящий переливающийся неон: цвет плавно ходит по кругу
 * зелёный -> циан -> синий -> пурпур -> маджента -> и обратно.
 * t — любое число, период 1.0.
 */
fun neonColor(t: Float): Color {
    val w = 0.5f - 0.5f * cos(2.0 * PI * t).toFloat()
    return Color.hsv(150f + 170f * w, 0.92f, 1f)
}
