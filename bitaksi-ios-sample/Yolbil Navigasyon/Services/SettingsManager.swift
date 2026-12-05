//
//  SettingsManager.swift
//  Yolbil Navigasyon
//
//  Settings management using UserDefaults
//

import Foundation
import Combine

enum AppMapType: String, CaseIterable, Identifiable {
    case standard = "default"
    case satellite = "satellite"
    
    var id: String { rawValue }
    
    var displayName: String {
        switch self {
        case .standard: return String(localized: "Varsayılan", bundle: LanguageChangeHelper.bundle)
        case .satellite: return String(localized: "Uydu", bundle: LanguageChangeHelper.bundle)
        }
    }
}

enum PoiVisibilityType: String, CaseIterable, Identifiable {
    case pharmacy
    case hospital
    case school
    case placeOfWorship
    case fuel
    case chargingStation
    case restaurant
    case bank
    case police
    case bus
    case parking
    case hotel
    case park
    case cafe

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .pharmacy: return String(localized: "Eczane", bundle: LanguageChangeHelper.bundle)
        case .hospital: return String(localized: "Hastane", bundle: LanguageChangeHelper.bundle)
        case .school: return String(localized: "Okul", bundle: LanguageChangeHelper.bundle)
        case .placeOfWorship: return String(localized: "Cami", bundle: LanguageChangeHelper.bundle)
        case .fuel: return String(localized: "Yakıt", bundle: LanguageChangeHelper.bundle)
        case .chargingStation: return String(localized: "Şarj İstasyonu", bundle: LanguageChangeHelper.bundle)
        case .restaurant: return String(localized: "Restoran", bundle: LanguageChangeHelper.bundle)
        case .bank: return String(localized: "Banka", bundle: LanguageChangeHelper.bundle)
        case .police: return String(localized: "Polis", bundle: LanguageChangeHelper.bundle)
        case .bus: return String(localized: "Otobüs Durağı", bundle: LanguageChangeHelper.bundle)
        case .parking: return String(localized: "Otopark", bundle: LanguageChangeHelper.bundle)
        case .hotel: return String(localized: "Otel", bundle: LanguageChangeHelper.bundle)
        case .park: return String(localized: "Park", bundle: LanguageChangeHelper.bundle)
        case .cafe: return String(localized: "Kafe", bundle: LanguageChangeHelper.bundle)
        }
    }

    var filterValue: String {
        switch self {
        case .pharmacy: return "pharmacy"
        case .hospital: return "hospital"
        case .school: return "school"
        case .placeOfWorship: return "place_of_worship"
        case .fuel: return "fuel"
        case .chargingStation: return "charging_station"
        case .restaurant: return "restaurant"
        case .bank: return "bank"
        case .police: return "police"
        case .bus: return "bus"
        case .parking: return "parking"
        case .hotel: return "hotel"
        case .park: return "park"
        case .cafe: return "cafe"
        }
    }

    /// basarmaptiles "icn" katmanındaki `sembol` değerleri (Android: styleSymbols).
    var styleSymbols: [String] {
        switch self {
        case .pharmacy: return ["eczane", "saglik_eczane"]
        case .hospital: return ["hastane", "saglik_hastane", "acil_servis", "saglik_acilservis"]
        case .school: return ["okul", "egitim_kurumlari", "egitim_kurumlari_diger", "egitim_diger"]
        case .placeOfWorship: return ["cami", "dini_cami", "kilise", "dini_kilise", "sinagog", "dini_sinagog"]
        case .fuel: return ["akaryakit_istasyonu", "karayolu_akaryakit_lpg"]
        case .chargingStation: return ["arac_sarj_istasyonu", "karayolu_arac_sarj"]
        case .restaurant:
            return [
                "restoran", "yemeicme_restoran", "yemeicme_restoran_asya", "yemeicme_restoran_deniz",
                "yemeicme_restoran_italyan", "yemeicme_lokanta_hizli_yemek", "lokanta_cin_japon",
                "lokanta_deniz_urunleri", "lokanta_ev_yemekleri", "lokanta_italyan", "lokanta_kebap",
                "lokanta_kofte_izgara", "tavuk_restoran"
            ]
        case .bank: return ["banka", "banka_atm", "finans_atm"]
        case .police: return ["polis", "emniyet"]
        case .bus: return ["otobus_duragi"]
        case .parking: return ["karayolu_otopark", "otopark_acik_genel", "otopark_acik_ozel", "otopark_kapali"]
        case .hotel: return ["otel", "turizm_konaklama"]
        case .park: return ["park", "yesil_alanlar", "yesilalan_diger"]
        case .cafe: return ["kafe", "yemeicme_kafe_cay", "cay_ocagi"]
        }
    }

    var storageKey: String {
        "poi_visibility_\(rawValue)"
    }
}

