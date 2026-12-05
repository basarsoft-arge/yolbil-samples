//
//  SpeedEnforcementController.swift
//  Yolbil Navigasyon
//
//  Ortalama hız koridoru (ve SDK'nın aynı oturumdaki sabit radar) desteği; telefon ve CarPlay.
//  Android SpeedEnforcementController.kt + SpeedEnforcementUiState.kt karşılığı:
//  - telefon ya da CarPlay paketinde (aynı anda tek) SDK oturumunu ve konuşma kuyruğunu açar,
//  - kuyruktan yalnız radar/koridor uyarılarını seslendirir (manevra sesi uygulamada kalır),
//  - koridor göstergesinin (CorridorHud) durumunu ana thread'de yayınlar.
//


import Foundation
import UIKit
import YolbilMobileSDK

// MARK: - UI durumu

/// Koridora yaklaşırken ya da koridor içindeyken hız limiti tabelasının altındaki gösterge.
struct CorridorHud: Equatable {
    let limitKmh: Int
    let approaching: Bool
    let distanceToEntryM: Double
    /// Ortalama yokken nil; eksik ortalama hiçbir zaman 0 km/sa gösterilmez.
    let averageKmh: Int?
    let aboveLimit: Bool
    let remainingM: Double
    /// Yalnız ortalama sınırın üzerindeyken: kalan yol için önerilen en yüksek sabit hız.
    let recommendedKmh: Int?
}

/// Rota önizleme kartı: seçili alternatifin koridoru ve radarları (Android RouteEnforcementSummary).
struct RouteEnforcementSummary: Equatable {
    /// Koridor yoksa nil; adı olmayan koridorda boş metin.
    let corridorName: String?
    let corridorLengthM: Double
    let corridorMinTransitSec: Double
    let corridorLimitKmh: Int
    let corridorMeasured: Bool
    let extraCorridors: Int
    let radarCount: Int
    let nearestRadarM: Double
}

/// Rotada öndeki radar: araçtan rota mesafesi ve konumu (Android UpcomingRadar).
struct UpcomingRadar {
    let distanceM: Double
    let longitude: Double
    let latitude: Double
}

/// SDK dinleyicilerinden beslenen SwiftUI durumu; her zaman ana thread'de güncellenir.
final class SpeedEnforcementUiState: ObservableObject {
    static let shared = SpeedEnforcementUiState()

    @Published private(set) var corridorHud: CorridorHud?
    @Published private(set) var routeSummary: RouteEnforcementSummary?
    /// Varış saatinin altında açılan önizleme ayrıntıları. Her yeni rota aramasında kapanır;
    /// aynı aramanın alternatifleri arasında geçerken korunur.
    @Published var summaryExpanded = false

    /// Navigasyonda öndeki en yakın radar ya da koridor kamerasına rota mesafesi (m); yoksa -1.
    /// Kamera her konumda okur: SwiftUI durumu değil, ana thread'e ait düz değer.
    var nextEnforcementAheadM: Double = -1
    /// Aktif navigasyonun rota ilerlemesi (m); navigasyon yoksa -1. Açık işaret kartının mesafesi için.
    var routeProgressM: Double = -1
    /// Uyarı verilen radara kalan mesafe (m); yoksa -1.
    var radarApproachM: Double = -1
    /// Önizlemede rota başına özet ("1 hız koridoru · 7 radar"); anahtar SDK rota sırası.
    @Published private(set) var routeSummaryLines: [Int: String] = [:]
    /// Aktif rotada öndeki radarlar, en yakın önce. Geliştirici "radara atla" düğmesi okur.
    var upcomingRadars: [UpcomingRadar] = []
    /// Geliştirici atlaması için yeterince ileride radar var (Android radarJumpAvailable).
    @Published private(set) var radarJumpAvailable = false

    private init() {}

    func publishUpcomingRadars(_ radars: [UpcomingRadar]) {
        upcomingRadars = radars
        let available = radars.contains { $0.distanceM > SpeedEnforcementController.radarJumpBeforeM + 50 }
        if radarJumpAvailable != available { radarJumpAvailable = available }
    }

    func publish(_ hud: CorridorHud?) {
        if corridorHud != hud { corridorHud = hud }
    }

