package com.basarsoft.connectedyolbil.screens.map.logic

// Harita ekranı ilk açılırken çalışan kurulum ve hazırlık işlemlerini toplar.

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import androidx.activity.result.contract.ActivityResultContracts
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.MyClusterElementBuilder
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.MyVectorElementEventListener
import com.basarsoft.connectedyolbil.screens.map.navigation.IconPrefs
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.core.location.LocationUtils
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.MapRange
import com.basarsoft.yolbil.core.ScreenPos
import com.basarsoft.yolbil.datasources.BlueDotDataSource
import com.basarsoft.yolbil.graphics.Color
import com.basarsoft.yolbil.layers.ClusteredVectorLayer
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.location.Location
import com.basarsoft.yolbil.location.LocationListener
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.ui.MapClickInfo
import com.basarsoft.connectedyolbil.infrastructure.map.MapEventDispatcher
import com.basarsoft.connectedyolbil.infrastructure.map.events
import com.basarsoft.yolbil.ui.MapEventListener
import com.basarsoft.yolbil.ui.MapInteractionInfo
import com.basarsoft.yolbil.ui.MapView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Temel harita kipi; bir kez olusturulur. */
private var baseMapEventHandler: MapEventDispatcher.Handler? = null

fun initMap(
    mapView: MapView,
    activity: MainActivity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    val runtime = mapRuntimeController
    val isOfflineMapEnabled = sharedPreferencesManager?.getMapState("auto_download_map")
    val options = mapView.options
    options.drawDistance=6f
    options.setSkyColor(Color(220, 230, 235, 255))
    options.setLocationFollowAnchorRatio(ScreenPos(0.5f, 0.60f))
    options.setTiltRange(MapRange(50f, 90f))
    options.baseProjection = EPSG4326()
    val density = activity.resources.displayMetrics.densityDpi.toFloat()
    runCatching { options.setDPI(density) }
    options.setZoomRange(MapRange(4f, 20f))
    // Stil ZIP'i ve CartoCSS derlemesi ana thread'i bloklamasin. Katman hazir olana kadar
    // MapView ve overlay'ler kurulmaya devam eder; sonuc geldiginde taban katman en alta eklenir.
    requestVectorTileLayer(
        context = activity,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        forAA = false
    ) { vectorLayer ->
        if (runtime.mapView !== mapView) return@requestVectorTileLayer
        runtime.vectorLayer?.let { oldLayer ->
            runCatching { mapView.layers.remove(oldLayer) }
        }
        mapView.layers.insert(0, vectorLayer)
        runtime.vectorLayer = vectorLayer
        runtime.navigationUsage?.initializeSnapLocationProxy(mapViewModel)
    }

    if (isOfflineMapEnabled == true) {
        mapViewModel.updateOfflineModeActive(true)
        mapViewModel.requestOfflineDownloadConfirmation(mandatory = true)
    } else {
        mapViewModel.updateOfflineModeActive(false)
    }
    attachIndoorOverlayLayer(activity, mapViewModel, mapSettingsViewModel)
    // Kalıcı ev/iş katmanı POI ve hedef markerlarından önce eklenir ki altta kalsın.
    attachSavedPlaceLayer(mapViewModel, mapSettingsViewModel)

    checkLocationPermission(activity, mapView, mapViewModel)
    if (ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
        runtime.gpsLocationSource?.startLocationUpdates()
        mapSettingsViewModel.navigationStartLocation = true

        // Temel kip: harita boyunca acik kalir. Pan/zoom olunca yon takibi kapanir.
        // Dogrudan mapEventListener'a atamak yerine dagiticiya ekleniyor; boylece
        // favori secimi, navigasyon ve Street View bu davranisi dusurmuyor.
        if (baseMapEventHandler == null) {
            baseMapEventHandler = object : MapEventDispatcher.Handler() {
                override fun onMapInteraction(mapInteractionInfo: MapInteractionInfo) {
                    if (mapInteractionInfo.isPanAction || mapInteractionInfo.isZoomAction) {
                        runtime.mapView?.isDeviceOrientationFocused = false
                        mapViewModel.isDeviceOrientationFocused.value = false
                        mapView.isDeviceOrientationFocused = false
                    }
                }
            }
        }
        mapView.events().add(baseMapEventHandler!!)
        // Trafik olayları: Durum Bildir'in konumu ve navigasyondaysa bildirimin oturtulacağı rota.
        com.basarsoft.connectedyolbil.traffic.TrafficEventsController.attach(
            context = activity,
            gpsLocationSource = runtime.gpsLocationSource,
            activeRoute = { if (mapViewModel.isRoutingStarted.value) runtime.navigationUsage?.selectedRouteResult() else null }
        )

        run {
            var downX = 0f
            var downY = 0f
            val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
            val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

            val longPressRunnable = Runnable {
                // Street View acilmisken onceden planlanan uzun basma da rota olusturmasin.
                if (mapView.events().isLongPressBlocked() || !canSelectDestinationFromMap(mapViewModel)) return@Runnable
                try {
                    val endPos = mapView.screenToMap(ScreenPos(downX, downY))

                    if (mapViewModel.isMultiSelectionMode.value) {
                        addMultiSelectionPointOnMap(endPos, mapViewModel)
                        return@Runnable
                    }

                    // Önce konum aksiyon sheet'i açılır (Yol Tarifi / Başlat / Kaydet).
                    openLocationSheetForMapPoint(endPos, mapViewModel)
                } catch (e: Exception) {
                    Log.e("MapEvent", "Long-press handler error: ${e.localizedMessage}")
                }
            }

            val gestureDetector = GestureDetector(activity, object : GestureDetector.SimpleOnGestureListener() {
                override fun onDoubleTap(e: MotionEvent): Boolean {
                    val tapPos = ScreenPos(e.x, e.y)
                    val mapPos = mapView.screenToMap(tapPos)
                    runtime.mapView?.isDeviceOrientationFocused = false
                    mapViewModel.isDeviceOrientationFocused.value = false
                    mapView.isDeviceOrientationFocused = false
                    val currentZoom = mapView.zoom
                    if (currentZoom < mapView.options.zoomRange.max) {
                        mapView.setFocusPos(mapPos, 0.3f)
                        mapView.zoom(1f, 0.3f)
                    }
                    return true
                }
            })

            mapView.setOnTouchListener { v, ev ->
                if (gestureDetector.onTouchEvent(ev)) {
                    v.removeCallbacks(longPressRunnable)
                    return@setOnTouchListener true
                }
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        if (mapView.events().isLongPressBlocked() || hasActiveOrPreviewRoute(mapViewModel)) {
                            v.removeCallbacks(longPressRunnable)
                            return@setOnTouchListener false
                        }
                        downX = ev.x
                        downY = ev.y
                        v.removeCallbacks(longPressRunnable)
                        v.postDelayed(longPressRunnable, longPressTimeout)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.x - downX
                        val dy = ev.y - downY
                        if ((dx * dx + dy * dy) > (touchSlop * touchSlop)) {
                            v.removeCallbacks(longPressRunnable)
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.removeCallbacks(longPressRunnable)
                }
                false
            }
        }

        runtime.blueDotDataSource = BlueDotDataSource(EPSG4326(), runtime.gpsLocationSource)
        runtime.blueDotDataSource!!.init()
        // Düşük doğruluk uyarısı navigasyon olmadan da uygulama dilinde (SDK Localization API).
        com.basarsoft.yolbil.localization.BlueDotLocalization.attach(runtime.blueDotDataSource,
            com.basarsoft.connectedyolbil.support.locale.LocalizationManager.service(activity))
        applyPedestrianVisualStyle(runtime.blueDotDataSource!!)
        runtime.blueDotDataSource!!.setAnimationDuration(1.0f)
        runtime.gpsLocationSource!!.addListener(object : LocationListener() {
            override fun onLocationChange(location: Location) {
                if (!mapViewModel.isRoutingStarted.value) {
                    // Serbest mod BlueDot yonunun tek sahibi native snap proxy'dir.
                    // Ham GPS heading'i dururken kararsizlastigi icin burada tekrar
                    // BlueDot'a yazma. Kamerayi da yalnizca arac hareket ederken,
                    // proxy'nin yol/son guvenilir yonden uretilen degeriyle guncelle.
                    val stableMapHeading = runtime.navigationUsage
                        ?.snapLocationSourceProxy
                        ?.lastLocation
                        ?.direction
                        ?.toFloat()
                    if (location.speed >= 1.0 &&
                        stableMapHeading?.isFinite() == true &&
                        runtime.mapView!!.isDeviceOrientationFocused
                    ) {
                        runtime.mapView!!.setMapRotation(stableMapHeading, 1f)
                    }
                }
                if (!mapSettingsViewModel.developerMode && AppSession.getLastKnowLocation() == null) {
                    mapView.setFocusPos(location.coordinate, 0f)
                    runtime.lastFocusedCoordinate = location.coordinate
                }
                if (!mapSettingsViewModel.developerMode) {
                    AppSession.setLastKnowLocation(location.coordinate)
                }
            }
        })

        val prefs = activity.getSharedPreferences("ui_prefs", Context.MODE_PRIVATE)
        if (!prefs.contains("blue_dot_icon_type")) {
            IconPrefs.set(activity, 2)
        }
        reapplySavedBlueDotIcon(activity, mapViewModel)

        runtime.blueDotVectorLayer = VectorLayer(runtime.blueDotDataSource)
        mapView.layers.add(runtime.blueDotVectorLayer)
        runtime.navigationUsage?.initializeSnapLocationProxy(mapViewModel)
        runtime.poiVectorLayerMarker = ClusteredVectorLayer(
            runtime.poiDataSourceMarker,
            MyClusterElementBuilder(activity, mapViewModel)
        )
        runtime.poiVectorLayerMarker?.maximumClusterZoom = 18f
        runtime.poiVectorLayerMarker!!.vectorElementEventListener =
            MyVectorElementEventListener(mapViewModel, activity)
        runtime.mapView?.layers?.add(runtime.poiVectorLayerMarker)
        runtime.poiBalloonPopupVectorLayerMarker = VectorLayer(runtime.balloonPopupDataSource)
        runtime.poiBalloonPopupVectorLayerMarker!!.vectorElementEventListener =
            MyVectorElementEventListener(mapViewModel, activity)
        runtime.mapView?.layers?.add(runtime.poiBalloonPopupVectorLayerMarker)
        runtime.customPopupVectorLayer?.let { runtime.mapView?.layers?.add(it) }
        mapView.setZoom(18f, 0.6f)
        mapView.setTilt(65f, 0.6f)
        runtime.mapView = mapView
        if (AppSession.getLastKnowLocation() == null) {
            val lastLocation = runtime.gpsLocationSource?.lastKnownLocation ?: run {
                Log.e("Error", "Last known location is null!")
                return
            }
            val location = MapPos(lastLocation.longitude, lastLocation.latitude)
            mapView.setFocusPos(location, 0f)
            return
        }
        mapView.setFocusPos(AppSession.getLastKnowLocation(), 0f)
    }
}

