package com.basarsoft.connectedyolbil.auto.render

// Android Auto render ve harita koprusu katmaninda kullanilan entegrasyon kodunu icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*
import com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementUi

import android.Manifest
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.Paint
import android.graphics.Color
import android.view.MotionEvent
import android.opengl.GLES20
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.RequiresPermission
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.model.CarIcon
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import androidx.car.app.model.CarText
import androidx.car.app.model.Header
import androidx.car.app.model.MessageTemplate
import androidx.core.graphics.drawable.IconCompat
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.BuildConfig
import com.basarsoft.connectedyolbil.crashlytics.AARenderDiagnostics
import com.basarsoft.connectedyolbil.crashlytics.AARenderReportBudget
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.auth.GatewayAuthConfigurator
import com.basarsoft.connectedyolbil.auto.map.aaDisplayThemeMode
import com.basarsoft.connectedyolbil.auto.map.initMapForAA
import com.basarsoft.connectedyolbil.auto.map.reloadVectorTileLayerAA
import com.basarsoft.connectedyolbil.auto.state.AANavigationDataHolder
import com.basarsoft.connectedyolbil.auto.sync.AAScreenUpdater
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.appPreferences as sharedPreferencesManager
import com.basarsoft.connectedyolbil.service.LocationTrackingService
import com.basarsoft.connectedyolbil.screens.map.logic.detachTrafficLayer
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapBounds
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.MapPosVector
import com.basarsoft.yolbil.core.MapVec
import com.basarsoft.yolbil.core.ScreenBounds
import com.basarsoft.yolbil.core.ScreenPos
import com.basarsoft.yolbil.ui.AndroidAutoMapView
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.log2
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive

class AAYolbilBridge(private val carContext: CarContext) : SurfaceCallback {

    private val diagnosticFirstFrame = AtomicBoolean(false)
    // Throttle on the render thread before enqueuing; allow later errors on the same surface.
    private val diagnosticDrawErrors = AARenderReportBudget(3, 60_000, 600_000)

    private fun traceRender(event: String, detail: String = "", report: Boolean = false, error: Throwable? = null) {
        if (!BuildConfig.CRASHLYTICS_ENABLED) return
        runCatching {
            AARenderDiagnostics.record(event,
                "bridge=${System.identityHashCode(this)} nav=${vm?.isRoutingStarted?.value == true} " +
                    "phoneFg=${MapVMProvider.isPhoneForeground()} size=${width}x$height " +
                    "routePoints=${AANavigationDataHolder.routePoints.size} $detail", report, error)
        }
    }

    private var eglDisplay: EGLDisplay? = null
    private var eglContext: EGLContext? = null
    private var eglSurface: EGLSurface? = null
    private var currentSurface: Surface? = null

    private val vm: MapViewModel?
        get() = MapVMProvider.get()

    // Main thread yazar, SDK'nin GL thread'i HUD cizerken okur.
    @Volatile private var width = 0
    @Volatile private var height = 0

    @Volatile private var recenterTarget: MapPos? = null
    fun setRecenterTarget(pos: MapPos?) { recenterTarget = pos }

    private val renderHandler = Handler(Looper.getMainLooper())
    private val isDrawing = AtomicBoolean(false)
    @Volatile private var redrawPending = false

    private var lastHostDark: Boolean? = null
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var locationCollectionJob: Job? = null
    @Volatile private var oneShotWhilePhoneFg = false
    @Volatile private var animationRenderUntilMs = 0L
    private var aaRouteJob: Job? = null
    @Volatile private var released = false

    private val animationFrameRunnable = object : Runnable {
        override fun run() {
            if (SystemClock.uptimeMillis() > animationRenderUntilMs) return
            oneShotWhilePhoneFg = true
            requestRender()
            renderHandler.postDelayed(this, 33L)
        }
    }

    private val delayedRecenterRunnable = Runnable {
        val viewModel = vm ?: return@Runnable
        if (!isRoutePreviewActive(viewModel) && viewModel.runtime.aaFollowMyLocation) {
            recenter()
        }
    }

    private var currentLoadingScreen: Screen? = null

    private fun createLoadingScreen(): Screen =
        object : Screen(carContext) {
            override fun onGetTemplate() =
                MessageTemplate.Builder(CarText.create(carContext.getString(R.string.txt_route_processing)))
                    .setHeader(
                        Header.Builder()
                            .setTitle(CarText.create(carContext.getString(R.string.txt_route_loading)))
                            .build()
                    )
                    .setIcon(
                        CarIcon.Builder(
                            IconCompat.createWithResource(carContext, R.drawable.ic_app_icon)
                        ).build()
                    )

                    .build()
        }

    private fun showLoading() {
        val sm = carContext.getCarService(ScreenManager::class.java)
        runCatching {
            if (currentLoadingScreen != null) {
                sm.pop()
                currentLoadingScreen = null
            }
        }
        val screen = createLoadingScreen()
        currentLoadingScreen = screen
        sm.push(screen)
    }

    private fun hideLoading() {
        val sm = carContext.getCarService(ScreenManager::class.java)
        currentLoadingScreen?.let {
            runCatching { sm.pop() }
            currentLoadingScreen = null
        }
    }

    fun setHostDarkMode(isDark: Boolean) {
        if (lastHostDark == isDark) return
        lastHostDark = isDark
        applyHostTheme(isDark)
    }

    fun refreshHostTheme() {
        applyHostTheme(carContext.isDarkMode)
    }

    fun ensureHostNightTheme() {
        if (!carContext.isDarkMode) return
        val decoder = vm?.runtime?.vectorTileDecoderAA ?: return
        val currentTheme = runCatching { decoder.getStyleParameter("selectedTheme") }.getOrNull() ?: return
        if (currentTheme == "dark") return
        applyHostTheme(true)
    }

    private fun applyHostTheme(isDark: Boolean) {
        val v = vm ?: return
        val settingsVm = MapVMProvider.getSettings() ?: return
        val map = v.runtime.mapViewAA ?: return
        val selectedMode = aaDisplayThemeMode(settingsVm.themeMode.value, isDark)
        // Host (head-unit) dark mode değişiminde sadece görünümü güncelle; kullanıcı seçimini (prefs) ezme.
        reloadVectorTileLayerAA(
            context = carContext,
            mapView = map,
            mapViewModel = v,
            mapSettingsViewModel = settingsVm,
            selectedMode = selectedMode,
            persistSelection = false
        )
        requestRender()
    }

    private fun eglReady(): Boolean =
        eglDisplay != null && eglSurface != null && eglContext != null && currentSurface != null

    private fun requestRender() {
        val aaMap = vm?.runtime?.mapViewAA
        if (aaMap != null) {
            if (MapVMProvider.isPhoneForeground() && !oneShotWhilePhoneFg) return
            if (redrawPending) return
            redrawPending = true
            renderHandler.post {
                redrawPending = false
                if (MapVMProvider.isPhoneForeground() && !oneShotWhilePhoneFg) return@post
                runCatching { aaMap.setRenderDisabled(false) }
                runCatching { aaMap.requestRender() }
                oneShotWhilePhoneFg = false
            }
            return
        }
        if (MapVMProvider.isPhoneForeground() && !oneShotWhilePhoneFg) return
        if (redrawPending || !eglReady()) return
        redrawPending = true
        renderHandler.post {
            redrawPending = false
            if (MapVMProvider.isPhoneForeground() && !oneShotWhilePhoneFg) return@post
            if (!makeCurrent()) return@post
            if (!isDrawing.compareAndSet(false, true)) {
                redrawPending = true
                renderHandler.post { requestRender() }
                return@post
            }
            try {
                drawFrame()
            } finally {
                isDrawing.set(false)
                oneShotWhilePhoneFg = false
            }
        }
    }

    fun requestSingleFrameRegardlessOfPhone() {
        oneShotWhilePhoneFg = true
        requestRender()
    }

    fun requestAnimationFrames(durationMillis: Long = 1100L) {
        animationRenderUntilMs = maxOf(
            animationRenderUntilMs,
            SystemClock.uptimeMillis() + durationMillis.coerceAtLeast(0L)
        )
        renderHandler.removeCallbacks(animationFrameRunnable)
        renderHandler.post(animationFrameRunnable)
    }

    private fun isRoutePreviewActive(viewModel: MapViewModel? = vm): Boolean {
        val v = viewModel ?: return false
        if (v.isRoutingStarted.value) return false
        return v.runtime.navigationUsageAA?.hasRoutePreviewAA(v) == true ||
            AANavigationDataHolder.routeOptions.isNotEmpty()
    }