    func publishSummary(_ summary: RouteEnforcementSummary?) {
        if routeSummary != summary { routeSummary = summary }
    }

    func publishSummaryLines(_ lines: [Int: String]) {
        if routeSummaryLines != lines { routeSummaryLines = lines }
    }

    func clear() {
        publish(nil)
        publishSummary(nil)
        publishSummaryLines([:])
        if summaryExpanded { summaryExpanded = false }
        nextEnforcementAheadM = -1
        routeProgressM = -1
        radarApproachM = -1
        publishUpcomingRadars([])
    }
}

// MARK: - Denetleyici

final class SpeedEnforcementController {
    static let shared = SpeedEnforcementController()
    /// Geliştirici atlaması: simülasyon bir sonraki radarın bu kadar metre önüne taşınır.
    static let radarJumpBeforeM = 1100.0

    // CorridorState / ItemKind / SettingsState ham değerleri (SDK enum sırası).
    private enum CorridorStateRaw {
        static let approaching = 1
        static let active = 2
        static let partial = 3
        static let uncertain = 4
    }
    private static let settingsStateReady = 4

    // Ana thread'e özel durum.
    private weak var activeBundle: YBYolbilNavigationBundle?
    private var enforcement: YBNavigationSpeedEnforcement?
    private var speechQueue: YBNavigationSpeechQueue?
    // SWIG director'ları kimse tutmazsa kaybolur: dinleyiciler burada güçlü tutulur.
    private var bundleListener: BundleListener?
    private var speechListener: SpeechListener?
    private var foregroundObserver: NSObjectProtocol?
    private let speechPlayer = EnforcementSpeechPlayer()

