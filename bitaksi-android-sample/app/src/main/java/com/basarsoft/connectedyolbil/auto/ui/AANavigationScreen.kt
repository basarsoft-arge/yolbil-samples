package com.basarsoft.connectedyolbil.auto.ui

// Android Auto arayuzunde kullanilan ekran composable ve ekran siniflarini icerir.

import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.util.Log
import android.util.TypedValue
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresPermission
import androidx.appcompat.content.res.AppCompatResources
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.Alert
import androidx.car.app.model.AlertCallback
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarText
import androidx.car.app.model.CarIcon
import androidx.car.app.model.CarIconSpan
import androidx.car.app.model.Distance
import androidx.car.app.model.DistanceSpan
import androidx.car.app.model.DurationSpan
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.car.app.navigation.model.Destination
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutePreviewNavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.navigation.model.Trip
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.screens.map.navigation.getIconForDirection
import com.basarsoft.connectedyolbil.core.prefs.appPreferences as sharedPreferencesManager
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearData
import com.basarsoft.connectedyolbil.service.LocationTrackingService
import com.basarsoft.connectedyolbil.auto.state.AANavigationDataHolder
import com.basarsoft.connectedyolbil.auto.state.AARouteOption
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.screens.map.navigation.getDirectionText
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayGuidance
import com.basarsoft.connectedyolbil.auto.audio.AANavAudioFocus
import com.basarsoft.connectedyolbil.screens.map.navigation.applyVoiceGuidance
import com.basarsoft.connectedyolbil.screens.map.components.toggleVoiceGuidanceSetting
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode
import com.basarsoft.connectedyolbil.screens.map.navigation.BETTER_ROUTE_OFFER_TIMEOUT_MILLIS
import com.basarsoft.connectedyolbil.screens.map.navigation.formatBetterRouteSavings
import com.basarsoft.connectedyolbil.traffic.TrafficAlertContent
import com.basarsoft.connectedyolbil.traffic.TrafficEventLabels
import com.basarsoft.connectedyolbil.traffic.TrafficEventsController
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatterBuilder
import java.time.format.SignStyle
import java.time.temporal.ChronoField
import kotlin.math.ceil
import kotlin.math.max
import java.util.regex.Pattern
import java.util.zip.ZipInputStream
import android.util.Base64
import android.content.res.Configuration
import java.util.Locale
import com.basarsoft.connectedyolbil.support.locale.LanguageChangeHelper