    private fun restoreRoutePreviewOverlayIfNeeded(invalidateScreen: Boolean = true): Boolean {
        val v = vm ?: return false
        val settings = MapVMProvider.getSettings()
        val hasPreview = isRoutePreviewActive(v)
        if (!hasPreview) {
            routePreviewSelectedFitSignature = null
            return false
        }

        renderHandler.removeCallbacks(delayedRecenterRunnable)
        v.runtime.aaFollowMyLocation = false
        runCatching { v.runtime.mapViewAA?.setFollowBlueDot(false) }
        if (settings != null) {
            v.runtime.navigationUsageAA?.ensureRouteOptionsAA(settings)
        }
        oneShotWhilePhoneFg = true
        runCatching { v.runtime.mapViewAA?.setRenderDisabled(false) }
        if (invalidateScreen) {
            runCatching { com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.invalidate() }
        }
        return true
    }

    fun restoreRoutePreviewOverlay() {
        attachRedrawListener()
        if (restoreRoutePreviewOverlayIfNeeded(invalidateScreen = false)) {
            requestRender()
        }
    }

    fun onPhoneForegroundChanged(isFg: Boolean) {
        traceRender("phone_foreground", "foreground=$isFg")
        if (isFg) {
            renderHandler.removeCallbacksAndMessages(null)
            redrawPending = false
            isDrawing.set(false)
            runCatching { vm?.runtime?.mapViewAA?.setRenderDisabled(true) }
            runCatching { vm?.runtime?.mapViewAA?.onSurfaceDestroyed() }
            destroyEgl()
        } else {
            restoreRoutePreviewOverlayIfNeeded()
            val s = currentSurface
            if (s != null) {
                ensureNativeReady()
                ensureBaseMap()
                attachRedrawListener()
                runCatching {
                    vm?.runtime?.mapViewAA?.setRenderDisabled(false)
                    vm?.runtime?.mapViewAA?.onSurfaceAvailable(s, width, height)
                }
                // AA yüzeyi geri geldiğinde heading-distance'i yeniden ayarla
                runCatching {
                    vm?.runtime?.navigationUsageAA?.snapLocationSourceProxyAA?.setmoveToHeadingDistance(
                        50.0, width, height
                    )
                }
            }
            attachRedrawListener()
            restoreSpeedHud()
            oneShotWhilePhoneFg = true
            requestRender()
            // Host temasi gercekten degismediyse vector tile katmanini yenileme.
            setHostDarkMode(carContext.isDarkMode)
        }
    }

    private fun attachRedrawListener(retry: Int = 0) {
        val mv = vm?.runtime?.mapViewAA ?: return
        val renderer = mv.mapRenderer
        if (renderer == null) {
            if (retry < 8) {
                renderHandler.postDelayed({ attachRedrawListener(retry + 1) }, 120L)
            }
            return
        }
        runCatching {
            renderer.mapRendererListener = object : com.basarsoft.yolbil.renderers.MapRendererListener() {
                override fun onSurfaceChanged(width: Int, height: Int) {
                    diagnosticFirstFrame.set(true)
                    traceRender("surface_changed", "renderSize=${width}x$height")
                }

                override fun onAfterDrawFrame() {
                    AARenderDiagnostics.markFrameDrawn()
                    val firstFrame = diagnosticFirstFrame.compareAndSet(true, false)
                    try {
                        drawSpeedHudOverlay()
                    } catch (t: Throwable) {
                        if (diagnosticDrawErrors.take(SystemClock.elapsedRealtime())) {
                            traceRender("hud_draw_error", error = t)
                        }
                        Log.w("AA", "drawSpeedHudOverlay error: ${t.message}", t)
                    } finally {
                        if (firstFrame) {
                            traceRender("first_map_frame")
                        }
                    }
                }
            }
        }
    }

    fun restoreSpeedHud() {
        val routing = vm?.isRoutingStarted?.value == true
        if (!routing && !AANavigationDataHolder.speedHudActive) return
        AANavigationDataHolder.markSpeedHudActive()
        vm?.let { AAScreenUpdater.ensureRunning(it) }
        if (!LocationTrackingService.simulationMode) {
            runCatching { vm?.runtime?.gpsLocationSourceAA?.startLocationUpdates() }
        }
        invalidateHudGl()
        attachRedrawListener()
        oneShotWhilePhoneFg = true
        requestRender()
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    override fun onSurfaceAvailable(container: SurfaceContainer) {
        if (released) return
        traceRender("surface_available", "newSize=${container.width}x${container.height}")
        if (!scope.coroutineContext.isActive) {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        }

        val s: Surface? = container.surface
        width = container.width
        height = container.height
        vm?.runtime?.mapViewAAWidth?.value = width
        vm?.runtime?.mapViewAAHeight?.value = height
        // Alan callback'leri surface'ten once gelmis olabilir; karar guncel boyutla yeniden verilir.
        updateDashboardViewportState()

        if (s == null || !s.isValid) {
            Log.w("AA", "onSurfaceAvailable: surface null/invalid")
            return
        }

        ensureNativeReady()
        ensureBaseMap()
        restoreActiveNavigationIfNeeded()
        applyLocationFollowViewport()
        attachRedrawListener()

        val previousSurface = currentSurface
        currentSurface = s
        if (vm?.runtime?.mapViewAA == null) {
            if (previousSurface !== s) {
                destroyEgl()
                initEgl(s)
            } else {
                makeCurrent()
            }
        }

        runCatching {
            vm?.runtime?.mapViewAA?.setRenderDisabled(MapVMProvider.isPhoneForeground() && !oneShotWhilePhoneFg)
            vm?.runtime?.mapViewAA?.onSurfaceAvailable(s, width, height)
        }.onFailure {
            vm?.runtime?.mapViewAA?.baseMapView?.let { mv ->
                runCatching { mv.onSurfaceCreated() }
                runCatching { mv.onSurfaceChanged(width, height) }
            }
        }
        vm?.runtime?.aaSurfaceReady = true
        attachRedrawListener()
        restoreSpeedHud()

        // Preview varsa kamera sahipligini daha asagidaki serbest-mod
        // focus/recenter bloklarina vermeden once geri yukle.
        val routePreviewRestored = restoreRoutePreviewOverlayIfNeeded()

        // Ensure snap proxy heading distance uses actual AA surface size
        runCatching {
            vm?.runtime?.navigationUsageAA?.snapLocationSourceProxyAA?.setmoveToHeadingDistance(
                50.0, width, height
            )
        }

        runCatching {
            val activeRoute = MapVMProvider.get()?.isRoutingStarted?.value == true
            val currentMap = vm?.runtime?.mapViewAA
            val lastKnown = AppSession.getLastKnowLocation()
            if (!activeRoute && !routePreviewRestored && currentMap != null && lastKnown != null) {
                currentMap.setFocusPos(lastKnown, 0f)
                currentMap.setZoom(18f, 0f)
            }
        }

        runCatching {
            val v = MapVMProvider.get()
            if (!routePreviewRestored && AppSession.getLastKnowLocation() != null &&
                v != null && (v.runtime.aaFollowMyLocation || useHomeFollowViewport)
            ) {
                // Home ekrani ilk acildiginda da takip butonuna basilmis gibi
                // BlueDot'u soldaki liste disinda kalan harita alanina yerlestir.
                v.runtime.aaFollowMyLocation = true
                recenter()
                renderHandler.removeCallbacks(delayedRecenterRunnable)
                renderHandler.postDelayed(delayedRecenterRunnable, 1000)
            }
        }

        MapVMProvider.get()?.let { vm ->
            vm.runtime.pendingAAPois?.let { list ->
                scope.launch {
                    runCatching { com.basarsoft.connectedyolbil.auto.map.drawPoiDatasAA(list, vm) }
                    vm.runtime.pendingAAPois = null
                }
            }
        }

        runCatching { LocationTrackingService.start(carContext) }
        locationCollectionJob?.cancel()
        locationCollectionJob = scope.launch {
            LocationTrackingService.locations.collectLatest { ll ->
                // Simülasyon modunda fused konumları AA kaynağına YANSITMA
                if (LocationTrackingService.simulationMode) {
                    // Yine de AppSession'ı kirletmemek adına atla
                    return@collectLatest
                }
                val mp = MapPos(ll.lon, ll.lat)
                AppSession.setLastKnowLocation(mp)
            }
        }

        requestRender()
        setHostDarkMode(carContext.isDarkMode)

        val v = MapVMProvider.get()
        val settingsVm = MapVMProvider.getSettings()
        if (v != null && settingsVm != null && v.isRoutingStarted.value && !routePreviewRestored) {
            showExistingPhoneNavigationOnAA(v, settingsVm)
        } else if (v != null && settingsVm != null && v.runtime.pendingAARouteEnd != null && !routePreviewRestored) {
            v.updateSearchTextOrigin(v.runtime.pendingAAOriginText ?: "")
            v.updateSearchTextDestination(v.runtime.pendingAADestinationText ?: "")
            val startCandidate = AppSession.getLastKnowLocation()
                ?: AppSession.getLastKnowLocationBackground()
                ?: v.runtime.pendingAARouteStart
                ?: v.runtime.pendingAARouteEnd
            v.startAdressType = startCandidate?.toAppCoordinate()
            v.endAdressType = v.runtime.pendingAARouteEnd?.toAppCoordinate()
            // Bekleyen rota geri yüklenirken hedef ev/iş ise, marker hedef ikonuyla çakışmasın.
            refreshSavedPlaceMarkers(v)
            if (v.runtime.navigationUsageAA == null) v.runtime.navigationUsageAA = com.basarsoft.connectedyolbil.auto.nav.AANavigationUsage()
            val isOffline = sharedPreferencesManager?.getMapState("auto_download_map") == true
            val now = System.currentTimeMillis()
            if (startCandidate != null && v.runtime.pendingAARouteEnd != null &&
                !v.runtime.aaRouteCreateInProgress && (now - v.runtime.aaLastRouteRequestMs) >= 750L) {
                startRouteAsync(startCandidate, v.runtime.pendingAARouteEnd!!, v, settingsVm, isOffline)
            }
        }
    }

    private fun showExistingPhoneNavigationOnAA(
        v: MapViewModel,
        settingsVm: MapSettingsViewModel
    ) {
        if (settingsVm.vehicleType.value == 2 || aaRouteJob?.isActive == true) return
        val existingResult = v.runtime.navigationResult ?: return
        val usage = v.runtime.navigationUsageAA
            ?: com.basarsoft.connectedyolbil.auto.nav.AANavigationUsage().also {
                v.runtime.navigationUsageAA = it
            }
        if (usage.bundleAA != null) return

        v.updateCurrentSheetState(Enums.SheetType.SHEET_MANIFEST_LIST)
        val isOffline = sharedPreferencesManager?.getMapState("auto_download_map") == true
        aaRouteJob = scope.launch {
            try {
                val started = usage.startExistingNavigationAA(
                    result = existingResult,
                    vm = v,
                    settings = settingsVm,
                    isOffline = isOffline
                )
                if (!started) {
                    Log.w("AA", "Existing phone navigation could not be shown on AA")
                    return@launch
                }
                v.updateCurrentSheetState(Enums.SheetType.SHEET_MANIFEST_LIST)
                runCatching { com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.invalidate() }
                restoreSpeedHud()
                requestRender()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.e("AA", "Existing phone navigation transfer failed", error)
            }
        }
    }

    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        traceRender("surface_destroyed")
        vm?.runtime?.aaSurfaceReady = false
        renderHandler.removeCallbacksAndMessages(null)
        redrawPending = false
        isDrawing.set(false)
        locationCollectionJob?.cancel()
        locationCollectionJob = null
        if (eglReady()) {
            runCatching { makeCurrent() }
        }

        // Ayarlar, arama veya baska bir AA template'ine geciste host surface'i
        // gecici olarak kapatabilir. MapView, tile cache, navigation bundle ve
        // rota katmanlarini koru; yeni surface geldiginde ayni haritaya baglan.
        runCatching { vm?.runtime?.mapViewAA?.onSurfaceDestroyed() }
        currentSurface = null
        destroyEgl()
    }

