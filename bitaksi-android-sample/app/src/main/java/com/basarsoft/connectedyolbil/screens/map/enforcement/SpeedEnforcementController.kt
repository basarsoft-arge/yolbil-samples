package com.basarsoft.connectedyolbil.screens.map.enforcement

import com.basarsoft.connectedyolbil.constants.BaseSettings
import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.basarsoft.connectedyolbil.BuildConfig
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.screens.map.navigation.SoundMode
import com.basarsoft.connectedyolbil.auto.service.AACarAppService
import com.basarsoft.connectedyolbil.screens.map.navigation.carVoiceNarrator
import com.basarsoft.connectedyolbil.screens.map.navigation.phoneVoiceNarrator
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.screens.map.navigation.NavigationTtsManager
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode
import com.basarsoft.connectedyolbil.screens.map.navigation.GuidanceBeep
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceSource
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.yolbil.navigation.CorridorProgress
import com.basarsoft.yolbil.navigation.CommandPriorityEnum
import com.basarsoft.yolbil.navigation.NavigationSpeechItem
import com.basarsoft.yolbil.navigation.NavigationSpeechListener
import com.basarsoft.yolbil.navigation.NavigationSpeechQueue
import com.basarsoft.yolbil.navigation.NavigationSpeedEnforcement
import com.basarsoft.yolbil.navigation.RadarWarning
import com.basarsoft.yolbil.navigation.SpeedEnforcementListener
import com.basarsoft.yolbil.navigation.SpeedEnforcementMapClickInfo
import com.basarsoft.yolbil.navigation.SpeedEnforcementMapListener
import com.basarsoft.yolbil.navigation.SpeedEnforcementSnapshot
import com.basarsoft.yolbil.navigation.YolbilNavigationBundle
import com.basarsoft.yolbil.navigation.YolbilNavigationBundleBuilder
import com.basarsoft.yolbil.navigation.RouteType
import java.lang.ref.WeakReference

/**
 * Radar and average-speed corridor support on the phone map:
 * - enables the SDK speed-enforcement session and speech queue on the navigation bundle,
 * - speaks only radar/corridor warnings through the app TTS (maneuvers stay with the app),
 *
 * Listeners are held strongly here: SWIG directors are lost if nobody keeps them.
 */
object SpeedEnforcementController {
    private const val TAG = "SpeedEnforcement"
    /** Developer jump: the simulation is moved to this many metres before the next radar. */
    const val RADAR_JUMP_BEFORE_M = 1100.0

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var settings: MapSettingsViewModel? = null
    @Volatile private var speechQueue: NavigationSpeechQueue? = null
    @Volatile private var enforcement: NavigationSpeedEnforcement? = null
    private var foregroundBundle: WeakReference<YolbilNavigationBundle>? = null
    @Volatile private var darkTheme = false
    // The attached bundle draws on the Android Auto map and speaks through the car.
    @Volatile private var car = false
    private var startedActivities = 0
    private var lifecycleRegistered = false
    private val trackedTokens = java.util.concurrent.ConcurrentHashMap<Long, String>()
    private val clipSequences = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()


    // One listener per bundle: an earlier bundle that is not collected yet must never touch the UI or speak.
    @Volatile private var pendingListener: BundleListener? = null
    @Volatile private var activeListener: BundleListener? = null

    private class BundleListener : SpeedEnforcementListener() {
        private val active get() = this === activeListener

