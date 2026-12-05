package com.basarsoft.connectedyolbil.screens.map.navigation

// SDK navigasyon kullanımını uygulama state'iyle bağlayan ana entegrasyon katmanıdır.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.annotation.SuppressLint
import com.basarsoft.connectedyolbil.crashlytics.CrashlyticsReporter
import android.content.res.Configuration
import android.graphics.Color.rgb
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.support.locale.LocalizationManager
import com.basarsoft.connectedyolbil.traffic.TrafficEventsController
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.BuildConfig
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.TollRoadPopupInfo
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import com.basarsoft.connectedyolbil.model.toMapPos
import com.basarsoft.connectedyolbil.support.feedback.ToastUtils.show
import com.basarsoft.connectedyolbil.screens.map.logic.placeTrafficLayerAboveBase
import com.basarsoft.connectedyolbil.screens.map.logic.fetchPoiResults
import com.basarsoft.connectedyolbil.screens.map.extensions.fitRouteOnMapSafeAdaptive
import com.basarsoft.connectedyolbil.screens.map.logic.goToLocation
import com.basarsoft.connectedyolbil.screens.map.logic.setDynamicManifestCommand
import com.basarsoft.connectedyolbil.screens.map.logic.setDynamicManifestText
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearPoiData
import com.basarsoft.connectedyolbil.screens.map.logic.updateIntermediateStopMarkers
import com.basarsoft.connectedyolbil.service.LocationTrackingService
import com.basarsoft.connectedyolbil.screens.map.support.ConverterUtils
import com.basarsoft.connectedyolbil.screens.map.support.MapStylesUtils
import com.basarsoft.connectedyolbil.screens.map.viewmodel.IntermediateStopStatusItem
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.auth.GatewayTokenManager
import com.basarsoft.connectedyolbil.infrastructure.map.events
import com.basarsoft.connectedyolbil.infrastructure.map.MapEventDispatcher
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.MapPosVector
import com.basarsoft.yolbil.core.Variant
import com.basarsoft.yolbil.datasources.BlueDotDataSource
import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import com.basarsoft.yolbil.graphics.Color
import com.basarsoft.yolbil.layers.VectorElementEventListener
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.styles.PolygonStyleBuilder
import com.basarsoft.yolbil.vectorelements.Polygon
import com.basarsoft.yolbil.location.GPSLocationSource
import com.basarsoft.yolbil.location.Location
import com.basarsoft.connectedyolbil.screens.map.support.PedestrianRouteLineStyleFactory
import com.basarsoft.yolbil.location.LocationListener
import com.basarsoft.yolbil.location.LocationSourceSnapProxy
import com.basarsoft.yolbil.navigation.CommandListener
import com.basarsoft.yolbil.navigation.GatewayNavigationBundleBuilder
import com.basarsoft.yolbil.navigation.NavigationCommand
import com.basarsoft.yolbil.navigation.RouteType
import com.basarsoft.yolbil.navigation.RouteTypeEnum
import com.basarsoft.yolbil.navigation.YolbilNavigationBundle
import com.basarsoft.yolbil.navigation.YolbilNavigationBundleBuilder
import com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementController
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.routing.NavigationResult
import com.basarsoft.yolbil.routing.NavigationResultVector
import com.basarsoft.yolbil.styles.LineEndType
import com.basarsoft.yolbil.styles.LineJoinType
import com.basarsoft.yolbil.styles.LineStyleBuilder
import com.basarsoft.yolbil.ui.MapClickInfo
import com.basarsoft.yolbil.ui.MapEventListener
import com.basarsoft.yolbil.ui.MapInteractionInfo
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.yolbil.ui.VectorElementClickInfo
import com.basarsoft.yolbil.vectorelements.BalloonPopup
import com.basarsoft.yolbil.vectorelements.CustomPopup
import com.basarsoft.yolbil.vectorelements.Line
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import com.basarsoft.yolbil.routing.RouteTrafficLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import com.basarsoft.connectedyolbil.screens.map.support.formatDurationSeconds

/** Navigasyon kipinin harita dinleyicisi; her rota baslangicinda yenilenir. */
private var navigationMapEventHandler: MapEventDispatcher.Handler? = null

class YolbilNavigationUsage {

    private val TAG = "YolbilNavigationUsage"
    /** A radar or corridor camera this close ahead is kept in the navigation camera frame. */
    private val ENFORCEMENT_FRAME_DISTANCE_M = 700.0
    private val useGatewayNavigationSample = true
    private val gatewayNavigationMode = 2
    private val gatewayAllowUturns = false
    private val gatewaySnapAvoidance = true
    private val gatewayGetSegments = true
    private val gatewayManifestProfile = ""
    private val betterRouteCheckIntervalSeconds = 180
    // Mobil taraftaki tek recalculate mesafe ayari. SDK bu esigi iki ardisik
    // guvenilir rota-disi GPS ornegiyle dogrular.
    private val recalculateDeviationThresholdMeters = 40.0
    // Yaya rotasi icin daha kisa recalculate esigi; arac/kamyon 40 m'de kalir.
    private val pedestrianRecalculateDeviationThresholdMeters = 20.0
    // Ara durak "ulasildi" esigi (kus ucusu). Yaya: 10 m; arac/kamyon 50 m.
    private val intermediateStopReachedThresholdMeters = 50f
    private val pedestrianIntermediateStopReachedThresholdMeters = 10f

     var snapLocationSourceProxy: LocationSourceSnapProxy? = null
     var bundle: YolbilNavigationBundle? = null
     // AA bundle bu sınıfta tutulmaz (AA bağımsız)

    private lateinit var vectorDataSourceMarker: LocalVectorDataSource
    private lateinit var vectorLayerMarker: VectorLayer
    private var locationSource: GPSLocationSource? = null
    internal var lastLocation: Location? = null
    val isPreparingRoute = mutableStateOf(false)
    private val detailGate = RoutePreparationGate()

    private fun invalidateRoutePreparation() {
        detailGate.invalidate()
        isPreparingRoute.value = false
    }

    private suspend fun prepareSelectedRoute(mapViewModel: MapViewModel): Boolean {
        val selected = selectedNavigationResult ?: return false
        val owner = bundle ?: return false
        // Rota hesaplanamadıysa (ör. ağ hatası) navigationCreate 0 noktalı sonuç döndürür;
        // bununla beginNavigation çağrılırsa SDK ilk konum güncellemesinde native olarak çöker.
        if (selected.points.isEmpty) return false
        if ((selected as? com.basarsoft.yolbil.routing.YolbilNavigationResult)?.isGatewayPreview() != true) return true
        val ticket = detailGate.begin() ?: return false
        isPreparingRoute.value = true
        try {
            val ready = withContext(Dispatchers.IO) { owner.prepareNavigationResult(selected) }
            if (mapViewModel.runtime.navigationUsage !== this || !detailGate.isCurrent(ticket) || selectedNavigationResult !== selected || bundle !== owner) return false
            if (ready == null || ready.points.isEmpty) return false
            selectedNavigationResult = ready
            mapViewModel.runtime.navigationResult = ready
            return true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (detailGate.isCurrent(ticket)) {
                Log.w("RouteDetails", "Selected route could not be prepared", error)
                android.widget.Toast.makeText(com.basarsoft.connectedyolbil.application.MyApplication.instance,
                    com.basarsoft.connectedyolbil.R.string.txt_error_service_route, android.widget.Toast.LENGTH_LONG).show()
            }
            return false
        } finally {
            if (detailGate.finish(ticket)) isPreparingRoute.value = false
        }
    }

    private var navigationResults: NavigationResultVector? = null
    private val _previewTrafficResult = mutableStateOf<NavigationResult?>(null)
    val previewTrafficResult: State<NavigationResult?> get() = _previewTrafficResult
    private val _previewTrafficLevel = mutableStateOf(RouteTrafficLevel.UNKNOWN)
    val previewTrafficLevel: State<RouteTrafficLevel> get() = _previewTrafficLevel
    private var selectedNavigationResult: NavigationResult? = null
        set(value) {
            field = value
            _previewTrafficResult.value = value
            // Read the selected result's cached snapshot once, not during recomposition.
            _previewTrafficLevel.value = value?.trafficLevel ?: RouteTrafficLevel.UNKNOWN
        }

    /** Seçili rota; trafik olayı bildiriminin yola oturtulmuş noktasını SDK'nın TrafficRoute'u hesaplar. */
    fun selectedRouteResult(): NavigationResult? = selectedNavigationResult
    private var mapView: MapView? = null
    private val routeLines = mutableListOf<Line>()
    private val passedTollPopupIndices = mutableSetOf<Int>()
    private val addedNavigationLayers = mutableListOf<com.basarsoft.yolbil.layers.Layer>()

    private var simulationJob: Job? = null
    private var routeOverviewJob: Job? = null
    @Volatile private var simulationRunning = false
    @Volatile private var simulationSpeedMultiplier = 1.0
    @Volatile private var simulationBaseSpeedKmh = 82.0
    // Developer radar jump: the running simulation's points and position, and a requested target point.
    @Volatile private var simulationPoints: List<MapPos> = emptyList()
    @Volatile private var simulationPointIndex = 0
    private val pendingSimulationJump = java.util.concurrent.atomic.AtomicInteger(-1)
    @Volatile private var simulationJumping = false
    private var developerMaxSnapDistanceMeter = 20.0
    private var recalculating = false

    fun getDeveloperMaxSnapDistanceMeter(): Double = developerMaxSnapDistanceMeter

    fun setDeveloperMaxSnapDistanceMeter(distanceMeter: Double) {
        developerMaxSnapDistanceMeter = distanceMeter.coerceIn(5.0, 100.0)
        if (!recalculating) {
            snapLocationSourceProxy?.setMaxSnapDistanceMeter(developerMaxSnapDistanceMeter)
        }
    }

    private val minSimulationSpeedKmh = 5.0
    private val maxSimulationSpeedKmh = 150.0
    private val simulationMultiplierStep = 0.25

    private var lastRouteEnd: MapPos? = null
    private var lastRouteIsOffline: Boolean = false
    private var lastRouteSettingsViewModel: MapSettingsViewModel? = null
    @Volatile private var restartInProgress = false
    @Volatile private var lastRestartAtMs: Long = 0L
    @Volatile private var isDestinationReached = false
    var isNavigationActive = false
        private set


    fun isNavigatingWith(result: NavigationResult): Boolean =
        isNavigationActive && selectedNavigationResult === result

    fun stopForAndroidAutoNavigation(mapViewModel: MapViewModel) {
        if (!isNavigationActive) return
        mapViewModel.routeTolls.unbind(bundle)
        val previousRestartState = restartInProgress
        restartInProgress = true
        try {
            stopNavigationSilent()
        } finally {
            restartInProgress = previousRestartState
        }
        clearNavigationBundleReferences()
        mapViewModel.updateTollRoadPopupInfos(emptyList())
        clearTollCustomPopups(mapViewModel.runtime.customPopupDataSource)
    }

    // Ara durak mesafesini kullanıcıya okunabilir formatta üretir (m/km).
    private fun formatWaypointDistance(distanceMeters: Double): String {
        if (distanceMeters < 1000.0) {
            val rounded = ((distanceMeters / 10.0).toInt() * 10).coerceAtLeast(10)
            return "$rounded m"
        }
        val km = distanceMeters / 1000.0
        return if (km < 10.0) String.format("%.1f km", km) else "${km.toInt()} km"
    }

    // Ara durağa kalan süreyi dakika/saat formatında üretir.
    private fun formatWaypointTime(seconds: Int): String = formatDurationSeconds(seconds.coerceAtLeast(0).toDouble())

    private fun buildIntermediateStopStatusItems(
        command: NavigationCommand,
        mapViewModel: MapViewModel
    ): List<IntermediateStopStatusItem> {
        val configuredStopIndices = mapViewModel.intermediateStopPositions.mapIndexedNotNull { index, pos ->
            if (pos.x != 0.0 || pos.y != 0.0) index else null
        }
        if (configuredStopIndices.isEmpty()) return emptyList()

        val items = mutableListOf<IntermediateStopStatusItem>()
        configuredStopIndices.forEachIndexed { waypointIndex, originalIndex ->
            val distance = runCatching { command.getDistanceToWaypointIndex(waypointIndex) }.getOrNull()
            val seconds = runCatching { command.getRemainingTimeToWaypointIndexInSec(waypointIndex) }.getOrNull()
            val distanceText = distance?.takeIf { it >= 0 }?.let { formatWaypointDistance(it) } ?: "-"
            val timeText = seconds?.takeIf { it >= 0 }?.let { formatWaypointTime(it) } ?: "-"
            val titleName = mapViewModel.intermediateStopTitles.getOrNull(originalIndex).orEmpty().trim()
            val fallbackRaw = mapViewModel.intermediateStopTexts.getOrNull(originalIndex)?.value.orEmpty().trim()
            val compactFallback = fallbackRaw.split(",").firstOrNull()?.trim().orEmpty()
            val stopName = titleName.ifBlank { compactFallback.ifBlank { fallbackRaw } }
            val displayName = if (stopName.isNotBlank()) stopName else "Ara Durak ${waypointIndex + 1}"
            val originalPos = mapViewModel.intermediateStopPositions.getOrNull(originalIndex)
            val isCompleted = originalPos != null && mapViewModel.completedIntermediateStops.contains(originalPos)

            if (isCompleted) return@forEachIndexed
            items += IntermediateStopStatusItem(
                order = waypointIndex + 1,
                name = displayName,
                distanceText = distanceText,
                timeText = timeText,
                isCompleted = isCompleted,
                isActive = false
            )
        }

        if (items.isEmpty()) return emptyList()
        val activeIndex = items.indexOfFirst { !it.isCompleted }
        return items.mapIndexed { index, item ->
            if (activeIndex != -1 && index == activeIndex) item.copy(isActive = true) else item
        }
    }