    /** Gercek AA session kapanisinda native harita ve katman sahipligini birakir. */
    fun release() {
        if (released) return
        traceRender("bridge_release")
        released = true

        vm?.runtime?.aaSurfaceReady = false
        renderHandler.removeCallbacksAndMessages(null)
        redrawPending = false
        isDrawing.set(false)
        locationCollectionJob?.cancel()
        locationCollectionJob = null
        aaRouteJob?.cancel()
        aaRouteJob = null
        scope.cancel()
        hideLoading()

        MapVMProvider.get()?.let { viewModel ->
            runCatching { viewModel.runtime.navigationUsageAA?.detachRouteLayersFromAA(viewModel) }
            runCatching { detachTrafficLayer(viewModel, forAA = true) }
            runCatching { viewModel.runtime.mapViewAA?.onSurfaceDestroyed() }
            runCatching { viewModel.runtime.mapViewAA?.delete() }
            viewModel.runtime.mapViewAA = null
            viewModel.runtime.vectorLayerAA = null
            viewModel.runtime.indoorOverlayLayerAA = null
            com.basarsoft.connectedyolbil.infrastructure.runtime.auto.AutoMapRuntime.indoorTileDecoderAA = null
            viewModel.runtime.vectorLayerMarkerAA = null
            viewModel.runtime.poiVectorLayerMarkerAA = null
            viewModel.runtime.poiBalloonPopupVectorLayerAA = null
            viewModel.runtime.customPopupVectorLayerAA = null
            viewModel.runtime.blueDotVectorLayerAA = null
        }

        currentSurface = null
        destroyEgl()
    }

    @Volatile private var lastVisibleArea: Rect? = null
    @Volatile private var lastStableArea: Rect? = null
    private var routePreviewSelectedFitSignature: String? = null
    private var useHomeFollowViewport = false

    @Volatile private var dashboardViewport = false
    /** Host'un en son tam ekran (dashboard olmayan) visible area gonderdigi an; 0 = yok. */
    private var lastFullVisibleAreaAtMs = 0L

    private fun elapsedSinceFullVisibleAreaMs(): Long {
        val fullAt = lastFullVisibleAreaAtMs
        return if (fullAt == 0L) Long.MAX_VALUE else SystemClock.uptimeMillis() - fullAt
    }

    /** Host tam ekrana donuste eski dashboard alanini da yollar; template yenilemek dogru alani yeniden gondertir. */
    private val hostAreaResyncRunnable = Runnable {
        Log.d("AA", "requesting host area resync")
        runCatching { carContext.getCarService(ScreenManager::class.java).top.invalidate() }
    }

    private fun requestHostAreaResync() {
        renderHandler.removeCallbacks(hostAreaResyncRunnable)
        renderHandler.post(hostAreaResyncRunnable)
    }

    private fun isStaleDashboardEcho(area: Rect, kind: String): Boolean {
        val stale = DashboardViewportPolicy.isStaleDashboardEcho(
            surfaceWidth = width,
            area = HorizontalSpan(area.left, area.right),
            elapsedSinceFullVisibleAreaMs = elapsedSinceFullVisibleAreaMs()
        )
        if (stale) {
            Log.d("AA", "stale dashboard $kind area ignored: $area")
            traceRender("dashboard_stale_area", "kind=$kind area=$area")
        }
        return stale
    }

    private fun updateDashboardViewportState(): Boolean {
        val visible = lastVisibleArea
        val stable = lastStableArea
        // Mod kararini visible area verir; stable area tam ekrana donuste eski kalabilir.
        val isDashboard = height > 0 && DashboardViewportPolicy.isDashboard(
            surfaceWidth = width,
            visible = visible?.let { HorizontalSpan(it.left, it.right) },
            stable = stable?.let { HorizontalSpan(it.left, it.right) }
        )
        val wasDashboard = dashboardViewport
        dashboardViewport = isDashboard
        AANavigationDataHolder.dashboardViewportActive = isDashboard
        val changed = wasDashboard != isDashboard
        if (changed) {
            Log.d("AA", "dashboardViewport=$isDashboard size=${width}x$height visible=$visible stable=$stable")
            traceRender("dashboard_viewport", "active=$isDashboard visible=$visible stable=$stable")
        }
        return changed
    }

    private fun clampedArea(source: Rect?, w: Int, h: Int): Rect {
        val full = Rect(0, 0, w, h)
        val area = source?.let { Rect(it) } ?: return full
        if (!area.intersect(full)) return full
        if (area.width() < w * 0.25f || area.height() < h * 0.25f) return full
        return area
    }

    private fun dashboardMapArea(w: Int, h: Int): Rect {
        val visible = lastVisibleArea?.let { clampedArea(it, w, h) }
        val stable = lastStableArea?.let { clampedArea(it, w, h) }
        return when {
            visible != null && stable != null ->
                if (visible.width() * visible.height() <= stable.width() * stable.height()) visible else stable
            else -> visible ?: stable ?: Rect(0, 0, w, h)
        }
    }

    private fun onViewportAreaChanged() {
        val modeChanged = updateDashboardViewportState()
        if (vm?.runtime?.aaSurfaceReady != true) return
        if (modeChanged || dashboardViewport) {
            refreshNavigationCameraForViewport(forceFollow = modeChanged)
        }
    }

    private fun refreshNavigationCameraForViewport(forceFollow: Boolean) {
        val v = vm ?: return
        if (!v.isRoutingStarted.value || isRoutePreviewActive(v)) return
        applyLocationFollowViewport()
        if (forceFollow) {
            v.runtime.aaFollowMyLocation = true
            recenter()
        } else {
            return
        }
        requestAnimationFrames()
    }

