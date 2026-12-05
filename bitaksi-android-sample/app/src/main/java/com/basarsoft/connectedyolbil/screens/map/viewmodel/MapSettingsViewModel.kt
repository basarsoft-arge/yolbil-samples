package com.basarsoft.connectedyolbil.screens.map.viewmodel

import com.basarsoft.connectedyolbil.model.TruckDimensionRules

// Harita ve navigasyon tercihlerini uygulama genelinde taşıyan ayar ViewModel'idir.

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.support.vehicle.VehicleDownloadManager
import com.basarsoft.connectedyolbil.screens.map.support.vehicle.VehicleModel
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.AppCoordinate
import com.basarsoft.connectedyolbil.net.ApiClient
import com.basarsoft.connectedyolbil.screens.map.contracts.MapSettingsUiState
import android.util.Log
import com.basarsoft.connectedyolbil.screens.map.navigation.DriverAlertConfigurer
import com.basarsoft.connectedyolbil.screens.map.navigation.GuidanceSoundType
import com.basarsoft.connectedyolbil.screens.map.navigation.ConnectedLocalSpeech
import com.basarsoft.connectedyolbil.screens.map.navigation.SoundMode
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode
import com.basarsoft.connectedyolbil.screens.map.state.VehicleDownloadState
import com.basarsoft.connectedyolbil.ui.theme.AppColorSet
import com.basarsoft.connectedyolbil.ui.theme.isSystemDarkMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@SuppressLint("StaticFieldLeak")
// Harita ayarları, rota tercihleri ve kullanıcı tercihlerini taşıyan ViewModel.
const val MANEUVER_INFO_POSITION_KEY = "maneuverInfoPosition"
const val DEFAULT_MANEUVER_INFO_POSITION = "left"

