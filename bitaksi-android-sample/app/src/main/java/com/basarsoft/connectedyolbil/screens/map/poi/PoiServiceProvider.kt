package com.basarsoft.connectedyolbil.screens.map.poi

// SDK POI servisini POI ve eczane aramalari icin ortak tutar.

import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.yolbil.poi.YolbilOnlinePoiService

/**
 * YolbilOnlinePoiService cache'i kendi icinde tuttugu icin her istekte yeniden
 * yaratilmamali; aksi halde cache hicbir zaman isabet etmez ve her arama yeni
 * bir native nesne ayirir.
 */
internal object PoiServiceProvider {
    private const val CACHE_TTL_SECONDS = 300

    @Volatile
    private var instance: YolbilOnlinePoiService? = null

    fun service(): YolbilOnlinePoiService =
        instance ?: synchronized(this) {
            instance ?: YolbilOnlinePoiService(
                BaseSettings.ACCOUNT_ID,
                BaseSettings.APP_CODE
            ).apply {
                setCacheEnabled(true)
                setCacheTtlSeconds(CACHE_TTL_SECONDS)
                instance = this
            }
        }
}