    private init() {
        foregroundObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.willEnterForegroundNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            // Ayarları tazeler, başarısız eşleşmeleri yeniden dener (SDK içinde sınırlı).
            _ = self?.enforcement?.refreshAfterForeground()
        }
    }

    /// Paket kurucusunda (yalnız telefon) çağrılır. Yaya rotalarında hız denetimi yoktur.
    static func configure(_ builder: YBYolbilNavigationBundleBuilder?, routeType: RouteType) {
        guard let builder else { return }
        // Hız denetimi Yerli Navigasyon gateway'ine token ile bağlanır; V1 builder'da açılırsa SDK
        // istisna fırlatır, servicesopt V2'de (apiKey) ise karşılığı yoktur.
        let enabled = routeType != .pedestrian && Constants.API.gatewayTokenFeaturesEnabled
        builder.setSpeedEnforcementEnabled(enabled)
        builder.setSpeechQueueEnabled(enabled)
    }

    /// Paket hız denetimine açılmış mı (yaya değil). SDK gateway paketinde oturumu her zaman oluşturur,
    /// yayada yalnız kapalı başlatır; bu yüzden "oturum var mı" yetmez. `isEnabled` da kullanılamaz:
    /// bağlanan oturum attach'te açılır, ayrılan oturum detach'te kapatılır. `configure` hız
    /// denetimini ve konuşma kuyruğunu birlikte açtığı için kuyruğun varlığı belirleyicidir.
    static func isEnforcementBundle(_ bundle: YBYolbilNavigationBundle) -> Bool {
        bundle.getSpeedEnforcement() != nil && bundle.getSpeechQueue() != nil
    }

    /// `NavigationService.navigationBundle` değiştiğinde çağrılır. Hız denetimi açılmamış paketler
    /// (yaya) yok sayılır. `car`: CarPlay paketi.
    func bundleChanged(from old: YBYolbilNavigationBundle?, to new: YBYolbilNavigationBundle?, car: Bool) {
        runOnMain {
            if let old, old === self.activeBundle, old !== new {
                self.detach()
            }
            if let new {
                if new === self.activeBundle {
                    // Önizlemede bağlanmış paket navigasyona devredildi.
                    self.ownedByNavigation = Self.isEnforcementBundle(new)
                } else if Self.isEnforcementBundle(new) {
                    self.attach(new, car: car)
                    self.ownedByNavigation = true
                }
            }
        }
    }

    /// Rota önizlemesinin paketi kuruldu: işaretler ve rota özeti çalışır; uyarı ve ses navigasyonda.
    /// Navigasyon sürerken kurulan paketler aktif oturuma dokunmaz.
    func attachPreview(_ bundle: YBYolbilNavigationBundle, car: Bool) {
        runOnMain {
            guard !self.ownedByNavigation, bundle !== self.activeBundle else { return }
            guard Self.isEnforcementBundle(bundle) else {
                // Yaya önizlemesi: önceki (araç) önizlemenin oturumu bırakılır.
                if self.activeBundle != nil || self.enforcement != nil { self.detach() }
                return
            }
            self.attach(bundle, car: car)
        }
    }

    /// Bağlı paket CarPlay'in mi.
    private(set) var isCar = false

    /// Önizleme kapatıldı (rota temizlendi): yalnız önizleme oturumu bırakılır.
    func releasePreview(_ bundle: YBYolbilNavigationBundle) {
        runOnMain {
            guard !self.ownedByNavigation, bundle === self.activeBundle else { return }
            self.detach()
        }
    }

    /// Aktif paket navigasyonun mu (true) yoksa rota önizlemesinin mi.
    private var ownedByNavigation = false

    /// Ayarlar ekranındaki anahtarlar için geçerli oturum.
    var currentEnforcement: YBNavigationSpeedEnforcement? { enforcement }

    /// Ses paketi oynatıcısı (uyarı kayıtları da bunda çalar); sistem TTS seçiliyken nil.
    var phoneNarrator: PhoneVoiceNarrator? {
        get { speechPlayer.narrator }
        set { runOnMain { self.speechPlayer.narrator = newValue } }
    }

    // MARK: Bağlama

    private func attach(_ bundle: YBYolbilNavigationBundle, car: Bool) {
        // Yaya paketi bağlanıp açılırsa rotada radar/koridor görünür (Android'de yok).
        guard Self.isEnforcementBundle(bundle), let session = bundle.getSpeedEnforcement() else { return }
        // Önceki paket bırakılmış (weak nil) olsa da oturumu hâlâ elimizde: her durumda kapatılır,
        // yoksa açık kalır ve bırakılan dinleyiciyi çağırabilir.
        if activeBundle != nil || enforcement != nil { detach() }
        isCar = car

        let listener = BundleListener()
        listener?.owner = self
        bundleListener = listener
        bundle.setSpeedEnforcementListener(listener)

        activeBundle = bundle
        enforcement = session
        session.setEnabled(true)
        RadarAlertPreferences.shared.apply(to: session)

        speechPlayer.reset()
        SpeedEnforcementUiState.shared.clear()

        if let queue = bundle.getSpeechQueue() {
            // Kuyruk yalnız uyarıları konuşur; manevra anonsları mevcut narrator/TTS akışında kalır.
            queue.setManeuverSpeechEnabled(false)
            queue.setManifestAlertSpeechEnabled(false)
            let speech = SpeechListener()
            speech?.owner = self
            speechListener = speech
            queue.setListener(speech)
            speechQueue = queue
        }

        if car {
            // Araçta bilgi kartı yok.
            disableSdkCallout(bundle)
        } else {
            // İşaret dokunuşunda bilgi kartını uygulama çizer (SpeedEnforcementCallout); SDK'nınki kapatılır.
            useAppCallout(bundle)
            let map = MapListener()
            map?.owner = self
            mapListener = map
            bundle.setSpeedEnforcementMapListener(map)
        }
        Logger.log("SpeedEnforcement: bağlandı (car=\(car), speechQueue=\(speechQueue != nil))", level: .info)
    }

    private var mapListener: MapListener?

    private func disableSdkCallout(_ bundle: YBYolbilNavigationBundle) {
        SpeedEnforcementCallout.shared.close()
        guard let style = bundle.getSpeedEnforcementMapStyle(), style.isCalloutEnabled() else { return }
        style.setCalloutEnabled(false)
        bundle.setSpeedEnforcementMapStyle(style)
    }

    private func useAppCallout(_ bundle: YBYolbilNavigationBundle) {
        guard let style = bundle.getSpeedEnforcementMapStyle() else { return }
        SpeedEnforcementCallout.shared.markerSizes = .init(
            radar: CGFloat(style.getRadarSize()),
            approaching: CGFloat(style.getRadarApproachingSize()),
            dot: CGFloat(style.getRadarDotSize()),
            corridor: CGFloat(style.getCorridorMarkerSize())
        )
        if style.isCalloutEnabled() {
            style.setCalloutEnabled(false)
            bundle.setSpeedEnforcementMapStyle(style)
        }
        SpeedEnforcementCallout.shared.close()
    }

    fileprivate func onMarkerClicked(_ info: YBSpeedEnforcementMapClickInfo, from listener: MapListener) {
        // SDK thread'i: değerler burada kopyalanır, kart ana thread'de açılır.
        guard let content = SpeedEnforcementCallout.content(of: info) else { return }
        DispatchQueue.main.async {
            guard listener === self.mapListener else { return }
            SpeedEnforcementCallout.shared.show(content)
        }
    }

    /// Paket bırakıldı (navigasyon bitti, rota kapandı ya da yeni paket geldi):
    /// eski oturum bir daha çizmemeli, uyarmamalı, konuşmamalı.
    private func detach() {
        enforcement?.setEnabled(false)
        // Paket bırakılmış olabilir: dinleyici doğrudan oturumdan da kaldırılır.
        enforcement?.setListener(nil)
        speechQueue?.setListener(nil)
        activeBundle?.setSpeedEnforcementListener(nil)
        activeBundle?.setSpeedEnforcementMapListener(nil)
        bundleListener?.owner = nil
        speechListener?.owner = nil
        mapListener?.owner = nil
        bundleListener = nil
        speechListener = nil
        mapListener = nil
        enforcement = nil
        speechQueue = nil
        activeBundle = nil
        ownedByNavigation = false
        isCar = false
        speechPlayer.reset()
        SpeedEnforcementUiState.shared.clear()
        SpeedEnforcementCallout.shared.close()
        Logger.log("SpeedEnforcement: ayrıldı", level: .info)
    }

    // MARK: SDK olayları

    fileprivate func onSnapshot(_ snapshot: YBSpeedEnforcementSnapshot, from listener: BundleListener) {
        // Sunucu onaylı değer (READY: web ya da başka cihaz) ayar anahtarlarını günceller.
        if snapshot.getSettingsState().rawValue == Self.settingsStateReady,
           let settings = snapshot.getSettings() {
            RadarAlertPreferences.shared.onServerSettings(settings)
        }
        // SDK işçi thread'i: değerler burada kopyalanır, ana thread'de yayınlanır.
        let hud = Self.hud(of: snapshot)
        let summary = Self.summary(of: snapshot)
        let navigating = snapshot.isNavigating()
        let progress = navigating ? snapshot.getRouteProgressM() : -1
        let ahead = Self.nextEnforcementAhead(of: snapshot)
        let radar = Self.radarApproach(of: snapshot)
        let lines = Self.summaryLines(of: snapshot)
        let radars = Self.upcomingRadars(of: snapshot)
        DispatchQueue.main.async {
            guard listener === self.bundleListener else { return }
            let state = SpeedEnforcementUiState.shared
            state.routeProgressM = progress
            state.nextEnforcementAheadM = ahead
            state.radarApproachM = radar
            state.publish(hud)
            state.publishSummary(summary)
            state.publishSummaryLines(lines)
            state.publishUpcomingRadars(radars)
        }
    }

    /// Navigasyonda öndeki radarlar (Android SpeedEnforcementUi.upcomingRadarsOf).
    static func upcomingRadars(of snapshot: YBSpeedEnforcementSnapshot) -> [UpcomingRadar] {
        guard snapshot.isNavigating() else { return [] }
        var radars: [UpcomingRadar] = []
        for index in 0..<Int(snapshot.getUpcomingCount()) {
            guard let item = snapshot.getUpcoming(Int32(index)),
                  item.getKind().rawValue == itemKindRadar,
                  let radar = item.getRadar() else { continue }
            radars.append(UpcomingRadar(distanceM: item.getDistanceM(),
                                        longitude: radar.getLongitude(),
                                        latitude: radar.getLatitude()))
        }
        return radars
    }

    /// Görsel uyarılı en yakın radara mesafe (karşı şerit hariç); yoksa -1.
    static func radarApproach(of snapshot: YBSpeedEnforcementSnapshot) -> Double {
        guard snapshot.isNavigating(), let settings = snapshot.getSettings(),
              settings.isFixedRadarEnabled(), settings.isVisualAlertEnabled() else { return -1 }
        var nearest = -1.0
        for index in 0..<Int(snapshot.getRadarCount()) {
            guard let radar = snapshot.getRadar(Int32(index)),
                  radar.isVisual(), !radar.isOppositeCarriagewayPossible() else { continue }
            let distance = radar.getDistanceToRadarM()
            if nearest < 0 || distance < nearest { nearest = distance }
        }
        return nearest
    }

    /// Rota başına "1 hız koridoru · 7 radar"; anahtar SDK rota sırası.
    static func summaryLines(of snapshot: YBSpeedEnforcementSnapshot) -> [Int: String] {
        guard !snapshot.isNavigating(), let settings = snapshot.getSettings() else { return [:] }
        var lines: [Int: String] = [:]
        for index in 0..<Int(snapshot.getRouteCount()) {
            guard let summary = snapshot.getRouteSummary(Int32(index)),
                  summary.getState().rawValue == routeMatchReady else { continue }
            var parts: [String] = []
            let corridors = Int(summary.getCorridorCount())
            if corridors > 0 && settings.isAverageSpeedCorridorEnabled() {
                parts.append(String(format: String(localized: "%lld hız koridoru", bundle: LanguageChangeHelper.bundle), corridors))
            }
            let radars = Int(summary.getRadarCount())
            if radars > 0 && settings.isFixedRadarEnabled() {
                parts.append(String(format: String(localized: "%lld radar", bundle: LanguageChangeHelper.bundle), radars))
            }
            if !parts.isEmpty { lines[index] = parts.joined(separator: " · ") }
        }
        return lines
    }

    // MARK: Önizleme özeti ve kamera (Android SpeedEnforcementUi.summaryOf / nextEnforcementAheadM)

    private static let routeMatchReady = 2
    private static let itemKindRadar = 0

    /// Değerler SDK nesnelerinden kopyalanır: anlık görüntü her an değişebilir.
    static func summary(of snapshot: YBSpeedEnforcementSnapshot) -> RouteEnforcementSummary? {
        guard !snapshot.isNavigating(), snapshot.getRouteCount() > 0 else { return nil }
        let index = snapshot.getSelectedRouteIndex()
        guard index >= 0, index < snapshot.getRouteCount(),
              let summary = snapshot.getRouteSummary(index),
              summary.getState().rawValue == routeMatchReady,
              let settings = snapshot.getSettings() else { return nil }
        // Ayarlarda kapatılan tür önizlemede de gösterilmez.
        let radarCount = settings.isFixedRadarEnabled() ? Int(summary.getRadarCount()) : 0
        let corridorCount = settings.isAverageSpeedCorridorEnabled() ? Int(summary.getCorridorCount()) : 0
        guard radarCount > 0 || corridorCount > 0 else { return nil }
        let corridor = corridorCount > 0 ? summary.getCorridor(0) : nil
        return RouteEnforcementSummary(
            corridorName: corridor.map { $0.hasName() ? ($0.getName() ?? "") : "" },
            corridorLengthM: corridor?.getLengthM() ?? 0,
            corridorMinTransitSec: corridor?.getMinTransitSec() ?? 0,
            corridorLimitKmh: Int(corridor?.getSpeedLimitKmh() ?? 0),
            corridorMeasured: corridor != nil && summary.isCorridorMeasured(0),
            extraCorridors: max(0, corridorCount - 1),
            radarCount: radarCount,
            nearestRadarM: summary.getNearestRadarDistanceM()
        )
    }

    /// Ayarlarda hâlâ açık olan türün öndeki en yakın kamerası; gizli olanlar kadraja alınmaz.
    static func nextEnforcementAhead(of snapshot: YBSpeedEnforcementSnapshot) -> Double {
        guard snapshot.isNavigating(), let settings = snapshot.getSettings() else { return -1 }
        for index in 0..<Int(snapshot.getUpcomingCount()) {
            guard let item = snapshot.getUpcoming(Int32(index)) else { continue }
            let enabled = item.getKind().rawValue == itemKindRadar
                ? settings.isFixedRadarEnabled()
                : settings.isAverageSpeedCorridorEnabled()
            if enabled { return item.getDistanceM() }
        }
        return -1
    }

    fileprivate func onSpeak(_ item: YBNavigationSpeechItem, from listener: SpeechListener) {
        let sequence = item.getSequence()
        let text = item.getText() ?? ""
        var names: [String] = []
        if let vector = item.getVoiceNames() {
            for index in 0..<Int(vector.size()) {
                if let name = vector.get(Int32(index)), !name.isEmpty { names.append(name) }
            }
        }
        DispatchQueue.main.async {
            guard listener === self.speechListener, let queue = self.speechQueue else { return }
            let settings = SettingsManager.shared
            // Sesli yönlendirme kapalı: hiçbir şey çalınmaz, kuyruk hemen serbest bırakılır.
            guard settings.voiceGuidanceEnabled, settings.voiceGuidanceMode != .disabled else {
                queue.onSpeechFinished(sequence)
                return
            }
            // Bip modunda 2. derece uyarılar seslendirilmez ve kuyruk hemen serbest bırakılır.
            guard !GuidanceBeep.shared.silences(item) else {
                queue.onSpeechFinished(sequence)
                return
            }
            // Denetleyici tekil (singleton); bırakılmış paketin kuyruğuna onay gönderilmez.
            self.speechPlayer.play(sequence: sequence, text: text, clipNames: names) { [weak queue] in
                guard let queue, queue === self.speechQueue else { return }
                queue.onSpeechFinished(sequence)
            }
        }
    }

    fileprivate func onCancelSpeech(_ sequence: Int64, from listener: SpeechListener) {
        DispatchQueue.main.async {
            guard listener === self.speechListener else { return }
            // Çalan bir şey yoksa oynatıcı tamamlamayı hemen bildirir.
            if !self.speechPlayer.cancel(sequence: sequence) {
                self.speechQueue?.onSpeechFinished(sequence)
            }
        }
    }

    // MARK: Gösterge hesabı (Android SpeedEnforcementUi.hudOf)

    static func hud(of snapshot: YBSpeedEnforcementSnapshot) -> CorridorHud? {
        guard snapshot.isNavigating() else { return nil }
        // Koridor uyarıları ya da görsel uyarılar ayarlardan kapalıysa gösterge de yok.
        guard let settings = snapshot.getSettings(),
              settings.isAverageSpeedCorridorEnabled(),
              settings.isVisualAlertEnabled() else { return nil }

        var approaching: YBCorridorProgress?
        for index in 0..<Int(snapshot.getCorridorCount()) {
            guard let progress = snapshot.getCorridor(Int32(index)) else { continue }
            let state = progress.getState().rawValue
            // Koridor içi. Onaylı giriş yoksa (rota koridor içinde başladı, giriş kamerasında GPS
            // kayboldu) ortalama da yoktur; sürücüye yine koridor olduğu ve kalan yol söylenir.
            let inside = (progress.hasEntryTime() &&
                          (state == CorridorStateRaw.active || state == CorridorStateRaw.uncertain)) ||
                state == CorridorStateRaw.partial
            if inside {
                let hasAverage = progress.hasAverageSpeed()
                let above = hasAverage && progress.isAverageAboveLimit()
                return CorridorHud(
                    limitKmh: Int(progress.getCorridor()?.getSpeedLimitKmh() ?? 0),
                    approaching: false,
                    distanceToEntryM: 0,
                    // Yukarı yuvarlanır: sürücü kameranın ölçtüğünden azını görmez, 110,3 kırmızı 110 değil
                    // kırmızı 111 olarak görünür. Epsilon tam 80,0'ı 80'de tutar.
                    averageKmh: hasAverage ? Int((progress.getAverageSpeedKmh() - 1e-6).rounded(.up)) : nil,
                    aboveLimit: above,
                    remainingM: progress.getRemainingDistanceM(),
                    recommendedKmh: (progress.hasRecommendedMaxSpeed() && progress.isAverageAboveLimit())
                        ? Int(progress.getRecommendedMaxSpeedKmh()) : nil
                )
            }
            if state == CorridorStateRaw.approaching && approaching == nil {
                approaching = progress
            }
        }
        guard let next = approaching else { return nil }
        return CorridorHud(
            limitKmh: Int(next.getCorridor()?.getSpeedLimitKmh() ?? 0),
            approaching: true,
            distanceToEntryM: next.getDistanceToEntryM(),
            averageKmh: nil,
            aboveLimit: false,
            remainingM: next.getCorridor()?.getLengthM() ?? 0,
            recommendedKmh: nil
        )
    }

    private func runOnMain(_ work: @escaping () -> Void) {
        if Thread.isMainThread { work() } else { DispatchQueue.main.async(execute: work) }
    }

    // MARK: SDK dinleyicileri

    fileprivate final class BundleListener: YBSpeedEnforcementListener {
        weak var owner: SpeedEnforcementController?

        override func onSpeedEnforcementChanged(_ snapshot: YBSpeedEnforcementSnapshot!) {
            guard let snapshot, let owner else { return }
            owner.onSnapshot(snapshot, from: self)
        }

        override func onCorridorEntered(_ progress: YBCorridorProgress!) {
            Logger.log("SpeedEnforcement: koridora girildi (\(progress?.getCorridorId() ?? "-"))", level: .info)
        }

        override func onCorridorExited(_ progress: YBCorridorProgress!) {
            guard let progress else { return }
            let average = progress.hasAverageSpeed() ? "\(Int(progress.getAverageSpeedKmh())) km/sa" : "ölçülemedi"
            Logger.log("SpeedEnforcement: koridordan çıkıldı, ortalama \(average)", level: .info)
        }

        override func onCorridorClosed(_ progress: YBCorridorProgress!) {
            Logger.log("SpeedEnforcement: koridor kapandı (\(progress?.getCorridorId() ?? "-"))", level: .info)
        }
    }

    fileprivate final class MapListener: YBSpeedEnforcementMapListener {
        weak var owner: SpeedEnforcementController?

        override func onMarkerClicked(_ info: YBSpeedEnforcementMapClickInfo!) -> Bool {
            guard let info, let owner else { return false }
            owner.onMarkerClicked(info, from: self)
            return true
        }
    }

    fileprivate final class SpeechListener: YBNavigationSpeechListener {
        weak var owner: SpeedEnforcementController?

        override func onSpeak(_ item: YBNavigationSpeechItem!) {
            guard let item else { return }
            owner?.onSpeak(item, from: self)
        }

        override func onCancelSpeech(_ sequence: Int64) {
            owner?.onCancelSpeech(sequence, from: self)
        }
    }
}