    private fun buildIntermediateStopsStatusText(items: List<IntermediateStopStatusItem>): String {
        if (items.isEmpty()) return ""
        val parts = items.map { "${it.order}. Ara durak: ${it.distanceText} / ${it.timeText}" }
        return "Ara duraklar (${items.size}): ${parts.joinToString("  •  ")}"
    }



    init {
        vectorDataSourceMarker = LocalVectorDataSource(EPSG4326())
        vectorLayerMarker = VectorLayer(vectorDataSourceMarker)
    }

    @SuppressLint("MissingPermission")
    fun navigationCreate(
        mapView: MapView,
        start: MapPos,
        end: MapPos,
        isOffline: Boolean,
        locationSource: GPSLocationSource,
        mapViewModel: MapViewModel,
        mapSettingsViewModel: MapSettingsViewModel,
        showAlternativeRoutes: Boolean = true,
        // false: rota önizlemesi açılmadan navigasyon hemen başlatılacak (doğrudan Başlat).
        // Önizleme kamerası (kuşbakışı + gecikmeli rota kadrajı) bu durumda uygulanmaz;
        // aksi halde navigasyonun takip kamerası başladıktan sonra tetiklenip onunla çakışır.
        applyPreviewCamera: Boolean = true
    ): NavigationResult? {
        _previewTrafficLevel.value = RouteTrafficLevel.UNKNOWN
        _previewTrafficResult.value = null
        invalidateRoutePreparation()
        this.mapView = mapView
        this.locationSource = locationSource
        lastLocation = Location().apply { coordinate = start }
        lastRouteEnd = end
        lastRouteIsOffline = isOffline
        lastRouteSettingsViewModel = mapSettingsViewModel


        installNavigationMapEventHandler(mapView, locationSource, mapViewModel, mapSettingsViewModel)

        addLocationSourceToMap(mapView)
        initializeSnapLocationProxy(mapViewModel)
        bundle = getNavigationBundle(
            isOffline = isOffline,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel,
            routeLineWidth = if (mapViewModel.isRoutingStarted.value) 16f else 8f,
            showAlternativeRoutes = showAlternativeRoutes
        )

        bundle!!.setBackOffsetDeg(0.0)//1 metre olarak veriliyor
        // Radars and corridors on the route come with bundle.layers (SDK map overlay). The tile
        // layers are not added here: their icons are outside the overlay's overlap handling.
        addNavigationToMapLayers(mapView, end, mapViewModel)

        navigationResults = try {
            if (isOffline) {
                bundle?.startOfflineNavigation(start, end)
            } else {
                bundle?.startNavigation(start, end)
            }
        } catch (e: Exception) {
            handleNavigationStartFailure(e, isOffline, mapViewModel)
            return null
        }
        logNavResultsSummary("navigationCreate", navigationResults)
        selectedNavigationResult = run {
            val results = navigationResults
            if (results != null && results.size() > 0) results.get(0) else null
        }  // başlangıçta ilk rota seçili
        mapViewModel.favoriteAlternativeState.value = 0
        if (selectedNavigationResult != null) {
            bundle?.setActiveNavigationResult(0)
        }
        if (!showAlternativeRoutes) {
            removeAlternativeRoutePopups(selectedIndex = 0)
        }
        logNavResult("navigationCreate.selected", selectedNavigationResult)
        updateTollRoadPopupState(mapViewModel, selectedNavigationResult)
        selectedNavigationResult?.let { result ->
            val price = result.getPrice()
            Log.d(TAG, "selectedRoutePrice initial price=$price")
        }

        // AA katman işleri AA sınıfında yönetilecek


        if (selectedNavigationResult == null || selectedNavigationResult!!.points.isEmpty) {
            logNavResult("navigationCreate.invalid", selectedNavigationResult)
            Log.e(TAG, "=== ROTA HATASI - İSTEK DETAYLARI ===")
            Log.e(TAG, "Offline: $isOffline")
            Log.e(TAG, "Araç Tipi: ${mapSettingsViewModel.vehicleType.value} (0=Car, 1=Truck, 2=Pedestrian)")
            Log.e(TAG, "Otoyoldan Kaçın: ${mapSettingsViewModel.avoidHighway.value}")
            Log.e(TAG, "Ücretli Yoldan Kaçın: ${mapSettingsViewModel.avoidTollRoad.value}")
            Log.e(TAG, "Özel Yoldan Kaçın: ${mapSettingsViewModel.avoidPrivateRoad.value}")
            Log.e(TAG, "Feribot Kullan: ${mapSettingsViewModel.useFerry.value}")
            Log.e(TAG, "Canlı Trafik Katmanı: ${mapSettingsViewModel.liveTraffic.value}")
            Log.e(TAG, "Rota Trafik: ${mapSettingsViewModel.routeTraffic.value}")
            Log.e(TAG, "Alternatif Rota: ${mapSettingsViewModel.alternativeRoute.value}")
            Log.e(TAG, "=== ROTA HATASI SONU ===")
            CrashlyticsReporter.reportRouteError(
                throwable = IllegalStateException("Route result null or empty points"),
                routeType = vehicleTypeToRouteString(mapSettingsViewModel.vehicleType.value),
                navigationState = if (isOffline) "offline" else "online",
                androidAutoActive = mapViewModel.isCarMode.value
            )
            mapViewModel.isLoading.value = false
            show(
                MyApplication.instance,
                MyApplication.instance.getString(R.string.txt_error_route),
                Toast.LENGTH_LONG
            )
            vectorDataSourceMarker.clear()
            return selectedNavigationResult
        }

        // Ara durakları rotaya snap et
        selectedNavigationResult?.let { result: NavigationResult ->
            snapIntermediateStopsToRoute(mapViewModel, result.points)
        }

        mapViewModel.totalDistance.value =
            formatRemainingDistance(selectedNavigationResult?.totalDistance)
        
        if (applyPreviewCamera) {
            mapView.apply {
                isDeviceOrientationFocused = false
            }
        
            mapView.setMapRotation(0f, 0.3f)
            mapView.setTilt(90f, 0.3f)
        
            CoroutineScope(Dispatchers.Main).launch {
                delay(350)
            
                val points = selectedNavigationResult!!.points
                if (points.size() > 0) {
                    val density = mapView.context.resources.displayMetrics.density
                    val edgePaddingPx = (32f * density).roundToInt()
                    val topPaddingPx = (12f * density).roundToInt()
                    val bottomPaddingPx = (8f * density).roundToInt()
                    // Sheet height zaten ara durakları içeriyor, ekstra padding gerekmiyor
                    val rawSheetHeightPx = (mapViewModel.sheetHeight.value.value * density).roundToInt()
                    val isLandscape =
                        mapView.context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                    val maxObstructionPx = if (isLandscape && mapView.height > 0) {
                        (mapView.height * 0.40f).roundToInt()
                    } else {
                        rawSheetHeightPx
                    }
                    val bottomObstructionPx =
                        if (isLandscape) rawSheetHeightPx.coerceAtMost(maxObstructionPx) else rawSheetHeightPx

                    mapView.fitRouteOnMapSafeAdaptive(
                        points,
                        edgePaddingPx = edgePaddingPx,
                        topPaddingPx = topPaddingPx,
                        bottomPaddingPx = bottomPaddingPx,
                        bottomObstructionPx = bottomObstructionPx
                    )
                } else {
                    mapView.fitRouteOnMapSafeAdaptive(selectedNavigationResult!!.points)
                }
            }
        }

        setupRouteClickListener(mapViewModel)
        generateLineStringFromNavigationPoints(mapSettingsViewModel)
        return selectedNavigationResult
    }

