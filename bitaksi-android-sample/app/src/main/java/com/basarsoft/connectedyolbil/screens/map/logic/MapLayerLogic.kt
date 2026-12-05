package com.basarsoft.connectedyolbil.screens.map.logic

// Harita katmanlarının oluşturulması, güncellenmesi ve görünürlük yönetimini içerir.

import android.content.Context
import android.util.Log
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.auth.GatewayAuthConfigurator
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.crashlytics.CrashlyticsReporter
import com.basarsoft.connectedyolbil.infrastructure.runtime.auto.AutoMapRuntime
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.PhoneMapRuntime
import com.basarsoft.connectedyolbil.ui.theme.isSystemDarkMode
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.screens.map.style.VectorTileStyleRepository
import com.basarsoft.yolbil.core.BinaryData
import com.basarsoft.yolbil.core.StringVector
import com.basarsoft.yolbil.datasources.HTTPTileDataSource
import com.basarsoft.yolbil.datasources.MBTilesTileDataSource
import com.basarsoft.yolbil.datasources.YBOfflineStoredDataSource
import com.basarsoft.yolbil.layers.RasterTileLayer
import com.basarsoft.yolbil.layers.Layer
import com.basarsoft.yolbil.layers.MapPreset
import com.basarsoft.yolbil.layers.VectorTileLayer
import com.basarsoft.yolbil.layers.VectorTileRenderOrder
import com.basarsoft.yolbil.navigation.YolbilNavigationBundleBuilder
import com.basarsoft.yolbil.styles.CompiledStyleSet
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.yolbil.utils.AssetUtils
import com.basarsoft.yolbil.utils.ZippedAssetPackage
import com.basarsoft.yolbil.vectortiles.MBVectorTileDecoder
import com.basarsoft.yolbil.vectortiles.POICategory
import java.io.File
private const val MAP_TYPE_TAG = "MapType"
private const val INDOOR_TAG = "IndoorOverlay"
private const val VECTOR_TILE_MAX_ZOOM = 15
private const val WORLD_TILE_MAX_ZOOM = 10
internal const val PHONE_VECTOR_STYLE_ASSET = "bluegray_mobil.zip"
internal const val ANDROID_AUTO_VECTOR_STYLE_ASSET = "bluegray_aa.zip"

internal fun vectorStyleAssetName(forAA: Boolean): String =
    if (forAA) ANDROID_AUTO_VECTOR_STYLE_ASSET else PHONE_VECTOR_STYLE_ASSET

fun YolbilNavigationBundleBuilder.applyUnderpassDarkMode(
    baseMapLayer: VectorTileLayer?,
    forAA: Boolean,
    logTag: String
) {
    val styleAssetName = vectorStyleAssetName(forAA)
    val darkStyleAsset = AssetUtils.loadAsset(styleAssetName)
    if (baseMapLayer != null && darkStyleAsset != null) {
        setUnderpassDarkMode(
            true,
            baseMapLayer,
            ZippedAssetPackage(darkStyleAsset)
        )
        Log.d(logTag, "Underpass dark mode enabled. forAA=$forAA, styleAsset=$styleAssetName")
    } else {
        Log.w(
            logTag,
            "Underpass dark mode not enabled. forAA=$forAA, styleAsset=$styleAssetName, " +
                "baseMapLayer=${baseMapLayer != null}, darkStyleAsset=${darkStyleAsset != null}"
        )
    }
}

// Güncel basarmaptiles şemasında uydu rasterının üstünü kapatan dolgu katmanları.
// Yol, demiryolu, sınır, yol etiketleri ve POI ikonları açık bırakılır.
internal val SATELLITE_HIDDEN_RENDERER_LAYERS = listOf(
    "background",
    "building",
    "su_alani",
    "dunya_su",
    "arazi_kullanimi",
    "dunya_buzul",
    "dunya_arazi_ortusu",
    "yerlesik_alan",
    "dunya_yerlesik_alan",
    "ulke_sinir",
    "dunya_ulke_alan"
)

