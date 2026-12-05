package com.basarsoft.connectedyolbil.model

data class TollRoadPopupInfo(
    val pointType: PointType,
    val entry: String?,
    val exit: String?,
    val price: Double,
    val popupLat: Double,
    val popupLng: Double,
    val entryLat: Double?,
    val entryLng: Double?,
    val exitLat: Double?,
    val exitLng: Double?
) {
    enum class PointType {
        ENTRY,
        EXIT
    }

    fun popupLongitude(): Double = popupLng

    fun popupLatitude(): Double = popupLat
}