    private fun installNavigationMapEventHandler(
        mapView: MapView,
        locationSource: GPSLocationSource,
        mapViewModel: MapViewModel,
        mapSettingsViewModel: MapSettingsViewModel
    ) {
        navigationMapEventHandler?.let { mapView.events().remove(it) }
        navigationMapEventHandler = object : MapEventDispatcher.Handler() {
            override fun onMapClicked(mapClickInfo: MapClickInfo): Boolean {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementCallout.close()
                }
                if (mapSettingsViewModel.developerMode) {
                    locationSource.stopLocationUpdates()
                    locationSource.sendMockLocation(mapClickInfo.clickPos)
                    return true
                }
                return false
            }

            override fun onMapInteraction(mapInteractionInfo: MapInteractionInfo) {
                if (mapInteractionInfo.isPanAction || mapInteractionInfo.isZoomAction) {
                    mapViewModel.runtime.mapView?.isDeviceOrientationFocused = false
                    mapViewModel.isDeviceOrientationFocused.value = false
                    mapView.isDeviceOrientationFocused = false

                    if (mapInteractionInfo.isZoomAction && mapViewModel.isRouting.value) {
                        refreshTollRoadPopups(mapViewModel)
                    }
                }
            }
        }
        mapView.events().add(navigationMapEventHandler!!)
    }

    private fun removeAlternativeRoutePopups(selectedIndex: Int) {
        val navLayers = bundle?.layers ?: return
        var removed = 0
        for (i in 0 until navLayers.size()) {
            val dataSource = (navLayers.get(i.toInt()) as? VectorLayer)?.dataSource as? LocalVectorDataSource ?: continue
            val elements = dataSource.all
            for (j in 0 until elements.size()) {
                val element = elements.get(j.toInt())
                if (element !is BalloonPopup && element !is CustomPopup) continue
                // Driver alert ikonlari da BalloonPopup'tir; rota secimiyle ilgisi yok.
                if (element.containsMetaDataKey("driver_alert")) continue
                val routeIndex = element.getMetaDataElement("segment_index")?.getString()?.toIntOrNull() ?: continue
                if (routeIndex != selectedIndex && dataSource.remove(element)) removed++
            }
        }
        Log.d(TAG, "removeAlternativeRoutePopups: removed=$removed")
    }

    private fun handleNavigationStartFailure(
        throwable: Exception,
        isOffline: Boolean,
        mapViewModel: MapViewModel
    ) {
        bundle?.let { mapViewModel.routeTolls.unbind(it) }
        Log.e(TAG, "Navigation start failed (offline=$isOffline)", throwable)
        CrashlyticsReporter.reportRouteError(
            throwable = throwable,
            routeType = vehicleTypeToRouteString(lastRouteSettingsViewModel?.vehicleType?.value),
            navigationState = if (isOffline) "offline" else "online",
            androidAutoActive = mapViewModel.isCarMode.value
        )
        val messageRes = if (isOffline && throwable.message?.contains("No suitable edges", ignoreCase = true) == true) {
            R.string.txt_error_offline_no_edge
        } else {
            R.string.txt_error_route
        }
        show(
            MyApplication.instance.applicationContext,
            MyApplication.instance.getString(messageRes),
            Toast.LENGTH_LONG
        )
        mapViewModel.updateLoadingState(false)
        mapViewModel.updateRoutingState(false)
        vectorDataSourceMarker.clear()
    }

    private fun updateTollRoadPopupState(mapViewModel: MapViewModel, route: NavigationResult?) {
        if ((route as? com.basarsoft.yolbil.routing.YolbilNavigationResult)?.gatewayRouteFeatureJson?.isNotBlank() == true) {
            // Gateway toll-match uses independent state/overlay; legacy getters are not its data source.
            mapViewModel.updateTollRoadPopupInfos(emptyList())
            passedTollPopupIndices.clear()
            return
        }
        mapViewModel.updateTollRoadPopupInfos(extractTollRoadPopupInfos(route))
        passedTollPopupIndices.clear()
    }

    private fun extractTollRoadPopupInfos(route: NavigationResult?): List<TollRoadPopupInfo> {
        if (route == null) return emptyList()

        val rawItems = runCatching {
            val getter = route.javaClass.methods.firstOrNull {
                it.parameterCount == 0 && (
                    it.name.equals("getTollRoadPriceInfo", ignoreCase = true) ||
                        it.name.equals("getTollRoadPrices", ignoreCase = true)
                    )
            }
            getter?.invoke(route)
                ?: route.javaClass.declaredFields.firstOrNull {
                    it.name.equals("tollRoadPriceInfo", ignoreCase = true)
                }?.let { field ->
                    field.isAccessible = true
                    field.get(route)
                }
        }.getOrNull() ?: return emptyList()

        return asIterable(rawItems).flatMap { item ->
            val entry = readStringValue(item, "entry")
            val exit = readStringValue(item, "exit")
            val price = readDoubleValue(item, "price") ?: return@flatMap emptyList()
            val entryLat = readDoubleValue(item, "entryLat")
            val entryLng = readDoubleValue(item, "entryLng")
            val exitLat = readDoubleValue(item, "exitLat")
            val exitLng = readDoubleValue(item, "exitLng")
            if (price <= 0.0) return@flatMap emptyList()

            val popupItems = mutableListOf<TollRoadPopupInfo>()

            if (entryLat != null && entryLng != null) {
                popupItems.add(
                    TollRoadPopupInfo(
                        pointType = TollRoadPopupInfo.PointType.ENTRY,
                        entry = entry,
                        exit = exit,
                        price = price,
                        popupLat = entryLat,
                        popupLng = entryLng,
                        entryLat = entryLat,
                        entryLng = entryLng,
                        exitLat = exitLat,
                        exitLng = exitLng
                    )
                )
            }

            val hasDistinctExitPoint =
                exitLat != null && exitLng != null &&
                    (entryLat == null || entryLng == null || entryLat != exitLat || entryLng != exitLng)

            if (hasDistinctExitPoint) {
                popupItems.add(
                    TollRoadPopupInfo(
                        pointType = TollRoadPopupInfo.PointType.EXIT,
                        entry = entry,
                        exit = exit,
                        price = price,
                        popupLat = exitLat!!,
                        popupLng = exitLng!!,
                        entryLat = entryLat,
                        entryLng = entryLng,
                        exitLat = exitLat,
                        exitLng = exitLng
                    )
                )
            }

            popupItems
        }
    }

    private fun asIterable(rawItems: Any): Iterable<Any?> {
        return when (rawItems) {
            is Iterable<*> -> rawItems
            is Array<*> -> rawItems.asIterable()
            else -> {
                val sizeMethod = rawItems.javaClass.methods.firstOrNull {
                    it.parameterCount == 0 && it.name.equals("size", ignoreCase = true)
                }
                val getMethod = rawItems.javaClass.methods.firstOrNull {
                    it.parameterCount == 1 && it.name.equals("get", ignoreCase = true)
                }
                val size = (sizeMethod?.invoke(rawItems) as? Number)?.toInt() ?: 0
                if (getMethod == null || size <= 0) emptyList()
                else List(size) { index -> runCatching { getMethod.invoke(rawItems, index) }.getOrNull() }
            }
        }
    }

    private fun readStringValue(source: Any?, key: String): String? {
        val value = readAnyValue(source, key) ?: return null
        return value.toString()
    }

    private fun readDoubleValue(source: Any?, key: String): Double? {
        val value = readAnyValue(source, key) ?: return null
        return when (value) {
            is Number -> value.toDouble()
            is String -> value.toDoubleOrNull()
            else -> null
        }
    }

    private fun readAnyValue(source: Any?, key: String): Any? {
        if (source == null) return null
        if (source is Map<*, *>) {
            val entry = source.entries.firstOrNull { it.key?.toString().equals(key, ignoreCase = true) }
            return entry?.value
        }

        source.javaClass.methods.firstOrNull {
            it.parameterCount == 0 && (
                it.name.equals("get${key.replaceFirstChar(Char::titlecaseChar)}", ignoreCase = true) ||
                    it.name.equals(key, ignoreCase = true)
                )
        }?.let { method ->
            return runCatching { method.invoke(source) }.getOrNull()
        }

        source.javaClass.declaredFields.firstOrNull { it.name.equals(key, ignoreCase = true) }?.let { field ->
            field.isAccessible = true
            return runCatching { field.get(source) }.getOrNull()
        }

        return null
    }

    private fun logNavResult(source: String, navResult: NavigationResult?) {
        if (navResult == null) {
            Log.w(TAG, "NavResult[$source]: null")
            return
        }
        val pointsCount = navResult.points.size().toInt()
        val instructionsCount = navResult.instructions?.size()?.toInt() ?: 0
        Log.d(
            TAG,
            "NavResult[$source]: distance=${navResult.totalDistance}m, duration=${navResult.totalTime}s, points=$pointsCount, instructions=$instructionsCount, fuel=${navResult.getFuelUsed()}, price=${navResult.getPrice()}"
        )
    }

    private fun logNavResultsSummary(source: String, results: NavigationResultVector?) {
        if (results == null) {
            Log.w(TAG, "NavResult[$source]: results=null")
            return
        }
        val count = results.size().toInt()
        Log.d(TAG, "NavResult[$source]: resultsCount=$count")
        for (i in 0 until count) {
            logNavResult("$source#$i", results.get(i))
        }
    }


    private fun refreshTollRoadPopups(mapViewModel: MapViewModel) {
        clearTollCustomPopups(mapViewModel.runtime.customPopupDataSource)
        addTollRoadPopups(mapViewModel)
    }

    private fun addTollRoadPopups(mapViewModel: MapViewModel) {
        val tollItems = mapViewModel.tollRoadPopupInfos.filterIndexed { index, _ ->
            index !in passedTollPopupIndices
        }
        if (tollItems.isEmpty()) {
            clearTollCustomPopups(mapViewModel.runtime.customPopupDataSource)
            return
        }
        addTollCustomPopups(
            context = MyApplication.instance.applicationContext,
            dataSource = mapViewModel.runtime.customPopupDataSource,
            items = tollItems,
            zoom = mapView?.zoom ?: 18f
        )
    }

    private fun updatePassedTollPopups(mapViewModel: MapViewModel, currentCoordinate: MapPos?) {
        val current = currentCoordinate ?: return
        if (mapViewModel.tollRoadPopupInfos.isEmpty()) return

        var changed = false
        mapViewModel.tollRoadPopupInfos.forEachIndexed { index, item ->
            if (index in passedTollPopupIndices) return@forEachIndexed
            val lon = item.popupLongitude()
            val lat = item.popupLatitude()
            val distanceMeters = haversineMeters(current.y, current.x, lat, lon)
            if (distanceMeters <= 45.0) {
                passedTollPopupIndices.add(index)
                changed = true
            }
        }

        if (changed) {
            refreshTollRoadPopups(mapViewModel)
        }
    }

    private fun selectRouteByIndex(idx: Int, mapViewModel: MapViewModel): Boolean {
        if (mapViewModel.isRoutingStarted.value) return false
        val mapSettingsViewModel = lastRouteSettingsViewModel ?: return false
        val newResult = navigationResults?.get(idx) ?: return false
        invalidateRoutePreparation()
        selectedNavigationResult = newResult
        logNavResult("selectRouteByIndex.$idx", newResult)

        bundle?.setActiveNavigationResult(idx)

        val info = ConverterUtils.navigationConverter(newResult, mapSettingsViewModel)
        mapViewModel.favoriteAlternativeState.value = idx
        mapViewModel.totalDistance.value = info.distance.toString()
        mapViewModel.totalTime.value = info.time.toString()
        mapViewModel.arrivalTime.value = info.arrivalTime.toString()
        val sdkFuelUsed = newResult.getFuelUsed()
        if (sdkFuelUsed > 0.0) {
            mapViewModel.totalFuelConsumption.value = String.format("%.1f L", sdkFuelUsed)
            mapViewModel.fuelTypeStr.value = when (mapSettingsViewModel.fuelType.value) {
                0 -> "Dizel"
                1 -> "Benzin"
                2 -> "LPG"
                else -> ""
            }
        } else {
            mapViewModel.totalFuelConsumption.value = ""
            mapViewModel.fuelTypeStr.value = ""
        }
        updateTollRoadPopupState(mapViewModel, newResult)
        Log.d(TAG, "selectedRoutePrice routeIndex=$idx price=${newResult.getPrice()}")
        routeLines.clear()
        return true
    }



    private fun setupRouteClickListener(mapViewModel: MapViewModel) {
        // Ortak mantık: Popup veya Line tıklandığında metaData["segment_index"] kullan
        val commonListener = object : VectorElementEventListener() {
            override fun onVectorElementClicked(clickInfo: VectorElementClickInfo): Boolean {
                if (mapViewModel.isRoutingStarted.value) return false

                val element = clickInfo.vectorElement
                if (element !is Line && element !is BalloonPopup && element !is CustomPopup) return false

                val idx = element.getMetaDataElement("segment_index")?.getString()?.toIntOrNull()
                return if (idx != null) selectRouteByIndex(idx, mapViewModel) else false
            }
        }

         mapViewModel.runtime.poiBalloonPopupVectorLayerMarker?.setVectorElementEventListener(commonListener)
         bundle?.navigationLayer?.setVectorElementEventListener(commonListener)


        val navLayers = bundle?.layers
        // Radar/corridor overlay layers handle their own marker taps (SpeedEnforcementController).
        val enforcementLayers = runCatching { bundle?.speedEnforcementMapLayers }.getOrNull()
            ?.let { vector -> (0 until vector.size().toInt()).map { vector.get(it) } }.orEmpty()
        if (navLayers != null) {
            for (i in 0 until navLayers.size()) {
                val layer = navLayers.get(i.toInt())
                // SDK'nın kendi dinleyicisi olan katman (trafik olayı balonu dokunuşu) ezilmez.
                val existing = (layer as? VectorLayer)?.vectorElementEventListener
                if (existing != null && existing.javaClass.name.startsWith("com.basarsoft.yolbil.")) continue
                if (layer is VectorLayer && enforcementLayers.none { it == layer }) {
                    layer.setVectorElementEventListener(object : VectorElementEventListener() {
                        override fun onVectorElementClicked(clickInfo: VectorElementClickInfo): Boolean {
                            if (mapViewModel.isRoutingStarted.value) return false
                            val el = clickInfo.vectorElement
                            if (el !is Line && el !is BalloonPopup && el !is CustomPopup) return false

                             if (el is Line && el.getMetaDataElement("segment_index") == null) {
                                runCatching { el.setMetaDataElement("segment_index", Variant(i.toLong())) }
                            }

                            val idx = el.getMetaDataElement("segment_index")?.getString()?.toIntOrNull()
                            return if (idx != null) selectRouteByIndex(idx, mapViewModel) else false
                        }
                    })
                }
            }
        }
    }



    fun acceptBetterRoute(): Boolean =
        runCatching { bundle?.acceptBetterRoute() ?: false }
            .onSuccess { Log.i(TAG, "acceptBetterRoute: accepted=$it") }
            .getOrDefault(false)

    fun dismissBetterRoute(): Boolean {
        val dismissed = runCatching { bundle?.dismissBetterRoute() ?: false }
            .getOrDefault(false)
        BetterRoutePromptState.hide()
        Log.i(TAG, "dismissBetterRoute: dismissed=$dismissed")
        return dismissed
    }

    suspend fun startNavigation(mapViewModel: MapViewModel, mapSettingsViewModel: MapSettingsViewModel): Boolean {
        if (!prepareSelectedRoute(mapViewModel)) return false
        mapViewModel.runtime.balloonPopupDataSource!!.clear()
        if (selectedNavigationResult != null && mapView != null) {
            val selectedResult = selectedNavigationResult ?: return false
            val activeMapView = mapView ?: return false

            // Telefon rota onizlemesi 8f kalir. Navigasyon baslarken mevcut rota sonucunu
            // yeniden istemeden bundle'i 16f aktif navigasyon stiliyle yenileriz.
            val previewBundle = bundle
            detachNavigationLayersFromMapUnsafe(activeMapView)
            val previousRestartState = restartInProgress
            restartInProgress = true
            try {
                runCatching { previewBundle?.stopNavigation() }
            } finally {
                restartInProgress = previousRestartState
            }
            bundle = getNavigationBundle(
                isOffline = lastRouteIsOffline,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                routeLineWidth = 16f
            )
            addNavigationToMapLayers(
                activeMapView,
                lastRouteEnd ?: selectedResult.points.get(0),
                mapViewModel
            )
            runCatching { snapLocationSourceProxy?.setRoutingPoints(selectedResult.points) }

            resetRouteProgressRemainingInfoState()
            bundle?.beginNavigation(selectedResult)
            if (mapSettingsViewModel.routeProgressRemainingInfoEnabled.value) {
                Log.d(TAG, "remainingInfo start source=WAIT_ROUTE_PROGRESS enabled=true")
                updateRemainingRouteInfo(
                    selectedResult.totalDistance,
                    selectedResult.totalTime,
                    mapViewModel
                )
            } else {
                Log.d(TAG, "remainingInfo start source=SDK_COMMAND enabled=false")
            }
            mapView?.apply {
                setFollowBlueDot(true, 20f, 1f)
            }
            mapViewModel.isDeviceOrientationFocused.value = true
            mapViewModel.runtime.lastFocusedCoordinate = lastLocation?.coordinate


            locationSource?.addListener(object : LocationListener() {
                override fun onLocationChange(location: Location) {
                    try {
                        // Navigasyon artık aktif değilse harita odağını değiştirme
                        if (!mapViewModel.isRoutingStarted.value) return

                    // lastLocation'ı güncelle
                    lastLocation = location
                    updatePassedTollPopups(mapViewModel, location.coordinate)
                    val displaySpeed = if (simulationRunning) {
                        getCurrentSimulationSpeedKmh()
                    } else {
                        updateFilteredSpeed(location.speed).roundToInt()
                    }
                   // bundle!!.incompletedPointsGeoJSON
                   // bundle!!.incompletedPointsLineString
                   // Log.w(TAG,  bundle!!.incompletedPointsEncodedPolyline)

                        mapView?.apply {
                        if (mapViewModel.isRouteOverview.value) {
                            mapSettingsViewModel.updateCurrentSpeed(displaySpeed)
                            return@apply
                        }
                        if (isDeviceOrientationFocused) {
                            setMapRotation( (snapLocationSourceProxy!!.getLastLocation().getDirection()
                                .toFloat()), 0.6F);
                            mapViewModel.runtime.lastFocusedCoordinate = snapLocationSourceProxy!!.getShiftedCoordinate()
                            if (mapViewModel.isInPipMode.value) {
                                setZoom(16f, 0.3f)
                                setTilt(80f, 0.3f)
                            } else {
                                applyPhoneNavigationCamera(mapViewModel)
                            }
                        }
                        mapSettingsViewModel.updateCurrentSpeed(displaySpeed)
                        }
                    } catch (t: Throwable) {
                        Log.e(TAG, "Phone navigation progress update failed", t)
                        CrashlyticsReporter.reportRouteError(
                            throwable = t,
                            routeType = vehicleTypeToRouteString(mapSettingsViewModel.vehicleType.value),
                            navigationState = "progress",
                            androidAutoActive = mapViewModel.isCarMode.value
                        )
                    }
                }
            })
            isNavigationActive = true
            return true
        }
        return false
    }


    suspend fun startExistingNavigation(
        result: NavigationResult,
        end: MapPos,
        isOffline: Boolean,
        mapView: MapView,
        locationSource: GPSLocationSource,
        mapViewModel: MapViewModel,
        mapSettingsViewModel: MapSettingsViewModel
    ): Boolean {
        if (result.points.isEmpty) return false

        val previousRestartState = restartInProgress
        restartInProgress = true
        try {
            stopNavigationSilent()
        } finally {
            restartInProgress = previousRestartState
        }
        clearNavigationBundleReferences()

        this.mapView = mapView
        this.locationSource = locationSource
        AppSession.getLastKnowLocation()?.let { lastLocation = Location().apply { coordinate = it } }
        lastRouteEnd = end
        lastRouteIsOffline = isOffline
        lastRouteSettingsViewModel = mapSettingsViewModel

        installNavigationMapEventHandler(mapView, locationSource, mapViewModel, mapSettingsViewModel)
        addLocationSourceToMap(mapView)
        initializeSnapLocationProxy(mapViewModel)
        bundle = getNavigationBundle(
            isOffline = isOffline,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel,
            routeLineWidth = 16f
        )
        selectedNavigationResult = result
        snapIntermediateStopsToRoute(mapViewModel, result.points)
        updateTollRoadPopupState(mapViewModel, result)
        refreshTollRoadPopups(mapViewModel)
        val started = startNavigation(mapViewModel, mapSettingsViewModel)
        if (started) {
            selectedNavigationResult?.let { active ->
                mapViewModel.runtime.navigationResult = active
                val instructions = active.instructions
                mapViewModel.updateStaticManifestCurrentIndex(
                    if (instructions != null && instructions.size() > 0) 0 else null
                )
            }
        }
        return started
    }

    data class LL(val lon: Double, val lat: Double)

    // 🔹 İki nokta arasındaki mesafeyi (metre) haversine formülü ile hesaplar
    internal fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val R = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = kotlin.math.sin(dLat / 2).let { s1 ->
            s1 * s1 + kotlin.math.cos(Math.toRadians(lat1)) *
                    kotlin.math.cos(Math.toRadians(lat2)) *
                    kotlin.math.sin(dLon / 2).let { s2 -> s2 * s2 }
        }
        val c = 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
        return R * c
    }

    // 🔹 Great-circle interpolasyonu ile iki nokta arasında f oranında ara nokta bulur
    private fun gcInterpolate(lon1: Double, lat1: Double, lon2: Double, lat2: Double, f: Double): LL {
        val φ1 = Math.toRadians(lat1); val λ1 = Math.toRadians(lon1)
        val φ2 = Math.toRadians(lat2); val λ2 = Math.toRadians(lon2)
        val sinφ1 = kotlin.math.sin(φ1); val cosφ1 = kotlin.math.cos(φ1)
        val sinφ2 = kotlin.math.sin(φ2); val cosφ2 = kotlin.math.cos(φ2)
        val Δ = 2 * kotlin.math.asin(
            kotlin.math.sqrt(
                kotlin.math.sin((φ2 - φ1) / 2).let { s -> s * s } +
                        kotlin.math.cos(φ1) * kotlin.math.cos(φ2) *
                        kotlin.math.sin((λ2 - λ1) / 2).let { s -> s * s }
            )
        )
        if (Δ == 0.0) return LL(lon1, lat1)
        val A = kotlin.math.sin((1 - f) * Δ) / kotlin.math.sin(Δ)
        val B = kotlin.math.sin(f * Δ) / kotlin.math.sin(Δ)
        val x = A * cosφ1 * kotlin.math.cos(λ1) + B * cosφ2 * kotlin.math.cos(λ2)
        val y = A * cosφ1 * kotlin.math.sin(λ1) + B * cosφ2 * kotlin.math.sin(λ2)
        val z = A * sinφ1 + B * sinφ2
        val φ = kotlin.math.atan2(z, kotlin.math.sqrt(x * x + y * y))
        val λ = kotlin.math.atan2(y, x)
        return LL(Math.toDegrees(λ), Math.toDegrees(φ))
    }

    // 🔹 Polyline’ı verilen metre aralığında yeniden örnekler
    private fun resamplePolylineWgs84(points: List<MapPos>, spacingMeters: Double): List<MapPos> {
        if (points.size < 2) return points
        val out = ArrayList<MapPos>()
        var prev = points.first()
        out.add(prev)
        var acc = 0.0
        var nextTarget = spacingMeters
        for (i in 0 until points.size - 1) {
            val a = prev
            val b = points[i + 1]
            var segLen = haversineMeters(a.y, a.x, b.y, b.x)
            var start = a
            while (acc + segLen >= nextTarget) {
                val remain = nextTarget - acc
                val f = (remain / segLen).coerceIn(0.0, 1.0)
                val ll = gcInterpolate(start.x, start.y, b.x, b.y, f)
                val np = MapPos(ll.lon, ll.lat)
                out.add(np)
                start = np
                segLen = haversineMeters(start.y, start.x, b.y, b.x)
                acc = nextTarget
                nextTarget += spacingMeters
            }
            acc += segLen
            prev = b
        }
        if (out.last().x != points.last().x || out.last().y != points.last().y) {
            out.add(points.last())
        }
        return out
    }

    // 🔹 Rota simülasyonu
    fun simulateRoute(
        mapViewModel: MapViewModel,
        speedKmh: Double = 82.0,        // hız (km/h)
        stepDelayMillis: Long = 1000L   // adım süresi (ms)
    ) {
        if (simulationRunning) {
            Log.w(TAG, "simulateRoute: Simulation already running")
            return
        }

        val rawPoints = selectedNavigationResult?.points
        if (rawPoints == null || rawPoints.size().toInt() == 0) {
            Log.w(TAG, "simulateRoute: No navigation result to simulate")
            return
        }

        // 🔹 MapPosVector → Kotlin List<MapPos> dönüşümü
        val pointList: List<MapPos> = (0 until rawPoints.size().toInt()).map { i -> rawPoints.get(i) }

        simulationBaseSpeedKmh = speedKmh.coerceAtLeast(1.0)

        // 🔹 hız → m/s
        val speedMps = speedKmh * 1000.0 / 3600.0
        // 🔹 bir adımda gidilecek mesafe
        val spacingMeters = speedMps * (stepDelayMillis / 1000.0)

        Log.d(TAG, "simulateRoute: speed=$speedKmh km/h, spacing=$spacingMeters m")

        // 🔹 Polyline’ı yeniden örnekle
        val resampled = resamplePolylineWgs84(pointList, spacingMeters)

        simulationSpeedMultiplier = 1.0
        simulationRunning = true
        mapViewModel.updateSimulationRunning(true)
        LocationTrackingService.simulationMode = true

        runCatching { mapViewModel.runtime.gpsLocationSource?.stopLocationUpdates() }
        runCatching { mapViewModel.runtime.locationUtils?.stopLocationUpdates() }
        runCatching { locationSource?.stopLocationUpdates() }

        simulationJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                withContext(Dispatchers.Main) { ensureDeviceOrientationFocus(mapViewModel) }

                // Debug test aid: start where the emulator GPS was placed (adb emu geo fix) if on route.
                var pointIndex = if (BuildConfig.DEBUG) debugSimulationStartIndex(resampled) else 0
                var pointFraction = 0.0
                simulationPoints = resampled
                simulationPointIndex = pointIndex
                pendingSimulationJump.set(-1)
                simulationJumping = false
                locationSource?.sendMockLocation(resampled[pointIndex])
                while (isActive && pointIndex + 1 < resampled.size) {
                    delay(stepDelayMillis)
                    if (BuildConfig.DEBUG) debugSimulationDetourMeters()?.let { meters ->
                        // Leave the route sideways for a while so navigation recalculates, then come back.
                        val from = resampled[pointIndex]
                        val to = resampled[minOf(pointIndex + 1, resampled.size - 1)]
                        val dx = (to.x - from.x) * kotlin.math.cos(Math.toRadians(from.y))
                        val dy = to.y - from.y
                        val len = kotlin.math.hypot(dx, dy).takeIf { it > 0 } ?: 1.0
                        val offsetDeg = meters / 111_320.0
                        repeat(20) { step ->
                            if (!isActive) return@repeat
                            val index = minOf(pointIndex + step, resampled.size - 1)
                            val p = resampled[index]
                            val lon = p.x + (-dy / len) * offsetDeg / kotlin.math.cos(Math.toRadians(p.y))
                            val lat = p.y + (dx / len) * offsetDeg
                            locationSource?.sendMockLocation(MapPos(lon, lat))
                            delay(stepDelayMillis)
                        }
                        pointIndex = minOf(pointIndex + 20, resampled.size - 2)
                        pointFraction = 0.0
                        Log.d(TAG, "simulateRoute: debug detour of ${meters.toInt()} m finished at point $pointIndex")
                    }
                    val requested = pendingSimulationJump.getAndSet(-1).takeIf { it in resampled.indices }
                    (requested ?: if (BuildConfig.DEBUG) debugSimulationJumpIndex(resampled) else null)?.let { target ->
                        // Fast-forward instead of teleporting: the route drawer only searches a few
                        // route points ahead, so a jump would leave the completed line behind.
                        val chunk = maxOf(1, (150.0 / spacingMeters).toInt())
                        var steps = 0
                        simulationJumping = true
                        while (isActive && pointIndex != target) {
                            steps++
                            pointIndex = if (target > pointIndex) minOf(target, pointIndex + chunk) else maxOf(target, pointIndex - chunk)
                            simulationPointIndex = pointIndex
                            locationSource?.sendMockLocation(resampled[pointIndex])
                            delay(10)
                        }
                        // The blue dot learnt a huge speed from those samples: bring it back down the same way,
                        // or the arrow runs hundreds of metres ahead of the real position.
                        repeat(steps) {
                            locationSource?.sendMockLocation(resampled[pointIndex])
                            delay(10)
                        }
                        simulationJumping = false
                        pointFraction = 0.0
                    }
                    pointFraction += simulationSpeedMultiplier
                    while (pointFraction >= 1.0 && pointIndex + 1 < resampled.size) {
                        pointFraction -= 1.0
                        pointIndex++
                    }
                    simulationPointIndex = pointIndex
                    if (pointIndex + 1 >= resampled.size) {
                        locationSource?.sendMockLocation(resampled.last())
                        break
                    }
                    val from = resampled[pointIndex]
                    val to = resampled[pointIndex + 1]
                    val interpolated = gcInterpolate(
                        from.x, from.y, to.x, to.y, pointFraction.coerceIn(0.0, 1.0)
                    )
                    locationSource?.sendMockLocation(MapPos(interpolated.lon, interpolated.lat))
                }
            } finally {
                withContext(NonCancellable + Dispatchers.Main) {
                    finishSimulation(mapViewModel)
                }
            }
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun debugSimulationStartIndex(points: List<MapPos>): Int {
        val manager = MyApplication.instance.getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
            ?: return 0
        val last = runCatching { manager.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER) }.getOrNull() ?: return 0
        var best = 0
        var bestDistance = Double.MAX_VALUE
        points.forEachIndexed { index, point ->
            val distance = haversineMeters(last.latitude, last.longitude, point.y, point.x)
            if (distance < bestDistance) { bestDistance = distance; best = index }
        }
        if (bestDistance > 200.0 || best + 1 >= points.size) return 0
        Log.d(TAG, "simulateRoute: debug start at point $best (${bestDistance.toInt()} m from emulator GPS)")
        return best
    }

    /**
     * Debug test aid for real devices: `adb shell "echo lon,lat > /sdcard/Android/data/<pkg>/files/sim_jump.txt"`
     * moves the running simulation to the nearest route point (within 500 m). The file is consumed.
     */
    /** Debug aid: `detour,<meters>` in sim_jump.txt drives beside the route for 20 s (forces a reroute). */
    private fun debugSimulationDetourMeters(): Double? {
        val file = java.io.File(MyApplication.instance.getExternalFilesDir(null) ?: return null, "sim_jump.txt")
        if (!file.exists()) return null
        val text = runCatching { file.readText().trim() }.getOrNull() ?: return null
        if (!text.startsWith("detour")) return null
        file.delete()
        return text.substringAfter(",", "250").trim().toDoubleOrNull() ?: 250.0
    }

    private fun debugSimulationJumpIndex(points: List<MapPos>): Int? {
        val file = java.io.File(MyApplication.instance.getExternalFilesDir(null) ?: return null, "sim_jump.txt")
        if (!file.exists()) return null
        val parts = runCatching { file.readText().trim().split(",").map { it.trim().toDouble() } }.getOrNull()
        file.delete()
        if (parts == null || parts.size != 2) return null
        var best = -1
        var bestDistance = Double.MAX_VALUE
        points.forEachIndexed { index, point ->
            val distance = haversineMeters(parts[1], parts[0], point.y, point.x)
            if (distance < bestDistance) { bestDistance = distance; best = index }
        }
        if (best < 0 || bestDistance > 500.0 || best + 1 >= points.size) return null
        Log.d(TAG, "simulateRoute: debug jump to point $best (${bestDistance.toInt()} m from requested position)")
        return best
    }

    /**
     * Developer aid: moves the running simulation to [beforeMeters] before the next radar on the route
     * that is further than that. False when no simulation runs or no such radar is ahead.
     */
    fun jumpBeforeNextRadar(beforeMeters: Double): Boolean {
        val points = simulationPoints
        val current = simulationPointIndex
        // A jump still running or not yet started: its position is not known here yet.
        if (!simulationRunning || simulationJumping || pendingSimulationJump.get() >= 0 ||
            current < 0 || current + 1 >= points.size) return false
        val radars = com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementUi.upcomingRadars
        Log.d(TAG, "jumpBeforeNextRadar: radars ahead ${radars.joinToString { "${it.distanceM.toInt()} m" }}")
        val radar = radars.firstOrNull { it.distanceM > beforeMeters + 50 } ?: return false
        // Route distance to point index: spacing is constant, then the nearest point to the radar
        // around that estimate (a loop of the route elsewhere must not be picked).
        val spacing = haversineMeters(points[current].y, points[current].x, points[current + 1].y, points[current + 1].x)
            .takeIf { it > 0.1 } ?: return false
        val estimate = (current + (radar.distanceM / spacing).toInt()).coerceIn(current, points.size - 1)
        val window = (200.0 / spacing).toInt().coerceAtLeast(5)
        val radarIndex = (maxOf(current, estimate - window)..minOf(points.size - 1, estimate + window))
            .minByOrNull { haversineMeters(radar.latitude, radar.longitude, points[it].y, points[it].x) } ?: estimate
        // Walk back along the route from the radar.
        var target = radarIndex
        var walked = 0.0
        while (target > current && walked < beforeMeters) {
            walked += haversineMeters(points[target - 1].y, points[target - 1].x, points[target].y, points[target].x)
            target--
        }
        if (target <= current) return false
        Log.d(TAG, "jumpBeforeNextRadar: point $current -> $target, radar ${radar.distanceM.toInt()} m ahead, ${walked.toInt()} m before it")
        pendingSimulationJump.set(target)
        return true
    }

    fun stopSimulation(
        mapViewModel: MapViewModel
    ) {
        if (!simulationRunning) {
            finishSimulation(mapViewModel)
            return
        }

        simulationJob?.cancel()
    }

    fun accelerateSimulation(): Double {
        val minSimulationMultiplier = getMinSimulationMultiplier()
        val maxSimulationMultiplier =
            (maxSimulationSpeedKmh / simulationBaseSpeedKmh).coerceAtLeast(minSimulationMultiplier)
        simulationSpeedMultiplier =
            (simulationSpeedMultiplier + simulationMultiplierStep).coerceAtMost(maxSimulationMultiplier)
        return simulationSpeedMultiplier
    }

    fun decelerateSimulation(): Double {
        simulationSpeedMultiplier =
            (simulationSpeedMultiplier - simulationMultiplierStep).coerceAtLeast(getMinSimulationMultiplier())
        return simulationSpeedMultiplier
    }

    fun getSimulationSpeedMultiplier(): Double = simulationSpeedMultiplier

    fun getCurrentSimulationSpeedKmh(): Int =
        (simulationBaseSpeedKmh * simulationSpeedMultiplier).roundToInt()

    private fun getMinSimulationMultiplier(): Double =
        (minSimulationSpeedKmh / simulationBaseSpeedKmh).coerceAtLeast(0.01)

    private fun ensureDeviceOrientationFocus(mapViewModel: MapViewModel) {
        val map = mapViewModel.runtime.mapView ?: return
        if (!map.isDeviceOrientationFocused) {
            map.setFollowBlueDot(true)
            mapViewModel.isDeviceOrientationFocused.value = true
        }
    }

    private fun finishSimulation(
        mapViewModel: MapViewModel
    ) {
        simulationJob = null
        simulationRunning = false
        simulationSpeedMultiplier = 1.0
        LocationTrackingService.simulationMode = false
        mapViewModel.updateSimulationRunning(false)

        runCatching { mapViewModel.runtime.gpsLocationSource?.startLocationUpdates() }
        runCatching { mapViewModel.runtime.locationUtils?.startLocationUpdates() }
        runCatching { locationSource?.startLocationUpdates() }

        mapView?.setFollowBlueDot(false)
        mapViewModel.isDeviceOrientationFocused.value = false

    }

    private fun addLocationSourceToMap(mapView: MapView) {
        var alreadyAdded = false
        for (i in 0 until mapView.layers.count()) {
            val layer = mapView.layers.get(i)
            if (layer is VectorLayer && layer.dataSource is BlueDotDataSource) {
                alreadyAdded = true
                break
            }
        }
        if (!alreadyAdded) {
            val blueDotDataSource = snapLocationSourceProxy?.blueDotDataSource ?: return
            val blueDotVectorLayer = VectorLayer(blueDotDataSource)
            mapView.layers.add(blueDotVectorLayer)
        }
    }

    fun initializeSnapLocationProxy(mapViewModel: MapViewModel) {
        if (snapLocationSourceProxy == null) {
            snapLocationSourceProxy = LocationSourceSnapProxy(mapViewModel.runtime.blueDotDataSource).apply {
                init()
                setMaxSnapDistanceMeter(if (recalculating) 15.0 else developerMaxSnapDistanceMeter)
            }
        }
        mapViewModel.runtime.vectorLayer?.let {
            snapLocationSourceProxy?.setRoadSnapVectorTileLayer(it)
        }
    }

    fun stopNavigation(mapViewModel: MapViewModel) {
        mapViewModel.routeTolls.unbind(bundle)
        invalidateRoutePreparation()
        mapView?.setFollowBlueDot(false)
        mapViewModel.isDeviceOrientationFocused.value = false
        bundle?.stopNavigation()
        // Başlatılmamış önizlemede SDK yaya bayrağını kapatmadığı için burada kapatılır.
        snapLocationSourceProxy?.setPedestrianRouteActive(false)
        detachNavigationLayersFromMap()
        clearNavigationBundleReferences()
        // AA durdurma AA tarafında
        snapLocationSourceProxy?.routingPoints = MapPosVector()
        clearTollCustomPopups(mapViewModel.runtime.customPopupDataSource)
    }

    private fun stopNavigationSilent() {
        // UI state değiştirmeden sadece navigasyonu durdur (recalculate restart için)
        bundle?.stopNavigation()
        detachNavigationLayersFromMap()
        snapLocationSourceProxy?.routingPoints = MapPosVector()
    }

    private fun restartNavigationWithoutCompletedStops(mapViewModel: MapViewModel) {
        val now = System.currentTimeMillis()
        if (restartInProgress) return
        if (now - lastRestartAtMs < 3000L) return
        if (mapViewModel.completedIntermediateStops.isEmpty()) return

        val mv = mapView ?: return
        val ls = locationSource ?: return
        val end = lastRouteEnd ?: return
        val settingsVm = lastRouteSettingsViewModel ?: return
        val start = snapLocationSourceProxy?.getShiftedCoordinate() ?: lastLocation?.coordinate ?: return

        restartInProgress = true
        lastRestartAtMs = now

        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            try {
                stopNavigationSilent()
                // SDK rota isteğini çağıran thread'de senkron yapar; ana thread'de
                // NetworkOnMainThreadException ile düşer (startRoute da IO'da çağırır).
                val result = withContext(Dispatchers.IO) {
                    navigationCreate(
                        mapView = mv,
                        start = start,
                        end = end,
                        isOffline = lastRouteIsOffline,
                        locationSource = ls,
                        mapViewModel = mapViewModel,
                        mapSettingsViewModel = settingsVm
                    )
                }
                if (result != null && prepareSelectedRoute(mapViewModel)) {
                    bundle?.beginNavigation(selectedNavigationResult)
                }
                // null case: navigationCreate already reported the error internally
            } catch (e: Exception) {
                Log.e(TAG, "Navigation recalculate restart failed", e)
                CrashlyticsReporter.reportRouteError(
                    throwable = e,
                    routeType = vehicleTypeToRouteString(settingsVm.vehicleType.value),
                    navigationState = if (lastRouteIsOffline) "offline_recalculate" else "online_recalculate",
                    androidAutoActive = mapViewModel.isCarMode.value
                )
            } finally {
                restartInProgress = false
            }
        }
    }


     // Aktif navigasyonu sonlandırmadan güncel ara durak listesiyle rotayı yeniden kurar
    fun restartNavigationWithCurrentStops(
        mapViewModel: MapViewModel,
        onFinished: (Boolean) -> Unit
    ): Boolean {
        if (restartInProgress) return false
        val mv = mapView ?: return false
        val ls = locationSource ?: return false
        val end = lastRouteEnd ?: return false
        val settingsVm = lastRouteSettingsViewModel ?: return false
        val start = snapLocationSourceProxy?.getShiftedCoordinate() ?: lastLocation?.coordinate ?: return false

        restartInProgress = true
        lastRestartAtMs = System.currentTimeMillis()

        CoroutineScope(Dispatchers.Main).launch {
            var restarted = false
            try {
                stopNavigationSilent()
                // SDK rota isteğini çağıran thread'de senkron yapar; ana thread'de
                // NetworkOnMainThreadException ile düşer (startRoute da IO'da çağırır).
                val result = withContext(Dispatchers.IO) {
                    navigationCreate(
                        mapView = mv,
                        start = start,
                        end = end,
                        isOffline = lastRouteIsOffline,
                        locationSource = ls,
                        mapViewModel = mapViewModel,
                        mapSettingsViewModel = settingsVm
                    )
                }
                if (result != null && prepareSelectedRoute(mapViewModel)) {
                    resetRouteProgressRemainingInfoState()
                    bundle?.beginNavigation(selectedNavigationResult)
                    selectedNavigationResult?.let { newRoute ->
                        updateRemainingRouteInfo(newRoute.totalDistance, newRoute.totalTime, mapViewModel)
                    }
                    restarted = true
                }
            } catch (e: Exception) {
                Log.e(TAG, "Navigation restart with current stops failed", e)
                CrashlyticsReporter.reportRouteError(
                    throwable = e,
                    routeType = vehicleTypeToRouteString(settingsVm.vehicleType.value),
                    navigationState = if (lastRouteIsOffline) "offline_add_stop" else "online_add_stop",
                    androidAutoActive = mapViewModel.isCarMode.value
                )
            } finally {
                restartInProgress = false
            }
            onFinished(restarted)
        }
        return true
    }

    private fun getNavigationBundle(
        isOffline: Boolean,
        mapViewModel: MapViewModel,
        mapSettingsViewModel: MapSettingsViewModel,
        routeLineWidth: Float = 8f,
        showAlternativeRoutes: Boolean = true
    ): YolbilNavigationBundle {
        val baseUrl = BaseSettings.BASE_URL
        val apikey = BaseSettings.API_KEY

        val incompleteline = MapStylesUtils.NavigationStyles.getCarIncompleteStyle(routeLineWidth)
        val mainRouteStyle = MapStylesUtils.NavigationStyles.getCarCompleteStyle(routeLineWidth)
        val alternativeRouteWidth = minOf(routeLineWidth, 10f)
        val alternativeRouteStyle = if (showAlternativeRoutes) {
            MapStylesUtils.NavigationStyles.getAlternativeRouteStyle(alternativeRouteWidth)
        } else {
            MapStylesUtils.NavigationStyles.getHiddenAlternativeRouteStyle(alternativeRouteWidth)
        }

        val routeType = when (mapSettingsViewModel.vehicleType.value) {
            0 -> RouteType.Car
            1 -> RouteType.Truck
            2 -> RouteType.Pedestrian
            else -> RouteType.Car
        }




        mapViewModel.runtime.navigationUsage!!.snapLocationSourceProxy!!.setmoveToHeadingDistance(
            40.0,
            mapView!!.width,
            mapView!!.height
        )

        snapLocationSourceProxy!!.setMaxSnapDistanceMeter(
            if (recalculating) 40.0 else developerMaxSnapDistanceMeter
        )


        val appContext = MyApplication.instance.applicationContext
        BaseSettings.ensureOfflineDir(appContext)
        val offlinePath = BaseSettings.offlineDataPath(appContext)

        // Ara durakları wayPoints olarak formatla (tamamlanan ara durakları ve bitiş noktası hariç)
        val completedStops = mapViewModel.completedIntermediateStops
        val endPoint = lastRouteEnd
        // intermediateStopPositions içinden rota isteğine gerçekten girecek waypoint seti.
        // Burada tamamlananlar ve hedefle çakışanlar elenir, böylece rota motoruna temiz liste gider.
        val wayPointsList = mapViewModel.intermediateStopPositions
            .filter { stopPos ->
                // Boş pozisyonları, tamamlanan ara durakları ve bitiş noktasıyla aynı koordinatları filtrele
                val isNotEmpty = stopPos.x != 0.0 && stopPos.y != 0.0
                val isNotCompleted = !completedStops.contains(stopPos)
                // Bitiş noktasıyla aynı koordinattaki ara durakları da filtrele (çift eklemeyi önle)
                val isNotEndPoint = endPoint == null ||
                    !(kotlin.math.abs(stopPos.x - endPoint.x) < 1e-6 && kotlin.math.abs(stopPos.y - endPoint.y) < 1e-6)
                isNotEmpty && isNotCompleted && isNotEndPoint
            }

        // SDK'nın beklediği tip MapPosVector olduğu için ara listeyi bu vektöre dönüştürüyoruz.
        val wayPointsVector = MapPosVector()
        wayPointsList.forEach { wayPointsVector.add(it.toMapPos()) }

        val navigationBuilder = createNavigationBundleBuilder(
            routeType = routeType,
            locationSource = snapLocationSourceProxy?.blueDotDataSource!!.locationSource,
            mapSettingsViewModel = mapSettingsViewModel
        )

        return navigationBuilder.apply {
            isDestinationReached = false
            setLocationSourceSnapProxy(snapLocationSourceProxy)
            setLocalizationService(LocalizationManager.service(MyApplication.instance.applicationContext))
            setCompleteRouteLineStyle(mainRouteStyle)
            setIncompleteRouteLineStyle(incompleteline)
            setBackOffsetMeters(0.0)
            setSeparateWaypoints(false)
            if (mapSettingsViewModel.vehicleType.value != 2) {
                setAlternativeRouteLineStyle(alternativeRouteStyle)
            }
            PedestrianRouteLineStyleFactory.apply(this, routeType)
            setTrafficAwareRouteDrawingEnabled(mapSettingsViewModel.routeTraffic.value)
            setUseFerry(mapSettingsViewModel.useFerry.value)
            setOfflineEnabled(isOffline)
            setBlueDotDataSourceEnabled(false)
            setManeuverArrowColor(Color(0xFF2AA820.toInt()))
            setManeuverArrowFillColor(Color(0xFFFFFFFF.toInt()))
            setManeuverArrowsEnabled(mapSettingsViewModel.maneuverArrowsEnabled.value)
            setManeuverPopupBackgroundColor(Color(0xFF0752D9.toInt()))
            setManeuverPopupTextColor(Color(0xFFFFFFFF.toInt()))
            configurePhoneManeuverPopupIcons(this, appContext)
            setManeuverPopupsEnabled(mapSettingsViewModel.maneuverPopupsEnabled.value)
            DriverAlertConfigurer.apply(this, routeType)
            setRouteTimePopupsEnabled(false)
            setRoutingProfile(routeType.toValhallaProfile())
            setOfflineDataPath(offlinePath)
            applyUnderpassDarkMode(
                baseMapLayer = mapViewModel.runtime.vectorLayer,
                forAA = false,
                logTag = TAG
            )
            val isVehicleMode = mapSettingsViewModel.vehicleType.value != 2
            if (isVehicleMode) {
                setFuelType(mapSettingsViewModel.fuelType.value)
                setFuelConsumption(mapSettingsViewModel.fuelConsumption.value.toDouble())
            }
            setGetPrices(true)
            setWayPoints(wayPointsVector)//Aradurak listesi Sdk setlendiği yer
            setWayPointsPassedThresholdMeters(100.0)// varsayilan: 100m // Verilen mesafe icinde ilgili aradurak yaklaşıldıysa  gecilen ara duragi sdk tarafında listeden siler recalculate durumunda tekrar istek atmaz
            // Ara durakları ekle
            if (wayPointsVector.size() > 0) {
                setWayPoints(wayPointsVector)
            }
            setCommandListener(object : CommandListener() {
                private var gatewayGuidanceRequired = false
                private var lastGuidanceTrace: String? = null
                private var lastSpokenStaticIndex: Int? = null
                private var lastTtsStartTimeMs: Long = 0L

                override fun onNavigationStarted(): Boolean {
                    // Bip modunun tekrar önleme kaydı yeni navigasyona ya da yeni rotaya taşınmaz.
                    GuidanceBeep.resetManeuverBeeps(VoiceGuidanceSource.PHONE)
                    // A restarted route is ready to emit its first snapshot.
                    recalculating = false
                    mapViewModel.gatewayGuidance.value = null
                    Log.e("YolbilNavigationUsage", "onNavigationStarted: navigation started")
                    return super.onNavigationStarted()
                }

                override fun onNavigationWillRecalculate(): Boolean {
                    mapViewModel.navigationGuidancePending.value = true
                    gatewayGuidanceRequired = gatewayGuidanceRequired || mapViewModel.gatewayGuidance.value != null
                    mapViewModel.gatewayGuidance.value = null
                    mapViewModel.updateDynamicManifestCommand("")
                    mapViewModel.updateDynamicManifestDistance("")
                    mapViewModel.updateDynamicManifestText("")
                    recalculating = true
                    snapLocationSourceProxy?.setMaxSnapDistanceMeter(15.0)
                    // Recalculate cached request'i (wayPoints dahil) kullanıyor; tamamlanan ara duraklar
                    // kaldırılabilsin diye navigasyonu güncel waypoint seti ile yeniden başlat.
                    restartNavigationWithoutCompletedStops(mapViewModel)
                    // Bip modunda TTS seçiliyken yeniden rota, Dilan/Çağla'daki SDK bipiyle aynı anda bir kez bip çalar.
                    if (GuidanceBeep.isSelected() && SoundMode.isSystemTts(mapSettingsViewModel.soundMode.value) &&
                        VoiceGuidanceMode.isEnabled(mapSettingsViewModel.voiceGuidanceMode.value)) {
                        GuidanceBeep.playOnPhone()
                    }
                    return super.onNavigationWillRecalculate()
                }

                override fun onCommandReady(command: NavigationCommand): Boolean {
                    val firstCommandName = run {
                        val cmds = command.commands
                        if (cmds != null && cmds.size() > 0) cmds.get(0).name else null
                    }
                    val staticIndex = command.staticManifestCommandIndex
                    val isDestinationCommand = firstCommandName?.contains("DESTINATION", ignoreCase = true) == true
                    when {
                        staticIndex >= 0 -> mapViewModel.updateStaticManifestCurrentIndex(staticIndex.toInt())
                        isDestinationCommand -> {
                            val lastIndex = mapViewModel.runtime.navigationResult?.instructions?.size()?.toInt()?.minus(1)
                            if (lastIndex != null && lastIndex >= 0) {
                                mapViewModel.updateStaticManifestCurrentIndex(lastIndex)
                            }
                        }
                    }
                    // Yaya başlangıç komutu (WALK_DIRECTION) yön oku taşımaz; ekranda adımın asıl manevrası gösterilir.
                    val displayCommandName = if (firstCommandName == "TURN_COMMAND_WALK_DIRECTION") {
                        GatewayGuidance.fromCommand(command)?.maneuverCommand?.takeIf { it.isNotBlank() }
                            ?: firstCommandName
                    } else firstCommandName
                    setDynamicManifestCommand(
                        command.nextRoadName,
                        command.distanceToCommand,
                        displayCommandName,
                        mapViewModel
                    )

                    // Ara durak kontrolü ses filtrelemesinden bağımsız çalışır
                    this@YolbilNavigationUsage.checkAndCompleteIntermediateStops(mapViewModel, command)

                    val category = command.resolveCategory()
                    val voiceMode = mapSettingsViewModel.voiceGuidanceMode.value

                    Log.d(
                        TAG,
                        "onCommandReady: voiceMode=$voiceMode, soundMode=${mapSettingsViewModel.soundMode.value}, category=$category"
                    )

                    if (!VoiceGuidanceMode.shouldPlay(voiceMode, category)) {
                        // MUST_ONLY → OPTIONAL komutu narrator'a iletme; OFF → SDK side-effect'leri için super
                        return if (voiceMode == VoiceGuidanceMode.MUST_ONLY) true
                        else super.onCommandReady(command)
                    }

                    val useTts = SoundMode.isSystemTts(mapSettingsViewModel.soundMode.value)

                    // Bip modunda TTS konuşmaz; yalnızca manevra anında, TTS'in bekleme ve tekrar kurallarına girmeden bir kez bip çalar.
                    if (useTts && GuidanceBeep.isSelected()) {
                        if (GuidanceBeep.isManeuverMoment(command) && GuidanceBeep.claimManeuverBeep(VoiceGuidanceSource.PHONE, command)) {
                            GuidanceBeep.playOnPhone()
                        }
                        return super.onCommandReady(command)
                    }

                    if (useTts) {
                        val hasNextCommand = command.nextCommands?.let { it.size() > 0 } ?: false

                        val destinationReachedLocal = run {
                            val cmds = command.commands
                            if (cmds != null) {
                                var reached = false
                                for (i in 0 until cmds.size().toInt()) {
                                    val name = cmds.get(i).name
                                    if (name?.contains("reached_your_destination", ignoreCase = true) == true) {
                                        reached = true
                                        break
                                    }
                                }
                                reached
                            } else false
                        }

                        if (destinationReachedLocal) {
                            isDestinationReached = true
                        }

                        if (VoiceGuidanceMode.shouldSpeakTtsCommand(
                                voiceMode,
                                category,
                                hasNextCommand,
                                destinationReachedLocal
                            )) {
                            val now = SystemClock.elapsedRealtime()
                            val minGapMs = 3500L // 3.5 saniyeden kısa sürede yeni komut gelirse atla
                            val inCooldown = (now - lastTtsStartTimeMs) < minGapMs

                            if (inCooldown) {
                                Log.d(
                                    TAG,
                                    "onCommandReady: skipping TTS, still in cooldown (${now - lastTtsStartTimeMs} ms since last TTS)"
                                )
                            } else {
                                val currentIndex = staticIndex.toInt().coerceAtLeast(0)
                                if (lastSpokenStaticIndex == currentIndex) {
                                    Log.d(
                                        TAG,
                                        "onCommandReady: skipping TTS, same static index=$currentIndex already spoken"
                                    )
                                } else {
                                    lastSpokenStaticIndex = currentIndex
                                    lastTtsStartTimeMs = now

                                    NavigationTtsManager.speak(
                                        VoiceGuidanceSource.PHONE,
                                        command,
                                        mapSettingsViewModel.systemLanguage.value
                                    )
                                }
                            }
                        } else {
                            Log.d(TAG, "onCommandReady: skipping TTS, nextCommands is empty or null / destinationReached")
                        }
                    }

                    return super.onCommandReady(command)
                }


                override fun onNavigationRecalculated(navigationResult: NavigationResult): Boolean {
                    // Bip modunun tekrar önleme kaydı yeni navigasyona ya da yeni rotaya taşınmaz.
                    GuidanceBeep.resetManeuverBeeps(VoiceGuidanceSource.PHONE)
                    // Keep the loading panel until the new route supplies current guidance.
                    mapViewModel.navigationGuidancePending.value = true
                    mapViewModel.gatewayGuidance.value = null
                    recalculating = false
                    snapLocationSourceProxy?.setMaxSnapDistanceMeter(developerMaxSnapDistanceMeter)
                    // Yeni hesaplanan rotayı takip et
                    val recalcVoiceMode = mapSettingsViewModel.voiceGuidanceMode.value
                    Log.d(
                        TAG,
                        "onNavigationRecalculated: voiceMode=$recalcVoiceMode, soundMode=${mapSettingsViewModel.soundMode.value}"
                    )

                    val recalcUseTts = SoundMode.isSystemTts(mapSettingsViewModel.soundMode.value) ||
                        recalcVoiceMode == VoiceGuidanceMode.MUST_ONLY
                    // Bip modunda yeniden rota konuşulmaz; bip hesaplama başlarken onNavigationWillRecalculate'te çalar.
                    if (VoiceGuidanceMode.isEnabled(recalcVoiceMode) && recalcUseTts && !GuidanceBeep.isSelected()) {
                        val now = SystemClock.elapsedRealtime()
                        val minGapMs = 3500L
                        val inCooldown = (now - lastTtsStartTimeMs) < minGapMs

                        if (inCooldown) {
                            Log.d(
                                TAG,
                                "onNavigationRecalculated: skipping TTS, still in cooldown (${now - lastTtsStartTimeMs} ms since last TTS)"
                            )
                        } else {
                            lastTtsStartTimeMs = now
                            NavigationTtsManager.speakText(
                                VoiceGuidanceSource.PHONE,
                                MyApplication.instance.getString(R.string.voice_guidance_route_recalculating),
                                mapSettingsViewModel.systemLanguage.value
                            )
                        }
                    }

                    selectedNavigationResult = navigationResult
                    logNavResult("onNavigationRecalculated", navigationResult)
                    updateTollRoadPopupState(mapViewModel, navigationResult)
                    // Ara durakları yeni rotaya snap et
                    snapIntermediateStopsToRoute(mapViewModel, navigationResult.points)
                    
                    mapViewModel.runtime.navigationResult = navigationResult
                    val instructions = navigationResult.instructions
                    val initialIndex = if (instructions != null && instructions.size() > 0) 0 else null
                    mapViewModel.updateStaticManifestCurrentIndex(initialIndex)
                    mapViewModel.runtime.navigationUsage!!.snapLocationSourceProxy!!.setmoveToHeadingDistance(
                        40.0,
                        mapView!!.width,
                        mapView!!.height
                    )

                    generateLineStringFromNavigationPoints(mapSettingsViewModel)

                    mapViewModel.runtime.navigationResult = navigationResult

                    CoroutineScope(Dispatchers.Main).launch {

                        if (!mapSettingsViewModel.routeProgressRemainingInfoEnabled.value) {
                            mapViewModel.initialDistanceInMeters.value =
                                navigationResult.totalDistance.toInt()

                            val total = mapViewModel.initialDistanceInMeters.value
                            mapViewModel.updateTotalDistance(
                                if (total >= 1000) String.format("%.1f km", total / 1000f) else "$total m"
                            )
                        }

                        mapViewModel.progressEpoch.value = mapViewModel.progressEpoch.value + 1
                    }



                    if (!mapViewModel.isCarMode.value && mapViewModel.hasPoisOnMap.value) {
                        val catId = mapViewModel.selectedPoiCategoryId.value
                        val iconRes = mapViewModel.clusterIconResId.value
                        if (!catId.isNullOrBlank()) {
                            CoroutineScope(Dispatchers.Main).launch {
                                runCatching {
                                    fetchPoiResults(catId, iconRes, { }, mapViewModel, mapSettingsViewModel)
                                }
                            }
                        }
                    }

                    return super.onNavigationRecalculated(navigationResult)
                }
                override fun onNavigationStopped(): Boolean {
                    // Bip modunun tekrar önleme kaydı yeni navigasyona ya da yeni rotaya taşınmaz.
                    GuidanceBeep.resetManeuverBeeps(VoiceGuidanceSource.PHONE)
                    mapViewModel.navigationGuidancePending.value = false
                    gatewayGuidanceRequired = false
                    mapViewModel.gatewayGuidance.value = null
                    recalculating = false
                    snapLocationSourceProxy?.setMaxSnapDistanceMeter(developerMaxSnapDistanceMeter)
                    if (restartInProgress) {
                        // Recalculate restart sırasında UI/sheet/state değiştirme
                        return true
                    }
                    detachNavigationLayersFromMap()
                    clearNavigationBundleReferences()
                    snapLocationSourceProxy?.routingPoints = MapPosVector()
                    stopSimulation(mapViewModel)
                    stopNavigationAndClearPoiData(mapViewModel, clearSearchText = false)
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                    mapViewModel.updateRoutingState(false)
                    mapViewModel.updateIsRoutingStartedState(false)
                    if (!mapViewModel.isCarMode.value) {
                        LocationTrackingService.stop(MyApplication.instance)
                    }
                    mapViewModel.updateIntermediateStopsStatusText("")
                    mapViewModel.updateIntermediateStopsStatusItems(emptyList())
                    mapViewModel.searchTextOrigin.value = ""
                    CoroutineScope(Dispatchers.Main).launch {
                        goToLocation(mapViewModel)
                    }
                    NavigationTtsManager.resetQueue(VoiceGuidanceSource.PHONE)

                    if (isDestinationReached) {
                        NavigationTtsManager.speakText(
                            VoiceGuidanceSource.PHONE,
                            MyApplication.instance.getString(R.string.txt_destination_reached),
                            mapSettingsViewModel.systemLanguage.value
                        )
                    }
                    isDestinationReached = false

                    return super.onNavigationStopped()
                }

                override fun onLocationChanged(command: NavigationCommand?): Boolean {
                    // Konum değiştiğinde ara durak kontrolü yap
                    command?.let {
                        this@YolbilNavigationUsage.checkAndCompleteIntermediateStops(mapViewModel, it)
                    }
                    if (command != null && mapViewModel.isRoutingStarted.value) {
                        DriverAlertDiagnostics.logSnapshot(command, DriverAlertConfigurer.Target.PHONE)
                        mapViewModel.gatewayGuidance.value = if (recalculating) null else
                            GatewayGuidance.fromCommand(command)
                        val guidance = mapViewModel.gatewayGuidance.value
                        if (guidance != null) gatewayGuidanceRequired = true
                        if (!recalculating && command.staticManifestCommandIndex >= 0 &&
                            (guidance != null || (!gatewayGuidanceRequired && command.commands.size() > 0))) {
                            mapViewModel.navigationGuidancePending.value = false
                        }
                        val trace = "step=${command.staticManifestCommandIndex} road=${guidance?.currentRoadName} " +
                            "signs=${guidance?.signs?.size ?: 0} passed=${guidance?.passedSign} " +
                            "panel=${guidance?.selectPanel(command.distanceToCommand)} alerts=${command.getAlerts().size()}"
                        if (trace != lastGuidanceTrace) {
                            lastGuidanceTrace = trace
                            Log.d("GatewayGuidance", trace)
                        }
                        // Developer alanı: NavigationCommand ham veri çıktısı (direkt)
                        mapViewModel.updateIntermediateStopsDeveloperPayload(command.toString())

                        val intermediateItems = buildIntermediateStopStatusItems(command, mapViewModel)
                        mapViewModel.updateIntermediateStopsStatusItems(intermediateItems)
                        mapViewModel.updateIntermediateStopsStatusText(
                            buildIntermediateStopsStatusText(intermediateItems)
                        )
                        val remainingInfo = resolveRemainingRouteInfo(
                            bundle = bundle,
                            command = command,
                            preferRouteProgress =
                                mapSettingsViewModel.routeProgressRemainingInfoEnabled.value
                        )
                        if (remainingInfo != null) {
                            Log.d(TAG, "remainingInfo ui source=${remainingInfo.source} distance=${remainingInfo.distanceMeters} duration=${remainingInfo.durationSeconds}")
                            setDynamicManifestText(
                                command.nextRoadName,
                                command.distanceToCommand,
                                command.speedLimit,
                                command.nextCommands,
                                remainingInfo.distanceMeters,
                                remainingInfo.durationSeconds,
                                mapViewModel,
                                mapSettingsViewModel
                            )
                        }

                        val firstCommandName = run {
                            val cmds = command.commands
                            if (cmds != null && cmds.size() > 0) cmds.get(0).name else null
                        }
                        if (firstCommandName == null && command.distanceToCommand>300){
                            setDynamicManifestCommand(
                                command.nextRoadName,
                                command.distanceToCommand,
                                firstCommandName,
                                mapViewModel
                            )
                        }

                    }
                    if (command == null || !mapViewModel.isRoutingStarted.value) {
                        // Navigasyon komutu yoksa veya navigasyon başlamadıysa ara durak özetini temizle.
                        mapViewModel.updateIntermediateStopsStatusText("")
                        mapViewModel.updateIntermediateStopsStatusItems(emptyList())
                        mapViewModel.updateIntermediateStopsDeveloperPayload("")
                    }
                    return super.onLocationChanged(command)
                }

                override fun onBetterRouteAvailable(
                    navigationResult: NavigationResult?,
                    savingsSeconds: Double
                ): Boolean {
                    Log.i(
                        TAG,
                        "onBetterRouteAvailable: savings=${savingsSeconds}s " +
                            "points=${navigationResult?.points?.size()}"
                    )
                    CoroutineScope(Dispatchers.Main).launch {
                        BetterRoutePromptState.show(savingsSeconds)
                    }
                    return true
                }
            })
            val isCarMode = mapViewModel.isCarMode.value
            // Mod ve enabled durumu tek snapshotan okunur — aralarında mod değişirse tutarsız durum oluşmasın.
            val voiceMode = VoiceGuidanceMode.normalize(mapSettingsViewModel.voiceGuidanceMode.value)
            val voiceEnabled = VoiceGuidanceMode.isEnabled(voiceMode)
            if (voiceEnabled && !isCarMode) {
                if (SoundMode.isAppVoice(mapSettingsViewModel.soundMode.value)) {
                    setNarrator(createNavigationVoiceNarrator(mapSettingsViewModel.soundMode.value))
                }
            }
        }.build().also { bundle ->
            bundle.setRouteTimePopupRenderer(mapViewModel.runtime.mapView?.mapRenderer)
            mapViewModel.routeTolls.bind(bundle)
            // Trafik olayı uyarılarını SDK seçer; popup bu bundle'a kaydedilir.
            TrafficEventsController.bind(bundle)
            SpeedEnforcementController.attach(bundle)
            DriverAlertConfigurer.apply(bundle, routeType)
        }
    }

    private fun createNavigationBundleBuilder(
        routeType: RouteType,
        locationSource: com.basarsoft.yolbil.location.LocationSource,
        mapSettingsViewModel: MapSettingsViewModel
    ): YolbilNavigationBundleBuilder {

        val alternativesEnabled =
            mapSettingsViewModel.alternativeRoute.value && routeType != RouteType.Pedestrian
        val maxAlternatives = if (alternativesEnabled) 2 else 0
        return GatewayNavigationBundleBuilder(
            BaseSettings.NAVIGATION_ROUTE_BASE_URL,
            locationSource,
            routeType,
            alternativesEnabled
        ).apply {
            // servicesopt V2: apiKey + uç yolları; YN gateway: token yöneticisi.
            ServicesOptV2Routing.configureAuthorization(this)
            // Gişe eşleme ve rota üstü trafik olayları token isteyen gateway servisleridir.
            val gatewayFeatures = BaseSettings.GATEWAY_TOKEN_FEATURES_ENABLED && routeType != RouteType.Pedestrian
            setTollMatchingEnabled(gatewayFeatures)
            setTrafficEventsEnabled(gatewayFeatures)
            setTrafficEventsRefreshIntervalSeconds(TrafficEventsController.REFRESH_INTERVAL_SECONDS)
            SpeedEnforcementController.configure(this, routeType, mapSettingsViewModel)
            setTollVehicleClass(if (mapSettingsViewModel.vehicleType.value == 1) 3 else 1)
            setTollPriceEstimated(mapSettingsViewModel.vehicleType.value == 1)
            setRouteProfile(routeType.toGatewayProfile())
            if (gatewayManifestProfile.isNotBlank()) {
                setManifestProfile(gatewayManifestProfile)
            }
            setTrafficAwareRouteDrawingEnabled(mapSettingsViewModel.routeTraffic.value)
            setMode(gatewayNavigationMode)
            setTolls(if (mapSettingsViewModel.avoidTollRoad.value) "deny" else "use")
            setHighways(if (mapSettingsViewModel.avoidHighway.value) "deny" else "use")
            setPrivateRoads(if (mapSettingsViewModel.avoidPrivateRoad.value) "avoid" else "use")
            setAvoidFerries(!mapSettingsViewModel.useFerry.value)
            setAvoidJuly15MartyrsBridge(mapSettingsViewModel.avoidJuly15MartyrsBridge.value)
            setAvoidFatihSultanMehmetBridge(mapSettingsViewModel.avoidFatihSultanMehmetBridge.value)
            setAvoidYavuzSultanSelimBridge(mapSettingsViewModel.avoidYavuzSultanSelimBridge.value)
            setAvoidOsmangaziBridge(mapSettingsViewModel.avoidOsmangaziBridge.value)
            setAvoidEurasiaTunnel(mapSettingsViewModel.avoidEurasiaTunnel.value)
            setAllowUturns(gatewayAllowUturns)
            setSnapAvoidance(gatewaySnapAvoidance)
            setGetSegments(gatewayGetSegments)
            setMaxAlternatives(maxAlternatives)
            setVehicleRecalculateDeviationThresholdMeters(recalculateDeviationThresholdMeters)
            setPedestrianRecalculateDeviationThresholdMeters(pedestrianRecalculateDeviationThresholdMeters)
            // Esikten daha belirsiz GPS olcumleri recalculate adayi sayilmasin.
            // Ayni mobil parametreden turetilir: 40 m esik icin 50 m dogruluk siniri.
            setMaximumAcceptedHorizontalAccuracyMeters(
                recalculateDeviationThresholdMeters + 10.0
            )
            setRouteProgressEnabled(mapSettingsViewModel.routeProgressRemainingInfoEnabled.value)
            setRouteProgressIntervalSeconds(10)
            setBetterRouteCheckEnabled(true)
            setBetterRouteCheckIntervalSeconds(betterRouteCheckIntervalSeconds)
            setAutoApplyBetterRoute(false)
        }
    }

    private fun RouteType.toGatewayProfile(): String = when (this) {
        RouteType.Car -> "car"
        RouteType.Truck -> "truck"
        RouteType.Pedestrian -> "pedestrian"
        else -> "car"
    }

    fun showRouteOverview(mapViewModel: MapViewModel) {
        val mv = mapViewModel.runtime.mapView ?: return
        val points = selectedNavigationResult?.points ?: return
        if (points.size().toInt() == 0) return

        mapViewModel.isRouteOverview.value = true

        mv.setFollowBlueDot(false)
        mapViewModel.isDeviceOrientationFocused.value = false

        routeOverviewJob?.cancel()
        routeOverviewJob = CoroutineScope(Dispatchers.Main).launch {
            delay(350)

            mv.setMapRotation(0f, 0.3f)
            mv.setTilt(90f, 0.3f)

            val density = mv.context.resources.displayMetrics.density
            val edgePaddingPx = (32f * density).roundToInt()
            val topPaddingPx = (12f * density).roundToInt()
            val bottomPaddingPx = (8f * density).roundToInt()
            val bottomObstructionExtraPx = (0f * density).roundToInt()
            val bottomObstructionPx =
                (mapViewModel.sheetHeight.value.value * density).roundToInt() + bottomObstructionExtraPx

            mv.fitRouteOnMapSafeAdaptive(
                points,
                edgePaddingPx = edgePaddingPx,
                topPaddingPx = topPaddingPx,
                bottomPaddingPx = bottomPaddingPx,
                bottomObstructionPx = bottomObstructionPx
            )
        }
    }

    private fun applyPhoneNavigationCamera(mapViewModel: MapViewModel) {
        val map = mapViewModel.runtime.mapView ?: return
        // Keep turns readable without jumping between whole zoom levels or
        // switching to a top-down camera immediately before the maneuver.
        val distance = mapViewModel.dynamicManifestDistance.value.toFloatOrNull()
            ?.takeIf { it.isFinite() && it >= 0f } ?: 1000f
        val progress = ((distance - 100f) / 1900f).coerceIn(0f, 1f)
        var targetZoom = 18.35f - 0.5f * progress
        // The tilted camera shows about 350 m ahead at zoom 17.85, but radar/corridor warnings come at
        // 450 m and more: zoom out just enough to keep the camera being announced on screen.
        val enforcementAhead = com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementUi.nextEnforcementAheadM
        if (enforcementAhead in 0.0..ENFORCEMENT_FRAME_DISTANCE_M) {
            val fit = 17.85f - kotlin.math.log2((enforcementAhead.coerceAtLeast(350.0) / 350.0).toFloat())
            targetZoom = minOf(targetZoom, fit.coerceAtLeast(16.9f))
        }
        map.setZoom(targetZoom, 0.6f)
        map.setTilt(55f, 0.6f)
    }

    fun focusUserAgain(mapViewModel: MapViewModel) {
        val mv = mapViewModel.runtime.mapView ?: return
        mapViewModel.isRouteOverview.value = false

        mv.setFollowBlueDot(true)
        mapViewModel.isDeviceOrientationFocused.value = true
        applyPhoneNavigationCamera(mapViewModel)
        mv.setMapRotation(
            snapLocationSourceProxy?.getLastLocation()?.direction?.toFloat() ?: 0f,
            0.3f
        )
    }

    private fun addNavigationToMapLayers(
        mapView: MapView, end: MapPos, mapViewModel: MapViewModel
    ) {
        detachNavigationLayersFromMapUnsafe(mapView)
        val navLayers = bundle?.layers ?: return
        for (i in 0 until navLayers.size()) {
            val layer = navLayers.get(i.toInt())
            mapView.layers.add(layer)
            addedNavigationLayers.add(layer)
        }
        // Kalıcı ev/iş markerları rota çizgisinin altında kalmasın.
        bringSavedPlaceLayerToFront(mapViewModel)
        placeTrafficLayerAboveBase(mapViewModel)
    }

    private fun detachNavigationLayersFromMap() {
        val mv = mapView ?: return
        detachNavigationLayersFromMapUnsafe(mv)
        runCatching { mv.layers.remove(vectorLayerMarker) }
    }

    private fun detachNavigationLayersFromMapUnsafe(mv: MapView) {
        addedNavigationLayers.forEach { layer ->
            runCatching { mv.layers.remove(layer) }
        }
        addedNavigationLayers.clear()
    }

    private fun clearNavigationBundleReferences() {
        isNavigationActive = false
        SpeedEnforcementController.detach()
        invalidateRoutePreparation()
        runCatching { bundle?.navigation?.setNarrator(null) }
        routeLines.clear()
        passedTollPopupIndices.clear()
        navigationResults = null
        selectedNavigationResult = null
        TrafficEventsController.unbind()
        DriverAlertConfigurer.onNavigationStopped(bundle)
        bundle = null
    }

    fun generateLineStringFromNavigationPoints(mapSettingsViewModel: MapSettingsViewModel) {
        val points = selectedNavigationResult?.points ?: return
        if (points.size().toInt() == 0) return

        // 🎯 Midpoint al (BalloonPopup ile aynı)
        val midPoint = points.get((points.size() / 2).toInt())
        mapSettingsViewModel.selectedNavigationCenter.value = midPoint.toAppCoordinate()

        // WKT üret
        val lineString = buildString {
            append("LINESTRING(")
            for (i in 0 until points.size()) {
                val point = points.get(i.toInt())
                append("${point.x} ${point.y}")
                if (i < points.size() - 1) append(", ")
            }
            append(")")
        }
        mapSettingsViewModel.poiWkt.value = lineString
    }

    // AA attach/detach ayrı sınıfta

    /**
     * Ara durakları rotaya snap eder (en yakın rota noktasını bulur)
     */
    fun snapIntermediateStopsToRoute(mapViewModel: MapViewModel, routePoints: MapPosVector) {
        mapViewModel.snappedIntermediateStopPositions.clear()
        
        val intermediateStops = mapViewModel.intermediateStopPositions
        val routePointsList = mutableListOf<MapPos>()
        
        for (i in 0 until routePoints.size().toInt()) {
            routePointsList.add(routePoints.get(i))
        }
        
        intermediateStops.forEach { stopPos ->
            if (stopPos.x == 0.0 && stopPos.y == 0.0) {
                mapViewModel.snappedIntermediateStopPositions.add(stopPos)
                return@forEach
            }
            
            var minDistance = Double.MAX_VALUE
            var snappedPos = stopPos
            
            // Her ara durak için rota üzerindeki en yakın noktayı bul.
            routePointsList.forEach { routePoint ->
                val distance = haversineMeters(
                    stopPos.y, stopPos.x,
                    routePoint.y, routePoint.x
                )
                
                if (distance < minDistance) {
                    minDistance = distance
                    snappedPos = routePoint.toAppCoordinate()
                }
            }
            
            mapViewModel.snappedIntermediateStopPositions.add(snappedPos)
        }
    }

    /**
     * Ara durak tamamlama kontrolü
     * Kullanıcı snap edilmiş ara durağa eşik mesafesinde (araç/kamyon 50 m, yaya 10 m) tamamlanmış olarak işaretler
     */
    fun checkAndCompleteIntermediateStops(mapViewModel: MapViewModel, command: NavigationCommand) {
        val currentLocation = lastLocation ?: return
        val intermediateStops = mapViewModel.intermediateStopPositions
        val snappedStops = mapViewModel.snappedIntermediateStopPositions
        val completedStops = mapViewModel.completedIntermediateStops

        // Snap edilmiş pozisyonlar yoksa kontrol yapma
        if (snappedStops.isEmpty() || snappedStops.size != intermediateStops.size) return

        val reachedThresholdMeters = if (command.routeType == RouteTypeEnum.ROUTETYPE_PEDESTRIAN) {
            pedestrianIntermediateStopReachedThresholdMeters
        } else {
            intermediateStopReachedThresholdMeters
        }

        intermediateStops.forEachIndexed { index, originalStopPos ->
            // Boş pozisyonları atla
            if (originalStopPos.x == 0.0 && originalStopPos.y == 0.0) return@forEachIndexed
            
            // Zaten tamamlanmış mı kontrol et
            if (completedStops.contains(originalStopPos)) return@forEachIndexed

            val snappedStopPos = if (index < snappedStops.size) snappedStops[index] else originalStopPos
            
            // Snap edilmiş pozisyon geçerli değilse atla
            if (snappedStopPos.x == 0.0 && snappedStopPos.y == 0.0) return@forEachIndexed

            // Mevcut konuma olan mesafeyi hesapla (snap edilmiş noktaya göre)
            val results = FloatArray(1)
            android.location.Location.distanceBetween(
                currentLocation.coordinate.y, currentLocation.coordinate.x,
                snappedStopPos.y, snappedStopPos.x,
                results
            )
            val distance = results[0]

            // Ara durak "ulaşıldı" eşiği:
            // Kullanıcı mevcut konumu, snap edilmiş ara durağa eşik ve altına düştüğünde tamamlandı sayılır.
            if (distance <= reachedThresholdMeters) {
                if (!completedStops.contains(originalStopPos)) {
                    completedStops.add(originalStopPos)
                    mapViewModel.saveCompletedIntermediateStops()

                    // Marker'ı hemen güncelle (yeşil renge çevir) ve bildirim göster
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                        updateIntermediateStopMarkers(mapViewModel)
                        
                        // Ara durağa gelindiğinde bildirim göster
                        show(
                            MyApplication.instance,
                            "${MyApplication.instance.getString(R.string.txt_waypoint_reached, index + 1)} (${distance.toInt()}m)",
                            Toast.LENGTH_SHORT
                        )
                    }
                }
            }
        }
    }
}

