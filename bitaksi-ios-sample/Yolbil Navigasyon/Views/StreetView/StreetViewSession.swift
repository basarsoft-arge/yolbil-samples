//
//  StreetViewSession.swift
//  Yolbil Navigasyon
//
//  Android karsiligi: app/src/main/java/com/basarsoft/connectedyolbil/streetview/
//  StreetViewSession.kt (53-street-view). Kararlari ortak C++ cekirdek veriyor;
//  bu sinif yalniz UI ve harita adaptorudur.
//

import Combine
import CoreLocation
import Foundation
import UIKit
import YolbilMobileSDK

/// Street View'un haritaya ve konuma erismek icin ihtiyac duydugu baglar.
///
/// Android'de bunlarin hepsi `mapRuntimeController` uzerinden okunuyor. iOS'ta
/// karsiliklari `BaseMapViewModel`de durdugu icin oturumu view model'e
/// baglamak yerine bu kucuk sozlesme kullaniliyor.
protocol StreetViewMapContext: AnyObject {
    var streetViewMapView: YolbilMapViewProtocol? { get }
    var streetViewBlueDotDataSource: YBBlueDotDataSource? { get }
    /// Kapsama katmani bunun altina eklenir; yoksa en uste gider.
    var streetViewCoverageAnchorLayer: YBLayer? { get }
    var streetViewLocationSource: GPSLocationSource? { get }
    /// Son gercek konum; panorama konumu bu kaynaga yazilmaz.
    var streetViewCurrentLocation: CLLocation? { get }
    /// Navigasyon suruyorsa konum akisina hic dokunulmaz.
    var streetViewIsNavigating: Bool { get }
    var streetViewMapService: MapService { get }
}

/// Ornek uygulamanin Street View oturumu.
///
/// Uc kip var:
///  - `.off`     Street View kapali, harita normal.
///  - `.picking` Kapsama cizgileri haritada; kullanici bir sokaga dokunacak.
///  - `.open`    Panorama acik; ekranin yarisi Street View, yarisi harita.
///
/// SDK haritayi devralmaz: dokunma `PhoneMapViewModel.handleMapClick` icinden
/// gecer, kapsama katmanini da uygulama ekler.
///
/// Konum gostergesi icin **ayri bir isaretci kullanilmaz**: uygulamanin kendi
/// mavi noktasi panoramanin konumuna ve bakis yonune surulur (bkz. `showOnMap`).
final class StreetViewSession: ObservableObject {

    enum Mode {
        case off
        case picking
        case open
    }

    @Published private(set) var mode: Mode = .off
    @Published private(set) var panorama: YBStreetViewPanorama?
    @Published private(set) var address: String?
    @Published private(set) var displayStreetName: String?
    @Published private(set) var loading = false
    @Published private(set) var message: String?

    /// Panoramadaki canli bakis acisi (derece, 0 = kuzey); pusulayi surer.
    @Published private(set) var cameraHeading: Double = 0

    /// Panorama tam ekran mi; harita yarisi gizlenir.
    @Published private(set) var expanded = false

    private let origin: String
    private weak var context: StreetViewMapContext?
    private let searchService: GatewaySearchService

    // Ortak Android/iOS SDK oturumu karar verir.
    private let controller: YBStreetViewController
    private var coverage: YBStreetViewCoverage?
    private var binding: YBStreetViewBinding?
    private weak var viewer: YBStreetViewPanoramaView?

    private var controllerListener: ControllerListener?
    private var viewDelegate: ViewDelegate?

    private var released = false

    // Adres sunumu eski uygulama ters-geokod yolunu izler; oturum yonetimi SDK'da.
    private var addressEpoch = 0
    private var addressPanoramaId: String?
    private var resolvedAddress: String?
    private var resolvedStreetName: String?

    private var blueDotDetached = false
    /// Her panorama icin artar; geciken yeniden-yazma bloklari bununla gecersizlenir.
    private var blueDotPinGeneration = 0
    private var blueDotSmoothing: Bool?
    private var blueDotUncertainVisual: Bool?
    private var blueDotPedestrianCone: Bool?
    private var locationPaused = false