/// Navigasyon kamerasının yakınlık profili.
/// Android Auto karşılığı: AAZoomProfileScreen + `zoom_profile` tercihi.
/// Profil, mesafeye göre hesaplanan zoom değerine sabit bir ofset ekler
/// (AANavigationUsage.applyNavigationCamera).
enum NavigationZoomProfile: String, CaseIterable, Identifiable {
    case close
    case far
    case veryFar = "very_far"

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .close: return String(localized: "Yakın", bundle: LanguageChangeHelper.bundle)
        case .far: return String(localized: "Uzak", bundle: LanguageChangeHelper.bundle)
        case .veryFar: return String(localized: "Çok Uzak", bundle: LanguageChangeHelper.bundle)
        }
    }

    /// Android Auto: close +0.25, far 0, very_far -0.25
    var zoomOffset: Float {
        switch self {
        case .close: return 0.25
        case .far: return 0
        case .veryFar: return -0.25
        }
    }
}

/// Manages application settings using UserDefaults
class SettingsManager: ObservableObject {
    
    // MARK: - Singleton
    static let shared = SettingsManager()
    
    // MARK: - Keys
    private enum Keys {
        static let trafficLayerEnabled = "trafficLayerEnabled"
        static let liveTrafficEnabled = "liveTrafficEnabled"
        static let avoidHighwaysEnabled = "avoidHighwaysEnabled"
        static let avoidTollsEnabled = "avoidTollsEnabled"
        static let avoidPrivateRoadsEnabled = "avoidPrivateRoadsEnabled"
        static let useFerryEnabled = "useFerryEnabled"
        static let avoidJuly15MartyrsBridge = "avoidJuly15MartyrsBridge"
        static let avoidFatihSultanMehmetBridge = "avoidFatihSultanMehmetBridge"
        static let avoidYavuzSultanSelimBridge = "avoidYavuzSultanSelimBridge"
        static let avoidOsmangaziBridge = "avoidOsmangaziBridge"
        static let avoidEurasiaTunnel = "avoidEurasiaTunnel"
        static let speedLimitEnabled = "speedLimitEnabled"
        static let roadSignCardEnabled = "roadSignCardEnabled"
        static let voiceGuidanceEnabled = "voiceGuidanceEnabled"
        static let maneuverArrowsEnabled = "maneuverArrowsEnabled"
        static let maneuverPopupsEnabled = "maneuverPopupsEnabled"
        static let driverAlertsOnRouteEnabled = "driverAlertsOnRouteEnabled"
        static let routeProgressRemainingInfoEnabled = "routeProgressRemainingInfoEnabled"
        static let developerMaxSnapDistanceMeters = "developerMaxSnapDistanceMeters"
        static let carPlayTheme = "carPlayTheme"
        static let mapType = "mapType"
        static let carPlayMapType = "carPlayMapType"
        static let routeType = "routeType"
        /// Android Auto ile aynı anahtar adı kullanılır.
        static let zoomProfile = "zoom_profile"

        static let distanceToolEnabled = "distanceToolEnabled"
        static let areaToolEnabled = "areaToolEnabled"
        static let fuelType = "fuelType"
        static let averageFuelConsumption = "averageFuelConsumption"
        static let soundMode = "soundMode"
        static let guidanceSoundType = "guidanceSoundType"
        static let ttsVoiceIdentifier = "ttsVoiceIdentifier"
        static let ttsRate = "ttsRate"
        static let ttsVolume = "ttsVolume"
        static let voiceGuidanceMode = "voiceGuidanceMode"
        static let lastEnabledVoiceGuidanceMode = "lastEnabledVoiceGuidanceMode"
        /// Android ile aynı anahtar adı kullanılır (`SharedPreferencesManager.saveUserLanguage`).
        static let selectedLanguage = "selected_language"
    }

