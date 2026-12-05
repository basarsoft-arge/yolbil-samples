package com.basarsoft.connectedyolbil.core.location

// Konum izni, konum sağlayıcıları ve güncel lokasyon akışı için yardımcı işlevler sunar.

import android.Manifest
import android.content.pm.PackageManager
import android.location.Location
import android.os.Looper
import androidx.core.app.ActivityCompat
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.application.AppSession
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

class LocationUtils(private val activity: MainActivity, private var mapView: MapView) {

    private var fusedLocationClient: FusedLocationProviderClient = LocationServices.getFusedLocationProviderClient(activity)
    private lateinit var locationCallback: LocationCallback

    init {

        // Konum güncelleme callback'ini tanımlayın
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                for (location in locationResult.locations) {
                 //   handleNewLocation(location)
                }
            }
        }
    }

    fun startLocationUpdates() {
        if (ActivityCompat.checkSelfPermission(activity, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return
        }

        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10000) // 10 saniye aralık
            .setWaitForAccurateLocation(false) // Daha doğru bir konum için beklemek isteyip istemediğinizi ayarlayın
            .setMinUpdateIntervalMillis(5000) // En hızlı güncelleme 5 saniyede bir
            .build()

        fusedLocationClient.requestLocationUpdates(locationRequest, locationCallback, Looper.getMainLooper())
    }

    fun stopLocationUpdates() {
        fusedLocationClient.removeLocationUpdates(locationCallback)
    }

    private fun handleNewLocation(location: Location) {
        val latitude = location.latitude
        val longitude = location.longitude
        val mapPos = MapPos(longitude,latitude)
        if(AppSession.getLastKnowLocation() == null) // Uygulama ilk açıldığında konuma setliyor
            mapView.setFocusPos(mapPos,0f)
        AppSession.setLastKnowLocation(mapPos)
    }
}
