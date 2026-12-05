package com.basarsoft.connectedyolbil.auto.map

// Android Auto harita ortamini kurmak ve baglamak icin gereken islemleri icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.Manifest
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.content.res.Configuration
import androidx.annotation.RequiresPermission
import androidx.car.app.CarContext
import androidx.compose.ui.graphics.toArgb
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.screens.map.poi.AAPoiClickListener
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.MyClusterElementBuilder
import com.basarsoft.connectedyolbil.core.prefs.appPreferences as sharedPreferencesManager
import com.basarsoft.connectedyolbil.screens.map.logic.applyBlueDotAppearanceHeadless
import com.basarsoft.connectedyolbil.screens.map.logic.applyAndroidAutoLowAccuracyStyle
import com.basarsoft.connectedyolbil.screens.map.logic.attachTrafficLayer
import com.basarsoft.connectedyolbil.screens.map.logic.placeTrafficLayerAboveBase
import com.basarsoft.connectedyolbil.screens.map.logic.getRasterTileLayer
import com.basarsoft.connectedyolbil.screens.map.logic.requestVectorTileLayer
import com.basarsoft.connectedyolbil.screens.map.logic.reapplySavedBlueDotIcon
import com.basarsoft.connectedyolbil.screens.map.logic.detachTrafficLayer
import com.basarsoft.connectedyolbil.screens.map.navigation.KalmanFilter
import com.basarsoft.connectedyolbil.auto.state.AANavigationDataHolder
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import kotlin.math.roundToInt
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.MapRange
import com.basarsoft.yolbil.core.StringVector
import com.basarsoft.yolbil.core.Variant
import com.basarsoft.yolbil.datasources.BlueDotDataSource
import com.basarsoft.yolbil.datasources.HTTPTileDataSource
import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import com.basarsoft.yolbil.layers.ClusteredVectorLayer
import com.basarsoft.yolbil.layers.MapPreset
import com.basarsoft.yolbil.layers.RasterTileLayer
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.layers.VectorTileLayer
import com.basarsoft.yolbil.location.GPSLocationSource
import com.basarsoft.yolbil.location.Location
import com.basarsoft.yolbil.location.LocationListener
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import com.basarsoft.yolbil.ui.AndroidAutoMapView
import com.basarsoft.yolbil.ui.MapEventListener
import com.basarsoft.yolbil.ui.MapInteractionInfo
import com.basarsoft.yolbil.vectorelements.BalloonPopup
import com.basarsoft.yolbil.vectorelements.Marker
import com.basarsoft.yolbil.vectorelements.VectorElementVector
import com.basarsoft.yolbil.utils.BitmapUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val aaHudSpeedKalman = KalmanFilter(0.1f, 1f)

fun resolveEffectiveThemeModeAA(ctx: Context, mode: Enums.ThemeMode): Enums.ThemeMode {
    if (mode != Enums.ThemeMode.SYSTEM) return mode
    val phoneContext = runCatching { MyApplication.instance }.getOrNull() ?: ctx
    val nightMode = phoneContext.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    return if (nightMode == Configuration.UI_MODE_NIGHT_YES) Enums.ThemeMode.DARK else Enums.ThemeMode.LIGHT
}

fun aaDisplayThemeMode(userMode: Enums.ThemeMode, hostDark: Boolean): Enums.ThemeMode =
    if (hostDark || userMode == Enums.ThemeMode.DARK) Enums.ThemeMode.DARK else Enums.ThemeMode.LIGHT