    private static let coverageMinZoom: Float = 13
    private static let directionAccuracyDegrees: Float = 1

    init(
        origin: String,
        context: StreetViewMapContext,
        searchService: GatewaySearchService = GatewaySearchService()
    ) {
        self.origin = origin
        self.context = context
        self.searchService = searchService
        self.controller = YBStreetViewController(origin: origin)

        // SWIG'in -(id)init'i Swift'e init! olarak geliyor; dinleyici optional.
        let listener = ControllerListener()
        let delegate = ViewDelegate()
        self.controllerListener = listener
        self.viewDelegate = delegate
        listener?.session = self
        delegate.session = self

        // Adres sunumu yalnizca eski uygulama ters-geokod yolunu kullanir.
        controller.setAddressLookupEnabled(false)
    }

    // MARK: - Durum

    fileprivate func applyState(_ state: YBStreetViewSessionState) {
        let previousId = panorama?.getId()
        let committed = state.getPanorama()
        if committed?.getId() != previousId { clearAddressResolution() }

        switch state.getMode() {
        case .STREET_VIEW_MODE_PICKING: mode = .picking
        case .STREET_VIEW_MODE_OPEN: mode = .open
        default: mode = .off
        }
        loading = state.isLoading()
        panorama = committed

        if let committed, committed.getId() != previousId {
            showOnMap(committed)
        } else if committed == nil, previousId != nil {
            releaseBlueDot()
            address = nil
            displayStreetName = nil
            viewer?.setStreetName("")
        }

        let serviceStreetName = state.getStreetName()
        displayStreetName = resolvedStreetName
            ?? (serviceStreetName?.isEmpty == false ? serviceStreetName : nil)
        address = resolvedAddress

        // Yeni panorama yoldayken eski yol adini yazdirmayalim.
        if controller.getState()?.getPendingPanorama() == nil, let resolvedStreetName {
            viewer?.setStreetName(resolvedStreetName)
        }
        if let committed, mode == .open { resolveAddress(committed) }
        if mode != .open { expanded = false }
    }

    fileprivate func reportNoCoverage() {
        message = String(localized: "Bu konumda sokak görüntüsü bulunmamaktadır.", bundle: LanguageChangeHelper.bundle)
    }

    fileprivate func reportError(_ kind: YBStreetViewErrorKind, reason: String?) {
        switch kind {
        case .STREET_VIEW_ERROR_NETWORK:
            message = String(localized: "Bağlantı kurulamadı veya sokak görüntüsü yüklenemedi", bundle: LanguageChangeHelper.bundle)
        case .STREET_VIEW_ERROR_AUTH:
            message = String(localized: "Oturum doğrulanamadı", bundle: LanguageChangeHelper.bundle)
        case .STREET_VIEW_ERROR_CANCELLED:
            message = nil
        default:
            message = String(localized: "Sokak görüntüsü açılamadı", bundle: LanguageChangeHelper.bundle)
        }
        print("StreetView: hata \(kind.rawValue) \(reason ?? "")")
    }

    // MARK: - Goruntuleyici

    /// Goruntuleyici olusturuldugunda baglanir.
    func attachViewer(_ view: YBStreetViewPanoramaView) {
        binding?.close()
        viewer = view
        guard let controllerListener, let viewDelegate else { return }
        binding = YBStreetViewBinding(
            controller: controller,
            view: view,
            listener: controllerListener,
            viewDelegate: viewDelegate
        )
    }

    func detachViewer() {
        binding?.close()
        binding = nil
        viewer = nil
    }

    fileprivate func cameraChanged(heading: Double) {
        let navigating = context?.streetViewIsNavigating == true
        // Mavi noktanin yonu panoramadaki bakisi takip eder.
        if navigating { releaseBlueDot() }
        if mode == .open, blueDotDetached, !navigating,
           controller.getState()?.getPendingPanorama() == nil {
            context?.streetViewBlueDotDataSource?.setDirectionInfo(
                coneRotation(heading),
                accuracyDegree: Self.directionAccuracyDegrees
            )
        }
        cameraHeading = heading
    }

    fileprivate func linkSelected(panoramaId: String?) {
        if mode == .open, panoramaId != nil { message = nil }
    }