private const val TRAFFIC_SIGN_ZIP_ASSET = "TABELA_FOTO.zip"
private val trafficSignFileName = Regex("""^(\d+)\.svg$""", RegexOption.IGNORE_CASE)
private val trafficSignPngData = Regex(
    """(?:href|xlink:href)\s*=\s*["']data:image/png;base64,([^"']+)["']""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
)

/**
 * Trafik olayı Alert'i telefondaki kart gibi olay geçilene kadar (SDK onAlertHidden) ekranda kalır;
 * süresiyle kapanıp bir şey kabul etmez. Alert API'si süre zorunlu tuttuğu için uzun bir süre verilir,
 * dolarsa aynı uyarı yeniden gösterilir.
 */
private const val TRAFFIC_ALERT_TIMEOUT_MILLIS = 10 * 60_000L

/** onStopNavigation sonrası onStop için beklenen süre. */
private const val HOST_STOP_DECISION_DELAY_MILLIS = 500L

class AANavigationScreen(private val carContext: CarContext) : Screen(carContext) {
    private var navigationStarted = false
    private val DPAD_STEP_PX = 120f
    private var showDpadControls = false
    private var configListenerSet = false
    private var focusCallbacksSet = false

    private var permissionRequestedOnce = false
    private var routePreviewBackCallback: androidx.activity.OnBackPressedCallback? = null
    private val resetHandler = Handler(Looper.getMainLooper())

    // Host durdurmasının ardından onStop gelmezse Android Auto X'idir: navigasyon biter.
    private var hostStopPending = false
    // Ayrı handler: showTransientReset'teki removeCallbacksAndMessages bu kontrolü silmesin.
    private val hostStopHandler = Handler(Looper.getMainLooper())
    private val hostStopRunnable = Runnable {
        if (!hostStopPending) return@Runnable
        hostStopPending = false
        cancelAAAndClear()
    }
    private var showResetScreen = false
    private var offlineNoticeArmed = false
    private var offlineNoticeVisible = false
    private var offlineNoticeRunnable: Runnable? = null
    private var activeBetterRouteAlertId: Int? = null
    private var nextBetterRouteAlertId = 10_000
    private var betterRouteTimeoutRunnable: Runnable? = null
    private val betterRouteDismissGraceMillis = 1_000L
    // Trafik olayı Alert'i: AA kimliği SDK uyarısı başına sabittir ki güncellemeler aynı Alert'in üstüne yazılsın.
    private var activeTrafficAlert: TrafficAlertContent? = null
    private var activeTrafficAlertId: Int? = null
    private var nextTrafficAlertId = 20_000
    private var trafficAlertToken = 0
    // Daha hızlı rota teklifi açıkken gelen trafik uyarısı; teklif kapanınca gösterilir.
    private var pendingTrafficAlert: TrafficAlertContent? = null
    private val trafficAlertIconCache = mutableMapOf<String, CarIcon>()
    // Açıkken Durum Bildir paneli haritanın üstünde gösterilir.
    @Volatile private var incidentPanel: AAIncidentReportPanel? = null
    private var incidentReportInFlight = false
    // NavigationTemplate host'a ulaşmadan gösterilen Alert iptal ediliyor
    private val alertResumeDelayMillis = 300L
    // Panel açık/kapanıyorken host Alert göstermez; trafik uyarısı ve rota teklifi bekletilir.
    private var alertsHeldForIncidentPanel = false
    private var alertResumeScheduled = false

    // Gösterilemeyen rota teklifi; kullanıcı görmeden kabul edilmez.
    private class BetterRouteOffer(
        val savingsSeconds: Double,
        val distanceText: String,
        val durationText: String,
        val deferredAtMs: Long = 0L
    )
    private var activeBetterRouteOffer: BetterRouteOffer? = null
    private var pendingBetterRouteOffer: BetterRouteOffer? = null
    private var reshowingBetterRouteDeferredAtMs = 0L
    private var incidentPanelBackCallback: androidx.activity.OnBackPressedCallback? = null
    // Kullanılmayan panel bu süre sonra kapanır.
    private val incidentPanelAutoCloseMillis = 30_000L
    private val incidentPanelAutoCloseRunnable = Runnable {
        if (incidentPanel != null) {
            Log.d("AANavigationScreen", "Incident panel auto-closed after inactivity")
            closeIncidentPanel()
        }
    }
    private var trafficSignZipIndexed = false
    private var trafficSignPngByCode: Map<Int, ByteArray> = emptyMap()
    private val trafficSignCueIconByCode = mutableMapOf<Int, CarIcon?>()

    init {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                snapshotFlow { MapVMProvider.getSettings()?.roadSignCardEnabled?.value == true }
                    .collect { invalidate() }
            }
        }
    }

    private val myPlacesCarIcon by lazy {
        createBadgeCarIcon(carContext, R.drawable.bookmark_white, Color.rgb(21, 101, 192))
    }
    private val routeHistoryCarIcon by lazy {
        createBadgeCarIcon(carContext, R.drawable.ic_last_search_white, Color.rgb(239, 108, 0))
    }

    private fun hasLocationPermission(): Boolean {
        val fine = androidx.core.content.ContextCompat.checkSelfPermission(
            carContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = androidx.core.content.ContextCompat.checkSelfPermission(
            carContext, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }


    private fun isRoutingActive(): Boolean {
        val vm = MapVMProvider.get()
        return vm?.isRoutingStarted?.value == true
    }

    // Show a brief toast on AA UI
    fun showPhoneRouteLoadingToast() {
        try {
            androidx.car.app.CarToast.makeText(
                carContext,
                carContext.getString(com.basarsoft.connectedyolbil.R.string.txt_phone_route_loading),
                androidx.car.app.CarToast.LENGTH_LONG
            ).show()
        } catch (_: Throwable) {
            // ignore toast failures
        }
    }

    fun showMessageToast(@StringRes messageRes: Int, duration: Int = androidx.car.app.CarToast.LENGTH_LONG) {
        try {
            androidx.car.app.CarToast.makeText(
                carContext,
                carContext.getString(messageRes),
                duration
            ).show()
        } catch (_: Throwable) {
            // ignore toast failures
        }
    }

    private fun clearNavigationPrefs() {
        val prefs = MyApplication.Companion.instance.getSharedPreferences("navigation_prefs", Context.MODE_PRIVATE)
        prefs.edit().remove("destination_name").remove("lat").remove("lng").apply()
    }

    private val laneGuidanceRenderer = AALaneGuidanceRenderer()
    private val signGuidanceRenderer = AASignGuidanceRenderer()

    private fun clearNavigationHolders() {
        AANavigationDataHolder.gatewayGuidance = null
        runCatching {
            AANavigationDataHolder.totalDistance = ""
            AANavigationDataHolder.currentDistance = ""
            AANavigationDataHolder.arrivalTime = ""
            AANavigationDataHolder.endLocationName = ""
            AANavigationDataHolder.currentCommand = ""
            AANavigationDataHolder.currentCommandIcon = ""
        }
    }

    @SuppressLint("NewApi")
    fun showBetterRouteOffer(
        savingsSeconds: Double,
        distanceText: String,
        durationText: String
    ): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            resetHandler.post {
                val shown = showBetterRouteOffer(savingsSeconds, distanceText, durationText)
                if (!shown) MapVMProvider.get()?.runtime?.navigationUsageAA?.dismissBetterRoute()
            }
            return true
        }
        if (carContext.carAppApiLevel < 5 || !isRoutingActive()) return false

        // Panel açıkken bekletilir; aday SDK'da kalır.
        if (alertsHeldByIncidentFlow()) {
            pendingBetterRouteOffer = BetterRouteOffer(
                savingsSeconds, distanceText, durationText, android.os.SystemClock.elapsedRealtime()
            )
            return true
        }

        // Teklif önceliklidir: açık trafik uyarısı ekrandan kalkar, teklif kapanınca geri gelir.
        suspendTrafficAlertForBetterRoute()
        val appManager = carContext.getCarService(AppManager::class.java)
        betterRouteTimeoutRunnable?.let(resetHandler::removeCallbacks)
        betterRouteTimeoutRunnable = null
        val previousAlertId = activeBetterRouteAlertId
        val alertId = ++nextBetterRouteAlertId
        activeBetterRouteAlertId = alertId
        activeBetterRouteOffer = BetterRouteOffer(
            savingsSeconds, distanceText, durationText, reshowingBetterRouteDeferredAtMs
        )
        previousAlertId?.let { previousId ->
            runCatching { appManager.dismissAlert(previousId) }
        }

        val rejectAction = Action.Builder()
            .setTitle(carContext.getString(R.string.better_route_reject))
            .setOnClickListener { resolveBetterRouteOffer(alertId, accept = false) }
            .build()
        val acceptAction = Action.Builder()
            .setTitle(carContext.getString(R.string.better_route_accept))
            .setBackgroundColor(CarColor.BLUE)
            // FLAG_DEFAULT yok: host varsayılan eylemi Alert süresi dolunca tetikleyebilir ve süre
            // göstergesini onun üzerinde çizer. Kabul yalnız kullanıcı bu butona basınca olur.
            .setFlags(Action.FLAG_PRIMARY)
            .setOnClickListener { resolveBetterRouteOffer(alertId, accept = true) }
            .build()
        val title = if (savingsSeconds > 0) {
            carContext.getString(
                R.string.better_route_found_with_savings,
                formatBetterRouteSavings(savingsSeconds)
            )
        } else {
            carContext.getString(R.string.better_route_found)
        }
        val details = listOf(distanceText, durationText)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

        val alert = Alert.Builder(
            alertId,
            CarText.create(title),
            Alert.DURATION_SHOW_INDEFINITELY.toLong()
        )
            .apply {
                if (details.isNotBlank()) setSubtitle(CarText.create(details))
            }
            .setIcon(
                CarIcon.Builder(
                    IconCompat.createWithResource(carContext, R.drawable.subtract)
                ).build()
            )
            .addAction(rejectAction)
            .addAction(acceptAction)
            .setCallback(object : AlertCallback {
                override fun onCancel(reason: Int) {
                    // Hiçbir iptal kabul değildir: teklif kapanır, rota değişmez.
                    if (reason == AlertCallback.REASON_NOT_SUPPORTED) deferActiveBetterRouteOffer(alertId)
                    else resolveBetterRouteOffer(alertId, accept = false)
                }

                override fun onDismiss() {
                    resetHandler.postDelayed(
                        { resolveBetterRouteOffer(alertId, accept = false) },
                        betterRouteDismissGraceMillis
                    )
                }
            })
            .build()

        val shown = runCatching {
            appManager.showAlert(alert)
            true
        }.onFailure {
            Log.w("AANavigationScreen", "Better-route alert could not be shown", it)
        }.getOrDefault(false)

        if (!shown) {
            activeBetterRouteAlertId = null
            showPendingTrafficAlert()
            return false
        }

        // 15 sn içinde işlem yapılmazsa teklif kabul edilmeden kapanır; mevcut rota sürer.
        betterRouteTimeoutRunnable = Runnable {
            resolveBetterRouteOffer(alertId, accept = false)
        }.also { runnable ->
            resetHandler.postDelayed(runnable, BETTER_ROUTE_OFFER_TIMEOUT_MILLIS)
        }
        return true
    }

    fun dismissBetterRouteOffer(rejectCandidate: Boolean = true) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            resetHandler.post { dismissBetterRouteOffer(rejectCandidate) }
            return
        }
        // Gösterilmemiş teklif asla kabul edilmez.
        pendingBetterRouteOffer?.let {
            pendingBetterRouteOffer = null
            if (rejectCandidate) MapVMProvider.get()?.runtime?.navigationUsageAA?.dismissBetterRoute()
        }
        val alertId = activeBetterRouteAlertId ?: return
        if (rejectCandidate) {
            resolveBetterRouteOffer(alertId, accept = false)
        } else {
            clearBetterRouteAlert(alertId)
        }
    }


    private fun deferActiveBetterRouteOffer(alertId: Int) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            resetHandler.post { deferActiveBetterRouteOffer(alertId) }
            return
        }
        if (activeBetterRouteAlertId != alertId) return
        val offer = activeBetterRouteOffer
        clearBetterRouteAlert(alertId)
        if (offer != null && isRoutingActive()) {
            val deferredAt = offer.deferredAtMs.takeIf { it > 0L } ?: android.os.SystemClock.elapsedRealtime()
            pendingBetterRouteOffer = BetterRouteOffer(
                offer.savingsSeconds, offer.distanceText, offer.durationText, deferredAt
            )
        }
    }

    private fun resolveBetterRouteOffer(alertId: Int, accept: Boolean) {
        if (activeBetterRouteAlertId != alertId) return
        clearBetterRouteAlert(alertId)
        val usage = MapVMProvider.get()?.runtime?.navigationUsageAA
        if (accept) usage?.acceptBetterRoute() else usage?.dismissBetterRoute()
    }

    @SuppressLint("NewApi")
    private fun clearBetterRouteAlert(alertId: Int) {
        if (activeBetterRouteAlertId != alertId) return
        activeBetterRouteAlertId = null
        betterRouteTimeoutRunnable?.let(resetHandler::removeCallbacks)
        betterRouteTimeoutRunnable = null
        activeBetterRouteOffer = null
        if (carContext.carAppApiLevel >= 5) {
            runCatching {
                carContext.getCarService(AppManager::class.java).dismissAlert(alertId)
            }
        }
        showPendingAlerts()
    }

    /**
     * Rotada yaklaşılan trafik olayı (SDK seçer). Telefondaki kartın AA karşılığı: başlık olay adı,
     * alt başlık mesafe ve "Hâlâ var mı?"; oylanabiliyorsa Evet/Hayır, değilse Kapat eylemi.
     * Aynı uyarının güncellemesi yalnız mesafe 100 m'lik dilim değiştirince yeniden çizilir.
     */
    @SuppressLint("NewApi")
    internal fun showTrafficEventAlert(content: TrafficAlertContent) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            resetHandler.post { showTrafficEventAlert(content) }
            return
        }
        if (!isRoutingActive()) return
        // Rota teklifi veya Durum Bildir paneli açıkken bekletilir.
        if (activeBetterRouteAlertId != null || alertsHeldByIncidentFlow()) {
            pendingTrafficAlert = content
            return
        }

        val previous = activeTrafficAlert
        val sameAlert = previous?.id == content.id && activeTrafficAlertId != null
        if (sameAlert && previous != null &&
            previous.copy(distanceMeters = content.distanceMeters) == content &&
            distanceBucket(previous.distanceMeters) == distanceBucket(content.distanceMeters)
        ) {
            activeTrafficAlert = content
            return
        }

        val title = carContext.getString(content.titleRes)
        val distanceText = if (content.distanceMeters > 0) {
            carContext.getString(R.string.txt_traffic_alert_ahead, roundedDistance(content.distanceMeters))
        } else {
            carContext.getString(R.string.txt_traffic_alert_here)
        }

        if (carContext.carAppApiLevel < 5) {
            // Alert API'si yok: yeni uyarı bir kez toast olarak gösterilir, oylama yapılmaz.
            if (!sameAlert) {
                activeTrafficAlert = content
                activeTrafficAlertId = -1
                runCatching {
                    androidx.car.app.CarToast.makeText(
                        carContext, "$title · $distanceText", androidx.car.app.CarToast.LENGTH_LONG
                    ).show()
                }
            }
            return
        }

        val alertId = if (sameAlert) activeTrafficAlertId!! else ++nextTrafficAlertId
        val token = ++trafficAlertToken
        activeTrafficAlert = content
        activeTrafficAlertId = alertId

        val alert = Alert.Builder(alertId, CarText.create(title),
            Alert.DURATION_SHOW_INDEFINITELY.toLong()
        )
            .setSubtitle(
                CarText.create(
                    if (content.canVote) "$distanceText · ${carContext.getString(R.string.txt_traffic_alert_question)}"
                    else distanceText
                )
            )
            .setIcon(trafficAlertIcon(content.severity))
            .apply {
                if (content.canVote) {
                    addAction(
                        Action.Builder()
                            .setTitle(carContext.getString(R.string.txt_traffic_alert_no))
                            .setOnClickListener { resolveTrafficAlert(token, vote = false) }
                            .build()
                    )
                    addAction(
                        Action.Builder()
                            .setTitle(carContext.getString(R.string.txt_traffic_alert_yes))
                            .setBackgroundColor(CarColor.BLUE)
                            .setFlags(Action.FLAG_PRIMARY)
                            .setOnClickListener { resolveTrafficAlert(token, vote = true) }
                            .build()
                    )
                } else {
                    addAction(
                        Action.Builder()
                            .setTitle(carContext.getString(R.string.txt_close))
                            .setOnClickListener { resolveTrafficAlert(token, vote = null) }
                            .build()
                    )
                }
            }
            .setCallback(object : AlertCallback {
                // Süre dolması kapatma sayılmaz: SDK uyarısı sürdükçe Alert yeniden gösterilir.
                // Kullanıcının kaydırıp kapatması telefondaki Kapat gibi SDK'ya bildirilir.
                // Sistem iptali: SDK'ya dismiss gitmez, uyarı bekletilir.
                override fun onCancel(reason: Int) {
                    when (reason) {
                        AlertCallback.REASON_TIMEOUT -> reshowTrafficAlert(token)
                        AlertCallback.REASON_NOT_SUPPORTED -> deferTrafficAlert(token)
                        else -> resolveTrafficAlert(token, vote = null)
                    }
                }
                override fun onDismiss() = resolveTrafficAlert(token, vote = null)
            })
            .build()

        val shown = runCatching {
            carContext.getCarService(AppManager::class.java).showAlert(alert)
            true
        }.onFailure {
            Log.w("AANavigationScreen", "Traffic event alert could not be shown", it)
        }.getOrDefault(false)
        if (!shown) {
            activeTrafficAlert = null
            activeTrafficAlertId = null
        }
    }

    /** SDK uyarıyı kaldırdı (olay geçildi, rota değişti, bundle bırakıldı): AA Alert'i de kapanır. */
    fun hideTrafficEventAlert() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            resetHandler.post { hideTrafficEventAlert() }
            return
        }
        pendingTrafficAlert = null
        clearTrafficAlertUi()
    }

    private fun resolveTrafficAlert(token: Int, vote: Boolean?) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            resetHandler.post { resolveTrafficAlert(token, vote) }
            return
        }
        if (token != trafficAlertToken) return
        val content = activeTrafficAlert ?: return
        clearTrafficAlertUi()
        val usage = com.basarsoft.connectedyolbil.auto.nav.AATrafficEventAlerts
        if (vote != null) usage.vote(content.id, vote) else usage.dismiss(content.id)
    }

    @SuppressLint("NewApi")
    private fun clearTrafficAlertUi() {
        val alertId = activeTrafficAlertId
        activeTrafficAlert = null
        activeTrafficAlertId = null
        trafficAlertToken++
        if (alertId != null && alertId >= 0 && carContext.carAppApiLevel >= 5) {
            runCatching { carContext.getCarService(AppManager::class.java).dismissAlert(alertId) }
        }
    }

    private fun reshowTrafficAlert(token: Int) {
        resetHandler.post {
            if (token != trafficAlertToken) return@post
            val content = activeTrafficAlert ?: return@post
            // Yerel durum sıfırlanır ki aynı içerik "değişmedi" diye atlanmasın; SDK'ya bir şey gitmez.
            activeTrafficAlert = null
            activeTrafficAlertId = null
            trafficAlertToken++
            showTrafficEventAlert(content)
        }
    }

    // SDK gizlerse (onAlertHidden) bekleyen uyarı silinir.
    private fun deferTrafficAlert(token: Int) {
        resetHandler.post {
            if (token != trafficAlertToken) return@post
            val content = activeTrafficAlert ?: return@post
            activeTrafficAlert = null
            activeTrafficAlertId = null
            trafficAlertToken++
            pendingTrafficAlert = content
        }
    }

    private fun suspendTrafficAlertForBetterRoute() {
        val content = activeTrafficAlert ?: return
        pendingTrafficAlert = content
        clearTrafficAlertUi()
    }

    private fun showPendingTrafficAlert() {
        val content = pendingTrafficAlert ?: return
        pendingTrafficAlert = null
        showTrafficEventAlert(content)
    }

    private fun distanceBucket(meters: Int): Int = if (meters <= 0) -1 else meters / 100

    private fun roundedDistance(meters: Int): Int =
        if (meters >= 100) (meters / 50) * 50 else meters

    /** Telefon kartıyla aynı görünüm: önem renginde daire içinde "!". */
    private fun trafficAlertIcon(severity: String): CarIcon = trafficAlertIconCache.getOrPut(severity) {
        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = TrafficEventLabels.severityColor(severity)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.color = Color.WHITE
        paint.textAlign = android.graphics.Paint.Align.CENTER
        paint.textSize = size * 0.62f
        paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
        val baseline = size / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText("!", size / 2f, baseline, paint)
        CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    @SuppressLint("RestrictedApi")
    /** Radar and corridor state in the host's own trip card: it never covers the map. Car API 5+. */
    private fun applyEnforcementTrip(builder: TravelEstimate.Builder, showCorridor: Boolean = true) {
        if (carContext.carAppApiLevel < 5) return
        val line = com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementUi.carTripLine(carContext) ?: return
        // The corridor card under the maneuver already shows the corridor; a radar still uses the trip line.
        if (!showCorridor && line.tone != com.basarsoft.connectedyolbil.screens.map.enforcement.CarTripTone.RADAR) return
        val color = when (line.tone) {
            com.basarsoft.connectedyolbil.screens.map.enforcement.CarTripTone.RADAR,
            com.basarsoft.connectedyolbil.screens.map.enforcement.CarTripTone.ABOVE -> CarColor.RED
            com.basarsoft.connectedyolbil.screens.map.enforcement.CarTripTone.APPROACH -> CarColor.YELLOW
            com.basarsoft.connectedyolbil.screens.map.enforcement.CarTripTone.NORMAL -> CarColor.GREEN
        }
        val text = android.text.SpannableString(line.text)
        if (line.tone == com.basarsoft.connectedyolbil.screens.map.enforcement.CarTripTone.ABOVE) {
            text.setSpan(androidx.car.app.model.ForegroundCarColorSpan.create(CarColor.RED), 0, text.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        runCatching {
            builder.setTripText(CarText.create(text))
            builder.setTripIcon(
                CarIcon.Builder(androidx.core.graphics.drawable.IconCompat.createWithResource(carContext, R.drawable.ic_aa_enforcement_camera))
                    .setTint(color)
                    .build()
            )
        }
    }

    private fun cancelAAAndClear() {
        // Bekleyen host durdurma kararı iptal edilir; sonradan başlayan rotayı silmesin.
        hostStopPending = false
        hostStopHandler.removeCallbacks(hostStopRunnable)
        val wasPreview = MapVMProvider.get()?.let { vm ->
            !vm.isRoutingStarted.value && vm.runtime.navigationUsageAA?.hasRoutePreviewAA(vm) == true
        } == true
        dismissBetterRouteOffer(rejectCandidate = true)
        val navigationManager = carContext.getCarService(NavigationManager::class.java)

        MapVMProvider.get()?.let { vm ->
            stopNavigationAndClearData(vm, true)
            vm.startAdressType = null
            vm.endAdressType = null
            vm.runtime.navigationResult = null
            vm.updateSearchTextOrigin("")
            vm.updateSearchTextDestination("")
            vm.updateIsRoutingStartedState(false)
        }

        clearNavigationHolders()
        clearNavigationPrefs()

        AANavigationDataHolder.routePoints = emptyList()
        MapVMProvider.get()!!.runtime.navigationUsageAA!!.stopSimulation()
        runCatching { MapVMProvider.get()?.runtime?.navigationUsage?.snapLocationSourceProxy?.routingPoints?.clear() }
        runCatching { MapVMProvider.get()?.runtime?.navigationUsageAA?.snapLocationSourceProxyAA?.routingPoints?.clear() }
        // Inform the host and release audio focus
        runCatching { navigationManager.navigationEnded() }
        runCatching { navigationManager.updateTrip(Trip.Builder().build()) }
        runCatching { MapVMProvider.get()?.runtime?.navigationUsageAA?.handleForegroundState(false) }
        runCatching { AANavAudioFocus.abandon() }

        navigationStarted = false
        if (wasPreview) {
            // Preview çıkışında eski host sürümlerinde de takibi aç.
            MapVMProvider.get()?.runtime?.aaFollowMyLocation = true
            AAMapControls.recenter()
        }
        invalidate()
    }

    private fun parseArrivalTimeOrNull(raw: String?): ZonedDateTime? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        return try {
            val fmt = DateTimeFormatterBuilder()
                .appendValue(ChronoField.HOUR_OF_DAY, 1, 2, SignStyle.NOT_NEGATIVE)
                .appendLiteral(':')
                .appendValue(ChronoField.MINUTE_OF_HOUR, 2)
                .toFormatter()
            val now = ZonedDateTime.now()
            val lt = LocalTime.parse(s, fmt)
            var zdt = now.withHour(lt.hour).withMinute(lt.minute).withSecond(0).withNano(0)
            if (zdt.isBefore(now)) {
                val diff = Duration.between(now, zdt).toMinutes()
                if (diff < -5) { // 5 dakikadan fazla geçmişteyse
                    zdt = zdt.plusDays(1)
                }
            }
            zdt
        } catch (_: Exception) { null }
    }

    private fun formatGDistance(distance: String?): String {
        val formatted = distance?.toIntOrNull()?.let { d ->
            if (d > 0) if (d >= 1000) String.format("%.1f km", d / 1000.0) else "$d m" else ""
        } ?: "-"
        return formatted
    }

    private fun parseKmFromText(s: String?): Double {
        val t = s?.trim().orEmpty().lowercase()
        if (t.isBlank()) return 0.0
        return when {
            t.contains("km") -> t.replace("km", "").trim().replace(",", ".").toDoubleOrNull() ?: 0.0
            t.contains("m") -> (t.replace("m", "").trim().toDoubleOrNull() ?: 0.0) / 1000.0
            else -> t.replace(",", ".").toDoubleOrNull() ?: 0.0
        }
    }

    /** txt_hours / txt_minute of every app language ("s"/"dk", "h"/"min"). */
    private val durationUnits: List<Pair<String, String>> by lazy {
        LanguageChangeHelper().allLanguages.map { language ->
            val config = Configuration(MyApplication.instance.resources.configuration).apply { setLocale(Locale.forLanguageTag(language.code)) }
            val resources = MyApplication.instance.createConfigurationContext(config).resources
            resources.getString(R.string.txt_hours).lowercase() to resources.getString(R.string.txt_minute).lowercase()
        }.distinct()
    }

    private fun parseRemainingSecondsFromTotalTime(vmTime: String?): Long {
        val t = vmTime?.trim().orEmpty().lowercase()
        if (t.isBlank()) return 0L
        // Formats: "15 dk", "1 s" or "1 s 10 dk" in any app language: right after a language change the text may
        // still be in the previous one.
        for ((hours, minutes) in durationUnits) {
            val hourUnit = Pattern.quote(hours)
            val minuteUnit = Pattern.quote(minutes)
            val mFull = Pattern.compile("(\\d+)\\s*$hourUnit(?:\\s+(\\d+)\\s*$minuteUnit)?(?!\\p{L})").matcher(t)
            if (mFull.find()) {
                val h = mFull.group(1)?.toLongOrNull() ?: 0L
                val min = mFull.group(2)?.toLongOrNull() ?: 0L
                return h * 3600 + min * 60
            }
            val mMin = Pattern.compile("(\\d+)\\s*$minuteUnit(?!\\p{L})").matcher(t)
            if (mMin.find()) return (mMin.group(1)?.toLongOrNull() ?: 0L) * 60
        }
        return 0L
    }

    private fun buildCueWithTrafficSignIcon(cue: String, guidance: GatewayGuidance?): CharSequence {
        if (MapVMProvider.getSettings()?.roadSignCardEnabled?.value != true) return cue
        val alert = guidance?.alerts
            ?.firstOrNull { it.distance.isFinite() && it.distance in 0.0..70.0 }
            ?: return cue
        val icon = trafficSignCarIcon(alert.code) ?: return cue
        return SpannableStringBuilder(cue).apply {
            if (isNotEmpty()) append("  ")
            val start = length
            append(" ")
            setSpan(
                CarIconSpan.create(icon, CarIconSpan.ALIGN_CENTER),
                start,
                length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            if (alert.title.isNotBlank()) append(" ${alert.title}")
        }
    }

    // Levha görseli yoksa genel uyarı ikonu kullanılır.
    private fun trafficSignCarIcon(code: Int): CarIcon? {
        if (code < 0) return null
        if (trafficSignCueIconByCode.containsKey(code)) return trafficSignCueIconByCode[code]
        val icon = trafficSignPngBytesByCode()[code]
            ?.let(::decodeCroppedTrafficSignBitmap)
            ?.let(::scaleTrafficSignForCue)
            ?.let { bitmap -> CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build() }
            ?: CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.warning_vector)).build()
        trafficSignCueIconByCode[code] = icon
        return icon
    }

    private fun trafficSignPngBytesByCode(): Map<Int, ByteArray> {
        if (trafficSignZipIndexed) return trafficSignPngByCode
        trafficSignZipIndexed = true
        trafficSignPngByCode = runCatching {
            val index = mutableMapOf<Int, ByteArray>()
            carContext.assets.open(TRAFFIC_SIGN_ZIP_ASSET).use { assetStream ->
                ZipInputStream(assetStream.buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        try {
                            if (entry.isDirectory) continue
                            val code = trafficSignFileName
                                .matchEntire(entry.name.substringAfterLast('/'))
                                ?.groupValues
                                ?.getOrNull(1)
                                ?.toIntOrNull()
                                ?: continue
                            val svg = zip.readBytes().toString(Charsets.UTF_8)
                            val encodedPng = trafficSignPngData.find(svg)?.groupValues?.get(1) ?: continue
                            val pngBytes = runCatching { Base64.decode(encodedPng, Base64.DEFAULT) }
                                .getOrNull() ?: continue
                            index[code] = pngBytes
                        } finally {
                            zip.closeEntry()
                        }
                    }
                }
            }
            index
        }.getOrDefault(emptyMap())
        return trafficSignPngByCode
    }

    private fun decodeCroppedTrafficSignBitmap(png: ByteArray): Bitmap? = runCatching {
        val source = BitmapFactory.decodeByteArray(
            png,
            0,
            png.size,
            BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true
                inScaled = false
            }
        ) ?: return@runCatching null
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        var left = source.width
        var top = source.height
        var right = -1
        var bottom = -1
        pixels.forEachIndexed { index, pixel ->
            if (pixel ushr 24 != 0) {
                val x = index % source.width
                val y = index / source.width
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
        if (right < left || bottom < top) return@runCatching null
        left = (left - 1).coerceAtLeast(0)
        top = (top - 1).coerceAtLeast(0)
        right = (right + 1).coerceAtMost(source.width - 1)
        bottom = (bottom + 1).coerceAtMost(source.height - 1)
        val croppedWidth = right - left + 1
        val croppedHeight = bottom - top + 1
        if (croppedWidth == source.width && croppedHeight == source.height) {
            source
        } else {
            Bitmap.createBitmap(source, left, top, croppedWidth, croppedHeight)
        }
    }.getOrNull()

    private fun scaleTrafficSignForCue(source: Bitmap): Bitmap {
        val maxSizePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            80f,
            carContext.resources.displayMetrics
        ).toInt().coerceAtLeast(1)
        val maxDimension = maxOf(source.width, source.height).coerceAtLeast(1)
        val targetWidth = (source.width * maxSizePx / maxDimension).coerceAtLeast(1)
        val targetHeight = (source.height * maxSizePx / maxDimension).coerceAtLeast(1)
        return if (targetWidth == source.width && targetHeight == source.height) {
            source
        } else {
            Bitmap.createScaledBitmap(source, targetWidth, targetHeight, true)
        }
    }

    @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
    @SuppressLint("SuspiciousIndentation")
    override fun onGetTemplate(): Template {

        if (!hasLocationPermission()) {
            val requestAction = Action.Builder()
                .setTitle(carContext.getString(R.string.txt_aa_go_to_phone))
                .setOnClickListener {
                    if (!permissionRequestedOnce) {
                        permissionRequestedOnce = true
                        carContext.requestPermissions(
                            listOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        ) { _, _ ->
                            // When the user responds on the phone, re-render the template
                            screenManager.top.invalidate()
                        }
                    } else {
                        // try again (user may have changed it in Settings)
                        screenManager.top.invalidate()
                    }
                }
                .build()

            return androidx.car.app.model.MessageTemplate.Builder(
                carContext.getString(R.string.txt_set_location_permission)
            )
                .setHeader(
                    androidx.car.app.model.Header.Builder()
                        .setTitle(carContext.getString(R.string.app_name))
                        .setStartHeaderAction(Action.APP_ICON)
                        .build()
                )
                .addAction(requestAction)
                .build()
        }

        val isOfflineModeEnabled = sharedPreferencesManager?.getMapState("auto_download_map") == true
        if (isOfflineModeEnabled) {
            if (!offlineNoticeArmed) {
                offlineNoticeArmed = true
                offlineNoticeVisible = true
                offlineNoticeRunnable?.let { resetHandler.removeCallbacks(it) }
                offlineNoticeRunnable = Runnable {
                    offlineNoticeVisible = false
                    runCatching { AAMapControls.resumeAfterOffline() }
                    screenManager.top.invalidate()
                }
                resetHandler.postDelayed(offlineNoticeRunnable!!, 2000L)
            }
        } else {
            offlineNoticeArmed = false
            offlineNoticeVisible = false
            offlineNoticeRunnable?.let { resetHandler.removeCallbacks(it) }
            offlineNoticeRunnable = null
        }

        if (offlineNoticeVisible) {
            return androidx.car.app.model.MessageTemplate.Builder(
                carContext.getString(R.string.txt_android_auto_offline_mode_message)
            )
                .setHeader(
                    androidx.car.app.model.Header.Builder()
                        .setTitle(carContext.getString(R.string.app_name))
                        .setStartHeaderAction(Action.APP_ICON)
                        .build()
                )
                .build()
        }

        if (showResetScreen) {
            return androidx.car.app.model.MessageTemplate.Builder(
                carContext.getString(R.string.txt_android_auto_refreshing)
            )
                .setHeader(
                    androidx.car.app.model.Header.Builder()
                        .setTitle(carContext.getString(R.string.app_name))
                        .setStartHeaderAction(Action.APP_ICON)
                        .build()
                )
                .build()
        }

        val navigationManager = carContext.getCarService(NavigationManager::class.java)
        val usage = MapVMProvider.get()?.runtime?.navigationUsageAA
        if (!focusCallbacksSet) {
            AANavAudioFocus.setCallbacks(object : AANavAudioFocus.FocusCallbacks {
                override fun onFocusLoss() {
                    MapVMProvider.get()?.runtime?.navigationUsageAA?.handleAudioFocusLoss(fullLoss = true)
                }

                override fun onFocusLossTransient(canDuck: Boolean) {
                    MapVMProvider.get()?.runtime?.navigationUsageAA?.handleAudioFocusLossTransient(canDuck)
                }

                override fun onFocusGain(shouldResume: Boolean) {
                    MapVMProvider.get()?.runtime?.navigationUsageAA?.handleAudioFocusGain(shouldResume)
                }
            })
            focusCallbacksSet = true
        }


        runCatching { AAMapControls.bridge?.ensureBaseMapSafe() }


        if (!configListenerSet) {
            lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    MapVMProvider.get()?.updateCarMode(true)
                    LocationTrackingService.start(carContext)
                    // Ekrana gelince: AA tarafında sesli yönlendirmeyi kullanıcı ayarına göre uygula
                    runCatching {
                        val vm = MapVMProvider.get()
                        val settings = MapVMProvider.getSettings()
                        val enabled = settings?.let { VoiceGuidanceMode.isEnabled(it.voiceGuidanceMode.value) } ?: true
                        vm?.runtime?.navigationUsageAA?.applyVoiceGuidance(enabled)
                    }
                    runCatching { MapVMProvider.get()?.runtime?.navigationUsageAA?.handleForegroundState(true) }
                    runCatching { AAMapControls.restoreSpeedHud() }
                    if(LocationTrackingService.simulationMode){
                        MapVMProvider.get()?.runtime?.gpsLocationSourceAA?.stopLocationUpdates()
                    }
                }
                @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
                override fun onStop(owner: LifecycleOwner) {
                    // Host durdurmasının ardından onStop geldi: uygulama geçişi, rota korunur.
                    if (hostStopPending) {
                        hostStopPending = false
                        hostStopHandler.removeCallbacks(hostStopRunnable)
                    }
                    dismissBetterRouteOffer(rejectCandidate = true)
                    // Yalnız ekrandaki Alert kalkar; SDK uyarısı sürüyorsa sonraki güncellemede yeniden gösterilir.
                    hideTrafficEventAlert()
                    runCatching { navigationManager.navigationEnded() }
                    MapVMProvider.get()?.updateCarMode(false)
                    // AA kapandığında telefon tarafı yeniden seslendirsin (kullanıcı ayarına göre)
                    runCatching {
                        val enabled = MapVMProvider.getSettings()?.let { VoiceGuidanceMode.isEnabled(it.voiceGuidanceMode.value) } ?: true
                        MapVMProvider.get()?.runtime?.navigationUsage?.applyVoiceGuidance(enabled)
                    }
                    if (MapVMProvider.get()?.isRoutingStarted?.value != true) {
                        runCatching { LocationTrackingService.stop(carContext) }
                    }
                    navigationStarted = false
                    runCatching { AANavAudioFocus.abandon() }
                    runCatching { MapVMProvider.get()?.runtime?.navigationUsageAA?.handleForegroundState(false) }
                }
                @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
                override fun onDestroy(owner: LifecycleOwner) {
                    dismissBetterRouteOffer(rejectCandidate = false)
                    hideTrafficEventAlert()
                    runCatching { navigationManager.navigationEnded() }
                    runCatching { usage?.stopSimulation() }
                    navigationStarted = false
                    configListenerSet = false
                    focusCallbacksSet = false
                    AANavAudioFocus.setCallbacks(null)
                    runCatching { AANavAudioFocus.abandon() }

                    runCatching { MapVMProvider.get()?.runtime?.navigationUsageAA?.handleForegroundState(false) }
                }
            })

            configListenerSet = true
        }
        navigationManager.setNavigationManagerCallback(object : NavigationManagerCallback {
            @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
            override fun onStopNavigation() {
                if (lifecycle.currentState == Lifecycle.State.DESTROYED) {
                    cancelAAAndClear()
                    return
                }
                // Callback ana thread'e kuyruklandığı için onStop'tan sonra gelebilir: uygulama geçişi, rota korunur.
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                    navigationStarted = false
                    return
                }
                // Ekran görünür: ardından onStop gelirse uygulama geçişi, gelmezse Android Auto X'i.
                navigationStarted = false
                hostStopPending = true
                hostStopHandler.removeCallbacks(hostStopRunnable)
                hostStopHandler.postDelayed(hostStopRunnable, HOST_STOP_DECISION_DELAY_MILLIS)
            }

            @RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
            override fun onAutoDriveEnabled() {
                Log.i("AutoDriveSim", "🚗 AutoDrive tetiklendi")
                LocationTrackingService.simulationMode = true
                MapVMProvider.get()?.runtime?.gpsLocationSource?.stopLocationUpdates()
                val vm = MapVMProvider.get()
                usage?.simulateRoute(mapViewModel = vm, onStepChanged = {
                    onNavigationDataChanged() }
                )

            }
        })

        notifyPhoneAppSessionStarted()

        val vmNow = MapVMProvider.get()
        val isPedestrianMode = MapVMProvider.getSettings()?.vehicleType?.value == 2
        if (isPedestrianMode && (vmNow?.isRouteDisplayed?.value == true || isRoutingActive())) {
            val exitAction = Action.Builder()
                .setTitle(carContext.getString(R.string.txt_aa_exit_navigation))
                .setBackgroundColor(CarColor.BLUE)
                .setFlags(Action.FLAG_PRIMARY)
                .setOnClickListener { cancelAAAndClear() }
                .build()

            return androidx.car.app.model.MessageTemplate.Builder(
                carContext.getString(R.string.txt_aa_pedestrian_not_supported)
            )
                .setHeader(
                    Header.Builder()
                        .setTitle(carContext.getString(R.string.app_name))
                        .setStartHeaderAction(Action.APP_ICON)
                        .build()
                )
                .addAction(exitAction)
                .build()
        }
        val active = isRoutingActive()
        val routePreviewActive = usage?.hasRoutePreviewAA(vmNow) == true
        if (routePreviewActive) {
            AAMapControls.restoreRoutePreviewOverlay()
        }
        ensureRoutePreviewBackCallback()
        routePreviewBackCallback?.isEnabled = routePreviewActive && !active

        if (routePreviewActive && !active) {
            AAMapControls.bridge?.setHomeFollowViewportEnabled(false)
            return buildRoutePreviewTemplate()
        }

        val navigationState = updateNavigationState(active, isOfflineModeEnabled, navigationManager)
        val routingInfoToSet = navigationState.routingInfo
        val travelEstimateToSet = navigationState.travelEstimate

        val vm = MapVMProvider.get()

        val actionStripBuilder = ActionStrip.Builder()
        if (routePreviewActive) {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setIcon(createActionCarIcon(carContext, R.drawable.ic_cancel))
                    .setOnClickListener { cancelAAAndClear() }
                    .build()
            )
        } else if (isOfflineModeEnabled) {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setIcon(createActionCarIcon(carContext, R.drawable.wifi_off_))
                    .setTitle(carContext.getString(R.string.txt_offline_map))
                    .setOnClickListener {
                        androidx.car.app.CarToast.makeText(
                            carContext,
                            carContext.getString(R.string.txt_android_auto_offline_search_hint),
                            androidx.car.app.CarToast.LENGTH_SHORT
                        ).show()
                    }
                    .build()
            )
        } else if (!routePreviewActive) {
        actionStripBuilder.addAction(
            Action.Builder()
                .setIcon(createActionCarIcon(carContext, R.drawable.ic_search))
                .setOnClickListener {
                    MapVMProvider.get()?.let { vm ->
                        prepareAndroidAutoPoiViewport(vm)
                    }

                    screenManager.push(AASearchScreen(carContext))
                }
                .build()
        )
    }
        if (active && !routePreviewActive) {
            val voiceEnabled = MapVMProvider.getSettings()?.let {
                VoiceGuidanceMode.isEnabled(it.voiceGuidanceMode.value)
            } ?: true
            actionStripBuilder.addAction(
                Action.Builder()
                    .setIcon(createActionCarIcon(carContext, if (voiceEnabled) R.drawable.ic_sound_on else R.drawable.ic_sound_off))
                    .setOnClickListener {
                        val settings = MapVMProvider.getSettings() ?: return@setOnClickListener
                        val vm = MapVMProvider.get() ?: return@setOnClickListener
                        toggleVoiceGuidanceSetting(settings, vm)
                        invalidate()
                    }
                    .build()
            )
            // Durum bildir
            actionStripBuilder.addAction(createMapButton(R.drawable.ic_traffic_report) { openIncidentReportScreen() })
            actionStripBuilder.addAction(
                Action.Builder()
                    .setIcon(createActionCarIcon(carContext, R.drawable.ic_cancel))
                    .setOnClickListener { cancelAAAndClear() }
                    .build()
            )
        } else if (!routePreviewActive) {
            // Home actions: location and settings. Route history lives in the home panel.
            actionStripBuilder
                .addAction(createMapButton(R.drawable.ic_from) {
                    val vm = MapVMProvider.get() ?: return@createMapButton
                    val settingsVm = MapVMProvider.getSettings() ?: return@createMapButton
                    prepareAndroidAutoPoiViewport(vm)
                    screenManager.push(
                        AAPoiPickerScreen(
                            carContext = carContext,
                            mapViewModel = vm,
                            mapSettingsViewModel = settingsVm,
                            fetchPoiResults = ::fetchPoiResultsAA
                        )
                    )
                })
                .addAction(
                    createMapButton(R.drawable.ic_settings) {
                        screenManager.push(AANavigationSettingsScreen(carContext))
                    }
                )
        }

        // Durum Bildir paneli yalnız aktif navigasyonda açık kalır.
        if (incidentPanel != null && (!active || routePreviewActive)) clearIncidentPanel()
        if (!active || routePreviewActive) {
            pendingBetterRouteOffer = null
            alertsHeldForIncidentPanel = false
        }

        val isHomeTemplate = !active && carContext.carAppApiLevel >= 7

        val mapActionStripBuilder = ActionStrip.Builder()
            .addAction(createMapButton(R.drawable.ic_plus) { AAMapControls.zoomIn(1f) })
            .addAction(createMapButton(R.drawable.ic_minus) { AAMapControls.zoomOut(1f) })
            .addAction(createMapButton(R.drawable.aanavigation_small) {
                MapVMProvider.get()?.runtime?.aaFollowMyLocation = true
                AAMapControls.recenter()
            })

        if (isHomeTemplate) {
            mapActionStripBuilder.addAction(Action.PAN)
        }
        val mapActionStrip = mapActionStripBuilder.build()

        if (isHomeTemplate) {
            AAMapControls.bridge?.setHomeFollowViewportEnabled(true)
            return buildHomeTemplate(
                actionStrip = actionStripBuilder.build(),
                mapActionStrip = mapActionStrip
            )
        }

        AAMapControls.bridge?.setHomeFollowViewportEnabled(false)

        incidentPanel?.let { panel -> return buildIncidentPanelTemplate(panel, mapActionStrip) }

        // Bekleyen Alert'ler bu template host'a ulaştıktan sonra gösterilir.
        if (!alertResumeScheduled && (alertsHeldForIncidentPanel || pendingBetterRouteOffer != null)) {
            alertResumeScheduled = true
            resetHandler.postDelayed(::resumeAlertsAfterIncidentPanel, alertResumeDelayMillis)
        }

        val template = NavigationTemplate.Builder()
            .apply { routingInfoToSet?.let { setNavigationInfo(it) } }
            .apply { travelEstimateToSet?.let { setDestinationTravelEstimate(it) } }
            .apply { setActionStrip(actionStripBuilder.build()) }
            .setMapActionStrip(mapActionStrip)
            .build()

        return template
    }

    private class NavigationState(val routingInfo: RoutingInfo?, val travelEstimate: TravelEstimate?)

    private fun updateNavigationState(
        active: Boolean,
        isOfflineModeEnabled: Boolean,
        navigationManager: NavigationManager
    ): NavigationState {
        val tripBuilder = Trip.Builder()
        var routingInfoToSet: RoutingInfo? = null
        var travelEstimateToSet: TravelEstimate? = null

        if (active) {
            val vm = MapVMProvider.get()
            val totalKm = parseKmFromText(vm?.totalDistance?.value
                ?.takeIf { it.isNotBlank() } ?: AANavigationDataHolder.totalDistance)
            val guidance = if (isOfflineModeEnabled) null else AANavigationDataHolder.gatewayGuidance
            val currentDistance = guidance?.distanceToManeuver
                ?: AANavigationDataHolder.currentDistance.toDoubleOrNull()
            val currentMeters = currentDistance?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
            var corridorCardAttached = false
            var travelEstimateBuilder: TravelEstimate.Builder? = null

            // Prefer the phone's current ETA, then the AA snapshot, then remaining duration.
            val etaFromHolder = parseArrivalTimeOrNull(AANavigationDataHolder.arrivalTime)
            val etaFromVm = parseArrivalTimeOrNull(vm?.arrivalTime?.value)
            val eta = etaFromVm ?: etaFromHolder ?: run {
                val secs = parseRemainingSecondsFromTotalTime(vm?.totalTime?.value)
                if (secs > 0) ZonedDateTime.now().plusSeconds(secs) else null
            }
            if (!isOfflineModeEnabled && eta != null && totalKm > 0.0) {
                // Use the same rounded duration shown on the phone. Rebuilding it from
                // HH:mm loses seconds and can display a different minute count.
                val remainingSecondsRoundedUp = vm?.totalTime?.value
                    ?.takeIf { it.isNotBlank() }
                    ?.let { parseRemainingSecondsFromTotalTime(it) }
                    ?: max(60L, (ceil(Duration.between(ZonedDateTime.now(), eta).seconds / 60.0) * 60).toLong())
                travelEstimateBuilder = TravelEstimate.Builder(
                    Distance.create(totalKm, Distance.UNIT_KILOMETERS), eta
                ).setRemainingTimeSeconds(remainingSecondsRoundedUp)
            }

            val guidanceCommand = guidance?.maneuverCommand?.takeIf { it.isNotBlank() }
            val activeCommand = guidanceCommand
                ?: vm?.dynamicManifestCommand?.value.orEmpty().ifBlank { AANavigationDataHolder.currentCommandIcon }
            // Otoyol giriş/çıkış ikonunun tarafı yalnızca gateway manevrasından bilinir.
            val activeModifier = if (guidanceCommand != null) guidance?.modifier.orEmpty() else ""
            // The maneuver targets the upcoming road; current road is separate trip metadata.
            val nextRoad = guidance?.nextRoadName
                ?: (vm?.dynamicManifestText?.value ?: AANavigationDataHolder.currentCommand)
            val currentRoad = guidance?.currentRoadName.orEmpty()
            val cueText = nextRoad
            val iconRes = getIconForDirection(activeCommand, activeModifier).takeIf { it != 0 } ?: R.drawable.ic_vector
            val manifestText = getDirectionText(activeCommand)
            val cue = listOf(manifestText, cueText).filter { it.isNotBlank() }.joinToString(" · ")
            val cueWithTrafficSign = buildCueWithTrafficSignIcon(cue, guidance)

            val maneuver = Maneuver.Builder(getManeuverTypeForCommand(activeCommand))
                .setIcon(makeWhiteCarIcon(carContext, iconRes))
                .build()
            // Same cue, road, maneuver and real lane guidance for both steps; lane images are cached.
            fun guidanceStepBuilder(): Step.Builder = Step.Builder()
                .setCue(cueWithTrafficSign)
                .setRoad(nextRoad)
                .setManeuver(maneuver)
                .also { laneGuidanceRenderer.attach(it, guidance, carContext.isDarkMode) }
            // Trip (cluster, HUD, background surfaces): real lanes only, never the corridor strip.
            val tripStep = guidanceStepBuilder().build()
            // Main screen: speed-corridor strip in the lane-image slot, over the maneuver. During a corridor it
            // replaces the lane-arrow image there. (The junction-image slot hides the maneuver on Android Auto,
            // so the strip never goes there.)
            val stepBuilder = guidanceStepBuilder()
            val laneArrowsActive = autoLaneArrows(guidance).isNotEmpty()
            val corridorOnStep = AACorridorCardRenderer.attach(
                carContext,
                stepBuilder,
                com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementUi.corridorHud.value,
                hasLanes = laneArrowsActive
            )
            val step = stepBuilder.build()

            // Keep the host guidance panel visible while the first usable snapshot is pending.
            val waitingForGuidance = !isOfflineModeEnabled && (
                currentDistance == null || !currentDistance.isFinite() || currentDistance < 0.0 ||
                    (activeCommand.isBlank() && guidance == null))
            if (waitingForGuidance) {
                routingInfoToSet = RoutingInfo.Builder().setLoading(true).build()
            }
            if (!waitingForGuidance && currentMeters > 0) {

                val aaDistance = if (currentMeters >= 1000.0) {
                    // km formatı
                    Distance.create(currentMeters / 1000.0, Distance.UNIT_KILOMETERS)

                } else {
                    // 10 m adımlarına yuvarla
                    val rounded = ((currentMeters / 10).toInt() * 10)

                    if (rounded > 0) {
                        Distance.create(rounded.toDouble(), Distance.UNIT_METERS)
                    } else {
                        null   // 0 m görünmesin
                    }
                }

                if (aaDistance != null) {
                    routingInfoToSet = RoutingInfo.Builder()
                        .setCurrentStep(step, aaDistance)
                        .apply { signGuidanceRenderer.image(guidance)?.let { setJunctionImage(it) } }
                        .build()
                    corridorCardAttached = corridorOnStep
                }
            }
            AACorridorCardRenderer.visible = corridorCardAttached
            // Built after the routing info: the trip line carries the corridor only when the card is not shown.
            travelEstimateToSet = travelEstimateBuilder
                ?.apply { applyEnforcementTrip(this, showCorridor = !corridorCardAttached) }
                ?.build()

            if (!isOfflineModeEnabled) {
                travelEstimateToSet?.let { te ->
                    tripBuilder.addDestination(
                        Destination.Builder()
                            .setName(AANavigationDataHolder.endLocationName.ifBlank { carContext.getString(R.string.txt_aa_destination) })
                            .setAddress("İstanbul")
                            .setImage(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_vector)).build())
                            .build(),
                        te
                    )
                    tripBuilder.addStep(tripStep, te)
                }
            }

            tripBuilder.setCurrentRoad(currentRoad)
        }

        if (!active) AACorridorCardRenderer.visible = false
        val trip = if (active) tripBuilder.build() else Trip.Builder().build()
        runCatching {
            if (active) {
                // Navigasyon odağı başka uygulamadan geri alınmaz.
                if (hostStopPending || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@runCatching
                if (!navigationStarted) {
                    navigationManager.navigationStarted()
                    navigationStarted = true
                }
                navigationManager.updateTrip(trip)
            } else {
                if (navigationStarted) {
                    runCatching { navigationManager.navigationEnded() }
                    runCatching { AANavAudioFocus.abandon() }
                    navigationStarted = false
                }
                navigationManager.updateTrip(trip)
            }
        }
        return NavigationState(routingInfoToSet, travelEstimateToSet)
    }

    private fun buildHomeTemplate(
        actionStrip: ActionStrip,
        mapActionStrip: ActionStrip
    ): Template {
        val placesRow = Row.Builder()
            .setTitle(carContext.getString(R.string.txt_aa_my_places))
            .setImage(myPlacesCarIcon)
            .setOnClickListener {
                screenManager.push(AAMyPlacesScreen(carContext, sharedPreferencesManager))
            }
            .setBrowsable(true)
            .build()

        val routeHistoryRow = Row.Builder()
            .setTitle(carContext.getString(R.string.txt_aa_route_history))
            .setImage(routeHistoryCarIcon)
            .setOnClickListener {
                screenManager.push(AARouteHistoryScreen(carContext, sharedPreferencesManager))
            }
            .setBrowsable(true)
            .build()

        val contentTemplate = ListTemplate.Builder()
            .setHeader(
                Header.Builder()
                    .setStartHeaderAction(Action.APP_ICON)
                    .setTitle(carContext.getString(R.string.app_name))
                    .build()
            )
            .setSingleList(
                ItemList.Builder()
                    .addItem(placesRow)
                    .addItem(routeHistoryRow)
                    .build()
            )
            .build()

        val mapController = MapController.Builder()
            .setMapActionStrip(mapActionStrip)
            .setPanModeListener { isInPanMode ->
                if (isInPanMode) {
                    MapVMProvider.get()?.runtime?.mapViewAA?.isDeviceOrientationFocused = false
                    MapVMProvider.get()?.runtime?.aaFollowMyLocation = false
                }
            }
            .build()

        return MapWithContentTemplate.Builder()
            .setContentTemplate(contentTemplate)
            .setMapController(mapController)
            .setActionStrip(actionStrip)
            .build()
    }


    @SuppressLint("MissingPermission")
    private fun buildRoutePreviewTemplate(): Template {
        val vm = MapVMProvider.get()
        val settings = MapVMProvider.getSettings()
        if (vm != null && settings != null) {
            runCatching { vm.runtime.navigationUsageAA?.ensureRouteOptionsAA(settings) }
        }
        val options = AANavigationDataHolder.routeOptions.take(3)

        val header = androidx.car.app.model.Header.Builder()
            .setTitle(carContext.getString(R.string.txt_aa_routes_title))
            .setStartHeaderAction(Action.BACK)
            .build()


        val mapActionStrip = ActionStrip.Builder()
            .addAction(createMapButton(R.drawable.ic_plus) { AAMapControls.zoomIn(1f) })
            .addAction(createMapButton(R.drawable.ic_minus) { AAMapControls.zoomOut(1f) })
            .addAction(createMapButton(R.drawable.aanavigation_small) {
                AAMapControls.recenterRoutePreview()
            })
            .addAction(Action.PAN)
            .build()

        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setIcon(createActionCarIcon(carContext, R.drawable.ic_cancel))
                    .setOnClickListener { cancelAAAndClear() }
                    .build()
            )
            .build()

        if (options.isEmpty()) {
            return RoutePreviewNavigationTemplate.Builder()
                .setHeader(header)
                .setActionStrip(actionStrip)
                .setMapActionStrip(mapActionStrip)
                .setLoading(true)
                .build()
        }

        val selectedIndex = options.indexOfFirst { it.isSelected }.let { if (it < 0) 0 else it }

        val itemList = ItemList.Builder().apply {
            options.forEach { option ->
                addItem(
                    Row.Builder()
                        .setTitle(option.titleText)
                        .addText(buildRouteRowDetail(option))
                        .apply {
                            val toll = MapVMProvider.get()?.routeTolls?.state?.value?.alternatives?.getOrNull(option.index)
                            val tollText = com.basarsoft.connectedyolbil.screens.map.toll.routeTollSummaryText(carContext, toll)
                            val enforcement = com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementUi.routeSummaryLine(
                                carContext,
                                com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementController.currentEnforcement()?.snapshot,
                                option.index
                            )
                            // A row takes two lines: both share the second one.
                            val text = listOf(tollText, enforcement).filter { it.isNotBlank() }.joinToString(" · ")
                            if (text.isNotBlank()) addText(text)
                        }
                        .build()
                )
            }
            setSelectedIndex(selectedIndex)
            setOnSelectedListener { index ->
                val selVm = MapVMProvider.get() ?: return@setOnSelectedListener
                val selSettings = MapVMProvider.getSettings() ?: return@setOnSelectedListener
                val opt = AANavigationDataHolder.routeOptions.getOrNull(index) ?: return@setOnSelectedListener
                if (opt.isSelected) return@setOnSelectedListener
                runCatching { selVm.runtime.navigationUsageAA?.selectRouteByIndexAA(opt.index, selVm, selSettings) }
                runCatching { AAMapControls.fitSelectedRoutePreview(animated = true) }
            }
        }.build()

        val navigateAction = Action.Builder()
            .setTitle(carContext.getString(if (vm?.runtime?.navigationUsageAA?.isPreparingRoute?.value == true) R.string.txt_route_loading else R.string.txt_aa_lets_go))
            .setBackgroundColor(CarColor.GREEN)
            .setOnClickListener {
                val goVm = MapVMProvider.get() ?: return@setOnClickListener
                val goSettings = MapVMProvider.getSettings() ?: return@setOnClickListener
                goVm.viewModelScope.launch {
                    try {
                        if (goVm.isRoutingStarted.value) return@launch
                        val started = goVm.runtime.navigationUsageAA?.startNavigationAA(goVm, goSettings) == true
                        if (started) {
                            AANavigationDataHolder.markSpeedHudActive()
                            runCatching { AAMapControls.restoreSpeedHud() }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        android.util.Log.w("RouteDetails", "AA navigation could not start", error)
                        showMessageToast(com.basarsoft.connectedyolbil.R.string.txt_error_service_route)
                    } finally {
                        invalidate()
                    }
                }
                invalidate()
            }
            .build()

        return RoutePreviewNavigationTemplate.Builder()
            .setHeader(header)
            .setItemList(itemList)
            .setNavigateAction(navigateAction)
            .setActionStrip(actionStrip)
            .setMapActionStrip(mapActionStrip)
            .build()
    }


    private fun ensureRoutePreviewBackCallback() {
        if (routePreviewBackCallback != null) return
        val cb = object : androidx.activity.OnBackPressedCallback(false) {
            @SuppressLint("MissingPermission")
            override fun handleOnBackPressed() {
                runCatching { cancelAAAndClear() }
            }
        }
        routePreviewBackCallback = cb
        runCatching { carContext.onBackPressedDispatcher.addCallback(this, cb) }
    }

    private fun buildRouteRowDetail(option: AARouteOption): CharSequence {
        val ssb = android.text.SpannableStringBuilder()

        val durationStart = ssb.length
        ssb.append("\u2007")
        ssb.setSpan(
            DurationSpan.create(option.durationSeconds.coerceAtLeast(0L)),
            durationStart,
            ssb.length,
            android.text.Spanned.SPAN_INCLUSIVE_EXCLUSIVE
        )

        ssb.append("  ·  ")

        val meters = option.distanceMeters.coerceAtLeast(0.0)
        val distance = if (meters >= 1000.0) {
            Distance.create(meters / 1000.0, Distance.UNIT_KILOMETERS)
        } else {
            Distance.create(meters, Distance.UNIT_METERS)
        }
        val distanceStart = ssb.length
        ssb.append("\u2007")
        ssb.setSpan(
            DistanceSpan.create(distance),
            distanceStart,
            ssb.length,
            android.text.Spanned.SPAN_INCLUSIVE_EXCLUSIVE
        )

        return ssb
    }

    private fun openIncidentReportScreen() {
        val onTypeSelected: (IncidentType) -> Unit = ::submitIncidentReport

        if (carContext.carAppApiLevel < 7) {
            screenManager.push(AAIncidentReportScreen(carContext, onTypeSelected))
            return
        }

        alertsHeldForIncidentPanel = true
        suspendTrafficAlertForBetterRoute()
        activeBetterRouteAlertId?.let { deferActiveBetterRouteOffer(it) }
        // Ekran değişmez (onStop gelmez): navigasyon ve seslendirme sürer.
        incidentPanel = AAIncidentReportPanel(
            carContext = carContext,
            onTypeSelected = onTypeSelected,
            onClose = ::closeIncidentPanel,
            onContentChanged = {
                // Panel içi işlem otomatik kapanmayı erteler.
                restartIncidentPanelAutoClose()
                invalidate()
            }
        )
        ensureIncidentPanelBackCallback().isEnabled = true
        restartIncidentPanelAutoClose()
        invalidate()
    }

    /**
     * Periyodik navigasyon güncellemesi. Panel açıkken template yerine yalnız trip güncellenir:
     * her yeni template paneli baştan çizip kaydırmayı sıfırlıyordu.
     */
    fun onNavigationDataChanged() {
        if (incidentPanel == null) {
            invalidate()
            return
        }
        resetHandler.post {
            if (incidentPanel == null || !isRoutingActive()) {
                invalidate()
                return@post
            }
            val isOfflineModeEnabled = sharedPreferencesManager?.getMapState("auto_download_map") == true
            runCatching {
                updateNavigationState(
                    active = true,
                    isOfflineModeEnabled = isOfflineModeEnabled,
                    navigationManager = carContext.getCarService(NavigationManager::class.java)
                )
            }.onFailure { Log.w("AANavigationScreen", "Trip update while incident panel open failed", it) }
        }
    }

    private fun alertsHeldByIncidentFlow(): Boolean =
        incidentPanel != null || alertsHeldForIncidentPanel

    private fun resumeAlertsAfterIncidentPanel() {
        alertResumeScheduled = false
        if (incidentPanel != null) return
        alertsHeldForIncidentPanel = false
        if (!isRoutingActive()) {
            pendingBetterRouteOffer = null
            return
        }
        showPendingAlerts()
    }

    /** Bekleyenleri tek tek gösterir: önce rota teklifi, sonra trafik uyarısı. */
    private fun showPendingAlerts() {
        if (incidentPanel != null || alertsHeldForIncidentPanel || !isRoutingActive()) return
        if (activeBetterRouteAlertId != null) return

        pendingBetterRouteOffer?.let { offer ->
            pendingBetterRouteOffer = null
            val usage = MapVMProvider.get()?.runtime?.navigationUsageAA
            val ageMs = android.os.SystemClock.elapsedRealtime() - offer.deferredAtMs
            if (ageMs > BETTER_ROUTE_OFFER_TIMEOUT_MILLIS) {
                // Eskimiş teklif reddedilir.
                usage?.dismissBetterRoute()
            } else {
                reshowingBetterRouteDeferredAtMs = offer.deferredAtMs
                val shown = try {
                    showBetterRouteOffer(offer.savingsSeconds, offer.distanceText, offer.durationText)
                } finally {
                    reshowingBetterRouteDeferredAtMs = 0L
                }
                if (shown) return
                usage?.dismissBetterRoute()
            }
        }
        showPendingTrafficAlert()
    }

    /** Telefondaki gönderimle aynı SDK çağrısı ve mesajlar; gönderim sürerken gelen seçim yok sayılır. */
    private fun submitIncidentReport(type: IncidentType) {
        if (incidentReportInFlight) {
            Log.d("AANavigationScreen", "Incident report ignored, previous report still sending: $type")
            return
        }
        incidentReportInFlight = true
        Log.d("AANavigationScreen", "Incident report sending: $type")
        lifecycleScope.launch {
            val result = try {
                TrafficEventsController.reportFromCar(type.sdkType)
            } finally {
                incidentReportInFlight = false
            }
            Log.d("AANavigationScreen", "Incident report result: $type -> $result")
            when (result) {
                TrafficEventsController.ReportResult.ACCEPTED ->
                    showMessageToast(R.string.msg_aa_incident_report_sent, androidx.car.app.CarToast.LENGTH_SHORT)
                TrafficEventsController.ReportResult.NO_LOCATION ->
                    showMessageToast(R.string.msg_incident_report_missing_location)
                TrafficEventsController.ReportResult.NO_ROAD ->
                    showMessageToast(R.string.msg_incident_report_no_road)
                TrafficEventsController.ReportResult.RATE_LIMITED ->
                    showMessageToast(R.string.msg_incident_report_rate_limited)
                TrafficEventsController.ReportResult.FAILED ->
                    showMessageToast(R.string.msg_incident_report_failed)
            }
        }
    }

    private fun closeIncidentPanel() {
        if (incidentPanel == null) return
        clearIncidentPanel()
        invalidate()
    }

    private fun clearIncidentPanel() {
        incidentPanel = null
        incidentPanelBackCallback?.isEnabled = false
        resetHandler.removeCallbacks(incidentPanelAutoCloseRunnable)
    }

    private fun restartIncidentPanelAutoClose() {
        resetHandler.removeCallbacks(incidentPanelAutoCloseRunnable)
        resetHandler.postDelayed(incidentPanelAutoCloseRunnable, incidentPanelAutoCloseMillis)
    }


    private fun ensureIncidentPanelBackCallback(): androidx.activity.OnBackPressedCallback {
        incidentPanelBackCallback?.let { return it }
        val callback = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                incidentPanel?.back()
            }
        }
        incidentPanelBackCallback = callback
        carContext.onBackPressedDispatcher.addCallback(this, callback)
        return callback
    }

    private fun buildIncidentPanelTemplate(panel: AAIncidentReportPanel, mapActionStrip: ActionStrip): Template {
        val mapController = MapController.Builder()
            .setMapActionStrip(mapActionStrip)
            .build()
        return MapWithContentTemplate.Builder()
            .setContentTemplate(panel.buildContent())
            .setMapController(mapController)
            .build()
    }

    private fun createMapButton(@DrawableRes resId: Int, onClick: () -> Unit): Action {
        return Action.Builder()
            .setIcon(createActionCarIcon(carContext, resId))
            .setOnClickListener { onClick() }
            .build()
    }

    private fun getManeuverTypeForCommand(command: String): Int {
        val c = command.uppercase()
        return when {
            c.contains("TURN_FAR_LEFT") || c.contains("TURN_SLIGHT_LEFT") ||
                    c.contains("SECOND_LEFT") || c.contains("THIRD_LEFT") ||
                    c.contains("CONTINUE_LEFT") -> Maneuver.TYPE_TURN_SLIGHT_LEFT
            c.contains("TURN_FAR_RIGHT") || c.contains("TURN_SLIGHT_RIGHT") ||
                    c.contains("SECOND_RIGHT") || c.contains("THIRD_RIGHT") ||
                    c.contains("CONTINUE_RIGHT") -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
            c.contains("TURN_LEFT_AT_THE_END_OF_ROAD") || c.contains("TURN_LEFT") -> Maneuver.TYPE_TURN_NORMAL_LEFT
            c.contains("TURN_RIGHT_AT_THE_END_OF_ROAD") || c.contains("TURN_RIGHT") -> Maneuver.TYPE_TURN_NORMAL_RIGHT
            c.contains("UTURN_RIGHT") || c.contains("U-TURN_RIGHT") -> Maneuver.TYPE_U_TURN_RIGHT
            c.contains("UTURN") || c.contains("U-TURN") -> Maneuver.TYPE_U_TURN_LEFT
            c.contains("ON_RAMP_SHARP_LEFT") -> Maneuver.TYPE_ON_RAMP_SHARP_LEFT
            c.contains("ON_RAMP_SHARP_RIGHT") -> Maneuver.TYPE_ON_RAMP_SHARP_RIGHT
            c.contains("ON_RAMP_SLIGHT_LEFT") -> Maneuver.TYPE_ON_RAMP_SLIGHT_LEFT
            c.contains("ON_RAMP_SLIGHT_RIGHT") -> Maneuver.TYPE_ON_RAMP_SLIGHT_RIGHT
            c.contains("ON_RAMP_NORMAL_LEFT") || c.contains("ON_RAMP_LEFT") -> Maneuver.TYPE_ON_RAMP_NORMAL_LEFT
            c.contains("ON_RAMP_NORMAL_RIGHT") || c.contains("ON_RAMP_RIGHT") -> Maneuver.TYPE_ON_RAMP_NORMAL_RIGHT
            c.contains("ON_RAMP_U_TURN_RIGHT") -> Maneuver.TYPE_ON_RAMP_U_TURN_RIGHT
            c.contains("ON_RAMP_U_TURN_LEFT") -> Maneuver.TYPE_ON_RAMP_U_TURN_LEFT
            c.contains("OFF_RAMP_SLIGHT_LEFT") -> Maneuver.TYPE_OFF_RAMP_SLIGHT_LEFT
            c.contains("OFF_RAMP_SLIGHT_RIGHT") -> Maneuver.TYPE_OFF_RAMP_SLIGHT_RIGHT
            c.contains("OFF_RAMP_NORMAL_LEFT") || c.contains("OFF_RAMP_LEFT") -> Maneuver.TYPE_OFF_RAMP_NORMAL_LEFT
            c.contains("OFF_RAMP_NORMAL_RIGHT") || c.contains("OFF_RAMP_RIGHT") -> Maneuver.TYPE_OFF_RAMP_NORMAL_RIGHT
            c.contains("FORK_LEFT") -> Maneuver.TYPE_FORK_LEFT
            c.contains("FORK_RIGHT") -> Maneuver.TYPE_FORK_RIGHT
            c.contains("MERGE_LEFT") -> Maneuver.TYPE_MERGE_LEFT
            c.contains("MERGE_RIGHT") -> Maneuver.TYPE_MERGE_RIGHT
            c.contains("MERGE") -> Maneuver.TYPE_MERGE_SIDE_UNSPECIFIED
            c.contains("ROUNDABOUT") && c.contains("EXIT") -> Maneuver.TYPE_ROUNDABOUT_EXIT_CCW
            c.contains("ROUNDABOUT") -> Maneuver.TYPE_ROUNDABOUT_ENTER_CCW
            c.contains("GO_STRAIGHT") || c.contains("STRAIGHT") -> Maneuver.TYPE_STRAIGHT
            c.contains("FERRY_TRAIN_RIGHT") -> Maneuver.TYPE_FERRY_TRAIN_RIGHT
            c.contains("FERRY_TRAIN_LEFT") -> Maneuver.TYPE_FERRY_TRAIN_LEFT
            c.contains("FERRY_TRAIN") -> Maneuver.TYPE_FERRY_TRAIN
            c.contains("FERRY_BOAT_RIGHT") -> Maneuver.TYPE_FERRY_BOAT_RIGHT
            c.contains("FERRY_BOAT_LEFT") -> Maneuver.TYPE_FERRY_BOAT_LEFT
            c.contains("FERRY") -> Maneuver.TYPE_FERRY_BOAT
            c.contains("REACHED_YOUR_DESTINATION") || c.contains("DESTINATION_RIGHT") -> Maneuver.TYPE_DESTINATION_RIGHT
            c.contains("DESTINATION_LEFT") -> Maneuver.TYPE_DESTINATION_LEFT
            c.contains("DESTINATION_STRAIGHT") || c.contains("WILL_REACH_YOUR_DESTINATION") -> Maneuver.TYPE_DESTINATION_STRAIGHT
            c.contains("DESTINATION") -> Maneuver.TYPE_DESTINATION
            else -> Maneuver.TYPE_UNKNOWN
        }
    }

    fun makeWhiteCarIcon(carContext: CarContext, @DrawableRes resId: Int): CarIcon {
        val drawable = AppCompatResources.getDrawable(carContext, resId)!!.mutate()
        DrawableCompat.setTint(drawable, Color.WHITE)

        val sizePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 128f, carContext.resources.displayMetrics
        ).toInt()
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build()
    }

    private fun notifyPhoneAppSessionStarted() {
        val intent = Intent("com.basarsoft.connectedyolbil.AA_SESSION_START").apply { `package` = carContext.packageName }
        carContext.sendBroadcast(intent)
    }

    fun showTransientReset() {
        showResetScreen = true
        resetHandler.removeCallbacksAndMessages(null)
        invalidate()
        resetHandler.postDelayed({
            showResetScreen = false
            invalidate()
        }, 2000)
    }
}
