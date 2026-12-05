package com.basarsoft.connectedyolbil.screens.map.logic

// POI sonuçlarını haritaya yerleştirme ve POI etkileşim mantığını içerir.

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.extensions.fitRouteOnMapSafeAdaptive
import com.basarsoft.connectedyolbil.screens.map.poi.PharmacySearchService
import com.basarsoft.connectedyolbil.screens.map.poi.PoiSearchService
import com.basarsoft.connectedyolbil.support.feedback.ToastUtils.show
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import com.basarsoft.connectedyolbil.model.toMapPos
import com.basarsoft.connectedyolbil.model.LocationSelection
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.search.clearActiveSearchTransaction
import com.basarsoft.connectedyolbil.screens.map.support.MapStylesUtils
import com.basarsoft.connectedyolbil.core.network.NetworkUtils
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.ScreenPos
import com.basarsoft.yolbil.core.Variant
import com.basarsoft.yolbil.geometry.PointGeometry
import com.basarsoft.yolbil.geometry.WKTGeometryReader
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.yolbil.ui.AndroidAutoMapView
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.BalloonPopup
import com.basarsoft.yolbil.vectorelements.Marker
import com.basarsoft.yolbil.vectorelements.VectorElementVector
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.basarsoft.connectedyolbil.search.PoiAttributeFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private var lastToastTime = 0L
private const val TOAST_INTERVAL_MS = 4000
private var cachedSearchViewportWkt: String? = null
private var cachedSearchViewportKey: String? = null
private var cachedAndroidAutoSearchViewportWkt: String? = null
const val NIGHT_PHARMACY_CATEGORY_ID = "pharmacy_on_duty"

// Haritaya en son çizilen POI arama sonuçları.
private var lastPoiSearchResults: List<Poi> = emptyList()
// Arama sheet'i bir sonraki açılışında listeyi bu sonuçlarla gösterir (tek seferlik).
private var poiListRestoreRequested = false
// Aynı istekte arama sheet'i yarım yerine tam yükseklikte açılır
private var poiListRestoreExpandPending = false

/** İşaretçiler haritadaysa arama sheet'inin listeyi mevcut sonuçlarla açmasını ister. */
fun requestPoiListRestore(mapViewModel: MapViewModel): Boolean {
    poiListRestoreRequested = mapViewModel.hasPoisOnMap.value &&
        lastPoiSearchResults.isNotEmpty() && !mapViewModel.isRoutingStarted.value
    poiListRestoreExpandPending = poiListRestoreRequested
    return poiListRestoreRequested
}

/** Liste geri açılıyorsa true döner; sheet geçiş efekti tarafından tüketilir. */
fun consumePoiListRestoreExpand(): Boolean {
    val pending = poiListRestoreExpandPending
    poiListRestoreExpandPending = false
    return pending
}

/** Bekleyen liste isteğini tüketir; istek yoksa boş liste döner. */
fun consumePoiListRestore(mapViewModel: MapViewModel): List<Poi> {
    val requested = poiListRestoreRequested
    poiListRestoreRequested = false
    return if (requested && mapViewModel.hasPoisOnMap.value) lastPoiSearchResults else emptyList()
}

@SuppressLint("SuspiciousIndentation")
suspend fun fetchPoiResults(
    catId: String,
    drawableResId: Int,
    callback: (List<Poi>) -> Unit,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    attributeFilters: List<PoiAttributeFilter> = emptyList(),
) = fetchPoiResultsInternal(
    catId = catId,
    drawableResId = drawableResId,
    callback = callback,
    mapViewModel = mapViewModel,
    mapSettingsViewModel = mapSettingsViewModel,
    attributeFilters = attributeFilters,
    useAndroidAutoViewport = false
)

suspend fun fetchPoiResultsAA(
    catId: String,
    drawableResId: Int,
    callback: (List<Poi>) -> Unit,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
) = fetchPoiResultsInternal(
    catId = catId,
    drawableResId = drawableResId,
    callback = callback,
    mapViewModel = mapViewModel,
    mapSettingsViewModel = mapSettingsViewModel,
    useAndroidAutoViewport = true
)

fun prepareAndroidAutoPoiViewport(mapViewModel: MapViewModel): String? {
    return buildAndroidAutoSearchViewportWkt(mapViewModel)
}

