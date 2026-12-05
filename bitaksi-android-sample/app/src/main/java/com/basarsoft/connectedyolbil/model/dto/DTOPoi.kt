package com.basarsoft.yolbil.navigationui.modal

// Ag ve servis katmaninda kullanilan DTO model tanimlarini icerir.

import com.google.gson.annotations.SerializedName

data class Poi(


    @SerializedName("BASAR_ID")
    var basarId: Long = 0,

    @SerializedName("ADI")
    var adi: String? = null,

    @SerializedName("KATEGORI")
    var kategori: String? = null,

    @SerializedName("USTKATEGORI")
    var ustKategori: String? = null,

    @SerializedName("LONGX")
    var lon: Double = 0.0,

    @SerializedName("LATY")
    var lat: Double = 0.0,

    @SerializedName("IL_ID")
    var ilId: Long = 0,

    @SerializedName("ILCE_ID")
    var ilceId: Long = 0,

    @SerializedName("MAH_ID")
    var mahId: Long = 0,

    @SerializedName("IL")
    var il: String? = null,

    @SerializedName("ILCE")
    var ilce: String? = null,

    @SerializedName("MESAFE")
    var mesafe: Double = 0.0,

    @SerializedName("TELEFON")
    var telefon: String? = null,

    @SerializedName("FAX")
    var fax: String? = null,

    @SerializedName("WEB")
    var web: String? = null,

    @SerializedName("EMAIL")
    var email: String? = null,

    @SerializedName("CSBM")
    var csbm: String? = null,

    @SerializedName("CSBM_ID")
    var csbmId: Int? = null,

    @SerializedName("MAHALLE")
    var mahalle: String? = null,

    val photoUrls: List<String> = emptyList()
)