        override fun onRadarWarning(warning: RadarWarning) {
            if (!active || !warning.isVisual) return
            val limit = if (warning.hasSpeedLimit()) " limit=${warning.speedLimitKmh.toInt()}(${warning.speedLimitSource})" else ""
            report("Radar ${warning.phase}: ${warning.distanceToRadarM.toInt()} m (${warning.distanceBasis})$limit" +
                if (warning.isOppositeCarriagewayPossible) " karşı şerit olabilir" else "")
        }
        override fun onRadarPassed(warning: RadarWarning) {
            if (!active) return
            trace { "Radar passed id=${warning.radarId}" }
        }
        override fun onCorridorApproaching(progress: CorridorProgress) {
            if (!active || !progress.isVisual) return
            report("Koridor yaklaşıyor: ${progress.corridor.name} ${progress.distanceToEntryM.toInt()} m, sınır ${progress.corridor.speedLimitKmh.toInt()}")
        }
        override fun onCorridorEntered(progress: CorridorProgress) {
            if (!active || !progress.isVisual) return
            report("Koridora girildi: ${progress.corridor.name}, sınır ${progress.corridor.speedLimitKmh.toInt()}")
        }
        override fun onCorridorUpdated(progress: CorridorProgress) {
            if (!active) return
            trace { "Koridor ortalama=${if (progress.hasAverageSpeed()) progress.averageSpeedKmh.toInt() else -1} kalan=${progress.remainingDistanceM.toInt()} m state=${progress.state} ${progress.reason} entered=${progress.hasEntryTime()} above=${progress.isAverageAboveLimit} audible=${progress.isAudible} exitOffset=${if (progress.corridor.hasExitRouteOffset()) progress.corridor.exitRouteOffsetM.toInt() else -1}" }
            if (progress.hasAverageSpeed()) {
                if (progress.isAudible && progress.isVisual) report("Ortalama hız ${progress.averageSpeedKmh.toInt()}, sınırın üzerinde")
            }
        }
        override fun onCorridorExited(progress: CorridorProgress) {
            if (!active) return
            val average = if (progress.hasAverageSpeed()) "${progress.averageSpeedKmh.toInt()} km/sa" else "ölçülemedi (${progress.reason})"
            // A completed passage carries isVisual=false; the toast follows the corridor switch instead.
            val message = "Koridordan çıkıldı: ortalama $average"
            if (RadarAlertPreferences.state(RadarAlertPreferences.Switch.AVERAGE_SPEED_CORRIDOR).value) report(message) else trace { message }
        }
        override fun onCorridorClosed(progress: CorridorProgress) {
            if (!active) return
            trace { "Corridor closed ${progress.corridorId}: ${progress.state} ${progress.reason}" }
        }
        override fun onSpeedEnforcementChanged(snapshot: SpeedEnforcementSnapshot) {
            if (!active) return
            trace { "snapshot mode=${snapshot.mode} location=${snapshot.locationState} radars=${snapshot.radarCount} corridors=${snapshot.corridorCount} upcoming=${snapshot.upcomingCount} error=${snapshot.errorMessage}" }
            // Only a server-confirmed value (READY: the web or another device) moves the settings switches.
            if (snapshot.settingsState == com.basarsoft.yolbil.navigation.RadarSettingsState.SETTINGS_STATE_READY)
                runCatching { RadarAlertPreferences.onServerSettings(snapshot.settings) }
            // SDK worker thread: copy the values here, publish them on the main thread.
            val summary = runCatching { SpeedEnforcementUi.summaryOf(snapshot) }.getOrNull()
            val hud = runCatching { SpeedEnforcementUi.hudOf(snapshot) }.getOrNull()
            SpeedEnforcementUi.routeProgressM = if (snapshot.isNavigating) snapshot.routeProgressM else -1.0
            SpeedEnforcementUi.nextEnforcementAheadM = runCatching {
                // Nearest camera of a kind still enabled in the settings: hidden ones are not framed.
                val settings = snapshot.settings
                if (!snapshot.isNavigating) -1.0 else (0 until snapshot.upcomingCount).map { snapshot.getUpcoming(it) }.firstOrNull { item ->
                    if (item.kind == com.basarsoft.yolbil.navigation.SpeedEnforcementItemKind.ENFORCEMENT_ITEM_RADAR) settings.isFixedRadarEnabled
                    else settings.isAverageSpeedCorridorEnabled
                }?.distanceM ?: -1.0
            }.getOrDefault(-1.0)
            SpeedEnforcementUi.radarApproachM = runCatching { SpeedEnforcementUi.radarApproachOf(snapshot) }.getOrDefault(-1.0)
            val radars = runCatching { SpeedEnforcementUi.upcomingRadarsOf(snapshot) }.getOrDefault(emptyList())
            SpeedEnforcementUi.upcomingRadars = radars
            mainHandler.post {
                val summaryChanged = SpeedEnforcementUi.routeSummary.value != summary
                SpeedEnforcementUi.routeSummary.value = summary
                SpeedEnforcementUi.corridorHud.value = hud
                SpeedEnforcementUi.radarJumpAvailable.value = radars.any { it.distanceM > RADAR_JUMP_BEFORE_M + 50 }
                // The route rows of the car screen carry the summary; templates redraw only when asked.
                if (car && summaryChanged) runCatching { AACarAppService.currentScreen?.invalidate() }
            }
        }
    }

