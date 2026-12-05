package com.basarsoft.connectedyolbil.infrastructure.runtime

// Harita runtime nesnelerini merkezi olarak tutan ana controller sinifidir.

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.auto.nav.AANavigationUsage
import com.basarsoft.connectedyolbil.screens.map.navigation.YolbilNavigationUsage
import com.basarsoft.connectedyolbil.infrastructure.runtime.auto.AutoMapRuntime
import com.basarsoft.connectedyolbil.infrastructure.runtime.measurement.MeasurementRuntime
import com.basarsoft.connectedyolbil.infrastructure.runtime.navigation.NavigationRuntime
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.PhoneMapRuntime
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.datasources.BlueDotDataSource
import com.basarsoft.yolbil.datasources.HTTPTileDataSource
import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import com.basarsoft.yolbil.datasources.YBOfflineStoredDataSource
import com.basarsoft.yolbil.graphics.Color
import com.basarsoft.yolbil.layers.ClusteredVectorLayer
import com.basarsoft.yolbil.layers.RasterTileLayer
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.layers.VectorTileLayer
import com.basarsoft.yolbil.location.GPSLocationSource
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.routing.NavigationResult
import com.basarsoft.yolbil.styles.BalloonPopupMargins
import com.basarsoft.yolbil.styles.BalloonPopupStyleBuilder
import com.basarsoft.yolbil.styles.BillboardOrientation
import com.basarsoft.yolbil.styles.CompiledStyleSet
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import com.basarsoft.yolbil.ui.AndroidAutoMapView
import com.basarsoft.yolbil.ui.MapEventListener
import com.basarsoft.yolbil.ui.MapMeasureTool
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.yolbil.vectorelements.Marker
import com.basarsoft.yolbil.vectortiles.MBVectorTileDecoder

// Uygulamadaki tüm SDK runtime nesnelerine tek bir erişim kapısı sağlar.
// ViewModel ve ekranlar doğrudan PhoneMapRuntime / AutoMapRuntime objelerine gitmek yerine burayı kullanır.
class MapRuntimeController {
    var mapViewAA: AndroidAutoMapView?
        get() = AutoMapRuntime.mapViewAA
        set(value) {
            AutoMapRuntime.mapViewAA = value
        }

    var vectorLayerAA: VectorTileLayer?
        get() = AutoMapRuntime.vectorLayerAA
        set(value) {
            AutoMapRuntime.vectorLayerAA = value
        }

    var vectorTileDecoderAA: MBVectorTileDecoder?
        get() = AutoMapRuntime.vectorTileDecoderAA
        set(value) {
            AutoMapRuntime.vectorTileDecoderAA = value
        }

    var indoorOverlayLayerAA: VectorTileLayer?
        get() = AutoMapRuntime.indoorOverlayLayerAA
        set(value) {
            AutoMapRuntime.indoorOverlayLayerAA = value
        }

    var indoorTileDecoderAA: MBVectorTileDecoder?
        get() = AutoMapRuntime.indoorTileDecoderAA
        set(value) {
            AutoMapRuntime.indoorTileDecoderAA = value
        }

    var vectorLayerMarkerAA: VectorLayer?
        get() = AutoMapRuntime.vectorLayerMarkerAA
        set(value) {
            AutoMapRuntime.vectorLayerMarkerAA = value
        }

    var poiVectorLayerMarkerAA: ClusteredVectorLayer?
        get() = AutoMapRuntime.poiVectorLayerMarkerAA
        set(value) {
            AutoMapRuntime.poiVectorLayerMarkerAA = value
        }

    var poiBalloonPopupVectorLayerAA: VectorLayer?
        get() = AutoMapRuntime.poiBalloonPopupVectorLayerAA
        set(value) {
            AutoMapRuntime.poiBalloonPopupVectorLayerAA = value
        }

    var customPopupVectorLayerAA: VectorLayer?
        get() = AutoMapRuntime.customPopupVectorLayerAA
        set(value) {
            AutoMapRuntime.customPopupVectorLayerAA = value
        }

    var blueDotVectorLayerAA: VectorLayer?
        get() = AutoMapRuntime.blueDotVectorLayerAA
        set(value) {
            AutoMapRuntime.blueDotVectorLayerAA = value
        }

    var trafficTileDataSource: HTTPTileDataSource?
        get() = PhoneMapRuntime.trafficTileDataSource
        set(value) {
            // Telefon tarafındaki trafik katmanının veri kaynağı.
            PhoneMapRuntime.trafficTileDataSource = value
        }

    var httpTileDataSource: HTTPTileDataSource?
        get() = PhoneMapRuntime.httpTileDataSource
        set(value) {
            // Ana raster / tile katmanı için kullanılan çevrimiçi veri kaynağı.
            PhoneMapRuntime.httpTileDataSource = value
        }