    /// Panorama uzerindeki bir isaretcinin baglantisini acar.
    ///
    /// Hedefi baska bir panorama olan isaretciyi goruntuleyici kendi isliyor;
    /// burada yalniz dis baglantilar kaliyor.
    fileprivate func markerSelected(json: String?) {
        guard mode == .open,
              let json, let data = json.data(using: .utf8),
              let marker = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        else { return }

        let target = (marker["targetPanoramaId"] as? String) ?? ""
        if !target.isEmpty && target != "null" { return }

        guard let raw = marker["targetUrl"] as? String,
              let url = URL(string: raw),
              let scheme = url.scheme?.lowercased(),
              scheme == "https" || scheme == "http"
        else { return }

        UIApplication.shared.open(url, options: [:]) { [weak self] opened in
            if !opened { self?.message = String(localized: "Bağlantı açılamadı", bundle: LanguageChangeHelper.bundle) }
        }
    }

    // MARK: - Onden hazirlik

    /// Goruntuleyiciyi ve kapsama katmanini onden hazirlar.
    ///
    /// Kapsama katmani burada gorunmez olarak kuruluyor: baglanti ve gateway
    /// belirteci isitiliyor, anahtara basildiginda yapilacak tek is katmani
    /// gorunur yapmak kaliyor. Referans uygulamanin cizgileri aninda
    /// gostermesinin sebebi de bu — katmani her acilista kurup yikmiyor.
    func prewarm() {
        viewer?.prewarm()
        controller.prewarm()
        ensureCoverage()?.prewarm()
    }

    @discardableResult
    private func ensureCoverage() -> YBStreetViewCoverage? {
        if let coverage { return coverage }
        guard let mapView = context?.streetViewMapView,
              let layers = mapView.getLayers(),
              let created = YBStreetViewCoverage(origin: origin),
              let layer = created.getLayer()
        else { return nil }

        created.setVisible(false)
        // Kapsama altliktan sonra, trafik ve konum isaretlerinden once cizilir.
        // En uste eklemek mavi noktayi ve harita overlay'lerini ortuyordu.
        if let anchor = context?.streetViewCoverageAnchorLayer,
           let index = (0..<layers.count()).first(where: { layers.get($0) == anchor }) {
            layers.insert(index, layer: layer)
        } else {
            layers.add(layer)
        }
        coverage = created
        return created
    }

    // MARK: - Kip gecisleri

    /// Katman sayfasindaki Street View anahtari: kapsama kipini acar veya kapatir.
    func toggle() {
        if mode == .off { startPicking() } else { stop() }
    }

    var isActive: Bool { mode != .off }

    private func startPicking() {
        message = nil
        if let mapView = context?.streetViewMapView, mapView.getZoom() < Self.coverageMinZoom {
            mapView.setZoom(16, durationSeconds: 0.4)
        }
        // Katman bir kez kurulur ve haritada kalir; acip kapamak yalniz gorunurluk.
        ensureCoverage()?.setVisible(true)
        controller.startPicking()
        viewer?.prewarm()
    }

    /// Kapsama kipindeyken haritaya dokunmayi tuketir.
    ///
    /// Android'de bu `MapEventDispatcher`'a eklenen bir handler; iOS'ta harita
    /// olay dinleyicisi tek ve bir kez atandigi icin `handleMapClick` basinda
    /// cagirmak yetiyor.
    func consumeMapClick(_ clickInfo: YBMapClickInfo) -> Bool {
        guard mode != .off else { return false }
        guard clickInfo.getClickType() == .CLICK_TYPE_SINGLE else { return false }
        guard let clickPos = clickInfo.getClickPos(),
              let projection = context?.streetViewMapView?.getOptions()?.getBaseProjection(),
              let wgs84 = projection.toWgs84(clickPos)
        else { return false }
        message = nil
        controller.open(at: wgs84.getY(), longitude: wgs84.getX())
        return true
    }

    // MARK: - Mavi nokta

