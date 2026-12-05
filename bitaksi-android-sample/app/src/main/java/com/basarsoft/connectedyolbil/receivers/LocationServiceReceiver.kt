package com.basarsoft.connectedyolbil.receivers

// Sistem veya servis kaynakli yayinlari dinleyen receiver siniflarini icerir.

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.LocationManager

class LocationServiceReceiver(private val onLocationServiceStateChanged: (Boolean) -> Unit) : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null) return

        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val isGpsEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        val isNetworkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)

        // Konum servisleri açık mı?
        val isLocationEnabled = isGpsEnabled || isNetworkEnabled
        onLocationServiceStateChanged(isLocationEnabled)
    }
}