    var satelliteTileDataSource: HTTPTileDataSource?
        get() = PhoneMapRuntime.satelliteTileDataSource
        set(value) {
            PhoneMapRuntime.satelliteTileDataSource = value
        }

    var trafficVectorLayer: VectorTileLayer?
        get() = PhoneMapRuntime.trafficVectorLayer
        set(value) {
            PhoneMapRuntime.trafficVectorLayer = value
        }

    var rasterLayerAA: RasterTileLayer?
        get() = AutoMapRuntime.rasterLayerAA
        set(value) {
            AutoMapRuntime.rasterLayerAA = value
        }

    var satelliteTileDataSourceAA: HTTPTileDataSource?
        get() = AutoMapRuntime.satelliteTileDataSourceAA
        set(value) {
            AutoMapRuntime.satelliteTileDataSourceAA = value
        }

    var trafficTileDataSourceAA: HTTPTileDataSource?
        get() = AutoMapRuntime.trafficTileDataSourceAA
        set(value) {
            AutoMapRuntime.trafficTileDataSourceAA = value
        }

    var trafficVectorLayerAA: VectorTileLayer?
        get() = AutoMapRuntime.trafficVectorLayerAA
        set(value) {
            AutoMapRuntime.trafficVectorLayerAA = value
        }

    var trafficStyleSet: CompiledStyleSet?
        get() = PhoneMapRuntime.trafficStyleSet
        set(value) {
            PhoneMapRuntime.trafficStyleSet = value
        }

    val isTrafficLayerAttached = mutableStateOf(false)
    val isTrafficLayerAttachedAA = mutableStateOf(false)
    // Bu flag'ler aynı katmanın iki kez eklenmesini engellemek için tutulur.

    var trafficTileDecoder: MBVectorTileDecoder?
        get() = PhoneMapRuntime.trafficTileDecoder
        set(value) {
            PhoneMapRuntime.trafficTileDecoder = value
        }

    var trafficTileDecoderAA: MBVectorTileDecoder?
        get() = AutoMapRuntime.trafficTileDecoderAA
        set(value) {
            AutoMapRuntime.trafficTileDecoderAA = value
        }

    var mapViewAAWidth: MutableState<Int>
        get() = AutoMapRuntime.mapViewAAWidth
        set(value) {
            // AA surface ölçüsü heading-distance ve render senkronu için gerekir.
            AutoMapRuntime.mapViewAAWidth = value
        }

    var mapViewAAHeight: MutableState<Int>
        get() = AutoMapRuntime.mapViewAAHeight
        set(value) {
            AutoMapRuntime.mapViewAAHeight = value
        }

    var lastFocusedCoordinate: MapPos?
        get() = PhoneMapRuntime.lastFocusedCoordinate
        set(value) {
            PhoneMapRuntime.lastFocusedCoordinate = value
        }

    var vectorDataSourceMarkerAA: LocalVectorDataSource?
        get() = AutoMapRuntime.vectorDataSourceMarkerAA
        set(value) {
            AutoMapRuntime.vectorDataSourceMarkerAA = value
        }

    var poiDataSourceMarkerAA: LocalVectorDataSource?
        get() = AutoMapRuntime.poiDataSourceMarkerAA
        set(value) {
            AutoMapRuntime.poiDataSourceMarkerAA = value
        }

    var savedPlaceDataSourceAA: LocalVectorDataSource?
        get() = AutoMapRuntime.savedPlaceDataSourceAA
        set(value) {
            AutoMapRuntime.savedPlaceDataSourceAA = value
        }

    var savedPlaceLayerAA: VectorLayer?
        get() = AutoMapRuntime.savedPlaceLayerAA
        set(value) {
            AutoMapRuntime.savedPlaceLayerAA = value
        }

    var balloonPopupDataSourceAA: LocalVectorDataSource?
        get() = AutoMapRuntime.balloonPopupDataSourceAA
        set(value) {
            AutoMapRuntime.balloonPopupDataSourceAA = value
        }

    var customPopupDataSourceAA: LocalVectorDataSource?
        get() = AutoMapRuntime.customPopupDataSourceAA
        set(value) {
            AutoMapRuntime.customPopupDataSourceAA = value
        }

    var blueDotDataSourceAA: BlueDotDataSource?
        get() = AutoMapRuntime.blueDotDataSourceAA
        set(value) {
            AutoMapRuntime.blueDotDataSourceAA = value
        }

    var gpsLocationSourceAA: GPSLocationSource?
        get() = AutoMapRuntime.gpsLocationSourceAA
        set(value) {
            AutoMapRuntime.gpsLocationSourceAA = value
        }

    var vectorLayerMarker: VectorLayer?
        get() = PhoneMapRuntime.vectorLayerMarker
        set(value) {
            PhoneMapRuntime.vectorLayerMarker = value
        }