private val vectorTileStyleRepository = VectorTileStyleRepository(
    config = VectorTileStyleRepository.Config(
        vectorMinZoom = 0,
        vectorMaxZoom = VECTOR_TILE_MAX_ZOOM,
        vectorTileUrl = BaseSettings.BASE_TILE_URL_PBF,
        worldMinZoom = 0,
        worldMaxZoom = WORLD_TILE_MAX_ZOOM,
        worldTileUrl = BaseSettings.WORLD_TILE_URL_PBF,
        cacheDatabasePath = { context ->
            context.filesDir.path + "/vectortile_combined_v1.cachetile.db"
        }
    ),
    tokenManagerProvider = { GatewayAuthConfigurator.configure() },
    cacheEntryCount = 4
)

private data class IndoorOverlayBundle(
    val layer: VectorTileLayer,
    val decoder: MBVectorTileDecoder
)

// Taban katman olarak kullanılan raster (harita) katmanını oluşturur.
fun getRasterTileLayer(
    context: Context,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
): RasterTileLayer {
    val isOfflineMapEnabled = sharedPreferencesManager?.getMapState("auto_download_map")
    if (mapSettingsViewModel.isDarkMode) {
        mapViewModel.runtime.httpTileDataSource =
            HTTPTileDataSource(5, 18, BaseSettings.DARK_MODE_BASE_TILE_URL)
    } else {
        mapViewModel.runtime.httpTileDataSource =
            HTTPTileDataSource(0, 18, BaseSettings.BASE_TILE_URL)
    }

    mapViewModel.runtime.httpTileDataSource?.subdomains =
        StringVector().apply { add("1"); add("2"); add("3") }
    mapViewModel.runtime.ybOfflineStoredDataSource = YBOfflineStoredDataSource(
        mapViewModel.runtime.httpTileDataSource,
        context.filesDir.path + ".cachetile.db"
    )

    if (isOfflineMapEnabled == true) {
        mapViewModel.updateOfflineModeActive(true)
        return RasterTileLayer(mapViewModel.runtime.ybOfflineStoredDataSource)
    }

    mapViewModel.updateOfflineModeActive(false)
    return RasterTileLayer(mapViewModel.runtime.httpTileDataSource)
}

fun getVectorTileLayer(
    context: Context,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    forAA: Boolean = false
): VectorTileLayer? {
    try {
        Log.d("MapStyle", "Vektör harita yükleniyor...")
        com.basarsoft.yolbil.utils.Log.setEnabled(true)

        val request = createVectorStyleRequest(context, mapSettingsViewModel, forAA)
        val prepared = vectorTileStyleRepository.prepareBlocking(context, request) ?: return null
        applyPreparedVectorSources(mapViewModel, mapSettingsViewModel, prepared, forAA)

        val isOfflineMapEnabled = sharedPreferencesManager?.getMapState("auto_download_map") == true
        mapViewModel.updateOfflineModeActive(isOfflineMapEnabled)
        if (isOfflineMapEnabled) {
            mapViewModel.requestOfflineDownloadConfirmation(mandatory = true)
        }

        return prepared.layer
    } catch (e: Exception) {
        Log.e("MapStyle", "Vektör katmanı oluşturulurken hata: ${e.message}")
        CrashlyticsReporter.reportTileError(e, mapViewModel.isCarMode.value)
        return null
    }
}

internal fun requestVectorTileLayer(
    context: Context,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    forAA: Boolean,
    onError: (Throwable) -> Unit = {},
    onReady: (VectorTileLayer) -> Unit
) {
    com.basarsoft.yolbil.utils.Log.setEnabled(true)
    com.basarsoft.yolbil.utils.Log.setShowInfo(true)
    com.basarsoft.yolbil.utils.Log.setShowRouteHttp(true)
    val request = createVectorStyleRequest(context, mapSettingsViewModel, forAA)
    vectorTileStyleRepository.request(
        context = context,
        request = request,
        onReady = { prepared ->
            applyPreparedVectorSources(mapViewModel, mapSettingsViewModel, prepared, forAA)
            onReady(prepared.layer)
        },
        onError = { error ->
            Log.e("MapStyle", "Vektör katmanı arka planda hazırlanamadı: ${error.message}", error)
            onError(error)
        }
    )
}