    static let poiVisibilityChangedNotification = Notification.Name("PoiVisibilityChanged")

    /// Yönlendirme bandında ok ve mesafenin tarafı ("left" / "right"); @AppStorage ile okunur.
    static let maneuverInfoPositionKey = "maneuverInfoPosition"
    static let defaultManeuverInfoPosition = "left"

    /// Ses kaynağı ya da sesli yönlendirme açık/kapalı değiştiğinde gönderilir;
    /// aktif navigasyon narrator'ını yeniden kurar (Android `applyVoiceGuidance` akışı).
    static let voiceSettingsChangedNotification = Notification.Name("VoiceSettingsChanged")

    /// Rota üstü uyarı ayarı ya da filtresi değiştiğinde gönderilir.
    static let driverAlertSettingsChangedNotification = Notification.Name("DriverAlertSettingsChanged")
    
    // MARK: - Private
    private let userDefaults: UserDefaults
    
    private init() {
        self.userDefaults = UserDefaults.standard
        // Measurement tool selections are transient UI state; do not restore them on app relaunch.
        userDefaults.set(false, forKey: Keys.distanceToolEnabled)
        userDefaults.set(false, forKey: Keys.areaToolEnabled)
        migrateVoiceGuidanceSettingsIfNeeded()
        migrateCarPlayMapTypeIfNeeded()
        resolveRoadSignAndDriverAlertConflict()
    }

    /// Eski kayıtlarda iki ayar da açıksa levhalara öncelik verilir.
    private func resolveRoadSignAndDriverAlertConflict() {
        guard userDefaults.object(forKey: Keys.roadSignCardEnabled) as? Bool ?? false,
              userDefaults.object(forKey: Keys.driverAlertsOnRouteEnabled) as? Bool ?? true
        else { return }
        userDefaults.set(false, forKey: Keys.driverAlertsOnRouteEnabled)
    }

    /// Eski `voiceGuidanceEnabled` bool değerini yeni `voiceGuidanceMode` enum'una taşır.
    private func migrateVoiceGuidanceSettingsIfNeeded() {
        guard userDefaults.string(forKey: Keys.voiceGuidanceMode) == nil else { return }
        let wasEnabled = userDefaults.object(forKey: Keys.voiceGuidanceEnabled) as? Bool ?? true
        let mode: VoiceGuidanceMode = wasEnabled ? .allEnabled : .disabled
        userDefaults.set(mode.rawValue, forKey: Keys.voiceGuidanceMode)
    }
    
    /// Harita tipi telefon/araç ekranı için ayrıldığında, CarPlay ayarını
    /// kullanıcının o ana kadar geçerli olan ortak seçimiyle başlatır.
    private func migrateCarPlayMapTypeIfNeeded() {
        guard userDefaults.string(forKey: Keys.carPlayMapType) == nil,
              let existing = userDefaults.string(forKey: Keys.mapType) else { return }
        userDefaults.set(existing, forKey: Keys.carPlayMapType)
    }

    // MARK: - ObservableObject
    // objectWillChange is automatically synthesized by ObservableObject
    
    // MARK: - Traffic Layer
    var trafficLayerEnabled: Bool {
        get {
            return userDefaults.bool(forKey: Keys.trafficLayerEnabled)
        }
        set {
            userDefaults.set(newValue, forKey: Keys.trafficLayerEnabled)
            objectWillChange.send()
        }
    }
    
    // MARK: - Live Traffic
    var liveTrafficEnabled: Bool {
        get {
            return userDefaults.object(forKey: Keys.liveTrafficEnabled) as? Bool ?? true
        }
        set {
            userDefaults.set(newValue, forKey: Keys.liveTrafficEnabled)
            objectWillChange.send()
        }
    }

    // MARK: - Route Options
    /// Alternatif rota kullanici tercihi degil; eski kayitli false degerleri okunmaz.
    var alternativeRouteEnabled: Bool { true }

    var avoidHighwaysEnabled: Bool {
        get {
            return userDefaults.bool(forKey: Keys.avoidHighwaysEnabled)
        }
        set {
            userDefaults.set(newValue, forKey: Keys.avoidHighwaysEnabled)
            objectWillChange.send()
        }
    }
    
