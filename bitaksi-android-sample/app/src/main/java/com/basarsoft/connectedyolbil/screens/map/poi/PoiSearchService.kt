package com.basarsoft.connectedyolbil.screens.map.poi

// Kategori POI aramalarini yn-stage address-service uzerinden yapar.
// Ozel nobetci eczane akisi, stage karsiligi olmadigi icin BMS'te kalir.

import com.basarsoft.connectedyolbil.search.PoiAttributeFilter
import kotlinx.coroutines.CancellationException
import android.widget.Toast
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.support.feedback.ToastUtils.show
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.connectedyolbil.R

class PoiSearchService(
    private val mapSettingsViewModel: MapSettingsViewModel,
    private val mapViewModel: MapViewModel
) {
    private val gatewaySearchService by lazy { GatewaySearchService(MyApplication.instance) }

    /**
     * Kategori bazli POI aramasi. Rota aktifken rota koridoru (WKT), aksi halde
     * haritada gorunen viewport bbox'i kullanilir. yn-stage gelismis arama ucuna gider.
     */
    suspend fun getPoiSearch(
        categoryId: String, viewportWkt: String?,
        attributeFilters: List<PoiAttributeFilter> = emptyList()
    ): List<Poi> {
        val currentLocation = AppSession.getLastKnowLocation()
        val routeWkt = mapSettingsViewModel.poiWkt.value.takeIf { it.isNotBlank() }
        return try {
            gatewaySearchService.searchPoisByCategory(
                categoryId = categoryId,
                latitude = currentLocation?.y,
                longitude = currentLocation?.x,
                viewportWkt = viewportWkt,
                routeWkt = routeWkt.takeIf { mapViewModel.isRoutingStarted.value },
                attributeFilters = attributeFilters
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            show(
                MyApplication.instance,
                MyApplication.instance.getString(R.string.txt_no_internet),
                Toast.LENGTH_LONG
            )
            throw e
        }
    }
}
