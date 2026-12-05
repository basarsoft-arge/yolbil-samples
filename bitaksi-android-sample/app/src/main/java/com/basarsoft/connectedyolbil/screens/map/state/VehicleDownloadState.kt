package com.basarsoft.connectedyolbil.screens.map.state

// Ekranlara ait ozellestirilmis state nesnelerini ve state gecis yardimcilarini icerir.

sealed class VehicleDownloadState {
    data object Idle : VehicleDownloadState()
    data object InProgress : VehicleDownloadState()
    data object Success : VehicleDownloadState()
    data class Error(val message: String?) : VehicleDownloadState()
}
