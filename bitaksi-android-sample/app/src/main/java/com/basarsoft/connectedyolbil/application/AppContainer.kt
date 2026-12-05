package com.basarsoft.connectedyolbil.application

// Uygulama seviyesindeki servisleri ve ViewModel bagimliliklarini olusturan ana container dosyasidir.

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.infrastructure.runtime.MapRuntimeController
import com.basarsoft.connectedyolbil.repository.LocationAndInternetRepository
import com.basarsoft.connectedyolbil.infrastructure.runtime.MapRuntimeCoordinator
import com.basarsoft.connectedyolbil.screens.map.logic.MapIncidentDelegate
import com.basarsoft.connectedyolbil.screens.map.logic.MapOfflineDelegate
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.traffic.TrafficEventsController
import com.basarsoft.connectedyolbil.viewmodel.LocationAndInternetViewModel

class AppContainer(
    private val application: Application
) {
    // Uygulama seviyesinde paylaşılan nesneleri tek yerden kurar.
    // Buradaki amaç Activity/Compose katmanının oluşturma detaylarını bilmemesidir.
    val appRuntimeState by lazy {
        AppRuntimeState()
    }
    val mapRuntimeController by lazy {
        MapRuntimeController()
    }
    val mapRuntimeCoordinator by lazy {
        MapRuntimeCoordinator(mapRuntimeController)
    }
    val mapOfflineDelegate by lazy {
        MapOfflineDelegate { isActive -> mapRuntimeCoordinator.updateOfflineMode(isActive) }
    }
    val mapIncidentDelegate by lazy {
        // Durum bildirimi SDK trafik olayı servisine gider (konum mock dahil kontrolcüden alınır).
        MapIncidentDelegate(sendReport = { type -> TrafficEventsController.report(type) })
    }

    private val appViewModelStore = ViewModelStore()
    private val appViewModelOwner = object : ViewModelStoreOwner {
        override val viewModelStore: ViewModelStore
            get() = appViewModelStore
    }
    private val preferencesManager by lazy {
        SharedPreferencesManager(application)
    }
    private val factory by lazy {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                // ViewModel bağımlılıkları burada açıkça bağlanır.
                // Yeni bağımlılık eklendiğinde ilk bakılacak yer burasıdır.
                return when {
                    modelClass.isAssignableFrom(MapViewModel::class.java) -> {
                        MapViewModel(
                            appContext = application.applicationContext,
                            preferences = preferencesManager,
                            runtimeController = mapRuntimeController,
                            runtimeCoordinator = mapRuntimeCoordinator,
                            offlineDelegate = mapOfflineDelegate,
                            incidentDelegate = mapIncidentDelegate
                        ) as T
                    }

                    modelClass.isAssignableFrom(MapSettingsViewModel::class.java) -> {
                        MapSettingsViewModel(
                            appContext = application.applicationContext,
                            prefs = preferencesManager
                        ) as T
                    }

                    modelClass.isAssignableFrom(LocationAndInternetViewModel::class.java) -> {
                        LocationAndInternetViewModel(application) as T
                    }

                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
    }
    private val provider by lazy {
        ViewModelProvider(appViewModelOwner, factory)
    }

    val locationAndInternetRepository by lazy {
        LocationAndInternetRepository(application)
    }

    val mapViewModel: MapViewModel by lazy {
        provider[MapViewModel::class.java]
    }

    val mapSettingsViewModel: MapSettingsViewModel by lazy {
        provider[MapSettingsViewModel::class.java]
    }

    val locationAndInternetViewModel: LocationAndInternetViewModel by lazy {
        provider[LocationAndInternetViewModel::class.java]
    }

    fun clear() {
        locationAndInternetRepository.clear()
        appViewModelStore.clear()
    }
}