// Burada yalnızca uygulama seviyesindeki ayarlar tutulur; SDK nesneleri bulunmaz.
// Map ekranı dışında theme, splash ve auto tarafı da bu VM'i kullanabildiği için
// burada tutulan alanların ekran-local değil uygulama ayarı niteliğinde olması beklenir.
open class MapSettingsViewModel(
    private val appContext: Context,
    private val prefs: SharedPreferencesManager,
    private val vehicleDownloadManager: VehicleDownloadManager = VehicleDownloadManager()
) : ViewModel() {
    private val _uiState = MutableStateFlow(MapSettingsUiState())
    val uiState: StateFlow<MapSettingsUiState> = _uiState // Compose ekranlarının gözlemlediği özet ayar state'i.

    var systemLanguage: MutableState<String> = mutableStateOf(
        prefs.getUserLanguage()?.takeIf { it.isNotBlank() }
            ?: java.util.Locale.getDefault().toLanguageTag()
    )
    // ses türü seçimi
    val soundMode = mutableStateOf(
        run {
            val raw = prefs.getString("sound_mode", SoundMode.DEFAULT)
            SoundMode.normalize(raw)
        }
    )

    fun updateSoundMode(mode: String) {
        if (soundMode.value != mode) ConnectedLocalSpeech.cancel()
        soundMode.value = mode
    }

    // Yönlendirme türü (sesli / bip) telefon ve Android Auto tarafından ortak kullanılır.
    val guidanceSoundType = mutableStateOf(
        GuidanceSoundType.normalize(prefs.getString(GuidanceSoundType.PREF_KEY, GuidanceSoundType.VOICE))
    )

    /** Yönlendirme türünü kalıcı olarak kaydeder ve ekranlara yayar. */
    fun updateGuidanceSoundType(type: String) {
        val normalized = GuidanceSoundType.normalize(type)
        guidanceSoundType.value = normalized
        prefs.saveString(GuidanceSoundType.PREF_KEY, normalized)
    }

    fun updateVoiceGuidanceMode(mode: String) {
        val normalized = VoiceGuidanceMode.normalize(mode)
        if (normalized == VoiceGuidanceMode.OFF) ConnectedLocalSpeech.cancel()
        val oldMode = voiceGuidanceMode.value
        voiceGuidanceMode.value = normalized
        voiceGuidanceEnabled.value = VoiceGuidanceMode.isEnabled(normalized)
        prefs.saveString("voice_guidance_mode", normalized)
        if (normalized != VoiceGuidanceMode.OFF) {
            prefs.saveString("last_active_voice_mode", normalized)
        }
        Log.i("MapSettingsViewModel", "voiceGuidanceMode changed: $oldMode → $normalized")
    }

    private fun resolveSavedVoiceMode(): String {
        val saved = prefs.getString("voice_guidance_mode", "")
        if (saved.isNotBlank()) return VoiceGuidanceMode.normalize(saved)
        val migrated = if (prefs.getSetting("voice_guidance", true)) VoiceGuidanceMode.ALL else VoiceGuidanceMode.OFF
        prefs.saveString("voice_guidance_mode", migrated)
        return migrated
    }

    val vehicleType: MutableState<Int> =
        mutableStateOf(0) // Rotanın Seçildiği Araç türünü seçer 0 -> Araba, 1 -> Tır, 2 -> Yaya
    val isDarkMode: Boolean
        get() = when (themeMode.value) {
            Enums.ThemeMode.DARK -> true
            Enums.ThemeMode.LIGHT -> false
            Enums.ThemeMode.SYSTEM -> isSystemDarkMode(appContext)
        }
    val themeMode: MutableState<Enums.ThemeMode> = mutableStateOf(
        prefs.getThemeMode()
    )
    var selectedThemeVectorTileLayer = when (themeMode.value) {
        Enums.ThemeMode.DARK -> "dark"
        Enums.ThemeMode.LIGHT -> "light"
        Enums.ThemeMode.SYSTEM -> if (isSystemDarkMode(appContext)) "dark" else "light"
    }
    var selectedStyleVectorTileLayerAA: String? = null
    val selectedMapType: MutableState<Enums.MapType> = mutableStateOf(Enums.MapType.DEFAULT)
    var isMapTypeSwitching by mutableStateOf(false)
    var pendingMapTypeSelection: Enums.MapType? = null
    val poiCategoryVisibility = mutableStateMapOf<Enums.PoiVisibilityType, Boolean>().apply {
        Enums.PoiVisibilityType.values().forEach { type ->
            put(type, prefs.getSetting(type.settingKey, true))
        }
    }

    var isTopSpeedMode: MutableState<Boolean> = mutableStateOf(false) // Hız limiti kontrolü
    var currentSpeed: MutableState<Int> = mutableStateOf(0) // Anlık hız değeri
    val topSpeedLimit: MutableState<String> = mutableStateOf("")
    var liveTraffic: MutableState<Boolean> = mutableStateOf(true) // Canlı Trafik Kontrolü
    var routeTraffic: MutableState<Boolean> = mutableStateOf(true) // Rota isteğinde canlı trafik kullanımı
    var alternativeRoute: MutableState<Boolean> = mutableStateOf(true) // Alternatif rota kontrolü
    var avoidHighway: MutableState<Boolean> = mutableStateOf(false) // Otoyollardan kaçın kontrolü
    var useFerry: MutableState<Boolean> = mutableStateOf(false) // Feribot kontrolü
    val avoidJuly15MartyrsBridge = mutableStateOf(false)
    val avoidFatihSultanMehmetBridge = mutableStateOf(false)
    val avoidYavuzSultanSelimBridge = mutableStateOf(false)
    val avoidOsmangaziBridge = mutableStateOf(false)
    val avoidEurasiaTunnel = mutableStateOf(false)
    var avoidTollRoad: MutableState<Boolean> = mutableStateOf(false) //Ücretli yol kontrolü
    var avoidPrivateRoad: MutableState<Boolean> = mutableStateOf(false) // Gizli yol kontrolü
    var maneuverArrowsEnabled: MutableState<Boolean> = mutableStateOf(
        prefs.getSetting("setManeuverArrowsEnabled", true)
    )
    var maneuverPopupsEnabled: MutableState<Boolean> = mutableStateOf(
        prefs.getSetting("setManeuverPopupsEnabled", true)
    )
    // Rota üstü driver alert ikonları; sesli uyarıları etkilemez.
    var driverAlertsOnRouteEnabled: MutableState<Boolean> = mutableStateOf(
        prefs.getSetting("setDriverAlertsOnRouteEnabled", true)
    )
    var routeProgressRemainingInfoEnabled: MutableState<Boolean> = mutableStateOf(
        prefs.getSetting("setRouteProgressRemainingInfoEnabled", true)
    )
    // Navigasyon ekranındaki uyarı levhası kartı; rota üstü ikonları etkilemez.
    var roadSignCardEnabled: MutableState<Boolean> = mutableStateOf(
        prefs.getSetting("setRoadSignCardEnabled", false)
    )
    // Yönlendirme bandında ok ve mesafenin tarafı: "left" / "right".
    val maneuverInfoPosition: MutableState<String> = mutableStateOf(
        prefs.getString(MANEUVER_INFO_POSITION_KEY, DEFAULT_MANEUVER_INFO_POSITION)
    )
    var developerMode by mutableStateOf(false)
    var developerVideoMode by mutableStateOf(false)
        private set
    val isNavigationInfoVisible: MutableState<Boolean> = mutableStateOf(true)
    val poiWkt: MutableState<String> = mutableStateOf("")
    var is3DMode by mutableStateOf(true)
    val selectedNavigationCenter: MutableState<AppCoordinate?> = mutableStateOf(null) // Rota önizleme / odaklama için seçilen merkez koordinatı.
    val appColors: AppColorSet
        get() = AppColorSet(isDarkMode)
    val checkSheetSetting: MutableState<Boolean> = mutableStateOf(false)

    var navigationStartLocation by mutableStateOf(false)

    val isEditFavoriteMode = mutableStateOf(false)

    // Seslendirme modu: all / must_only / off
    val voiceGuidanceMode: MutableState<String> = mutableStateOf(resolveSavedVoiceMode())

    // voiceGuidanceMode'dan türetilir
    val voiceGuidanceEnabled: MutableState<Boolean> = mutableStateOf(
        VoiceGuidanceMode.isEnabled(voiceGuidanceMode.value)
    )

    private val vehicleAssetsPrefKey = "vehicle_assets_downloaded"
    val hasVehicleAssetsDownloaded = mutableStateOf(
        prefs.getSetting(vehicleAssetsPrefKey, false)
    )
    val vehicleDownloadState = mutableStateOf<VehicleDownloadState>(
        if (hasVehicleAssetsDownloaded.value) {
            VehicleDownloadState.Success
        } else {
            VehicleDownloadState.Idle
        }
    )
    val downloadedVehicleModels = mutableStateListOf<VehicleModel>()

    //  Yakıt Ayarları (0=Dizel, 1=Benzin, 2=LPG)
    var fuelType: MutableState<Int> = mutableStateOf(1)
    var fuelConsumption: MutableState<Float> = mutableStateOf(0f)

    //  Yeni truck ayarları (Slider değerleri için)
    var truckWeight: MutableState<Float> = mutableStateOf(42f)
    var truckLength: MutableState<Float> = mutableStateOf(12f)
    var truckWidth: MutableState<Float> = mutableStateOf(2.5f)
    var truckHeight: MutableState<Float> = mutableStateOf(3.8f)
    var truckAxle: MutableState<Float> = mutableStateOf(90f)

    //Tehlikeli Yük
    val explosive = mutableStateOf(false)
    val flammable = mutableStateOf(false)
    val toxic = mutableStateOf(false)
    val radioactive = mutableStateOf(false)
    val corrosive = mutableStateOf(false)

    init {
        // Uygulama açıldığında kalıcı ayarlar ilk kez belleğe çekilir.
        loadInitialSettingsFromPreferences()
    }


    fun updateTruckParamInViewModel(key: String, value: Float, vm: MapSettingsViewModel) {
        when (key) {
            "param_weight" -> vm.updateTruckWeight(value)
            "param_length" -> vm.updateTruckLength(value)
            "param_width" -> vm.updateTruckWidth(value)
            "param_height" -> vm.updateTruckHeight(value)
            "axle_lenght" -> {
                vm.updateAxle(value)
            }
        }
    }

    /** Kayıtlı kamyon ölçüsü; geçersizse varsayılan  */
    fun storedTruckDimension(key: String): Float {
        val rule = TruckDimensionRules.ruleFor(key) ?: error("Unknown truck dimension: $key")
        return TruckDimensionRules.valueOrDefault(key, prefs.getFloat(key, rule.defaultValue))
    }

    /**
     * Kamyon ölçüsünü doğrulayıp kaydeder. Geçersiz değer (0, negatif, NaN, sonsuz, aralık dışı)
     * kaydedilmez ve null döner; geçerli değer 0.1 adımına yuvarlanmış olarak döner
     */
    fun saveTruckDimension(key: String, value: Float): Float? {
        val accepted = TruckDimensionRules.normalize(key, value) ?: return null
        prefs.saveFloat(key, accepted)
        updateTruckParamInViewModel(key, accepted, this)
        return accepted
    }

    fun loadTruckParamsFromSharedPreferences() {
        // Geçersiz eski kayıtlar (0, negatif, NaN, aralık dışı) varsayılana döner; geçerliler korunur (TRUCK-23).
        truckWeight.value = storedTruckDimension(TruckDimensionRules.WEIGHT)
        truckLength.value = storedTruckDimension(TruckDimensionRules.LENGTH)
        truckWidth.value = storedTruckDimension(TruckDimensionRules.WIDTH)
        truckHeight.value = storedTruckDimension(TruckDimensionRules.HEIGHT)
        truckAxle.value = prefs.getFloat("axle_lenght", 4.5f)
    }

    init {
        // İndirilen araç modelleri uygulama yeniden açıldığında tekrar belleğe alınır.
        refreshDownloadedVehicleModels()
    }

    init {
        // UI state snapshot'ı tüm compose state alanlarından türetilir.
        viewModelScope.launch {
            snapshotFlow { buildUiStateSnapshot() }
                .collect { _uiState.value = it }
        }
    }

    fun loadDangerousGoodsFromSharedPreferences() {
        explosive.value = prefs.getSetting("explosive")
        flammable.value = prefs.getSetting("flammable")
        toxic.value = prefs.getSetting("toxic")
        radioactive.value = prefs.getSetting("radioactive")
        corrosive.value = prefs.getSetting("corrosive")
    }

    fun refreshDownloadedVehicleModels() {
        val models = vehicleDownloadManager.loadInstalledModels(appContext)
        updateDownloadedVehicleModels(models)
    }

    fun downloadVehicleAssets(downloadUrl: String = BaseSettings.VEHICLE_DOWNLOAD_URL) {
        if (hasVehicleAssetsDownloaded.value) {
            vehicleDownloadState.value = VehicleDownloadState.Success
            return
        }
        if (vehicleDownloadState.value is VehicleDownloadState.InProgress) {
            return
        }

        if (!ApiClient.isNetworkAvailable(appContext)) {
            vehicleDownloadState.value = VehicleDownloadState.Error(
                appContext.getString(R.string.txt_network)
            )
            return
        }

        viewModelScope.launch {
            vehicleDownloadState.value = VehicleDownloadState.InProgress
            val result = vehicleDownloadManager.downloadVehiclePackage(appContext, downloadUrl)
            result.onSuccess { models ->
                updateDownloadedVehicleModels(models)
                vehicleDownloadState.value = VehicleDownloadState.Success
            }.onFailure { error ->
                vehicleDownloadState.value = VehicleDownloadState.Error(error.localizedMessage)
            }
        }
    }

    private fun updateDownloadedVehicleModels(models: List<VehicleModel>) {
        downloadedVehicleModels.clear()
        downloadedVehicleModels.addAll(models)
        val hasAssets = models.isNotEmpty()
        hasVehicleAssetsDownloaded.value = hasAssets
        prefs.saveSetting(vehicleAssetsPrefKey, hasAssets)
        if (hasAssets) {
            vehicleDownloadState.value = VehicleDownloadState.Success
        } else if (vehicleDownloadState.value is VehicleDownloadState.Success) {
            vehicleDownloadState.value = VehicleDownloadState.Idle
        }
    }

    fun toggleDeveloperMode() {
        developerMode = !developerMode
        developerVideoMode = false
    }

    fun toggleDeveloperVideoMode() {
        if (developerMode) developerVideoMode = !developerVideoMode
    }

    fun updateSetting(key: String, value: Boolean) {
        when (key) {
            "setLiveTraffic" -> {
                liveTraffic.value = value
                prefs.saveSetting(key, value)
            }
            "setRouteTraffic" -> routeTraffic.value = true
            "setAlternativeRoute" -> alternativeRoute.value = true
            "setAvoidHighway" -> avoidHighway.value = value
            "setUseFerry" -> useFerry.value = value
            "setAvoidJuly15MartyrsBridge" -> avoidJuly15MartyrsBridge.value = value
            "setAvoidFatihSultanMehmetBridge" -> avoidFatihSultanMehmetBridge.value = value
            "setAvoidYavuzSultanSelimBridge" -> avoidYavuzSultanSelimBridge.value = value
            "setAvoidOsmangaziBridge" -> avoidOsmangaziBridge.value = value
            "setAvoidEurasiaTunnel" -> avoidEurasiaTunnel.value = value
            "setAvoidTollRoad" -> avoidTollRoad.value = value
            "setAvoidPrivateRoad" -> avoidPrivateRoad.value = value
            "setManeuverArrowsEnabled" -> maneuverArrowsEnabled.value = value
            "setManeuverPopupsEnabled" -> maneuverPopupsEnabled.value = value
            "setDriverAlertsOnRouteEnabled" -> {
                driverAlertsOnRouteEnabled.value = value
                if (value) disableSetting(roadSignCardEnabled, "setRoadSignCardEnabled")
                applyDriverAlertVisibility()
            }
            "setRouteProgressRemainingInfoEnabled" -> routeProgressRemainingInfoEnabled.value = value
            "setRoadSignCardEnabled" -> {
                roadSignCardEnabled.value = value
                if (value) disableSetting(driverAlertsOnRouteEnabled, "setDriverAlertsOnRouteEnabled")
                applyDriverAlertVisibility()
            }
        }
    }

    fun updateManeuverInfoPosition(position: String) {
        maneuverInfoPosition.value = position
        prefs.saveString(MANEUVER_INFO_POSITION_KEY, position)
    }

    fun isPoiCategoryVisible(type: Enums.PoiVisibilityType): Boolean {
        return poiCategoryVisibility[type] ?: true
    }

    fun updatePoiCategoryVisible(type: Enums.PoiVisibilityType, value: Boolean) {
        poiCategoryVisibility[type] = value
        prefs.saveSetting(type.settingKey, value)
    }


    fun updateSystemLanguage(language: String) {
        this.systemLanguage.value = language
    }

    fun updateTranslation(newTranslation: Int) {
        this.vehicleType.value = newTranslation
        // Forward only configuration; the active SDK bundle owns toll recalculation.
        com.basarsoft.connectedyolbil.MapVMProvider.get()?.routeTolls?.setVehicleMode(newTranslation)
    }

    fun updateTopSpeedVisible(isTopSpeedVisible: Boolean) {
        this.isTopSpeedMode.value = isTopSpeedVisible
    }

    fun updateCurrentSpeed(currentSpeed: Int) {
        this.currentSpeed.value = currentSpeed
        val autoData = com.basarsoft.connectedyolbil.auto.state.AANavigationDataHolder
        if (autoData.currentSpeedKmh != currentSpeed) {
            autoData.currentSpeedKmh = currentSpeed
            com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame()
        }
    }

    fun updateTopSpeed(topSpeedLimitValue: String) {
        this.topSpeedLimit.value = topSpeedLimitValue
        val parsed = topSpeedLimitValue.toIntOrNull() ?: 0
        val autoData = com.basarsoft.connectedyolbil.auto.state.AANavigationDataHolder
        if (parsed > 0) {
            if (autoData.speedLimitKmh != parsed) {
                autoData.speedLimitKmh = parsed
                com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame()
            }
        } else if (!autoData.speedHudActive) {
            autoData.speedLimitKmh = 0
        }
    }

    fun updateTruckWeight(value: Float) {
        truckWeight.value = value
    }

    fun updateTruckLength(value: Float) {
        truckLength.value = value
    }

    fun updateTruckWidth(value: Float) {
        truckWidth.value = value
    }

    fun updateTruckHeight(value: Float) {
        truckHeight.value = value
    }

    fun updateAxle(value: Float) {
        truckAxle.value = value
    }

    fun updateDangerousGoods(key: String, value: Boolean) {
        when (key) {
            "explosive" -> explosive.value = value
            "flammable" -> flammable.value = value
            "toxic" -> toxic.value = value
            "radioactive" -> radioactive.value = value
            "corrosive" -> corrosive.value = value
        }

        prefs.saveSetting(key, value)
    }

    private fun disableSetting(state: MutableState<Boolean>, key: String) {
        if (!state.value) return
        state.value = false
        prefs.saveSetting(key, false)
    }

    private fun applyDriverAlertVisibility() {
        DriverAlertConfigurer.configure(
            visible = driverAlertsOnRouteEnabled.value && !roadSignCardEnabled.value
        )
    }

    private fun loadInitialSettingsFromPreferences() {
        liveTraffic.value = prefs.getSetting("setLiveTraffic", true)
        routeTraffic.value = true
        alternativeRoute.value = true
        avoidHighway.value = prefs.getSetting("setAvoidHighway")
        useFerry.value = prefs.getSetting("setUseFerry")
        prefs.migrateCrossingPreferences()
        avoidJuly15MartyrsBridge.value = prefs.getSetting("setAvoidJuly15MartyrsBridge")
        avoidFatihSultanMehmetBridge.value = prefs.getSetting("setAvoidFatihSultanMehmetBridge")
        avoidYavuzSultanSelimBridge.value = prefs.getSetting("setAvoidYavuzSultanSelimBridge")
        avoidOsmangaziBridge.value = prefs.getSetting("setAvoidOsmangaziBridge")
        avoidEurasiaTunnel.value = prefs.getSetting("setAvoidEurasiaTunnel")
        avoidTollRoad.value = prefs.getSetting("setAvoidTollRoad")
        avoidPrivateRoad.value = prefs.getSetting("setAvoidPrivateRoad")
        maneuverArrowsEnabled.value = prefs.getSetting("setManeuverArrowsEnabled", true)
        maneuverPopupsEnabled.value = prefs.getSetting("setManeuverPopupsEnabled", true)
        driverAlertsOnRouteEnabled.value = prefs.getSetting("setDriverAlertsOnRouteEnabled", true)
        routeProgressRemainingInfoEnabled.value =
            prefs.getSetting("setRouteProgressRemainingInfoEnabled", true)
        roadSignCardEnabled.value = prefs.getSetting("setRoadSignCardEnabled", false)
        // Eski kayıtlarda iki ayar da açıksa levhalara öncelik verilir.
        if (roadSignCardEnabled.value) disableSetting(driverAlertsOnRouteEnabled, "setDriverAlertsOnRouteEnabled")
        applyDriverAlertVisibility()
        maneuverInfoPosition.value = prefs.getString(MANEUVER_INFO_POSITION_KEY, DEFAULT_MANEUVER_INFO_POSITION)
        val resolvedMode = resolveSavedVoiceMode()
        voiceGuidanceMode.value = resolvedMode
        voiceGuidanceEnabled.value = VoiceGuidanceMode.isEnabled(resolvedMode)
        Enums.PoiVisibilityType.values().forEach { type ->
            poiCategoryVisibility[type] = prefs.getSetting(type.settingKey, true)
        }
        fuelType.value = prefs.getString("fuel_type_int", "1").toIntOrNull() ?: 1
        fuelConsumption.value = prefs.getFloat("fuel_consumption", 0f)
    }

    private fun buildUiStateSnapshot(): MapSettingsUiState {
        return MapSettingsUiState(
            systemLanguage = systemLanguage.value,
            soundMode = soundMode.value,
            themeMode = themeMode.value,
            liveTraffic = liveTraffic.value,
            routeTraffic = routeTraffic.value,
            alternativeRoute = alternativeRoute.value,
            avoidHighway = avoidHighway.value,
            useFerry = useFerry.value,
            avoidJuly15MartyrsBridge = avoidJuly15MartyrsBridge.value,
            avoidFatihSultanMehmetBridge = avoidFatihSultanMehmetBridge.value,
            avoidYavuzSultanSelimBridge = avoidYavuzSultanSelimBridge.value,
            avoidOsmangaziBridge = avoidOsmangaziBridge.value,
            avoidEurasiaTunnel = avoidEurasiaTunnel.value,
            avoidTollRoad = avoidTollRoad.value,
            avoidPrivateRoad = avoidPrivateRoad.value,
            maneuverArrowsEnabled = maneuverArrowsEnabled.value,
            maneuverPopupsEnabled = maneuverPopupsEnabled.value,
            driverAlertsOnRouteEnabled = driverAlertsOnRouteEnabled.value,
            routeProgressRemainingInfoEnabled = routeProgressRemainingInfoEnabled.value,
            roadSignCardEnabled = roadSignCardEnabled.value,
            voiceGuidanceMode = voiceGuidanceMode.value,
            voiceGuidanceEnabled = voiceGuidanceEnabled.value,
            poiCategoryVisibility = poiCategoryVisibility.toMap(),
            developerMode = developerMode
        )
    }
}