    private val speechListener = object : NavigationSpeechListener() {
        override fun onSpeak(item: NavigationSpeechItem) {
            val queue = speechQueue ?: return
            val sequence = item.sequence
            val mode = VoiceGuidanceMode.normalize(settings?.voiceGuidanceMode?.value)
            if (mode == VoiceGuidanceMode.OFF) {
                // Voice guidance is off: nothing is played; release the queue at once.
                queue.onSpeechFinished(sequence)
                return
            }
            // Bip modunda 2. derece uyarılar seslendirilmez ve kuyruk hemen serbest bırakılır.
            if (GuidanceBeep.silences(item)) {
                queue.onSpeechFinished(sequence)
                return
            }
            trace { "speak #$sequence (${item.kind}): ${item.text}" }
            val language = settings?.systemLanguage?.value ?: "tr"
            if (playClips(item, language)) return
            val source = if (car) VoiceGuidanceSource.CAR else VoiceGuidanceSource.PHONE
            val token = NavigationTtsManager.speakTracked(source, item.text, language) {
                trackedTokens.remove(sequence)
                queue.onSpeechFinished(sequence)
            }
            trackedTokens[sequence] = token
        }

        override fun onCancelSpeech(sequence: Long) {
            if (clipSequences.contains(sequence)) {
                (if (car) carVoiceNarrator else phoneVoiceNarrator)?.cancelVoices()
                return
            }
            val token = trackedTokens[sequence]
            if (token != null) NavigationTtsManager.cancelTracked(token)
            else speechQueue?.onSpeechFinished(sequence) // Nothing playing for this sequence.
        }
    }

    /**
     * Turkish recordings of CommandVoices.zip, on the maneuver voice's player. False means the text is
     * read by TTS: no recording for this sentence, another language or voice package, or a maneuver playing.
     */
    private fun playClips(item: NavigationSpeechItem, language: String): Boolean {
        val queue = speechQueue ?: return false
        val mode = settings?.soundMode?.value ?: return false
        val names = item.voiceNames
        val narrator = if (car) carVoiceNarrator else phoneVoiceNarrator
        if (narrator == null || names.size() == 0L || !language.startsWith("tr")) return false
        if (!SoundMode.isAppVoice(mode) || (!car && MapVMProvider.get()?.isCarMode?.value == true)) return false
        val sequence = item.sequence
        clipSequences.add(sequence)
        // Lowest priority: a maneuver instruction may cut a warning, never the other way round.
        val started = narrator.playVoices(names, CommandPriorityEnum.COMMAND_PRIORITY_TRIVIAL) {
            clipSequences.remove(sequence)
            queue.onSpeechFinished(sequence)
        }
        if (!started) clipSequences.remove(sequence)
        trace { "clips #$sequence started=$started: ${(0 until names.size().toInt()).joinToString { names.get(it) }}" }
        return started
    }

    // The app draws the info card of a tapped marker (SpeedEnforcementCallout); the SDK's own is off.
    @Volatile private var markerSizes = SpeedEnforcementCallout.MarkerSizes(36f, 44f, 14f, 36f)
    private val mapListener = object : SpeedEnforcementMapListener() {
        override fun onMarkerClicked(info: SpeedEnforcementMapClickInfo): Boolean {
            trace { "marker tapped type=${info.type} preview=${info.isPreview} at=${info.longitude},${info.latitude}" }
            SpeedEnforcementCallout.onMarkerClicked(MyApplication.instance.applicationContext, info, markerSizes)
            return true
        }
    }

    /** Opt in on the phone bundle builder. Pedestrian routes have no speed enforcement. */
    fun configure(builder: YolbilNavigationBundleBuilder, routeType: RouteType, mapSettingsViewModel: MapSettingsViewModel) {
        settings = mapSettingsViewModel
        // Hız denetimi Yerli Navigasyon gateway'ine token ile bağlanır; servicesopt V2'de (apiKey) yok.
        val enabled = routeType != RouteType.Pedestrian && BaseSettings.GATEWAY_TOKEN_FEATURES_ENABLED
        builder.setSpeedEnforcementEnabled(enabled)
        val listener = BundleListener()
        pendingListener = listener
        builder.setSpeedEnforcementListener(listener)
        builder.setSpeechQueueEnabled(enabled)
    }

    /** Called after build(): the queue speaks warnings only; the app keeps maneuver speech. */
    fun attach(bundle: YolbilNavigationBundle, forCar: Boolean = false) {
        val queue = bundle.speechQueue
        retire(enforcement, speechQueue, bundle)
        activeListener = pendingListener
        car = forCar
        speechQueue = queue
        enforcement = bundle.speedEnforcement
        // No radar/corridor without a route: free drive stays off. The route preview only draws the
        // markers (no warnings or speech); every event runs during navigation.
        foregroundBundle = WeakReference(bundle)
        RadarAlertPreferences.init(MyApplication.instance.applicationContext)
        RadarAlertPreferences.applyTo(bundle.speedEnforcement)
        // No info card in the car: a tap on the map must not open anything while driving.
        if (forCar) disableSdkCallout(bundle) else useAppCallout(bundle)
        mainHandler.post { registerForegroundCallback() }
        trackedTokens.clear()
        clipSequences.clear()
        SpeedEnforcementUi.clear()
        // Taps on radar and corridor markers open the information card (preview and navigation).
        if (!forCar) {
            bundle.setSpeedEnforcementMapListener(mapListener)
            MapCalloutAvoidAreas.attach(bundle)
        }
        if (queue != null) {
            queue.isManeuverSpeechEnabled = false
            queue.isManifestAlertSpeechEnabled = false
            queue.setListener(speechListener)
        }
        trace { "attached: enforcement=${bundle.speedEnforcement != null} speechQueue=${queue != null}" }
    }

