package com.basarsoft.connectedyolbil

// Uygulamanin ana Activity girisi ve ekranlar arasi temel koordinasyonu burada bulunur.

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.AppSession.Companion.setPendingDeepLink
import com.basarsoft.connectedyolbil.application.appContainer
import com.basarsoft.connectedyolbil.screens.map.navigation.applyVoiceGuidance
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode
import com.basarsoft.connectedyolbil.service.LocationTrackingService
import com.basarsoft.connectedyolbil.screens.map.MainScreen
import com.basarsoft.connectedyolbil.screens.splash.SplashScreen
import com.basarsoft.connectedyolbil.screens.splash.TutorialScreen
import com.basarsoft.connectedyolbil.ui.theme.YolbilConnectedTheme
import com.basarsoft.connectedyolbil.core.location.PermissionUtils
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.ui.components.PermissionBanner

class MainActivity : ComponentActivity() {
    private val appContainer by lazy { applicationContext.appContainer }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyLocaleAtStartup()

        enableEdgeToEdge()
        appContainer.appRuntimeState.setMainActivity(this)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // 📌 İlk açılışta gelen intent varsa işle
        handleDeepLinkIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDeepLinkIntent(intent)
    }

    private fun handleDeepLinkIntent(intent: Intent?) {
        intent?.extras?.let { extras ->
            val lat = extras.getDouble("deeplink_lat", Double.NaN)
            val lon = extras.getDouble("deeplink_lon", Double.NaN)
            val title = extras.getString("deeplink_title")

            val vm = appContainer.mapViewModel

            if (extras.getBoolean(LocationTrackingService.EXTRA_OPEN_NAVIGATION, false)) {
                vm.updateCurrentSheetState(com.basarsoft.connectedyolbil.constants.Enums.SheetType.NONE)
                vm.updateIsListVisibleState(false)
            }

            if (!lat.isNaN() && !lon.isNaN()) {
                // JNI erken çağrılmasını önlemek için sadece kuyruğa al; harita hazır olunca işlenecek
                 setPendingDeepLink(lat, lon, title)
            }

            val q = extras.getString("deeplink_query")
            if (!q.isNullOrBlank()) {
                vm?.runtime?.pendingAAInitialQuery = q
            }
        }
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

    }



    override fun onResume() {
        val carMode = appContainer.mapViewModel.isCarMode.value
        if (carMode) {
            // AA aktifken telefonu "foreground" sayma; AA canlı kalsın
            val changed = appContainer.appRuntimeState.setPhoneForeground(false)
            if (changed) {
                runCatching {AAMapControls.phoneForegroundChanged(false) }
            }
        } else {
            val changed = appContainer.appRuntimeState.setPhoneForeground(true)
            if (changed) {
                runCatching { AAMapControls.phoneForegroundChanged(true) }
            }
        }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handleDeepLinkIntent(intent)

        // MapView'in yaşam döngüsünü Compose/AndroidView yönetsin; manuel onResume çağırma

        // AA surface hâlâ valid ise mirror’ı yeniden başlat

        super.onResume()
        val hasPermission = PermissionUtils.checkRequiredPermissions(this)
        val permissionPrefs = getSharedPreferences("permission_prefs", Context.MODE_PRIVATE)
        val permissionDeniedCount = permissionPrefs.getInt("permission_denied_count", 0)
        // Show settings guidance after the user actively denies the dialog twice.
        val shouldShowPermissionBanner = !hasPermission && permissionDeniedCount >= 2
        setContent {
            if (hasPermission) {
                val navController = rememberNavController()
                NavHost(navController = navController, startDestination = "splash") {
                    composable("splash") {
                        YolbilConnectedTheme(appContainer.mapSettingsViewModel) {
                            SplashScreen(
                                navController = navController,
                                this@MainActivity,
                                appContainer.mapViewModel,
                                appContainer.mapSettingsViewModel
                            )
                        }
                    }
                    composable("tutorial") {
                        YolbilConnectedTheme(appContainer.mapSettingsViewModel) {
                            TutorialScreen(
                                navController = navController,
                                appContainer.mapSettingsViewModel
                            )
                        }
                    }
                    composable("main") {
                        YolbilConnectedTheme(appContainer.mapSettingsViewModel) {
                            MainScreen(
                                appContainer.mapViewModel,
                                this@MainActivity,
                                appContainer.locationAndInternetViewModel,
                                appContainer.mapSettingsViewModel
                            )
                        }
                    }
                }
            }
            else {
                YolbilConnectedTheme(appContainer.mapSettingsViewModel) {
                    if (shouldShowPermissionBanner) {
                        val bannerMessage = stringResource(R.string.permission_banner_settings_message)
                        Box(modifier = androidx.compose.ui.Modifier.fillMaxSize()) {
                            PermissionBanner(
                                visible = true,
                                message = bannerMessage,
                                topMarginDp = 32,
                                autoDismissMs = 0L,
                                showCloseButton = false
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        appContainer.appRuntimeState.setMainActivity(null)
        super.onDestroy()
        appContainer.mapRuntimeController.locationUtils?.stopLocationUpdates()
    }

    //  PiP Moduna geçme
    override fun onUserLeaveHint() {
        if (shouldEnterPiPMode()) {
            enterPictureInPictureMode(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9)) // 16:9 oran
                    .build()
            )
        }
        super.onUserLeaveHint()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode)
        appContainer.mapViewModel.updatePipMode(isInPictureInPictureMode)
    }


    //PiP moduna geçilip geçilmeyeceğine karar veren yardımcı fonksiyon
    private fun shouldEnterPiPMode(): Boolean {
        val mapViewModel = appContainer.mapViewModel
        // AA ekranı başka bir uygulamanın arkasına geçtiğinde isCarMode geçici
        // olarak false olabildiği için aktif AA session'ini bridge ile de kontrol et.
        val androidAutoActive = mapViewModel.isCarMode.value || AAMapControls.bridge != null
        return mapViewModel.isRoutingStarted.value && !androidAutoActive
    }

    override fun onPause() {
        super.onPause()
        val changed = appContainer.appRuntimeState.setPhoneForeground(false)
        if (changed) {
            runCatching {AAMapControls.phoneForegroundChanged(false) }
        }
        // MapView'in yaşam döngüsünü Compose/AndroidView yönetsin; manuel onPause çağırma
    }

    override fun onStart() {
        super.onStart()
        val carMode = appContainer.mapViewModel.isCarMode.value
        if (carMode) {
            val changed = appContainer.appRuntimeState.setPhoneForeground(false)
            if (changed) {
                runCatching {AAMapControls.phoneForegroundChanged(false) }
            }
        } else {
            val changed = appContainer.appRuntimeState.setPhoneForeground(true)
            if (changed) {
                runCatching {AAMapControls.phoneForegroundChanged(true) }
            }
        }
        // Ekrana gelince: telefon tarafı sesli yönlendirmeyi kullanıcı ayarına göre uygula
        runCatching {
            val enabled = VoiceGuidanceMode.isEnabled(appContainer.mapSettingsViewModel.voiceGuidanceMode.value)
            appContainer.mapRuntimeController.navigationUsage?.applyVoiceGuidance(enabled)
        }
    }

    override fun onStop() {
        super.onStop()
        val changed = appContainer.appRuntimeState.setPhoneForeground(false)
        if (changed) {
            runCatching { AAMapControls.phoneForegroundChanged(false) }
        }
        // Arka plana alınca: telefon tarafında sesli yönlendirmeyi kapat
        runCatching { appContainer.mapRuntimeController.navigationUsage?.applyVoiceGuidance(false) }
    }

    private fun applyLocaleAtStartup() {
        // SharedPreferences'tan dil kodunu al (ör. "tr", "en", "tr-TR")
        val sp = com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager(this)
        val savedTag = sp.getUserLanguage().orEmpty()
        // SDK metinleri uygulama diliyle aynı dilde (boşsa cihaz dili).
        com.basarsoft.connectedyolbil.support.locale.LocalizationManager.setLanguage(this, savedTag)
        if (savedTag.isBlank()) return

        val norm = savedTag.trim().replace('_', '-')       // "tr_TR" → "tr-TR"
        val locale = java.util.Locale.forLanguageTag(norm)

        // 0) Varsayılan Locale
        java.util.Locale.setDefault(locale)

        // 1) Android 13+ (API 33) per-app language
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val lm = getSystemService(android.app.LocaleManager::class.java)
            lm?.applicationLocales = android.os.LocaleList.forLanguageTags(norm)
        }

        // 2) Legacy & bazı OEM'ler — hem Activity hem Application resources güncelle
        fun updateRes(res: android.content.res.Resources) {
            val cfg = android.content.res.Configuration(res.configuration).apply {
                if (android.os.Build.VERSION.SDK_INT >= 24) {
                    setLocales(android.os.LocaleList(locale))
                } else {
                    @Suppress("DEPRECATION")
                    setLocale(locale)
                }
                setLayoutDirection(locale)
            }
            @Suppress("DEPRECATION")
            res.updateConfiguration(cfg, res.displayMetrics)
        }
        updateRes(resources)
        updateRes(applicationContext.resources)
    }



}
