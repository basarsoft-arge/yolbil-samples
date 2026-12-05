package com.basarsoft.connectedyolbil.screens.map.viewmodel

// MapViewModel state'ini konu bazlı holder arayüzlerine ayıran sözleşmeleri içerir.

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.AppCoordinate
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.model.TollRoadPopupInfo
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.screens.map.state.MapIncidentReportState
import com.basarsoft.connectedyolbil.screens.map.state.MapMeasurementState
import com.basarsoft.connectedyolbil.screens.map.state.MapOfflineState

// Büyük state sözleşmesini konu bazlı holder arayüzlerine böler.
// Mapper ve store implementasyonları bu küçük sözleşmeler üzerinden çalışır.
data class IntermediateStopStatusItem(
    val order: Int,
    val name: String,
    val distanceText: String,
    val timeText: String,
    val isCompleted: Boolean,
    val isActive: Boolean
)

// Navigasyon sırasında onay bekleyen ara durak
data class PendingRouteStop(
    val name: String,
    val subtitle: String?,
    val lon: Double,
    val lat: Double,
    val returnSheet: Enums.SheetType
)

interface SearchUiStateHolder {
    val searchTextOrigin: MutableState<String>
    val searchTextDestination: MutableState<String>
    val addressInfoArrayList: SnapshotStateList<DTOAddressInfo>
    val isListVisible: MutableState<Boolean>
    val isLoadingPoi: MutableState<Boolean>
    val currentSheet: MutableState<Enums.SheetType>
    val suppressAutoSearchSheet: MutableState<Boolean>
    val pendingAddress: MutableState<DTOAddressInfo?>
    val pendingAddressType: MutableState<String?>
    val pendingIntermediateIndex: MutableState<Int?>
    val shouldAutoFocusSearchBar: MutableState<Boolean>
    val selectSearchBarText: MutableState<Boolean>
    val cachedSearchBarText: MutableState<String?>
    val returnSheetAfterSearch: MutableState<Enums.SheetType?>
    val selectedPoiCategoryId: MutableState<String?>
}

interface RouteUiStateHolder {
    val isRouting: MutableState<Boolean>
    val isRoutingStarted: MutableState<Boolean>
    val isRoutePoi: MutableState<Boolean>
    val isRouteDisplayed: MutableState<Boolean>
    val totalTime: MutableState<String>
    val totalDistance: MutableState<String>
    val arrivalTime: MutableState<String>
    val totalFuelConsumption: MutableState<String>
    val fuelTypeStr: MutableState<String>
    val tollRoadPopupInfos: SnapshotStateList<TollRoadPopupInfo>
    val initialDistanceInMeters: MutableState<Int>
    val dynamicManifestDistance: MutableState<String>
    val dynamicManifestCommand: MutableState<String>
    val dynamicManifestText: MutableState<String>
    val intermediateStopsStatusText: MutableState<String>
    val intermediateStopsStatusItems: SnapshotStateList<IntermediateStopStatusItem>
    val intermediateStopsDeveloperPayload: MutableState<String>
    val manifestLastCommandSignature: MutableState<String?>
    val manifestFallbackActive: MutableState<Boolean>
    val staticManifestCurrentIndex: MutableState<Int?>
    val isRouteCreateMode: MutableState<Boolean>
    val routeCreatePoints: SnapshotStateList<DTOAddressInfo>
    val isTspCalculating: MutableState<Boolean>
    val tspOptimizationDistance: MutableState<Double?>
    val tspOptimizationDuration: MutableState<Double?>
    val nextCommandIcon: MutableState<Int?>
    val hasPoisOnMap: MutableState<Boolean>
    val startAddress: MutableState<DTOAddressInfo?>
    val endAddress: MutableState<DTOAddressInfo?>
    var startAdressType: AppCoordinate?
    var endAdressType: AppCoordinate?
    val intermediateStopPositions: SnapshotStateList<AppCoordinate>
    val snappedIntermediateStopPositions: SnapshotStateList<AppCoordinate>
    val completedIntermediateStops: SnapshotStateList<AppCoordinate>
    val intermediateStopTexts: SnapshotStateList<MutableState<String>>
    val intermediateStopTitles: SnapshotStateList<String>
    val intermediateStopIndices: SnapshotStateList<Int>
    val pendingIntermediateStopIndex: MutableState<Int?>
    val pendingIntermediateStopAddress: MutableState<DTOAddressInfo?>
    val pendingDestinationAddress: MutableState<DTOAddressInfo?>
    val isEditingPinnedDestination: MutableState<Boolean>
    val shouldDrawRouteOnSheetOpen: MutableState<Boolean>
    val isRouteOverview: MutableState<Boolean>
    val progressEpoch: MutableState<Int>
    var startPoi: AppCoordinate?
    var endPoi: AppCoordinate?
}

