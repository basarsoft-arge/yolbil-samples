package com.basarsoft.connectedyolbil.auto.service

// Android Auto car app service girisini saglayan servis sinifini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.util.Log
import androidx.car.app.CarAppService
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import com.basarsoft.connectedyolbil.auto.session.AACarSession
import com.basarsoft.connectedyolbil.auto.ui.AANavigationScreen
import com.basarsoft.connectedyolbil.service.LocationTrackingService
import com.basarsoft.connectedyolbil.auto.audio.AANavAudioFocus

class AACarAppService : CarAppService() {
    override fun onCreate() {
        super.onCreate()
        // AA oturumu açılır açılmaz arka plan konum takibini başlat
        runCatching { LocationTrackingService.start(this) }
        // Auto, telefonda uygulama açılmadan da başlayabilir: SDK metinleri kayıtlı uygulama diliyle yüklenir.
        runCatching {
            val savedTag = com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager(this).getUserLanguage().orEmpty()
            com.basarsoft.connectedyolbil.support.locale.LocalizationManager.setLanguage(this, savedTag)
        }
        // Audio focus is requested only when navigation starts
    }
    override fun onCreateSession(): Session {
        return AACarSession()
    }

    override fun onDestroy() {
        // Köprüyü temizle ve simülasyonu güvenli kapat
        runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.bridge = null }
        runCatching { com.basarsoft.connectedyolbil.infrastructure.runtime.phone.PhoneMapRenderGate.setAndroidAutoActive(false) }
        runCatching { com.basarsoft.connectedyolbil.MapVMProvider.get()?.runtime?.navigationUsageAA?.stopSimulation() }
        val navigationContinues = runCatching {
            com.basarsoft.connectedyolbil.MapVMProvider.get()?.isRoutingStarted?.value == true
        }.getOrDefault(false)
        if (!navigationContinues) {
            runCatching { LocationTrackingService.stop(this) }
        }
        runCatching { AANavAudioFocus.abandon() }
        runCatching { com.basarsoft.connectedyolbil.MapVMProvider.get()?.runtime?.navigationUsageAA?.handleForegroundState(false) }
        Log.e("Konum Servisi", "Servis Durduruldu!")
        super.onDestroy()
    }

    override fun createHostValidator(): HostValidator {
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    }

    companion object Companion {
        var currentScreen: AANavigationScreen? = null
    }
}
