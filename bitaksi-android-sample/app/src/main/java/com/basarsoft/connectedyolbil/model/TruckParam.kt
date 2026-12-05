package com.basarsoft.connectedyolbil.model

// Uygulama genelinde kullanilan temel domain ve UI model tanimlarini icerir.

data class TruckParam(
    val key: String,       // shared key ve ViewModel için
    val label: String,
    val unit: String,
    val min: Float,
    val max: Float,
    val defaultValue: Float
)
