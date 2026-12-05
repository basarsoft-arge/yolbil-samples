package com.basarsoft.connectedyolbil.ui.theme

// Sistem tema bilgisini okuyup uygulama tema kararlarında kullanılmasını sağlar.

import android.content.Context
import android.content.res.Configuration

fun isSystemDarkMode(context: Context): Boolean {
    val currentNightMode =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    return currentNightMode == Configuration.UI_MODE_NIGHT_YES
}