    /// Pusula acisini mavi noktanin bekledigi ekran acisina cevirir.
    ///
    /// `setDirectionInfo` saat yonunun **tersine** donen bir ekran acisi
    /// istiyor; pusula acisi ise saat yonunde artiyor. Ham aci verilince huni
    /// aynalaniyor ve ters tarafa bakiyor. SDK kendi noktasini beslerken de
    /// ayni cevrimi yapiyor (`SnapLocationPublication.cpp`).
    private func coneRotation(_ bearingDegrees: Double) -> Float {
        guard bearingDegrees.isFinite else { return 0 }
        var value = bearingDegrees.truncatingRemainder(dividingBy: 360)
        value = (360 - value).truncatingRemainder(dividingBy: 360)
        if value < 0 { value += 360 }
        return Float(value)
    }

    /// Uygulamanin mavi noktasini panoramanin konumuna tasir.
    ///
    /// Ayri bir isaretci eklenmiyor. Mavi nokta normalde GPS kaynagini
    /// dinliyor; o dinleyici birakilmazsa bir sonraki konum duzeltmesi panorama
    /// konumunu hemen eziyor. Bu yuzden kayit kaldiriliyor ve Street View
    /// kapaninca `init()` ile geri takiliyor — GPS'in kendisi durdurulmuyor,
    /// navigasyon etkilenmiyor.
    private func showOnMap(_ target: YBStreetViewPanorama) {
        guard let context, let mapView = context.streetViewMapView else { return }
        let navigating = context.streetViewIsNavigating
        if navigating { releaseBlueDot() }

        let latitude = target.getLatitude()
        let longitude = target.getLongitude()
        guard latitude.isFinite, longitude.isFinite else {
            print("StreetView: panorama konumu gecersiz, mavi nokta surulmedi")
            return
        }

        if let blueDot = context.streetViewBlueDotDataSource, !navigating {
            if !blueDotDetached {
                blueDotSmoothing = blueDot.isRotationSmoothingEnabled()
                // Mavi noktayi serbest kipte native snap proxy suruyor ve o da
                // GPS'ten besleniyor; yalniz veri kaynaginin dinleyicisini
                // birakmak yetmiyor, bir sonraki duzeltme panorama konumunu
                // hemen eziyordu. Bu yuzden panorama acikken konum akisi
                // duraklatiliyor. Navigasyon surerken buna hic girilmiyor.
                if let source = context.streetViewLocationSource {
                    source.stopLocationUpdates()
                    locationPaused = true
                } else {
                    // Kaynak yoksa akis durdurulamaz; nokta gercek konuma geri
                    // kacabilir. Cihazda bu gorulurse once buraya bakin.
                    NSLog("StreetView: GPS kaynagi yok, konum akisi durdurulamadi")
                }
                blueDot.unregisterLocationChangeListener()
                // Panoramayi cevirdikce yon gecikmesin.
                blueDot.setRotationSmoothingEnabled(false)
                // Panorama konumu olculmus bir konum kadar kesin; "konum
                // guvenilmez" gorseli (yonsuz gri daire) burada yaniltici
                // oluyor. Kapatilinca nokta normal gorselini ve yon hunisini
                // gosteriyor.
                blueDotUncertainVisual = blueDot.isUncertainLocationVisualEnabled()
                blueDot.setUncertainLocationVisualEnabled(false)
                blueDotPedestrianCone = blueDot.isPedestrianDirectionConeEnabled()
                blueDot.setPedestrianDirectionConeEnabled(true)
                blueDotDetached = true
            }

            // Konumu pinBlueDot yaziyor: haritaya oturtulmus konum
            // (mapLat/mapLng), kameranin ham konumu degil.
            blueDotPinGeneration += 1
            pinBlueDot(latitude: latitude, longitude: longitude, generation: blueDotPinGeneration)
            NSLog("StreetView: mavi nokta panoramaya sabitlendi %f,%f yon=%.0f",
                  latitude, longitude, cameraHeading)
        } else if context.streetViewBlueDotDataSource == nil {
            print("StreetView: mavi nokta veri kaynagi yok; konum gosterilemiyor")
        }

        if let projection = mapView.getOptions()?.getBaseProjection(),
           let position = projection.fromWgs84(YBMapPos(x: longitude, y: latitude)) {
            mapView.setFocus(position, durationSeconds: 0.3)
        }
        if mapView.getZoom() < 17 { mapView.setZoom(17, durationSeconds: 0.3) }
    }

