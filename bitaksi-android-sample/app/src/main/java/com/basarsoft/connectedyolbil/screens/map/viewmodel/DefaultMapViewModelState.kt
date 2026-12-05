package com.basarsoft.connectedyolbil.screens.map.viewmodel

// MapViewModel için compose tabanlı gerçek state deposunu sağlayan implementasyondur.

import android.util.Log
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.AppCoordinate
import com.basarsoft.connectedyolbil.model.TollRoadPopupInfo
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.screens.map.contracts.SearchSheetRequest
import com.basarsoft.connectedyolbil.screens.map.state.MapIncidentReportState
import com.basarsoft.connectedyolbil.screens.map.state.MapMeasurementState
import com.basarsoft.connectedyolbil.screens.map.state.MapOfflineState
import com.basarsoft.yolbil.navigationui.modal.Poi

// MapViewModel'in gerçek state deposudur.
// Compose MutableState alanlarının tamamı burada tutulur, ViewModel ise bu store'u delege eder.
class DefaultMapViewModelState(
    private val preferences: SharedPreferencesManager,
    override val measurementState: MapMeasurementState = MapMeasurementState(),
    override val offlineState: MapOfflineState = MapOfflineState(),
    override val incidentReportState: MapIncidentReportState = MapIncidentReportState()
) : MapViewModelState {
    override val searchTextOrigin = mutableStateOf("")
    override val searchTextDestination = mutableStateOf("")
    override val isRouting = mutableStateOf(false)
    override val isRoutingStarted = mutableStateOf(false)
    override val isRoutePoi = mutableStateOf(false)
    override val isRouteDisplayed = mutableStateOf(false)
    override val totalTime = mutableStateOf("")
    override val totalDistance = mutableStateOf("")
    override val arrivalTime = mutableStateOf("")
    override val totalFuelConsumption = mutableStateOf("")
    override val fuelTypeStr = mutableStateOf("")
    override val tollRoadPopupInfos = mutableStateListOf<TollRoadPopupInfo>()
    override val initialDistanceInMeters = mutableStateOf(0)
    override val dynamicManifestDistance = mutableStateOf("")
    override val dynamicManifestCommand = mutableStateOf("")
    override val dynamicManifestText = mutableStateOf("")
    override val intermediateStopsStatusText = mutableStateOf("")
    override val intermediateStopsStatusItems = mutableStateListOf<IntermediateStopStatusItem>()
    override val intermediateStopsDeveloperPayload = mutableStateOf("")
    override val manifestLastCommandSignature = mutableStateOf<String?>(null)
    override val manifestFallbackActive = mutableStateOf(false)
    override val staticManifestCurrentIndex = mutableStateOf<Int?>(null)
    override val isCarMode = mutableStateOf(false)
    override val startAddress = mutableStateOf<DTOAddressInfo?>(null)
    override val endAddress = mutableStateOf<DTOAddressInfo?>(null)
    override val pendingAddress = mutableStateOf<DTOAddressInfo?>(null)
    override val pendingAddressType = mutableStateOf<String?>(null)
    override val pendingIntermediateIndex = mutableStateOf<Int?>(null)
    override val favoriteAddress = mutableStateOf<DTOAddressInfo?>(null)
    override val selectedLocation = mutableStateOf<com.basarsoft.connectedyolbil.model.LocationSelection?>(null)
    override val isRouteSearchVisible = mutableStateOf(false)
    override val routePoiResults = mutableStateListOf<Poi>()
    override val pendingRouteStop = mutableStateOf<PendingRouteStop?>(null)
    override val destinationPopupText = mutableStateOf<String?>(null)
    override val favoriteLocationText = mutableStateOf("")
    override val favoriteClickedButtonState = mutableIntStateOf(0)
    override val addressInfoArrayList = mutableStateListOf<DTOAddressInfo>()
    override val selectedPoiName = mutableStateOf("")
    override val favoriteAlternativeState = mutableIntStateOf(0)
    override val nextCommandIcon = mutableStateOf<Int?>(null)
    override val isListVisible = mutableStateOf(false)
    override val isLoading = mutableStateOf(false)
    override val isLoadingPoi = mutableStateOf(false)
    override val isOfflineDownloadRunning = offlineState.isDownloadRunning
    override val offlineDownloadProgress = offlineState.downloadProgress
    override val offlineDownloadBytes = offlineState.downloadBytes
    override val offlineDownloadTotalBytes = offlineState.downloadTotalBytes
    override val hasPoisOnMap = mutableStateOf(false)
    override val isMapViewInitialized = mutableStateOf(false)
    override val currentSheet = mutableStateOf(Enums.SheetType.NONE)
    override val suppressAutoSearchSheet = mutableStateOf(false)
    override val pendingMeasureMode = measurementState.pendingMode
    override val activeMeasureMode = measurementState.activeMode
    override val measureResultText = measurementState.resultText
    override val isFromToFlowActive = mutableStateOf(false)
    override val isRouteCreateMode = mutableStateOf(false)
    override val isMultiSelectionMode = mutableStateOf(false)
    override val pendingMultiSelectionPoints = mutableStateListOf<AppCoordinate>()
    override val routeCreatePoints = mutableStateListOf<DTOAddressInfo>()
    override val isTspCalculating = mutableStateOf(false)
    override val tspOptimizationDistance = mutableStateOf<Double?>(null)
    override val tspOptimizationDuration = mutableStateOf<Double?>(null)
    override val isSelectingFavoriteLocation = mutableStateOf(false)
    override val isOnlyMapVisible = mutableStateOf(false)
    override val buttonOffsetY = mutableStateOf(0.dp)
    override val selectedCategoryLabel = mutableStateOf<String?>(null)
    override val selectedCategoryColor = mutableStateOf(Color.Red)
    override val isCheckInternet = mutableStateOf(true)
    override var startAdressType: AppCoordinate? = null
    override var endAdressType: AppCoordinate? = null
    override val intermediateStopPositions = mutableStateListOf<AppCoordinate>()
    override val snappedIntermediateStopPositions = mutableStateListOf<AppCoordinate>()
    override val completedIntermediateStops = mutableStateListOf<AppCoordinate>()
    override val intermediateStopTexts = mutableStateListOf<MutableState<String>>()
    override val intermediateStopTitles = mutableStateListOf<String>()
    override val intermediateStopIndices = mutableStateListOf<Int>()
    override val pendingIntermediateStopIndex = mutableStateOf<Int?>(null)
    override val pendingIntermediateStopAddress = mutableStateOf<DTOAddressInfo?>(null)
    override val pendingDestinationAddress = mutableStateOf<DTOAddressInfo?>(null)
    override val isEditingPinnedDestination = mutableStateOf(false)
    override val returnSheetAfterSearch = mutableStateOf<Enums.SheetType?>(null)
    override val shouldAutoFocusSearchBar = mutableStateOf(false)
    override val selectSearchBarText = mutableStateOf(false)
    override val cachedSearchBarText = mutableStateOf<String?>(null)
    override val shouldDrawRouteOnSheetOpen = mutableStateOf(false)
    override val clusterIconResId = mutableStateOf(R.drawable.ic_poi)
    override val changeArNavigation = mutableStateOf(false)
    override val isInPipMode = mutableStateOf(false)
    override val isSimulationRunning = mutableStateOf(false)
    override val isDeviceOrientationFocused = mutableStateOf(false)
    override val sheetHeight = mutableStateOf(200.dp)
    override val isOfflineDownloadPromptVisible = offlineState.isPromptVisible
    override val isOfflineDownloadMandatory = offlineState.isPromptMandatory
    override val offlineDownloadPromptType = offlineState.promptType
    override val offlineInstalledVersion = offlineState.installedVersion
    override val offlineAvailableVersion = offlineState.availableVersion
    override val isRouteOverview = mutableStateOf(false)
    override val selectedPoiCategoryId = mutableStateOf<String?>(null)
    override val progressEpoch = mutableStateOf(0)
    override var startPoi: AppCoordinate? = null
    override var endPoi: AppCoordinate? = null
    override val isOfflineModeActive = offlineState.isOfflineModeActive
    override val incidentReportSheetVisible = incidentReportState.isSheetVisible
    override val incidentReportConfirmationVisible = incidentReportState.isConfirmationVisible
    override val incidentReportSelectedType = incidentReportState.selectedType
    override val incidentReportSending = incidentReportState.isSending
    override val incidentReportLastSubmittedType = incidentReportState.lastSubmittedType
    override val incidentReportSubmissionCounter = incidentReportState.submissionCounter
    override val incidentReportLastError = incidentReportState.lastError
    override val incidentReportErrorCounter = incidentReportState.errorCounter

    override fun addMultiSelectionPoint(pos: AppCoordinate) { pendingMultiSelectionPoints.add(pos) }
    override fun clearMultiSelectionPoints() { pendingMultiSelectionPoints.clear() }
    override fun addRouteCreatePoint(address: DTOAddressInfo) { routeCreatePoints.add(address) }
    override fun removeRouteCreatePoint(index: Int) { if (index in routeCreatePoints.indices) routeCreatePoints.removeAt(index) }
    override fun clearRouteCreatePoints() { routeCreatePoints.clear() }

    override fun clearNavigationPreviewData() {
        // Rota önizleme sheet'i kapatılırken ara durak ve hedefe ait geçici alanlar temizlenir.
        pendingIntermediateStopIndex.value = null
        pendingIntermediateStopAddress.value = null
        pendingDestinationAddress.value = null
        isEditingPinnedDestination.value = false
        pendingAddress.value = null
        pendingAddressType.value = null
        returnSheetAfterSearch.value = null
        shouldAutoFocusSearchBar.value = false
        selectSearchBarText.value = false
        cachedSearchBarText.value = null
        intermediateStopTexts.clear()
        intermediateStopTitles.clear()
        intermediateStopIndices.clear()
        intermediateStopPositions.clear()
        snappedIntermediateStopPositions.clear()
        completedIntermediateStops.clear()
        intermediateStopsStatusText.value = ""
        intermediateStopsStatusItems.clear()
        searchTextDestination.value = ""
        endAdressType = null
        endAddress.value = null
        isRouteDisplayed.value = false
        tollRoadPopupInfos.clear()
    }

    override fun resetFromToFlowState(clearSearchText: Boolean) {
        isFromToFlowActive.value = false
        pendingIntermediateStopIndex.value = null
        pendingIntermediateStopAddress.value = null
        pendingDestinationAddress.value = null
        isEditingPinnedDestination.value = false
        returnSheetAfterSearch.value = null
        shouldAutoFocusSearchBar.value = false
        selectSearchBarText.value = false
        cachedSearchBarText.value = null
        pendingAddress.value = null
        pendingAddressType.value = null
        pendingIntermediateIndex.value = null
        if (clearSearchText) {
            searchTextOrigin.value = ""
            searchTextDestination.value = ""
        }
    }

    override fun saveCompletedIntermediateStops() {
        try {
            val gson = com.google.gson.Gson()
            preferences.saveString(
                "completed_intermediate_stops",
                gson.toJson(completedIntermediateStops.map { "${it.x},${it.y}" })
            )
        } catch (e: Exception) {
            Log.e("MapViewModel", "Tamamlanmış ara durakları kaydetme hatası: ${e.message}")
        }
    }

    override fun loadCompletedIntermediateStops() {
        try {
            val completedStopsJson = preferences.getString("completed_intermediate_stops", "")
            if (!completedStopsJson.isNullOrEmpty()) {
                val gson = com.google.gson.Gson()
                val completedStopsList: List<String> = gson.fromJson(
                    completedStopsJson,
                    object : com.google.gson.reflect.TypeToken<List<String>>() {}.type
                )
                completedIntermediateStops.clear()
                completedStopsList.forEach { coordString ->
                    val coords = coordString.split(",")
                    if (coords.size == 2) {
                        try {
                            completedIntermediateStops.add(AppCoordinate(coords[0].toDouble(), coords[1].toDouble()))
                        } catch (_: NumberFormatException) {
                            Log.w("MapViewModel", "Geçersiz koordinat formatı: $coordString")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("MapViewModel", "Tamamlanmış ara durakları yükleme hatası: ${e.message}")
        }
    }

    override fun updateAddressInfoList(addressInfoList: List<DTOAddressInfo>) { addressInfoArrayList.addAll(addressInfoList) }
    override fun updateSearchTextOrigin(searchTextOrigin: String) { this.searchTextOrigin.value = searchTextOrigin }
    override fun updateSearchTextDestination(searchTextDestination: String) { this.searchTextDestination.value = searchTextDestination }
    override fun updateCurrentSheetState(currentSheet: Enums.SheetType) {
        this.currentSheet.value = currentSheet
        when (currentSheet) {
            Enums.SheetType.SHEET_SELECT_ADDRESS -> isFromToFlowActive.value = true
            Enums.SheetType.NONE -> isFromToFlowActive.value = false
            else -> Unit
        }
    }
    override fun updatePipMode(isInPipMode: Boolean) { this.isInPipMode.value = isInPipMode }
    override fun clearSearchTextOrigin() { searchTextOrigin.value = "" }
    override fun updateIsListVisibleState(isListVisible: Boolean) { this.isListVisible.value = isListVisible }
    override fun updateLoadingState(isLoading: Boolean) { this.isLoading.value = isLoading }
    override fun updateMapViewInitialized(mapViewInitialized: Boolean) { isMapViewInitialized.value = mapViewInitialized }
    override fun updateTotalTime(totalTime: String) { this.totalTime.value = totalTime }
    override fun updateTotalDistance(totalDistance: String) { this.totalDistance.value = totalDistance }
    override fun updateArrivalTime(arrivalTime: String) { this.arrivalTime.value = arrivalTime }
    override fun updateTollRoadPopupInfos(items: List<TollRoadPopupInfo>) {
        tollRoadPopupInfos.clear()
        tollRoadPopupInfos.addAll(items)
    }
    override fun updateStartAddress(startAddress: DTOAddressInfo?) { this.startAddress.value = startAddress }
    override fun updateEndAddress(endAddress: DTOAddressInfo?) { this.endAddress.value = endAddress }
    override fun updateFavoriteLocationText(favoriteLocationText: String) { this.favoriteLocationText.value = favoriteLocationText }
    override fun updateButtonOffsetY(dp: Dp) { buttonOffsetY.value = dp }
    override fun updateFavoriteAddress(favoriteAddress: DTOAddressInfo?) { this.favoriteAddress.value = favoriteAddress }
    override fun updateSelectingFavoriteLocation(isSelecting: Boolean) { isSelectingFavoriteLocation.value = isSelecting }
    override fun updateFavoriteClickedButtonState(buttonState: Int) { favoriteClickedButtonState.value = buttonState }
    override fun updateIsOnlyMapVisible(visible: Boolean) { isOnlyMapVisible.value = visible }
    override fun updateDynamicManifestDistance(dynamicManifestDistance: String) { this.dynamicManifestDistance.value = dynamicManifestDistance }
    override fun updateDynamicManifestCommand(dynamicManifestCommand: String) { this.dynamicManifestCommand.value = dynamicManifestCommand }
    override fun updateDynamicManifestText(dynamicManifestText: String) { this.dynamicManifestText.value = dynamicManifestText }
    override fun updateIntermediateStopsStatusText(text: String) { intermediateStopsStatusText.value = text }
    override fun updateIntermediateStopsDeveloperPayload(payload: String) { intermediateStopsDeveloperPayload.value = payload }
    override fun updateIsRoutePoi(isRoutePoi: Boolean) { this.isRoutePoi.value = isRoutePoi }
    override fun updateLoadingPoiState(isLoading: Boolean) { isLoadingPoi.value = isLoading }
    override fun updateNextCommandIcon(icon: Int?) { nextCommandIcon.value = icon }

    override fun resetSearchSheetState(restoreCachedOrigin: Boolean) {
        pendingIntermediateStopIndex.value = null
        pendingIntermediateStopAddress.value = null
        pendingDestinationAddress.value = null
        isEditingPinnedDestination.value = false
        pendingAddress.value = null
        pendingAddressType.value = null
        returnSheetAfterSearch.value = null
        shouldAutoFocusSearchBar.value = false
        selectSearchBarText.value = false
        if (restoreCachedOrigin) cachedSearchBarText.value?.let { searchTextOrigin.value = it }
        cachedSearchBarText.value = null
    }

    override fun returnFromSearch(sheetType: Enums.SheetType) {
        resetSearchSheetState(restoreCachedOrigin = true)
        updateCurrentSheetState(sheetType)
    }

    override fun prepareIntermediateStopSearch(index: Int, request: SearchSheetRequest) {
        pendingIntermediateStopIndex.value = index
        returnSheetAfterSearch.value = request.returnSheet
        shouldAutoFocusSearchBar.value = true
        selectSearchBarText.value = request.selectText
        cachedSearchBarText.value = searchTextOrigin.value
        searchTextOrigin.value = request.query
        updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
    }

    override fun preparePinnedDestinationSearch(request: SearchSheetRequest) {
        cachedSearchBarText.value = searchTextOrigin.value
        searchTextOrigin.value = request.query
        selectSearchBarText.value = request.selectText
        isEditingPinnedDestination.value = true
        returnSheetAfterSearch.value = request.returnSheet
        shouldAutoFocusSearchBar.value = true
        updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
    }

    override fun applyRouteCreateSelection(address: DTOAddressInfo) {
        addRouteCreatePoint(address)
        clearSearchTextOrigin()
        shouldAutoFocusSearchBar.value = true
        selectSearchBarText.value = true
        updateIsListVisibleState(false)
    }

    override fun consumePinnedDestinationSelection(address: DTOAddressInfo): Enums.SheetType {
        pendingDestinationAddress.value = address
        isEditingPinnedDestination.value = false
        val returnSheet = returnSheetAfterSearch.value ?: Enums.SheetType.NONE
        returnSheetAfterSearch.value = null
        shouldAutoFocusSearchBar.value = false
        selectSearchBarText.value = false
        return returnSheet
    }

    override fun consumeIntermediateStopSelection(address: DTOAddressInfo): Enums.SheetType {
        pendingIntermediateStopAddress.value = address
        val returnSheet = returnSheetAfterSearch.value ?: Enums.SheetType.NONE
        returnSheetAfterSearch.value = null
        shouldAutoFocusSearchBar.value = false
        selectSearchBarText.value = false
        return returnSheet
    }

    override fun openFavoriteSelectionSheet() { updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_FAVORITE) }
}