    var vectorDataSourceMarker: LocalVectorDataSource?
        get() = PhoneMapRuntime.vectorDataSourceMarker
        set(value) {
            PhoneMapRuntime.vectorDataSourceMarker = value
        }

    var ybOfflineStoredDataSource: YBOfflineStoredDataSource?
        get() = PhoneMapRuntime.ybOfflineStoredDataSource
        set(value) {
            PhoneMapRuntime.ybOfflineStoredDataSource = value
        }

    var locationUtils: com.basarsoft.connectedyolbil.core.location.LocationUtils?
        get() = PhoneMapRuntime.locationUtils
        set(value) {
            PhoneMapRuntime.locationUtils = value
        }

    var navigationUsage: YolbilNavigationUsage?
        get() = PhoneMapRuntime.navigationUsage
        set(value) {
            PhoneMapRuntime.navigationUsage = value
        }

    var navigationUsageAA: AANavigationUsage?
        get() = AutoMapRuntime.navigationUsageAA
        set(value) {
            AutoMapRuntime.navigationUsageAA = value
        }

    var poiDataSourceMarker: LocalVectorDataSource?
        get() = PhoneMapRuntime.poiDataSourceMarker
        set(value) {
            PhoneMapRuntime.poiDataSourceMarker = value
        }

    var savedPlaceDataSource: LocalVectorDataSource?
        get() = PhoneMapRuntime.savedPlaceDataSource
        set(value) {
            PhoneMapRuntime.savedPlaceDataSource = value
        }

    var savedPlaceLayer: VectorLayer?
        get() = PhoneMapRuntime.savedPlaceLayer
        set(value) {
            PhoneMapRuntime.savedPlaceLayer = value
        }

    var balloonPopupDataSource: LocalVectorDataSource?
        get() = PhoneMapRuntime.balloonPopupDataSource
        set(value) {
            PhoneMapRuntime.balloonPopupDataSource = value
        }

    var customPopupDataSource: LocalVectorDataSource?
        get() = PhoneMapRuntime.customPopupDataSource
        set(value) {
            PhoneMapRuntime.customPopupDataSource = value
        }

    var poiVectorLayerMarker: ClusteredVectorLayer?
        get() = PhoneMapRuntime.poiVectorLayerMarker
        set(value) {
            PhoneMapRuntime.poiVectorLayerMarker = value
        }

    var poiBalloonPopupVectorLayerMarker: VectorLayer?
        get() = PhoneMapRuntime.poiBalloonPopupVectorLayerMarker
        set(value) {
            PhoneMapRuntime.poiBalloonPopupVectorLayerMarker = value
        }

    var customPopupVectorLayer: VectorLayer?
        get() = PhoneMapRuntime.customPopupVectorLayer
        set(value) {
            PhoneMapRuntime.customPopupVectorLayer = value
        }

    var blueDotDataSource: BlueDotDataSource?
        get() = PhoneMapRuntime.blueDotDataSource
        set(value) {
            PhoneMapRuntime.blueDotDataSource = value
        }

    var blueDotVectorLayer: VectorLayer?
        get() = PhoneMapRuntime.blueDotVectorLayer
        set(value) {
            PhoneMapRuntime.blueDotVectorLayer = value
        }

    var navigationResult: NavigationResult?
        get() = NavigationRuntime.navigationResult
        set(value) {
            // O an aktif olan rota sonucu; UI ve navigasyon katmanı bunu paylaşır.
            NavigationRuntime.navigationResult = value
        }

    var gpsLocationSource: GPSLocationSource?
        get() = PhoneMapRuntime.gpsLocationSource
        set(value) {
            PhoneMapRuntime.gpsLocationSource = value
        }

    var favoriteMarker: Marker?
        get() = PhoneMapRuntime.favoriteMarker
        set(value) {
            PhoneMapRuntime.favoriteMarker = value
        }

    var mapView: MapView?
        get() = PhoneMapRuntime.mapView
        set(value) {
            PhoneMapRuntime.mapView = value
        }

    var measureTool: MapMeasureTool?
        get() = MeasurementRuntime.measureTool
        set(value) {
            MeasurementRuntime.measureTool = value
        }

    var measureDataSource: LocalVectorDataSource?
        get() = MeasurementRuntime.measureDataSource
        set(value) {
            MeasurementRuntime.measureDataSource = value
        }

    var measureLayer: VectorLayer?
        get() = MeasurementRuntime.measureLayer
        set(value) {
            MeasurementRuntime.measureLayer = value
        }

    var measureEventListener: MapEventListener?
        get() = MeasurementRuntime.measureEventListener
        set(value) {
            MeasurementRuntime.measureEventListener = value
        }

    var measurePrevEventListener: MapEventListener?
        get() = MeasurementRuntime.measurePrevEventListener
        set(value) {
            MeasurementRuntime.measurePrevEventListener = value
        }