// MARK: - Uyarı seslendirme

/// Kuyruktan gelen uyarıyı çalar ve bitişini (bitti, kesildi, iptal) tam bir kez bildirir
/// (Android playClips / speakTracked). Türkçe ve uygulama ses paketi seçiliyken kayıtlar, manevra
/// sesleriyle aynı oynatıcıda (PhoneVoiceNarrator → AssetsVoiceNarrator) çalınır. Pakette kayıt yoksa,
/// dil farklıysa ya da sistem TTS seçiliyse (narrator yok) metin TTS ile okunur.
private final class EnforcementSpeechPlayer {
    private struct Playback {
        let sequence: Int64
        let text: String
        let clipNames: [String]
        var ttsToken: String?
        var onNarrator = false
        var cancelled = false
        let completion: () -> Void
    }

    /// Telefon navigasyonunun ses paketi oynatıcısı; sistem TTS seçiliyken nil.
    weak var narrator: PhoneVoiceNarrator? {
        didSet {
            // Ses ayarı değişip oynatıcı yenilendi: eskisinde çalan uyarı kapatılır, kuyruk takılmaz.
            guard oldValue !== narrator, current?.onNarrator == true else { return }
            current?.cancelled = true
            oldValue?.cancelWarningVoices()
            if current?.onNarrator == true { finishCurrent() }
        }
    }
    private var current: Playback?
    private var pending: [Playback] = []