    var avoidTollsEnabled: Bool {
        get {
            return userDefaults.bool(forKey: Keys.avoidTollsEnabled)
        }
        set {
            userDefaults.set(newValue, forKey: Keys.avoidTollsEnabled)
            objectWillChange.send()
        }
    }
    
    var avoidPrivateRoadsEnabled: Bool {
        get {
            return userDefaults.bool(forKey: Keys.avoidPrivateRoadsEnabled)
        }
        set {
            userDefaults.set(newValue, forKey: Keys.avoidPrivateRoadsEnabled)
            objectWillChange.send()
        }
    }
    
    var useFerryEnabled: Bool {
        get {
            return userDefaults.object(forKey: Keys.useFerryEnabled) as? Bool ?? true
        }
        set {
            userDefaults.set(newValue, forKey: Keys.useFerryEnabled)
            objectWillChange.send()
        }
    }

    // MARK: - İstanbul Boğaz geçişleri (Android setAvoid... tercihleri)
    // Kamyon modunda ekranda kilitli gösterilir; kayıtlı değer değişmez, kamyon kısıtını sunucu uygular.
    var avoidJuly15MartyrsBridge: Bool {
        get { userDefaults.bool(forKey: Keys.avoidJuly15MartyrsBridge) }
        set { userDefaults.set(newValue, forKey: Keys.avoidJuly15MartyrsBridge); objectWillChange.send() }
    }

    var avoidFatihSultanMehmetBridge: Bool {
        get { userDefaults.bool(forKey: Keys.avoidFatihSultanMehmetBridge) }
        set { userDefaults.set(newValue, forKey: Keys.avoidFatihSultanMehmetBridge); objectWillChange.send() }
    }

    var avoidYavuzSultanSelimBridge: Bool {
        get { userDefaults.bool(forKey: Keys.avoidYavuzSultanSelimBridge) }
        set { userDefaults.set(newValue, forKey: Keys.avoidYavuzSultanSelimBridge); objectWillChange.send() }
    }

    var avoidOsmangaziBridge: Bool {
        get { userDefaults.bool(forKey: Keys.avoidOsmangaziBridge) }
        set { userDefaults.set(newValue, forKey: Keys.avoidOsmangaziBridge); objectWillChange.send() }
    }

    var avoidEurasiaTunnel: Bool {
        get { userDefaults.bool(forKey: Keys.avoidEurasiaTunnel) }
        set { userDefaults.set(newValue, forKey: Keys.avoidEurasiaTunnel); objectWillChange.send() }
    }
    
    // MARK: - Speed Limit
    var speedLimitEnabled: Bool {
        get {
            return userDefaults.object(forKey: Keys.speedLimitEnabled) as? Bool ?? true
        }
        set {
            userDefaults.set(newValue, forKey: Keys.speedLimitEnabled)
            objectWillChange.send()
        }
    }

    var roadSignCardEnabled: Bool {
        get {
            return userDefaults.object(forKey: Keys.roadSignCardEnabled) as? Bool ?? false
        }
        set {
            userDefaults.set(newValue, forKey: Keys.roadSignCardEnabled)
            // Rota çizgisindeki yol uyarılarıyla aynı anda açık olmaz.
            if newValue {
                userDefaults.set(false, forKey: Keys.driverAlertsOnRouteEnabled)
            }
            objectWillChange.send()
            NotificationCenter.default.post(
                name: Self.driverAlertSettingsChangedNotification,
                object: nil
            )
        }
    }
    
    // MARK: - Voice Guidance

    /// Aktif seslendirme modu: tüm komutlar / sadece zorunlu / kapalı.
    var voiceGuidanceMode: VoiceGuidanceMode {
        get {
            return VoiceGuidanceMode.normalize(userDefaults.string(forKey: Keys.voiceGuidanceMode))
        }
        set {
            guard newValue != voiceGuidanceMode else { return }
            if newValue.isEnabled {
                userDefaults.set(newValue.rawValue, forKey: Keys.lastEnabledVoiceGuidanceMode)
            }
            userDefaults.set(newValue.rawValue, forKey: Keys.voiceGuidanceMode)
            Logger.log("Seslendirme modu değiştirildi: \(newValue.rawValue)", level: .info)
            VoiceGuidanceManager.shared.setEnabled(newValue.isEnabled)
            objectWillChange.send()
            notifyVoiceSettingsChanged()
        }
    }