private fun createVectorStyleRequest(
    context: Context,
    mapSettingsViewModel: MapSettingsViewModel,
    forAA: Boolean
): VectorTileStyleRepository.Request {
    val selectedTheme = when (mapSettingsViewModel.themeMode.value) {
        Enums.ThemeMode.DARK -> "dark"
        Enums.ThemeMode.LIGHT -> "light"
        Enums.ThemeMode.SYSTEM -> if (isSystemDarkMode(context)) "dark" else "light"
    }
    val dimension = if (mapSettingsViewModel.is3DMode) "3d" else "2d"
    val styleAssetName = vectorStyleAssetName(forAA)
    return VectorTileStyleRepository.Request(
        target = if (forAA) {
            VectorTileStyleRepository.Target.ANDROID_AUTO
        } else {
            VectorTileStyleRepository.Target.PHONE
        },
        styleAssetName = styleAssetName,
        selectedTheme = selectedTheme,
        mapDimension = dimension,
        poiLayerNames = listOf("icn"),
        hiddenPoiCategoryTypes = mapSettingsViewModel.hiddenPoiCategories().map { it.swigValue() },
        hiddenPoiCategories = mapSettingsViewModel.hiddenPoiCategorySymbols(),
        satelliteOverlay = if (forAA) {
            sharedPreferencesManager?.getString("map_type", "default") == "satellite"
        } else {
            mapSettingsViewModel.selectedMapType.value == Enums.MapType.SATELLITE
        }
    )
}

private fun applyPreparedVectorSources(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    prepared: VectorTileStyleRepository.PreparedLayer,
    forAA: Boolean
) {
    val isOfflineMode = sharedPreferencesManager?.getMapState("auto_download_map") == true
    prepared.offlineDataSource.isCacheOnlyMode = isOfflineMode
    prepared.decoder.setStyleParameter("isRouting", mapViewModel.isRoutingStarted.value.toString())
    // Telefonun offline indirme/online datasource referansini AA kurulumu ezmemeli.
    if (!forAA) {
        mapViewModel.mapPoiDetails.dismiss()
        com.basarsoft.connectedyolbil.screens.map.poi.attachMapPoiClickListener(prepared.layer, mapViewModel, prepared.decoder)
        mapViewModel.runtime.vectorTileDecoder = prepared.decoder
        mapViewModel.runtime.ybOfflineStoredDataSource = prepared.offlineDataSource
        mapViewModel.runtime.httpTileDataSource = prepared.httpDataSource
        configurePhoneMapTypeRendererLayers(
            prepared.layer,
            mapSettingsViewModel.selectedMapType.value
        )
    } else {
        mapViewModel.runtime.vectorTileDecoderAA = prepared.decoder
    }
}

private fun configurePhoneMapTypeRendererLayers(
    layer: VectorTileLayer,
    mapType: Enums.MapType
) {
    layer.applyMapPreset(
        if (mapType == Enums.MapType.SATELLITE) {
            MapPreset.MAP_PRESET_SATELLITE_OVERLAY
        } else {
            MapPreset.MAP_PRESET_DEFAULT
        }
    )

    layer.hiddenRendererLayers = StringVector().apply {
        if (mapType == Enums.MapType.SATELLITE) {
            SATELLITE_HIDDEN_RENDERER_LAYERS.forEach(::add)
        }
    }
}

private fun ensureIndoorAssetsExtracted(context: Context): Pair<File, File>? {
    return try {
        BaseSettings.ensureIndoorMapDir(context)
        val mbtilesFile = BaseSettings.indoorMbtilesFile(context)
        val styleFile = BaseSettings.indoorStyleFile(context)

        copyAssetIfNeeded(context, BaseSettings.INDOOR_MBTILES_ASSET, mbtilesFile)
        copyAssetIfNeeded(context, BaseSettings.INDOOR_STYLE_ASSET, styleFile)

        if (!mbtilesFile.exists() || !styleFile.exists()) {
            null
        } else {
            mbtilesFile to styleFile
        }
    } catch (throwable: Throwable) {
        Log.w(INDOOR_TAG, "Indoor asset extraction failed: ${throwable.message}")
        null
    }
}

