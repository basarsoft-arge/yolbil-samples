package com.basarsoft.connectedyolbil.traffic

// Trafik olaylarının ekranda gösterilen adları ve önem renkleri.

import androidx.annotation.StringRes
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.yolbil.traffic.TrafficEvent

object TrafficEventLabels {

    /** Bildirim tipleri durum bildirimi ekranıyla aynı adları kullanır. */
    @StringRes
    fun titleRes(event: TrafficEvent): Int = when (event.family) {
        "closure" -> R.string.traffic_event_road_closure
        "anomaly" -> R.string.incident_slowdown
        else -> IncidentType.fromTypeName(event.type)?.titleRes ?: R.string.txt_incident_sheet_title
    }

    /** Önemi yanıttan okunur; tipten türetilmez. */
    fun severityColor(severity: String): Int = when (severity) {
        "high" -> 0xFFD32F2F.toInt()
        "medium" -> 0xFFF57C00.toInt()
        else -> 0xFFFBC02D.toInt()
    }
}