    /// Panorama konumunu mavi noktaya yazar ve kisa bir pencere boyunca tekrarlar.
    ///
    /// `GPSLocationSource.stopLocationUpdates()` CLLocationManager'i ana kuyruga
    /// atilan bir blokta durduruyor (GPSLocationSource.mm:162). O blok calisana
    /// kadar yolda olan bir konum duzeltmesi snap proxy uzerinden noktayi gercek
    /// konuma geri cekiyordu: ilk acilista nokta "gelip hemen geri gidiyor"
    /// goruntusu bundandi. Ikinci panoramada akis zaten durmus oldugu icin
    /// sorun gorunmuyordu. Birkac kez tekrarlamak geciken duzeltmeyi eziyor.
    private func pinBlueDot(latitude: Double, longitude: Double, generation: Int) {
        guard let context, let blueDot = context.streetViewBlueDotDataSource else { return }
        let course = cameraHeading.isFinite ? cameraHeading : 0
        let fix = CLLocation(
            coordinate: CLLocationCoordinate2D(latitude: latitude, longitude: longitude),
            altitude: 0,
            horizontalAccuracy: 1,
            verticalAccuracy: 1,
            course: course,
            speed: 0,
            timestamp: Date()
        )
        context.streetViewMapService.updateBlueDotLocation(
            blueDotDataSource: blueDot,
            location: fix,
            heading: course,
            accuracy: Double(Self.directionAccuracyDegrees)
        )
        // updateBlueDotLocation yalniz konumu guncelliyor; huninin yonunu
        // Android'de oldugu gibi burada veriyoruz.
        blueDot.setDirectionInfo(
            coneRotation(cameraHeading),
            accuracyDegree: Self.directionAccuracyDegrees
        )

        for delay in [0.15, 0.45] {
            DispatchQueue.main.asyncAfter(deadline: .now() + delay) { [weak self] in
                guard let self, !self.released,
                      self.blueDotPinGeneration == generation,
                      self.blueDotDetached,
                      self.mode == .open,
                      self.panorama?.getLatitude() == latitude
                else { return }
                self.pinBlueDotOnce(latitude: latitude, longitude: longitude)
            }
        }
    }

    private func pinBlueDotOnce(latitude: Double, longitude: Double) {
        guard let context, let blueDot = context.streetViewBlueDotDataSource,
              !context.streetViewIsNavigating else { return }
        let course = cameraHeading.isFinite ? cameraHeading : 0
        let fix = CLLocation(
            coordinate: CLLocationCoordinate2D(latitude: latitude, longitude: longitude),
            altitude: 0,
            horizontalAccuracy: 1,
            verticalAccuracy: 1,
            course: course,
            speed: 0,
            timestamp: Date()
        )
        context.streetViewMapService.updateBlueDotLocation(
            blueDotDataSource: blueDot,
            location: fix,
            heading: course,
            accuracy: Double(Self.directionAccuracyDegrees)
        )
        blueDot.setDirectionInfo(
            coneRotation(cameraHeading),
            accuracyDegree: Self.directionAccuracyDegrees
        )
    }