    /// Binary toggle; kapatılıp açılınca son etkin modu geri yükler.
    var voiceGuidanceEnabled: Bool {
        get { voiceGuidanceMode.isEnabled }
        set {
            if newValue {
                let lastRaw = userDefaults.string(forKey: Keys.lastEnabledVoiceGuidanceMode)
                let last = VoiceGuidanceMode.normalize(lastRaw)
                voiceGuidanceMode = last.isEnabled ? last : .allEnabled
            } else {
                voiceGuidanceMode = .disabled
            }
        }
    }

    // MARK: - Sound Mode
    /// Sesli yönlendirme kaynağı: "Dilan", "Çağla" ya da cihazın TTS sesi.
    var soundMode: SoundMode {
        get {
            return SoundMode.normalize(userDefaults.string(forKey: Keys.soundMode))
        }
        set {
            guard newValue != soundMode else { return }
            userDefaults.set(newValue.rawValue, forKey: Keys.soundMode)
            objectWillChange.send()
            notifyVoiceSettingsChanged()
        }
    }

    // MARK: - Guidance Sound Type
    /// Yönlendirme türü (sesli / bip) telefon ve CarPlay tarafından ortak kullanılır.
    var guidanceSoundType: GuidanceSoundType {
        get {
            return GuidanceSoundType.normalize(userDefaults.string(forKey: Keys.guidanceSoundType))
        }
        set {
            guard newValue != guidanceSoundType else { return }
            userDefaults.set(newValue.rawValue, forKey: Keys.guidanceSoundType)
            objectWillChange.send()
            notifyVoiceSettingsChanged()
        }
    }

    /// Seçili sistem TTS sesinin `AVSpeechSynthesisVoice` kimliği; boşsa ilk uygun ses kullanılır.
    var ttsVoiceIdentifier: String {
        get {
            return userDefaults.string(forKey: Keys.ttsVoiceIdentifier) ?? ""
        }
        set {
            userDefaults.set(newValue, forKey: Keys.ttsVoiceIdentifier)
            objectWillChange.send()
        }
    }

    /// Konuşma hızı çarpanı (Android ile aynı aralık: 0.5x - 1.5x)
    var ttsRate: Float {
        get {
            let stored = userDefaults.object(forKey: Keys.ttsRate) as? Float ?? 1.0
            return stored > 0 ? min(max(stored, 0.5), 1.5) : 1.0
        }
        set {
            userDefaults.set(min(max(newValue, 0.5), 1.5), forKey: Keys.ttsRate)
            objectWillChange.send()
        }
    }

    /// Komut ses seviyesi (Android ile aynı aralık: 0.2 - 1.0)
    var ttsVolume: Float {
        get {
            let stored = userDefaults.object(forKey: Keys.ttsVolume) as? Float ?? 1.0
            return stored > 0 ? min(max(stored, 0.2), 1.0) : 1.0
        }
        set {
            userDefaults.set(min(max(newValue, 0.2), 1.0), forKey: Keys.ttsVolume)
            objectWillChange.send()
        }
    }

    private func notifyVoiceSettingsChanged() {
        NotificationCenter.default.post(
            name: Self.voiceSettingsChangedNotification,
            object: nil
        )
    }

    // MARK: - Maneuver Display
    var maneuverArrowsEnabled: Bool {
        get {
            return userDefaults.object(forKey: Keys.maneuverArrowsEnabled) as? Bool ?? true
        }
        set {
            userDefaults.set(newValue, forKey: Keys.maneuverArrowsEnabled)
            objectWillChange.send()
        }
    }

    var maneuverPopupsEnabled: Bool {
        get {
            return userDefaults.object(forKey: Keys.maneuverPopupsEnabled) as? Bool ?? true
        }
        set {
            userDefaults.set(newValue, forKey: Keys.maneuverPopupsEnabled)
            objectWillChange.send()
        }
    }