    /**
     * Rota yokken host'un soldaki içerik panelinden sonra açık bıraktığı harita
     * alanını BlueDot takip kamerasına bildirir. Navigasyonda hafif sağa kaydırılmış
     * takip merkezi kullanılır; rota önizlemesinin mevcut kamera akışı korunur.
     */
    fun setHomeFollowViewportEnabled(enabled: Boolean) {
        val wasEnabled = useHomeFollowViewport
        useHomeFollowViewport = enabled
        applyLocationFollowViewport()
        if (enabled && !wasEnabled && !isRoutePreviewActive()) {
            vm?.runtime?.aaFollowMyLocation = true
            if (vm?.runtime?.aaSurfaceReady == true) {
                recenter()
            }
        }
    }

    private fun applyLocationFollowViewport() {
        val map = vm?.runtime?.mapViewAA ?: return
        val area = lastStableArea
        if (vm?.isRoutingStarted?.value == true && dashboardViewport && width > 0 && height > 0) {

            val navArea = dashboardMapArea(width, height)
            map.options.setLocationFollowViewportInsets(
                navArea.left.toFloat(),
                navArea.top.toFloat(),
                (width - navArea.right).toFloat(),
                (height - navArea.bottom).toFloat()
            )
            map.options.setLocationFollowAnchorRatio(ScreenPos(0.5f, 0.72f))
        } else if (vm?.isRoutingStarted?.value == true) {
            // A gentle rightward bias keeps the route clear of the host guidance panel.
            // Use a ratio so the shift scales with the AA surface, without the larger home inset.
            map.options.setLocationFollowViewportInsets(0f, 0f, 0f, 0f)
            map.options.setLocationFollowAnchorRatio(ScreenPos(0.70f, 0.80f))
        } else if (useHomeFollowViewport && area != null && width > 0 && height > 0 &&
            area.width() > 0 && area.height() > 0
        ) {
            applyStableAreaFollowViewport(map, area)
        } else {
            map.options.setLocationFollowViewportInsets(0f, 0f, 0f, 0f)
            map.options.setLocationFollowAnchorRatio(ScreenPos(0.5f, 0.80f))
        }
    }

    private fun applyStableAreaFollowViewport(map: AndroidAutoMapView, area: Rect) {
        map.options.setLocationFollowViewportInsets(
            area.left.coerceAtLeast(0).toFloat(),
            area.top.coerceAtLeast(0).toFloat(),
            (width - area.right).coerceAtLeast(0).toFloat(),
            (height - area.bottom).coerceAtLeast(0).toFloat()
        )
        map.options.setLocationFollowAnchorRatio(ScreenPos(0.5f, 0.60f))
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        Log.d("AA", "onVisibleAreaChanged $visibleArea")
        val span = HorizontalSpan(visibleArea.left, visibleArea.right)
        if (DashboardViewportPolicy.needsHostResync(width, span, elapsedSinceFullVisibleAreaMs())) {
            requestHostAreaResync()
        }
        if (isStaleDashboardEcho(visibleArea, "visible")) return
        if (!DashboardViewportPolicy.isDashboard(width, span, null)) {
            lastFullVisibleAreaAtMs = SystemClock.uptimeMillis()
        }
        lastVisibleArea = Rect(visibleArea)
        onViewportAreaChanged()
        requestRender()
    }
    override fun onStableAreaChanged(stableArea: Rect) {
        Log.d("AA", "onStableAreaChanged $stableArea")
        if (isStaleDashboardEcho(stableArea, "stable")) return
        lastStableArea = Rect(stableArea)
        applyLocationFollowViewport()
        if (useHomeFollowViewport && vm?.runtime?.aaSurfaceReady == true && !isRoutePreviewActive()) {
            vm?.runtime?.aaFollowMyLocation = true
            recenter()
        }
        onViewportAreaChanged()

        attachRedrawListener()
        restoreRoutePreviewOverlayIfNeeded(invalidateScreen = false)
        // Host paneli yerlesirken stable area birkac kez degisebilir. Bu zorunlu
        // yeniden sigdirmayi animasyonsuz yap; animasyon yalniz rota seciminde kalsin.
        maybeFitSelectedRoutePreview(animated = false)

        requestRender()
    }

    fun requestRoutePreviewSelectedRouteFit(animated: Boolean = true) {
        maybeFitSelectedRoutePreview(animated = animated)
    }

    private fun maybeFitSelectedRoutePreview(animated: Boolean) {
        val v = vm ?: return
        if (v.isRoutingStarted.value) return
        val hasPreview = v.runtime.navigationUsageAA?.hasRoutePreviewAA(v) == true ||
                AANavigationDataHolder.routeOptions.isNotEmpty()
        if (!hasPreview) {
            routePreviewSelectedFitSignature = null
            return
        }
        val points = v.runtime.navigationUsageAA?.getSelectedRoutePointsAA() ?: return
        fitPointsInStableArea(points, animated)
    }

    private fun fitPointsInStableArea(points: MapPosVector, animated: Boolean) {
        val count = points.size().toInt()
        if (count <= 0) return

        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        for (i in 0 until count) {
            val p = points.get(i)
            val lat = p.y
            val lon = p.x
            if (!lat.isFinite() || !lon.isFinite()) continue
            if (lat < minLat) minLat = lat
            if (lat > maxLat) maxLat = lat
            if (lon < minLon) minLon = lon
            if (lon > maxLon) maxLon = lon
        }
        if (!minLat.isFinite() || !maxLat.isFinite() || !minLon.isFinite() || !maxLon.isFinite()) return

        val area = lastStableArea ?: Rect(0, 0, width, height)
        if (area.width() <= 0 || area.height() <= 0) return

        // Aynı sınırlara sahip alternatifleri ayır; aynı rotayı tekrar sığdırma.
        val signature = "%d|%d|%.5f|%.5f|%.5f|%.5f|%d|%d|%d|%d".format(
            vm?.favoriteAlternativeState?.value ?: 0, count, minLat, minLon, maxLat, maxLon,
            area.left, area.top, area.right, area.bottom
        )
        if (signature == routePreviewSelectedFitSignature) return

        val density = carContext.resources.displayMetrics.density.coerceAtLeast(1f)
        val pad = 24f * density
        val minSx = area.left + pad
        val minSy = area.top + pad
        val maxSx = area.right - pad
        val maxSy = area.bottom - pad
        if (maxSx <= minSx || maxSy <= minSy) return

        if (!makeCurrent()) return
        val mv = vm?.runtime?.mapViewAA ?: return
        val fitApplied = runCatching {
            vm?.runtime?.aaFollowMyLocation = false
            mv.setFollowBlueDot(false)
            if (minLat == maxLat && minLon == maxLon) {
                mv.setFocusPos(MapPos(minLon, minLat), if (animated) 0.45f else 0f)
                mv.setZoom(18f, if (animated) 0.45f else 0f)
            } else {
                mv.moveToFitBounds(
                    MapBounds(MapPos(minLon, minLat), MapPos(maxLon, maxLat)),
                    ScreenBounds(ScreenPos(minSx, minSy), ScreenPos(maxSx, maxSy)),
                    false,
                    true,
                    true,
                    if (animated) 0.45f else 0f
                )
            }
            true
        }.getOrElse { false }
        if (!fitApplied) return

        routePreviewSelectedFitSignature = signature
        requestRender()
    }

    fun panByPixels(dxPx: Float, dyPx: Float) {
        val bm = vm?.runtime?.mapViewAA ?: return
        // Manuel pan işlemi: takip modunu kapat
        MapVMProvider.get()?.let { v ->
            v.runtime.mapViewAA?.setFollowBlueDot(false)
            v.runtime.aaFollowMyLocation = false
        }
        if (!makeCurrent()) return
        if (width <= 0 || height <= 0) return
        val cx = width / 2f
        val cy = height / 2f
        val p1 = bm.screenToMap(ScreenPos(cx, cy))
        val p2 = bm.screenToMap(ScreenPos(cx + dxPx, cy + dyPx))
        if (!p1.isFinite() || !p2.isFinite()) return
        val delta = MapVec(p1.x - p2.x, p1.y - p2.y)
        if (abs(delta.x) + abs(delta.y) < 1e-6) return
        bm.pan(delta, 0f)
        requestRender()
    }

    fun zoom(delta: Float) {
        val v = vm ?: return
        val m = v.runtime.mapViewAA ?: return
        if (!makeCurrent()) return
        val blueDotPos = if (m.isFollowBlueDot) {
            v.runtime.navigationUsageAA?.snapLocationSourceProxyAA?.lastLocation?.coordinate
                ?: v.runtime.gpsLocationSourceAA?.lastKnownLocation?.let {
                    MapPos(it.longitude, it.latitude)
                }
                ?: AppSession.getLastKnowLocation()
        } else {
            null
        }
        if (blueDotPos != null) {
            m.zoom(delta, blueDotPos, 0f)
        } else {
            m.zoom(delta, 0f)
        }
        if (delta < 0f && v.isRoutingStarted.value && m.isFollowBlueDot) {
            v.runtime.navigationUsageAA?.keepManualZoomOut()
        }
        requestRender()
    }

