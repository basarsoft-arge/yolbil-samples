package com.basarsoft.connectedyolbil.infrastructure.runtime.auto

// Android Auto icin gerekli runtime nesnelerini ve baglantilari tanimlar.

import androidx.compose.runtime.mutableStateOf
import com.basarsoft.connectedyolbil.auto.nav.AANavigationUsage
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.datasources.BlueDotDataSource
import com.basarsoft.yolbil.datasources.HTTPTileDataSource
import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import com.basarsoft.yolbil.layers.ClusteredVectorLayer
import com.basarsoft.yolbil.layers.RasterTileLayer
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.layers.VectorTileLayer
import com.basarsoft.yolbil.location.GPSLocationSource
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.yolbil.ui.AndroidAutoMapView
import com.basarsoft.yolbil.vectortiles.MBVectorTileDecoder

object AutoMapRuntime {
    var mapViewAA: AndroidAutoMapView? = null
    var vectorLayerAA: VectorTileLayer? = null
    var vectorTileDecoderAA: MBVectorTileDecoder? = null
    var indoorOverlayLayerAA: VectorTileLayer? = null
    var indoorTileDecoderAA: MBVectorTileDecoder? = null
    var vectorLayerMarkerAA: VectorLayer? = null
    var poiVectorLayerMarkerAA: ClusteredVectorLayer? = null
    var poiBalloonPopupVectorLayerAA: VectorLayer? = null
    var customPopupVectorLayerAA: VectorLayer? = null
    var blueDotVectorLayerAA: VectorLayer? = null
    var rasterLayerAA: RasterTileLayer? = null
    var satelliteTileDataSourceAA: HTTPTileDataSource? = null
    var trafficTileDataSourceAA: HTTPTileDataSource? = null
    var trafficVectorLayerAA: VectorTileLayer? = null
    var trafficTileDecoderAA: MBVectorTileDecoder? = null
    var mapViewAAWidth = mutableStateOf(0)
    var mapViewAAHeight = mutableStateOf(0)
    var vectorDataSourceMarkerAA: LocalVectorDataSource? = null
    var poiDataSourceMarkerAA: LocalVectorDataSource? = null
    var savedPlaceDataSourceAA: LocalVectorDataSource? = null
    var savedPlaceLayerAA: VectorLayer? = null
    var balloonPopupDataSourceAA: LocalVectorDataSource? = null
    var customPopupDataSourceAA: LocalVectorDataSource? = null
    var blueDotDataSourceAA: BlueDotDataSource? = null
    var gpsLocationSourceAA: GPSLocationSource? = null
    var navigationUsageAA: AANavigationUsage? = null
    var pendingAARouteStart: MapPos? = null
    var pendingAARouteEnd: MapPos? = null
    var pendingAAOriginText: String? = null
    var pendingAADestinationText: String? = null
    var pendingAAInitialQuery: String? = null
    var pendingAAPois: List<Poi>? = null
    @Volatile var aaSurfaceReady: Boolean = false
    @Volatile var aaLocationListenerAttached: Boolean = false
}
