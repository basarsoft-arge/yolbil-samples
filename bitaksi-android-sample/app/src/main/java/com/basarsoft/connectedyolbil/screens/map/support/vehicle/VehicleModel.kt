package com.basarsoft.connectedyolbil.screens.map.support.vehicle

// Model indirme ve model metadata islemlerinde kullanilan yardimci siniflari icerir.

data class VehicleModel(
    val id: String,
    val displayName: String,
    val filePath: String,
    val scale: Float? = null
)