// Tema/vektör katmanını AA tarafında yeniden yükler
fun reloadVectorTileLayerAA(
    context: Context,
    mapView: AndroidAutoMapView,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    selectedMode: Enums.ThemeMode,
    persistSelection: Boolean = true
) {
    // NOTE:
    // - AA/CarContext configuration çoğu araçta "night" olur ve SYSTEM seçiminde yanlışlıkla dark'a düşer.
    // - Ayrıca AAYolbilBridge host tema değişiminde bu fonksiyonu çağırır; persistSelection=false ile
    //   kullanıcı seçimini (prefs) ezmemesini sağlarız.
    val userMode = selectedMode
    val effectiveMode = resolveEffectiveThemeModeAA(context, selectedMode)
    val effectiveTheme = if (effectiveMode == Enums.ThemeMode.DARK) "dark" else "light"

    if (persistSelection) {
        mapSettingsViewModel.themeMode.value = userMode
        runCatching { sharedPreferencesManager?.saveThemeMode(userMode) }
    }

    val targetStyle = effectiveTheme
    val oldLayer = mapViewModel.runtime.vectorLayerAA
    val currentDecoder = mapViewModel.runtime.vectorTileDecoderAA
    if (oldLayer != null && currentDecoder != null) {
        currentDecoder.setStyleParameter("selectedTheme", effectiveTheme)
        currentDecoder.setStyleParameter(
            "mapDimension", if (mapSettingsViewModel.is3DMode) "3d" else "2d"
        )
        mapViewModel.runtime.indoorTileDecoderAA?.setStyleParameter(
            "selectedTheme", effectiveTheme
        )
        mapSettingsViewModel.selectedStyleVectorTileLayerAA = targetStyle
        mapView.requestRender()
        runCatching {
            com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame()
        }
        return
    }

    val previousVmMode = mapSettingsViewModel.themeMode.value
    mapSettingsViewModel.themeMode.value = effectiveMode
    requestVectorTileLayer(
        context = context,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        forAA = true
    ) { newLayer ->
        // Istek hazirlanirken AA kapandiysa native katmani artik gecersiz MapView'e baglama.
        if (mapViewModel.runtime.mapViewAA !== mapView) return@requestVectorTileLayer

        mapSettingsViewModel.selectedStyleVectorTileLayerAA = targetStyle
        val currentLayer = mapViewModel.runtime.vectorLayerAA
        var currentLayerIndex = -1
        if (currentLayer != null) {
            for (index in 0 until mapView.layers.count()) {
                if (mapView.layers.get(index) == currentLayer) {
                    currentLayerIndex = index
                    break
                }
            }
            runCatching { mapView.layers.remove(currentLayer) }
        }
        // Raster katman varsa kaldır (tema değişiminde vektöre geçiş yapılabilir)
        runCatching { mapViewModel.runtime.rasterLayerAA?.let { mapView.layers.remove(it) } }

        if (currentLayerIndex >= 0) {
            mapView.layers.insert(currentLayerIndex.coerceAtMost(mapView.layers.count()), newLayer)
        } else {
            mapView.layers.insert(0, newLayer)
        }
        mapViewModel.runtime.vectorLayerAA = newLayer
        mapViewModel.runtime.navigationUsageAA?.initializeSnapLocationProxyAA(mapViewModel)
        attachIndoorOverlayLayer(context, mapViewModel, mapSettingsViewModel, forAA = true)
        // AA tarafındaki rota katmanlarını tekrar tak
        runCatching { mapViewModel.runtime.navigationUsageAA?.attachRouteLayersToAA(mapViewModel) }
        // Vektör katman yenilendikten sonra AA'nın kendi uydu tercihini yeniden uygula
        val isAASatelliteAfterTheme = sharedPreferencesManager?.getString("map_type", "default") == "satellite"
        if (isAASatelliteAfterTheme) {
            runCatching { applyMapTypeLayersAA(mapView, mapViewModel, mapSettingsViewModel, Enums.MapType.SATELLITE) }
        }
        if (mapSettingsViewModel.liveTraffic.value) {
            if (mapViewModel.runtime.isTrafficLayerAttachedAA.value) {
                placeTrafficLayerAboveBase(mapViewModel, forAA = true)
            } else {
                attachTrafficLayer(context, mapViewModel, forAA = true)
            }
        } else {
            detachTrafficLayer(mapViewModel, forAA = true)
        }
        // Stil arka planda hazirlandigi icin ilk AA frame'i katman eklenmeden once
        // cizilmis olabilir. Yeni katman baglandiktan sonra tek bir taze frame iste.
        runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame() }
    }
    mapSettingsViewModel.themeMode.value = previousVmMode
}

