package com.basarsoft.connectedyolbil.viewmodel

// Map disindaki genel ekranlar icin kullanilan ViewModel siniflarini icerir.

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.basarsoft.connectedyolbil.application.appContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@SuppressLint("StaticFieldLeak")
class LocationAndInternetViewModel(application: Application) : AndroidViewModel(application) {
    private val context = getApplication<Application>().applicationContext
    private val repository = context.appContainer.locationAndInternetRepository
    val isLocationEnabled: StateFlow<Boolean> = repository.isLocationEnabled
    val isInternetEnabled: StateFlow<Boolean> = repository.isInternetEnabled

    private val _location = MutableLiveData<android.location.Location?>()
    val location: LiveData<android.location.Location?> get() = _location

    fun getCurrentLocation() {
        viewModelScope.launch(Dispatchers.IO) {
            if (ActivityCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED &&
                ActivityCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                // İzin verilmediyse, LiveData'yı null olarak güncelle ve fonksiyonu bitir
                _location.postValue(null)
                return@launch
            }

            _location.postValue(repository.fetchCurrentLocation())
        }
    }
}
