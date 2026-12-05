package com.basarsoft.connectedyolbil.screens.map.poi

// Nobetci eczane aramasini ve sonuc donusturme akisini icerir.
// Istek SDK'daki YolbilOnlinePoiService.getPharmacies ucuna gider;
// endpoint yolu, accId/appCode kullanimi ve hata yonetimi SDK icinde kalir.

import android.util.Log
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.yolbil.poi.YolbilPharmacy
import com.basarsoft.yolbil.poi.YolbilPharmacyRequest
import com.basarsoft.yolbil.projections.Projection
import com.basarsoft.yolbil.utils.GeodesicUtils
import java.util.Locale

class PharmacySearchService {
    companion object {
        private const val TAG = "PHARMACY"
        private const val SEARCH_RADIUS_METERS = 10000f
        private const val RESULT_LIMIT = 100
        private const val ALL_PHARMACY = false
    }

    /**
     * Nobetci eczaneleri POI listesi formatinda doner. Boylece haritaya cizim,
     * Android Auto ve POI detay karti akislari degismeden calisir.
     */
    fun getNightPharmacies(projection: Projection, location: MapPos): List<Poi> {
        Log.d(
            TAG,
            "request -> lat=${location.y}, lon=${location.x}, radius=$SEARCH_RADIUS_METERS, " +
                "limit=$RESULT_LIMIT, allPharmacy=$ALL_PHARMACY"
        )

        val request = YolbilPharmacyRequest(projection, location).apply {
            setRadius(SEARCH_RADIUS_METERS)
            setLimit(RESULT_LIMIT)
            setAllPharmacy(ALL_PHARMACY)
        }

        val result = try {
            PoiServiceProvider.service().getPharmacies(request)
        } catch (e: Exception) {
            Log.e(TAG, "Nöbetçi eczane servisi hatası: ${e.message}", e)
            return emptyList()
        }

        val count = result.size().toInt()
        Log.d(TAG, "raw result count = $count")

        val pois = ArrayList<Poi>(count)
        for (i in 0 until count) {
            val pharmacy = result.get(i) ?: continue
            if (!pharmacy.isNightPharmacy) continue
            pois.add(pharmacy.toAppPoi(location))
        }

        val sorted = pois.sortedBy { it.mesafe }
        Log.d(TAG, "mapped night pharmacy count = ${sorted.size}")
        return sorted
    }

    /**
     * Eczane ucu mesafe dondurmedigi icin kullanicinin konumuna gore hesaplanir.
     * Kategori alani, POI detay kartinin nobetci eczaneyi tanimasi icin
     * yerellestirilmis metni tasir.
     */
    private fun YolbilPharmacy.toAppPoi(origin: MapPos): Poi = Poi(
        basarId = basarId?.toLongOrNull() ?: 0L,
        adi = formatPharmacyDisplayName(name),
        kategori = MyApplication.instance.getString(R.string.pharmacy_on_duty),
        lon = longitude,
        lat = latitude,
        il = province,
        ilce = town,
        mahalle = neighborhood,
        mesafe = GeodesicUtils.calculateDistance(origin, MapPos(longitude, latitude)),
        telefon = phone,
        csbm = address
    )

    private fun formatPharmacyDisplayName(name: String?): String? {
        val trimmedName = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val locale = Locale("tr", "TR")
        val titleCasedName = trimmedName
            .lowercase(locale)
            .split(Regex("\\s+"))
            .joinToString(" ") { word ->
                word.replaceFirstChar { firstChar ->
                    if (firstChar.isLowerCase()) firstChar.titlecase(locale) else firstChar.toString()
                }
            }

        return if (titleCasedName.endsWith("Eczanesi", ignoreCase = true)) {
            titleCasedName
        } else {
            "$titleCasedName Eczanesi"
        }
    }
}