// AA tarafında çevrimdışı/çevrimiçi temel katmanı uygular
fun applyBaseLayerAA(
    context: Context,
    mapView: AndroidAutoMapView,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {

    // Yeni taban katmani hazirlanana kadar mevcut vektor katmani ekranda kalir.
    // Boylece offline/online gecisinde bos veya siyah kare olusmaz.
    runCatching { mapViewModel.runtime.rasterLayerAA?.let { mapView.layers.remove(it) } }

    // DataSource modu


    requestVectorTileLayer(
        context = context,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        forAA = true
    ) { vectorLayer ->
        if (mapViewModel.runtime.mapViewAA !== mapView) return@requestVectorTileLayer
        mapViewModel.runtime.vectorLayerAA?.let { oldLayer ->
            runCatching { mapView.layers.remove(oldLayer) }
        }
        mapView.layers.insert(0, vectorLayer)
        mapViewModel.runtime.vectorLayerAA = vectorLayer
        mapViewModel.runtime.navigationUsageAA?.initializeSnapLocationProxyAA(mapViewModel)
        val isAASatelliteAfterBase = sharedPreferencesManager?.getString("map_type", "default") == "satellite"
        if (isAASatelliteAfterBase) {
            runCatching { applyMapTypeLayersAA(mapView, mapViewModel, mapSettingsViewModel, Enums.MapType.SATELLITE) }
        }
        runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame() }
    }
    attachIndoorOverlayLayer(context, mapViewModel, mapSettingsViewModel, forAA = true)

    if (mapSettingsViewModel.liveTraffic.value) {
        detachTrafficLayer(mapViewModel, forAA = true)
        attachTrafficLayer(context, mapViewModel, forAA = true)
    } else {
        detachTrafficLayer(mapViewModel, forAA = true)
    }

    // Rota katmanları tekrar tak
    runCatching { mapViewModel.runtime.navigationUsageAA?.attachRouteLayersToAA(mapViewModel) }
}

