package com.basarsoft.connectedyolbil.screens.map.state

// Ekranlara ait ozellestirilmis state nesnelerini ve state gecis yardimcilarini icerir.

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.basarsoft.connectedyolbil.model.IncidentType

class MapIncidentReportState {
    val isSheetVisible: MutableState<Boolean> = mutableStateOf(false)
    val isConfirmationVisible: MutableState<Boolean> = mutableStateOf(false)
    val selectedType: MutableState<IncidentType?> = mutableStateOf(null)
    val isSending: MutableState<Boolean> = mutableStateOf(false)
    val lastSubmittedType: MutableState<IncidentType?> = mutableStateOf(null)
    val submissionCounter: MutableState<Int> = mutableStateOf(0)
    val lastError: MutableState<IncidentReportError?> = mutableStateOf(null)
    val errorCounter: MutableState<Int> = mutableStateOf(0)

    enum class IncidentReportError {
        MISSING_LOCATION,
        ROAD_NOT_MATCHED,
        RATE_LIMITED,
        SERVICE_ERROR
    }

    fun openSheet() {
        selectedType.value = null
        isSheetVisible.value = true
        isConfirmationVisible.value = false
    }

    fun selectType(type: IncidentType) {
        selectedType.value = type
        isSheetVisible.value = false
        isConfirmationVisible.value = false
    }

    fun closeSheet(resetSelection: Boolean = false) {
        isSheetVisible.value = false
        isConfirmationVisible.value = false
        isSending.value = false
        if (resetSelection) {
            selectedType.value = null
        }
    }

    fun handleFailure(error: IncidentReportError) {
        lastError.value = error
        errorCounter.value = errorCounter.value + 1
        isSending.value = false
    }

    fun markSending() {
        isSending.value = true
    }

    fun markSuccess(type: IncidentType) {
        lastSubmittedType.value = type
        submissionCounter.value = submissionCounter.value + 1
        lastError.value = null
        closeSheet(resetSelection = true)
    }
}