    /// Driver alert'lerin rota çizgisi üzerinde ikon olarak gösterilmesi.
    /// Sesli uyarıları etkilemez.
    var driverAlertsOnRouteEnabled: Bool {
        get {
            return userDefaults.object(forKey: Keys.driverAlertsOnRouteEnabled) as? Bool ?? true
        }
        set {
            userDefaults.set(newValue, forKey: Keys.driverAlertsOnRouteEnabled)
            // Uyarı levhalarıyla aynı anda açık olmaz.
            if newValue {
                userDefaults.set(false, forKey: Keys.roadSignCardEnabled)
            }
            objectWillChange.send()
            NotificationCenter.default.post(
                name: Self.driverAlertSettingsChangedNotification,
                object: nil
            )
        }
    }

    /// Android (040601df): geliştirici modundaki max snap kaydırıcısının değeri (5-100 m).
    var developerMaxSnapDistanceMeters: Double {
        get {
            let stored = userDefaults.object(forKey: Keys.developerMaxSnapDistanceMeters) as? Double
            return (stored ?? Constants.Map.phoneSnapDistanceMeters).clampedSnapDistance
        }
        set {
            userDefaults.set(newValue.clampedSnapDistance, forKey: Keys.developerMaxSnapDistanceMeters)
            objectWillChange.send()
            NotificationCenter.default.post(
                name: Self.developerMaxSnapDistanceChangedNotification,
                object: nil
            )
        }
    }

    static let developerMaxSnapDistanceChangedNotification = Notification.Name(
        "developerMaxSnapDistanceChanged"
    )

    /// Uses Route Progress responses for remaining distance and duration. NavigationCommand
    /// values are reserved for the guarded timeout fallback.
    var routeProgressRemainingInfoEnabled: Bool {
        get {
            return userDefaults.object(forKey: Keys.routeProgressRemainingInfoEnabled) as? Bool ?? true
        }
        set {
            userDefaults.set(newValue, forKey: Keys.routeProgressRemainingInfoEnabled)
            Logger.log(
                "[RouteProgressRemainingInfo] Switch \(newValue ? "AÇIK" : "KAPALI"). "
                    + (newValue
                        ? "Geçerli Route Progress verisi kullanılacak."
                        : "NavigationCommand kalan süre/mesafe değerleri kullanılacak."),
                level: .info
            )
            objectWillChange.send()
        }
    }
    
    // MARK: - CarPlay Theme
    /// CarPlay tema ayarı: "light", "dark", "auto"
    var carPlayTheme: String {
        get {
            return userDefaults.string(forKey: Keys.carPlayTheme) ?? "auto"
        }
        set {
            userDefaults.set(newValue, forKey: Keys.carPlayTheme)
            // Notify theme change
            NotificationCenter.default.post(
                name: NSNotification.Name("CarPlayThemeChanged"),
                object: nil,
                userInfo: ["theme": newValue]
            )
        }
    }
    
    // MARK: - Map Type
    /// Telefon harita tipi: "default" normal vector, "satellite" uydu altlik + vector overlay.
    /// CarPlay kendi ayarını `carPlayMapType` üzerinden tutar.
    var mapType: AppMapType {
        get {
            let rawValue = userDefaults.string(forKey: Keys.mapType) ?? AppMapType.standard.rawValue
            return AppMapType(rawValue: rawValue) ?? .standard
        }
        set {
            guard newValue != mapType else { return }
            userDefaults.set(newValue.rawValue, forKey: Keys.mapType)
            objectWillChange.send()
            NotificationCenter.default.post(
                name: NSNotification.Name("MapTypeChanged"),
                object: nil,
                userInfo: ["mapType": newValue.rawValue]
            )
        }
    }
    
    /// CarPlay harita tipi: telefon ayarından bağımsız saklanır ve
    /// yalnızca araç ekranındaki haritayı etkiler.
    var carPlayMapType: AppMapType {
        get {
            let rawValue = userDefaults.string(forKey: Keys.carPlayMapType) ?? AppMapType.standard.rawValue
            return AppMapType(rawValue: rawValue) ?? .standard
        }
        set {
            guard newValue != carPlayMapType else { return }
            userDefaults.set(newValue.rawValue, forKey: Keys.carPlayMapType)
            objectWillChange.send()
            NotificationCenter.default.post(
                name: NSNotification.Name("CarPlayMapTypeChanged"),
                object: nil,
                userInfo: ["mapType": newValue.rawValue]
            )
        }
    }

