package com.basarsoft.connectedyolbil.screens.map.viewmodel

// Harita ekranının state ve kullanıcı aksiyonlarını orkestre eden ana ViewModel'dir.

import android.content.Context
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.infrastructure.runtime.MapRuntimeController
import com.basarsoft.connectedyolbil.infrastructure.runtime.MapRuntimeCoordinator
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.screens.map.contracts.MapAction
import com.basarsoft.connectedyolbil.screens.map.contracts.MapUiState
import com.basarsoft.connectedyolbil.screens.map.logic.MapIncidentDelegate
import com.basarsoft.connectedyolbil.screens.map.logic.MapOfflineDelegate
import com.basarsoft.connectedyolbil.screens.map.logic.refreshSavedPlaceMarkers
import com.basarsoft.connectedyolbil.screens.map.support.parseDistanceToMeters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Harita ekranının ana orkestrasyon noktasıdır.
// Compose tarafı çoğunlukla bu sınıfın expose ettiği state flow'ları gözlemler.
open class MapViewModel(
    private val appContext: Context,
    preferences: SharedPreferencesManager,
    private val runtimeController: MapRuntimeController,
    private val runtimeCoordinator: MapRuntimeCoordinator,
    private val offlineDelegate: MapOfflineDelegate,
    private val incidentDelegate: MapIncidentDelegate,
    private val stateStore: MapViewModelState = DefaultMapViewModelState(preferences)
) : ViewModel(), MapViewModelState by stateStore {
    val routeTolls = com.basarsoft.connectedyolbil.screens.map.toll.RouteTollController(
        viewModelScope,
        { listOfNotNull(runtime.mapView?.let { it to it.layers }, runtime.mapViewAA?.let { it to it.layers }) },
        {
            runCatching { com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.invalidate() }
        }
    )
    val mapPoiDetails = com.basarsoft.connectedyolbil.screens.map.poi.MapPoiDetailController(
        appContext.applicationContext, viewModelScope
    )
    val navigationGuidancePending = androidx.compose.runtime.mutableStateOf(false)
    val gatewayGuidance = androidx.compose.runtime.mutableStateOf<com.basarsoft.connectedyolbil.screens.map.navigation.GatewayGuidance?>(null)

    private val _uiState = MutableStateFlow(MapUiState())
    val uiState: StateFlow<MapUiState> = _uiState
    private val _searchUiState = MutableStateFlow(SearchUiState())
    val searchUiState: StateFlow<SearchUiState> = _searchUiState
    private val _routeUiState = MutableStateFlow(RouteUiState())
    val routeUiState: StateFlow<RouteUiState> = _routeUiState
    private val _offlineUiState = MutableStateFlow(OfflineUiState())
    val offlineUiStateFlow: StateFlow<OfflineUiState> = _offlineUiState
    private val _incidentUiState = MutableStateFlow(IncidentUiState())
    val incidentUiState: StateFlow<IncidentUiState> = _incidentUiState
    private val _measurementUiState = MutableStateFlow(MeasurementUiState())
    val measurementUiState: StateFlow<MeasurementUiState> = _measurementUiState

    private val _hasPoiResults = MutableStateFlow(false)
    val runtime: MapRuntimeController
        get() = runtimeController

    override fun onCleared() {
        mapPoiDetails.dismiss()
        routeTolls.close()
        super.onCleared()
    }

    fun initialize(activity: MainActivity) {
        // Ekran ilk açıldığında kalıcı ara durak verisini belleğe geri alır.
        loadCompletedIntermediateStops()
    }

    fun onAction(action: MapAction) {
        when (action) {
            MapAction.EnsureDefaultSheet -> {
                if (currentSheet.value == Enums.SheetType.NONE && !isRoutingStarted.value) {
                    updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                }
            }
        }
    }

    fun requestMeasureStart(mode: Enums.MeasureMode) {
        pendingMeasureMode.value = mode
    }

    fun activateMeasure(mode: Enums.MeasureMode) {
        runtimeCoordinator.activateMeasure(this, mode)
    }

    fun deactivateMeasure(resetSheet: Boolean = true) {
        runtimeCoordinator.deactivateMeasure(this, resetSheet)
    }

    fun undoMeasureLastPoint() {
        runtimeCoordinator.undoMeasureLastPoint(this)
    }

    fun updateRoutingState(isRouting: Boolean) {
        this.isRouting.value = isRouting
        applyTrafficStyleRoutingState()
    }

    fun resetNavigationManifestData() {
        navigationGuidancePending.value = false
        gatewayGuidance.value = null;
        // Navigasyon bittiğinde veya iptal edildiğinde manifest/routing özetini tek seferde temizler.
        dynamicManifestDistance.value = ""
        dynamicManifestCommand.value = ""
        dynamicManifestText.value = ""
        intermediateStopsStatusText.value = ""
        manifestLastCommandSignature.value = null
        manifestFallbackActive.value = false
        staticManifestCurrentIndex.value = null
        totalDistance.value = ""
        totalTime.value = ""
        arrivalTime.value = ""
        tollRoadPopupInfos.clear()
        totalFuelConsumption.value = ""
        fuelTypeStr.value = ""
        initialDistanceInMeters.value = 0
        runtime.navigationResult = null
    }

    fun updateIsRoutingStartedState(isRoutingStarted: Boolean) {
        this.isRoutingStarted.value = isRoutingStarted
        val styleValue = isRoutingStarted.toString()
        runtime.vectorTileDecoder?.setStyleParameter("isRouting", styleValue)
        runtime.vectorTileDecoderAA?.setStyleParameter("isRouting", styleValue)
        applyTrafficStyleRoutingState()
        if (isRoutingStarted) {
            // Rotalama başladığında ölçüm araçlarını (gerekmiyorsa sheet değiştirilmeden) kapatır.
            deactivateMeasure(resetSheet = false)
        } else {
            resetNavigationManifestData()
            closeIncidentReportSheet(resetSelection = true)
        }
    }

    private fun applyTrafficStyleRoutingState() {
        runtimeCoordinator.applyTrafficStyleRouteState(
            isRouting = isRouting.value,
            isRoutingStarted = isRoutingStarted.value
        )
    }

    fun refreshTrafficStyleRouteState() {
        applyTrafficStyleRoutingState()
    }

    fun updateSimulationRunning(isRunning: Boolean) {
        isSimulationRunning.value = isRunning
    }

    fun updateOfflineDownloadRunning(isRunning: Boolean) {
        offlineDelegate.updateDownloadRunning(offlineState, isRunning)
    }

    fun updateOfflineDownloadProgress(progress: Int?) {
        offlineDelegate.updateDownloadProgress(offlineState, progress)
    }

    fun updateOfflineDownloadBytes(downloaded: Long?, total: Long?) {
        offlineDelegate.updateDownloadBytes(offlineState, downloaded, total)
    }

    fun updateOfflineDownloadPromptVisible(visible: Boolean) {
        offlineDelegate.updateDownloadPromptVisible(offlineState, visible)
    }

    fun requestOfflineDownloadConfirmation(mandatory: Boolean = false) {
        offlineDelegate.requestDownloadConfirmation(
            state = offlineState,
            hasOfflineData = BaseSettings.offlineDataFile(appContext).exists(),
            mandatory = mandatory
        )
    }

    fun showOfflineUpdatePrompt(currentVersion: String?, remoteVersion: String) {
        offlineDelegate.showUpdatePrompt(offlineState, currentVersion, remoteVersion)
    }

    fun consumeOfflineForceDownloadFlag(): Boolean {
        return offlineDelegate.consumeForceDownloadFlag(offlineState)
    }

    fun updateOfflineModeActive(isActive: Boolean) {
        offlineDelegate.updateOfflineMode(offlineState, isActive)
    }

    fun openIncidentReportSheet() {
        incidentDelegate.openSheet(incidentReportState)
    }

    fun selectIncidentReportType(type: IncidentType) {
        if (incidentReportSending.value) return
        incidentDelegate.selectType(incidentReportState, type)
        submitIncidentReport()
    }

    fun closeIncidentReportSheet(resetSelection: Boolean = false) {
        incidentDelegate.closeSheet(incidentReportState, resetSelection)
    }

    fun submitIncidentReport() {
        // Seçim ekranı kapanırken seçim sıfırlanabilir; tipi coroutine başlamadan al.
        val type = incidentReportSelectedType.value ?: return
        viewModelScope.launch {
            incidentDelegate.submit(incidentReportState, type)
        }
    }

    fun updateIntermediateStopsStatusItems(items: List<IntermediateStopStatusItem>) {
        intermediateStopsStatusItems.clear()
        intermediateStopsStatusItems.addAll(items)
    }

    fun updateStaticManifestCurrentIndex(index: Int?) {
        if (index == null) {
            staticManifestCurrentIndex.value = null
            return
        }

        val maxIndex = runtime.navigationResult?.instructions?.let { instructions ->
            instructions.size().toInt() - 1
        } ?: -1

        staticManifestCurrentIndex.value =
            if (maxIndex < 0) null else index.coerceIn(0, maxIndex)
    }

    fun setInitialDistanceIfNeeded(currentDistanceText: String, reCalculate: Boolean) {
        if (initialDistanceInMeters.value == 0 || reCalculate) {
            val parsedDistanceMeters = parseDistanceToMeters(currentDistanceText)
            if (parsedDistanceMeters > 0) {
                initialDistanceInMeters.value = parsedDistanceMeters
            }
        }
    }

    fun resetInitialDistance() {
        initialDistanceInMeters.value = 0
    }

    fun updateCarMode(enabled: Boolean) {
        if (isCarMode.value != enabled) isCarMode.value = enabled
    }

    init {
        // Compose MutableState alanlarını daha dar UI state objelerine çevirir.
        // Böylece ekranlar tüm VM'i değil, ihtiyaç duyduğu dilimi gözlemler.
        viewModelScope.launch {
            snapshotFlow { buildUiStateSnapshot() }
                .collect { _uiState.value = it }
        }
        viewModelScope.launch {
            snapshotFlow { buildSearchUiStateSnapshot() }
                .collect { _searchUiState.value = it }
        }
        viewModelScope.launch {
            snapshotFlow { buildRouteUiStateSnapshot() }
                .collect { _routeUiState.value = it }
        }
        viewModelScope.launch {
            snapshotFlow { buildOfflineUiStateSnapshot() }
                .collect { _offlineUiState.value = it }
        }
        viewModelScope.launch {
            snapshotFlow { buildIncidentUiStateSnapshot() }
                .collect { _incidentUiState.value = it }
        }
        viewModelScope.launch {
            snapshotFlow { buildMeasurementUiStateSnapshot() }
                .collect { _measurementUiState.value = it }
        }
        // Telefon ve AA aynı ViewModel'i paylaşır; kalıcı ev/iş markerları tek yerden yenilenir.
        viewModelScope.launch {
            SharedPreferencesManager.savedPlaceChanges.collect {
                refreshSavedPlaceMarkers(this@MapViewModel)
            }
        }
        // Düzenleme modu ve navigasyon durumu değiştikçe kalıcı marker gizlenir ve geri gelir.
        viewModelScope.launch {
            snapshotFlow {
                Triple(
                    isSelectingFavoriteLocation.value,
                    favoriteClickedButtonState.value,
                    isRoutingStarted.value
                )
            }.collect { refreshSavedPlaceMarkers(this@MapViewModel) }
        }
    }

    private fun buildUiStateSnapshot(): MapUiState {
        return MapUiState(
            currentSheet = currentSheet.value,
            isRouting = isRouting.value,
            isRoutingStarted = isRoutingStarted.value,
            isLoading = isLoading.value,
            isLoadingPoi = isLoadingPoi.value,
            isInPipMode = isInPipMode.value,
            activeMeasureMode = activeMeasureMode.value,
            pendingMeasureMode = pendingMeasureMode.value,
            measureResultText = measureResultText.value,
            incidentReportSheetVisible = incidentReportSheetVisible.value,
            incidentReportConfirmationVisible = incidentReportConfirmationVisible.value,
            incidentReportSending = incidentReportSending.value,
            selectedIncidentType = incidentReportSelectedType.value
        )
    }

    private fun buildSearchUiStateSnapshot(): SearchUiState {
        return buildSearchUiStateSnapshot(this)
    }

    private fun buildRouteUiStateSnapshot(): RouteUiState {
        return buildRouteUiStateSnapshot(this)
    }

    private fun buildOfflineUiStateSnapshot(): OfflineUiState {
        return buildOfflineUiStateSnapshot(this)
    }

    private fun buildIncidentUiStateSnapshot(): IncidentUiState {
        return buildIncidentUiStateSnapshot(this)
    }

    private fun buildMeasurementUiStateSnapshot(): MeasurementUiState {
        return buildMeasurementUiStateSnapshot(this)
    }
}
