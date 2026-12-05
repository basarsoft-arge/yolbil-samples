package com.basarsoft.yolbil.navigationui.modal

// Ag ve servis katmaninda kullanilan DTO model tanimlarini icerir.

import com.google.gson.annotations.SerializedName

data class PoiResult(
    @SerializedName("POIResults")
    var poiSearchResults: ArrayList<Poi>? = null
)
