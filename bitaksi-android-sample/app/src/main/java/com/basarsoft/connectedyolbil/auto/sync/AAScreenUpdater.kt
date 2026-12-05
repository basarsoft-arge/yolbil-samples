package com.basarsoft.connectedyolbil.auto.sync

// Telefon ve Android Auto ekranlari arasindaki senkronizasyon yardimcilarini icerir.

import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.auto.service.AACarAppService
import com.basarsoft.connectedyolbil.auto.state.AANavigationDataHolder
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication

class AAScreenUpdater(private val vm: MapViewModel) {
    fun start(vehicleTypeText: String) {
        Companion.start(vm, vehicleTypeText)
    }

    companion object {
        @Volatile private var last: Snapshot? = null
        @Volatile private var job: Job? = null
        private val lock = Any()

        data class Snapshot(
            val start: String, val end: String,
            val curDist: String, val total: String,
            val eta: String, val cmd: String, val icon: String, val vehicle: String,
            val guidance: com.basarsoft.connectedyolbil.screens.map.navigation.GatewayGuidance?,
            val speedLimit: Int
        )

        fun ensureRunning(vm: MapViewModel, vehicleTypeText: String = MyApplication.instance.getString(R.string.txt_vehicle)) {
            start(vm, vehicleTypeText)
        }

        fun start(vm: MapViewModel, vehicleTypeText: String = MyApplication.instance.getString(R.string.txt_vehicle)) {
            synchronized(lock) {
                if (job?.isActive == true) return
                job = CoroutineScope(Dispatchers.Default).launch {
                    try {
                        runLoop(vm, vehicleTypeText)
                    } finally {
                        synchronized(lock) { job = null }
                    }
                }
            }
        }

        private suspend fun runLoop(vm: MapViewModel, vehicleTypeText: String) {
            while (currentCoroutineContext().isActive) {
                delay(1300)
                val settings = com.basarsoft.connectedyolbil.MapVMProvider.getSettings()
                val routingStarted = vm.isRoutingStarted.value
                val hudActive = AANavigationDataHolder.speedHudActive
                val routePreviewActive = vm.runtime.navigationUsageAA?.hasRoutePreviewAA(vm) == true ||
                    (!routingStarted && AANavigationDataHolder.routeOptions.isNotEmpty())
                val snap = Snapshot(
                    start = vm.searchTextOrigin.value,
                    end = vm.searchTextDestination.value,
                    curDist = vm.dynamicManifestDistance.value,
                    total = vm.totalDistance.value,
                    eta = vm.arrivalTime.value,
                    cmd = vm.dynamicManifestText.value,
                    icon = vm.dynamicManifestCommand.value,
                    vehicle = vehicleTypeText,
                    guidance = AANavigationDataHolder.gatewayGuidance,
                    speedLimit = settings?.topSpeedLimit?.value?.toIntOrNull() ?: 0
                )
                if (!routingStarted && !routePreviewActive && !hudActive) {
                    AANavigationDataHolder.clear()
                    AACarAppService.currentScreen?.invalidate()
                    runCatching { AAMapControls.requestSingleFrame() }
                    last = null
                    return
                }

                val speedFromSettings = settings?.currentSpeed?.value ?: 0
                vm.runtime.navigationUsageAA?.scheduleRouteHealthCheck(vm)
                if (speedFromSettings > 0) {
                    AANavigationDataHolder.currentSpeedKmh = speedFromSettings
                }
                if (snap.speedLimit > 0) {
                    AANavigationDataHolder.speedLimitKmh = snap.speedLimit
                }

                if (snap != last) {
                    last = snap
                    AANavigationDataHolder.apply {
                        startLocationName = snap.start
                        endLocationName = snap.end
                        currentDistance = snap.curDist
                        totalDistance = snap.total
                        arrivalTime = snap.eta
                        currentCommand = snap.cmd
                        currentCommandIcon = snap.icon
                        vehicleType = snap.vehicle
                    }
                    // Panel açıkken yalnız trip güncellenir.
                    AACarAppService.currentScreen?.onNavigationDataChanged()
                }
                runCatching { AAMapControls.requestSingleFrame() }
            }
        }
    }
}