    func play(sequence: Int64, text: String, clipNames: [String], completion: @escaping () -> Void) {
        let item = Playback(sequence: sequence, text: text, clipNames: clipNames, completion: completion)
        if clipNames.isEmpty && text.isEmpty {
            completion()
            return
        }
        // SDK tek seferde bir uyarı gönderir; yine de sıra korunur.
        if current != nil {
            pending.append(item)
            return
        }
        start(item)
    }

    /// Bu sıradaki uyarıyı durdurur; tamamlama bir kez çalışır. Bilinmeyen sıra için false.
    func cancel(sequence: Int64) -> Bool {
        if let index = pending.firstIndex(where: { $0.sequence == sequence }) {
            pending.remove(at: index).completion()
            return true
        }
        guard let playing = current, playing.sequence == sequence else { return false }
        current?.cancelled = true
        if playing.onNarrator {
            // Narrator'ın bitiş geri çağrısı tamamlamayı tetikler; manevra sesine dokunulmaz.
            narrator?.cancelWarningVoices()
        } else if let token = playing.ttsToken {
            // cancelTracked tamamlamayı tetikler.
            VoiceGuidanceManager.shared.cancelTracked(token)
        }
        // Geri çağrı gelmediyse (narrator bırakıldı) burada bitir; finishCurrent tekrar çağrıya dayanıklı.
        if current?.sequence == sequence { finishCurrent() }
        return true
    }

