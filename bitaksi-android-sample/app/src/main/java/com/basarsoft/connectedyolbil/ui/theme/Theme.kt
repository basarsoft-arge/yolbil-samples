package com.basarsoft.connectedyolbil.ui.theme

// Uygulama tema sistemi, renkler ve tipografi tanimlarini icerir.

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel


@Composable
fun YolbilConnectedTheme(viewModel: MapSettingsViewModel, content: @Composable () -> Unit) {
    val darkTheme = when (viewModel.themeMode.value) {
        Enums.ThemeMode.DARK -> true
        Enums.ThemeMode.LIGHT -> false
        Enums.ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (darkTheme) ThemeColors.DarkColors else ThemeColors.LightColors
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
