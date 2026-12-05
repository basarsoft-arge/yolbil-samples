package com.basarsoft.connectedyolbil.ui.theme

import androidx.compose.ui.graphics.Color

/** Shared day/night control colours for map, panels and navigation. */
data class ControlPalette(
    val surface: Color, val foreground: Color, val border: Color,
    val active: Color, val bar: Color, val closeBackground: Color, val closeForeground: Color,
    val accent: Color, val muted: Color, val inset: Color
)

fun controlPalette(dark: Boolean) = if (dark) ControlPalette(
    Color(0xFF26394B), Color(0xFFEDF4FB), Color(0xFF42596F), Color(0xFF245C8E),
    Color(0xFF112235), Color(0xFF482D39), Color(0xFFFFB4BD),
    Color(0xFFA1D1FF), Color(0xFFB2C3D4), Color(0xFF1B2D3E)
) else ControlPalette(
    Color(0xFFF9FBFE), Color(0xFF172F46), Color(0xFFD2DEEA), Color(0xFF1D639E),
    Color(0xFF122538), Color(0xFFFCE4E7), Color(0xFFB3263C),
    Color(0xFF1D639E), Color(0xFF52677B), Color(0xFFEDF3F9)
)
