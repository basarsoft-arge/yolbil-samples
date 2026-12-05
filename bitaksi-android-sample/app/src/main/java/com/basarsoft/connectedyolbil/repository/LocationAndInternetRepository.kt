package com.basarsoft.connectedyolbil.repository

// Veri erisimi ve servis cagrilarini ust katmanlara sunan repository siniflarini icerir.

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.app.ActivityCompat
import com.basarsoft.connectedyolbil.receivers.LocationServiceReceiver
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await

class LocationAndInternetRepository(
    application: Application
) {
    private val context = application.applicationContext
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val fusedLocationClient =
        LocationServices.getFusedLocationProviderClient(application)

    private val _isLocationEnabled = MutableStateFlow(false)
    val isLocationEnabled: StateFlow<Boolean> = _isLocationEnabled

    private val _isInternetEnabled = MutableStateFlow(false)
    val isInternetEnabled: StateFlow<Boolean> = _isInternetEnabled

    private val locationReceiver = LocationServiceReceiver { isEnabled ->
        _isLocationEnabled.value = isEnabled
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            super.onAvailable(network)
            _isInternetEnabled.value = true
        }

        override fun onLost(network: Network) {
            super.onLost(network)
            _isInternetEnabled.value = false
        }
    }

    init {
        context.registerReceiver(
            locationReceiver,
            IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION)
        )
        connectivityManager.registerDefaultNetworkCallback(networkCallback)
        refreshLocationServices()
        refreshInternetConnection()
    }

    suspend fun fetchCurrentLocation(): android.location.Location? {
        val fineGranted = ActivityCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ActivityCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted && !coarseGranted) {
            return null
        }

        return runCatching { fusedLocationClient.lastLocation.await() }.getOrNull()
    }

    fun refreshLocationServices() {
        val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val isGpsEnabled = locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)
        val isNetworkEnabled = locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        _isLocationEnabled.value = isGpsEnabled || isNetworkEnabled
    }

    fun refreshInternetConnection() {
        val activeNetwork = connectivityManager.activeNetwork
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork)
        _isInternetEnabled.value =
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    fun clear() {
        runCatching { context.unregisterReceiver(locationReceiver) }
        runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
    }
}