    /// Bekleyen ve çalan her şeyi tamamlanmış sayıp durdurur.
    func reset() {
        let playing = current
        let waiting = pending
        current = nil
        pending.removeAll()
        // current önce temizlendi: iptal geri çağrıları yeni bir oturumu bitiremez.
        if playing?.onNarrator == true { narrator?.cancelWarningVoices() }
        if let token = playing?.ttsToken { VoiceGuidanceManager.shared.cancelTracked(token) }
        playing?.completion()
        waiting.forEach { $0.completion() }
    }

    private func start(_ item: Playback) {
        current = item
        let sequence = item.sequence
        let clips = item.clipNames.isEmpty ? "-" : item.clipNames.joined(separator: ",")
        let isTurkish = SettingsManager.shared.systemLanguage.lowercased().hasPrefix("tr")
        if let narrator, isTurkish, !item.clipNames.isEmpty,
           narrator.playVoices(item.clipNames, onFinished: { [weak self] outcome in
               guard let self, self.current?.sequence == sequence else { return }
               if outcome.needsFallback && self.current?.cancelled != true {
                   // Kayıt duyulmadı: uyarı kaybolmasın, metin TTS ile okunur.
                   Self.log(sequence, "TTS'e düştü (\(outcome.rawValue))", item.text, clips)
                   self.current?.onNarrator = false
                   self.speak()
               } else {
                   Self.log(sequence, outcome.rawValue, item.text, clips)
                   self.finishCurrent()
               }
           }) {
            if current?.sequence == sequence { current?.onNarrator = true }
            return
        }

        let reason: String
        if narrator == nil { reason = "ses paketi yok (TTS sesi seçili)" }
        else if !isTurkish { reason = "uygulama dili Türkçe değil" }
        else if item.clipNames.isEmpty { reason = "SDK kayıt adı göndermedi" }
        else { reason = "pakette kayıt eksik" }
        Self.log(sequence, "TTS ile okunuyor (\(reason))", item.text, clips)
        speak()
    }

    /// Her uyarı için tek satır: hangi kayıtlar istendi ve nasıl çalındı.
    private static func log(_ sequence: Int64, _ result: String, _ text: String, _ clips: String) {
        Logger.log("SpeedEnforcement: ses #\(sequence) \(result) | metin='\(text)' kayıtlar=[\(clips)]", level: .info)
    }

    private func speak() {
        guard let item = current else { return }
        guard !item.text.isEmpty else { return finishCurrent() }
        let sequence = item.sequence
        let token = VoiceGuidanceManager.shared.speakTracked(item.text) { [weak self] in
            guard let self, self.current?.sequence == sequence else { return }
            self.finishCurrent()
        }
        if current?.sequence == sequence { current?.ttsToken = token }
    }

    private func finishCurrent() {
        guard let done = current else { return }
        current = nil
        done.completion()
        if !pending.isEmpty {
            start(pending.removeFirst())
        }
    }
}
