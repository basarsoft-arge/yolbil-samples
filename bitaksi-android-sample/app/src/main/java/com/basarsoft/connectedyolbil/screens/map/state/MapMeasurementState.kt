package com.basarsoft.connectedyolbil.screens.map.state

// Ekranlara ait ozellestirilmis state nesnelerini ve state gecis yardimcilarini icerir.

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.basarsoft.connectedyolbil.constants.Enums

class MapMeasurementState {
    val pendingMode: MutableState<Enums.MeasureMode> = mutableStateOf(Enums.MeasureMode.NONE)
    val activeMode: MutableState<Enums.MeasureMode> = mutableStateOf(Enums.MeasureMode.NONE)
    val resultText: MutableState<String> = mutableStateOf("")

    fun clear() {
        pendingMode.value = Enums.MeasureMode.NONE
        activeMode.value = Enums.MeasureMode.NONE
        resultText.value = ""
    }
}