fun goToLocation(mapViewModel: MapViewModel) {
    val runtime = mapRuntimeController
    AppSession.getLastKnowLocation()?.let {
        runtime.mapView?.setFollowBlueDot(true, 18f, 1f)
        mapViewModel.isDeviceOrientationFocused.value = true
        runtime.mapView?.setTilt(90f, 0f)
    }
    if (mapViewModel.isSelectingFavoriteLocation.value) {
        runtime.favoriteMarker?.setPos(AppSession.getLastKnowLocation())
        mapViewModel.updateFavoriteLocationText(MyApplication.instance.getString(R.string.txt_my_location))
    }
}

private fun checkLocationPermission(
    activity: MainActivity,
    mapView: MapView,
    mapViewModel: MapViewModel
) {
    val runtime = mapRuntimeController
    if (ContextCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
        runtime.locationUtils = LocationUtils(activity, mapView)
        runtime.locationUtils!!.startLocationUpdates()
    } else {
        val requestPermissionLauncher = activity.registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { isGranted ->
            if (isGranted) {
                runtime.locationUtils = LocationUtils(activity, mapView)
                runtime.locationUtils!!.startLocationUpdates()
            } else {
                Log.e("Location", "Konum izni verilmedi.")
            }
        }
        requestPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }
}
