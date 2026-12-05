package com.basarsoft.connectedyolbil.infrastructure.runtime.phone

// Telefon tarafindaki harita runtime bilesenlerini ve event listenerlarini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*
import com.basarsoft.yolbil.layers.VectorElementEventListener
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.yolbil.ui.VectorElementClickInfo
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos

class MyVectorElementEventListener(private val mapViewModel: MapViewModel,
    private val mainActivity: MainActivity) : VectorElementEventListener() {

    override fun onVectorElementClicked(vectorElementClickInfo: VectorElementClickInfo): Boolean {
        val element = vectorElementClickInfo.vectorElement


        vectorElementClickInfo.vectorElement.getMetaDataElement("type")?.getString()?.let { type ->
            if (type != "null") {
                val vectorType = type
                if (vectorType == "poiDataMarker"|| vectorType == "ballonpopup"  ) {
                    val poiSearchResult = Poi().apply {
                        adi = vectorElementClickInfo.vectorElement.getMetaDataElement("name")?.getString()
                        lon = vectorElementClickInfo.vectorElement.getMetaDataElement("lon")?.getString()?.toDouble()!!
                        lat = vectorElementClickInfo.vectorElement.getMetaDataElement("lat")?.getString()?.toDouble()!!
                        if (mapViewModel.isRoutingStarted.value) {
                            openRouteStopConfirmationForMapPoi(adi, lon, lat)
                        } else {
                            openPoiLocationSheet(lon, lat, adi, mapViewModel)
                        }
                    }
                }else if (vectorType ==  "cluster"){
                    val poiSearchResult = Poi().apply {
                        lon = vectorElementClickInfo.vectorElement.getMetaDataElement("lon")?.getString()?.toDouble()!!
                        lat = vectorElementClickInfo.vectorElement.getMetaDataElement("lat")?.getString()?.toDouble()!!
                        val pos = MapPos(lon, lat)
                        mapViewModel.runtime.mapView!!.setZoom(18f,0.3f)
                        mapViewModel.runtime.mapView!!.setFocusPos(pos,0.3f)
                        if (mapViewModel.runtime.mapViewAA != null){
                            mapViewModel.runtime.mapViewAA!!.setZoom(18f,0.3f)
                            mapViewModel.runtime.mapViewAA!!.setFocusPos(pos,0.3f)
                        }



                    }
                }
            }

        }
        return true
    }

    private fun openRouteStopConfirmationForMapPoi(name: String?, lon: Double, lat: Double) {
        val matchedPoi = mapViewModel.routePoiResults.firstOrNull {
            kotlin.math.abs(it.lon - lon) < 1e-6 && kotlin.math.abs(it.lat - lat) < 1e-6
        }
        val subtitle = matchedPoi?.let { poi ->
            listOf(poi.mahalle, poi.ilce, poi.il)
                .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
                .joinToString(", ")
                .takeIf { it.isNotEmpty() }
        }
        mainActivity.runOnUiThread {
            openRouteStopConfirmation(
                mapViewModel = mapViewModel,
                name = name?.takeIf { it.isNotBlank() } ?: mainActivity.getString(R.string.txt_unknown),
                subtitle = subtitle,
                lon = lon,
                lat = lat
            )
        }
    }
}