// AA haritasını sadece AA kaynaklarıyla hazırlar; telefon bağımlı değildir
@RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
fun initMapForAA(
    base: AndroidAutoMapView,
    ctx: Context,
    vm: MapViewModel,
    settings: MapSettingsViewModel
) {
    vm.runtime.aaSurfaceReady = false
    AppSession.setLastKnowLocation(AppSession.getLastKnowLocationBackground())
    base.options.baseProjection = EPSG4326()
    base.options.setZoomRange(MapRange(4f, 20f))
    base.options.setTiltRange(MapRange(50f, 90f))
    base.setTilt(65f, 0f)

    // SYSTEM modunda CarContext "night" döndürebildiği için, AA açılışında effectiveMode'u resolve ederek katmanı üret.
    val userMode = settings.themeMode.value
    val hostDark = (ctx as? CarContext)?.isDarkMode
    val effectiveMode = if (hostDark != null) {
        aaDisplayThemeMode(userMode, hostDark)
    } else {
        resolveEffectiveThemeModeAA(ctx, userMode)
    }
    val prev = settings.themeMode.value
    settings.themeMode.value = effectiveMode
    requestVectorTileLayer(
        context = ctx,
        mapViewModel = vm,
        mapSettingsViewModel = settings,
        forAA = true
    ) { vectorLayer ->
        if (vm.runtime.mapViewAA !== base) return@requestVectorTileLayer
        vm.runtime.vectorLayerAA?.let { oldLayer ->
            runCatching { base.layers.remove(oldLayer) }
        }
        base.layers.insert(0, vectorLayer)
        vm.runtime.vectorLayerAA = vectorLayer
        vm.runtime.navigationUsageAA?.initializeSnapLocationProxyAA(vm)
        // Kaydedilmiş harita tipini vektör katman hazır olduğunda uygula
        val savedMapType = if (sharedPreferencesManager?.getString("map_type", "default") == "satellite")
            Enums.MapType.SATELLITE else Enums.MapType.DEFAULT
        if (savedMapType == Enums.MapType.SATELLITE) {
            runCatching { applyMapTypeLayersAA(base, vm, settings, Enums.MapType.SATELLITE) }
        }
        runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame() }
    }
    settings.themeMode.value = prev
    val raster = getRasterTileLayer(ctx, vm, settings)
    val isOffline = sharedPreferencesManager?.getMapState("auto_download_map") == true

    vm.updateOfflineModeActive(isOffline)
    attachIndoorOverlayLayer(ctx, vm, settings, forAA = true)
    if (settings.liveTraffic.value) {
        attachTrafficLayer(ctx, vm, forAA = true)
    } else {
        detachTrafficLayer(vm, forAA = true)
    }

    if (vm.runtime.gpsLocationSourceAA == null) vm.runtime.gpsLocationSourceAA = GPSLocationSource(ctx)
    // Durum Bildir gönderiminin konum ve rota kaynağı.
    com.basarsoft.connectedyolbil.traffic.TrafficEventsController.attachCar(
        context = ctx,
        gpsLocationSource = vm.runtime.gpsLocationSourceAA,
        activeRoute = { if (vm.isRoutingStarted.value) vm.runtime.navigationUsageAA?.activeRouteResultAA() else null }
    )
    // AA kaynagi telefondan bagimsizdir. Arac ekrani bagliyken yuvarlak BlueDot
    // gorunse bile telefonun pusulasi marker yonunu degistirmesin; yol/GPS hareket
    // yonu LocationSourceSnapProxy tarafindan belirlenmeye devam etsin.
    vm.runtime.gpsLocationSourceAA?.setPedestrianCompassHeadingEnabled(false)
    if (vm.runtime.blueDotDataSourceAA == null) {
        vm.runtime.blueDotDataSourceAA = BlueDotDataSource(EPSG4326(), vm.runtime.gpsLocationSourceAA)
        vm.runtime.blueDotDataSourceAA!!.init()
        // Düşük doğruluk uyarısı navigasyon olmadan da uygulama dilinde (SDK Localization API).
        com.basarsoft.yolbil.localization.BlueDotLocalization.attach(vm.runtime.blueDotDataSourceAA,
            com.basarsoft.connectedyolbil.support.locale.LocalizationManager.service(ctx))
        vm.runtime.blueDotDataSourceAA!!.useDefaultCenterBitmapMarker(ANDROID_AUTO_BLUE_DOT_SIZE)
    }
    vm.runtime.blueDotDataSourceAA?.let(::applyAndroidAutoLowAccuracyStyle)
    vm.runtime.blueDotDataSourceAA?.setAnimationDuration(1.0f)
    MapVMProvider.getActivity()?.let {
        reapplySavedBlueDotIcon(it, vm)
    } ?: applyBlueDotAppearanceHeadless(ctx, vm)
    if (vm.runtime.vectorDataSourceMarkerAA == null) vm.runtime.vectorDataSourceMarkerAA = LocalVectorDataSource(EPSG4326())
    if (vm.runtime.poiDataSourceMarkerAA == null) vm.runtime.poiDataSourceMarkerAA = LocalVectorDataSource(EPSG4326())
    if (vm.runtime.balloonPopupDataSourceAA == null) vm.runtime.balloonPopupDataSourceAA = LocalVectorDataSource(EPSG4326())

    attachOverlaysToAA(base, ctx, vm, settings)

    // AA navigasyon yöneticisini hazırla (lazımsa)
    if (vm.runtime.navigationUsageAA == null) {
        vm.runtime.navigationUsageAA = com.basarsoft.connectedyolbil.auto.nav.AANavigationUsage()
    }
    vm.runtime.navigationUsageAA?.initializeSnapLocationProxyAA(vm)
    vm.runtime.navigationUsageAA?.ensureBlueDotUsesSnapProxy(vm)

    base.mapEventListener = object : MapEventListener() {
        override fun onMapInteraction(mapInteractionInfo: MapInteractionInfo?) {
            if (mapInteractionInfo?.isPanAction == true || mapInteractionInfo?.isZoomAction == true) {
                vm.runtime.mapViewAA?.setFollowBlueDot(false)
                vm.runtime.aaFollowMyLocation = false
            }
            super.onMapInteraction(mapInteractionInfo)
        }
    }

    val last = AppSession.getLastKnowLocation()
    if (last == null) {
        val def = MapPos(32.768, 39.920)
        // AA tarafında ilk POI aramalarının merkez alabilmesi için AppSession'a yaz
        AppSession.setLastKnowLocation(def)
    }

    // Konum güncellemelerini AA tarafında başlat ve AppSession'ı besle
    if (!vm.runtime.aaLocationListenerAttached) {
        var didInitialRecenter = false
        vm.runtime.gpsLocationSourceAA?.addListener(object : LocationListener() {
            override fun onLocationChange(location: Location) {
                AppSession.setLastKnowLocation(location.coordinate)

                if (AANavigationDataHolder.speedHudActive || vm.isRoutingStarted.value) {
                    val speedKmh = aaHudSpeedKalman
                        .filter((location.speed * 3.6).toFloat())
                        .roundToInt()
                        .coerceAtLeast(0)
                    if (settings.currentSpeed.value != speedKmh) {
                        // Telefon manifesti ve AA HUD ayni hiz state'ini kullansin.
                        settings.updateCurrentSpeed(speedKmh)
                    }
                }

                // Native AA map/surface hazır olmadan kamera veya blue-dot güncellemesi yapma.
                if (!vm.runtime.aaSurfaceReady) return

                val map = vm.runtime.mapViewAA ?: return
                if (vm.runtime.mapViewAAWidth.value <= 0 || vm.runtime.mapViewAAHeight.value <= 0) return

                val routingStarted = vm.isRoutingStarted.value
                val routePreviewActive = !routingStarted &&
                    (AANavigationDataHolder.routeOptions.isNotEmpty() ||
                        vm.runtime.navigationUsageAA?.hasRoutePreviewAA(vm) == true)

                // Preview kamerasinin tek sahibi secili rotayi ekrana sigdiran
                // fitBounds akisidir. GPS heading/follow bu ekranda kamerayi
                // yeniden devralip rotayi saga-sola kaydirmamali; acik kalmis
                // takibi de kapatip cikiyoruz.
                if (routePreviewActive) {
                    vm.runtime.aaFollowMyLocation = false
                    runCatching { map.setFollowBlueDot(false) }
                    return
                }

                if (!routingStarted) {
                    val stableMapHeading = vm.runtime.navigationUsageAA
                        ?.snapLocationSourceProxyAA
                        ?.lastLocation
                        ?.direction
                        ?.toFloat()
                    // AA BlueDot ve kamera ayni proxy yonunu kullanir. Arac dururken
                    // ham GPS heading'i degisse bile haritayi dondurup marker'i yana
                    // cevirmeyiz; hareket basladiginda yol yonu yeniden devralinir.
                    if (location.speed >= 1.0 && stableMapHeading?.isFinite() == true) {
                        runCatching {
                            map.setMapRotation(stableMapHeading, 0.6f)
                        }
                        runCatching { AAMapControls.requestAnimationFrames() }
                    }
                }
                if (!routingStarted && !didInitialRecenter && !vm.hasPoisOnMap.value) {
                    didInitialRecenter = true
                    runCatching {
                        map.setFollowBlueDot(true, 19f, 0.6f)
                    }
                    vm.runtime.aaFollowMyLocation = true
                }
            }
        })
        vm.runtime.aaLocationListenerAttached = true
    }
    runCatching { vm.runtime.gpsLocationSourceAA?.startLocationUpdates() }
}