    private func releaseBlueDot() {
        guard blueDotDetached else { return }
        blueDotPinGeneration += 1
        let blueDot = context?.streetViewBlueDotDataSource
        if let blueDotSmoothing { blueDot?.setRotationSmoothingEnabled(blueDotSmoothing) }
        if let blueDotUncertainVisual { blueDot?.setUncertainLocationVisualEnabled(blueDotUncertainVisual) }
        if let blueDotPedestrianCone { blueDot?.setPedestrianDirectionConeEnabled(blueDotPedestrianCone) }
        // Konum dinleyicisini geri tak; sonraki GPS duzeltmesi noktayi gercek
        // konuma alir.
        //
        // `init()` DEGIL: BlueDotDataSource::init() dinleyiciyi takmadan once
        // useDefaultCenterBitmapMarker(60) cagiriyor, yani uygulamanin kendi
        // mavi nokta gorselini SDK varsayilaniyla eziyor ve nokta kayboluyordu.
        // registerLocationChangeListener yalnizca kaydi geri alir.
        // Dinleyiciyi yeniden baglamak eski konumu yayinlamaz. GPS dururken
        // panorama noktasinda kalmamasi icin eldeki son gercek duzeltmeyi simdi
        // uygula; daha sonra gelen GPS olaylari normal akisla devralir.
        // Bunu dinleyici/GPS yeniden baslamadan once yaparak snap akisi ile yarisma.
        if let context, !context.streetViewIsNavigating,
           let location = context.streetViewCurrentLocation,
           CLLocationCoordinate2DIsValid(location.coordinate),
           location.horizontalAccuracy >= 0 {
            context.streetViewMapService.updateBlueDotLocation(
                blueDotDataSource: blueDot,
                location: location
            )
            if location.course.isFinite, location.course >= 0 {
                let courseAccuracy = location.courseAccuracy
                blueDot?.setDirectionInfo(
                    coneRotation(location.course),
                    accuracyDegree: Float(courseAccuracy.isFinite && courseAccuracy >= 0 ? courseAccuracy : 180)
                )
            }
        }
        blueDot?.registerLocationChangeListener()
        if locationPaused {
            context?.streetViewLocationSource?.startLocationUpdates()
            locationPaused = false
        }
        blueDotDetached = false

        blueDotSmoothing = nil
        blueDotUncertainVisual = nil
        blueDotPedestrianCone = nil
    }

    /// Navigasyon basladiginda Street View'un konum uzerindeki gecici etkisini birak.
    func onNavigationStarted() {
        releaseBlueDot()
    }

    // MARK: - Panorama kontrolleri

    /// Pusula dugmesi: bakisi kuzeye cevirir.
    ///
    /// `resetHeading()` panoramanin kendi yonune donuyor; pusuladan beklenen
    /// ise kuzey oldugu icin kamera dogrudan 0 dereceye surulur. Dikey aci ve
    /// yakinlastirma su anki degerleriyle korunur: SDK'nin "degistirme" anlamina
    /// gelen NaN'i yayinlanan iOS ikilisinde JSON'a girip uygulamayi
    /// dusurdugunden buraya hep sonlu sayi veriyoruz.
    func faceNorth() {
        viewer?.setCameraHeading(0, pitch: cameraPitch, zoom: cameraZoom)
    }

    /// Goruntuleyiciden gelen son kamera degerleri; hep sonlu tutulur.
    private var cameraPitch: Double = 0
    private var cameraZoom: Double = 0

    fileprivate func rememberCamera(pitch: Double, zoom: Double) {
        if pitch.isFinite { cameraPitch = pitch }
        if zoom.isFinite { cameraZoom = zoom }
    }

    /// Genisletme dugmesi: panoramayi tam ekran yapar veya bolunmus ekrana doner.
    func toggleExpanded() {
        expanded.toggle()
    }

    // MARK: - Adres

    private func clearAddressResolution() {
        addressEpoch += 1
        addressPanoramaId = nil
        resolvedAddress = nil
        resolvedStreetName = nil
    }

