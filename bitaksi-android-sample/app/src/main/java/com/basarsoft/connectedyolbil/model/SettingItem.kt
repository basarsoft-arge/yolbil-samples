package com.basarsoft.connectedyolbil.model

// Uygulama genelinde kullanilan temel domain ve UI model tanimlarini icerir.

data class SettingItem(
    val key: String,
    val label: String,
    val iconRes: Int // drawable id
)