private fun copyAssetIfNeeded(context: Context, assetPath: String, targetFile: File) {
    val assetBytes = context.assets.open(assetPath).use { it.readBytes() }
    if (targetFile.exists() && targetFile.length() == assetBytes.size.toLong()) {
        return
    }
    targetFile.outputStream().use { it.write(assetBytes) }
}

private fun createIndoorOverlayLayer(
    context: Context,
    mapSettingsViewModel: MapSettingsViewModel
): IndoorOverlayBundle? {
    val extracted = ensureIndoorAssetsExtracted(context) ?: return null
    val (mbtilesFile, styleFile) = extracted

    return try {
        val styleBytes = styleFile.readBytes()
        val assetPackage = ZippedAssetPackage(BinaryData(styleBytes))
        val compiledStyleSet = CompiledStyleSet(assetPackage, "inavistyle")
        val decoder = MBVectorTileDecoder(compiledStyleSet).apply {
            val selectedTheme = if (mapSettingsViewModel.isDarkMode) "dark" else "light"
            setStyleParameter("selectedTheme", selectedTheme)
            setStyleParameter("floorIndex", "0")
            setStyleParameter("buildingDisplay", "outdoor")
            setStyleParameter("emergencyMode", "false")
        }
        val layer = VectorTileLayer(MBTilesTileDataSource(mbtilesFile.absolutePath), decoder).apply {
            labelRenderOrder = VectorTileRenderOrder.VECTOR_TILE_RENDER_ORDER_LAST
            buildingRenderOrder = VectorTileRenderOrder.VECTOR_TILE_RENDER_ORDER_LAYER
        }
        IndoorOverlayBundle(layer = layer, decoder = decoder)
    } catch (throwable: Throwable) {
        Log.w(INDOOR_TAG, "Indoor overlay layer could not be created: ${throwable.message}")
        null
    }
}

fun attachIndoorOverlayLayer(
    context: Context,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    forAA: Boolean = false
) {
    val runtime = mapRuntimeController
    val previousLayer = if (forAA) AutoMapRuntime.indoorOverlayLayerAA else PhoneMapRuntime.indoorOverlayLayer
    val previousDecoder = if (forAA) AutoMapRuntime.indoorTileDecoderAA else PhoneMapRuntime.indoorTileDecoder
    val baseLayer = if (forAA) runtime.vectorLayerAA else runtime.vectorLayer

    // Mevcut MBTiles katmanını söküp yeniden oluşturma.
    // Katman ve datasource aynı kalır; yalnızca indoor stilinin tema parametresi güncellenir.
    if (previousLayer != null && previousDecoder != null) {
        val selectedTheme = if (mapSettingsViewModel.isDarkMode) "dark" else "light"
        runCatching {
            previousDecoder.setStyleParameter("selectedTheme", selectedTheme)
        }
        return
    }

    val overlayBundle = createIndoorOverlayLayer(context, mapSettingsViewModel) ?: run {
        if (forAA) {
            runtime.mapViewAA?.let { mapView ->
                previousLayer?.let { layer -> runCatching { mapView.layers.remove(layer) } }
            }
        } else {
            runtime.mapView?.let { mapView ->
                previousLayer?.let { layer -> runCatching { mapView.layers.remove(layer) } }
            }
            PhoneMapRuntime.indoorTileDecoder = null
        }
        if (forAA) {
            AutoMapRuntime.indoorOverlayLayerAA = null
            AutoMapRuntime.indoorTileDecoderAA = null
        } else {
            PhoneMapRuntime.indoorOverlayLayer = null
        }
        return
    }
    val newLayer = overlayBundle.layer

    if (forAA) {
        val mapView = runtime.mapViewAA ?: return
        previousLayer?.let { layer -> runCatching { mapView.layers.remove(layer) } }
        baseLayer?.let { layer -> runCatching { mapView.layers.remove(layer) } }
        baseLayer?.let { layer -> runCatching { mapView.layers.add(layer) } }
        runCatching { mapView.layers.add(newLayer) }
    } else {
        val mapView = runtime.mapView ?: return
        previousLayer?.let { layer -> runCatching { mapView.layers.remove(layer) } }
        baseLayer?.let { layer -> runCatching { mapView.layers.remove(layer) } }
        baseLayer?.let { layer -> runCatching { mapView.layers.add(layer) } }
        runCatching { mapView.layers.add(newLayer) }
    }

    if (forAA) {
        AutoMapRuntime.indoorOverlayLayerAA = newLayer
        AutoMapRuntime.indoorTileDecoderAA = overlayBundle.decoder
    } else {
        PhoneMapRuntime.indoorOverlayLayer = newLayer
        PhoneMapRuntime.indoorTileDecoder = overlayBundle.decoder
        placeTrafficLayerAboveBase(mapViewModel)
        bringPhoneOverlayLayersToFront(mapViewModel)
    }
}

