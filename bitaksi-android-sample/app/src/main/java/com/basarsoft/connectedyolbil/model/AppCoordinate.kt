package com.basarsoft.connectedyolbil.model

import com.basarsoft.yolbil.core.MapPos

// Uygulama içindeki saf koordinat modeli.
// ViewModel katmanında SDK tipi taşımamak için MapPos yerine bu tip kullanılır.
data class AppCoordinate(
    val x: Double, // Boylam
    val y: Double  // Enlem
)

// Runtime / SDK çağrısı yapılacağı zaman uygulama modelini SDK modeline çevirir.
fun AppCoordinate.toMapPos(): MapPos = MapPos(x, y)

// SDK'dan gelen koordinatı tekrar ViewModel'de tutulabilecek uygulama modeline çevirir.
fun MapPos.toAppCoordinate(): AppCoordinate = AppCoordinate(x = x, y = y)
