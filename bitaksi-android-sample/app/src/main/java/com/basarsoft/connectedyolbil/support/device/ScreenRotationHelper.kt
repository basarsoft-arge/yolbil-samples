package com.basarsoft.connectedyolbil.support.device

// Arayuz katmaninda tekrar kullanilan kucuk yardimci bilesen ve fonksiyonlari icerir.

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration


// Dinamik simge seçimi fonksiyonu
@Composable
fun isLandscape(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

}