    fun recenter() {
        val v = vm ?: return
        val m = v.runtime.mapViewAA ?: return
        // Gecikmiş merkezleme çağrıları preview sırasında takibi açmasın.
        if (isRoutePreviewActive(v)) {
            v.runtime.aaFollowMyLocation = false
            m.setFollowBlueDot(false)
            return
        }
        if (!makeCurrent()) return
        val pos = AppSession.getLastKnowLocation() ?: recenterTarget
        if (pos != null) {
            if (v.isRoutingStarted.value) {
                v.runtime.navigationUsageAA?.restoreAutomaticNavigationZoom()
                m.setFollowBlueDot(true)
                v.runtime.navigationUsageAA?.applyNavigationCamera(v)
            } else {
                m.setFollowBlueDot(true, 18f, 1f)
            }
            requestRender()
        }
    }

    /** Preview sırasında takibi açmadan mevcut konuma döner. */
    fun recenterRoutePreview() {
        val v = vm ?: return
        if (!isRoutePreviewActive(v)) return
        val map = v.runtime.mapViewAA ?: return
        val pos = AppSession.getLastKnowLocation() ?: recenterTarget ?: return
        if (!makeCurrent()) return
        v.runtime.aaFollowMyLocation = false
        map.setFollowBlueDot(false)
        // Konumu sol panel dışında kalan harita alanına yerleştir.
        map.setFocusPos(pos, 0f)
        map.setZoom(18f, 0f)
        val area = lastStableArea
        if (area != null && width > 0 && height > 0 && area.width() > 0 && area.height() > 0) {
            val anchor = ScreenPos(area.left + area.width() * 0.5f, area.top + area.height() * 0.6f)
            val anchorPos = map.screenToMap(anchor)
            if (anchorPos.isFinite()) {
                map.pan(MapVec(pos.x - anchorPos.x, pos.y - anchorPos.y), 0f)
            }
        }
        requestAnimationFrames()
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        MapVMProvider.get()?.let { v ->
            v.runtime.mapViewAA?.setFollowBlueDot(false)
            v.runtime.aaFollowMyLocation = false
        }
        panByPixels(-distanceX, -distanceY)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        MapVMProvider.get()?.let { v ->
            v.runtime.mapViewAA?.setFollowBlueDot(false)
            v.runtime.aaFollowMyLocation = false
        }
        if (makeCurrent()) {
            vm?.runtime?.mapViewAA?.zoom(log2(scaleFactor), 0f)
            requestRender()
        }
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    private fun ensureBaseMap() {
        val v = vm ?: run { Log.w("AA", "ensureBaseMap: MapViewModel is null"); return }
        if (v.runtime.mapViewAA != null) return

        v.runtime.mapViewAA = AndroidAutoMapView(carContext).apply {
            GatewayAuthConfigurator.configure()
            runCatching { options.setDPI(160f) }
        }

        val settings = MapVMProvider.getSettings() ?: run {
            Log.w("AA", "ensureBaseMap: MapSettingsViewModel is null")
            return
        }
        try {
            initMapForAA(v.runtime.mapViewAA!!, carContext, v, settings)
        } catch (t: Throwable) {
            Log.e("AA", "initMapForAA failed: ${t.message}", t)
        }
    }

    fun handleOfflineTransition() {
        traceRender("offline_transition")
        val viewModel = vm
        viewModel?.runtime?.aaSurfaceReady = false
        renderHandler.removeCallbacksAndMessages(null)
        redrawPending = false
        isDrawing.set(false)

        if (viewModel != null) {
            // Katmanlar yeniden ekleneceği için önceki renderer'dan tamamen ayır
            runCatching { viewModel.runtime.navigationUsageAA?.detachRouteLayersFromAA(viewModel) }
            runCatching { detachTrafficLayer(viewModel, forAA = true) }

            val oldMap = viewModel.runtime.mapViewAA
            fun removeLayer(layer: com.basarsoft.yolbil.layers.Layer?) {
                if (layer != null) runCatching { oldMap?.layers?.remove(layer) }
            }
            removeLayer(viewModel.runtime.vectorLayerAA)
            removeLayer(viewModel.runtime.vectorLayerMarkerAA)
            removeLayer(viewModel.runtime.poiVectorLayerMarkerAA)
            removeLayer(viewModel.runtime.poiBalloonPopupVectorLayerAA)
            removeLayer(viewModel.runtime.blueDotVectorLayerAA)

            viewModel.runtime.vectorLayerAA = null
            viewModel.runtime.indoorOverlayLayerAA = null
            com.basarsoft.connectedyolbil.infrastructure.runtime.auto.AutoMapRuntime.indoorTileDecoderAA = null
            viewModel.runtime.vectorLayerMarkerAA = null
            viewModel.runtime.poiVectorLayerMarkerAA = null
            viewModel.runtime.poiBalloonPopupVectorLayerAA = null
            viewModel.runtime.blueDotVectorLayerAA = null
        }

        runCatching { viewModel?.runtime?.mapViewAA?.onSurfaceDestroyed() }
        runCatching { viewModel?.runtime?.mapViewAA?.delete() }
        viewModel?.runtime?.mapViewAA = null
        destroyEgl()
    }

    fun resumeAfterOffline() {
        traceRender("offline_resume")
        ensureNativeReady()
        ensureBaseMap()
        attachRedrawListener()
        val surface = currentSurface
        if (surface != null) {
            runCatching {
                vm?.runtime?.mapViewAA?.setRenderDisabled(false)
                vm?.runtime?.mapViewAA?.onSurfaceAvailable(surface, width, height)
            }
            vm?.runtime?.aaSurfaceReady = true
        }
        attachRedrawListener()
        restoreSpeedHud()
        oneShotWhilePhoneFg = true
        lastHostDark = null
        setHostDarkMode(carContext.isDarkMode)
        requestRender()
    }

    private fun restoreActiveNavigationIfNeeded() {
        vm?.let { viewModel ->
            runCatching {
                viewModel.runtime.navigationUsageAA?.ensureActiveRouteLayersAttached(viewModel)
            }.onFailure {
                Log.w("AA", "Aktif rota katmanları geri yüklenemedi: ${it.message}", it)
            }
        }
    }

    private fun ensureNativeReady() {
        if (nativeReady) return
        synchronized(nativeLock) {
            if (nativeReady) return
            try {
                com.basarsoft.yolbil.ui.MapView.registerLicense("YOUR_LICENSE_KEY", carContext)
            } catch (t: Throwable) {
                Log.w("AA", "registerLicense warn: ${t.message}")
            } finally {
                nativeReady = true
            }
        }
    }

    // Can be called after runtime permissions are granted
    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    fun ensureBaseMapSafe() {
        try {
            ensureNativeReady()
            ensureBaseMap()
            attachRedrawListener()
            requestRender()
        } catch (_: Throwable) {
            // no-op; will be retried when surface/template changes
        }
    }

    private fun drawFrame() {
        if (vm?.runtime?.mapViewAA != null) {
            runCatching { vm?.runtime?.mapViewAA?.requestRender() }
            return
        }
        if (MapVMProvider.isPhoneForeground() && !oneShotWhilePhoneFg) return
        if (!eglReady()) return
        try {
            // Native draw (fallback if mapViewAA is somehow used outside AndroidAutoMapView)
            drawSpeedHudOverlay()
        } catch (t: Throwable) {
            Log.w("AA", "onDrawFrame error: ${t.message}", t)
        }
        runCatching { EGL14.eglSwapBuffers(eglDisplay, eglSurface) }
            .onFailure { Log.w("AA", "eglSwapBuffers failed: ${it.message}") }
    }

    private var hudProgram: Int = 0
    private var hudPosLoc: Int = -1
    private var hudTexLoc: Int = -1
    private var hudSamplerLoc: Int = -1
    private var hudVbo: Int = 0
    private var hudTbo: Int = 0
    private var hudTexId: Int = 0
    private var hudBitmap: Bitmap? = null
    private var hudDirty: Boolean = true
    private var lastSpeed: Int = -1
    private var lastLimit: Int = -1
    private var lastStrip: EnforcementStrip? = null
    private var lastActiveNav: Boolean = false
    @Volatile private var hudNeedsRecreate: Boolean = true
    private val hudResourceOwnership = GlResourceOwnership()
    private var hudRetryAfterMs = 0L
    private var dashboardHudBaseKey: String? = null
    private var dashboardHudBaseTop = 0f

    private fun invalidateHudGl() {
        hudDirty = true
        hudNeedsRecreate = true
    }

    private fun resetHudGlObjects(context: EGLContext) {
        hudResourceOwnership.reset(context, ::hudProgramHasSampler, delete = {
            try {
                if (hudVbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(hudVbo), 0)
            } catch (_: Throwable) {}
            try {
                if (hudTbo != 0) GLES20.glDeleteBuffers(1, intArrayOf(hudTbo), 0)
            } catch (_: Throwable) {}
            try {
                if (hudTexId != 0) GLES20.glDeleteTextures(1, intArrayOf(hudTexId), 0)
            } catch (_: Throwable) {}
            try {
                if (hudProgram != 0) GLES20.glDeleteProgram(hudProgram)
            } catch (_: Throwable) {}
        }, forget = {
            hudProgram = 0
            hudPosLoc = -1
            hudTexLoc = -1
            hudSamplerLoc = -1
            hudVbo = 0
            hudTbo = 0
            hudTexId = 0
            hudDirty = true
        })
    }

    private fun hudProgramHasSampler(name: String): Boolean =
        hudProgram != 0 && GLES20.glIsProgram(hudProgram) &&
            GLES20.glGetUniformLocation(hudProgram, name) >= 0

    private fun ensureHudObjects() {
        val context = EGL14.eglGetCurrentContext()
        if (context == EGL14.EGL_NO_CONTEXT) return
        // A reused context/program handle is not proof of ownership. The active sampler
        // name identifies this HUD allocation even if a surface callback was missed.
        val ownsObjects = hudResourceOwnership.owns(context, ::hudProgramHasSampler)
        if (ownsObjects && !hudNeedsRecreate && hudVbo != 0 && hudTexId != 0) return
        val now = SystemClock.elapsedRealtime()
        if (now < hudRetryAfterMs) return
        hudRetryAfterMs = now + 2_000
        traceRender("hud_rebuild", "owned=$ownsObjects hadProgram=${hudProgram != 0} " +
            "invalidated=$hudNeedsRecreate context=${context.hashCode()}")
        resetHudGlObjects(context)
        hudNeedsRecreate = false
        val vs = "attribute vec4 aPos; attribute vec2 aTex; varying vec2 vTex; void main(){ gl_Position=aPos; vTex=aTex; }"
        val samplerName = hudResourceOwnership.samplerName
        val fs = "precision mediump float; varying vec2 vTex; uniform sampler2D $samplerName; void main(){ gl_FragColor = texture2D($samplerName, vTex); }"
        var vsh = 0
        var fsh = 0
        var program = 0
        val buffers = IntArray(2)
        val tex = IntArray(1)
        var complete = false
        try {
            fun compile(shader: Int, source: String) {
                check(shader != 0) { "HUD shader allocation failed" }
                GLES20.glShaderSource(shader, source)
                GLES20.glCompileShader(shader)
                val status = IntArray(1)
                GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
                check(status[0] == GLES20.GL_TRUE) { "HUD shader compilation failed" }
            }
            vsh = GLES20.glCreateShader(GLES20.GL_VERTEX_SHADER)
            compile(vsh, vs)
            fsh = GLES20.glCreateShader(GLES20.GL_FRAGMENT_SHADER)
            compile(fsh, fs)
            program = GLES20.glCreateProgram()
            check(program != 0) { "HUD program allocation failed" }
            GLES20.glAttachShader(program, vsh)
            GLES20.glAttachShader(program, fsh)
            GLES20.glLinkProgram(program)
            val status = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0)
            check(status[0] == GLES20.GL_TRUE) { "HUD program linking failed" }
            val posLoc = GLES20.glGetAttribLocation(program, "aPos")
            val texLoc = GLES20.glGetAttribLocation(program, "aTex")
            val samplerLoc = GLES20.glGetUniformLocation(program, samplerName)
            check(posLoc >= 0 && texLoc >= 0 && samplerLoc >= 0) { "HUD shader bindings missing" }
            GLES20.glGenBuffers(2, buffers, 0)
            GLES20.glGenTextures(1, tex, 0)
            check(buffers.all { it != 0 } && tex[0] != 0) { "HUD buffer allocation failed" }
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            hudProgram = program
            hudPosLoc = posLoc
            hudTexLoc = texLoc
            hudSamplerLoc = samplerLoc
            hudVbo = buffers[0]
            hudTbo = buffers[1]
            hudTexId = tex[0]
            complete = true
            hudRetryAfterMs = 0
        } finally {
            // These handles were allocated in this call, so ownership is known even
            // when compilation/linking failed and the sampler cannot be queried.
            if (vsh != 0) GLES20.glDeleteShader(vsh)
            if (fsh != 0) GLES20.glDeleteShader(fsh)
            if (!complete) {
                if (program != 0) GLES20.glDeleteProgram(program)
                GLES20.glDeleteBuffers(2, buffers, 0)
                GLES20.glDeleteTextures(1, tex, 0)
            }
        }
    }

