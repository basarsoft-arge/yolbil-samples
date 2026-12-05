package com.basarsoft.connectedyolbil.screens.map.navigation

// Sistem seviyesindeki hesaplama ve cihaz yardimci islevlerini icerir.

class KalmanFilter(var q: Float, var r: Float) {
    private var p: Float = 1f
    private var x: Float = 0f

    fun filter(z: Float): Float {
        val p_ = p + q
        val k = p_ / (p_ + r)
        x += k * (z - x)
        p = (1 - k) * p_
        return x
    }
}

val kalmanFilter = KalmanFilter(0.1f, 1f) // Gürültü azaltma parametreleri

fun updateFilteredSpeed(speed: Double): Float {

        val speedKmh = (speed * 3.6).toFloat() // Ondalık hassasiyeti koruyarak km/h'ye çevir

        val filteredSpeedKmh = kalmanFilter.filter(speedKmh) // Kalman filtresinden geçir

     //   Log.d("Speed", "Filtrelenmiş Hız: $filteredSpeedKmh km/h")

    return filteredSpeedKmh
}
