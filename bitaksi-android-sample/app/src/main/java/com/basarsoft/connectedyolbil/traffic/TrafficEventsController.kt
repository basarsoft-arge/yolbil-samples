package com.basarsoft.connectedyolbil.traffic

// Trafik olaylarını uygulamaya bağlar. Hangi olayın, ne zaman uyarılacağına SDK karar verir
// (uyarı mesafesi, birleşen yavaşlamalar, kapatılan ve oylanan olaylar); uygulama kartını SDK'ya
// kaydeder (TrafficEventPopups), SDK'nın varsayılan harita balonlarını açar ve Durum Bildir
// ekranının bildirimini gönderir. Kart tasarımı: TrafficEventsUi.

import android.content.Context
import android.util.Log
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.runtime.mutableStateOf
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.yolbil.location.GPSLocationSource
import com.basarsoft.yolbil.location.Location
import com.basarsoft.yolbil.location.LocationListener
import com.basarsoft.yolbil.navigation.TrafficEventAlertPolicy
import com.basarsoft.yolbil.navigation.TrafficEventPopups
import com.basarsoft.yolbil.navigation.YolbilNavigationBundle
import com.basarsoft.yolbil.routing.NavigationResult
import com.basarsoft.yolbil.traffic.TrafficEventReportOutcome
import com.basarsoft.yolbil.traffic.TrafficEventService
import com.basarsoft.yolbil.traffic.TrafficEventType
import com.basarsoft.yolbil.traffic.TrafficRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object TrafficEventsController {

    /** Durum bildirimi sonucu (Durum Bildir ekranı). */
    enum class ReportResult { ACCEPTED, NO_LOCATION, NO_ROAD, RATE_LIMITED, FAILED }

    /** Tek seferlik kullanıcı mesajı (Toast); UI gösterince null'lar. */
    val message = mutableStateOf<String?>(null)

    private const val TAG = "TrafficEvents"

    private var appContext: Context? = null
    private var service: TrafficEventService? = null
    @Volatile private var lastLocation: Location? = null

    // Director nesnesi GC'ye gitmesin diye alan olarak tutulur.
    // Simülasyonun mock konumları da bu kaynaktan gelir; bildirimin ham konumu buradan alınır.
    private val locationListener = object : LocationListener() {
        override fun onLocationChange(location: Location) {
            lastLocation = location
        }
    }

    private var listenedSource: GPSLocationSource? = null
    private var activeRoute: () -> NavigationResult? = { null }

    // Android Auto'nun konum kaynağı ve rotası; telefonun kaynağı AA'da durdurulabildiği için ayrı.
    @Volatile private var lastCarLocation: Location? = null
    private val carLocationListener = object : LocationListener() {
        override fun onLocationChange(location: Location) {
            lastCarLocation = location
        }
    }
    private var listenedCarSource: GPSLocationSource? = null
    private var carActiveRoute: () -> NavigationResult? = { null }
    private var bundle: YolbilNavigationBundle? = null
    private var popupContainer: ViewGroup? = null
    private var popups: TrafficEventPopups? = null

    /**
     * activeRoute: navigasyon sürüyorsa seçili rota, yoksa null; SDK bildirimi bu rotaya oturtur.
     * Navigasyon uyarıları bind ile bundle'dan gelir.
     */
    fun attach(context: Context, gpsLocationSource: GPSLocationSource?, activeRoute: () -> NavigationResult?) {
        appContext = context.applicationContext
        if (service == null) service = TrafficEventService(BaseSettings.NAVIGATION_GATEWAY_BASE_URL)
        this.activeRoute = activeRoute
        if (gpsLocationSource != null && gpsLocationSource !== listenedSource) {
            listenedSource?.removeListener(locationListener)
            gpsLocationSource.addListener(locationListener)
            listenedSource = gpsLocationSource
        }
    }

    /** attach'in Android Auto karşılığı; telefonun kaynağını etkilemez, SDK servisi ortaktır. */
    fun attachCar(context: Context, gpsLocationSource: GPSLocationSource?, activeRoute: () -> NavigationResult?) {
        appContext = context.applicationContext
        if (service == null) service = TrafficEventService(BaseSettings.NAVIGATION_GATEWAY_BASE_URL)
        carActiveRoute = activeRoute
        if (gpsLocationSource != null && gpsLocationSource !== listenedCarSource) {
            listenedCarSource?.removeListener(carLocationListener)
            gpsLocationSource.addListener(carLocationListener)
            listenedCarSource = gpsLocationSource
        }
    }

    /** Yeni navigasyon bundle'ı: kart ve balon tasarımları bu bundle'a verilir. */
    fun bind(navigationBundle: YolbilNavigationBundle) {
        if (bundle === navigationBundle) return
        bundle = navigationBundle
        navigationBundle.setTrafficEventDefaultAlertPolicy(createAlertPolicy())
        navigationBundle.setTrafficEventPopupsEnabled(true)
        rebuildPopups()
    }

    /** Bundle bırakılınca kart da bırakılır. */
    fun unbind() {
        bundle = null
        rebuildPopups()
    }

    /** Kartın açılacağı, haritanın üstündeki kap (TrafficEventsUi verir). */
    fun attachPopupContainer(container: ViewGroup?) {
        if (popupContainer === container) return
        popupContainer = container
        rebuildPopups()
    }

    /** Telefon ve Android Auto: 500 m kala uyar, 250 m kala sor, olay bitişini 100 m geçince kaldır. */
    internal fun createAlertPolicy(): TrafficEventAlertPolicy = TrafficEventAlertPolicy().apply {
        setAlertDistanceMeters(500.0)
        setVoteDistanceMeters(250.0)
        setCloseDistanceMeters(100.0)
    }

    // Ortak kart her türde açılır; SDK'nın her türe bir varsayılan balonu vardır.
    private fun rebuildPopups() {
        popups?.release()
        popups = null
        val target = bundle ?: return
        val container = popupContainer ?: return
        popups = TrafficEventPopups(container, target).apply {
            setDefaultPopup(TrafficAlertPopup(), createAlertPolicy())
            setVoteResultListener { result -> message.value = text(voteMessage(result.outcome)) }
        }
    }

    /**
     * Kullanıcının bulunduğu yolda yeni durum bildirir (Durum Bildir ekranı). Uygulama yalnız tipi ve
     * konumu verir; yola eşleme, yön, alanlar, yola oturtma ve tekrar deneme SDK'dadır.
     */
    suspend fun report(type: TrafficEventType): ReportResult =
        send(type, lastLocation, activeRoute, logPrefix = "report")

    /** report ile aynı gönderim; konum ve rota Android Auto'dan (attachCar). */
    suspend fun reportFromCar(type: TrafficEventType): ReportResult =
        send(type, lastCarLocation, carActiveRoute, logPrefix = "report(AA)")

    private suspend fun send(
        type: TrafficEventType,
        lastKnownLocation: Location?,
        routeProvider: () -> NavigationResult?,
        logPrefix: String
    ): ReportResult {
        val sdk = service ?: return ReportResult.FAILED
        val location = lastKnownLocation ?: return ReportResult.NO_LOCATION
        val description = IncidentType.fromSdkType(type)?.let { text(it.titleRes) }.orEmpty()
        val route = routeProvider()?.let { TrafficRoute(it) }
        val result = runCatching {
            withContext(Dispatchers.IO) { sdk.reportAtLocation(type, location, description, route) }
        }.getOrNull()
        Log.i(TAG, "$logPrefix type=${type.swigValue()} -> ${result?.outcome} HTTP ${result?.httpStatusCode} ${result?.errorMessage}")
        return when (result?.outcome) {
            TrafficEventReportOutcome.TRAFFIC_EVENT_REPORT_ACCEPTED -> ReportResult.ACCEPTED
            TrafficEventReportOutcome.TRAFFIC_EVENT_REPORT_NO_ROAD -> ReportResult.NO_ROAD
            TrafficEventReportOutcome.TRAFFIC_EVENT_REPORT_RATE_LIMITED -> ReportResult.RATE_LIMITED
            else -> ReportResult.FAILED
        }
    }

    /** Oy sonucunun kullanıcı mesajı (telefon kartı ve Android Auto Alert'i ortak). */
    @StringRes
    internal fun voteMessage(outcome: TrafficEventReportOutcome?): Int = when (outcome) {
        TrafficEventReportOutcome.TRAFFIC_EVENT_REPORT_ACCEPTED -> R.string.msg_traffic_vote_sent
        TrafficEventReportOutcome.TRAFFIC_EVENT_REPORT_RATE_LIMITED -> R.string.msg_incident_report_rate_limited
        TrafficEventReportOutcome.TRAFFIC_EVENT_REPORT_NO_ROAD -> R.string.msg_incident_report_no_road
        else -> R.string.msg_incident_report_failed
    }

    private fun text(@StringRes res: Int): String = appContext?.getString(res).orEmpty()

    /**
     * SDK'nın rota olaylarını yenileme aralığı (navigasyon bundle'ına verilir). Rehber 1-2 dk önerir;
     * guest kotası dakikada 20 istek ve bildirimlerle ortak olduğundan SDK 30 sn'nin altını kabul etmez.
     */
    const val REFRESH_INTERVAL_SECONDS = 60
}
