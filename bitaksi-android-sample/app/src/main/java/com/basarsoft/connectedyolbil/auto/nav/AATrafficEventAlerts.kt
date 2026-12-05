package com.basarsoft.connectedyolbil.auto.nav

// Android Auto'da trafik olayı uyarıları. Telefonda SDK'nın TrafficEventPopups'ı bir View kartı açar;
// AA'da View olmadığından aynı uyarılar SDK'nın alt seviye dinleyicisinden (TrafficEventAlertListener)
// alınır ve AANavigationScreen'de "daha hızlı rota" teklifi gibi Alert template'iyle gösterilir.
// Oy ve kapatma kararları yine SDK'ya (voteTrafficEventAlert / dismissTrafficEventAlert) iletilir.

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.car.app.CarToast
import com.basarsoft.connectedyolbil.auto.service.AACarAppService
import com.basarsoft.connectedyolbil.traffic.TrafficAlertContent
import com.basarsoft.connectedyolbil.traffic.TrafficEventsController
import com.basarsoft.yolbil.navigation.TrafficEventAlert
import com.basarsoft.yolbil.navigation.TrafficEventAlertListener
import com.basarsoft.yolbil.navigation.YolbilNavigationBundle
import com.basarsoft.yolbil.traffic.TrafficEventReportResult

object AATrafficEventAlerts {

    private const val TAG = "AATrafficEvents"

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var bundle: YolbilNavigationBundle? = null

    // SWIG director nesnesi: GC'ye gitmesin diye alan olarak tutulur.
    // Callback'ler native thread'den gelebilir; uyarı nesnesi yalnız çağrı anında okunur, UI ana thread'de çizilir.
    private val listener = object : TrafficEventAlertListener() {
        override fun onAlertShown(alert: TrafficEventAlert) = publish(alert)

        override fun onAlertUpdated(alert: TrafficEventAlert) = publish(alert)

        override fun onAlertHidden() {
            mainHandler.post { AACarAppService.currentScreen?.hideTrafficEventAlert() }
        }

        override fun onVoteResult(result: TrafficEventReportResult) {
            val messageRes = TrafficEventsController.voteMessage(result.outcome)
            mainHandler.post {
                AACarAppService.currentScreen?.showMessageToast(messageRes, CarToast.LENGTH_SHORT)
            }
        }
    }

    /** Yeni AA navigasyon bundle'ı: SDK'nın varsayılan balonları açılır, uyarı dinleyicisi bu bundle'a verilir. */
    fun bind(navigationBundle: YolbilNavigationBundle) {
        if (bundle === navigationBundle) return
        bundle?.let { previous -> unbind(previous) }
        bundle = navigationBundle
        runCatching {
            navigationBundle.setTrafficEventDefaultAlertPolicy(TrafficEventsController.createAlertPolicy())
            navigationBundle.setTrafficEventPopupsEnabled(true)
            navigationBundle.setTrafficEventAlertListener(listener)
        }.onFailure { Log.w(TAG, "Trafik olayı dinleyicisi bağlanamadı", it) }
    }

    /** Bundle bırakılınca açık Alert da kapatılır (SDK'ya ayrıca kapatma bildirilmez). */
    fun unbind(navigationBundle: YolbilNavigationBundle?) {
        if (navigationBundle == null || bundle !== navigationBundle) return
        bundle = null
        runCatching { navigationBundle.setTrafficEventAlertListener(null) }
        mainHandler.post { AACarAppService.currentScreen?.hideTrafficEventAlert() }
    }

    /** "Hâlâ var mı?" cevabı; sonuç onVoteResult ile gelir. */
    fun vote(alertId: Long, stillThere: Boolean): Boolean {
        val target = bundle ?: return false
        return runCatching { target.voteTrafficEventAlert(alertId, stillThere) }
            .onFailure { Log.w(TAG, "Oy gönderilemedi id=$alertId", it) }
            .getOrDefault(false)
    }

    /** Kullanıcı kapattı ya da Alert süresi doldu: SDK bu olayı bir daha uyarmaz. */
    fun dismiss(alertId: Long) {
        val target = bundle ?: return
        runCatching { target.dismissTrafficEventAlert(alertId) }
            .onFailure { Log.w(TAG, "Uyarı kapatılamadı id=$alertId", it) }
    }

    private fun publish(alert: TrafficEventAlert) {
        val content = runCatching { TrafficAlertContent.of(alert) }
            .onFailure { Log.w(TAG, "Uyarı okunamadı", it) }
            .getOrNull() ?: return
        mainHandler.post { AACarAppService.currentScreen?.showTrafficEventAlert(content) }
    }
}
