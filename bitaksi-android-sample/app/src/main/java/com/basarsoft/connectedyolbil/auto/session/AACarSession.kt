package com.basarsoft.connectedyolbil.auto.session

// Android Auto car session yasam dongusu ve ekran baglantilarini yonetir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.content.Intent
import android.content.res.Configuration
import androidx.car.app.AppManager
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.PhoneMapRenderGate
import com.basarsoft.connectedyolbil.auto.ui.AANavigationScreen
import com.basarsoft.connectedyolbil.auto.service.AACarAppService
import com.basarsoft.connectedyolbil.service.LocationTrackingService
import com.basarsoft.connectedyolbil.auto.render.AAYolbilBridge
import com.basarsoft.connectedyolbil.auto.ui.AASearchScreen
import com.basarsoft.yolbil.core.MapPos
import java.net.URLDecoder

class AACarSession : Session() {

    private val bridge by lazy { AAYolbilBridge(carContext) }
    private var isDark = false
    private var navScreen: AANavigationScreen? = null
    private var releaseObserverRegistered = false

    override fun onCreateScreen(intent: Intent): Screen {
        // HEADLESS init: VM & prefs & settings AA için garanti
        MapVMProvider.ensureForCar(carContext)
        SharedPreferencesManager.ensure(carContext)

        val appManager = carContext.getCarService(AppManager::class.java)
        appManager.setSurfaceCallback(bridge)
        AAMapControls.bridge = bridge
        if (!releaseObserverRegistered) {
            releaseObserverRegistered = true
            lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    PhoneMapRenderGate.setAndroidAutoActive(true)
                    runCatching { MapVMProvider.get()?.runtime?.navigationUsage?.bundle?.navigation?.setNarrator(null) }
                }

                override fun onStop(owner: LifecycleOwner) {
                    leaveAndroidAutoMap(releaseNavigation = false)
                }

                override fun onDestroy(owner: LifecycleOwner) {
                    leaveAndroidAutoMap(releaseNavigation = true)
                    bridge.release()
                    if (AAMapControls.bridge === bridge) {
                        AAMapControls.bridge = null
                    }
                    AACarAppService.currentScreen = null
                }
            })
        }

        LocationTrackingService.start(carContext)

        isDark = carContext.isDarkMode
        bridge.setHostDarkMode(isDark)

        // Headless başlangıçta ayarları shared'dan yükle
        MapVMProvider.getSettings()?.let { s ->
            val prefs = SharedPreferencesManager.get()
            // Aktif navigasyon varsa araç türü, rotanın kurulduğu profil olarak kalmalı;
            // kayıtlı seçim yalnızca navigasyon yokken uygulanır
            if (!isNavigationActive()) {
                s.updateTranslation(prefs.getVehicleSelection())
            }
            s.loadDangerousGoodsFromSharedPreferences()
        }

        val screen = AANavigationScreen(carContext).also {
            navScreen = it
            AACarAppService.currentScreen = it
        }

        // AA açılır açılmaz AA'ya öncelik ver; telefon foreground olarak işaretlenmesin
        runCatching {
            val changed = MapVMProvider.setPhoneForeground(false)
            if (changed) {
                AAMapControls.phoneForegroundChanged(false)
            }
        }

        handleNavigateIntent(intent)
        // Eğer dışarıdan bir sorgu pending ise arama ekranıyla aç
        MapVMProvider.get()?.runtime?.pendingAAInitialQuery?.let { q ->
            carContext.getCarService(ScreenManager::class.java).push(
                AASearchScreen(
                    carContext,
                    initialQuery = q
                )
            )
            MapVMProvider.get()?.runtime?.pendingAAInitialQuery = null
        }
        return screen
    }

    private fun isNavigationActive(): Boolean {
        val vm = MapVMProvider.get() ?: return false
        return vm.isRoutingStarted.value == true ||
            vm.runtime.navigationUsage?.isNavigationActive == true
    }

    private fun leaveAndroidAutoMap(releaseNavigation: Boolean) {
        val vm = MapVMProvider.get()
        if (vm?.currentSheet?.value == Enums.SheetType.SHEET_MANIFEST_LIST) {
            vm.updateCurrentSheetState(Enums.SheetType.NONE)
        }
        PhoneMapRenderGate.setAndroidAutoActive(false)
        val settingsVm = MapVMProvider.getSettings()
        if (vm != null && settingsVm != null) {
            continueAndroidAutoNavigationOnPhone(vm, settingsVm, releaseAndroidAuto = releaseNavigation)
        }
        if (vm?.isRoutingStarted?.value == true) {
            runCatching { LocationTrackingService.start(carContext.applicationContext) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        handleNavigateIntent(intent)
        carContext.getCarService(ScreenManager::class.java).top?.invalidate()
    }

    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        val newDark = carContext.isDarkMode
        if (newDark != isDark) {
            isDark = newDark
            bridge.setHostDarkMode(isDark)
            carContext.getCarService(ScreenManager::class.java).top?.invalidate()
        }
    }

    data class NavData(val query: String? = null, val lat: Double? = null, val lon: Double? = null)

    private fun handleNavigateIntent(intent: Intent) {
        val nav = parseNavFromIntent(intent) ?: return

        val vm = MapVMProvider.get() ?: return
        val settingsVm = MapVMProvider.getSettings() ?: return

        when {
            nav.query?.isNotBlank() == true -> {
                vm.updateSearchTextDestination(nav.query)          // ✅ kritik satır
                carContext.getCarService(ScreenManager::class.java)
                    .push(AASearchScreen(carContext, initialQuery = nav.query))
            }

            nav.lat != null && nav.lon != null -> {
                bridge.setRecenterTarget(MapPos(nav.lon!!, nav.lat!!))
                // vm.updateSearchTextDestination("${nav.lat},${nav.lon}")  // ❌ yazma
                carContext.getCarService(ScreenManager::class.java)
                    .push(AASearchScreen(carContext))
            }
        }
    }
    private fun parseNavFromIntent(i: Intent): NavData? {
        val u = i.data ?: return null
        return when (u.scheme) {

            // 🔹 Sesli komut / Assistant
            "google.navigation" -> {
                // Bazı durumlarda hierarchical olmayabiliyor
                val q = if (u.isHierarchical) u.getQueryParameter("q") else u.schemeSpecificPart
                parseQueryOrLatLon(q)
            }

            // 🔹 Harici linkler / WhatsApp paylaşımı
            "geo" -> {
                val ssp = u.schemeSpecificPart
                val base = ssp.substringBefore("?")
                val queryPart = ssp.substringAfter("?", "")
                val q = if (queryPart.startsWith("q=")) {
                    URLDecoder.decode(queryPart.removePrefix("q="), "UTF-8")
                } else null

                val ll = base.split(",")
                val lat = ll.getOrNull(0)?.toDoubleOrNull()
                val lon = ll.getOrNull(1)?.toDoubleOrNull()

                when {
                    // Eğer koordinat varsa, hem koordinatı hem adresi dön
                    lat != null && lon != null -> NavData(query = q, lat = lat, lon = lon)

                    // Eğer koordinat yok ama query varsa → arama olarak dön
                    else -> parseQueryOrLatLon(q)
                }
            }

            else -> null
        }
    }


    private fun parseQueryOrLatLon(q: String?): NavData? {
        val s = q?.trim().orEmpty()
        if (s.isBlank()) return null
        val parts = s.split(",")
        if (parts.size == 2) {
            val lat = parts[0].toDoubleOrNull()
            val lon = parts[1].toDoubleOrNull()
            if (lat != null && lon != null) return NavData(lat = lat, lon = lon)
        }
        return NavData(query = s)
    }
}