fun applyMapTypeLayersAA(
    mapView: AndroidAutoMapView,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    selectedMapType: Enums.MapType
) {
    val runtime = mapViewModel.runtime
    val vectorLayer = runtime.vectorLayerAA ?: return

    val isSatellite = selectedMapType == Enums.MapType.SATELLITE
    runtime.vectorTileDecoderAA?.setStyleParameter("isHybrid", isSatellite.toString())
    val satelliteLayer = if (isSatellite) {
        runtime.rasterLayerAA ?: run {
            val ds = HTTPTileDataSource(0, 22, BaseSettings.SATELLITE_TILE_URL).apply {
                isMaxAgeHeaderCheck = true
            }
            runtime.satelliteTileDataSourceAA = ds
            RasterTileLayer(ds).also { runtime.rasterLayerAA = it }
        }
    } else {
        runtime.rasterLayerAA
    }

    vectorLayer.applyMapPreset(
        if (isSatellite) MapPreset.MAP_PRESET_SATELLITE_OVERLAY
        else MapPreset.MAP_PRESET_DEFAULT
    )
    vectorLayer.hiddenRendererLayers = StringVector().apply {
        if (isSatellite) {
            SATELLITE_HIDDEN_RENDERER_LAYERS.forEach(::add)
        }
    }

    if (isSatellite) {
        satelliteLayer?.let { layer ->
            val alreadyAdded = (0 until mapView.layers.count()).any { mapView.layers.get(it) == layer }
            if (!alreadyAdded) {
                mapView.layers.insert(0, layer)
            }
            layer.isVisible = true
        }
    } else {
        satelliteLayer?.isVisible = false
    }

    runCatching { AAMapControls.requestSingleFrame() }
}