private fun getSatelliteTileLayer(
    mapViewModel: MapViewModel,
    tileUrl: String
): RasterTileLayer {
    Log.d(
        MAP_TYPE_TAG,
        "Satellite datasource olusturuluyor: $tileUrl"
    )
    val satelliteTileDataSource = HTTPTileDataSource(0, 22, tileUrl).apply {
        isMaxAgeHeaderCheck = true
    }
    mapViewModel.runtime.satelliteTileDataSource = satelliteTileDataSource

    return RasterTileLayer(satelliteTileDataSource)
}

fun applyMapTypeLayers(
    context: Context,
    mapView: MapView,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    val runtime = mapViewModel.runtime
    val selectedMapType = mapSettingsViewModel.selectedMapType.value
    val currentVectorLayer = runtime.vectorLayer ?: run {
        requestVectorTileLayer(
            context = context,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel,
            forAA = false
        ) { preparedLayer ->
            if (runtime.mapView !== mapView) return@requestVectorTileLayer
            mapView.layers.insert(0, preparedLayer)
            runtime.vectorLayer = preparedLayer
            applyMapTypeLayers(
                context = context,
                mapView = mapView,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel
            )
        }
        return
    }
    val satelliteLayer = if (selectedMapType == Enums.MapType.SATELLITE) {
        runtime.rasterLayer ?: getSatelliteTileLayer(
            mapViewModel,
            BaseSettings.SATELLITE_TILE_URL
        ).also {
            runtime.rasterLayer = it
        }
    } else {
        runtime.rasterLayer
    }

    mutateMapLayersSafely(mapView) {
        if (!mapView.layers.containsLayer(currentVectorLayer)) {
            mapView.layers.add(currentVectorLayer)
        }

        PhoneMapRuntime.indoorOverlayLayer?.let { layer ->
            if (!mapView.layers.containsLayer(layer)) {
                mapView.layers.add(layer)
            }
        }

        val isSatellite = selectedMapType == Enums.MapType.SATELLITE
        runtime.vectorTileDecoder?.setStyleParameter("isHybrid", isSatellite.toString())
        configurePhoneMapTypeRendererLayers(currentVectorLayer, selectedMapType)
        if (isSatellite) {
            satelliteLayer?.let { layer ->
                if (!mapView.layers.containsLayer(layer)) {
                    // Raster tabanı en alta ekle; rota ve marker katmanlarının sırasına dokunma.
                    mapView.layers.insert(0, layer)
                }
                layer.isVisible = true
            }
        } else {
            // Native GL thread katmanı hâlâ kullanıyor olabilir. Silmek yerine görünmez tut.
            satelliteLayer?.isVisible = false
        }
    }
}

