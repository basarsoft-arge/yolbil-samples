package com.basarsoft.connectedyolbil.auto.state

// Android Auto tarafinda paylasilan navigasyon durum verilerini tutar.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import com.basarsoft.yolbil.core.MapPos

data class AARouteOption(
    val index: Int,
    val timeText: String,
    val distanceText: String,
    val titleText: String,
    val isSelected: Boolean,
    val durationSeconds: Long = 0L,
    val distanceMeters: Double = 0.0
)

object AANavigationDataHolder {
    var startLocationName: String = ""
    var endLocationName: String = ""
    var currentDistance: String = ""
    var totalDistance: String = ""
    var arrivalTime: String = ""
    var vehicleType: String = ""
    var currentCommand: String = "" // AR yön komutu
    var currentCommandIcon: String = "" // AR yön komutu

    @Volatile var gatewayGuidance: com.basarsoft.connectedyolbil.screens.map.navigation.GatewayGuidance? = null

    var commandDistance: String = "" // AR mesafe
    var lon: Double = 0.0
    var lat: Double = 0.0


    var routePoints: List<MapPos> = emptyList()
    var routeOptions: List<AARouteOption> = emptyList()

    @Volatile var currentSpeedKmh: Int = 0
    @Volatile var speedLimitKmh: Int = 0
    @Volatile var speedHudActive: Boolean = false

    @Volatile var dashboardViewportActive: Boolean = false

    fun markSpeedHudActive() {
        speedHudActive = true
    }

    fun clearSpeedHud() {
        speedHudActive = false
        currentSpeedKmh = 0
        speedLimitKmh = 0
    }

    fun clear() {
        gatewayGuidance = null
        startLocationName = ""
        endLocationName = ""
        currentDistance = ""
        totalDistance = ""
        arrivalTime = ""
        vehicleType = ""
        currentCommand = ""
        currentCommandIcon = ""
        commandDistance = ""
        lon = 0.0
        lat = 0.0
        routePoints = emptyList()
        routeOptions = emptyList()
        clearSpeedHud()
    }
}
