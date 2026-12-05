package com.basarsoft.connectedyolbil.screens.map.poi

// Android Auto tarafında POI tıklama olaylarını uygulama akışına bağlar.

import com.basarsoft.connectedyolbil.screens.map.logic.*
import com.basarsoft.yolbil.layers.VectorElementEventListener
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.yolbil.ui.VectorElementClickInfo
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.screens.map.logic.startRoutingProcess
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos

class AAPoiClickListener(
    private val mapViewModel: MapViewModel,
    private val mapSettingsViewModel: MapSettingsViewModel
) : VectorElementEventListener() {

    override fun onVectorElementClicked(info: VectorElementClickInfo): Boolean {
        val el = info.vectorElement
        val type = el.getMetaDataElement("type")?.getString() ?: return false

        return when (type) {
            // Hem telefon hem AA tipi marker'ları yakala
            "poiDataMarker", "ballonpopup", "poiDataMarkerAA", "ballonpopupAA" -> {
                val name = el.getMetaDataElement("name")?.getString() ?: "POI"
                val lon = el.getMetaDataElement("lon")?.getString()?.toDoubleOrNull() ?: return false
                val lat = el.getMetaDataElement("lat")?.getString()?.toDoubleOrNull() ?: return false

                val current = AppSession.getLastKnowLocation()
                    ?: AppSession.getLastKnowLocationBackground()
                    ?: return false
                val startPos = MapPos(current.x, current.y)
                val endPos   = MapPos(lon, lat)
                mapViewModel.selectedPoiName.value = name
                // AA’da direkt rota başlat
                startRoutingProcess(
                    start = startPos,
                    end = endPos,
                    searchTextOrigin = mapViewModel.searchTextOrigin.value,
                    searchTextDestination = mapViewModel.searchTextDestination.value,
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel = mapSettingsViewModel,
                    checkAndroidAuto = true
                )
                true
            }
            "cluster" -> {
                val lon = el.getMetaDataElement("lon")?.getString()?.toDoubleOrNull() ?: return false
                val lat = el.getMetaDataElement("lat")?.getString()?.toDoubleOrNull() ?: return false
                val pos = MapPos(lon, lat)

                // Cluster’a zoom/focus (hem telefon hem AA)
                mapViewModel.runtime.mapView?.apply {
                    setZoom(18f, 0.3f)
                    setFocusPos(pos, 0.3f)
                }
                mapViewModel.runtime.mapViewAA?.apply {
                    setZoom(18f, 0.3f)
                    setFocusPos(pos, 0.3f)
                }
                true
            }
            else -> false
        }
    }
}
