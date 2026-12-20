package com.discocock.launcher.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Custom "Başlat" button color; Unspecified = keep the built-in style. */
val LocalLaunchButtonColor = staticCompositionLocalOf { Color.Unspecified }

private fun discoColorScheme(accent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = Color(0xFF0B0D14),
    primaryContainer = Color(0xFF232B45),
    onPrimaryContainer = Color(0xFFE4E8FF),
    secondary = DiscoAccent,
    onSecondary = Color(0xFF0B0D14),
    secondaryContainer = DiscoSurfaceVariant,
    onSecondaryContainer = DiscoOnSurface,
    tertiary = DiscoViolet,
    background = DiscoInk,
    onBackground = DiscoOnSurface,
    surface = DiscoSurface,
    onSurface = DiscoOnSurface,
    surfaceVariant = DiscoSurfaceVariant,
    onSurfaceVariant = DiscoOnSurfaceMuted,
    surfaceContainer = Color(0xFF111521),
    surfaceContainerHigh = Color(0xFF161B29),
    surfaceContainerHighest = Color(0xFF1B2132),
    outline = DiscoOutline,
    outlineVariant = Color(0xFF232A3B),
    error = DiscoDanger,
    onError = Color(0xFF1A0505),
)

@Composable
fun DiscoTheme(accentColor: Color = DiscoAccent, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = discoColorScheme(accentColor),
        content = content,
    )
}
