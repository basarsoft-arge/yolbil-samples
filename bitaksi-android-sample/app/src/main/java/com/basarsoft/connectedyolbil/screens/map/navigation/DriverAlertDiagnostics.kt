package com.basarsoft.connectedyolbil.screens.map.navigation

import android.os.SystemClock
import android.util.Log
import com.basarsoft.connectedyolbil.BuildConfig
import com.basarsoft.yolbil.navigation.NavigationCommand

internal object DriverAlertDiagnostics {
    private val lastLoggedAt = mutableMapOf<DriverAlertConfigurer.Target, Long>()

    // Her hedef için 10 saniyede en fazla dört olay; ham yanıt ve kimlik bilgileri yazılmaz.
    @Synchronized
    fun logSnapshot(command: NavigationCommand, target: DriverAlertConfigurer.Target) {
        if (!BuildConfig.DEBUG) return
        val now = SystemClock.elapsedRealtime()
        val previous = lastLoggedAt[target]
        if (previous != null && now - previous < 10_000L) return
        lastLoggedAt[target] = now
        runCatching {
            val alerts = command.getAlerts()
            val count = alerts.size().toInt()
            Log.d("DriverAlerts", "target=$target snapshotCount=$count sampleCount=${minOf(count, 4)}")
            for (index in 0 until minOf(count, 4)) {
                val alert = alerts.get(index)
                if (!alert.isAvailable()) continue
                val code = if (alert.hasCode()) alert.getCode() else null
                val category = if (alert.hasCategory()) alert.getCategory() else null
                val name = if (alert.hasName()) safeText(alert.getName()) else null
                val value = if (alert.hasValue()) alert.getValue() else null
                val unit = if (alert.hasUnit()) safeText(alert.getUnit()) else null
                val remaining = if (alert.hasRemainingDistance()) alert.getRemainingDistance() else null
                val routeDistance = if (alert.hasRouteDistance()) alert.getRouteDistance() else null
                Log.d("DriverAlerts", "target=$target index=$index code=$code category=$category " +
                    "name=$name value=$value unit=$unit remainingDistance=$remaining routeDistance=$routeDistance")
            }
        }.onFailure { Log.w("DriverAlerts", "Uyarı snapshot'ı okunamadı") }
    }

    private fun safeText(value: String): String = value.take(80).map {
        if (it.isISOControl()) ' ' else it
    }.joinToString("")
}
