package com.basarsoft.connectedyolbil.model.dto

import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication

// Ag ve servis katmaninda kullanilan DTO model tanimlarini icerir.


object DTOAddressInfoConverter {

    fun fromRawData(rawData: List<List<Any>>): List<DTOAddressInfo> {
        val addressInfoList = mutableListOf<DTOAddressInfo>()

        for (item in rawData) {
            val info = DTOAddressInfo().apply {
                adres = item[0] as String
                tip = item[1] as String
                poiadi = item[2] as String
                csb = item[3] as String
                mahalle = item[4] as String
                ilce = item[5] as String
                il = item[6] as String
                boylam = item[7] as Double
                enlem = item[8] as Double
                il_id = (item[9] as Double).toInt()
                ilce_id = (item[10] as Double).toInt()
                mah_id = (item[11] as Double).toInt()
                cs_id = (item[12] as Double).toInt()
                uavt = (item[13] as Double).toInt()
                mesafe = (item[14] as Double).toInt()
                poiid = (item[15] as Double).toInt()
                csb_eskiadi = item[16] as String
                buildingID = (item[17] as Double).toInt()
                buildingNO = item[18] as String
            }
            addressInfoList.add(info)
        }

        // Tip öncelik sıralaması (küçük değer daha önce gelir)
        val tipPriorityMap = mapOf(
            "Province" to 0,
            "District" to 1,
            "P" to 2,
            "Y" to 3,
            "Neighbor" to 4,
            "Town" to 5

        )



        return addressInfoList.sortedWith(
            compareBy<DTOAddressInfo> { tipPriorityMap[it.tip] ?: Int.MAX_VALUE }
                .thenBy { it.mesafe }
        )
    }

}
fun DTOAddressInfo.isSearchCollection(): Boolean =
    searchSource.equals("category", true) || searchSource.equals("brand", true) ||
        searchResultType.equals("category", true) || searchResultType.equals("brand", true)

fun DTOAddressInfo.hasValidCoordinates(): Boolean {
    if (isSearchCollection() || searchHasCoordinates == false) return false
    if (searchHasCoordinates == true) return enlem.isFinite() && boylam.isFinite() &&
        enlem in -90.0..90.0 && boylam in -180.0..180.0
    if (searchSource == "coordinate") {
        return enlem.isFinite() && boylam.isFinite() &&
            enlem in -90.0..90.0 && boylam in -180.0..180.0
    }
    return enlem != 0.0 && boylam != 0.0
}


fun DTOAddressInfo.displayTitle(fallbackAddressLabel: String = MyApplication.instance.getString(R.string.txt_address)): String {
    if (!poiadi.isNullOrBlank()) return poiadi!!.trim()
    if (!adres.isNullOrBlank()) return adres!!.trim()

    val combined = listOf(mahalle, csb)
        .map { it.orEmpty().trim() }
        .filter { it.isNotEmpty() }
        .joinToString(" ")

    return combined.ifBlank { fallbackAddressLabel }
}

fun DTOAddressInfo.displaySubtitle(noLocationLabel: String = MyApplication.instance.getString(R.string.txt_no_location)): String {
    val parts = mutableListOf<String>()

    mahalle?.trim().takeUnless { it.isNullOrEmpty() }?.let { parts.add(it) }

    var street = csb.orEmpty().trim()
    val buildingNo = buildingNO.orEmpty().trim()
    if (buildingNo.isNotEmpty()) {
        street = if (street.isNotEmpty()) "$street No: $buildingNo" else "No: $buildingNo"
    }
    if (street.isNotEmpty()) parts.add(street)

    ilce?.trim().takeUnless { it.isNullOrEmpty() }?.let { parts.add(it) }
    il?.trim().takeUnless { it.isNullOrEmpty() }?.let { parts.add(it) }

    var subtitle = parts.joinToString(", ")

    if (!hasValidCoordinates()) {
        subtitle = if (subtitle.isNotBlank()) "$subtitle • $noLocationLabel" else noLocationLabel
    }

    return subtitle.ifBlank { " " }
}

fun DTOAddressInfo.searchTypeLabel(): String {
    return when (searchResultType?.lowercase()) {
        "province" -> MyApplication.instance.getString(R.string.txt_province)
        "district" -> MyApplication.instance.getString(R.string.txt_district)
        "suburb", "neighbourhood", "neighbor" -> MyApplication.instance.getString(R.string.txt_neighbourhood)
        "street" -> MyApplication.instance.getString(R.string.txt_street)
        "buildingnumber" -> MyApplication.instance.getString(R.string.txt_building_number)
        "poi" -> "POI"
        "brand" -> MyApplication.instance.getString(R.string.txt_brand)
        "category" -> MyApplication.instance.getString(R.string.txt_category)
        else -> tip.orEmpty()
    }
}

fun DTOAddressInfo.searchSourceLabel(): String? {
    return when {
        searchIsUserData -> MyApplication.instance.getString(R.string.txt_history)
        searchSource.equals("category", ignoreCase = true) -> MyApplication.instance.getString(R.string.txt_category)
        searchSource.equals("brand", ignoreCase = true) -> MyApplication.instance.getString(R.string.txt_brand)
        searchSource.equals("address", ignoreCase = true) && searchResultType.equals("poi", ignoreCase = true) -> "POI"
        searchSource.equals("address", ignoreCase = true) -> MyApplication.instance.getString(R.string.txt_address)
        else -> null
    }
}
