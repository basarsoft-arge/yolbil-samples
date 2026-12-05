package com.basarsoft.connectedyolbil.infrastructure.runtime

import com.basarsoft.connectedyolbil.infrastructure.runtime.measurement.MapMeasurementController
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel

// ViewModel'in runtime nesnelerine doğrudan gömülmesini azaltan küçük bir adaptör katmanıdır.
// Harita SDK tarafına dokunan operasyonlar burada toplanır.
class MapRuntimeCoordinator(
    private val runtime: MapRuntimeController
) {
    fun activateMeasure(viewModel: MapViewModel, mode: com.basarsoft.connectedyolbil.constants.Enums.MeasureMode) {
        MapMeasurementController.activate(viewModel, mode)
    }

    fun deactivateMeasure(viewModel: MapViewModel, resetSheet: Boolean = true) {
        MapMeasurementController.deactivate(viewModel, resetSheet)
    }

    fun undoMeasureLastPoint(viewModel: MapViewModel) {
        MapMeasurementController.undoLastPoint(viewModel)
    }

    fun applyTrafficStyleRouteState(isRouting: Boolean, isRoutingStarted: Boolean) {
        // Trafik layer stilinde rota vurgusunu açıp kapatır.
        val shouldHighlightRoute = isRouting || isRoutingStarted
        val parameterValue = if (shouldHighlightRoute) "true" else "false"
        runtime.trafficTileDecoder?.setStyleParameter("routeStarted", parameterValue)
        runtime.trafficTileDecoderAA?.setStyleParameter("routeStarted", parameterValue)
    }

    fun updateOfflineMode(isActive: Boolean) {
        // Offline mod aktifse tile/data source sadece cache'ten okur.
        runtime.ybOfflineStoredDataSource?.isCacheOnlyMode = isActive
    }
}
