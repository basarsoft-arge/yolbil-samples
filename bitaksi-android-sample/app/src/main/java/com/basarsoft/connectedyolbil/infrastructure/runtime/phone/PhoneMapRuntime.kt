package com.basarsoft.connectedyolbil.infrastructure.runtime.phone

// Telefon tarafindaki harita runtime bilesenlerini ve event listenerlarini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.MyClusterElementBuilder
import com.basarsoft.connectedyolbil.screens.map.navigation.YolbilNavigationUsage
import com.basarsoft.connectedyolbil.core.location.LocationUtils
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.datasources.BlueDotDataSource
import com.basarsoft.yolbil.datasources.HTTPTileDataSource
import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import com.basarsoft.yolbil.datasources.YBOfflineStoredDataSource
import com.basarsoft.yolbil.layers.ClusteredVectorLayer
import com.basarsoft.yolbil.layers.RasterTileLayer
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.layers.VectorTileLayer
import com.basarsoft.yolbil.location.GPSLocationSource
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.styles.CompiledStyleSet
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.yolbil.vectorelements.Marker
import com.basarsoft.yolbil.vectortiles.MBVectorTileDecoder

// Telefon tarafına ait tüm gerçek harita runtime nesneleri burada tutulur.
// Amaç, ViewModel'in MapView / datasource / layer gibi lifecycle bağımlı SDK objelerini taşımamasıdır.
object PhoneMapRuntime {
    var mapView: MapView? = null // Telefonda görünen ana harita nesnesi
    var vectorLayerMarker: VectorLayer? = null
    var vectorDataSourceMarker: LocalVectorDataSource? = null
    var ybOfflineStoredDataSource: YBOfflineStoredDataSource? = null
    var locationUtils: LocationUtils? = null
    var navigationUsage: YolbilNavigationUsage? = null
    var poiDataSourceMarker: LocalVectorDataSource? = null
    var savedPlaceDataSource: LocalVectorDataSource? = null // Kalıcı ev/iş markerları; POI clear'ından ayrı tutulur
    var savedPlaceLayer: VectorLayer? = null
    var balloonPopupDataSource: LocalVectorDataSource? = null
    var customPopupDataSource: LocalVectorDataSource? = null
    var poiVectorLayerMarker: ClusteredVectorLayer? = null
    var poiBalloonPopupVectorLayerMarker: VectorLayer? = null
    var customPopupVectorLayer: VectorLayer? = null
    var blueDotDataSource: BlueDotDataSource? = null
    var blueDotVectorLayer: VectorLayer? = null
    var gpsLocationSource: GPSLocationSource? = null
    var favoriteMarker: Marker? = null
    var vectorLayer: VectorTileLayer? = null
    var vectorTileDecoder: MBVectorTileDecoder? = null
    var indoorOverlayLayer: VectorTileLayer? = null
    var indoorTileDecoder: MBVectorTileDecoder? = null
    var rasterLayer: RasterTileLayer? = null
    var httpTileDataSource: HTTPTileDataSource? = null // Online ana tile kaynağı
    var satelliteTileDataSource: HTTPTileDataSource? = null
    var trafficTileDataSource: HTTPTileDataSource? = null
    var trafficVectorLayer: VectorTileLayer? = null
    var trafficTileDecoder: MBVectorTileDecoder? = null
    var trafficStyleSet: CompiledStyleSet? = null
    var lastFocusedCoordinate: MapPos? = null
    var pendingPhoneRouteStart: MapPos? = null
    var pendingPhoneRouteEnd: MapPos? = null
    var pendingPhoneOriginText: String? = null
    var pendingPhoneDestinationText: String? = null

    fun initialize(activity: MainActivity, view: MapView, mapViewModel: MapViewModel) {
        // Telefon haritası açılırken gerekli tüm temel runtime nesneleri tek yerde kurulur.
        vectorDataSourceMarker = LocalVectorDataSource(EPSG4326())
        vectorLayerMarker = VectorLayer(vectorDataSourceMarker)
        poiDataSourceMarker = LocalVectorDataSource(EPSG4326())
        poiVectorLayerMarker = ClusteredVectorLayer(
            poiDataSourceMarker,
            MyClusterElementBuilder(activity, mapViewModel)
        )
        balloonPopupDataSource = LocalVectorDataSource(EPSG4326())
        poiBalloonPopupVectorLayerMarker = VectorLayer(balloonPopupDataSource)
        customPopupDataSource = LocalVectorDataSource(EPSG4326())
        customPopupVectorLayer = VectorLayer(customPopupDataSource)
        gpsLocationSource = GPSLocationSource(activity)
        navigationUsage = YolbilNavigationUsage()
        locationUtils = LocationUtils(activity, view)
        mapView = view
    }
}