/**
 * Harita tipini uygular.
 *
 * **Hizli yol (varsayilan).** Harita tipinin vektor katmanina etkisi yalniz iki sey:
 * `applyMapPreset` ve gizlenen renderer katmanlari. Ikisini de `applyMapTypeLayers`
 * icindeki `configurePhoneMapTypeRendererLayers` mevcut katmana uyguluyor; raster uydu
 * katmanini da gorunur/gorunmez yapiyor. Eskiden katman bastan kuruluyordu
 * (`requestVectorTileLayer` -> yeni decoder, yeni `VectorTileLayer`): ekrandaki butun
 * karolar yeniden cozulup GL'e yukleniyor ve gozle gorulur bir bekleme olusuyordu.
 *
 * **`forceRebuild = true`.** Katmani gercekten yeniden kurar. POI gorunurlugu gibi
 * ayarlar decoder'a kurulum aninda islendigi icin (bkz. `createVectorStyleRequest`)
 * degistiklerinde bu yol gerekiyor; cagiran harita tipini degistirmese bile.
 */
fun reloadMapTypeLayers(
    context: Context,
    mapView: MapView,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    selectedMapType: Enums.MapType,
    forceRebuild: Boolean = false
) {
    if (!forceRebuild) {
        if (mapSettingsViewModel.selectedMapType.value == selectedMapType) return
        mapSettingsViewModel.selectedMapType.value = selectedMapType
        applyMapTypeLayers(
            context = context,
            mapView = mapView,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel
        )
        mapView.requestRender()
        return
    }

    synchronized(mapSettingsViewModel) {
        if (mapSettingsViewModel.isMapTypeSwitching) {
            mapSettingsViewModel.pendingMapTypeSelection = selectedMapType
            return
        }
        mapSettingsViewModel.isMapTypeSwitching = true
    }

    fun finishSwitch() {
        synchronized(mapSettingsViewModel) {
            mapSettingsViewModel.isMapTypeSwitching = false
            mapSettingsViewModel.pendingMapTypeSelection = null
        }
    }

    lateinit var applyTarget: (Enums.MapType) -> Unit
    applyTarget = { targetMapType ->
        mapSettingsViewModel.selectedMapType.value = targetMapType
        requestVectorTileLayer(
            context = context,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel,
            forAA = false,
            onError = { finishSwitch() }
        ) { replacementLayer ->
            if (mapViewModel.runtime.mapView !== mapView) {
                finishSwitch()
                return@requestVectorTileLayer
            }
            mutateMapLayersSafely(mapView) {
                val oldLayer = mapViewModel.runtime.vectorLayer
                val oldLayerIndex = oldLayer?.let(mapView.layers::indexOfLayer) ?: -1
                oldLayer?.let { runCatching { mapView.layers.remove(it) } }
                if (oldLayerIndex >= 0) {
                    mapView.layers.insert(
                        oldLayerIndex.coerceAtMost(mapView.layers.count()),
                        replacementLayer
                    )
                } else {
                    mapView.layers.insert(0, replacementLayer)
                }
                mapViewModel.runtime.vectorLayer = replacementLayer
            }
            applyMapTypeLayers(
                context = context,
                mapView = mapView,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel
            )

            val nextTarget = synchronized(mapSettingsViewModel) {
                val pending = mapSettingsViewModel.pendingMapTypeSelection
                mapSettingsViewModel.pendingMapTypeSelection = null
                pending
            }
            if (nextTarget != null && nextTarget != targetMapType) {
                applyTarget(nextTarget)
            } else {
                finishSwitch()
            }
        }
    }
    applyTarget(selectedMapType)
}