// AA tarafı için overlay katmanları tak/çıkar
fun attachOverlaysToAA(
    base: AndroidAutoMapView,
    ctx: Context,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    mapViewModel.runtime.savedPlaceLayerAA?.let { runCatching { base.layers.remove(it) } }
    mapViewModel.runtime.vectorLayerMarkerAA?.let { runCatching { base.layers.remove(it) } }
    mapViewModel.runtime.poiVectorLayerMarkerAA?.let { runCatching { base.layers.remove(it) } }
    mapViewModel.runtime.poiBalloonPopupVectorLayerAA?.let { runCatching { base.layers.remove(it) } }
    mapViewModel.runtime.customPopupVectorLayerAA?.let { runCatching { base.layers.remove(it) } }
    mapViewModel.runtime.blueDotVectorLayerAA?.let { runCatching { base.layers.remove(it) } }

    mapViewModel.runtime.vectorLayerMarkerAA = null
    mapViewModel.runtime.poiVectorLayerMarkerAA = null
    mapViewModel.runtime.poiBalloonPopupVectorLayerAA = null
    mapViewModel.runtime.customPopupVectorLayerAA = null
    mapViewModel.runtime.blueDotVectorLayerAA = null
    mapViewModel.runtime.savedPlaceLayerAA = null

    // Kalıcı ev/iş katmanı ilk eklenir; POI ve hedef markerlarının altında kalsın.
    attachSavedPlaceLayer(mapViewModel, mapSettingsViewModel, forAA = true)
    mapViewModel.runtime.vectorLayerMarkerAA = VectorLayer(mapViewModel.runtime.vectorDataSourceMarkerAA).also { base.layers.add(it) }
    mapViewModel.runtime.blueDotVectorLayerAA = VectorLayer(mapViewModel.runtime.blueDotDataSourceAA).also { base.layers.add(it) }
    if (mapViewModel.runtime.customPopupDataSourceAA == null) {
        mapViewModel.runtime.customPopupDataSourceAA = LocalVectorDataSource(EPSG4326())
    }
    mapViewModel.runtime.customPopupVectorLayerAA = VectorLayer(mapViewModel.runtime.customPopupDataSourceAA).also { base.layers.add(it) }

    mapViewModel.runtime.poiVectorLayerMarkerAA = ClusteredVectorLayer(
        mapViewModel.runtime.poiDataSourceMarkerAA, MyClusterElementBuilder(ctx, mapViewModel)
    ).apply {
        maximumClusterZoom = mapViewModel.runtime.poiVectorLayerMarker?.maximumClusterZoom ?: 18f
        vectorElementEventListener = AAPoiClickListener(mapViewModel, mapSettingsViewModel)
    }.also { base.layers.add(it) }

    // Pop-up katmanı: BalloonPopup'ları da cluster'la; yüksek zoomda gerçek popuplar çıksın
    mapViewModel.runtime.poiBalloonPopupVectorLayerAA = ClusteredVectorLayer(
        mapViewModel.runtime.balloonPopupDataSourceAA,
        MyClusterElementBuilder(ctx, mapViewModel)
    ).apply {
        // Pop-up cluster'ı biraz daha erken bırakalım ki yakın zoomda gerçek popuplar görünsün
        maximumClusterZoom = 16f
        vectorElementEventListener = AAPoiClickListener(mapViewModel, mapSettingsViewModel)
    }.also { base.layers.add(it) }

    runCatching { mapViewModel.runtime.navigationUsageAA?.attachRouteLayersToAA(mapViewModel) }
    // Tek kare çizim tetikle (katmanlar eklendikten sonra görünür olsun)
    runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame() }
}

