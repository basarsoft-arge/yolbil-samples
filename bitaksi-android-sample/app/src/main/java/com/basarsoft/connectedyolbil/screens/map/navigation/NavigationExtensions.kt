package com.basarsoft.connectedyolbil.screens.map.navigation

// Navigasyon tipleri için küçük dönüştürücü extension fonksiyonlarını içerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import com.basarsoft.yolbil.navigation.RouteType

fun RouteType?.toValhallaProfile(): String = when (this) {
    RouteType.Pedestrian -> "pedestrian"
    RouteType.Truck -> "truck"
    RouteType.Car -> "auto"
    else -> "auto"
}