    private fun drawSpeedHudOverlay() {
        if (EGL14.eglGetCurrentContext() == EGL14.EGL_NO_CONTEXT) return
        val visible = sharedPreferencesManager?.getTopSpeedVisible("speed_limit") ?: true
        if (!visible) return
        if (width <= 0 || height <= 0) return

        val settings = MapVMProvider.getSettings()
        val isActive = AANavigationDataHolder.speedHudActive ||
            MapVMProvider.get()?.isRoutingStarted?.value == true
        if (!isActive) {
            lastActiveNav = false
            return
        }
        if (!lastActiveNav) {
            lastActiveNav = true
            hudDirty = true
        }

        var speed = AANavigationDataHolder.currentSpeedKmh
        var limit = AANavigationDataHolder.speedLimitKmh
        if (speed <= 0) {
            speed = (settings?.currentSpeed?.value ?: 0).coerceAtLeast(0)
            if (speed > 0) AANavigationDataHolder.currentSpeedKmh = speed
        }
        if (limit <= 0) {
            limit = settings?.topSpeedLimit?.value?.toIntOrNull() ?: 0
            if (limit > 0) AANavigationDataHolder.speedLimitKmh = limit
        }
        val isSpeeding = limit > 0 && speed > limit

        // Pulse animasyonu: hız sınırı aşıldığında sinüs dalgası ile yumuşak alpha geçişi
        val pulsePhase = if (isSpeeding) {
            val t = (System.currentTimeMillis() % 1200) / 1200.0
            (kotlin.math.sin(t * 2.0 * Math.PI) * 0.5 + 0.5).toFloat() // 0.0 → 1.0 → 0.0 (1.2s döngü)
        } else 0f

        val strip = currentEnforcementStrip()
        if (speed != lastSpeed || limit != lastLimit || strip != lastStrip || hudBitmap == null || isSpeeding) {
            lastSpeed = speed
            lastLimit = limit
            lastStrip = strip
            hudBitmap = renderSpeedHudBitmap(speed, limit, pulsePhase, strip)
            hudDirty = true
        }

        ensureHudObjects()
        val bmp = hudBitmap ?: return
        if (hudProgram == 0 || hudTexId == 0) return

        if (hudDirty) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, hudTexId)
            android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            hudDirty = false
        }

        val surfaceW = width
        val surfaceH = height
        val scale = (carContext.resources.displayMetrics.density).coerceAtLeast(1f)
        val leftPx: Float
        val topPx: Float
        val rightPx: Float
        val bottomPx: Float
        if (dashboardViewport) {

            val area = clampedArea(lastStableArea ?: lastVisibleArea, surfaceW, surfaceH)
            // Stable area eski kalabilir; HUD yatayda gorunen alanin icinde tutulur.
            val visibleNow = clampedArea(lastVisibleArea, surfaceW, surfaceH)
            val boundLeft = maxOf(area.left, visibleNow.left)
            val boundRight = minOf(area.right, visibleNow.right)
            if (boundRight > boundLeft) {
                area.left = boundLeft
                area.right = boundRight
            } else {
                area.left = visibleNow.left
                area.right = visibleNow.right
            }
            val margin = 8f * scale
            val fit = minOf(
                0.8f,
                (area.width() - 2f * margin) / bmp.width.toFloat(),
                (area.height() - 2f * margin) / bmp.height.toFloat()
            ).coerceAtLeast(0.1f)
            val wPx = bmp.width * fit
            val hPx = bmp.height * fit
            rightPx = (area.right - margin).coerceAtMost(surfaceW.toFloat())
            leftPx = (rightPx - wPx).coerceAtLeast(area.left.toFloat())

            val baseKey = "${surfaceW}x$surfaceH|${area.left}|${area.right}|${lastStableArea != null}"
            if (baseKey != dashboardHudBaseKey) {
                dashboardHudBaseKey = baseKey
                dashboardHudBaseTop = area.bottom - margin - 3.8f * hPx
            }
            val visibleTop = lastVisibleArea?.top?.takeIf { it in 0 until surfaceH } ?: 0
            val minTop = maxOf(area.top, visibleTop) + margin
            topPx = dashboardHudBaseTop.coerceAtLeast(minTop)
            bottomPx = (topPx + hPx).coerceAtMost(surfaceH.toFloat())
        } else {
            val wPx = bmp.width.toFloat()
            val hPx = bmp.height.toFloat()
            val marginX = 6f * scale

            // Çarpı (Close) ve Artı (Zoom In) butonları arasına tam oturması için mutlak dikey pozisyon
            topPx = 82f * scale
            leftPx = (surfaceW.toFloat() - wPx - marginX).coerceAtLeast(4f)
            rightPx = leftPx + wPx
            bottomPx = (topPx + hPx).coerceAtMost(surfaceH.toFloat())
        }

        fun toNdcX(px: Float) = (px / surfaceW.toFloat()) * 2f - 1f
        fun toNdcY(py: Float) = 1f - (py / surfaceH.toFloat()) * 2f

        val x1 = toNdcX(leftPx)
        val y1 = toNdcY(topPx)
        val x2 = toNdcX(rightPx)
        val y2 = toNdcY(bottomPx)

        val verts = floatArrayOf(
            x1, y1, 0f,
            x2, y1, 0f,
            x1, y2, 0f,
            x2, y2, 0f
        )
        val uvs = floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f
        )
        val vb = java.nio.ByteBuffer.allocateDirect(verts.size * 4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
        vb.put(verts).position(0)
        val tb = java.nio.ByteBuffer.allocateDirect(uvs.size * 4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer()
        tb.put(uvs).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, hudVbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, verts.size * 4, vb, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, hudTbo)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, uvs.size * 4, tb, GLES20.GL_DYNAMIC_DRAW)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        GLES20.glDisable(GLES20.GL_CULL_FACE)
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glUseProgram(hudProgram)
        GLES20.glEnableVertexAttribArray(hudPosLoc)
        GLES20.glEnableVertexAttribArray(hudTexLoc)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, hudVbo)
        GLES20.glVertexAttribPointer(hudPosLoc, 3, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, hudTbo)
        GLES20.glVertexAttribPointer(hudTexLoc, 2, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, hudTexId)
        GLES20.glUniform1i(hudSamplerLoc, 0)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        GLES20.glDisableVertexAttribArray(hudPosLoc)
        GLES20.glDisableVertexAttribArray(hudTexLoc)
        GLES20.glUseProgram(0)
        GLES20.glDisable(GLES20.GL_BLEND)
    }

    /** Left of the speed circles, between the close and zoom buttons: the phone's corridor card lies flat here. */
    private enum class StripTone { RADAR, APPROACH, NORMAL, ABOVE }
    private data class EnforcementStrip(
        val tone: StripTone,
        val title: String,
        val value: String,
        val line1: String = "",
        val line2: String = ""
    )

    private fun formatStripDistance(metres: Double): String {
        if (metres < 950) return "${(Math.round(metres / 50) * 50).coerceAtLeast(50)} m"
        return String.format(java.util.Locale("tr"), "%.1f km", metres / 1000.0)
    }

    private fun currentEnforcementStrip(): EnforcementStrip? {
        // Hosts from Car API 5 show this in their own trip card; older ones only have the map surface.
        if (carContext.carAppApiLevel >= 5) return null
        // A radar is near and brief; the corridor gauge is back as soon as it is passed.
        val radar = SpeedEnforcementUi.radarApproachM
        if (radar >= 0) return EnforcementStrip(StripTone.RADAR, carContext.getString(R.string.enf_aa_radar), formatStripDistance(radar))
        // The corridor card under the maneuver shows the corridor; the strip keeps it only without the card.
        if (com.basarsoft.connectedyolbil.auto.ui.AACorridorCardRenderer.visible) return null
        val hud = SpeedEnforcementUi.corridorHud.value ?: return null
        if (hud.approaching) {
            return EnforcementStrip(StripTone.APPROACH, carContext.getString(R.string.enf_hud_corridor), formatStripDistance(hud.distanceToEntryM))
        }
        val average = hud.averageKmh?.toString() ?: "—"
        val title = carContext.getString(R.string.enf_hud_average)
        if (hud.aboveLimit) {
            val keep = hud.recommendedKmh
            return if (keep != null) EnforcementStrip(StripTone.ABOVE, title, average,
                carContext.getString(R.string.enf_aa_go_max_value, keep), carContext.getString(R.string.enf_aa_go_max_label))
            else EnforcementStrip(StripTone.ABOVE, title, average, formatStripDistance(hud.remainingM), carContext.getString(R.string.enf_hud_remaining))
        }
        return EnforcementStrip(StripTone.NORMAL, title, average, formatStripDistance(hud.remainingM), carContext.getString(R.string.enf_hud_remaining))
    }

    private fun drawEnforcementStrip(c: Canvas, strip: EnforcementStrip, width: Float, centerY: Float, scale: Float) {
        val dark = lastHostDark == true
        val background: Int; val accent: Int; val titleColor: Int; val valueColor: Int; val textColor: Int
        when (strip.tone) {
            StripTone.RADAR -> {
                background = if (dark) 0xFF2B2D31.toInt() else Color.WHITE; accent = 0xFFD93025.toInt()
                titleColor = if (dark) 0xFFF6B8B3.toInt() else 0xFFA3201A.toInt()
                valueColor = if (dark) Color.WHITE else 0xFF16263D.toInt(); textColor = valueColor
            }
            StripTone.APPROACH -> {
                background = if (dark) 0xFF3A2C14.toInt() else 0xFFFFF4E2.toInt(); accent = 0xFFF2B544.toInt()
                titleColor = if (dark) 0xFFFFD27A.toInt() else 0xFF7A3E06.toInt(); valueColor = titleColor; textColor = titleColor
            }
            StripTone.NORMAL -> {
                background = if (dark) 0xFF2B2D31.toInt() else Color.WHITE; accent = 0xFFF2B544.toInt()
                titleColor = if (dark) 0xFFC9D3E0.toInt() else 0xFF5B6B80.toInt()
                valueColor = if (dark) 0xFF6DD58C.toInt() else 0xFF15803D.toInt()
                textColor = if (dark) Color.WHITE else 0xFF16263D.toInt()
            }
            StripTone.ABOVE -> {
                background = if (dark) 0xFF3A1F22.toInt() else 0xFFFDECEA.toInt(); accent = if (dark) 0xFFF28B82.toInt() else 0xFFD93025.toInt()
                titleColor = if (dark) 0xFFF6B8B3.toInt() else 0xFFA3201A.toInt()
                valueColor = if (dark) 0xFFFFB4AB.toInt() else 0xFFC5221F.toInt()
                textColor = titleColor
            }
        }
        val height = 66f * scale
        val top = centerY - height / 2f
        val radius = 14f * scale
        val rect = android.graphics.RectF(0f, top, width, top + height)
        c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = background })
        c.save()
        c.clipRect(0f, top, width, top + 4f * scale)
        c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        c.restore()
        val pad = 10f * scale
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.DEFAULT_BOLD }
        paint.color = titleColor; paint.textSize = 11f * scale; paint.textAlign = Paint.Align.LEFT
        c.drawText(strip.title, pad, top + 23f * scale, paint)
        paint.color = valueColor; paint.textSize = (if (strip.line1.isEmpty()) 22f else 26f) * scale
        c.drawText(strip.value, pad, top + 53f * scale, paint)
        if (strip.line1.isNotEmpty()) {
            paint.textAlign = Paint.Align.RIGHT
            paint.color = textColor; paint.textSize = 14f * scale
            c.drawText(strip.line1, width - pad, top + 34f * scale, paint)
            paint.textSize = 11f * scale; paint.typeface = android.graphics.Typeface.DEFAULT
            c.drawText(strip.line2, width - pad, top + 50f * scale, paint)
        }
    }

    private fun renderSpeedHudBitmap(current: Int, limit: Int, pulsePhase: Float = 0f, strip: EnforcementStrip? = null): Bitmap {
        val scale = (carContext.resources.displayMetrics.density).coerceAtLeast(1f)
        val circleSize = (72f * scale).toInt()
        val spacing = (8f * scale).toInt()
        
        val hasLimit = limit > 0
        val currentDisplay = if (current < 0) 0 else current
        val showSpeed = true
        val isSpeeding = hasLimit && currentDisplay > limit
        
        // Glow için ekstra padding
        val glowPad = if (isSpeeding) (6f * scale).toInt() else 0
        
        // Bitmap genişliği: hız 0 ise sadece limit dairesi, ikisi de varsa yan yana
        val stripWidth = if (strip != null) (124f * scale).toInt() else 0
        val stripSpace = if (strip != null) stripWidth + (6f * scale).toInt() else 0
        val w = stripSpace + when {
            showSpeed && hasLimit -> (circleSize * 2) + spacing + glowPad * 2
            showSpeed -> circleSize + glowPad * 2
            hasLimit -> circleSize
            else -> 1 // fallback — hiçbiri yoksa minimum bitmap
        }
        val h = if (showSpeed) circleSize + glowPad * 2 else circleSize
        
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)

        val r = circleSize * 0.45f
        val strokeW = 5f * scale
        val rInner = r - (strokeW / 2f)
        val cy = h / 2f
        val offsetX = glowPad.toFloat() + stripSpace
        if (strip != null) drawEnforcementStrip(c, strip, stripWidth.toFloat(), cy, scale)

        val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val grayStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; style = Paint.Style.STROKE; strokeWidth = strokeW }
        val redStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.RED; style = Paint.Style.STROKE; strokeWidth = strokeW }
        
        // --- Anlık Hız Göstergesi (Sol Taraf) — sadece hız > 0 ise çiz ---
        if (showSpeed) {
            val currentCx = offsetX + circleSize / 2f
            
            if (isSpeeding) {
                // Pulse alpha: 0.85 → 1.0 → 0.85
                val pulseAlpha = (0.85f + 0.15f * pulsePhase)
                val alphaInt = (pulseAlpha * 255).toInt().coerceIn(0, 255)
                
                // Dış glow halkası (açık pembe, pulse ile genişler)
                val glowAlpha = (80 * pulsePhase).toInt().coerceIn(0, 255)
                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(glowAlpha, 255, 182, 213)
                    style = Paint.Style.FILL
                }
                val glowRadius = r + (3f * scale) + (3f * scale * pulsePhase)
                c.drawCircle(currentCx, cy, glowRadius, glowPaint)
                
                // Ana açık pembe dolgu
                val warningFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(alphaInt, 255, 182, 210)
                    style = Paint.Style.FILL
                }
                c.drawCircle(currentCx, cy, r, warningFill)
                
                // Beyaz yazı
                val speedTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    textSize = circleSize * 0.45f
                }
                val speedText = currentDisplay.toString()
                val textY = cy - (speedTextPaint.descent() + speedTextPaint.ascent()) / 2f
                c.drawText(speedText, currentCx, textY, speedTextPaint)
            } else {
                // Normal durum: beyaz arka plan, koyu gri kenar, siyah yazı
                c.drawCircle(currentCx, cy, r, whiteFill)
                c.drawCircle(currentCx, cy, rInner, grayStroke)
                
                val speedTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.DEFAULT_BOLD
                    textSize = circleSize * 0.45f
                }
                val speedText = currentDisplay.toString()
                val textY = cy - (speedTextPaint.descent() + speedTextPaint.ascent()) / 2f
                c.drawText(speedText, currentCx, textY, speedTextPaint)
            }
        }

        // --- Hız Sınırı Göstergesi ---
        if (hasLimit) {
            // Hız gösteriliyorsa sağ tarafta, gösterilmiyorsa tek başına ortada
            val limitCx = if (showSpeed) {
                offsetX + circleSize.toFloat() + spacing + (circleSize / 2f)
            } else {
                circleSize / 2f
            }
            
            c.drawCircle(limitCx, cy, r, whiteFill)
            c.drawCircle(limitCx, cy, rInner, redStroke)
            
            val limitTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
                textSize = circleSize * 0.45f
            }
            
            val limitY = cy - (limitTextPaint.descent() + limitTextPaint.ascent()) / 2f
            c.drawText(limit.toString(), limitCx, limitY, limitTextPaint)
        }

        return bmp
    }

    private fun initEgl(surface: Surface) {
        try {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY).also {
                if (it == null || it == EGL14.EGL_NO_DISPLAY) {
                    Log.e("AA", "eglGetDisplay failed")
                }
            }
            val ver = IntArray(2)
            if (eglDisplay == null || !EGL14.eglInitialize(eglDisplay, ver, 0, ver, 1)) {
                Log.e("AA", "eglInitialize failed")
                return
            }

            val cfgAttr = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
            val cfgArr = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            if (!EGL14.eglChooseConfig(eglDisplay, cfgAttr, 0, cfgArr, 0, 1, num, 0) || cfgArr[0] == null) {
                Log.e("AA", "eglChooseConfig failed")
                return
            }
            val cfg = cfgArr[0]

            val ctxAttr = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            eglContext = EGL14.eglCreateContext(eglDisplay, cfg, EGL14.EGL_NO_CONTEXT, ctxAttr, 0)
            if (eglContext == null || eglContext == EGL14.EGL_NO_CONTEXT) {
                Log.e("AA", "eglCreateContext failed")
                return
            }

            val surfAttr = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, cfg, surface, surfAttr, 0)
            if (eglSurface == null || eglSurface == EGL14.EGL_NO_SURFACE) {
                Log.e("AA", "eglCreateWindowSurface failed")
                return
            }

            if (makeCurrent()) {
                resetHudGlObjects(EGL14.eglGetCurrentContext())
            }
            runCatching { EGL14.eglSwapInterval(eglDisplay, 1) }
        } catch (t: Throwable) {
            Log.e("AA", "initEgl exception: ${t.message}", t)
        }
    }

    private fun makeCurrent(): Boolean {
        if (vm?.runtime?.mapViewAA != null) return true
        val d = eglDisplay ?: return false
        val s = eglSurface ?: return false
        val c = eglContext ?: return false
        return try {
            val ok = EGL14.eglMakeCurrent(d, s, s, c)
            if (!ok) Log.w("AA", "eglMakeCurrent failed: ${EGL14.eglGetError()}")
            ok
        } catch (t: Throwable) {
            Log.w("AA", "eglMakeCurrent threw: ${t.message}")
            false
        }
    }

    private fun destroyEgl() {
        try {
            val d = eglDisplay
            val s = eglSurface
            val c = eglContext
            if (d != null && s != null) {
                runCatching {
                    EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                }
                runCatching { EGL14.eglDestroySurface(d, s) }
            }
            if (d != null && c != null) {
                runCatching { EGL14.eglDestroyContext(d, c) }
            }
            if (d != null) {
                runCatching { EGL14.eglTerminate(d) }
            }
        } finally {
            // SDK rendering runs on a different thread. Do not delete or clear its
            // HUD handles here; the next GL frame checks context ownership.
            invalidateHudGl()
            eglSurface = null
            eglContext = null
            eglDisplay = null
        }
    }

    private fun MapPos.isFinite(): Boolean = x.isFinite() && y.isFinite()

    companion object Companion {
        @Volatile private var nativeReady = false
        private val nativeLock = Any()
    }

    @RequiresApi(Build.VERSION_CODES.P)
    override fun onClick(x: Float, y: Float) {
        if (!makeCurrent()) return
        val mv = vm?.runtime?.mapViewAA ?: return
        val downTime = System.currentTimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(downTime, downTime + 16L, MotionEvent.ACTION_UP, x, y, 0)
        try {
            mv.onTouchEvent(down)
            mv.onTouchEvent(up)
        } finally {
            down.recycle()
            up.recycle()
        }
        requestRender()
    }

    private fun startRouteAsync(
        start: MapPos,
        end: MapPos,
        v: MapViewModel,
        settingsVm: MapSettingsViewModel,
        isOffline: Boolean
    ) {
        aaRouteJob?.cancel()
        aaRouteJob = scope.launch {
            v.runtime.aaRouteCreateInProgress = true
            v.runtime.aaLastRouteRequestMs = System.currentTimeMillis()
            try {
                showLoading()

                val result = withTimeoutOrNull(20_000) {
                    withContext(Dispatchers.Default) {
                        v.runtime.navigationUsageAA?.navigationCreateAA(start, end, v, settingsVm, isOffline)
                    }
                }
                if (result != null) {
                    hideLoading()
                    v.updateIsRoutingStartedState(false)
                    com.basarsoft.connectedyolbil.screens.map.support.ConverterUtils.navigationConverter(result, settingsVm).let { info ->
                        info.time?.let(v::updateTotalTime)
                        info.distance?.let(v::updateTotalDistance)
                        info.arrivalTime?.let(v::updateArrivalTime)
                        val sdkFuelUsed = result.getFuelUsed()
                        if (sdkFuelUsed > 0.0) {
                            v.totalFuelConsumption.value = String.format("%.1f L", sdkFuelUsed)
                            v.fuelTypeStr.value = when(settingsVm.fuelType.value) { 0 -> "Dizel"; 1 -> "Benzin"; 2 -> "LPG"; else -> "" }
                        } else {
                            v.totalFuelConsumption.value = ""
                            v.fuelTypeStr.value = ""
                        }
                    }
                    v.runtime.navigationResult = result
                    v.updateRoutingState(true)
                    v.isRouteDisplayed.value = true
                    runCatching { com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.invalidate() }
                    requestRender()
                    CarToast.makeText(
                        carContext,
                        carContext.getString(R.string.txt_route_ready),
                        CarToast.LENGTH_SHORT
                    ).show()
                } else {
                    Log.w("AA", "Route creation timed out")
                }
            } catch (t: Throwable) {
                if (t is CancellationException) {
                    Log.d("AA", "Route job cancelled")
                } else {
                    Log.e("AA", "Route create failed: ${t.message}", t)
                }
            } finally {
                hideLoading()
                v.runtime.aaRouteCreateInProgress = false
                v.runtime.pendingAARouteStart = null
                v.runtime.pendingAARouteEnd = null
                v.runtime.pendingAAOriginText = null
                v.runtime.pendingAADestinationText = null
            }
        }
    }
}
