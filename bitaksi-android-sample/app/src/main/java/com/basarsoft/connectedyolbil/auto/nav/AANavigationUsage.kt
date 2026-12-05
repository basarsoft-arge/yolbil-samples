package com.basarsoft.connectedyolbil.auto.nav

// Android Auto navigasyon kullanim senaryolarini uygulama akisina baglar.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.Manifest
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.RequiresPermission
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.BuildConfig
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.auto.service.AACarAppService
import com.basarsoft.connectedyolbil.auto.state.AANavigationDataHolder
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.crashlytics.CrashlyticsReporter
import com.basarsoft.connectedyolbil.crashlytics.AARenderDiagnostics
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import com.basarsoft.connectedyolbil.model.toMapPos
import com.basarsoft.connectedyolbil.screens.map.navigation.toValhallaProfile
import com.basarsoft.connectedyolbil.screens.map.navigation.DriverAlertDiagnostics
import com.basarsoft.connectedyolbil.screens.map.navigation.DriverAlertConfigurer
import com.basarsoft.connectedyolbil.screens.map.navigation.configureAndroidAutoManeuverPopupIcons
import com.basarsoft.connectedyolbil.screens.map.logic.applyBlueDotAppearanceHeadless
import com.basarsoft.connectedyolbil.screens.map.logic.applyAndroidAutoLowAccuracyStyle
import com.basarsoft.connectedyolbil.screens.map.logic.placeTrafficLayerAboveBase
import com.basarsoft.connectedyolbil.screens.map.logic.reapplySavedBlueDotIcon
import com.basarsoft.connectedyolbil.screens.map.logic.setDynamicManifestCommand
import com.basarsoft.connectedyolbil.screens.map.logic.setDynamicManifestText
import com.basarsoft.connectedyolbil.screens.map.logic.updateIntermediateStopMarkers
import com.basarsoft.connectedyolbil.service.LocationTrackingService
import com.basarsoft.connectedyolbil.screens.map.support.ConverterUtils
import com.basarsoft.connectedyolbil.screens.map.support.MapStylesUtils
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.support.locale.LocalizationManager
import com.basarsoft.yolbil.auth.GatewayTokenManager
import com.basarsoft.connectedyolbil.auto.audio.AANavAudioFocus
import com.basarsoft.connectedyolbil.screens.map.navigation.NavigationTtsManager
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayGuidance
import com.basarsoft.connectedyolbil.screens.map.navigation.resetRouteProgressRemainingInfoState
import com.basarsoft.connectedyolbil.screens.map.navigation.resolveRemainingRouteInfo
import com.basarsoft.connectedyolbil.screens.map.navigation.GuidanceBeep
import com.basarsoft.connectedyolbil.screens.map.navigation.SoundMode
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceSource
import com.basarsoft.connectedyolbil.screens.map.navigation.resolveCategory
import com.basarsoft.connectedyolbil.screens.map.navigation.ReliableAndroidAutoVoiceNarrator
import com.basarsoft.connectedyolbil.screens.map.navigation.createAndroidAutoNavigationVoiceNarrator
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.MapPosVector
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.location.GPSLocationSource
import com.basarsoft.yolbil.location.Location
import com.basarsoft.yolbil.location.LocationListener
import com.basarsoft.connectedyolbil.screens.map.support.PedestrianRouteLineStyleFactory
import com.basarsoft.yolbil.location.LocationSourceSnapProxy
import com.basarsoft.yolbil.navigation.AssetsVoiceNarrator
import com.basarsoft.yolbil.navigation.CommandListener
import com.basarsoft.yolbil.navigation.GatewayNavigationBundleBuilder
import com.basarsoft.yolbil.navigation.NavigationCommand
import com.basarsoft.yolbil.navigation.RouteType
import com.basarsoft.yolbil.navigation.YolbilNavigationBundle
import com.basarsoft.connectedyolbil.traffic.TrafficEventsController
import com.basarsoft.yolbil.navigation.YolbilNavigationBundleBuilder
import com.basarsoft.yolbil.routing.NavigationResult
import com.basarsoft.yolbil.routing.NavigationResultVector
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import com.basarsoft.yolbil.ui.MapEventListener
import com.basarsoft.yolbil.ui.MapInteractionInfo
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.BalloonPopup
import com.basarsoft.yolbil.vectorelements.Marker
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.yolbil.graphics.Color
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.CancellationException
import com.basarsoft.connectedyolbil.screens.map.navigation.RoutePreparationGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.support.formatDurationMinutes

class AANavigationUsage {
    private val TAG = "AANavigationUsage"
    private val gatewayNavigationMode = 2
    private val gatewayAllowUturns = false
    private val gatewaySnapAvoidance = true
    private val gatewayGetSegments = true
    private val gatewayManifestProfile = ""
    private val betterRouteCheckIntervalSeconds = 180
    // Telefon navigasyonuyla ayni recalculate esigi; SDK iki ardisik guvenilir
    // rota-disi GPS ornegiyle bu karari dogrular.
    private val recalculateDeviationThresholdMeters = 40.0


    var bundleAA: YolbilNavigationBundle? = null
    private val routeHealth = AARouteHealthMonitor()
    private val routeHealthPending = java.util.concurrent.atomic.AtomicBoolean(false)
    private var routeHealthLastCheck = 0L
    private var routeHealthRevision = -1L
    private var routeHealthBundle: YolbilNavigationBundle? = null
    private var routeHealthLastFrames = 0L
    private var navigationResultsAA: NavigationResultVector? = null
    val isPreparingRoute = mutableStateOf(false)
    private val detailGate = RoutePreparationGate()

    private fun invalidateRoutePreparation() {
        detailGate.invalidate()
        isPreparingRoute.value = false
    }

    private suspend fun awaitVectorLayerAA(vm: MapViewModel, timeoutMs: Long = 1500L): Boolean {
        val startMs = SystemClock.elapsedRealtime()
        while (vm.runtime.vectorLayerAA == null && SystemClock.elapsedRealtime() - startMs < timeoutMs) {
            delay(50L)
        }
        val ready = vm.runtime.vectorLayerAA != null
        if (!ready) {
            Log.w(TAG, "AA vector layer not ready before navigation bundle; underpass dark mode may be skipped")
        }
        return ready
    }

