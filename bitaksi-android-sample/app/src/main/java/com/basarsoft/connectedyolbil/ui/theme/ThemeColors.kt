package com.basarsoft.connectedyolbil.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

object ThemeColors {
    private fun scheme(dark: Boolean): androidx.compose.material3.ColorScheme {
        val c = controlPalette(dark)
        val base = if (dark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary = c.active, onPrimary = Color.White,
            primaryContainer = c.active, onPrimaryContainer = Color.White,
            secondary = c.active, onSecondary = Color.White,
            secondaryContainer = c.inset, onSecondaryContainer = c.foreground,
            tertiary = c.accent, onTertiary = if (dark) c.bar else Color.White,
            background = Color.Transparent, onBackground = c.foreground,
            surface = c.surface, onSurface = c.foreground,
            surfaceVariant = c.inset, onSurfaceVariant = c.muted,
            surfaceContainer = c.surface, surfaceContainerLow = c.inset,
            surfaceContainerHigh = c.surface, surfaceContainerHighest = c.inset,
            surfaceContainerLowest = c.inset, surfaceTint = Color.Transparent,
            outline = c.border, outlineVariant = c.border.copy(alpha = .6f)
        )
    }
    val LightColors = scheme(false)
    val DarkColors = scheme(true)
}
