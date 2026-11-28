package com.invisible.app.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val CyberFont = FontFamily.Default

val DisplayStyle = TextStyle(
    fontFamily = CyberFont,
    fontWeight = FontWeight.Bold,
    fontSize = 28.sp,
    color = TextPrimary,
)

val TitleStyle = TextStyle(
    fontFamily = CyberFont,
    fontWeight = FontWeight.SemiBold,
    fontSize = 18.sp,
    color = TextPrimary,
)

val BodyStyle = TextStyle(
    fontFamily = CyberFont,
    fontWeight = FontWeight.Normal,
    fontSize = 14.sp,
    color = TextPrimary,
)

val CaptionStyle = TextStyle(
    fontFamily = CyberFont,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    color = TextSecondary,
)