    private func resolveAddress(_ target: YBStreetViewPanorama) {
        let targetId = target.getId()
        if addressPanoramaId == targetId { return }
        addressPanoramaId = targetId
        let epoch = addressEpoch

        searchService.reverseGeocode(
            longitude: target.getLongitude(),
            latitude: target.getLatitude(),
            withGeometry: false,
            bufferMeters: 120
        ) { [weak self] result in
            onMainQueue {
                guard let self, !self.released,
                      epoch == self.addressEpoch,
                      self.panorama?.getId() == targetId,
                      self.mode == .open,
                      case .success(let detail) = result,
                      let info = detail?.item
                else { return }

                let road = [info.csb, target.getStreetName()]
                    .compactMap { $0 }
                    .first { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
                let area = [info.ilce, info.il]
                    .compactMap { $0?.trimmingCharacters(in: .whitespaces) }
                    .filter { !$0.isEmpty }
                    .joined(separator: " / ")
                let doorNo = info.buildingNO?.trimmingCharacters(in: .whitespaces)
                let composed = [
                    info.mahalle?.trimmingCharacters(in: .whitespaces),
                    road,
                    (doorNo?.isEmpty == false) ? "No:\(doorNo!)" : nil,
                    area.isEmpty ? nil : area
                ]
                .compactMap { $0 }
                .filter { !$0.isEmpty }
                .joined(separator: " ")

                let full = info.address?.trimmingCharacters(in: .whitespaces)
                let roadTrimmed = road?.trimmingCharacters(in: .whitespaces)
                let resolved: String?
                if let full, !full.isEmpty,
                   full.caseInsensitiveCompare(roadTrimmed ?? "") != .orderedSame {
                    resolved = full
                } else {
                    resolved = composed.isEmpty ? nil : composed
                }

                self.resolvedStreetName = road
                self.resolvedAddress = resolved
                if let road { self.displayStreetName = road }
                self.address = resolved
                if self.controller.getState()?.getPendingPanorama() == nil, let road {
                    self.viewer?.setStreetName(road)
                }
            }
        }
    }

    // MARK: - Kapanis

    /// X yalniz panorama panelini kapatir; haritadan yeni sokak secilebilir.
    func closePanorama() {
        clearAddressResolution()
        controller.closePanorama()
        releaseBlueDot()
        message = nil
    }

    /// Street View'u tamamen kapatir ve haritayi eski durumuna birakir.
    func stop() {
        clearAddressResolution()
        controller.stop()
        releaseBlueDot()
        coverage?.setVisible(false)
        message = nil
    }

    func dismissMessage() {
        message = nil
    }

    /// Ekran kapanirken: kapsama katmani haritadan cikarilir ve kuyruk durdurulur.
    func release() {
        guard !released else { return }
        stop()
        binding?.close()
        binding = nil
        controller.close()
        released = true
        if let coverage {
            if let layer = coverage.getLayer() {
                context?.streetViewMapView?.getLayers()?.remove(layer)
            }
            coverage.close()
        }
        coverage = nil
        controllerListener = nil
        viewDelegate = nil
    }
}

// MARK: - SDK koprulerı

/// SDK hem controller hem goruntuleyici olaylarini ana kuyrukta veriyor; buna
/// ragmen @Published alanlari yazmadan once bir kez daha emin oluyoruz.
private func onMainQueue(_ work: @escaping () -> Void) {
    if Thread.isMainThread { work() } else { DispatchQueue.main.async(execute: work) }
}

/// Controller olaylarini oturuma tasir.
private final class ControllerListener: YBStreetViewControllerListener {
    weak var session: StreetViewSession?

    override func onStateChanged(_ state: YBStreetViewSessionState!) {
        guard let state else { return }
        onMainQueue { [weak self] in self?.session?.applyState(state) }
    }

    override func onNoCoverage(_ state: YBStreetViewSessionState!) {
        onMainQueue { [weak self] in self?.session?.reportNoCoverage() }
    }

    override func onError(
        _ kind: YBStreetViewErrorKind,
        message: String!,
        state: YBStreetViewSessionState!
    ) {
        onMainQueue { [weak self] in self?.session?.reportError(kind, reason: message) }
    }
}

/// Goruntuleyici olaylarini oturuma tasir; hepsi ana thread'de gelir.
private final class ViewDelegate: NSObject, YBStreetViewPanoramaViewDelegate {
    weak var session: StreetViewSession?

    func streetView(
        _ view: YBStreetViewPanoramaView,
        didChangeCameraHeading heading: Double,
        pitch: Double,
        zoom: Double
    ) {
        onMainQueue { [weak self] in
            self?.session?.rememberCamera(pitch: pitch, zoom: zoom)
            self?.session?.cameraChanged(heading: heading)
        }
    }

    func streetView(
        _ view: YBStreetViewPanoramaView,
        didSelectLink panoramaId: String,
        direction: String
    ) {
        onMainQueue { [weak self] in self?.session?.linkSelected(panoramaId: panoramaId) }
    }

    func streetView(_ view: YBStreetViewPanoramaView, didSelectMarkerJson markerJson: String) {
        onMainQueue { [weak self] in self?.session?.markerSelected(json: markerJson) }
    }
}
