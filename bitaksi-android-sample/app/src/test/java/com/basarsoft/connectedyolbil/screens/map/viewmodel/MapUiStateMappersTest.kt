package com.basarsoft.connectedyolbil.screens.map.viewmodel

// Bu test dosyasi ilgili sinifin temel davranislarini korumak icin yazilmistir.

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.unit.dp
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.model.TollRoadPopupInfo
import com.basarsoft.connectedyolbil.screens.map.state.MapIncidentReportState
import com.basarsoft.connectedyolbil.screens.map.state.MapMeasurementState
import com.basarsoft.connectedyolbil.screens.map.state.MapOfflineState
import org.junit.Assert.assertEquals
import org.junit.Test

// Compose holder -> immutable UI state dönüşümünün alan kaybetmeden yapıldığını doğrular.
class MapUiStateMappersTest {

    @Test
    fun `buildSearchUiStateSnapshot maps current search values`() {
        val holder = object : SearchUiStateHolder {
            override val searchTextOrigin = mutableStateOf("Ankara")
            override val searchTextDestination = mutableStateOf("Istanbul")
            override val addressInfoArrayList = mutableStateListOf<com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo>()
            override val isListVisible = mutableStateOf(true)
            override val isLoadingPoi = mutableStateOf(false)
            override val currentSheet = mutableStateOf(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
            override val suppressAutoSearchSheet = mutableStateOf(false)
            override val pendingAddress = mutableStateOf<com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo?>(null)
            override val pendingAddressType = mutableStateOf<String?>(null)
            override val pendingIntermediateIndex = mutableStateOf<Int?>(null)
            override val shouldAutoFocusSearchBar = mutableStateOf(false)
            override val selectSearchBarText = mutableStateOf(false)
            override val cachedSearchBarText = mutableStateOf<String?>(null)
            override val returnSheetAfterSearch = mutableStateOf<Enums.SheetType?>(null)
            override val selectedPoiCategoryId = mutableStateOf<String?>(null)
        }

        val uiState = buildSearchUiStateSnapshot(holder)

        assertEquals("Ankara", uiState.searchTextOrigin)
        assertEquals("Istanbul", uiState.searchTextDestination)
        assertEquals(Enums.SheetType.SHEET_SELECT_SEARCHBAR, uiState.currentSheet)
        assertEquals(true, uiState.isListVisible)
    }

    @Test
    fun `buildRouteUiStateSnapshot maps route summary fields`() {
        val holder = object : RouteUiStateHolder {
            override val isRouting = mutableStateOf(true)
            override val isRoutingStarted = mutableStateOf(true)
            override val isRoutePoi = mutableStateOf(false)
            override val isRouteDisplayed = mutableStateOf(true)
            override val totalTime = mutableStateOf("15 dk")
            override val totalDistance = mutableStateOf("12 km")
            override val arrivalTime = mutableStateOf("10:30")
            override val totalFuelConsumption = mutableStateOf("1.2 L")
            override val fuelTypeStr = mutableStateOf("Dizel")
            override val tollRoadPopupInfos: SnapshotStateList<TollRoadPopupInfo>
                get() = TODO("Not yet implemented")
            override val initialDistanceInMeters = mutableStateOf(12000)
            override val dynamicManifestDistance = mutableStateOf("")
            override val dynamicManifestCommand = mutableStateOf("")
            override val dynamicManifestText = mutableStateOf("")
            override val intermediateStopsStatusText = mutableStateOf("")
            override val intermediateStopsStatusItems = mutableStateListOf<IntermediateStopStatusItem>()
            override val intermediateStopsDeveloperPayload = mutableStateOf("")
            override val manifestLastCommandSignature = mutableStateOf<String?>(null)
            override val manifestFallbackActive = mutableStateOf(false)
            override val staticManifestCurrentIndex = mutableStateOf<Int?>(null)
            override val isRouteCreateMode = mutableStateOf(false)
            override val routeCreatePoints = mutableStateListOf<com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo>()
            override val isTspCalculating = mutableStateOf(false)
            override val tspOptimizationDistance = mutableStateOf<Double?>(null)
            override val tspOptimizationDuration = mutableStateOf<Double?>(null)
            override val nextCommandIcon = mutableStateOf<Int?>(123)
            override val hasPoisOnMap = mutableStateOf(false)
            override val startAddress = mutableStateOf<com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo?>(null)
            override val endAddress = mutableStateOf<com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo?>(null)
            override var startAdressType: com.basarsoft.connectedyolbil.model.AppCoordinate? = null
            override var endAdressType: com.basarsoft.connectedyolbil.model.AppCoordinate? = null
            override val intermediateStopPositions = mutableStateListOf<com.basarsoft.connectedyolbil.model.AppCoordinate>()
            override val snappedIntermediateStopPositions = mutableStateListOf<com.basarsoft.connectedyolbil.model.AppCoordinate>()
            override val completedIntermediateStops = mutableStateListOf<com.basarsoft.connectedyolbil.model.AppCoordinate>()
            override val intermediateStopTexts = mutableStateListOf<androidx.compose.runtime.MutableState<String>>()
            override val intermediateStopTitles = mutableStateListOf<String>()
            override val intermediateStopIndices = mutableStateListOf<Int>()
            override val pendingIntermediateStopIndex = mutableStateOf<Int?>(null)
            override val pendingIntermediateStopAddress = mutableStateOf<com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo?>(null)
            override val pendingDestinationAddress = mutableStateOf<com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo?>(null)
            override val isEditingPinnedDestination = mutableStateOf(false)
            override val shouldDrawRouteOnSheetOpen = mutableStateOf(false)
            override val isRouteOverview = mutableStateOf(false)
            override val progressEpoch = mutableStateOf(0)
            override var startPoi: com.basarsoft.connectedyolbil.model.AppCoordinate? = null
            override var endPoi: com.basarsoft.connectedyolbil.model.AppCoordinate? = null
        }

        val uiState = buildRouteUiStateSnapshot(holder)

        assertEquals(true, uiState.isRouting)
        assertEquals("15 dk", uiState.totalTime)
        assertEquals("12 km", uiState.totalDistance)
        assertEquals(123, uiState.nextCommandIcon)
    }

    @Test
    fun `buildOfflineUiStateSnapshot maps offline prompt and progress`() {
        val offlineState = MapOfflineState()
        val holder = object : OfflineUiStateHolder {
            override val offlineState = offlineState
            override val isOfflineDownloadRunning = mutableStateOf(true)
            override val offlineDownloadProgress = mutableStateOf<Int?>(60)
            override val offlineDownloadBytes = mutableStateOf<Long?>(100L)
            override val offlineDownloadTotalBytes = mutableStateOf<Long?>(200L)
            override val isOfflineDownloadPromptVisible = mutableStateOf(true)
            override val isOfflineDownloadMandatory = mutableStateOf(true)
            override val offlineDownloadPromptType = mutableStateOf(Enums.OfflineDownloadPromptType.UPDATE)
            override val offlineInstalledVersion = mutableStateOf<String?>("1.0.0")
            override val offlineAvailableVersion = mutableStateOf<String?>("1.1.0")
            override val isOfflineModeActive = mutableStateOf(true)
        }

        val uiState = buildOfflineUiStateSnapshot(holder)

        assertEquals(true, uiState.isOfflineModeActive)
        assertEquals(true, uiState.isDownloadRunning)
        assertEquals(60, uiState.downloadProgress)
        assertEquals(Enums.OfflineDownloadPromptType.UPDATE, uiState.promptType)
    }

    @Test
    fun `buildIncidentUiStateSnapshot maps incident counters`() {
        val incidentState = MapIncidentReportState()
        val holder = object : IncidentUiStateHolder {
            override val incidentReportState = incidentState
            override val incidentReportSheetVisible = mutableStateOf(true)
            override val incidentReportConfirmationVisible = mutableStateOf(false)
            override val incidentReportSelectedType = mutableStateOf<IncidentType?>(IncidentType.LANE_CLOSED)
            override val incidentReportSending = mutableStateOf(true)
            override val incidentReportLastSubmittedType = mutableStateOf<IncidentType?>(IncidentType.ACCIDENT)
            override val incidentReportSubmissionCounter = mutableStateOf(2)
            override val incidentReportLastError = mutableStateOf<MapIncidentReportState.IncidentReportError?>(null)
            override val incidentReportErrorCounter = mutableStateOf(1)
        }

        val uiState = buildIncidentUiStateSnapshot(holder)

        assertEquals(true, uiState.isSelectionVisible)
        assertEquals(true, uiState.isSending)
        assertEquals(2, uiState.submissionCounter)
        assertEquals(1, uiState.errorCounter)
    }

    @Test
    fun `buildMeasurementUiStateSnapshot maps measurement modes`() {
        val holder = object : MeasurementUiStateHolder {
            override val measurementState = MapMeasurementState()
            override val isCarMode = mutableStateOf(false)
            override val favoriteAddress = mutableStateOf<com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo?>(null)
            override val destinationPopupText = mutableStateOf<String?>(null)
            override val favoriteLocationText = mutableStateOf("")
            override val favoriteClickedButtonState = mutableStateOf(0)
            override val selectedPoiName = mutableStateOf("")
            override val favoriteAlternativeState = mutableStateOf(0)
            override val isLoading = mutableStateOf(false)
            override val isLoadingPoi = mutableStateOf(false)
            override val isMapViewInitialized = mutableStateOf(false)
            override val pendingMeasureMode = mutableStateOf(Enums.MeasureMode.AREA)
            override val activeMeasureMode = mutableStateOf(Enums.MeasureMode.DISTANCE)
            override val measureResultText = mutableStateOf("250 m")
            override val isFromToFlowActive = mutableStateOf(false)
            override val isMultiSelectionMode = mutableStateOf(false)
            override val pendingMultiSelectionPoints = mutableStateListOf<com.basarsoft.connectedyolbil.model.AppCoordinate>()
            override val isSelectingFavoriteLocation = mutableStateOf(false)
            override val isOnlyMapVisible = mutableStateOf(false)
            override val buttonOffsetY = mutableStateOf(0.dp)
            override val selectedCategoryLabel = mutableStateOf<String?>(null)
            override val selectedCategoryColor = mutableStateOf(androidx.compose.ui.graphics.Color.Red)
            override val isCheckInternet = mutableStateOf(true)
            override val clusterIconResId = mutableStateOf(0)
            override val changeArNavigation = mutableStateOf(false)
            override val isInPipMode = mutableStateOf(false)
            override val isSimulationRunning = mutableStateOf(false)
            override val isDeviceOrientationFocused = mutableStateOf(false)
            override val sheetHeight = mutableStateOf(0.dp)
        }

        val uiState = buildMeasurementUiStateSnapshot(holder)

        assertEquals(Enums.MeasureMode.DISTANCE, uiState.activeMode)
        assertEquals(Enums.MeasureMode.AREA, uiState.pendingMode)
        assertEquals("250 m", uiState.resultText)
    }
}