interface OfflineUiStateHolder {
    val offlineState: MapOfflineState
    val isOfflineDownloadRunning: MutableState<Boolean>
    val offlineDownloadProgress: MutableState<Int?>
    val offlineDownloadBytes: MutableState<Long?>
    val offlineDownloadTotalBytes: MutableState<Long?>
    val isOfflineDownloadPromptVisible: MutableState<Boolean>
    val isOfflineDownloadMandatory: MutableState<Boolean>
    val offlineDownloadPromptType: MutableState<Enums.OfflineDownloadPromptType>
    val offlineInstalledVersion: MutableState<String?>
    val offlineAvailableVersion: MutableState<String?>
    val isOfflineModeActive: MutableState<Boolean>
}

interface IncidentUiStateHolder {
    val incidentReportState: MapIncidentReportState
    val incidentReportSheetVisible: MutableState<Boolean>
    val incidentReportConfirmationVisible: MutableState<Boolean>
    val incidentReportSelectedType: MutableState<IncidentType?>
    val incidentReportSending: MutableState<Boolean>
    val incidentReportLastSubmittedType: MutableState<IncidentType?>
    val incidentReportSubmissionCounter: MutableState<Int>
    val incidentReportLastError: MutableState<MapIncidentReportState.IncidentReportError?>
    val incidentReportErrorCounter: MutableState<Int>
}

interface MeasurementUiStateHolder {
    val measurementState: MapMeasurementState
    val isCarMode: MutableState<Boolean>
    val favoriteAddress: MutableState<DTOAddressInfo?>
    val destinationPopupText: MutableState<String?>
    val favoriteLocationText: MutableState<String>
    val favoriteClickedButtonState: MutableState<Int>
    val selectedPoiName: MutableState<String>
    val favoriteAlternativeState: MutableState<Int>
    val isLoading: MutableState<Boolean>
    val isLoadingPoi: MutableState<Boolean>
    val isMapViewInitialized: MutableState<Boolean>
    val pendingMeasureMode: MutableState<Enums.MeasureMode>
    val activeMeasureMode: MutableState<Enums.MeasureMode>
    val measureResultText: MutableState<String>
    val isFromToFlowActive: MutableState<Boolean>
    val isMultiSelectionMode: MutableState<Boolean>
    val pendingMultiSelectionPoints: SnapshotStateList<AppCoordinate>
    val isSelectingFavoriteLocation: MutableState<Boolean>
    val isOnlyMapVisible: MutableState<Boolean>
    val buttonOffsetY: MutableState<Dp>
    val selectedCategoryLabel: MutableState<String?>
    val selectedCategoryColor: MutableState<Color>
    val isCheckInternet: MutableState<Boolean>
    val clusterIconResId: MutableState<Int>
    val changeArNavigation: MutableState<Boolean>
    val isInPipMode: MutableState<Boolean>
    val isSimulationRunning: MutableState<Boolean>
    val isDeviceOrientationFocused: MutableState<Boolean>
    val sheetHeight: MutableState<Dp>
}
