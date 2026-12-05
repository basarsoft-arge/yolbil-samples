package com.basarsoft.yolbil.navigationui.modal

// Ag ve servis katmaninda kullanilan DTO model tanimlarini icerir.

import com.google.gson.annotations.SerializedName

data class PoiSearchRequest(
    @SerializedName("accId")
    var accId: String? = "",

    @SerializedName("appCode")
    var appCode: String? = "",

    @SerializedName("lonX")
    var lon: Double = 0.0,

    @SerializedName("latY")
    var lat: Double = 0.0,

    @SerializedName("radius")
    var radius: Int? = 0,

    @SerializedName("cityIds")
    var cityIds: List<Int>? = listOf(-1),

    @SerializedName("categoryIds")
    var catId: String? = "",

    @SerializedName("poiAdi")
    var poiAdi: String? = "",

    @SerializedName("parentCategoryIds")
    var parentCategoryIds: String? = "",

    @SerializedName("brandIds")
    var brandIds: List<Int>? = listOf(-1),

    @SerializedName("brandName")
    var brandName: String? = "",

    @SerializedName("neighborhoodCsId")
    var neighborhoodCsId: String? = "",

    @SerializedName("side")
    var side: String? = "",

    @SerializedName("wkt")
    var wkt: String? = ""
)