private suspend fun fetchPoiResultsInternal(
    catId: String,
    drawableResId: Int,
    callback: (List<Poi>) -> Unit,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    useAndroidAutoViewport: Boolean,
    attributeFilters: List<PoiAttributeFilter> = emptyList(),
) {
    if (MyApplication.instance.applicationContext.let { NetworkUtils.isInternetAvailable(it) }) {
        mapViewModel.updateLoadingPoiState(true)
        if (!mapViewModel.isRoutingStarted.value && !useAndroidAutoViewport) {
            withContext(Dispatchers.Main) {
                mapViewModel.runtime.mapView?.let { mapView ->
                    mapView.setZoom(13f, mapView.focusPos, 0.0f)
                }
            }
        }
        val poiSearchService = PoiSearchService(mapSettingsViewModel, mapViewModel)
        val viewportWkt = if (mapViewModel.isRoutingStarted.value) {
            null
        } else if (useAndroidAutoViewport) {
            buildAndroidAutoSearchViewportWkt(mapViewModel)
        } else {
            buildSearchViewportWkt(mapViewModel)
        }
        Log.d(
            "MapPoiLogic",
            "poi search source=${if (useAndroidAutoViewport) "aa" else "phone"} catId=$catId routing=${mapViewModel.isRoutingStarted.value} viewportWkt=$viewportWkt"
        )
        val data = try {
            withContext(Dispatchers.IO) {
                // Nobetci eczane gercek bir POI kategorisi degil; ayri bir SDK ucundan gelir.
                if (catId == NIGHT_PHARMACY_CATEGORY_ID) {
                    PharmacySearchService().getNightPharmacies(
                        EPSG4326(),
                        AppSession.getLastKnowLocation() ?: MapPos(0.0, 0.0)
                    )
                } else {
                    poiSearchService.getPoiSearch(catId, viewportWkt, attributeFilters)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("POI", "Hata oluştu: ${e.message}", e)
            if (attributeFilters.isNotEmpty()) throw e
            null
        }

        stopNavigationAndClearPoiData(mapViewModel)
        val poiList = data?.take(400) ?: emptyList()
        mapViewModel.runtime.poiVectorLayerMarker?.maximumClusterZoom = if (mapViewModel.isRoutingStarted.value) 12f else 18f

        val poiBitmap = BitmapUtils.createBitmapFromAndroidBitmap(
            BitmapFactory.decodeResource(MyApplication.instance.applicationContext.resources, drawableResId)
        )
        mapViewModel.runtime.markerStyleBuilder.bitmap = poiBitmap

        coroutineScope {
            launch { drawPoiDatas(poiList, mapViewModel) }
        }

        mapViewModel.runtime.pendingAAPois = poiList
        lastPoiSearchResults = poiList
        runCatching {
            com.basarsoft.connectedyolbil.auto.map.attachOverlaysToAA(
                mapViewModel.runtime.mapViewAA!!,
                MyApplication.instance,
                mapViewModel,
                mapSettingsViewModel
            )
        }
        mapViewModel.runtime.poiVectorLayerMarkerAA?.maximumClusterZoom = if (mapViewModel.isRoutingStarted.value) 12f else 18f
        coroutineScope {
            launch { com.basarsoft.connectedyolbil.auto.map.drawPoiDatasAA(poiList, mapViewModel) }
        }
        runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.recenter() }

        withContext(Dispatchers.Main) {
            if (poiList.isNotEmpty()) {
                val center = mapSettingsViewModel.selectedNavigationCenter.value
                if (mapViewModel.isRoutingStarted.value) {
                    mapViewModel.runtime.mapView?.isDeviceOrientationFocused = false
                    if (center != null) {
                        val mapView = mapViewModel.runtime.mapView ?: return@withContext
                        val density = mapView.context.resources.displayMetrics.density
                        val edgePaddingPx = (32f * density).roundToInt()
                        val topPaddingPx = (12f * density).roundToInt()
                        val bottomPaddingPx = (12f * density).roundToInt()
                        val intermediateStopsCount = mapViewModel.intermediateStopPositions.size
                        val bottomObstructionExtraPx = (intermediateStopsCount * 56f * density).roundToInt()
                        val bottomObstructionPx =
                            (mapViewModel.sheetHeight.value.value * density).roundToInt() + bottomObstructionExtraPx
                        mapView.fitRouteOnMapSafeAdaptive(
                            mapViewModel.runtime.navigationResult!!.points,
                            edgePaddingPx = edgePaddingPx,
                            topPaddingPx = topPaddingPx,
                            bottomPaddingPx = bottomPaddingPx,
                            bottomObstructionPx = bottomObstructionPx
                        )
                    }
                }
            }
        }
        mapViewModel.updateLoadingPoiState(false)
        mapViewModel.hasPoisOnMap.value = poiList.isNotEmpty()
        callback(poiList)
    }
}

fun createColorMarkerBitmap(context: Context, resId: Int, colorInt: Int): android.graphics.Bitmap {
    val originalBitmap = BitmapFactory.decodeResource(context.resources, resId)
    val coloredBitmap = android.graphics.Bitmap.createBitmap(
        originalBitmap.width,
        originalBitmap.height,
        android.graphics.Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(coloredBitmap)
    val paint = Paint().apply {
        isAntiAlias = true
        colorFilter = PorterDuffColorFilter(colorInt, PorterDuff.Mode.SRC_IN)
    }
    canvas.drawBitmap(originalBitmap, 0f, 0f, paint)
    return coloredBitmap
}

fun createNumberedMarkerBitmap(context: Context, number: String): android.graphics.Bitmap {
    val size = 80
    val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val circlePaint = Paint().apply {
        isAntiAlias = true
        color = 0xFFFF5031.toInt()
        style = Paint.Style.FILL
    }
    val radius = size / 2f - 4f
    canvas.drawCircle(size / 2f, size / 2f, radius, circlePaint)
    val borderPaint = Paint().apply {
        isAntiAlias = true
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }
    canvas.drawCircle(size / 2f, size / 2f, radius, borderPaint)
    val textPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        textSize = 32f
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    val textBounds = android.graphics.Rect()
    textPaint.getTextBounds(number, 0, number.length, textBounds)
    val textY = size / 2f + (textBounds.height() / 2f) - textBounds.bottom
    canvas.drawText(number, size / 2f, textY, textPaint)
    return bitmap
}

fun createCompletedMarkerBitmap(context: Context, number: String): android.graphics.Bitmap {
    val size = 80
    val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val circlePaint = Paint().apply {
        isAntiAlias = true
        color = 0xFF4CAF50.toInt()
        style = Paint.Style.FILL
    }
    val radius = size / 2f - 4f
    canvas.drawCircle(size / 2f, size / 2f, radius, circlePaint)
    val borderPaint = Paint().apply {
        isAntiAlias = true
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    canvas.drawCircle(size / 2f, size / 2f, radius, borderPaint)
    val textPaint = Paint().apply {
        color = android.graphics.Color.WHITE
        textSize = 28f
        isAntiAlias = true
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    val textBounds = android.graphics.Rect()
    textPaint.getTextBounds(number, 0, number.length, textBounds)
    val textY = size / 2f + (textBounds.height() / 2f) - textBounds.bottom
    canvas.drawText(number, size / 2f, textY, textPaint)
    return bitmap
}

fun createDestinationMarkerBitmap(context: Context): android.graphics.Bitmap {
    val size = 80
    val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val circlePaint = Paint().apply {
        isAntiAlias = true
        color = 0xFF2196F3.toInt()
        style = Paint.Style.FILL
    }
    val radius = size / 2f - 4f
    canvas.drawCircle(size / 2f, size / 2f, radius, circlePaint)
    val borderPaint = Paint().apply {
        isAntiAlias = true
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }
    canvas.drawCircle(size / 2f, size / 2f, radius, borderPaint)
    val drawable = ContextCompat.getDrawable(context, R.drawable.finish)
    drawable?.let {
        val iconSize = (size * 0.5).toInt()
        val left = (size - iconSize) / 2
        val top = (size - iconSize) / 2
        it.setBounds(left, top, left + iconSize, top + iconSize)
        it.setTint(android.graphics.Color.WHITE)
        it.draw(canvas)
    }
    return bitmap
}

fun updateIntermediateStopMarkers(mapViewModel: MapViewModel) {
    val vectorDataSource = mapViewModel.runtime.vectorDataSourceMarker ?: return
    val mapView = mapViewModel.runtime.mapView
    val vectorLayer = mapViewModel.runtime.vectorLayerMarker
    if (vectorLayer != null && mapView != null) {
        var layerExists = false
        for (i in 0 until mapView.layers.count()) {
            if (mapView.layers.get(i) == vectorLayer) {
                layerExists = true
                break
            }
        }
        if (!layerExists) {
            mapView.layers.add(vectorLayer)
        }
    }

    val favoriteMarker = mapViewModel.runtime.favoriteMarker
    vectorDataSource.clear()
    favoriteMarker?.let { vectorDataSource.add(it) }
    pendingRouteStopMarker?.let { vectorDataSource.add(it) }

    mapViewModel.intermediateStopPositions.forEachIndexed { index, originalStopPos ->
        if (originalStopPos.x != 0.0 || originalStopPos.y != 0.0) {
            val markerPosition = if (index < mapViewModel.snappedIntermediateStopPositions.size) {
                val snappedPos = mapViewModel.snappedIntermediateStopPositions[index]
                if (snappedPos.x != 0.0 || snappedPos.y != 0.0) snappedPos else originalStopPos
            } else {
                originalStopPos
            }
            val isCompleted = mapViewModel.completedIntermediateStops.contains(originalStopPos)
            val markerBitmap = if (isCompleted) {
                createCompletedMarkerBitmap(MyApplication.instance, (index + 1).toString())
            } else {
                createNumberedMarkerBitmap(MyApplication.instance, (index + 1).toString())
            }
            val stopMarkerStyle = MarkerStyleBuilder().apply {
                bitmap = BitmapUtils.createBitmapFromAndroidBitmap(markerBitmap)
                size = 35f
                placementPriority = 10
            }.buildStyle()
            val stopMarker = Marker(markerPosition.toMapPos(), stopMarkerStyle).apply {
                setMetaDataElement("type", Variant("intermediateStop"))
                setMetaDataElement("index", Variant(index.toString()))
                setMetaDataElement("completed", Variant(isCompleted.toString()))
            }
            vectorDataSource.add(stopMarker)
        }
    }

    mapViewModel.endAdressType?.let { endPos ->
        if (endPos.x != 0.0 || endPos.y != 0.0) {
            val destinationBitmap = createDestinationMarkerBitmap(MyApplication.instance)
            val destinationMarkerStyle = MarkerStyleBuilder().apply {
                bitmap = BitmapUtils.createBitmapFromAndroidBitmap(destinationBitmap)
                size = 35f
                placementPriority = 11
            }.buildStyle()
            val destinationMarker = Marker(endPos.toMapPos(), destinationMarkerStyle).apply {
                setMetaDataElement("type", Variant("destination"))
            }
            vectorDataSource.add(destinationMarker)
        }
    }
    mapViewModel.runtime.mapView?.invalidate()
}

suspend fun drawPoiDatas(poiList: List<Poi>, mapViewModel: MapViewModel) {
    val projection = mapViewModel.runtime.mapView?.options?.baseProjection ?: return
    val markerVector = VectorElementVector()
    val popupVector = VectorElementVector()
    val iconColor = mapViewModel.selectedCategoryColor.value.toArgb()
    val iconResId = mapViewModel.clusterIconResId.value
    val coloredBitmap = createColorMarkerBitmap(MyApplication.instance, iconResId, iconColor)
    val style = MarkerStyleBuilder().apply {
        bitmap = BitmapUtils.createBitmapFromAndroidBitmap(coloredBitmap)
        size = 22f
    }.buildStyle()

    withContext(Dispatchers.Default) {
        val wktReader = WKTGeometryReader()
        poiList.forEach { poi ->
            val poiWkt = "POINT(${poi.lon} ${poi.lat})"
            val point = wktReader.readGeometry(poiWkt) as? PointGeometry ?: return@forEach
            val mp = projection.fromWgs84(point.pos)
            val marker = Marker(mp, style).apply {
                setMetaDataElement("id", Variant(poi.basarId.toString()))
                setMetaDataElement("type", Variant("poiDataMarker"))
                setMetaDataElement("name", Variant(poi.adi ?: ""))
                setMetaDataElement("lon", Variant(poi.lon.toString()))
                setMetaDataElement("lat", Variant(poi.lat.toString()))
            }
            val popup = BalloonPopup(mp, mapViewModel.runtime.balloonPopupStyleBuilder.buildStyle(), "", poi.adi).apply {
                setMetaDataElement("id", Variant(poi.basarId.toString()))
                setMetaDataElement("name", Variant(poi.adi ?: ""))
                setMetaDataElement("lon", Variant(poi.lon.toString()))
                setMetaDataElement("lat", Variant(poi.lat.toString()))
                setMetaDataElement("type", Variant("ballonpopup"))
            }
            markerVector.add(marker)
            popupVector.add(popup)
        }
    }

    withContext(Dispatchers.Main) {
        mapViewModel.runtime.poiDataSourceMarker?.addAll(popupVector)
        mapViewModel.runtime.poiDataSourceMarker?.addAll(markerVector)
        mapViewModel.hasPoisOnMap.value = markerVector.size() > 0
    }
}

// Kategori/POI sonucundan seçilen konum için ortak konum aksiyon sheet'ini açar.
fun openPoiLocationSheet(
    lon: Double,
    lat: Double,
    name: String?,
    mapViewModel: MapViewModel,
    poi: Poi? = null,
    fromPoiList: Boolean = false
) {
    openLocationSheet(
        address = DTOAddressInfo(
            poiadi = name?.takeIf { it.isNotBlank() },
            mahalle = poi?.mahalle,
            ilce = poi?.ilce,
            il = poi?.il,
            boylam = lon,
            enlem = lat
        ),
        mapViewModel = mapViewModel,
        poiSource = if (fromPoiList) LocationSelection.PoiSource.LIST else LocationSelection.PoiSource.MAP_MARKER
    )
}

private var searchJob: Job? = null
private val searchScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
private const val SEARCH_DEBOUNCE_MS = 150L

// Arama isteği sürerken arama çubuğunun altındaki ilerleme çubuğunu göstermek için.
val isAddressSearchInProgress = mutableStateOf(false)

fun setAddressData(query: String, mapViewModel: MapViewModel, mainActivity: MainActivity) {
    searchJob?.cancel()

    val trimmedQuery = query.trim()
    if (trimmedQuery.isEmpty()) {
        clearActiveSearchTransaction()
        mapViewModel.addressInfoArrayList.clear()
        isAddressSearchInProgress.value = false

        return
    }

    // iOS parity: clear stale results as soon as the query changes.
    mapViewModel.addressInfoArrayList.clear()

    isAddressSearchInProgress.value = true
    searchJob = searchScope.launch {
        try {
            delay(SEARCH_DEBOUNCE_MS)

            val location = AppSession.getLastKnowLocation()
            val viewportWkt = buildSearchViewportWkt(mapViewModel)
            Log.d(
                "MapPoiLogic",
                "search input query=$trimmedQuery lat=${location?.y} lon=${location?.x} wkt=$viewportWkt"
            )
            val results = runCatching {
                GatewaySearchService(mainActivity).search(
                    query = query,
                    latitude = location?.y,
                    longitude = location?.x,
                    wkt = viewportWkt
                )
            }.getOrDefault(emptyList())
            if (!isActive) return@launch
            val isCurrentQuery =
                mapViewModel.searchTextOrigin.value.trim() == trimmedQuery ||
                    mapViewModel.searchTextDestination.value.trim() == trimmedQuery
            if (!isCurrentQuery) return@launch

            mapViewModel.addressInfoArrayList.clear()
            mapViewModel.updateAddressInfoList(results)
        } finally {
            // İptal edilen aramada bayrağı sıfırlama; yerine geçen arama zaten sürüyor.
            if (isActive) isAddressSearchInProgress.value = false
        }
    }
}

private fun buildSearchViewportWkt(mapViewModel: MapViewModel): String? {
    val mapView = mapViewModel.runtime.mapView ?: return null
    val width = mapView.width
    val height = mapView.height
    if (width <= 0 || height <= 0) return null
    val projection = mapView.options?.baseProjection ?: return null

    val center = mapView.focusPos
    val viewportKey = "${width}_${height}_${mapView.zoom}_${mapView.rotation}_${center.x}_${center.y}"
    if (viewportKey == cachedSearchViewportKey && !cachedSearchViewportWkt.isNullOrBlank()) {
        Log.d(
            "MapPoiLogic",
            "viewport cache width=$width height=$height zoom=${mapView.zoom} rotation=${mapView.rotation} focus=${center.x},${center.y} wkt=$cachedSearchViewportWkt"
        )
        return cachedSearchViewportWkt
    }

    val topLeft = projection.toWgs84(mapView.screenToMap(ScreenPos(0f, 0f)))
    val topRight = projection.toWgs84(mapView.screenToMap(ScreenPos(width.toFloat(), 0f)))
    val bottomRight = projection.toWgs84(mapView.screenToMap(ScreenPos(width.toFloat(), height.toFloat())))
    val bottomLeft = projection.toWgs84(mapView.screenToMap(ScreenPos(0f, height.toFloat())))
    val minLon = minOf(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
    val maxLon = maxOf(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
    val minLat = minOf(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)
    val maxLat = maxOf(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)

    return "POLYGON(($minLon $maxLat, $maxLon $maxLat, $maxLon $minLat, $minLon $minLat, $minLon $maxLat))"
        .also {
            cachedSearchViewportKey = viewportKey
            cachedSearchViewportWkt = it
            Log.d(
                "MapPoiLogic",
                "viewport fresh width=$width height=$height zoom=${mapView.zoom} rotation=${mapView.rotation} focus=${center.x},${center.y} wkt=$it"
            )
        }
}

private fun buildAndroidAutoSearchViewportWkt(mapViewModel: MapViewModel): String? {
    val mapView = mapViewModel.runtime.mapViewAA ?: run {
        Log.w("MapPoiLogic", "aa viewport missing: mapViewAA is null cached=$cachedAndroidAutoSearchViewportWkt")
        return cachedAndroidAutoSearchViewportWkt
    }
    val width = mapViewModel.runtime.mapViewAAWidth.value
    val height = mapViewModel.runtime.mapViewAAHeight.value
    if (width <= 0 || height <= 0) {
        Log.w("MapPoiLogic", "aa viewport missing: invalid size width=$width height=$height cached=$cachedAndroidAutoSearchViewportWkt")
        return cachedAndroidAutoSearchViewportWkt
    }
    return buildSearchViewportWkt(
        mapView = mapView,
        width = width,
        height = height,
        cachePrefix = "aa"
    )
}

private fun buildSearchViewportWkt(
    mapView: AndroidAutoMapView,
    width: Int,
    height: Int,
    cachePrefix: String
): String? {
    val projection = mapView.options?.baseProjection ?: return null
    val center = mapView.focusPos
    val viewportKey = "${cachePrefix}_${width}_${height}_${mapView.zoom}_${center.x}_${center.y}"
    if (viewportKey == cachedSearchViewportKey && !cachedSearchViewportWkt.isNullOrBlank()) {
        if (cachePrefix == "aa") {
            cachedAndroidAutoSearchViewportWkt = cachedSearchViewportWkt
        }
        Log.d(
            "MapPoiLogic",
            "viewport cache width=$width height=$height zoom=${mapView.zoom} focus=${center.x},${center.y} wkt=$cachedSearchViewportWkt"
        )
        return cachedSearchViewportWkt
    }

    val topLeft = projection.toWgs84(mapView.screenToMap(ScreenPos(0f, 0f)))
    val topRight = projection.toWgs84(mapView.screenToMap(ScreenPos(width.toFloat(), 0f)))
    val bottomRight = projection.toWgs84(mapView.screenToMap(ScreenPos(width.toFloat(), height.toFloat())))
    val bottomLeft = projection.toWgs84(mapView.screenToMap(ScreenPos(0f, height.toFloat())))
    val minLon = minOf(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
    val maxLon = maxOf(topLeft.x, topRight.x, bottomRight.x, bottomLeft.x)
    val minLat = minOf(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)
    val maxLat = maxOf(topLeft.y, topRight.y, bottomRight.y, bottomLeft.y)

    return "POLYGON(($minLon $maxLat, $maxLon $maxLat, $maxLon $minLat, $minLon $minLat, $minLon $maxLat))"
        .also {
            cachedSearchViewportKey = viewportKey
            cachedSearchViewportWkt = it
            if (cachePrefix == "aa") {
                cachedAndroidAutoSearchViewportWkt = it
            }
            Log.d(
                "MapPoiLogic",
                "viewport fresh width=$width height=$height zoom=${mapView.zoom} focus=${center.x},${center.y} wkt=$it"
            )
        }
}


private const val MAX_PENDING_INTERMEDIATE_STOPS = 3

fun addIntermediateStopDuringNavigation(
    stopName: String,
    lon: Double,
    lat: Double,
    mapViewModel: MapViewModel,
    onResult: (Boolean) -> Unit
) {
    val context = MyApplication.instance.applicationContext
    val navigationUsage = mapViewModel.runtime.navigationUsage
    if (!mapViewModel.isRoutingStarted.value || navigationUsage == null) {
        onResult(false)
        return
    }

    val positions = mapViewModel.intermediateStopPositions
    val titles = mapViewModel.intermediateStopTitles
    val texts = mapViewModel.intermediateStopTexts
    val indices = mapViewModel.intermediateStopIndices
    val completed = mapViewModel.completedIntermediateStops
    val stopPos = MapPos(lon, lat).toAppCoordinate()

    val isPending: (com.basarsoft.connectedyolbil.model.AppCoordinate) -> Boolean = {
        (it.x != 0.0 || it.y != 0.0) && !completed.contains(it)
    }
    if (positions.any { isPending(it) && kotlin.math.abs(it.x - stopPos.x) < 1e-6 && kotlin.math.abs(it.y - stopPos.y) < 1e-6 }) {
        show(context, context.getString(R.string.txt_stop_already_added), Toast.LENGTH_SHORT)
        onResult(false)
        return
    }
    if (positions.count(isPending) >= MAX_PENDING_INTERMEDIATE_STOPS) {
        show(context, context.getString(R.string.txt_stop_limit_reached, MAX_PENDING_INTERMEDIATE_STOPS), Toast.LENGTH_SHORT)
        onResult(false)
        return
    }

    val restorePreviousStops = snapshotIntermediateStops(mapViewModel)

    while (titles.size < positions.size) titles.add("")
    while (texts.size < positions.size) texts.add(mutableStateOf(""))

    val insertIndex = positions.indexOfLast { it.x != 0.0 || it.y != 0.0 } + 1
    val name = stopName.takeIf { it.isNotBlank() } ?: context.getString(R.string.txt_unknown)
    positions.add(insertIndex, stopPos)
    titles.add(insertIndex, name)
    texts.add(insertIndex, mutableStateOf(name))
    indices.add(indices.size)

    restartWithCurrentStopsOrRollback(
        mapViewModel = mapViewModel,
        navigationUsage = navigationUsage,
        restorePreviousStops = restorePreviousStops,
        successMessage = context.getString(R.string.txt_stop_added, name),
        failureMessage = context.getString(R.string.txt_stop_add_failed),
        onResult = onResult
    )
}


fun lastPendingIntermediateStopIndex(mapViewModel: MapViewModel): Int {
    val completed = mapViewModel.completedIntermediateStops
    return mapViewModel.intermediateStopPositions.indexOfLast {
        (it.x != 0.0 || it.y != 0.0) && !completed.contains(it)
    }
}


fun removeLastIntermediateStopDuringNavigation(
    mapViewModel: MapViewModel,
    onResult: (Boolean) -> Unit = {}
) {
    val context = MyApplication.instance.applicationContext
    val navigationUsage = mapViewModel.runtime.navigationUsage
    val index = lastPendingIntermediateStopIndex(mapViewModel)
    if (!mapViewModel.isRoutingStarted.value || navigationUsage == null || index < 0) {
        onResult(false)
        return
    }

    val restorePreviousStops = snapshotIntermediateStops(mapViewModel)
    val titles = mapViewModel.intermediateStopTitles
    val texts = mapViewModel.intermediateStopTexts
    val indices = mapViewModel.intermediateStopIndices
    val name = titles.getOrNull(index)?.takeIf { it.isNotBlank() }
        ?: texts.getOrNull(index)?.value?.takeIf { it.isNotBlank() }
        ?: context.getString(R.string.txt_unknown)

    mapViewModel.intermediateStopPositions.removeAt(index)
    if (index < titles.size) titles.removeAt(index)
    if (index < texts.size) texts.removeAt(index)
    if (indices.isNotEmpty()) indices.removeAt(indices.lastIndex)

    restartWithCurrentStopsOrRollback(
        mapViewModel = mapViewModel,
        navigationUsage = navigationUsage,
        restorePreviousStops = restorePreviousStops,
        successMessage = context.getString(R.string.txt_stop_removed, name),
        failureMessage = context.getString(R.string.txt_stop_remove_failed),
        onResult = onResult
    )
}

private fun snapshotIntermediateStops(mapViewModel: MapViewModel): () -> Unit {
    val positions = mapViewModel.intermediateStopPositions
    val titles = mapViewModel.intermediateStopTitles
    val texts = mapViewModel.intermediateStopTexts
    val indices = mapViewModel.intermediateStopIndices
    val previousPositions = positions.toList()
    val previousTitles = titles.toList()
    val previousTexts = texts.map { it.value }
    val previousIndices = indices.toList()
    return {
        positions.clear(); positions.addAll(previousPositions)
        titles.clear(); titles.addAll(previousTitles)
        texts.clear(); previousTexts.forEach { texts.add(mutableStateOf(it)) }
        indices.clear(); indices.addAll(previousIndices)
    }
}


private fun restartWithCurrentStopsOrRollback(
    mapViewModel: MapViewModel,
    navigationUsage: com.basarsoft.connectedyolbil.screens.map.navigation.YolbilNavigationUsage,
    restorePreviousStops: () -> Unit,
    successMessage: String,
    failureMessage: String,
    onResult: (Boolean) -> Unit
) {
    val context = MyApplication.instance.applicationContext
    val queued = navigationUsage.restartNavigationWithCurrentStops(mapViewModel) { restarted ->
        if (restarted) {
            updateIntermediateStopMarkers(mapViewModel)
            show(context, successMessage, Toast.LENGTH_SHORT)
        } else {
            restorePreviousStops()
            navigationUsage.restartNavigationWithCurrentStops(mapViewModel) {
                updateIntermediateStopMarkers(mapViewModel)
            }
            show(context, failureMessage, Toast.LENGTH_LONG)
        }
        onResult(restarted)
    }
    if (!queued) {
        restorePreviousStops()
        show(context, failureMessage, Toast.LENGTH_LONG)
        onResult(false)
    }
}

private var pendingRouteStopMarker: Marker? = null

/**
 * Navigasyon sırasında seçilen konum için ara durak onay ekranını açar: konumu işaretler,
 * kamerayı oraya taşır. Rota, onay verilene veya sayaç dolana kadar değişmez.
 */
fun openRouteStopConfirmation(
    mapViewModel: MapViewModel,
    name: String,
    subtitle: String?,
    lon: Double,
    lat: Double
) {
    if (!mapViewModel.isRoutingStarted.value) return
    val currentSheet = mapViewModel.currentSheet.value
    val returnSheet = when (currentSheet) {
        Enums.SheetType.SHEET_ROUTE_POI_RESULTS -> currentSheet
        Enums.SheetType.SHEET_ROUTE_STOP_CONFIRM ->
            mapViewModel.pendingRouteStop.value?.returnSheet ?: Enums.SheetType.NONE
        else -> Enums.SheetType.NONE
    }
    mapViewModel.pendingRouteStop.value = com.basarsoft.connectedyolbil.screens.map.viewmodel.PendingRouteStop(
        name = name,
        subtitle = subtitle,
        lon = lon,
        lat = lat,
        returnSheet = returnSheet
    )

    val pos = MapPos(lon, lat)
    val markerStyle = MarkerStyleBuilder().apply {
        bitmap = BitmapUtils.createBitmapFromAndroidBitmap(
            createNumberedMarkerBitmap(MyApplication.instance, "+")
        )
        size = 35f
        placementPriority = 12
    }.buildStyle()
    pendingRouteStopMarker = Marker(pos, markerStyle).apply {
        setMetaDataElement("type", Variant("pendingIntermediateStop"))
    }
    updateIntermediateStopMarkers(mapViewModel)

    mapViewModel.runtime.mapView?.let { mapView ->
        mapView.isDeviceOrientationFocused = false
        mapViewModel.isDeviceOrientationFocused.value = false
        mapView.setFocusPos(pos, 0.5f)
        mapView.setZoom(16f, 0.5f)
    }
    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_ROUTE_STOP_CONFIRM)
}

fun dismissPendingRouteStop(mapViewModel: MapViewModel) {
    mapViewModel.pendingRouteStop.value = null
    if (pendingRouteStopMarker != null) {
        pendingRouteStopMarker = null
        updateIntermediateStopMarkers(mapViewModel)
    }
}


fun cancelRouteStopConfirmation(mapViewModel: MapViewModel) {
    val pending = mapViewModel.pendingRouteStop.value
    dismissPendingRouteStop(mapViewModel)
    val returnToPoiList = pending?.returnSheet == Enums.SheetType.SHEET_ROUTE_POI_RESULTS &&
        mapViewModel.routePoiResults.isNotEmpty()
    if (returnToPoiList) {
        mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_ROUTE_POI_RESULTS)
    } else {
        mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
        if (mapViewModel.isRoutingStarted.value) {
            mapViewModel.runtime.navigationUsage?.focusUserAgain(mapViewModel)
        }
    }
}

fun confirmRouteStop(mapViewModel: MapViewModel) {
    val pending = mapViewModel.pendingRouteStop.value ?: return
    dismissPendingRouteStop(mapViewModel)
    stopNavigationAndClearPoiData(mapViewModel, clearSearchText = false)
    mapViewModel.routePoiResults.clear()
    mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
    addIntermediateStopDuringNavigation(pending.name, pending.lon, pending.lat, mapViewModel) { }
}