    private suspend fun prepareSelectedRoute(vm: MapViewModel): Boolean {
        val selected = selectedResultAA ?: return false
        val owner = bundleAA ?: return false
        if ((selected as? com.basarsoft.yolbil.routing.YolbilNavigationResult)?.isGatewayPreview() != true) return true
        val ticket = detailGate.begin() ?: return false
        isPreparingRoute.value = true
        try {
            val ready = withContext(Dispatchers.IO) { owner.prepareNavigationResult(selected) }
            if (vm.runtime.navigationUsageAA !== this || !detailGate.isCurrent(ticket) || selectedResultAA !== selected || bundleAA !== owner) return false
            if (ready == null || ready.points.isEmpty) return false
            selectedResultAA = ready
            vm.runtime.navigationResult = ready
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

    private var selectedResultAA: NavigationResult? = null
    private var routePreviewDestinationMarkerAA: Marker? = null
    private val aaAddedLayers = mutableListOf<com.basarsoft.yolbil.layers.Layer>()
    private val routeLayerLockAA = Any()
    private val routeCreateInProgressAA = java.util.concurrent.atomic.AtomicBoolean(false)
    private val layerHandlerAA = Handler(Looper.getMainLooper())
    private var lastCamUpdateMs: Long = 0L
    private var lastRot: Float = Float.NaN
    private var lastPos: MapPos? = null
    @Volatile private var keepManualZoomOutAA = false
    private var locationSourceAA: GPSLocationSource? = null
    var snapLocationSourceProxyAA: LocationSourceSnapProxy? = null
    private var simVmRef: java.lang.ref.WeakReference<MapViewModel>? = null
    private var voiceNarrator: AssetsVoiceNarrator? = null
    private var voiceNarratorSoundMode: String? = null
    /** Önbellekteki oynatıcı oluşturulurken bip seçili miydi. */
    private var voiceNarratorBeep = false
    @Volatile private var lastSpokenCommand: NavigationCommand? = null
    @Volatile private var voiceGuidanceEnabled = false
    @Volatile private var arrivalUiClearedAA = false
    @Volatile private var phoneNavigationTransferredAA = false
    @Volatile private var activeNavigationResultAA: NavigationResult? = null

    /** AA'da sürülen rota; Durum Bildir bildirimi bu rotaya oturtulur. */
    fun activeRouteResultAA(): NavigationResult? = activeNavigationResultAA
    @Volatile private var handedOverToPhoneAA = false
    private val audioReplayHandler = Handler(Looper.getMainLooper())

    // ---------------- System TTS (AA) debounce/dedupe ----------------
    @Volatile private var lastSpokenKey: String? = null
    @Volatile private var lastSpokenAtMs: Long = 0L
    private val minSpeakIntervalMs = 900L
    private val forceRepeatAfterMs = 6500L
    private val rePrimeAfterSilentMs = 12000L

    private fun getSoundMode(): String {
        runCatching {
            SharedPreferencesManager.ensure(MyApplication.instance.applicationContext)
        }

        val prefs = runCatching { SharedPreferencesManager.get() }.getOrNull()
            ?: return SoundMode.DEFAULT

        // sound_mode bazen farklı tipte yazılmış olabilir (ClassCastException), o yüzden guard
        val mode: String? = try {
            prefs.getString("sound_mode", "").takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        } ?: try {
            prefs.getString("soundMode", "").takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }

        return SoundMode.normalize(mode)
    }

    private fun isSystemTtsSelected(): Boolean {
        return SoundMode.isSystemTts(getSoundMode())
    }

    private fun buildSpeakKey(command: NavigationCommand): String {
        val firstCommandName = run {
            val cmds = command.commands
            if (cmds != null && cmds.size() > 0) cmds.get(0).name else null
        } ?: ""
        val road = command.nextRoadName ?: ""
        val idx = command.staticManifestCommandIndex
        val distBucket = (command.distanceToCommand / 50.0).toInt() // 50m bucket
        return "$idx|$firstCommandName|$road|$distBucket"
    }

    private fun shouldSpeakNow(command: NavigationCommand): Boolean {
        val now = System.currentTimeMillis()

        // If we've been silent for a long time, drop dedupe state so AA can recover.
        if (lastSpokenAtMs > 0 && now - lastSpokenAtMs > rePrimeAfterSilentMs) {
            lastSpokenKey = null
        }

        if (now - lastSpokenAtMs < minSpeakIntervalMs) return false

        val key = buildSpeakKey(command)

        // Same key: allow repeating after a while (if previous utterance was cut or dropped)
        if (key == lastSpokenKey && (now - lastSpokenAtMs) < forceRepeatAfterMs) return false

        lastSpokenKey = key
        lastSpokenAtMs = now
        return true
    }

    private fun isArrivalCommandAA(command: NavigationCommand): Boolean {
        val first = run {
            val cmds = command.commands
            if (cmds != null && cmds.size() > 0) cmds.get(0).name else null
        }.orEmpty().uppercase()
        return first.contains("REACHED_YOUR_DESTINATION")
    }

    private fun applyAaSpeedLimit(topSpeed: Double?, vehicleType: Int) {
        if (topSpeed == null || topSpeed <= 0.0) return
        val adjusted = getVehicleBasedTopSpeed(topSpeed, vehicleType)
        if (adjusted <= 0) return
        if (AANavigationDataHolder.speedLimitKmh != adjusted) {
            AANavigationDataHolder.speedLimitKmh = adjusted
            runCatching { AAMapControls.requestSingleFrame() }
        }
    }

    private fun clearArrivalUiStateAA(vm: MapViewModel) {
        vm.routeTolls.unbind(bundleAA)
        AANavigationDataHolder.gatewayGuidance = null
        vm.gatewayGuidance.value = null
        if (arrivalUiClearedAA) return
        arrivalUiClearedAA = true

        runCatching { AACarAppService.currentScreen?.dismissBetterRouteOffer(rejectCandidate = false) }

        navigationResultsAA = null
        invalidateRoutePreparation()
        selectedResultAA = null
        routePreviewDestinationMarkerAA = null
        AANavigationDataHolder.routeOptions = emptyList()

        AANavigationDataHolder.currentDistance = ""
        AANavigationDataHolder.totalDistance = ""
        AANavigationDataHolder.arrivalTime = ""
        AANavigationDataHolder.currentCommand = ""
        AANavigationDataHolder.currentCommandIcon = ""

        vm.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
        vm.updateRoutingState(false)
        vm.updateIsRoutingStartedState(false)

        AANavigationDataHolder.clearSpeedHud()

        runCatching { com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.invalidate() }
    }

    fun stopNavigationAA(vm: MapViewModel) {
        vm.routeTolls.unbind(bundleAA)
        AARenderDiagnostics.record("navigation_stop", "nav=${vm.isRoutingStarted.value}")
        runCatching { AACarAppService.currentScreen?.dismissBetterRouteOffer(rejectCandidate = false) }
        vm.runtime.mapViewAA?.setFollowBlueDot(false)
        vm.runtime.aaFollowMyLocation = false
        releaseBundleAA(vm)
        snapLocationSourceProxyAA?.routingPoints = MapPosVector()
        routePreviewDestinationMarkerAA = null
        // AA veri kaynaklarını da temizle (popup/marker)
        runCatching { vm.runtime.balloonPopupDataSourceAA?.clear() }
        runCatching { vm.runtime.vectorDataSourceMarkerAA?.clear() }
        AANavigationDataHolder.routeOptions = emptyList()
        AANavigationDataHolder.routePoints = emptyList()
        AANavigationDataHolder.clearSpeedHud()
    }

    fun acceptBetterRoute(): Boolean {
        val accepted = runCatching { bundleAA?.acceptBetterRoute() ?: false }
            .onFailure { Log.e(TAG, "acceptBetterRoute failed", it) }
            .getOrDefault(false)
        Log.i(TAG, "acceptBetterRoute: accepted=$accepted")
        if (accepted) {
            runCatching { AAMapControls.requestSingleFrame() }
            runCatching { AACarAppService.currentScreen?.invalidate() }
        }
        return accepted
    }

    fun dismissBetterRoute(): Boolean {
        val dismissed = runCatching { bundleAA?.dismissBetterRoute() ?: false }
            .onFailure { Log.e(TAG, "dismissBetterRoute failed", it) }
            .getOrDefault(false)
        Log.i(TAG, "dismissBetterRoute: dismissed=$dismissed")
        runCatching { AAMapControls.requestSingleFrame() }
        return dismissed
    }

    private fun stopNavigationAASilent(vm: MapViewModel) {
        AARenderDiagnostics.record("navigation_stop_silent", "nav=${vm.isRoutingStarted.value}")
        releaseBundleAA(vm)
        snapLocationSourceProxyAA?.routingPoints = MapPosVector()
    }

    data class PhoneHandover(val result: NavigationResult, val end: MapPos, val isOffline: Boolean)

    fun activeNavigationForPhoneHandover(vm: MapViewModel): PhoneHandover? {
        if (!vm.isRoutingStarted.value || bundleAA == null) return null
        val result = activeNavigationResultAA ?: selectedResultAA ?: return null
        val points = result.points
        if (points.isEmpty) return null
        val end = lastRouteEndAA ?: points.get(points.size().toInt() - 1)
        return PhoneHandover(result, end, lastRouteIsOfflineAA)
    }

    fun releaseAfterPhoneHandover(vm: MapViewModel) {
        AARenderDiagnostics.record("navigation_handover_phone", "nav=${vm.isRoutingStarted.value}")
        handedOverToPhoneAA = true
        vm.routeTolls.unbind(bundleAA)
        suppressNavigationStoppedUiAA = true
        try {
            releaseBundleAA(vm)
        } finally {
            suppressNavigationStoppedUiAA = false
        }
        snapLocationSourceProxyAA?.routingPoints = MapPosVector()
        phoneNavigationTransferredAA = false
        AANavigationDataHolder.clearSpeedHud()
        runCatching { NavigationTtsManager.resetQueue(VoiceGuidanceSource.CAR) }
    }

    fun navigationCreateAA(
        start: MapPos,
        end: MapPos,
        vm: MapViewModel,
        settings: MapSettingsViewModel,
        isOffline: Boolean
    ): NavigationResult? {
        if (settings.vehicleType.value == 2) {
            Log.i(TAG, "Pedestrian route is kept on the phone; AA route creation skipped")
            runCatching { AACarAppService.currentScreen?.invalidate() }
            return null
        }
        if (!routeCreateInProgressAA.compareAndSet(false, true)) {
            Log.w(TAG, "AA rota olusturma zaten calisiyor, yeni istek atlandi")
            return null
        }
        return try {
            navigationCreateAAInternal(start, end, vm, settings, isOffline)
        } finally {
            routeCreateInProgressAA.set(false)
        }
    }

    private fun navigationCreateAAInternal(
        start: MapPos,
        end: MapPos,
        vm: MapViewModel,
        settings: MapSettingsViewModel,
        isOffline: Boolean
    ): NavigationResult? {
        suppressNavigationStoppedUiAA = true
        try {
            releaseBundleAA(vm)
        } finally {
            suppressNavigationStoppedUiAA = false
        }
        handedOverToPhoneAA = false

        lastRouteEndAA = end
        lastRouteIsOfflineAA = isOffline
        lastRouteSettingsAA = settings
        initializeSnapLocationProxyAA(vm)
        if (snapLocationSourceProxyAA == null) return null
        locationSourceAA = vm.runtime.gpsLocationSourceAA


        // AA yüzeyi boyutlarını bilmiyorsak güvenli varsayılan kullan

        snapLocationSourceProxyAA!!.setMaxSnapDistanceMeter(15.0)



        bundleAA = buildBundleAA(
            isOffline = isOffline,
            vm = vm,
            settings = settings,
            routeLineWidth = if (vm.isRoutingStarted.value) 35f else 10f
        )
        runCatching {
            val w = if (vm.runtime.mapViewAAWidth.value > 0) vm.runtime.mapViewAAWidth.value else 1080
            val h = if (vm.runtime.mapViewAAHeight.value > 0) vm.runtime.mapViewAAHeight.value else 540
            snapLocationSourceProxyAA!!.setmoveToHeadingDistance(50.0, w, h)
        }



        navigationResultsAA = try {
            if (isOffline) {
                bundleAA?.startOfflineNavigation(start, end)
            } else {
                bundleAA?.startNavigation(start, end)
            }
        } catch (e: Exception) {
            vm.routeTolls.unbind(bundleAA)
            Log.e(TAG, "AA navigation start failed (offline=$isOffline)", e)
            CrashlyticsReporter.reportRouteError(
                throwable = e,
                routeType = aaVehicleTypeToRouteString(settings.vehicleType.value),
                navigationState = if (isOffline) "offline" else "online",
                androidAutoActive = true
            )
            runCatching { vm.runtime.vectorDataSourceMarkerAA?.clear() }
            return null
        }
        selectedResultAA = run {
            val results = navigationResultsAA
            if (results != null && results.size() > 0) results.get(0) else null
        }
        vm.favoriteAlternativeState.value = 0
        val initialResult = selectedResultAA
        if (initialResult == null || initialResult.points.isEmpty) {
            CrashlyticsReporter.reportRouteError(
                throwable = IllegalStateException("AA route result null or empty points"),
                routeType = aaVehicleTypeToRouteString(settings.vehicleType.value),
                navigationState = if (isOffline) "offline" else "online",
                androidAutoActive = true
            )
            runCatching {
                com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen
                    ?.showMessageToast(com.basarsoft.connectedyolbil.R.string.txt_error_route)
            }
            runCatching { vm.runtime.vectorDataSourceMarkerAA?.clear() }
            routePreviewDestinationMarkerAA = null
            return null
        }

        if (vm.isRoutingStarted.value) {
            runCatching { bundleAA?.setActiveNavigationResult(0) }
            updateSelectedRouteStateAA(vm, settings, 0, initialResult)
            runCatching { snapLocationSourceProxyAA?.setRoutingPoints(initialResult.points) }
            snapIntermediateStopsToRouteAA(vm, initialResult.points)
        } else {
            if (!selectRouteByIndexAA(0, vm, settings)) return null
        }

        attachRouteLayersToAA(vm)
        if (vm.isRoutingStarted.value) {
            updateRouteOptionsAA(settings)
        } else {
            runCatching { AAMapControls.fitSelectedRoutePreview(animated = true) }
        }

        return selectedResultAA
    }

    fun hasRoutePreviewAA(vm: MapViewModel? = MapVMProvider.get()): Boolean {
        if (vm?.isRoutingStarted?.value == true) return false
        val results = navigationResultsAA
        val settings = MapVMProvider.getSettings()
        if (
            results != null &&
            results.size() > 0 &&
            selectedResultAA != null &&
            AANavigationDataHolder.routeOptions.isEmpty() &&
            settings != null
        ) {
            updateRouteOptionsAA(settings)
        }
        if (AANavigationDataHolder.routeOptions.isNotEmpty()) return true
        return results != null && results.size() > 0 && selectedResultAA != null
    }

    fun selectRouteByIndexAA(idx: Int, vm: MapViewModel, settings: MapSettingsViewModel): Boolean {
        if (vm.isRoutingStarted.value) return false
        val results = navigationResultsAA ?: return false
        if (idx < 0 || idx >= results.size().toInt()) return false
        val newResult = results.get(idx) ?: return false

        invalidateRoutePreparation()
        selectedResultAA = newResult
        runCatching { bundleAA?.setActiveNavigationResult(idx) }
        updateSelectedRouteStateAA(vm, settings, idx, newResult)
        updateRouteOptionsAA(settings)
        runCatching { AAMapControls.requestSingleFrame() }
        runCatching { com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.invalidate() }
        return true
    }

    private fun updateSelectedRouteStateAA(
        vm: MapViewModel,
        settings: MapSettingsViewModel,
        selectedIndex: Int,
        result: NavigationResult
    ) {
        vm.favoriteAlternativeState.value = selectedIndex
        vm.runtime.navigationResult = result
        runCatching { snapLocationSourceProxyAA?.setRoutingPoints(result.points) }
        snapIntermediateStopsToRouteAA(vm, result.points)
        if (vm.isRoutingStarted.value) {
            clearRoutePreviewDestinationMarkerAA(vm)
        } else {
            updateRoutePreviewDestinationMarkerAA(vm, result)
        }
        ConverterUtils.navigationConverter(result, settings).let { info ->
            info.distance?.let(vm::updateTotalDistance)
            info.time?.let(vm::updateTotalTime)
            info.arrivalTime?.let(vm::updateArrivalTime)
        }
    }

    private fun updateRoutePreviewDestinationMarkerAA(vm: MapViewModel, result: NavigationResult) {
        clearRoutePreviewDestinationMarkerAA(vm)

        val dataSource = vm.runtime.vectorDataSourceMarkerAA ?: return
        val points = result.points
        val pointCount = points.size().toInt()
        if (pointCount <= 0) return

        val destination = points.get(pointCount - 1)
        if (!destination.x.isFinite() || !destination.y.isFinite()) return

        val markerBitmap = createDestinationMarkerBitmap(MyApplication.instance)
        val markerStyle = MarkerStyleBuilder().apply {
            bitmap = BitmapUtils.createBitmapFromAndroidBitmap(markerBitmap)
            size = 35f
            placementPriority = 11
        }.buildStyle()
        routePreviewDestinationMarkerAA = Marker(
            MapPos(destination.x, destination.y),
            markerStyle
        ).also { marker -> dataSource.add(marker) }
        runCatching { AAMapControls.requestSingleFrame() }
    }

    private fun clearRoutePreviewDestinationMarkerAA(vm: MapViewModel) {
        routePreviewDestinationMarkerAA?.let { marker ->
            runCatching { vm.runtime.vectorDataSourceMarkerAA?.remove(marker) }
        }
        routePreviewDestinationMarkerAA = null
    }

    fun ensureRouteOptionsAA(settings: MapSettingsViewModel) {
        if (AANavigationDataHolder.routeOptions.isEmpty()) {
            updateRouteOptionsAA(settings)
        }
    }

    fun getSelectedRoutePointsAA(): MapPosVector? {
        val selected = selectedResultAA ?: return null
        val pts = selected.points
        return if (pts.isEmpty) null else pts
    }

    private fun updateRouteOptionsAA(settings: MapSettingsViewModel) {
        val results = navigationResultsAA ?: run {
            AANavigationDataHolder.routeOptions = emptyList()
            return
        }
        val selectedIndex = MapVMProvider.get()?.favoriteAlternativeState?.value ?: 0
        val count = results.size().toInt()
        val options = mutableListOf<com.basarsoft.connectedyolbil.auto.state.AARouteOption>()
        var visibleOrder = 0
        for (index in 0 until count) {
            val result = results.get(index) ?: continue
            val info = ConverterUtils.navigationConverter(result, settings)
            val title = when (visibleOrder) {
                0 -> MyApplication.instance.getString(R.string.txt_route_ideal)
                1 -> MyApplication.instance.getString(R.string.txt_route_alternative)
                else -> MyApplication.instance.getString(R.string.txt_route_alternative_n, visibleOrder)
            }
            options.add(
                com.basarsoft.connectedyolbil.auto.state.AARouteOption(
                    index = index,
                    timeText = info.time.orEmpty().ifBlank { formatDurationMinutes(kotlin.math.ceil(result.totalTime / 60.0).toInt()) },
                    distanceText = info.distance.orEmpty().ifBlank { formatDistanceMetersAA(result.totalDistance) },
                    titleText = title,
                    isSelected = index == selectedIndex,
                    durationSeconds = result.totalTime.toLong().coerceAtLeast(0L),
                    distanceMeters = result.totalDistance.coerceAtLeast(0.0)
                )
            )
            visibleOrder++
        }
        AANavigationDataHolder.routeOptions = options
    }

    private fun formatDistanceMetersAA(meters: Double): String {
        return if (meters >= 1000.0) {
            String.format("%.1f km", meters / 1000.0)
        } else {
            "${meters.toInt()} m"
        }
    }

    private fun restartNavigationWithoutCompletedStopsAA(vm: MapViewModel) {
        val now = System.currentTimeMillis()
        if (restartInProgressAA) return
        if (now - lastRestartAtMsAA < 3000L) return
        if (vm.completedIntermediateStops.isEmpty()) return

        val end = lastRouteEndAA ?: return
        val settings = lastRouteSettingsAA ?: return
        val start = snapLocationSourceProxyAA?.getShiftedCoordinate()
            ?: vm.runtime.gpsLocationSourceAA?.lastKnownLocation?.let { loc -> MapPos(loc.longitude, loc.latitude) }
            ?: return

        restartInProgressAA = true
        lastRestartAtMsAA = now

        CoroutineScope(Dispatchers.Main).launch {
            try {
                stopNavigationAASilent(vm)
                awaitVectorLayerAA(vm)
                val result = navigationCreateAA(
                    start = start,
                    end = end,
                    vm = vm,
                    settings = settings,
                    isOffline = lastRouteIsOfflineAA
                )
                if (result != null && prepareSelectedRoute(vm)) {
                    bundleAA?.beginNavigation(selectedResultAA)
                }
                // null case: navigationCreateAA already reported the error internally
            } catch (e: Exception) {
                Log.e(TAG, "AA navigation recalculate restart failed", e)
                CrashlyticsReporter.reportRouteError(
                    throwable = e,
                    routeType = aaVehicleTypeToRouteString(settings.vehicleType.value),
                    navigationState = if (lastRouteIsOfflineAA) "offline_recalculate" else "online_recalculate",
                    androidAutoActive = true
                )
            } finally {
                restartInProgressAA = false
            }
        }
    }
    // YolbilNavigationUsage içinde

    private var simJob: Job? = null
    @Volatile private var simulationRunning = false

    private var lastRouteEndAA: MapPos? = null
    private var lastRouteIsOfflineAA: Boolean = false
    private var lastRouteSettingsAA: MapSettingsViewModel? = null
    @Volatile private var restartInProgressAA = false
    @Volatile private var suppressNavigationStoppedUiAA = false
    @Volatile private var lastRestartAtMsAA: Long = 0L

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    fun simulateRoute(mapViewModel: MapViewModel? = null, onStepChanged: (() -> Unit)? = null) {
        if (simulationRunning) {
            Log.w(TAG, "Simülasyon zaten çalışıyor, tekrar başlatılmadı")
            return
        }

        // A preview cleanup may have emptied the holder: the selected route is the source of truth.
        val coords = AANavigationDataHolder.routePoints.ifEmpty { selectedRoutePoints() }
        if (coords.isEmpty()) {
            Log.e(TAG, "Simülasyon başlatılamadı: routePoints boş")
            return
        }

        simulationRunning = true
        if (mapViewModel != null) {
            simVmRef = java.lang.ref.WeakReference(mapViewModel)
        }
        LocationTrackingService.simulationMode = true

        // 🚫 Gerçek GPS’i kapat
        mapViewModel?.runtime?.gpsLocationSourceAA?.stopLocationUpdates()

        simJob = CoroutineScope(Dispatchers.IO).launch {
            Log.i(TAG, "🚗 Simülasyon ${coords.size} noktayla, 30 km/sa hedef hızla başlıyor")

            try {
                // Simülasyonda da heading-distance'i bir kez uygula (AA boyutlarıyla)
                runCatching {
                    val v = MapVMProvider.get() ?: simVmRef?.get()
                    val w = (v?.runtime?.mapViewAAWidth?.value ?: 1080).coerceAtLeast(1)
                    val h = (v?.runtime?.mapViewAAHeight?.value ?: 540).coerceAtLeast(1)
                    snapLocationSourceProxyAA?.setmoveToHeadingDistance(50.0, w, h)
                }
                var i = 0
                var speedKmh = 30.0
                while (i < coords.size) {
                    if (!isActive) break
                    if (BuildConfig.DEBUG) debugSimulationCommand(coords)?.let { command ->
                        command.speedKmh?.let { speedKmh = it }
                        command.index?.let { target ->
                            i = debugFastForward(coords, i, target, mapViewModel)
                        }
                    }

                    val tickStartedAt = android.os.SystemClock.elapsedRealtime()
                    val pos = coords[i]

                    mapViewModel?.runtime?.gpsLocationSourceAA?.sendMockLocation(pos)
                    

                    Log.d(TAG, "Adım $i/${coords.size} → lat=${pos.y}, lon=${pos.x}")

                    withContext(Dispatchers.Main) {
                        onStepChanged?.invoke()
                        runCatching { AAMapControls.requestAnimationFrames() }
                    }

                    // Preserve dense route samples; advance at 30 km/h (8.33 m/s).
                    coords.getOrNull(i + 1)?.let { next ->
                        val distanceMeters = haversineMeters(pos.y, pos.x, next.y, next.x)
                        val intervalMs = (distanceMeters / (speedKmh / 3.6) * 1000.0).toLong()
                        val processingMs = android.os.SystemClock.elapsedRealtime() - tickStartedAt
                        delay((intervalMs - processingMs).coerceAtLeast(1L))
                    }
                    i++
                }
            } finally {
                simulationRunning = false
                LocationTrackingService.simulationMode = false
                AANavigationDataHolder.routePoints = emptyList()
                Log.i(TAG, "🚫 Simülasyon temiz kapandı")
            }
        }
    }

    private class DebugSimulationCommand(val index: Int?, val speedKmh: Double?)

    /** Debug aid: `lon,lat` or `speed,<km/h>` in sim_jump.txt (same file as the phone simulation). */
    private fun debugSimulationCommand(coords: List<MapPos>): DebugSimulationCommand? {
        val file = java.io.File(MyApplication.instance.getExternalFilesDir(null) ?: return null, "sim_jump.txt")
        if (!file.exists()) return null
        val parts = runCatching { file.readText().trim().split(",").map { it.trim() } }.getOrNull()
        file.delete()
        if (parts == null || parts.size != 2) return null
        if (parts[0] == "speed") return DebugSimulationCommand(null, parts[1].toDoubleOrNull())
        val lon = parts[0].toDoubleOrNull() ?: return null
        val lat = parts[1].toDoubleOrNull() ?: return null
        val best = coords.indices.minByOrNull { haversineMeters(lat, lon, coords[it].y, coords[it].x) } ?: return null
        if (haversineMeters(lat, lon, coords[best].y, coords[best].x) > 500.0) return null
        return DebugSimulationCommand(best, null)
    }

    // Fast-forward, then settle the blue dot: it learnt a huge speed from these samples.
    private suspend fun debugFastForward(coords: List<MapPos>, from: Int, target: Int, vm: MapViewModel?): Int {
        val chunk = maxOf(1, coords.size / 800)
        var index = from
        var steps = 0
        while (index != target) {
            index = if (target > index) minOf(target, index + chunk) else maxOf(target, index - chunk)
            vm?.runtime?.gpsLocationSourceAA?.sendMockLocation(coords[index])
            steps++
            delay(10)
        }
        repeat(steps) {
            vm?.runtime?.gpsLocationSourceAA?.sendMockLocation(coords[index])
            delay(10)
        }
        Log.d(TAG, "simulateRoute: debug jump to point $index")
        return index
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    fun stopSimulation() {
        simJob?.cancel()
        simJob = null
        simulationRunning = false
        LocationTrackingService.simulationMode = false
        AANavigationDataHolder.routePoints = emptyList()
        val vm = MapVMProvider.get() ?: simVmRef?.get()
        if (vm != null && vm.runtime.mapViewAA != null) {
            try {
                vm.runtime.gpsLocationSourceAA?.startLocationUpdates()
                    ?: Log.w(TAG, "⚠️ gpsLocationSourceAA null, startLocationUpdates çağrılamadı")
            } catch (se: SecurityException) {
                Log.w(TAG, "⚠️ startLocationUpdates yetki yok: ${se.message}")
            } catch (t: Throwable) {
                Log.w(TAG, "⚠️ startLocationUpdates hata: ${t.message}")
            }
        } else if (vm == null) {
            Log.w(TAG, "⚠️ VM referansı yok (MapVMProvider/simVmRef), GPS başlatılamadı")
        } else {
            Log.i(TAG, "AA yüzeyi yok; AA GPS'i yeniden başlatmayı atladım")
        }

        Log.i(TAG, "🛑 stopSimulation çağrıldı (iptal istendi)")
    }

    fun initializeSnapLocationProxyAA(vm: MapViewModel) {
        if (snapLocationSourceProxyAA == null) {
            val blueDotDataSource = vm.runtime.blueDotDataSourceAA ?: return
            snapLocationSourceProxyAA = LocationSourceSnapProxy(blueDotDataSource).apply {
                init()
                setMaxSnapDistanceMeter(15.0)
                // Bu proxy yalnızca Android Auto haritasına aittir. Serbest modda da
                // marker/3D model ve VEHICLE tile snap davranışını etkin tutar.
                setFreeRoamVehicleModeOverrideEnabled(true)
            }
        }
        vm.runtime.vectorLayerAA?.let {
            snapLocationSourceProxyAA?.setRoadSnapVectorTileLayer(it)
        }
    }

    fun ensureBlueDotUsesSnapProxy(vm: MapViewModel) {
        val proxy = snapLocationSourceProxyAA ?: return
        val mapView = vm.runtime.mapViewAA ?: return
        // Proxy'nin kaynak LocationSource'u ile yeni bir BlueDotDataSource oluşturmak,
        // ekranda ham GPS'i gösterirken snap sonucunu görünmeyen eski BlueDot'a yollar.
        // AA katmanı doğrudan proxy'nin güncellediği BlueDotDataSource'u göstermelidir.
        val proxiedBlueDot = proxy.blueDotDataSource
        applyAndroidAutoLowAccuracyStyle(proxiedBlueDot)

        // Surface/template donuslerinde ayni datasource ve katman zaten bagliysa
        // remove/add yapma. Katmani ve bitmap'i yeniden kurmak arada bos bir kare
        // ureterek BlueDot'un ve overlay'lerin pirpirlamasina neden oluyordu.
        val existingLayer = vm.runtime.blueDotVectorLayerAA
        val existingLayerAttached = existingLayer != null && runCatching {
            val layers = mapView.layers
            var attached = false
            for (i in 0 until layers.count()) {
                val layer = layers.get(i)
                if (layer === existingLayer || layer == existingLayer) {
                    attached = true
                    break
                }
            }
            attached
        }.getOrDefault(false)
        // Proxy bu runtime BlueDotDataSource ile olusturulur; bagli katman varsa
        // SWIG'in ayni native nesne icin yeni Java wrapper dondurmesine bakmadan
        // mevcut katmani korumak guvenlidir.
        if (existingLayerAttached) {
            vm.runtime.blueDotDataSourceAA = proxiedBlueDot
            return
        }

        existingLayer?.let { oldLayer ->
            runCatching { mapView.layers.remove(oldLayer) }
        }
        val newLayer = VectorLayer(proxiedBlueDot)
        mapView.layers.add(newLayer)

        vm.runtime.blueDotDataSourceAA = proxiedBlueDot
        vm.runtime.blueDotVectorLayerAA = newLayer

        MapVMProvider.getActivity()?.let {
            reapplySavedBlueDotIcon(it, vm)
        } ?: applyBlueDotAppearanceHeadless(MyApplication.instance, vm)

        runCatching { AAMapControls.requestSingleFrame() }
    }



    private fun buildBundleAA(
        isOffline: Boolean,
        vm: MapViewModel,
        settings: MapSettingsViewModel,
        routeLineWidth: Float = 15f
    ): YolbilNavigationBundle {
        val incompleteline = MapStylesUtils.NavigationStyles.getCarIncompleteStyle(routeLineWidth)
        val mainRouteStyle = MapStylesUtils.NavigationStyles.getCarCompleteStyle(routeLineWidth)
        val alternativeRouteStyle = MapStylesUtils.NavigationStyles.getAlternativeRouteStyle(
            minOf(routeLineWidth, 10f)
        )

        val routeType = when (settings.vehicleType.value) {
            0 -> RouteType.Car
            1 -> RouteType.Truck
            2 -> RouteType.Pedestrian
            else -> RouteType.Car
        }


        val appContext = MyApplication.instance.applicationContext
        BaseSettings.ensureOfflineDir(appContext)
        val offlinePath = BaseSettings.offlineDataPath(appContext)

        val completedStops = vm.completedIntermediateStops
        val wayPointsList = vm.intermediateStopPositions
            .filter { stopPos ->
                // Boş pozisyonları ve tamamlanan ara durakları filtrele
                (stopPos.x != 0.0 && stopPos.y != 0.0) && !completedStops.contains(stopPos)
            }

        val wayPointsVector = MapPosVector()
        wayPointsList.forEach { wayPointsVector.add(it.toMapPos()) }

        val navigationBuilder = createNavigationBundleBuilderAA(
            routeType = routeType,
            locationSource = snapLocationSourceProxyAA!!.blueDotDataSource.locationSource,
            settings = settings
        )

        return navigationBuilder.apply {
            setLocationSourceSnapProxy(snapLocationSourceProxyAA)
            setLocalizationService(LocalizationManager.service(MyApplication.instance.applicationContext))
            setCompleteRouteLineStyle(mainRouteStyle)
            setIncompleteRouteLineStyle(incompleteline)
            setBackOffsetMeters(0.0)
            if (settings.vehicleType.value != 2) {
                setAlternativeRouteLineStyle(alternativeRouteStyle)
            }

            PedestrianRouteLineStyleFactory.apply(this, routeType)

            setUseFerry(settings.useFerry.value)
            setSeparateWaypoints(false)
            setOfflineEnabled(isOffline)
            setBlueDotDataSourceEnabled(false)
            setTrafficAwareRouteDrawingEnabled(settings.routeTraffic.value)
            setRoutingProfile(routeType.toValhallaProfile())
            setOfflineDataPath(offlinePath)
            applyUnderpassDarkMode(
                baseMapLayer = vm.runtime.vectorLayerAA,
                forAA = true,
                logTag = TAG
            )
             setFuelType(settings.fuelType.value)
            setFuelConsumption(settings.fuelConsumption.value.toDouble())
            setGetPrices(true)
            setManeuverArrowColor(Color(0xFF2AA820.toInt()))
            setManeuverArrowFillColor(Color(0xFFFFFFFF.toInt()))
            setManeuverArrowsEnabled(settings.maneuverArrowsEnabled.value)
            setManeuverPopupBackgroundColor(Color(0xFF0752D9.toInt()))
            setManeuverPopupTextColor(Color(0xFFFFFFFF.toInt()))
            configureAndroidAutoManeuverPopupIcons(this, MyApplication.instance.applicationContext)
            setManeuverPopupsEnabled(settings.maneuverPopupsEnabled.value)
            DriverAlertConfigurer.apply(this, routeType)
            setRouteTimePopupsEnabled(false)
            if (wayPointsVector.size() > 0) {
                setWayPoints(wayPointsVector)
            }
            setCommandListener(object : CommandListener() {
                private var lanesRecalculating = false
                override fun onNavigationStarted(): Boolean {
                    // Bip modunun tekrar önleme kaydı yeni navigasyona ya da yeni rotaya taşınmaz.
                    GuidanceBeep.resetManeuverBeeps(VoiceGuidanceSource.CAR)
                    lanesRecalculating = false
                    AANavigationDataHolder.gatewayGuidance = null
                    vm.gatewayGuidance.value = null
                    vm.updateCurrentSheetState(Enums.SheetType.SHEET_MANIFEST_LIST)
                    arrivalUiClearedAA = false

                    Log.d(TAG, "AA navigation started")
                    // Reset AA TTS debounce state on start
                    lastSpokenKey = null
                    lastSpokenAtMs = 0L

                    if (voiceGuidanceEnabled && isSystemTtsSelected()) {
                        runCatching { AANavAudioFocus.requestForPrompt(MyApplication.instance, abandonAfterMs = 6000L) }
                        NavigationTtsManager.enable(
                            VoiceGuidanceSource.CAR,
                            settings.systemLanguage.value
                        )
                        NavigationTtsManager.resetQueue(VoiceGuidanceSource.CAR)
                    }
                    return super.onNavigationStarted()
                }

                override fun onCommandReady(command: NavigationCommand): Boolean {
                    val category = command.resolveCategory()
                    val voiceMode = runCatching {
                        MapVMProvider.getSettings()?.voiceGuidanceMode?.value ?: VoiceGuidanceMode.ALL
                    }.getOrDefault(VoiceGuidanceMode.ALL)

                    lastSpokenCommand = command
                    val firstCommandName = run {
                        val cmds = command.commands
                        if (cmds != null && cmds.size() > 0) cmds.get(0).name else null
                    }
                    val staticIndex = command.staticManifestCommandIndex
                    val isDestinationCommand = firstCommandName?.contains("DESTINATION", ignoreCase = true) == true
                    when {
                        staticIndex >= 0 -> vm.updateStaticManifestCurrentIndex(staticIndex.toInt())
                        isDestinationCommand -> {
                            val lastIndex = vm.runtime.navigationResult?.instructions?.size()?.toInt()?.minus(1)
                            if (lastIndex != null && lastIndex >= 0) {
                                vm.updateStaticManifestCurrentIndex(lastIndex)
                            }
                        }
                    }
                    setDynamicManifestCommand(
                        command.nextRoadName,
                        command.distanceToCommand,
                        firstCommandName,
                        vm
                    )

                    // Ara durak tamamlama kontrolü
                    checkAndCompleteIntermediateStopsAA(vm, command)

                    if (vm.isRoutingStarted.value && isArrivalCommandAA(command)) {
                        clearArrivalUiStateAA(vm)
                    }

                    if (!VoiceGuidanceMode.shouldPlay(voiceMode, category)) {
                        Log.d(TAG, "AA onCommandReady: filtered category=$category, mode=$voiceMode")
                        // MUST_ONLY → OPTIONAL komutu narrator'a iletme; OFF → SDK side-effect'leri için super
                        return if (voiceMode == VoiceGuidanceMode.MUST_ONLY) true
                        else super.onCommandReady(command)
                    }

                    // System TTS (AA) konuşması: debounce/dedupe ile
                    val useTtsAA = VoiceGuidanceMode.isEnabled(voiceMode) && isSystemTtsSelected()
                    // Bip modunda TTS konuşmaz; manevra anı bipi ses paketi yüklenmeden navigasyon ses kanalında bir kez çalar.
                    if (useTtsAA && GuidanceBeep.isSelected()) {
                        if (GuidanceBeep.isManeuverMoment(command) && GuidanceBeep.claimManeuverBeep(VoiceGuidanceSource.CAR, command)) {
                            GuidanceBeep.playOnCar()
                        }
                        return super.onCommandReady(command)
                    }
                    if (useTtsAA) {
                        // Keep AA host happy: request transient prompt focus on each speak attempt
                        runCatching { AANavAudioFocus.requestForPrompt(MyApplication.instance, abandonAfterMs = 6000L) }

                        // If we were silent too long, re-prime the TTS engine and clear its queue
                        val now = System.currentTimeMillis()
                        if (lastSpokenAtMs > 0 && now - lastSpokenAtMs > rePrimeAfterSilentMs) {
                            runCatching { NavigationTtsManager.enable(VoiceGuidanceSource.CAR, settings.systemLanguage.value) }
                            runCatching { NavigationTtsManager.resetQueue(VoiceGuidanceSource.CAR) }
                            lastSpokenKey = null
                        }

                        if (shouldSpeakNow(command)) {
                            NavigationTtsManager.speak(
                                VoiceGuidanceSource.CAR,
                                command,
                                settings.systemLanguage.value
                            )
                        } else {
                            Log.d(TAG, "AA TTS skipped (debounce/dedupe)")
                        }
                    }

                    return super.onCommandReady(command)
                }

                override fun onNavigationWillRecalculate(): Boolean {
                    lanesRecalculating = true
                    AANavigationDataHolder.gatewayGuidance = null
                    vm.gatewayGuidance.value = null
                    runCatching { AACarAppService.currentScreen?.invalidate() }
                    restartNavigationWithoutCompletedStopsAA(vm)
                    // Bip modunda TTS seçiliyken yeniden rota, Dilan/Çağla'daki SDK bipiyle aynı anda bir kez bip çalar.
                    val recalcVoiceMode = runCatching {
                        MapVMProvider.getSettings()?.voiceGuidanceMode?.value ?: VoiceGuidanceMode.ALL
                    }.getOrDefault(VoiceGuidanceMode.ALL)
                    if (GuidanceBeep.isSelected() && VoiceGuidanceMode.isEnabled(recalcVoiceMode) && isSystemTtsSelected()) {
                        GuidanceBeep.playOnCar()
                    }
                    return super.onNavigationWillRecalculate()
                }

                override fun onNavigationRecalculated(navigationResult: NavigationResult): Boolean {
                    // Bip modunun tekrar önleme kaydı yeni navigasyona ya da yeni rotaya taşınmaz.
                    GuidanceBeep.resetManeuverBeeps(VoiceGuidanceSource.CAR)
                    if (simulationRunning) {
                        lanesRecalculating = false
                        // Simülasyonda recalculation geldiğinde olayı tükettik: rota ve kamera değişmesin
                        return true
                    }
                    lanesRecalculating = false
                    AANavigationDataHolder.gatewayGuidance = null
                    vm.gatewayGuidance.value = null
                    // SDK, recalculate sonucunu kendi SnapProxy'sine uygular. Burada
                    // tekrar set etmek son GPS örneğini ikinci kez işleyip sıçratabilir.

                    // Ara durakları yeni rotaya snap et
                    snapIntermediateStopsToRouteAA(vm, navigationResult.points)
                    
                    vm.runtime.navigationResult = navigationResult
                    activeNavigationResultAA = navigationResult
                    val instructions = navigationResult.instructions
                    val initialIndex = if (instructions != null && instructions.size() > 0) 0 else null
                    vm.updateStaticManifestCurrentIndex(initialIndex)
                    // AA yüzeyi ölçüleri belli olduktan sonra heading-distance'i yeniden uygula
                    runCatching {
                        val w = if (vm.runtime.mapViewAAWidth.value > 0) vm.runtime.mapViewAAWidth.value else 1080
                        val h = if (vm.runtime.mapViewAAHeight.value > 0) vm.runtime.mapViewAAHeight.value else 540
                        snapLocationSourceProxyAA?.setmoveToHeadingDistance(50.0, w, h)
                    }
                    return super.onNavigationRecalculated(navigationResult)
                }

                override fun onNavigationStopped(): Boolean {
                    // Bip modunun tekrar önleme kaydı yeni navigasyona ya da yeni rotaya taşınmaz.
                    GuidanceBeep.resetManeuverBeeps(VoiceGuidanceSource.CAR)
                    if (restartInProgressAA || suppressNavigationStoppedUiAA || handedOverToPhoneAA) {
                        return true
                    }
                    snapLocationSourceProxyAA?.routingPoints?.clear()
                    // AA ve telefon kendi navigation bundle/route layer'larini tutuyor.
                    // AA rotasi hedefte bittiginde telefon bundle'i durdurulmazsa telefon
                    // haritasindaki rota cizgisi ekranda kalmaya devam eder.
                    runCatching { vm.runtime.navigationUsage?.stopNavigation(vm) }
                        .onFailure { Log.w(TAG, "Telefon rota katmanlari temizlenemedi", it) }
                    vm.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                    vm.updateRoutingState(false)
                    vm.updateIsRoutingStartedState(false)
                    AANavigationDataHolder.clear()
                    vm.gatewayGuidance.value = null
                    vm.searchTextOrigin.value = ""
                    runCatching { NavigationTtsManager.resetQueue(VoiceGuidanceSource.CAR) }
                    lastSpokenKey = null
                    lastSpokenAtMs = 0L
                    runCatching {
                        AACarAppService.currentScreen?.dismissBetterRouteOffer(rejectCandidate = false)
                    }
                    runCatching { AACarAppService.currentScreen?.invalidate() }
                    return super.onNavigationStopped()
                }

                override fun onLocationChanged(command: NavigationCommand?): Boolean {
                    AAMapControls.ensureHostNightTheme()
                    return try {
                        if (command != null && (vm.isRoutingStarted.value || AANavigationDataHolder.speedHudActive)) {
                        DriverAlertDiagnostics.logSnapshot(command, DriverAlertConfigurer.Target.ANDROID_AUTO)
                        val guidance = if (lanesRecalculating) null else GatewayGuidance.fromCommand(command)
                        AANavigationDataHolder.gatewayGuidance = guidance
                        vm.gatewayGuidance.value = guidance
                        lastSpokenCommand = command
                        applyAaSpeedLimit(command.speedLimit, settings.vehicleType.value)
                        val remainingInfo = resolveRemainingRouteInfo(
                            bundle = bundleAA,
                            command = command,
                            preferRouteProgress = settings.routeProgressRemainingInfoEnabled.value
                        )
                        if (remainingInfo != null) {
                            Log.d(TAG, "remainingInfo ui source=${remainingInfo.source} distance=${remainingInfo.distanceMeters} duration=${remainingInfo.durationSeconds} alerts=${command.getAlerts().size()}")
                            setDynamicManifestText(
                                command.nextRoadName,
                                command.distanceToCommand,
                                command.speedLimit,
                                command.nextCommands,
                                remainingInfo.distanceMeters,
                                remainingInfo.durationSeconds,
                                vm,
                                settings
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
                                vm
                            )
                        }
                        } else {
                            AANavigationDataHolder.gatewayGuidance = null
                            vm.gatewayGuidance.value = null
                        }
                        super.onLocationChanged(command)
                    } catch (t: Throwable) {
                        Log.e(TAG, "AA navigation progress update failed", t)
                        CrashlyticsReporter.reportRouteError(
                            throwable = t,
                            routeType = aaVehicleTypeToRouteString(settings.vehicleType.value),
                            navigationState = "progress",
                            androidAutoActive = true
                        )
                        false
                    }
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

                    val candidate = navigationResult
                    CoroutineScope(Dispatchers.Main).launch {
                        if (!vm.isRoutingStarted.value || candidate == null) {
                            dismissBetterRoute()
                            return@launch
                        }

                        val info = ConverterUtils.navigationConverter(candidate, settings)
                        val distanceText = info.distance.orEmpty()
                            .ifBlank { formatDistanceMetersAA(candidate.totalDistance) }
                        val durationText = info.time.orEmpty()
                            .ifBlank { formatDurationMinutes(kotlin.math.ceil(candidate.totalTime / 60.0).toInt().coerceAtLeast(1)) }

                        runCatching { AAMapControls.requestSingleFrame() }
                        val shown = AACarAppService.currentScreen?.showBetterRouteOffer(
                            savingsSeconds = savingsSeconds,
                            distanceText = distanceText,
                            durationText = durationText
                        ) == true
                        if (!shown) dismissBetterRoute()
                    }
                    return true
                }
            })
            // Mod ve enabled durumu tek snapshotan okunur — aralarında mod değişirse tutarsız durum oluşmasın.
            val resolvedMode = VoiceGuidanceMode.normalize(settings.voiceGuidanceMode.value)
            voiceGuidanceEnabled = VoiceGuidanceMode.isEnabled(resolvedMode)
            if (voiceGuidanceEnabled && !isSystemTtsSelected()) {
                ensureNarrator()?.let { setNarrator(it) }
            } else {
                setNarrator(null)
            }
        }.build().also { bundle ->
            bundle.setRouteTimePopupRenderer(vm.runtime.mapViewAA?.mapRenderer)
            vm.routeTolls.bind(bundle)
            // Trafik olayı uyarıları AA'da Alert ("Hâlâ var mı?") olarak gösterilir.
            AATrafficEventAlerts.bind(bundle)
            DriverAlertConfigurer.apply(bundle, routeType, DriverAlertConfigurer.Target.ANDROID_AUTO)
            com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementController.attach(bundle, forCar = true)
        }
    }

    private fun createNavigationBundleBuilderAA(
        routeType: RouteType,
        locationSource: com.basarsoft.yolbil.location.LocationSource,
        settings: MapSettingsViewModel
    ): YolbilNavigationBundleBuilder {
        val alternativesEnabled =
            settings.alternativeRoute.value && routeType != RouteType.Pedestrian
        val maxAlternatives = if (alternativesEnabled) 2 else 0
        return GatewayNavigationBundleBuilder(
            BaseSettings.NAVIGATION_ROUTE_BASE_URL,
            locationSource,
            routeType,
            alternativesEnabled
        ).apply {
            // servicesopt V2: apiKey + uç yolları; YN gateway: token yöneticisi.
            com.basarsoft.connectedyolbil.screens.map.navigation.ServicesOptV2Routing.configureAuthorization(this)
            // Gişe eşleme ve rota üstü trafik olayları token isteyen gateway servisleridir.
            val gatewayFeatures = BaseSettings.GATEWAY_TOKEN_FEATURES_ENABLED && routeType != RouteType.Pedestrian
            setTollMatchingEnabled(gatewayFeatures)
            // Trafik olayları telefondaki gibi: hangi olayın ne zaman uyarılacağına SDK karar verir.
            setTrafficEventsEnabled(gatewayFeatures)
            setTrafficEventsRefreshIntervalSeconds(TrafficEventsController.REFRESH_INTERVAL_SECONDS)
            com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementController.configure(this, routeType, settings)
            setTollVehicleClass(if (settings.vehicleType.value == 1) 3 else 1)
            setTollPriceEstimated(settings.vehicleType.value == 1)
            setRouteProfile(routeType.toGatewayProfileAA())
            if (gatewayManifestProfile.isNotBlank()) {
                setManifestProfile(gatewayManifestProfile)
            }
            setMode(gatewayNavigationMode)
            setTolls(if (settings.avoidTollRoad.value) "deny" else "use")
            setHighways(if (settings.avoidHighway.value) "deny" else "use")
            setPrivateRoads(if (settings.avoidPrivateRoad.value) "avoid" else "use")
            setAvoidFerries(!settings.useFerry.value)
            setAvoidJuly15MartyrsBridge(settings.avoidJuly15MartyrsBridge.value)
            setAvoidFatihSultanMehmetBridge(settings.avoidFatihSultanMehmetBridge.value)
            setAvoidYavuzSultanSelimBridge(settings.avoidYavuzSultanSelimBridge.value)
            setAvoidOsmangaziBridge(settings.avoidOsmangaziBridge.value)
            setAvoidEurasiaTunnel(settings.avoidEurasiaTunnel.value)
            setAllowUturns(gatewayAllowUturns)
            setSnapAvoidance(gatewaySnapAvoidance)
            setGetSegments(gatewayGetSegments)
            setMaxAlternatives(maxAlternatives)
            setVehicleRecalculateDeviationThresholdMeters(recalculateDeviationThresholdMeters)
            setPedestrianRecalculateDeviationThresholdMeters(recalculateDeviationThresholdMeters)
            setMaximumAcceptedHorizontalAccuracyMeters(
                recalculateDeviationThresholdMeters + 10.0
            )
            setRouteProgressEnabled(settings.routeProgressRemainingInfoEnabled.value)
            setRouteProgressIntervalSeconds(10)
            setBetterRouteCheckEnabled(true)
            setBetterRouteCheckIntervalSeconds(betterRouteCheckIntervalSeconds)
            setAutoApplyBetterRoute(false)
        }
    }

    private fun RouteType.toGatewayProfileAA(): String = when (this) {
        RouteType.Car -> "car"
        RouteType.Truck -> "truck"
        RouteType.Pedestrian -> "pedestrian"
        else -> "car"
    }

    fun applyVoiceGuidance(enabled: Boolean) {
        try {
            voiceGuidanceEnabled = enabled
            if (enabled) {
                // Ses açılınca debounce sıfırlansın — aksi hâlde kapatıp açınca aynı komut 6.5s boyunca engellenir
                lastSpokenKey = null
                lastSpokenAtMs = 0L
                if (!isSystemTtsSelected()) {
                    // App voice: narrator'ı bağla, TTS'i kapat
                    NavigationTtsManager.disable(VoiceGuidanceSource.CAR)
                    ensureNarrator()?.let { narrator ->
                        bundleAA?.navigation?.setNarrator(narrator)
                    }
                } else {
                    // System TTS: narrator'ı temizle, TTS motorunu hazırla
                    discardVoiceNarrator()
                    val lang = runCatching {
                        MapVMProvider.getSettings()?.systemLanguage?.value
                    }.getOrNull() ?: "tr"
                    NavigationTtsManager.enable(VoiceGuidanceSource.CAR, lang)
                }
            } else {
                // Ses kapatıldı: narrator'ı temizle + devam eden TTS konuşmasını durdur
                discardVoiceNarrator()
                NavigationTtsManager.resetQueue(VoiceGuidanceSource.CAR)
                NavigationTtsManager.disable(VoiceGuidanceSource.CAR)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Voice guidance toggle not applied at runtime: ${t.message}")
        }
    }

    fun handleForegroundState(isForeground: Boolean) {
        if (!isForeground) {
            discardVoiceNarrator()
            // TTS + bip modunda çalan araç bipi de oynatıcı atılır gibi hemen durdurulur.
            GuidanceBeep.stopOnCar()
            return
        }
        if (voiceGuidanceEnabled) {
            if (!isSystemTtsSelected()) {
                val narrator = ensureNarrator() ?: return
                runCatching { bundleAA?.navigation?.setNarrator(narrator) }
            } else {
                discardVoiceNarrator()
            }
        }
    }

    fun ensureActiveRouteLayersAttached(vm: MapViewModel) {
        if (!vm.isRoutingStarted.value ||
            vm.runtime.mapViewAA == null ||
            bundleAA == null
        ) return
        if (areRouteLayersAttachedToAA(vm)) return
        AARenderDiagnostics.record("route_layers_reattach", "nav=${vm.isRoutingStarted.value}")
        attachRouteLayersToAA(vm)
    }

    /** Post read-only inspection separately so the regular screen updater never waits for it. */
    fun scheduleRouteHealthCheck(vm: MapViewModel) {
        if (!BuildConfig.CRASHLYTICS_ENABLED || !routeHealthPending.compareAndSet(false, true)) return
        if (!layerHandlerAA.post {
            try {
                val now = SystemClock.elapsedRealtime()
                if (vm.runtime.navigationUsageAA !== this || !vm.isRoutingStarted.value ||
                    !vm.runtime.aaSurfaceReady || MapVMProvider.isPhoneForeground() || isPreparingRoute.value) {
                    routeHealth.reset(now)
                    return@post
                }
                val revision = AARenderDiagnostics.renderTopologyRevision
                val bundle = bundleAA
                if (revision != routeHealthRevision || bundle !== routeHealthBundle) {
                    routeHealthRevision = revision
                    routeHealthBundle = bundle
                    routeHealth.reset(now)
                    routeHealthLastCheck = now
                    routeHealthLastFrames = AARenderDiagnostics.frameCount
                    return@post
                }
                if (now - routeHealthLastCheck < 10_000) return@post
                routeHealthLastCheck = now
                val frames = AARenderDiagnostics.frameCount
                val frameDelta = frames - routeHealthLastFrames
                routeHealthLastFrames = frames
                val observation = runCatching { readRouteHealth(vm) }.getOrNull()
                if (routeHealth.observe(now, observation?.first)) {
                    AARenderDiagnostics.record("route_render_abnormal",
                        "state=${observation?.first} ${observation?.second} frames=$frameDelta " +
                            "topologyRevision=$revision", report = true)
                }
            } catch (_: Exception) {
                // An unreadable snapshot is not evidence of a missing route.
                routeHealth.reset(SystemClock.elapsedRealtime())
            } finally {
                routeHealthPending.set(false)
            }
        }) routeHealthPending.set(false)
    }

    /** Main thread only, matching map teardown. Never modifies layers or route geometry. */
    private fun readRouteHealth(vm: MapViewModel): Pair<String, String>? {
        val map = vm.runtime.mapViewAA ?: return null
        val bundle = bundleAA ?: return "bundle_missing" to ""
        val navigationLayer = bundle.navigationLayer ?: return null
        val layers = map.layers
        var attached = false
        for (i in 0 until layers.count()) {
            if (layers.get(i) == navigationLayer) attached = true
        }
        val source = bundle.navigationRouteDrawerDataSource ?: return null
        val elements = source.all ?: return null
        var geometryCount = 0
        val elementCount = elements.size()
        try {
            // Avoid unbounded work on the UI thread for unexpectedly large data sources.
            if (elementCount > 256) return null
            for (i in 0 until elementCount) {
                val line = elements.get(i.toInt()) as? com.basarsoft.yolbil.vectorelements.Line ?: continue
                val geometry = line.geometry ?: return null
                val bounds = geometry.bounds ?: return null
                try {
                    val min = bounds.min
                    try {
                        val max = bounds.max
                        try {
                            if (min.x <= max.x && min.y <= max.y) geometryCount++
                        } finally { max.delete() }
                    } finally { min.delete() }
                } finally { bounds.delete() }
            }
        } finally { elements.delete() }
        val state = when {
            !attached -> "layer_detached"
            elementCount == 0L -> "data_source_empty"
            geometryCount == 0 -> "route_geometry_empty"
            else -> "healthy"
        }
        return state to "elements=$elementCount linesWithGeometry=$geometryCount layerAttached=$attached"
    }

    private fun ensureNarrator(): AssetsVoiceNarrator? {
        val soundMode = getSoundMode()
        val beep = GuidanceBeep.isSelected()
        // EMA seçiliyken oynatıcı türü bip seçimine de bağlı olduğu için önbellek bu seçim değişince yenilenir.
        if (voiceNarratorSoundMode == soundMode && voiceNarratorBeep == beep) {
            voiceNarrator?.let {
                // Önbellekteki oynatıcıya da güncel yönlendirme türü (sesli / bip) uygulanır.
                GuidanceBeep.configure(it)
                return it
            }
        }
        discardVoiceNarrator()
        return runCatching {
            createAndroidAutoNavigationVoiceNarrator(
                MyApplication.instance.applicationContext,
                soundMode
            ).also { created ->
                voiceNarrator = created
                voiceNarratorSoundMode = soundMode
                voiceNarratorBeep = beep
            }
        }.onFailure {
            Log.w(TAG, "Android Auto narrator could not be initialized: ${it.message}")
        }.getOrNull()
    }

    private fun discardVoiceNarrator() {
        runCatching { bundleAA?.navigation?.setNarrator(null) }
        (voiceNarrator as? ReliableAndroidAutoVoiceNarrator)?.shutdown()
        voiceNarrator?.let { narrator ->
            runCatching { narrator.setOutputActive(false) }
        }
        voiceNarrator = null
        voiceNarratorSoundMode = null
    }

    fun handleAudioFocusLoss(fullLoss: Boolean) {
        if (!voiceGuidanceEnabled) return
        discardVoiceNarrator()
        runCatching { NavigationTtsManager.resetQueue(VoiceGuidanceSource.CAR) }
        runCatching { NavigationTtsManager.disable(VoiceGuidanceSource.CAR) }
    }

    fun handleAudioFocusLossTransient(canDuck: Boolean) {
        if (!voiceGuidanceEnabled) return
        // Duck modunda narrator atılır; sistem TTS kuyruğu sıfırlanır ama engine açık kalır
        if (!canDuck) discardVoiceNarrator()
        runCatching { NavigationTtsManager.resetQueue(VoiceGuidanceSource.CAR) }
    }

    fun handleAudioFocusGain(shouldResume: Boolean) {
        if (!voiceGuidanceEnabled) return
        if (!isSystemTtsSelected()) {
            val narrator = ensureNarrator() ?: return
            runCatching { bundleAA?.navigation?.setNarrator(narrator) }
        } else if (shouldResume) {
            // Odak geri geldi, sistem TTS'i yeniden etkinleştir
            val lang = runCatching {
                MapVMProvider.getSettings()?.systemLanguage?.value
            }.getOrNull() ?: "tr"
            runCatching { NavigationTtsManager.enable(VoiceGuidanceSource.CAR, lang) }
        }
    }
    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])

    suspend fun startExistingNavigationAA(
        result: NavigationResult,
        vm: MapViewModel,
        settings: MapSettingsViewModel,
        isOffline: Boolean
    ): Boolean {
        phoneNavigationTransferredAA = false
        if (settings.vehicleType.value == 2 || result.points.isEmpty) return false

        phoneNavigationTransferredAA = true
        lastRouteIsOfflineAA = isOffline
        lastRouteSettingsAA = settings
        selectedResultAA = result
        navigationResultsAA = null
        initializeSnapLocationProxyAA(vm)
        if (snapLocationSourceProxyAA == null) return false

        // prepareSelectedRoute mevcut bir bundle bekliyor. Burada herhangi bir rota
        // istegi atmadan sadece AA renderer/navigation nesnelerini hazirliyoruz.
        bundleAA = buildBundleAA(
            isOffline = isOffline,
            vm = vm,
            settings = settings,
            routeLineWidth = 22f
        )
        val started = startNavigationAA(vm, settings)
        if (!started) phoneNavigationTransferredAA = false
        return started
    }

    suspend fun startNavigationAA(vm: MapViewModel, settings: MapSettingsViewModel): Boolean {
        if (settings.vehicleType.value == 2) {
            Log.i(TAG, "Pedestrian navigation is not started on Android Auto")
            runCatching { AACarAppService.currentScreen?.invalidate() }
            return false
        }
        if (!prepareSelectedRoute(vm)) return false
        keepManualZoomOutAA = false
        clearRoutePreviewDestinationMarkerAA(vm)
        vm.runtime.balloonPopupDataSourceAA?.clear()
        val sel = selectedResultAA ?: return false

        // Rota onizlemesi daha ince (8f) kalir. Navigasyon baslarken ayni sonucu yeniden
        // istemeden, yalnizca bundle'i aktif navigasyon kalinligi (18f) ile yenileriz.
        val previewBundle = bundleAA
        detachRouteLayersFromAA(vm)
        suppressNavigationStoppedUiAA = true
        try {
            runCatching { previewBundle?.stopNavigation() }
        } finally {
            suppressNavigationStoppedUiAA = false
        }
        awaitVectorLayerAA(vm)
        bundleAA = buildBundleAA(
            isOffline = lastRouteIsOfflineAA,
            vm = vm,
            settings = settings,
            routeLineWidth = 22f
        )
        attachRouteLayersToAA(vm)
        runCatching { snapLocationSourceProxyAA?.setRoutingPoints(sel.points) }

        vm.runtime.navigationResult = sel
        activeNavigationResultAA = sel
        handedOverToPhoneAA = false
        vm.runtime.navigationUsage?.let { phoneUsage ->
            if (!phoneUsage.isNavigatingWith(sel)) phoneUsage.stopForAndroidAutoNavigation(vm)
        }
        val instructions = sel.instructions
        vm.updateStaticManifestCurrentIndex(
            if (instructions != null && instructions.size() > 0) 0 else null
        )

        ensureBlueDotUsesSnapProxy(vm)

        resetRouteProgressRemainingInfoState()
        bundleAA?.beginNavigation(sel)
        vm.updateIsRoutingStartedState(true)
        vm.updateRoutingState(true)
        if (settings.routeProgressRemainingInfoEnabled.value) {
            Log.d(TAG, "remainingInfo start source=WAIT_ROUTE_PROGRESS enabled=true")
            updateRemainingRouteInfo(
                sel.totalDistance,
                sel.totalTime,
                vm
            )
        } else {
            Log.d(TAG, "remainingInfo start source=SDK_COMMAND enabled=false")
        }
        vm.runtime.mapViewAA?.apply {
            vm.runtime.aaFollowMyLocation = true
            // Başlangıçta yönü rotaya çevir (aaFollowMyLocation bağımsız)
            runCatching { setMapRotation(snapLocationSourceProxyAA?.lastLocation?.direction?.toFloat() ?: 0f, 0.6f) }
            if (vm.runtime.aaFollowMyLocation) {
                setFollowBlueDot(true)
                applyNavigationCamera(vm)
            }
        }

        vm.runtime.mapViewAA!!.mapEventListener = object : MapEventListener() {
            override fun onMapInteraction(mapInteractionInfo: MapInteractionInfo?) {
                if(mapInteractionInfo!!.isPanAction || mapInteractionInfo!!.isZoomAction){
                    vm.runtime.mapViewAA?.isDeviceOrientationFocused = false
                    vm.runtime.aaFollowMyLocation = false
                }
                super.onMapInteraction(mapInteractionInfo)
            }
        }

        // AA Navigation ekranı: telefondaki manifest verileriyle birebir doldur (hemen)
        runCatching {
            com.basarsoft.connectedyolbil.auto.state.AANavigationDataHolder.apply {
                startLocationName = vm.searchTextOrigin.value
                endLocationName = vm.searchTextDestination.value
                currentDistance = vm.dynamicManifestDistance.value
                totalDistance = vm.totalDistance.value
                arrivalTime = vm.arrivalTime.value
                currentCommand = vm.dynamicManifestText.value
                currentCommandIcon = vm.dynamicManifestCommand.value
                vehicleType = MyApplication.instance.getString(R.string.txt_vehicle)
            }
            com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.invalidate()
        }
        // Rota başladıysa AA POI cluster zoom'u daralt
        runCatching { vm.runtime.poiVectorLayerMarkerAA?.maximumClusterZoom = 12f }

        AANavigationDataHolder.markSpeedHudActive()
        if (vm.isRoutingStarted.value) {
            runCatching {
                com.basarsoft.connectedyolbil.auto.sync.AAScreenUpdater.ensureRunning(vm, vehicleTypeText = MyApplication.instance.getString(R.string.txt_vehicle))
            }
        }
        runCatching { AAMapControls.restoreSpeedHud() }

        // Hedef marker ve balon (AA veri kaynaklarına)
        runCatching {
            val end = vm.endAdressType
            if (end != null) {
                // Varış için ayrıca POI ikonlu bir marker eklemiyoruz; pop-up yeterli
                val popupPos = com.basarsoft.yolbil.core.MapPos(end.x, end.y + 0.00008)
                val currentZoom = vm.runtime.mapViewAA?.zoom ?: 18f
                val popup = BalloonPopup(
                    popupPos,
                    MapStylesUtils.NavigationStyles.getBalloonPopupLocationEndStyle(currentZoom),
                    "",
                    vm.searchTextDestination.value
                ).apply {
                    setMetaDataElement("type", com.basarsoft.yolbil.core.Variant("ballonpopupAA"))
                    setMetaDataElement("lon", com.basarsoft.yolbil.core.Variant(end.x.toString()))
                    setMetaDataElement("lat", com.basarsoft.yolbil.core.Variant(end.y.toString()))
                }
                vm.runtime.balloonPopupDataSourceAA?.add(popup)
            }
        }

        // AA kamera takibi
        if (!simulationRunning) {
            vm.runtime.gpsLocationSourceAA?.startLocationUpdates()
        }
        vm.runtime.gpsLocationSourceAA?.addListener(object : LocationListener() {
            override fun onLocationChange(location: Location) {
                // Önceki navigasyondan kalan listener preview kamerasını değiştirmesin.
                if (!vm.isRoutingStarted.value &&
                    (AANavigationDataHolder.routeOptions.isNotEmpty() || hasRoutePreviewAA(vm))
                ) {
                    vm.runtime.aaFollowMyLocation = false
                    runCatching { vm.runtime.mapViewAA?.setFollowBlueDot(false) }
                    return
                }

                val now = System.currentTimeMillis()
                if (now - lastCamUpdateMs < 200) return
                lastCamUpdateMs = now

                val pos = snapLocationSourceProxyAA?.shiftedCoordinate ?: return
                val rot = snapLocationSourceProxyAA?.lastLocation?.direction?.toFloat() ?: return

                AAMapControls.requestAnimationFrames()

                val prev = lastPos
                val moveSmall = if (prev == null) false else (kotlin.math.abs(prev.x - pos.x) + kotlin.math.abs(prev.y - pos.y) < 1e-5)
                val rotSmall = if (lastRot.isNaN()) false else (kotlin.math.abs(lastRot - rot) < 2f)
                if (moveSmall && rotSmall) return

                lastPos = pos
                lastRot = rot
                val shouldRotate = vm.runtime.mapViewAA?.isDeviceOrientationFocused == true || vm.runtime.aaFollowMyLocation
                if (shouldRotate) {
                    // Navigasyon bitse bile takip modunda yönü güncel tut
                    runCatching { vm.runtime.mapViewAA?.setMapRotation(rot, 0.6f) }
                }
                // Takip açıksa odakla (konumu takip et)
                if (vm.runtime.aaFollowMyLocation) {
                    applyNavigationCamera(vm)
                }
            }
        })

        // VM metriklerini güncelle (ETA/mesafe)
        ConverterUtils.navigationConverter(sel, settings).let { info ->
            if (!settings.routeProgressRemainingInfoEnabled.value) {
                info.distance?.let { vm.updateTotalDistance(it) }
                info.time?.let { vm.updateTotalTime(it) }
                info.arrivalTime?.let { vm.updateArrivalTime(it) }
            }
            val sdkFuelUsed = sel.getFuelUsed()
            if (sdkFuelUsed > 0.0) {
                vm.totalFuelConsumption.value = String.format("%.1f L", sdkFuelUsed)
                vm.fuelTypeStr.value = when(settings.fuelType.value) { 0 -> "Dizel"; 1 -> "Benzin"; 2 -> "LPG"; else -> "" }
            } else {
                vm.totalFuelConsumption.value = ""
                vm.fuelTypeStr.value = ""
            }
        }

        if (selectedResultAA != null) {
            val coords = selectedRoutePoints()
            Log.i("YolbilNavigationUsage", "Route loaded: ${coords.size} nokta (uniform resampled)")

            AANavigationDataHolder.routePoints = coords
        }

        return true
    }

    private fun selectedRoutePoints(): List<MapPos> {
        val pts = selectedResultAA?.points ?: return emptyList()
        val raw = ArrayList<MapPos>(pts.size().toInt())
        for (i in 0 until pts.size()) {
            val p = pts.get(i.toInt())
            raw.add(MapPos(p.x, p.y)) // x=lon, y=lat
        }
        return resamplePolylineWgs84(raw, spacingMeters = 10.0) // 3–7 m genelde çok akıcıdır
    }

    /** Shared by route start, location updates and the recenter action. */
    fun applyNavigationCamera(vm: MapViewModel) {
        if (!vm.isRoutingStarted.value) return
        val map = vm.runtime.mapViewAA ?: return
        val distance = vm.dynamicManifestDistance.value.toFloatOrNull()
            ?.takeIf { it.isFinite() && it >= 0f } ?: 1000f
        val progress = ((distance - 100f) / 1900f).coerceIn(0f, 1f)
        // Keep the existing AA distance preference, with smaller zoom steps.
        val profile = AppSession.getSharedPreferencesManager()
            ?.getString("zoom_profile", "far") ?: "far"
        val profileOffset = when (profile) {
            "very_far" -> -0.25f
            "far" -> 0f
            else -> 0.25f
        }
        if (!keepManualZoomOutAA) {
            map.setZoom(17.85f - 0.5f * progress + profileOffset, 0.6f)
        }
        map.setTilt(52.5f, 0.6f)
    }

    fun keepManualZoomOut() {
        keepManualZoomOutAA = true
    }

    fun restoreAutomaticNavigationZoom() {
        keepManualZoomOutAA = false
    }

    private fun runOnMainSyncAA(timeoutMs: Long = 5000L, block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val latch = java.util.concurrent.CountDownLatch(1)
        layerHandlerAA.post {
            try {
                block()
            } catch (t: Throwable) {
                Log.w(TAG, "AA katman islemi basarisiz: ${t.message}", t)
            } finally {
                latch.countDown()
            }
        }
        val completed = runCatching {
            latch.await(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        }.getOrDefault(false)
        if (!completed) {
            Log.w(TAG, "AA katman islemi ana thread'de zamaninda tamamlanmadi")
        }
    }

    private fun isLayerAttachedToAA(
        aaBase: com.basarsoft.yolbil.ui.AndroidAutoMapView,
        layer: com.basarsoft.yolbil.layers.Layer
    ): Boolean = runCatching {
        val layers = aaBase.layers
        for (i in 0 until layers.count()) {
            val existing = layers.get(i) ?: continue
            if (existing === layer || existing == layer) return@runCatching true
        }
        false
    }.getOrDefault(false)

    private fun areRouteLayersAttachedToAA(vm: MapViewModel): Boolean {
        val aaBase = vm.runtime.mapViewAA ?: return false
        val navLayers = bundleAA?.layers ?: return false
        if (navLayers.size() == 0L) return false

        for (i in 0 until navLayers.size()) {
            val layer = runCatching { navLayers.get(i.toInt()) }.getOrNull() ?: return false
            if (!isLayerAttachedToAA(aaBase, layer)) return false
        }
        return true
    }

    fun attachRouteLayersToAA(vm: MapViewModel) {
        runOnMainSyncAA {
            synchronized(routeLayerLockAA) {
                AARenderDiagnostics.record("route_layers_attach_begin", "bundle=${bundleAA != null}")
                attachRouteLayersToAALocked(vm)
                AARenderDiagnostics.record("route_layers_attach_end", "tracked=${aaAddedLayers.size}")
            }
        }
    }

    private fun attachRouteLayersToAALocked(vm: MapViewModel) {
        val aaBase = vm.runtime.mapViewAA ?: run {
            aaAddedLayers.clear()
            return
        }
        removeTrackedRouteLayersLocked(aaBase)

        val navLayers = bundleAA?.layers ?: return
        for (i in 0 until navLayers.size()) {
            val layer = runCatching { navLayers.get(i.toInt()) }.getOrNull() ?: continue
            if (aaAddedLayers.any { it === layer || it == layer }) continue
            if (isLayerAttachedToAA(aaBase, layer)) {
                aaAddedLayers.add(layer)
                continue
            }
            val added = runCatching { aaBase.layers.add(layer) }
                .onFailure { Log.w(TAG, "AA rota katmani eklenemedi: ${it.message}", it) }
                .isSuccess
            if (added) aaAddedLayers.add(layer)
        }

        // Kalıcı ev/iş markerları rota çizgisinin altında kalmasın.
        bringSavedPlaceLayerToFront(vm, forAA = true)

        // Blue dot ve POI katmanlarını en üste getir (görünürlük için)
        runCatching {
            vm.runtime.vectorLayerMarkerAA?.let { layer ->
                aaBase.layers.remove(layer)
                aaBase.layers.add(layer)
            }
            vm.runtime.blueDotVectorLayerAA?.let { layer ->
                aaBase.layers.remove(layer)
                aaBase.layers.add(layer)
            }
            vm.runtime.poiVectorLayerMarkerAA?.let { layer ->
                aaBase.layers.remove(layer)
                aaBase.layers.add(layer)
            }
            vm.runtime.poiBalloonPopupVectorLayerAA?.let { layer ->
                aaBase.layers.remove(layer)
                aaBase.layers.add(layer)
            }
        }

        placeTrafficLayerAboveBase(vm, forAA = true)
    }

    fun detachRouteLayersFromAA(vm: MapViewModel) {
        AARenderDiagnostics.record("route_layers_detach", "nav=${vm.isRoutingStarted.value}")
        runOnMainSyncAA {
            synchronized(routeLayerLockAA) {
                removeTrackedRouteLayersLocked(vm.runtime.mapViewAA)
            }
        }
    }
    private fun removeTrackedRouteLayersLocked(aaBase: com.basarsoft.yolbil.ui.AndroidAutoMapView?) {
        aaAddedLayers.forEach { layer ->
            runCatching { aaBase?.layers?.remove(layer) }
        }
        aaAddedLayers.clear()
    }

    private fun releaseBundleAA(vm: MapViewModel, stopNavigation: Boolean = true) {
        AARenderDiagnostics.record("route_bundle_release", "stop=$stopNavigation")
        AANavigationDataHolder.gatewayGuidance = null
        vm.gatewayGuidance.value = null
        invalidateRoutePreparation()
        runOnMainSyncAA {
            synchronized(routeLayerLockAA) {
                val previousBundle = bundleAA
                removeTrackedRouteLayersLocked(vm.runtime.mapViewAA)
                navigationResultsAA = null
                selectedResultAA = null
                activeNavigationResultAA = null
                bundleAA = null
                AATrafficEventAlerts.unbind(previousBundle)
                DriverAlertConfigurer.onNavigationStopped(previousBundle, DriverAlertConfigurer.Target.ANDROID_AUTO)
                com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementController.detachCar()
                runCatching { previousBundle?.navigation?.setNarrator(null) }
                if (stopNavigation) {
                    runCatching { previousBundle?.stopNavigation() }
                }
            }
        }
    }

    data class LL(val lon: Double, val lat: Double)

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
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
        if (out.last().x != points.last().x || out.last().y != points.last().y) out.add(points.last())
        return out
    }

    /**
     * AA için ara durakları rotaya snap eder (en yakın rota noktasını bulur)
     */
    private fun snapIntermediateStopsToRouteAA(vm: MapViewModel, routePoints: MapPosVector) {
        vm.snappedIntermediateStopPositions.clear()
        
        val intermediateStops = vm.intermediateStopPositions
        val routePointsList = mutableListOf<MapPos>()
        
        for (i in 0 until routePoints.size().toInt()) {
            routePointsList.add(routePoints.get(i))
        }
        
        intermediateStops.forEach { stopPos ->
            if (stopPos.x == 0.0 && stopPos.y == 0.0) {
                vm.snappedIntermediateStopPositions.add(stopPos)
                return@forEach
            }
            
            var minDistance = Double.MAX_VALUE
            var snappedPos = stopPos
            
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
            
            vm.snappedIntermediateStopPositions.add(snappedPos)
        }
    }

    /**
     * AA için ara durak tamamlama kontrolü
     * Kullanıcı snap edilmiş ara durağa yaklaştığında (50m civarında) tamamlanmış olarak işaretler
     */
    private fun checkAndCompleteIntermediateStopsAA(vm: MapViewModel, command: NavigationCommand) {
        val currentLocation = vm.runtime.gpsLocationSourceAA?.lastKnownLocation ?: return
        val intermediateStops = vm.intermediateStopPositions
        val snappedStops = vm.snappedIntermediateStopPositions
        val completedStops = vm.completedIntermediateStops

        if (snappedStops.size != intermediateStops.size) return

        intermediateStops.forEachIndexed { index, originalStopPos ->
            if (completedStops.contains(originalStopPos)) return@forEachIndexed

            val snappedStopPos = if (index < snappedStops.size) snappedStops[index] else originalStopPos

            val results = FloatArray(1)
            android.location.Location.distanceBetween(
                currentLocation.latitude, currentLocation.longitude,
                snappedStopPos.y, snappedStopPos.x,
                results
            )
            val distance = results[0]

            if (distance <= 50f) {
                if (!completedStops.contains(originalStopPos)) {
                    completedStops.add(originalStopPos)
                    vm.saveCompletedIntermediateStops()

                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                        updateIntermediateStopMarkers(vm)
                        
                        // Ara durağa gelindiğinde bildirim göster
                        android.widget.Toast.makeText(
                            MyApplication.instance,
                            MyApplication.instance.getString(R.string.txt_waypoint_reached, index + 1),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

}

private fun aaVehicleTypeToRouteString(vehicleType: Int?): String =
    listOf("car", "truck", "pedestrian").getOrElse(vehicleType ?: 0) { "car" }