private fun vehicleTypeToRouteString(vehicleType: Int?): String =
    listOf("car", "truck", "pedestrian").getOrElse(vehicleType ?: 0) { "car" }

fun YolbilNavigationUsage.applyVoiceGuidance(enabled: Boolean) {
    val isCarMode = MapVMProvider.get()?.isCarMode?.value == true
    if (isCarMode) {
        runCatching { this.bundle?.navigation?.setNarrator(null) }
        return
    }
    try {
        if (enabled) {
            if (SoundMode.isAppVoice(MyApplication.instance.mapSettingsViewModel.soundMode.value)) {
                this.bundle?.navigation?.setNarrator(
                    createNavigationVoiceNarrator(MyApplication.instance.mapSettingsViewModel.soundMode.value)
                )
            } else {
                this.bundle?.navigation?.setNarrator(null)
            }
            NavigationTtsManager.enable(
                VoiceGuidanceSource.PHONE,
                MyApplication.instance.mapSettingsViewModel.systemLanguage.value
            )
            NavigationTtsManager.speakText(
                VoiceGuidanceSource.PHONE,
                MyApplication.instance.getString(R.string.voice_guidance_test_prompt),
                MyApplication.instance.mapSettingsViewModel.systemLanguage.value
            )
        } else {
            this.bundle?.navigation?.setNarrator(null)
            NavigationTtsManager.resetQueue(VoiceGuidanceSource.PHONE)
            NavigationTtsManager.disable(VoiceGuidanceSource.PHONE)
        }
    } catch (t: Throwable) {
        Log.w(
            "YolbilNavigationUsage",
            "Voice guidance toggle not applied at runtime: ${t.message}"
        )
    }
}