    /** The app released its bundle (route closed or navigation ended): nothing of it may keep running. */
    fun detach() {
        val old = enforcement ?: return
        runCatching { old.isEnabled = false }
        runCatching { speechQueue?.setListener(null) }
        enforcement = null
        speechQueue = null
        activeListener = null
        car = false
        trackedTokens.clear()
        clipSequences.clear()
        mainHandler.post {
            SpeedEnforcementUi.clear()
            SpeedEnforcementCallout.close()
        }
    }

    /** The Android Auto bundle is gone; a phone bundle is left alone. */
    fun detachCar() {
        if (car) detach()
    }

    /**
     * The replaced bundle lives until it is collected and keeps its GPS listener: stop its enforcement
     * and detach its speech queue so it can never draw, warn or speak again.
     */
    private fun retire(old: NavigationSpeedEnforcement?, oldQueue: NavigationSpeechQueue?, next: YolbilNavigationBundle) {
        if (old != null && old != next.speedEnforcement) runCatching { old.isEnabled = false }
        if (oldQueue != null && oldQueue != next.speechQueue) runCatching { oldQueue.setListener(null) }
    }

    /** The speed-enforcement session of the current bundle, for the settings switches. */
    fun currentEnforcement(): NavigationSpeedEnforcement? = enforcement

    /** App theme for the info card drawn by the app. Main thread. */
    fun applyTheme(dark: Boolean) {
        darkTheme = dark
        SpeedEnforcementCallout.setDarkTheme(dark)
    }

    /** Turns the SDK's own info card off (the app draws it) and keeps the marker sizes the tail points at. */
    private fun disableSdkCallout(bundle: YolbilNavigationBundle) {
        runCatching {
            val style = bundle.speedEnforcementMapStyle ?: return
            if (style.isCalloutEnabled) {
                style.isCalloutEnabled = false
                bundle.speedEnforcementMapStyle = style
            }
        }.onFailure { Log.w(TAG, "SDK callout not disabled: ${it.message}") }
    }

    private fun useAppCallout(bundle: YolbilNavigationBundle) {
        runCatching {
            val style = bundle.speedEnforcementMapStyle ?: return
            markerSizes = SpeedEnforcementCallout.MarkerSizes(style.radarSize, style.radarApproachingSize, style.radarDotSize, style.corridorMarkerSize)
            if (style.isCalloutEnabled) {
                style.isCalloutEnabled = false
                bundle.speedEnforcementMapStyle = style
            }
        }.onFailure { Log.w(TAG, "SDK callout not disabled: ${it.message}") }
        mainHandler.post {
            SpeedEnforcementCallout.close()
            SpeedEnforcementCallout.attach(MapVMProvider.get()?.runtime?.mapView)
            SpeedEnforcementCallout.setDarkTheme(darkTheme)
        }
    }

    // Process foreground = first started activity. Main thread only, like the callbacks.
    private fun registerForegroundCallback() {
        if (lifecycleRegistered) return
        lifecycleRegistered = true
        MyApplication.instance.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (startedActivities++ == 0) onForeground(foregroundBundle?.get())
            }
            override fun onActivityStopped(activity: Activity) { startedActivities = maxOf(0, startedActivities - 1) }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        // Already visible activities never report onActivityStarted: seed the count from the process state.
        val state = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }
        startedActivities = if (state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) 1 else 0
    }

    /** Foreground: revalidate preferences and retry failed matches (rate limited inside the SDK). */
    fun onForeground(bundle: YolbilNavigationBundle?) {
        runCatching { bundle?.speedEnforcement?.refreshAfterForeground() }
    }

    /** Warning events: logcat only, debug builds. */
    private fun report(message: String) {
        if (BuildConfig.DEBUG) Log.i(TAG, message)
    }

    /** Warning and speech traces carry route data: debug builds only. */
    private inline fun trace(message: () -> String) {
        if (BuildConfig.DEBUG) Log.i(TAG, message())
    }
}