// AA için POI çizer (telefon katmanlarından tamamen bağımsız)
suspend fun drawPoiDatasAA(
    poiList: List<Poi>, vm: MapViewModel
) {
    // AA datasource'larını hazırla (AA surface olmasa bile)
    if (vm.runtime.vectorDataSourceMarkerAA == null) vm.runtime.vectorDataSourceMarkerAA = LocalVectorDataSource(EPSG4326())
    if (vm.runtime.poiDataSourceMarkerAA == null) vm.runtime.poiDataSourceMarkerAA = LocalVectorDataSource(EPSG4326())
    if (vm.runtime.balloonPopupDataSourceAA == null) vm.runtime.balloonPopupDataSourceAA = LocalVectorDataSource(EPSG4326())

    val markerVector = VectorElementVector()
    val popupVector = VectorElementVector()

    val iconColor = vm.selectedCategoryColor.value.toArgb()
    val iconResId = vm.clusterIconResId.value
    val coloredBitmap = createColorMarkerBitmap(MyApplication.instance, iconResId, iconColor)
    val style = MarkerStyleBuilder().apply {
        bitmap = BitmapUtils.createBitmapFromAndroidBitmap(coloredBitmap)
        size = 22f
    }.buildStyle()

    var minX = Double.POSITIVE_INFINITY
    var minY = Double.POSITIVE_INFINITY
    var maxX = Double.NEGATIVE_INFINITY
    var maxY = Double.NEGATIVE_INFINITY

    withContext(Dispatchers.Default) {
        // EPSG4326 tabanında: en hızlısı direkt lon/lat
        poiList.forEach { poi ->
            val mp = MapPos(poi.lon, poi.lat)

            // bbox güncelle
            if (mp.x < minX) minX = mp.x
            if (mp.y < minY) minY = mp.y
            if (mp.x > maxX) maxX = mp.x
            if (mp.y > maxY) maxY = mp.y

            val marker = Marker(mp, style).apply {
                setMetaDataElement("id", Variant(poi.basarId.toString()))
                setMetaDataElement("type", Variant("poiDataMarkerAA"))
                setMetaDataElement("name", Variant(poi.adi ?: ""))
                setMetaDataElement("lon", Variant(poi.lon.toString()))
                setMetaDataElement("lat", Variant(poi.lat.toString()))
            }
            val popupMarker = BalloonPopup(
                mp, vm.runtime.balloonPopupStyleBuilder.buildStyle(), "", poi.adi
            ).apply {
                setMetaDataElement("id", Variant(poi.basarId.toString()))
                setMetaDataElement("type", Variant("ballonpopupAA"))
                setMetaDataElement("name", Variant(poi.adi ?: ""))
                setMetaDataElement("lon", Variant(poi.lon.toString()))
                setMetaDataElement("lat", Variant(poi.lat.toString()))
            }
            markerVector.add(marker)
            popupVector.add(popupMarker)
        }
    }

    withContext(Dispatchers.Main) {
        // Önce önceki POI'leri temizle
        vm.runtime.balloonPopupDataSourceAA?.clear()
        vm.runtime.poiDataSourceMarkerAA?.clear()

        // POI'leri AA data source'larına yaz
        vm.runtime.balloonPopupDataSourceAA?.addAll(popupVector)
        vm.runtime.poiDataSourceMarkerAA?.addAll(markerVector)

        // Surface varsa görünürlük için tek kare
        runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame() }

        // POI'lere sığdır: surface varsa odakla
        if (poiList.isNotEmpty() && minX.isFinite() && minY.isFinite() && maxX.isFinite() && maxY.isFinite()) {
            runCatching {
                vm.runtime.mapViewAA?.apply {
                    isDeviceOrientationFocused = false
                    setFollowBlueDot(false)
                    setFocusPos(MapPos((minX + maxX) / 2.0, (minY + maxY) / 2.0), 0.3f)
                    setZoom(16f, 0.3f)
                }
                vm.runtime.aaFollowMyLocation = false
            }
            runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame() }
        }
    }
}

private fun createColorMarkerBitmap(context: Context, resId: Int, colorInt: Int): android.graphics.Bitmap {
    val originalBitmap = BitmapFactory.decodeResource(context.resources, resId)
    val coloredBitmap = android.graphics.Bitmap.createBitmap(
        originalBitmap.width, originalBitmap.height, android.graphics.Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(coloredBitmap)
    val paint = Paint().apply { isAntiAlias = true; colorFilter = PorterDuffColorFilter(colorInt, PorterDuff.Mode.SRC_IN) }
    canvas.drawBitmap(originalBitmap, 0f, 0f, paint)
    return coloredBitmap
}
