package com.basarsoft.connectedyolbil.screens.map.viewmodel

// Holder arayüzlerindeki compose state alanlarını immutable UI state nesnelerine dönüştürür.
// Böylece Compose tarafı doğrudan mutable alanlara bağlanmak zorunda kalmaz.
internal fun buildSearchUiStateSnapshot(state: SearchUiStateHolder): SearchUiState {
    return SearchUiState(
        searchTextOrigin = state.searchTextOrigin.value,
        searchTextDestination = state.searchTextDestination.value,
        currentSheet = state.currentSheet.value,
        isListVisible = state.isListVisible.value,
        isLoadingPoi = state.isLoadingPoi.value
    )
}

internal fun buildRouteUiStateSnapshot(state: RouteUiStateHolder): RouteUiState {
    return RouteUiState(
        isRouting = state.isRouting.value,
        isRoutingStarted = state.isRoutingStarted.value,
        totalTime = state.totalTime.value,
        totalDistance = state.totalDistance.value,
        arrivalTime = state.arrivalTime.value,
        totalFuelConsumption = state.totalFuelConsumption.value,
        fuelType = state.fuelTypeStr.value,
        nextCommandIcon = state.nextCommandIcon.value
    )
}

internal fun buildOfflineUiStateSnapshot(state: OfflineUiStateHolder): OfflineUiState {
    return OfflineUiState(
        isOfflineModeActive = state.isOfflineModeActive.value,
        isDownloadRunning = state.isOfflineDownloadRunning.value,
        downloadProgress = state.offlineDownloadProgress.value,
        downloadedBytes = state.offlineDownloadBytes.value,
        totalBytes = state.offlineDownloadTotalBytes.value,
        isPromptVisible = state.isOfflineDownloadPromptVisible.value,
        isPromptMandatory = state.isOfflineDownloadMandatory.value,
        promptType = state.offlineDownloadPromptType.value,
        installedVersion = state.offlineInstalledVersion.value,
        availableVersion = state.offlineAvailableVersion.value
    )
}

internal fun buildIncidentUiStateSnapshot(state: IncidentUiStateHolder): IncidentUiState {
    return IncidentUiState(
        isSelectionVisible = state.incidentReportSheetVisible.value,
        isConfirmationVisible = state.incidentReportConfirmationVisible.value,
        isSending = state.incidentReportSending.value,
        selectedType = state.incidentReportSelectedType.value,
        lastSubmittedType = state.incidentReportLastSubmittedType.value,
        submissionCounter = state.incidentReportSubmissionCounter.value,
        errorCounter = state.incidentReportErrorCounter.value
    )
}

internal fun buildMeasurementUiStateSnapshot(state: MeasurementUiStateHolder): MeasurementUiState {
    return MeasurementUiState(
        activeMode = state.activeMeasureMode.value,
        pendingMode = state.pendingMeasureMode.value,
        resultText = state.measureResultText.value
    )
}