fun reloadVectorTileLayer(
    context: Context,
    mapView: MapView,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    selectedMode: Enums.ThemeMode
) {
    mapSettingsViewModel.themeMode.value = selectedMode
    sharedPreferencesManager?.saveThemeMode(selectedMode)

    if (selectedMode == Enums.ThemeMode.SYSTEM) {
        sharedPreferencesManager?.saveSetting("phone_system_dark", isSystemDarkMode(context))
    }

    val selectedTheme = when (selectedMode) {
        Enums.ThemeMode.DARK -> "dark"
        Enums.ThemeMode.LIGHT -> "light"
        Enums.ThemeMode.SYSTEM -> if (isSystemDarkMode(context)) "dark" else "light"
    }
    mapSettingsViewModel.selectedThemeVectorTileLayer = selectedTheme


    val currentDecoder = mapViewModel.runtime.vectorTileDecoder
    if (currentDecoder != null && mapViewModel.runtime.vectorLayer != null) {
        currentDecoder.setStyleParameter("selectedTheme", selectedTheme)
        mapViewModel.runtime.indoorTileDecoder?.setStyleParameter("selectedTheme", selectedTheme)
        mapView.requestRender()
        return
    }

    requestVectorTileLayer(
        context = context,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        forAA = false
    ) { newLayer ->
        // Activity/MapView bu sirada yenilendiyse eski ekrana hazirlanan sonucu uygulama.
        if (mapViewModel.runtime.mapView !== mapView) return@requestVectorTileLayer
        mutateMapLayersSafely(mapView) {
            val oldLayerIndex = mapViewModel.runtime.vectorLayer?.let { oldLayer ->
                mapView.layers.indexOfLayer(oldLayer)
            } ?: -1
            mapViewModel.runtime.vectorLayer?.let { oldLayer ->
                runCatching { mapView.layers.remove(oldLayer) }
            }
            if (oldLayerIndex >= 0) {
                mapView.layers.insert(oldLayerIndex.coerceAtMost(mapView.layers.count()), newLayer)
            } else {
                mapView.layers.insert(0, newLayer)
            }
            mapViewModel.runtime.vectorLayer = newLayer
            attachIndoorOverlayLayer(context, mapViewModel, mapSettingsViewModel)
            if (mapViewModel.runtime.isTrafficLayerAttached.value) {
                placeTrafficLayerAboveBase(mapViewModel)
            }
        }
    }
}

private inline fun mutateMapLayersSafely(mapView: MapView, block: () -> Unit) {
    val wasRenderDisabled = runCatching { mapView.isRenderDisabled }.getOrDefault(false)
    runCatching { mapView.setRenderDisabled(true) }
    try {
        synchronized(mapView) {
            block()
        }
    } finally {
        runCatching { mapView.setRenderDisabled(wasRenderDisabled) }
        if (!wasRenderDisabled) {
            runCatching { mapView.requestRender() }
        }
    }
}

private fun com.basarsoft.yolbil.components.Layers.containsLayer(target: Layer): Boolean {
    for (index in 0 until count()) {
        if (get(index) == target) return true
    }
    return false
}

private fun com.basarsoft.yolbil.components.Layers.indexOfLayer(target: Layer): Int {
    for (index in 0 until count()) {
        if (get(index) == target) return index
    }
    return -1
}

private fun bringPhoneOverlayLayersToFront(mapViewModel: MapViewModel) {
    val runtime = mapViewModel.runtime
    val mapView = runtime.mapView ?: return
    listOf<Layer?>(
        runtime.vectorLayerMarker,
        runtime.blueDotVectorLayer,
        runtime.poiVectorLayerMarker,
        runtime.poiBalloonPopupVectorLayerMarker
    ).forEach { layer ->
        layer ?: return@forEach
        runCatching { mapView.layers.remove(layer) }
        runCatching { mapView.layers.add(layer) }
    }
}

private fun MapSettingsViewModel.hiddenPoiCategories(): List<POICategory> =
    Enums.PoiVisibilityType.values().mapNotNull { poiType ->
        poiType.toSdkPoiCategory().takeIf { !isPoiCategoryVisible(poiType) }
    }

private fun MapSettingsViewModel.hiddenPoiCategorySymbols(): List<String> =
    Enums.PoiVisibilityType.values()
        .filterNot(::isPoiCategoryVisible)
        .flatMap(Enums.PoiVisibilityType::styleSymbols)
        .distinct()

