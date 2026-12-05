package com.basarsoft.connectedyolbil.screens.map.logic

// Harita ekranındaki çeşitli UI yardımcı davranışlarını tek yerde toplar.

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.auto.service.AACarAppService
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel

fun getVehicleBasedTopSpeed(topSpeed: Double?, vehicleType: Int): Int {
    if (topSpeed == null) return 0
    return when (vehicleType) {
        1 -> when {
            topSpeed >= 130 -> 90
            topSpeed >= 110 -> 85
            topSpeed >= 80 -> 80
            topSpeed >= 70 -> 50
            topSpeed >= 50 -> 30
            topSpeed >= 30 -> 30
            else -> 50
        }

        else -> topSpeed.toInt()
    }
}

@Composable
fun LifecycleAwareBackHandler(
    enabled: Boolean,
    onBack: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val isBackHandlerActive = remember { mutableStateOf(enabled) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isBackHandlerActive.value = true
                Lifecycle.Event.ON_PAUSE -> isBackHandlerActive.value = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (isBackHandlerActive.value && enabled) {
        BackHandler { onBack() }
    }
}

fun restartApp(context: Context) {
    val isCarModeActive = MapVMProvider.get()?.isCarMode?.value == true
    if (isCarModeActive) {
        val isOfflineEnabled = sharedPreferencesManager?.getMapState("auto_download_map") == true
        if (isOfflineEnabled) {
            AAMapControls.handleOfflineTransition()
            runCatching { AACarAppService.currentScreen?.invalidate() }
        } else {
            AAMapControls.resumeAfterOffline()
            runCatching { AACarAppService.currentScreen?.showTransientReset() }
        }
        val changed = MapVMProvider.setPhoneForeground(false)
        if (changed) {
            runCatching { AAMapControls.phoneForegroundChanged(false) }
        }
    }
}

/**
 * Yukseltilmis binalari acar veya kapatir.
 *
 * Yalniz stil parametresini degistirir; kamerayi **oynatmaz**. Eski `toggle3DMode`
 * ayni anda zoom'u 18/21'e cekip egimi degistiriyor ve kullanicinin konumuna
 * odakliyordu. Sag ustteki "2D/3B" pilinde bu bir kip degisimiydi, ama katman
 * sayfasinda yalniz bir ayrinti anahtari: haritanin baktigi yeri degistirmesi
 * beklenmiyor.
 */
fun setElevatedBuildings(
    enabled: Boolean,
    mapSettingsViewModel: MapSettingsViewModel,
    mapViewModel: MapViewModel
) {
    mapSettingsViewModel.is3DMode = enabled
    mapViewModel.runtime.vectorTileDecoder?.setStyleParameter(
        "mapDimension",
        if (enabled) "3d" else "2d"
    )
    mapViewModel.runtime.mapView?.requestRender()
}

fun syncPoiClusterZoom(vm: MapViewModel) {
    val z = if (vm.isRoutingStarted.value) 12f else 18f
    vm.runtime.poiVectorLayerMarker?.maximumClusterZoom = z
    vm.runtime.poiVectorLayerMarkerAA?.maximumClusterZoom = z
}
