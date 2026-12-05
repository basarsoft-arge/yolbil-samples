package com.basarsoft.connectedyolbil.application

// Application sinifi olarak global baslatma ve uygulama container kurulumunu yonetir.

import android.app.Application
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.config.RemoteConfigManager
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.crashlytics.CrashlyticsReporter
import com.basarsoft.connectedyolbil.support.locale.LanguageChangeHelper
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.viewmodel.LocationAndInternetViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel

class MyApplication : Application() { // Global context erişimi için kullanılabilir.
    companion object {
        lateinit var instance: MyApplication
    }
    lateinit var appContainer: AppContainer
        private set

    val mapViewModel: MapViewModel
        get() = appContainer.mapViewModel

    val mapSettingsViewModel: MapSettingsViewModel
        get() = appContainer.mapSettingsViewModel

    val locationAndInternetViewModel: LocationAndInternetViewModel
        get() = appContainer.locationAndInternetViewModel

    override fun onCreate() {
        super.onCreate()

        CrashlyticsReporter.initialize()

        if (BaseSettings.USE_REMOTE_CONFIG) {
            RemoteConfigManager.load(BaseSettings.REMOTE_CONFIG_URL)
        }

        instance = this
        appContainer = AppContainer(this)
        val preferencesManager = SharedPreferencesManager(this)
        AppSession.setSharedPreferencesManager(preferencesManager)
        locationAndInternetViewModel.getCurrentLocation()
        MapVMProvider.configureFactories(
            mapFactory = { mapViewModel },
            settingsFactory = { mapSettingsViewModel }
        )

        val languageChangeHelper = LanguageChangeHelper()
        val language = preferencesManager.getUserLanguage(languageChangeHelper.getLanguageCode(this))
        languageChangeHelper.changeLanguage(this,language!!)
        mapSettingsViewModel.updateSystemLanguage(language)

    }

    override fun onTerminate() {
        appContainer.clear()
        super.onTerminate()
    }
}