private fun Enums.PoiVisibilityType.styleSymbols(): List<String> =
    when (this) {
        Enums.PoiVisibilityType.PHARMACY -> listOf("eczane", "saglik_eczane")
        Enums.PoiVisibilityType.HOSPITAL -> listOf(
            "hastane", "saglik_hastane", "acil_servis", "saglik_acilservis"
        )
        Enums.PoiVisibilityType.SCHOOL -> listOf(
            "okul", "egitim_kurumlari", "egitim_kurumlari_diger", "egitim_diger"
        )
        Enums.PoiVisibilityType.PLACE_OF_WORSHIP -> listOf(
            "cami", "dini_cami", "kilise", "dini_kilise", "sinagog", "dini_sinagog"
        )
        Enums.PoiVisibilityType.FUEL -> listOf("akaryakit_istasyonu", "karayolu_akaryakit_lpg")
        Enums.PoiVisibilityType.CHARGING_STATION -> listOf(
            "arac_sarj_istasyonu", "karayolu_arac_sarj"
        )
        Enums.PoiVisibilityType.RESTAURANT -> listOf(
            "restoran",
            "yemeicme_restoran",
            "yemeicme_restoran_asya",
            "yemeicme_restoran_deniz",
            "yemeicme_restoran_italyan",
            "yemeicme_lokanta_hizli_yemek",
            "lokanta_cin_japon",
            "lokanta_deniz_urunleri",
            "lokanta_ev_yemekleri",
            "lokanta_italyan",
            "lokanta_kebap",
            "lokanta_kofte_izgara",
            "tavuk_restoran"
        )
        Enums.PoiVisibilityType.BANK -> listOf("banka", "banka_atm", "finans_atm")
        Enums.PoiVisibilityType.POLICE -> listOf("polis", "emniyet")
        Enums.PoiVisibilityType.BUS -> listOf("otobus_duragi")
        Enums.PoiVisibilityType.PARKING -> listOf(
            "karayolu_otopark", "otopark_acik_genel", "otopark_acik_ozel", "otopark_kapali"
        )
        Enums.PoiVisibilityType.HOTEL -> listOf("otel", "turizm_konaklama")
        Enums.PoiVisibilityType.PARK -> listOf("park", "yesil_alanlar", "yesilalan_diger")
        Enums.PoiVisibilityType.CAFE -> listOf("kafe", "yemeicme_kafe_cay", "cay_ocagi")
    }

private fun Enums.PoiVisibilityType.toSdkPoiCategory(): POICategory =
    when (this) {
        Enums.PoiVisibilityType.PHARMACY -> POICategory.POI_CATEGORY_PHARMACY
        Enums.PoiVisibilityType.HOSPITAL -> POICategory.POI_CATEGORY_HOSPITAL
        Enums.PoiVisibilityType.SCHOOL -> POICategory.POI_CATEGORY_SCHOOL
        Enums.PoiVisibilityType.PLACE_OF_WORSHIP -> POICategory.POI_CATEGORY_PLACE_OF_WORSHIP
        Enums.PoiVisibilityType.FUEL -> POICategory.POI_CATEGORY_FUEL
        Enums.PoiVisibilityType.CHARGING_STATION -> POICategory.POI_CATEGORY_CHARGING_STATION
        Enums.PoiVisibilityType.RESTAURANT -> POICategory.POI_CATEGORY_RESTAURANT
        Enums.PoiVisibilityType.BANK -> POICategory.POI_CATEGORY_BANK
        Enums.PoiVisibilityType.POLICE -> POICategory.POI_CATEGORY_POLICE
        Enums.PoiVisibilityType.BUS -> POICategory.POI_CATEGORY_BUS
        Enums.PoiVisibilityType.PARKING -> POICategory.POI_CATEGORY_PARKING
        Enums.PoiVisibilityType.HOTEL -> POICategory.POI_CATEGORY_HOTEL
        Enums.PoiVisibilityType.PARK -> POICategory.POI_CATEGORY_PARK
        Enums.PoiVisibilityType.CAFE -> POICategory.POI_CATEGORY_CAFE
    }
