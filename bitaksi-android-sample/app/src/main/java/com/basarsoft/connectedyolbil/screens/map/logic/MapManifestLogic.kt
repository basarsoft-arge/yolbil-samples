package com.basarsoft.connectedyolbil.screens.map.logic

// Navigasyon manifest verisini üretme ve ekrana yansıtma mantığını içerir.

import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.screens.map.navigation.getIconForDirection
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import java.text.DecimalFormat
import java.time.LocalTime
import kotlin.math.ceil
import com.basarsoft.connectedyolbil.screens.map.support.formatDurationSeconds

fun formatRemainingDistance(totalDistance: Double?): String = when {
    totalDistance == null -> ""
    totalDistance < 1000 -> {
        val rounded = (totalDistance / 10).toInt() * 10
        if (rounded == 0) "" else "$rounded m"
    }
    totalDistance < 10_000 -> {
        val km = totalDistance / 1000
        val df = DecimalFormat("#.#")
        "${df.format(km)} km"
    }
    else -> "${(totalDistance / 1000).toInt()} km"
}

fun setDynamicManifestCommand(
    manifestText: String?,
    manifestDistance: Double?,
    manifestCommand: String?,
    mapViewModel: MapViewModel
) {
    mapViewModel.updateDynamicManifestDistance((manifestDistance?.toInt()?.toString() ?: "0"))
    mapViewModel.updateDynamicManifestCommand(manifestCommand ?: "Komut Yok")
    val fallbackStreet = run {
        val instructions = mapRuntimeController.navigationResult?.instructions
        if (instructions != null && instructions.size() > 0) instructions.get(0).streetName else null
    }
    mapViewModel.updateDynamicManifestText((manifestText ?: fallbackStreet).orEmpty())
}

fun setDynamicManifestText(
    manifestText: String?,
    manifestDistance: Double?,
    topSpeed: Double?,
    nextCommands: com.basarsoft.yolbil.navigation.TurnCommandEnumVector?,
    totalDistance: Double?,
    totalTime: Double?,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
) {
    val formattedTotalDistance = formatRemainingDistance(totalDistance)

    val formattedTotalTime = formatDurationSeconds(totalTime)

    val arrivalTime = LocalTime.now().plusSeconds(totalTime?.toLong() ?: 0L)
    val formattedArrivalTime = "${arrivalTime.hour}:${arrivalTime.minute.toString().padStart(2, '0')}"

    if (manifestDistance != null && mapViewModel.dynamicManifestDistance.value != manifestDistance.toInt().toString()) {
        mapViewModel.updateDynamicManifestDistance(manifestDistance.toInt().toString())
    }
    if (mapViewModel.dynamicManifestText.value != manifestText) {
        mapViewModel.updateDynamicManifestText(manifestText.toString())
    }
    if (topSpeed != null) {
        val adjustedTopSpeed = getVehicleBasedTopSpeed(topSpeed, mapSettingsViewModel.vehicleType.value)
        if (mapSettingsViewModel.topSpeedLimit.value != adjustedTopSpeed.toString()) {
            mapSettingsViewModel.updateTopSpeed(adjustedTopSpeed.toString())
        }
    }
    if (mapViewModel.totalDistance.value != formattedTotalDistance) {
        mapViewModel.updateTotalDistance(formattedTotalDistance)
    }
    if (mapViewModel.totalTime.value != formattedTotalTime) {
        mapViewModel.updateTotalTime(formattedTotalTime)
    }
    if (mapViewModel.arrivalTime.value != formattedArrivalTime) {
        mapViewModel.updateArrivalTime(formattedArrivalTime)
    }
    if (nextCommands != null && nextCommands.size() > 0) {
        val nextCommand = nextCommands[0]
        val iconRes = getIconForDirection(nextCommand.toString())
        if (mapViewModel.nextCommandIcon.value != iconRes) {
            mapViewModel.updateNextCommandIcon(iconRes)
        }
    }
}

fun updateRemainingRouteInfo(
    totalDistance: Double?,
    totalTime: Double?,
    mapViewModel: MapViewModel
) {
    val formattedTotalDistance = formatRemainingDistance(totalDistance)

    val formattedTotalTime = formatDurationSeconds(totalTime)

    val arrivalTime = LocalTime.now().plusSeconds(totalTime?.toLong() ?: 0L)
    val formattedArrivalTime = "${arrivalTime.hour}:${arrivalTime.minute.toString().padStart(2, '0')}"

    mapViewModel.updateTotalDistance(formattedTotalDistance)
    mapViewModel.updateTotalTime(formattedTotalTime)
    mapViewModel.updateArrivalTime(formattedArrivalTime)
}

fun centerMarker(mapViewModel: MapViewModel) {
    val runtime = mapRuntimeController
    runtime.mapView?.setFollowBlueDot(true, 20f, 1f)
    mapViewModel.isDeviceOrientationFocused.value = true
}
