package com.invisible.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = BgVoid,
    primaryContainer = NeonElectricBlue,
    secondary = NeonMagenta,
    onSecondary = BgVoid,
    tertiary = NeonGreen,
    background = BgVoid,
    onBackground = TextPrimary,
    surface = BgSurface,
    onSurface = TextPrimary,
    surfaceVariant = BgCard,
    onSurfaceVariant = TextSecondary,
    outline = BorderNeon,
    error = NeonRed,
    onError = TextPrimary,
)

@Composable
fun InvisibleTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = androidx.compose.material3.Typography(),
        content = content,
    )
}