    val markerStyleBuilder by lazy {
        MarkerStyleBuilder().apply {
            orientationMode = BillboardOrientation.BILLBOARD_ORIENTATION_GROUND
            setAnchorPoint(0f, 0f)
            size = 22f
        }
    }

    var vectorLayer: VectorTileLayer?
        get() = PhoneMapRuntime.vectorLayer
        set(value) {
            PhoneMapRuntime.vectorLayer = value
        }

    var vectorTileDecoder: MBVectorTileDecoder?
        get() = PhoneMapRuntime.vectorTileDecoder
        set(value) {
            PhoneMapRuntime.vectorTileDecoder = value
        }

    var indoorOverlayLayer: VectorTileLayer?
        get() = PhoneMapRuntime.indoorOverlayLayer
        set(value) {
            PhoneMapRuntime.indoorOverlayLayer = value
        }

    var indoorTileDecoder: MBVectorTileDecoder?
        get() = PhoneMapRuntime.indoorTileDecoder
        set(value) {
            PhoneMapRuntime.indoorTileDecoder = value
        }

    var rasterLayer: RasterTileLayer?
        get() = PhoneMapRuntime.rasterLayer
        set(value) {
            PhoneMapRuntime.rasterLayer = value
        }

    val balloonPopupStyleBuilder by lazy {
        BalloonPopupStyleBuilder().apply {
            cornerRadius = 16
            titleMargins = BalloonPopupMargins(10, 6, 10, 6)
            placementPriority = 20
            verticalOffset = 24F
            titleFontSize = 12
            descriptionFontSize = 11
            strokeWidth = 2
            strokeColor = Color(0xFF60A5FA.toInt())
            leftColor = Color(0xFFEFF6FF.toInt())
            rightColor = Color(0xFFDBEAFE.toInt())
        }
    }

    var pendingAARouteStart: MapPos?
        get() = AutoMapRuntime.pendingAARouteStart
        set(value) {
            AutoMapRuntime.pendingAARouteStart = value
        }

    var pendingAARouteEnd: MapPos?
        get() = AutoMapRuntime.pendingAARouteEnd
        set(value) {
            AutoMapRuntime.pendingAARouteEnd = value
        }

    var pendingAAOriginText: String?
        get() = AutoMapRuntime.pendingAAOriginText
        set(value) {
            AutoMapRuntime.pendingAAOriginText = value
        }

    var pendingAADestinationText: String?
        get() = AutoMapRuntime.pendingAADestinationText
        set(value) {
            AutoMapRuntime.pendingAADestinationText = value
        }

    var pendingAAInitialQuery: String?
        get() = AutoMapRuntime.pendingAAInitialQuery
        set(value) {
            AutoMapRuntime.pendingAAInitialQuery = value
        }

    var pendingAAPois: List<Poi>?
        get() = AutoMapRuntime.pendingAAPois
        set(value) {
            AutoMapRuntime.pendingAAPois = value
        }

    var pendingPhoneRouteStart: MapPos?
        get() = PhoneMapRuntime.pendingPhoneRouteStart
        set(value) {
            PhoneMapRuntime.pendingPhoneRouteStart = value
        }

    var pendingPhoneRouteEnd: MapPos?
        get() = PhoneMapRuntime.pendingPhoneRouteEnd
        set(value) {
            PhoneMapRuntime.pendingPhoneRouteEnd = value
        }

    var pendingPhoneOriginText: String?
        get() = PhoneMapRuntime.pendingPhoneOriginText
        set(value) {
            PhoneMapRuntime.pendingPhoneOriginText = value
        }

    var pendingPhoneDestinationText: String?
        get() = PhoneMapRuntime.pendingPhoneDestinationText
        set(value) {
            PhoneMapRuntime.pendingPhoneDestinationText = value
        }

    @Volatile
    var aaFollowMyLocation: Boolean = false
    // AA tarafında kameranın aracı takip edip etmeyeceğini belirler.

    @Volatile
    var aaRouteCreateInProgress: Boolean = false

    @Volatile
    var aaLastRouteRequestMs: Long = 0L

    var aaSurfaceReady: Boolean
        get() = AutoMapRuntime.aaSurfaceReady
        set(value) {
            AutoMapRuntime.aaSurfaceReady = value
        }

    var aaLocationListenerAttached: Boolean
        get() = AutoMapRuntime.aaLocationListenerAttached
        set(value) {
            AutoMapRuntime.aaLocationListenerAttached = value
        }

    fun initialize(activity: MainActivity, view: MapView, mapViewModel: MapViewModel) {
        // Telefon haritası ilk kez oluşurken temel runtime nesnelerini kurar.
        PhoneMapRuntime.initialize(activity, view, mapViewModel)
    }
}
