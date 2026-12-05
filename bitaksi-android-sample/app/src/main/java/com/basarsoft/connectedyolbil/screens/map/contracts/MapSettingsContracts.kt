package com.basarsoft.connectedyolbil.screens.map.contracts

import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.navigation.SoundMode
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode

// Ayarlar ekranının dışarıya açılan özet görünüm modeli.
// Compose tarafı tek tek MutableState alanlarına değil bu sade snapshot'a bakar.
data class MapSettingsUiState(
    val systemLanguage: String = "", // Uygulamanın aktif dil etiketi
    val soundMode: String = SoundMode.DEFAULT,
    val themeMode: Enums.ThemeMode = Enums.ThemeMode.SYSTEM, // Tema modu: açık / koyu / sistem
    val liveTraffic: Boolean = true, // Canlı trafik katmanı açık mı?
    val routeTraffic: Boolean = true, // Rota isteğinde canlı trafik kullanılsın mı?
    val alternativeRoute: Boolean = true, // Alternatif rota hesabı açık mı?
    val avoidHighway: Boolean = false, // Otoyollardan kaçınılsın mı?
    val useFerry: Boolean = false, // Feribot kullanılsın mı?
    val avoidJuly15MartyrsBridge: Boolean = false,
    val avoidFatihSultanMehmetBridge: Boolean = false,
    val avoidYavuzSultanSelimBridge: Boolean = false,
    val avoidOsmangaziBridge: Boolean = false,
    val avoidEurasiaTunnel: Boolean = false,
    val avoidTollRoad: Boolean = false, // Ücretli yollar dışlansın mı?
    val avoidPrivateRoad: Boolean = false, // Özel / kapalı yollar dışlansın mı?
    val maneuverArrowsEnabled: Boolean = true, // Haritadaki manevra çizgileri gösterilsin mi?
    val maneuverPopupsEnabled: Boolean = true, // Haritadaki manevra popup'ları gösterilsin mi?
    val driverAlertsOnRouteEnabled: Boolean = true, // Rota üstünde yol uyarısı ikonları gösterilsin mi?
    val routeProgressRemainingInfoEnabled: Boolean = true, // Kalan süre/mesafe SDK Route Progress'ten okunsun mu?
    val roadSignCardEnabled: Boolean = false, // Navigasyon ekranındaki uyarı levhası kartı gösterilsin mi?
    val voiceGuidanceMode: String = VoiceGuidanceMode.ALL, // Seslendirme modu: all, must_only, off
    val voiceGuidanceEnabled: Boolean = true, // voiceGuidanceMode'dan türetilir
    val poiCategoryVisibility: Map<Enums.PoiVisibilityType, Boolean> = emptyMap(), // Haritadaki POI kategorileri görünür mü?
    val developerMode: Boolean = false // Geliştiriciye özel seçenekler görünür mü?
)
