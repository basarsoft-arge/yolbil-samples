package com.basarsoft.connectedyolbil.screens.map.support

// SDK sonuç nesnelerini uygulamanın kullandığı model nesnelerine dönüştüren yardımcıları içerir.

import android.annotation.SuppressLint
import com.basarsoft.yolbil.routing.NavigationResult
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.model.NavigationInfo
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class ConverterUtils {

    companion object{
        @SuppressLint("DefaultLocale")
        fun navigationConverter(result: NavigationResult, mapSettingsViewModel: com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel? = null): NavigationInfo {
            val navigationInfo = NavigationInfo()
            val timeInSeconds = result.totalTime
            val totalMinutesCeil = ceil(timeInSeconds / 60.0).toInt()
            val formattedTime: String
            val arrivalTime: LocalTime
            val currentTime = LocalTime.now()
            val distance = result.totalDistance
            val formattedDistance: String = if (distance < 1000) {
                "${distance.roundToInt()} m"
            } else {
                "${String.format("%.0f", distance / 1000)} km"
            }
            if (totalMinutesCeil < 60) {
                formattedTime = "${totalMinutesCeil} ${MyApplication.instance.getString(R.string.txt_minute)}"
                arrivalTime = currentTime.plusMinutes(totalMinutesCeil.toLong())
            } else {
                val hours = totalMinutesCeil / 60
                val minutes = totalMinutesCeil % 60
                formattedTime = "$hours ${MyApplication.instance.getString(R.string.txt_hours)} $minutes ${MyApplication.instance.getString(R.string.txt_minute)}"
                arrivalTime = currentTime.plusHours(hours.toLong()).plusMinutes(minutes.toLong())
            }

            val formattedArrivalTime = arrivalTime.format(DateTimeFormatter.ofPattern("HH:mm"))

            navigationInfo.time = formattedTime
            navigationInfo.arrivalTime = formattedArrivalTime
            navigationInfo.distance = formattedDistance

            if (mapSettingsViewModel != null) {
             }

            return navigationInfo
        }
    }
}