    // MARK: - Route Type
    /// Rota tipi: "car", "truck", "pedestrian"
    /// Navigasyon kamerasının yakınlık profili (Android Auto: `zoom_profile`).
    var zoomProfile: NavigationZoomProfile {
        get {
            let raw = userDefaults.string(forKey: Keys.zoomProfile) ?? NavigationZoomProfile.far.rawValue
            return NavigationZoomProfile(rawValue: raw) ?? .far
        }
        set {
            userDefaults.set(newValue.rawValue, forKey: Keys.zoomProfile)
            objectWillChange.send()
        }
    }

    var routeType: String {
        get {
            return userDefaults.string(forKey: Keys.routeType) ?? "car"
        }
        set {
            userDefaults.set(newValue, forKey: Keys.routeType)
            objectWillChange.send()
            NotificationCenter.default.post(
                name: Self.routeTypeChangedNotification,
                object: nil,
                userInfo: ["routeType": newValue]
            )
        }
    }

    static let routeTypeChangedNotification = Notification.Name("RouteTypeChanged")
    

    // MARK: - SDK Tools
    var distanceToolEnabled: Bool {
        get {
            return userDefaults.bool(forKey: Keys.distanceToolEnabled)
        }
        set {
            userDefaults.set(newValue, forKey: Keys.distanceToolEnabled)
            objectWillChange.send()
        }
    }
    
    var areaToolEnabled: Bool {
        get {
            return userDefaults.bool(forKey: Keys.areaToolEnabled)
        }
        set {
            userDefaults.set(newValue, forKey: Keys.areaToolEnabled)
            objectWillChange.send()
        }
    }

    /// Yakıt Tipi (0 = Dizel, 1 = Benzin, 2 = LPG)
    var fuelType: Int {
        get {
            return userDefaults.object(forKey: Keys.fuelType) as? Int ?? FuelType.gasoline.rawValue
        }
        set {
            userDefaults.set(newValue, forKey: Keys.fuelType)
            objectWillChange.send()
        }
    }

    /// Ortalama Yakıt Tüketimi (Litre / 100km)
    var averageFuelConsumption: Double {
        get {
            return userDefaults.object(forKey: Keys.averageFuelConsumption) as? Double ?? 0.0
        }
        set {
            userDefaults.set(newValue, forKey: Keys.averageFuelConsumption)
            objectWillChange.send()
        }
    }

    // MARK: - App Language
    /// Kullanıcının seçtiği uygulama dili (Android `getUserLanguage`); seçim yapılmadıysa nil.
    var userLanguage: String? {
        guard let saved = userDefaults.string(forKey: Keys.selectedLanguage), !saved.isEmpty else {
            return nil
        }
        return saved
    }

    /// Uygulamanın aktif dili (Android `MapSettingsViewModel.systemLanguage`):
    /// kayıtlı seçim, yoksa cihaz dili.
    var systemLanguage: String {
        get {
            return userLanguage ?? LanguageChangeHelper().getLanguageCode()
        }
        set {
            userDefaults.set(newValue, forKey: Keys.selectedLanguage)
            objectWillChange.send()
        }
    }



    func isPoiVisible(_ type: PoiVisibilityType) -> Bool {
        userDefaults.object(forKey: type.storageKey) as? Bool ?? true
    }

    func setPoiVisibility(_ isVisible: Bool, for type: PoiVisibilityType) {
        userDefaults.set(isVisible, forKey: type.storageKey)
        objectWillChange.send()
        NotificationCenter.default.post(
            name: Self.poiVisibilityChangedNotification,
            object: nil,
            userInfo: [
                "poiType": type.rawValue,
                "isVisible": isVisible
            ]
        )
    }

    var hiddenPoiFilterValues: [String] {
        PoiVisibilityType.allCases
            .filter { !isPoiVisible($0) }
            .map(\.filterValue)
    }

    var hiddenPoiStyleSymbols: [String] {
        var seen = Set<String>()
        return PoiVisibilityType.allCases
            .filter { !isPoiVisible($0) }
            .flatMap(\.styleSymbols)
            .filter { seen.insert($0).inserted }
    }

}

private extension Double {
    /// Android: distanceMeter.coerceIn(5.0, 100.0)
    var clampedSnapDistance: Double {
        min(max(self, 5.0), 100.0)
    }
}
