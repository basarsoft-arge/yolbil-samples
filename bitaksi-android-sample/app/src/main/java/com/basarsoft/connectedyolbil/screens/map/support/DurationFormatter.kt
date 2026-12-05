package com.basarsoft.connectedyolbil.screens.map.support

// Süreleri uygulama dilinde yazar: "18 dk", "2 s", "1 s 10 dk" (İngilizce "18 min", "2 h", "1 h 10 min").

import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import kotlin.math.ceil

/** Saat varsa dakika sıfırken yazılmaz. */
fun formatDurationMinutes(totalMinutes: Int): String {
    val minuteUnit = MyApplication.instance.getString(R.string.txt_minute)
    if (totalMinutes < 60) return "$totalMinutes $minuteUnit"
    val hours = "${totalMinutes / 60} ${MyApplication.instance.getString(R.string.txt_hours)}"
    val minutes = totalMinutes % 60
    return if (minutes == 0) hours else "$hours $minutes $minuteUnit"
}

/** Saniyeyi dakikaya yukarı yuvarlar; null sıfır sayılır. */
fun formatDurationSeconds(seconds: Double?): String = formatDurationMinutes(ceil((seconds ?: 0.0) / 60.0).toInt())
