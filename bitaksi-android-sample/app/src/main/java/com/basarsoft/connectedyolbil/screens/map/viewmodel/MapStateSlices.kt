package com.basarsoft.connectedyolbil.screens.map.viewmodel

import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.IncidentType

// Büyük MapViewModel state'ini ekranların daha küçük parçalarda gözlemleyebilmesi için dilimlere ayırır.
data class SearchUiState(
    val searchTextOrigin: String = "",
    val searchTextDestination: String = "",
    val currentSheet: Enums.SheetType = Enums.SheetType.NONE,
    val isListVisible: Boolean = false,
    val isLoadingPoi: Boolean = false
)

data class RouteUiState(
    val isRouting: Boolean = false,
    val isRoutingStarted: Boolean = false,
    val totalTime: String = "",
    val totalDistance: String = "",
    val arrivalTime: String = "",
    val totalFuelConsumption: String = "",
    val fuelType: String = "",
    val nextCommandIcon: Int? = null
)

data class OfflineUiState(
    val isOfflineModeActive: Boolean = false,
    val isDownloadRunning: Boolean = false,
    val downloadProgress: Int? = null,
    val downloadedBytes: Long? = null,
    val totalBytes: Long? = null,
    val isPromptVisible: Boolean = false,
    val isPromptMandatory: Boolean = false,
    val promptType: Enums.OfflineDownloadPromptType = Enums.OfflineDownloadPromptType.INITIAL,
    val installedVersion: String? = null,
    val availableVersion: String? = null
)

data class IncidentUiState(
    val isSelectionVisible: Boolean = false,
    val isConfirmationVisible: Boolean = false,
    val isSending: Boolean = false,
    val selectedType: IncidentType? = null,
    val lastSubmittedType: IncidentType? = null,
    val submissionCounter: Int = 0,
    val errorCounter: Int = 0
)

data class MeasurementUiState(
    val activeMode: Enums.MeasureMode = Enums.MeasureMode.NONE,
    val pendingMode: Enums.MeasureMode = Enums.MeasureMode.NONE,
    val resultText: String = ""
)
