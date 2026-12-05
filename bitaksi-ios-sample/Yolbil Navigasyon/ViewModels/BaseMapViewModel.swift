//
//  BaseMapViewModel.swift
//  Yolbil Navigasyon
//
//  Base ViewModel for common map and navigation functionality
//  Shared between CarPlay and Phone implementations
//

import Foundation
import Combine
import CoreLocation
import YolbilMobileSDK
import UIKit

/// Base class for map view models containing common functionality
class BaseMapViewModel: ObservableObject {
    
    // MARK: - Published Properties
    
    @Published var navigationState: NavigationState = .idle {
        didSet {
            let isNavigating = (navigationState == .navigating)
            let applyIdleTimer = { [weak self] in
                guard let self else { return }
                UIApplication.shared.isIdleTimerDisabled = isNavigating
                Logger.log("isIdleTimerDisabled set to: \(isNavigating) (state: \(self.navigationState))", level: .info)
            }
            if Thread.isMainThread {
                applyIdleTimer()
            } else {
                DispatchQueue.main.async(execute: applyIdleTimer)
            }
            onNavigationStateChanged(oldValue: oldValue, newValue: navigationState)
        }
    }

    /// Hook for navigation state transitions. Overrides must call `super`.
    func onNavigationStateChanged(oldValue: NavigationState, newValue: NavigationState) {
        // Redraw only when the navigating flag flips, not on every state change.
        if (oldValue == .navigating) != (newValue == .navigating) {
            refreshFavoriteMarkers()
            refreshDestinationMarker()
            syncPOILabelZoom()
        }
    }
    @Published var isFollowingUser: Bool = true
    private var shouldSynchronizeFollowBlueDot = true
    @Published var isDeviceOrientationFocused: Bool = false { // Android: isDeviceOrientationFocused
        didSet {
            guard shouldSynchronizeFollowBlueDot,
                  oldValue != isDeviceOrientationFocused else { return }
            mapView?.setFollowBlueDot(isDeviceOrientationFocused)
        }
    }

    /// Updates the published orientation-focus state without issuing a second
    /// native follow command when the caller is configuring the camera itself.
    func updateDeviceOrientationFocusState(
        _ isFocused: Bool,
        synchronizeFollowBlueDot: Bool = true
    ) {
        guard !synchronizeFollowBlueDot else {
            isDeviceOrientationFocused = isFocused
            return
        }

        shouldSynchronizeFollowBlueDot = false
        isDeviceOrientationFocused = isFocused
        shouldSynchronizeFollowBlueDot = true
    }
    
    // MARK: - Services
    
    let mapService = MapService()
    let locationManager = LocationManager.shared
    let navigationService = NavigationService()
    let routingService = RoutingService()
    
    // MARK: - Map Properties
    
    private(set) var mapView: YolbilMapViewProtocol?
    private(set) var blueDotLayer: YBVectorLayer?
    private(set) var blueDotDataSource: YBBlueDotDataSource?
    private weak var blueDotHostMapView: UIView?
    private(set) var currentBlueDotVariant: MapService.BlueDotVariant = .walk
    var blueDotPresentation: MapService.BlueDotPresentation { .phone }
    /// Phone and CarPlay must not mutate the same SDK location source. CarPlay
    /// overrides this with its vehicle-specific source (Android Auto parity).
    var blueDotLocationSource: GPSLocationSource? { locationManager.gpsLocationSource }
    /// Android: telefon 20 m (geliştirici modundan 5-100 m arası ayarlanabilir),
    /// Android Auto 15 m.
    var snapDistanceMeters: Double { SettingsManager.shared.developerMaxSnapDistanceMeters }
    /// Android Auto parity: araç ekranında serbest sürüşte de marker/model ve
    /// tile snap her zaman araç modunda kalır (yaya sınıflandırması yapılmaz).
    var enablesVehicleFreeRoamSnap: Bool { false }
    private(set) var markerLayer: YBVectorLayer?
    private(set) var markerDataSource: YBLocalVectorDataSource?
    private(set) var poiLabelLayer: YBVectorLayer?
    private(set) var poiLabelDataSource: YBLocalVectorDataSource?
    /// Own layer, apart from POI/destination markers, so `clearPOIMarkers()` can't wipe them.
    private(set) var favoriteMarkerLayer: YBVectorLayer?
    private(set) var favoriteMarkerDataSource: YBLocalVectorDataSource?
    private(set) var destinationMarker: YBMarker?
    /// Where the destination flag sits, so a favorite marker underneath it can step aside.
    private var destinationMarkerCoordinate: CLLocationCoordinate2D?
    var destinationPopup: YBMarker?
    private(set) var intermediateStopMarkers: [YBMarker] = []
    var pendingRouteStopCoordinate: CLLocationCoordinate2D?
    var completedIntermediateStopIds: Set<UUID> = []
    var snappedIntermediateStopPositions: [CLLocationCoordinate2D] = []
    private(set) var routeLayer: YBVectorLayer?
    private(set) var tollLayer: YBVectorLayer?
    private(set) var tollDataSource: YBLocalVectorDataSource?
    private(set) var trafficLayer: YBVectorTileLayer?

    
    private(set) var routeResults: [RouteResult] = []
    /// Index of the currently selected/active route within `routeResults`.
    private(set) var selectedRouteIndex: Int = 0
    var onRouteSelectionChanged: ((Int, RouteResult) -> Void)?
    private var routeSelectionListener: RouteSelectionEventListener?
    private var sdkRouteSelectionListeners: [SDKRouteLayerClickListener] = []
    private var currentSDKBundleLayers: [YBLayer] = []
    /// Preview route geometry is drawn by the SDK bundle so traffic-aware
    /// segment colors are not covered by the app's solid-blue overlay.
    private var usesNativeRoutePreviewLayer = false
    
    // MARK: - Location Snap Proxy (Android: LocationSourceSnapProxy)
    
    /// Proxy for snapping location to route during navigation
    /// Android pattern: snapLocationSourceProxy = LocationSourceSnapProxy(blueDotDataSource)
    private(set) var locationSnapProxy: YBLocationSourceSnapProxy?
    
    // Thread safety
    private let markerLock = NSLock()
    private let routeLock = NSLock()
    
    // Serialize map operations to prevent concurrent GPU access
    let mapOperationQueue = DispatchQueue(label: "com.yolbil.mapOperations", qos: .userInteractive)
    
    // MARK: - Map Interaction Manager
    let mapInteractionManager = MapInteractionManager()
    
    // MARK: - Shared Navigation State
    var currentCommandDistanceMeters: Double?
    private var navigationViewportBottomInsetPoints: CGFloat = 0
    private var developerMaxSnapObserver: NSObjectProtocol?
    private var blueDotIconObserver: NSObjectProtocol?
    private var cachedViewportSearchWkt: String?
    private(set) var isRecalculatingSnapDistance = false

    // MARK: - Persistent home/work markers
    /// The stored home and work locations stay on both maps outside active navigation.
    private let favoriteService = SearchService()
    /// Hides the persistent marker of the kind being edited, so it doesn't stack with the pin.
    var suppressedFavoriteMarkerKind: FavoriteStorageKind?
    private var favoritesChangedObserver: NSObjectProtocol?
    /// Navigation started on the other screen only reaches this map through the shared state.
    private var sharedNavigationObservers: [NSObjectProtocol] = []
    private var favoriteMarkerEventListener: FavoriteMarkerEventListener?
    
    // MARK: - Initialization
    
    init() {
        // Tema/map tipi değişiminde base layer yeniden oluşturulur. Snap proxy'nin
        // weak tuttuğu layer referansını her yenilemede güncel tut.
        mapService.onBaseVectorLayerChanged = { [weak self] layer in
            self?.locationSnapProxy?.setRoadSnapVectorTileLayer(layer)
        }

        // Altlık yenilenirken trafik katmanı da yeniden kurulur; sahipliği MapService'te,
        // buradaki referans onunla senkron kalmalı.
        mapService.onTrafficLayerChanged = { [weak self] layer in
            self?.trafficLayer = layer
        }

        // Android (040601df): geliştirici kaydırıcısı değişince snap mesafesi
        // anında uygulanır; recalculate sürerken 15 m korunur.
        developerMaxSnapObserver = NotificationCenter.default.addObserver(
            forName: SettingsManager.developerMaxSnapDistanceChangedNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            guard let self, !self.isRecalculatingSnapDistance else { return }
            self.locationSnapProxy?.setMaxSnapDistanceMeter(self.snapDistanceMeters)
        }

        blueDotIconObserver = NotificationCenter.default.addObserver(
            forName: IconPrefs.changedNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.reapplySavedBlueDotIcon()
        }

        favoritesChangedObserver = NotificationCenter.default.addObserver(
            forName: .favoritesDidChange,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.refreshFavoriteMarkers()
        }

        let sharedNavigationNames: [Notification.Name] = [.sharedNavigationStarted, .sharedNavigationStopped]
        sharedNavigationObservers = sharedNavigationNames.map { name in
            NotificationCenter.default.addObserver(
                forName: name,
                object: nil,
                queue: .main
            ) { [weak self] _ in
                self?.refreshFavoriteMarkers()
                self?.refreshDestinationMarker()
            }
        }
    }

    deinit {
        if let developerMaxSnapObserver {
            NotificationCenter.default.removeObserver(developerMaxSnapObserver)
        }
        if let blueDotIconObserver {
            NotificationCenter.default.removeObserver(blueDotIconObserver)
        }
        if let favoritesChangedObserver {
            NotificationCenter.default.removeObserver(favoritesChangedObserver)
        }
        for observer in sharedNavigationObservers {
            NotificationCenter.default.removeObserver(observer)
        }
    }
    
    // MARK: - Map Setup
    
    /// Sets up map interaction manager with provided map view
    func setupMapInteractionManager(for mapView: YolbilMapViewProtocol) {
        mapInteractionManager.setMapView(mapView)
        mapInteractionManager.setLocationManager(locationManager)
        
        // Sync interaction manager's following state with view model
        mapInteractionManager.setUserFollowing(isFollowingUser)
        
        // Sync view model's following state when interaction manager changes it
        mapInteractionManager.onFollowingStateChanged = { [weak self] isFollowing in
            DispatchQueue.main.async {
                self?.isFollowingUser = isFollowing
                if !isFollowing {
                    self?.isDeviceOrientationFocused = false
                }
            }
        }
        mapInteractionManager.onRecenterRequested = { [weak self] in
            self?.centerMarker()
        }
    }

    /// Sets the map view reference
    /// Android (e5d6c6d8 / cd75dbde): arama ve POI istekleri ekranda görünen
    /// harita alanıyla sınırlanır. Harita hazır değilse son üretilen alan kullanılır.
    func buildViewportSearchWkt() -> String? {
        guard let mapView,
              mapView.bounds.width > 0,
              mapView.bounds.height > 0,
              let projection = mapView.getOptions()?.getBaseProjection() else {
            return cachedViewportSearchWkt
        }

        let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
        let width = Float(mapView.bounds.width * scale)
        let height = Float(mapView.bounds.height * scale)

        func wgs84(_ x: Float, _ y: Float) -> YBMapPos? {
            guard let position = mapView.screen(toMap: YBScreenPos(x: x, y: y)) else { return nil }
            return projection.toWgs84(position)
        }

        guard let topLeft = wgs84(0, 0),
              let topRight = wgs84(width, 0),
              let bottomRight = wgs84(width, height),
              let bottomLeft = wgs84(0, height) else {
            return cachedViewportSearchWkt
        }

        let longitudes = [topLeft.getX(), topRight.getX(), bottomRight.getX(), bottomLeft.getX()]
        let latitudes = [topLeft.getY(), topRight.getY(), bottomRight.getY(), bottomLeft.getY()]
        guard let minLon = longitudes.min(), let maxLon = longitudes.max(),
              let minLat = latitudes.min(), let maxLat = latitudes.max() else {
            return cachedViewportSearchWkt
        }

        let wkt = "POLYGON((\(minLon) \(maxLat), \(maxLon) \(maxLat), \(maxLon) \(minLat), \(minLon) \(minLat), \(minLon) \(maxLat)))"
        cachedViewportSearchWkt = wkt
        return wkt
    }

    func setMapView(_ mapView: YolbilMapViewProtocol) {
        // Aynı view model'e ikinci bir harita bağlanıyorsa (SwiftUI'ın
        // representable'ı yeniden kurması, CarPlay ünitesinin yeniden bağlanması)
        // eskisini ARC'a bırakmak yerine sırayla serbest bırak. Aksi halde eski
        // yüzey render etmeye devam edip ekranda yarı saydam bir katman olarak
        // asılı kalıyor ve katmanlar iki haritaya birden bağlı kalıyor.
        if let existing = self.mapView, existing !== mapView {
            Logger.log("setMapView: önceki harita serbest bırakılıyor", level: .info)
            releaseMapView()
        }

        self.mapView = mapView
        // İlk atamada mevcut takip durumunu native haritaya uygula.
        mapView.setFollowBlueDot(isDeviceOrientationFocused)
        // Ekran arka plandayken kurulan harita çizime başlamasın.
        mapView.setRenderDisabled(!isRenderActive)
    }

    // MARK: - Render Arbitration

    /// Yalnızca çizimi durdurur; navigasyon, konum ve katmanlar çalışmaya devam eder.
    private(set) var isRenderActive = true

    func setRenderActive(_ active: Bool) {
        guard Thread.isMainThread else {
            DispatchQueue.main.async { self.setRenderActive(active) }
            return
        }
        guard isRenderActive != active else { return }
        isRenderActive = active
        mapView?.setRenderDisabled(!active)
        Logger.log("\(type(of: self)): setRenderActive(\(active))", level: .info)
    }

    // MARK: - Native Teardown

    /// Ekran (telefon penceresi / CarPlay ünitesi) kapanırken native harita
    /// sahipliğini **sırayla** bırakır.
    ///
    /// Android Auto karşılığı `AAYolbilBridge.release()`: önce navigasyon ve snap
    /// hattı durdurulur, sonra her katman haritadan sökülür, en son harita
    /// referansı bırakılır. Bunu ARC'ın yok etme sırasına bırakmak, navigation
    /// bundle'ın hâlâ ölmekte olan haritaya bağlıyken serbest kalmasına yol
    /// açıyor; CarPlay/telefon geçişlerinde blue dot'un kaybolması, ekranda asılı
    /// kalan yarı saydam yüzey ve iki navigasyonun aynı anda çalışması bu
    /// yüzden ortaya çıkıyor.
    ///
    /// Ekrana özel kaynaklar için `releaseScreenSpecificResources()` override
    /// edilir. Metot main thread'de ve senkron çalışır: çağıran, dönüşte native
    /// tarafın tamamen bırakıldığına güvenebilir.
    func releaseMapView() {
        guard Thread.isMainThread else {
            DispatchQueue.main.sync { self.releaseMapView() }
            return
        }

        guard mapView != nil else { return }
        Logger.log("releaseMapView başladı", level: .info)

        // 0. Alt sınıflara haber ver. Ekran kapanışı yüzünden durdurulan
        //    navigasyon, kullanıcının bilerek durdurduğu navigasyondan farklıdır:
        //    paylaşılan durum temizlenmemeli, aksi halde diğer ekran devralacak
        //    hedefi bulamıyor.
        willReleaseMapView()

        // 1. Navigasyon bundle'ı ve komut dinleyicileri hâlâ bu haritaya bağlı.
        //    Harita referansı düşmeden önce durdurulmalı.
        navigationService.stopNavigation()

        // 2. Snap proxy'yi servislerden ayır. Proxy blue dot datasource'unu
        //    tutuyor; datasource'tan önce bırakılmalı.
        clearSnapProxyRoutingPoints()
        navigationService.snapLocationSourceProxy = nil
        routingService.snapLocationSourceProxy = nil
        locationSnapProxy = nil

        // 3. Ekrana özel katmanlar ve konum aboneliği (alt sınıf).
        releaseScreenSpecificResources()

        // 4. Katmanları haritadan sök. detachTrafficLayer / clearRouteLayer
        //    mapOperationQueue üzerinden asenkron çalıştığı için burada
        //    kullanılamaz: mapView nil'lendikten sonra tetiklenirler.
        if let mapView, let layers = mapView.getLayers() {
            // Katman sökme GL kaynaklarını serbest bırakır; doğru context bağlı
            // olmalı (bkz. withOwnedGLContext).
            mapView.withOwnedGLContext {
                for layer in [blueDotLayer, markerLayer, poiLabelLayer, favoriteMarkerLayer, routeLayer, tollLayer] as [YBLayer?] {
                    if let layer {
                        _ = layers.remove(layer)
                    }
                }
                if let trafficLayer {
                    _ = layers.remove(trafficLayer)
                }
            }
            mapView.setMapEventListener(nil)
        }

        blueDotLayer = nil
        blueDotHostMapView = nil
        markerLayer = nil
        markerDataSource = nil
        poiLabelLayer = nil
        poiLabelDataSource = nil
        favoriteMarkerLayer = nil
        favoriteMarkerDataSource = nil
        routeLayer = nil
        tollLayer = nil
        tollDataSource = nil
        trafficLayer = nil
        destinationMarker = nil
        destinationMarkerCoordinate = nil
        destinationPopup = nil
        intermediateStopMarkers = []
        resetAlternativeRouteState()

        // 5. BlueDot veri kaynağı yalnızca katmanı söküldükten sonra bırakılır.
        blueDotDataSource = nil

        mapInteractionManager.detachMapView()
        mapView = nil
        cachedViewportSearchWkt = nil

        Logger.log("releaseMapView tamamlandı", level: .info)
    }

    /// `releaseMapView()` işine başlamadan önce çağrılır. Alt sınıflar burada
    /// "ekran kapanıyor" bayrağını kaldırır; böylece serbest bırakma sırasında
    /// tetiklenen navigasyon geri çağrıları paylaşılan durumu temizlemez.
    func willReleaseMapView() {}

    /// Alt sınıfların kendi katman/aboneliklerini bıraktığı kanca.
    /// `releaseMapView()` içinden, harita hâlâ canlıyken çağrılır.
    func releaseScreenSpecificResources() {}
    
    /// Sets up blue dot layer with initial location.
    ///
    /// Harita başına tek bir BlueDotDataSource ve ona bağlı tek bir snap proxy
    /// oluşturulur; ikisi de harita yaşadığı sürece değişmez (Android parity:
    /// proxy'nin blueDotDataSource'u doğrudan katmanda gösterilir). Proxy `init()`
    /// ile datasource'u "focused" yapar; bundan sonra konumu ve yönü yalnızca
    /// proxy yayınlar. Serbest sürüşte yol snap'i, navigasyonda rota snap'i,
    /// recalculate devri ve durağan yön koruması SDK içinde bu tek hat üzerinden
    /// yürür. Katmanı değiştirmek/yeniden kurmak bu durumu sıfırlar ve takip
    /// kamerasını yanlış datasource'a bağlayabilir.
    /// Teşhis: BlueDot'un neden gri/ok kaldığını tek satırda gösterir.
    ///
    /// - `rotaNoktası>0` ise SDK araç görünümündedir (ok/model), serbest moddaki
    ///   yuvarlak yaya görünümü gösterilmez.
    /// - `proxyYaş` büyüyorsa proxy yeni konum işlemiyordur; görünüm son
    ///   duruma takılı kalır.
    /// - `doğruluk` 30 m üstündeyse SDK konumu güvensiz sayar ve gri çizer.
    func logBlueDotRuntimeState(_ context: String) {
        let routingPointCount = Int(locationSnapProxy?.getRoutingPoints()?.size() ?? 0)
        let proxyLocation = locationSnapProxy?.getLastLocation()
        let proxyTimestampMillis = proxyLocation?.getTimestamp() ?? 0
        let proxyAgeSeconds = proxyTimestampMillis > 0
            ? Date().timeIntervalSince1970 - Double(proxyTimestampMillis) / 1000.0
            : -1
        let proxyAccuracy = proxyLocation?.getHorizontalAccuracy() ?? -1
        let lastFix = locationManager.currentLocation
        let fixAge = lastFix.map { Date().timeIntervalSince($0.timestamp) } ?? -1

        Logger.log(
            "[BlueDotDiag] \(context) \(locationManager.diagnosticsSummary) "
                + "rotaNoktası=\(routingPointCount) "
                + "proxyYaş=\(String(format: "%.1f", proxyAgeSeconds))s "
                + "proxyDoğruluk=\(String(format: "%.0f", proxyAccuracy))m "
                + "sonGPSYaş=\(String(format: "%.1f", fixAge))s "
                + "sonGPSDoğruluk=\(String(format: "%.0f", lastFix?.horizontalAccuracy ?? -1))m "
                + "görünüm=\(routingPointCount > 0 ? "ARAÇ(ok)" : "serbest(yuvarlak beklenir)")",
            level: .info
        )
    }

    func setupBlueDot(on mapView: YolbilMapViewProtocol, initialLocation: CLLocation) {
        if let existingLayer = blueDotLayer, let blueDotDataSource {
            let isSameHost = blueDotHostMapView === mapView
            if isSameHost, isLayer(existingLayer, attachedTo: mapView) {
                // Surface/template dönüşünde bağlı layer'ı ve marker'ı yeniden
                // kurmak arada boş bir frame üretir. Android Auto gibi koru.
                return
            }

            // Aynı datasource iki renderer'a eşzamanlı bağlı kalmasın. Eski
            // renderer'dan tamamen ayır, proxy/datasource sahipliğini koruyarak
            // yalnızca yeni host için layer wrapper'ı oluştur.
            if let oldHost = blueDotHostMapView as? YolbilMapViewProtocol {
                _ = oldHost.getLayers()?.remove(existingLayer)
            }
            guard let layer = YBVectorLayer(dataSource: blueDotDataSource) else { return }
            mapView.getLayers()?.add(layer)
            self.blueDotLayer = layer
            blueDotHostMapView = mapView
            return
        }
        guard let gpsLocationSource = blueDotLocationSource else { return }

        if let blueDotLayer = mapService.createBlueDotLayer(
            locationSource: gpsLocationSource,
            initialLocation: initialLocation,
            variant: currentBlueDotVariant,
            presentation: blueDotPresentation
        ) {
            mapView.getLayers()?.add(blueDotLayer)
            self.blueDotLayer = blueDotLayer
            self.blueDotHostMapView = mapView
            self.blueDotDataSource = blueDotLayer.getDataSource() as? YBBlueDotDataSource
            reapplySavedBlueDotIcon()
            initializeLocationSnapProxy()
        }
    }

    private func isLayer(_ layer: YBLayer, attachedTo mapView: YolbilMapViewProtocol) -> Bool {
        guard let layers = mapView.getLayers() else { return false }
        for index in 0..<layers.count() {
            if layers.get(index) === layer {
                return true
            }
        }
        return false
    }

    func reapplySavedBlueDotIcon() {
        mapService.applyBlueDotAppearance(
            to: blueDotDataSource,
            type: IconPrefs.get(),
            presentation: blueDotPresentation
        )
    }

    func setBlueDotVariant(_ variant: MapService.BlueDotVariant) {
        guard currentBlueDotVariant != variant else { return }
        currentBlueDotVariant = variant
        mapService.applyBlueDotBitmap(
            to: blueDotDataSource,
            variant: variant,
            presentation: blueDotPresentation
        )
    }
    
    /// Updates blue dot location
    func updateBlueDot(_ location: CLLocation, heading: Double? = nil, accuracy: Double? = nil) {
        // When snap proxy is active, the SDK owns blue dot position/direction.
        // Manual updates in that state race with the snapped source and can crash iOS.
        guard locationSnapProxy == nil else { return }
        mapService.updateBlueDotLocation(blueDotDataSource: blueDotDataSource, location: location, heading: heading, accuracy: accuracy)
    }

    func setBlueDotAnimationDuration(_ duration: Float) {
        guard let blueDotDataSource = blueDotDataSource else { return }
        mapService.setBlueDotAnimationDuration(blueDotDataSource, duration: duration)
    }

    /*func getBlueDotPositionSnapThresholdMeters() -> Double? {
        blueDotDataSource?.getPositionSnapThresholdMeters()
    }

    func setBlueDotPositionSnapThresholdMeters(_ threshold: Double) {
        blueDotDataSource?.setPositionSnapThresholdMeters(threshold)
    }*/
    
    // MARK: - Location Snap Proxy

    /// Creates the location snap proxy and assigns it to NavigationService and RoutingService.
    /// If one already exists, only updates the road-snap vector tile layer.
    func initializeLocationSnapProxy() {
        if let locationSnapProxy {
            if let baseVectorLayer = mapService.currentBaseVectorLayer {
                locationSnapProxy.setRoadSnapVectorTileLayer(baseVectorLayer)
            }
            return
        }

        guard let blueDotDataSource = blueDotDataSource else {
            return
        }

        locationSnapProxy = YBLocationSourceSnapProxy(locationSource: blueDotDataSource)
        locationSnapProxy?.init()
        navigationService.snapLocationSourceProxy = locationSnapProxy
        routingService.snapLocationSourceProxy = locationSnapProxy

        locationSnapProxy?.setMaxSnapDistanceMeter(snapDistanceMeters)
        locationSnapProxy?.setMaxRoadSnapDistanceWithoutRouteMeter(
            Constants.Map.freeRoamRoadSnapDistanceMeters
        )
        locationSnapProxy?.setFreeRoamVehicleModeOverrideEnabled(enablesVehicleFreeRoamSnap)
        if let baseVectorLayer = mapService.currentBaseVectorLayer {
            locationSnapProxy?.setRoadSnapVectorTileLayer(baseVectorLayer)
        }
    }
    
    /// Ekranın o anki oranına göre kullanılacak look-ahead mesafesi.
    /// Android: telefon dikey 40 / yatay 25, Android Auto sabit 50.
    func snapHeadingDistance(screenWidth: Int, screenHeight: Int) -> Double {
        screenWidth > screenHeight
            ? Constants.Map.navigationHeadingDistanceLandscape
            : Constants.Map.navigationHeadingDistance
    }

    /// Configures the snap proxy's look-ahead distance based on current screen dimensions.
    func setSnapProxyHeadingDistance(
        screenWidth: Int,
        screenHeight: Int,
        headingDistance: Double? = nil
    ) {
        let headingDistance = headingDistance
            ?? snapHeadingDistance(screenWidth: screenWidth, screenHeight: screenHeight)
        locationSnapProxy?.setmove(
            toHeadingDistance: headingDistance,
            screenWidth: Int32(screenWidth),
            screenHeight: Int32(screenHeight)
        )
    }
    
    /// Returns the snap proxy's look-ahead shifted coordinate used as the camera focus point.
    func getSnappedCoordinate() -> YBMapPos? {
        return locationSnapProxy?.getShiftedCoordinate()
    }
    
    /// Gets the last snapped location with direction.
    /// Koordinatı geçersiz (NaN) olan konum kamerayı bozduğu için ayıklanır.
    func getSnappedLocation() -> YBLocation? {
        guard let location = locationSnapProxy?.getLastLocation(),
              let coordinate = location.getCoordinate(),
              coordinate.getX().isFinite, coordinate.getY().isFinite else {
            return nil
        }
        return location
    }
    
    /// Gets the snapped heading/direction. NaN yön kamerayı bozduğu için elenir.
    func getSnappedHeading() -> Double? {
        guard let location = locationSnapProxy?.getLastLocation() else { return nil }
        let direction = location.getDirection()
        return direction.isFinite ? direction : nil
    }

    /// Publishes one simulation sample through this map's own SDK location
    /// source. This mirrors Android's `locationSource.sendMockLocation`: the
    /// source first updates its pedestrian/vehicle context, then notifies the
    /// BlueDot, snap proxy and navigation listeners in their normal order.
    /// Calling `locationSnapProxy.update` directly skips that source-owned
    /// state and can leave the phone showing the vehicle arrow.
    func feedSimulatedLocationToLocationPipeline(_ location: CLLocation) {
        guard locationSnapProxy != nil,
              let locationSource = blueDotDataSource?.getLocationSource(),
              let coordinate = YBMapPos(
                x: location.coordinate.longitude,
                y: location.coordinate.latitude
              ),
              let simulatedLocation = YBLocation() else {
            return
        }

        simulatedLocation.setCoordinate(coordinate)
        simulatedLocation.setAltitude(location.altitude)
        simulatedLocation.setHorizontalAccuracy(location.horizontalAccuracy)
        simulatedLocation.setVerticalAccuracy(location.verticalAccuracy)
        simulatedLocation.setSpeed(max(0, location.speed))
        //simulatedLocation.setDirection(
        //    location.course >= 0 ? normalizedHeading(location.course) : 0
        //)
        simulatedLocation.setTimestamp(
            Int64(location.timestamp.timeIntervalSince1970 * 1000)
        )
        locationSource.update(simulatedLocation)
    }

    /// Clears the snap proxy routing points (when navigation stops)
    func clearSnapProxyRoutingPoints() {
        locationSnapProxy?.setRoutingPoints(YBMapPosVector())
    }

    /// Recalculate süresince snap mesafesini daraltır (Android: onNavigationWillRecalculate
    /// → 15 m, onNavigationRecalculated/Stopped → varsayılan).
    ///
    /// Proxy'nin `setRecalculateInProgress` ve yeni rota noktalarının devri SDK
    /// navigation bundle'ı tarafından yapılır; burada tekrar çağırmak SDK'nın bir
    /// sonraki GPS örneğinde yaptığı rota devrini bozup blue dot'u sıçratır.
    func applyRecalculationSnapDistance(_ recalculating: Bool) {
        isRecalculatingSnapDistance = recalculating
        locationSnapProxy?.setMaxSnapDistanceMeter(
            recalculating ? Constants.Map.recalculatingSnapDistanceMeters : snapDistanceMeters
        )
    }

    /// Navigasyon bittiğinde proxy'yi serbest sürüş moduna döndürür.
    /// Proxy ve blue dot katmanı korunur; serbest sürüşte yol snap'i ve kararlı yön
    /// aynı proxy'den gelmeye devam eder.
    func cleanupLocationSnapProxy() {
        // Navigasyon bitişindeki takılmanın hangi adımdan geldiğini ölçebilmek
        // için adım süreleri yalnızca gözle görülür olduklarında loglanır.
        let startedAt = CFAbsoluteTimeGetCurrent()
        clearSnapProxyRoutingPoints()
        let afterRoutingPoints = CFAbsoluteTimeGetCurrent()
        applyRecalculationSnapDistance(false)
        let afterSnapDistance = CFAbsoluteTimeGetCurrent()
        mapService.restoreBaseMapAfterNavigation()
        let finishedAt = CFAbsoluteTimeGetCurrent()

        let totalMs = (finishedAt - startedAt) * 1000
        guard totalMs >= 50 else { return }
        Logger.log(
            String(
                format: "cleanupLocationSnapProxy %.0f ms (rotaNoktaları %.0f ms, snapMesafesi %.0f ms, altlık %.0f ms)",
                totalMs,
                (afterRoutingPoints - startedAt) * 1000,
                (afterSnapDistance - afterRoutingPoints) * 1000,
                (finishedAt - afterSnapDistance) * 1000
            ),
            level: .warning
        )
    }

    // MARK: - Shared Snap Proxy Helpers

    /// Validates that a snapped coordinate is reasonable (not a wild snap).
    func isSnapCoordinateValid(raw: CLLocationCoordinate2D, snapped: YBMapPos) -> Bool {
        return snapInvalidReason(raw: raw, snapped: snapped) == nil
    }
    
    /// Returns nil if the snap is valid, or a debug reason string if not.
    func snapInvalidReason(raw: CLLocationCoordinate2D, snapped: YBMapPos) -> String? {
        let lat = snapped.getY()
        let lon = snapped.getX()
        if lat < -90 || lat > 90 || lon < -180 || lon > 180 {
            return "out_of_range"
        }
        
        let startLoc = CLLocation(latitude: raw.latitude, longitude: raw.longitude)
        let snappedLoc = CLLocation(latitude: lat, longitude: lon)
        let distance = startLoc.distance(from: snappedLoc)
        if distance > 120.0 {
            return "too_far distance=\(Int(distance))m"
        }
        return nil
    }
    
    // MARK: - Shared Heading Utilities
    
    /// Normalizes a heading value to 0..360 range.
    func normalizedHeading(_ heading: Double) -> Double {
        let normalized = heading.truncatingRemainder(dividingBy: 360.0)
        return normalized >= 0 ? normalized : normalized + 360.0
    }
    
    /// Inverts heading for map rotation (Android free-drive pattern).
    /// During free-drive (non-navigation), the map rotates opposite to device heading.
    func mapHeadingFromDeviceHeading(_ heading: Double) -> Double {
        let normalized = normalizedHeading(heading)
        return (360.0 - normalized).truncatingRemainder(dividingBy: 360.0)
    }
    
    // MARK: - Dynamic Navigation Camera (Android Parity)
    
    /// Returns the zoom and tilt that match Android phone's distance-based camera behavior.
    /// Android: YolbilNavigationUsage.startNavigation > onLocationChange > setZoom/setTilt
    func dynamicNavigationCameraProfile(distanceMeters: Double?) -> (zoom: Float, tilt: Float) {
        // Android (a8ebb87b + 25f752bb): eğim <100 m dışında her zaman 65°.
        guard let distance = distanceMeters else {
            return (18.0, 65.0)
        }

        switch distance {
        case ..<100:
            return (18.0, 90.0)
        case ..<2000:
            return (18.0, 65.0)
        case ..<5000:
            return (17.0, 65.0)
        case ..<20000:
            return (16.0, 65.0)
        default:
            return (15.0, 65.0)
        }
    }

    // MARK: - Navigation Focus Management

    func applyNavigationFocusOffsetIfNeeded(on mapView: YolbilMapViewProtocol) {
        applyNavigationFollowViewport(on: mapView)
    }

    func resetNavigationFocusOffsetIfNeeded(on mapView: YolbilMapViewProtocol) {
        navigationViewportBottomInsetPoints = 0
        let options = mapView.getOptions()
        options?.setFocusPointOffset(YBScreenPos(x: 0, y: 0))
        options?.setLocationFollowViewportInsets(0, top: 0, right: 0, bottom: 0)
        options?.setLocationFollowAnchorRatio(YBScreenPos(x: 0.5, y: 0.60))
    }

    func updateNavigationViewportBottomInset(_ bottomInsetPoints: CGFloat) {
        let normalizedInset = max(0, bottomInsetPoints)
        guard abs(normalizedInset - navigationViewportBottomInsetPoints) > 0.5 else { return }
        navigationViewportBottomInsetPoints = normalizedInset
        guard navigationState == .navigating, let mapView = mapView else { return }
        applyNavigationFollowViewport(on: mapView)
    }

    /// Ekran yönü değişince navigasyon kamerasının takip merkezini yeniler.
    func refreshNavigationCameraGeometry() {
        guard navigationState == .navigating, let mapView = mapView else { return }
        applyNavigationFollowViewport(on: mapView)
    }

    func resetNavigationViewportInsets() {
        guard let mapView = mapView else {
            navigationViewportBottomInsetPoints = 0
            return
        }
        resetNavigationFocusOffsetIfNeeded(on: mapView)
    }

    private func applyNavigationFollowViewport(on mapView: YolbilMapViewProtocol) {
        let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
        let bottomInsetPx = Float(navigationViewportBottomInsetPoints * scale)
        let options = mapView.getOptions()
        options?.setFocusPointOffset(YBScreenPos(x: 0, y: 0))
        options?.setLocationFollowViewportInsets(0, top: 0, right: 0, bottom: bottomInsetPx)
        // Yatayda kartlara yer açmak için takip merkezini sağa kaydır.
        // Yatayda BlueDot alt barın altında kalmasın diye Android'deki 0.82 oranı kullanılır.
        let isPhoneLandscape = usesLandscapeNavigationAnchor && navigationIsLandscape
        let anchorX: Float = isPhoneLandscape ? 0.67 : 0.5
        let anchorY: Float = isPhoneLandscape ? 0.82 : 0.82
        options?.setLocationFollowAnchorRatio(YBScreenPos(x: anchorX, y: anchorY))
    }

    /// Yatay takip merkezi yalnızca telefon görünümüne uygulanır.
    var usesLandscapeNavigationAnchor: Bool { true }

    /// Yön bilgisi görünümden gelir; harita sınırları döndürmede geç güncellenir.
    var navigationIsLandscape: Bool = false


    /// Sets up marker layer for destination markers
    func setupMarkerLayer(on mapView: YolbilMapViewProtocol) {
        guard markerDataSource == nil else {
            return
        }
        
        guard let projection = mapView.getOptions()?.getBaseProjection(),
              let dataSource = YBLocalVectorDataSource(projection: projection) else {
            print("BaseMapViewModel: Failed to create marker layer")
            return
        }
        
        markerDataSource = dataSource
        markerLayer = YBVectorLayer(dataSource: dataSource)
        
        if let markerLayer = markerLayer {
            mapView.getLayers()?.add(markerLayer)
        }
    }

    func setupPOILabelLayer(on mapView: YolbilMapViewProtocol) {
        guard poiLabelDataSource == nil else {
            return
        }

        guard let projection = mapView.getOptions()?.getBaseProjection(),
              let dataSource = YBLocalVectorDataSource(projection: projection) else {
            print("BaseMapViewModel: Failed to create POI label layer")
            return
        }

        poiLabelDataSource = dataSource
        poiLabelLayer = YBVectorLayer(dataSource: dataSource)

        if let poiLabelLayer = poiLabelLayer {
            mapView.getLayers()?.add(poiLabelLayer)
        }
    }

    func syncPOILabelZoom() {
        poiLabelLayer?.setVisibleZoom(YBMapRange(min: 16, max: .infinity))
    }

    /// Separate layer, added before `setupMarkerLayer` so favorites stay below POI/destination.
    func setupFavoriteMarkerLayer(on mapView: YolbilMapViewProtocol) {
        guard favoriteMarkerDataSource == nil else {
            return
        }

        guard let projection = mapView.getOptions()?.getBaseProjection(),
              let dataSource = YBLocalVectorDataSource(projection: projection) else {
            print("BaseMapViewModel: Failed to create favorite marker layer")
            return
        }

        favoriteMarkerDataSource = dataSource
        favoriteMarkerLayer = YBVectorLayer(dataSource: dataSource)

        if let favoriteMarkerLayer = favoriteMarkerLayer {
            mapView.getLayers()?.add(favoriteMarkerLayer)
        }
    }

    
    // MARK: - Markers
    
    /// The same pin artwork Android uses; shared by the picker and the persistent markers.
    static func favoritePinImage(for kind: FavoriteStorageKind) -> UIImage? {
        let name: String
        switch kind {
        case .work: name = "business_marker2"
        case .regular: name = "favorite_marker"
        case .home: name = "home_marker2"
        }
        if let url = Bundle.main.url(forResource: name, withExtension: "png"),
           let image = UIImage(contentsOfFile: url.path) {
            return image
        }
        return UIImage(named: name)
    }

    /// Metadata key identifying which favorite a marker was tapped on.
    static let favoriteKindMetaDataKey = "favoriteKind"

    static func favoriteKindMetaDataValue(for kind: FavoriteStorageKind) -> String {
        switch kind {
        case .home: return "home"
        case .work: return "work"
        case .regular: return "regular"
        }
    }

    /// Wires the home/work marker tap handler; re-attached because `releaseMapView` drops the layer.
    func setupFavoriteMarkerListener() {
        guard let favoriteMarkerLayer else { return }
        let listener = FavoriteMarkerEventListener()
        listener?.viewModel = self
        favoriteMarkerLayer.setVectorElementEventListener(listener)
        favoriteMarkerEventListener = listener
    }

    /// Resolves the tapped marker, then hands it to the screen-specific destination flow.
    func handleFavoriteMarkerClick(kindValue: String) {
        let kind: FavoriteStorageKind
        let favorite: SearchResult?
        switch kindValue {
        case Self.favoriteKindMetaDataValue(for: .home):
            kind = .home
            favorite = favoriteService.getHomeFavorite()
        case Self.favoriteKindMetaDataValue(for: .work):
            kind = .work
            favorite = favoriteService.getWorkFavorite()
        default:
            return
        }
        guard let favorite else { return }
        DispatchQueue.main.async { [weak self] in
            self?.openFavoriteDestination(favorite, kind: kind)
        }
    }

    var canSelectDestinationFromMap: Bool { true }

    /// Opens the tapped favorite as a destination. Each screen supplies its own flow.
    func openFavoriteDestination(_ favorite: SearchResult, kind: FavoriteStorageKind) {}

    /// Drives the favorite/destination markers in opposite directions; covers both screens.
    private var isNavigationActive: Bool {
        navigationState == .navigating || SharedNavigationState.shared.isNavigating
    }

    /// Roughly a metre, enough to tell two distinct places apart without demanding exact equality.
    private static let favoriteOverlapToleranceDegrees = 0.00001

    static func coordinatesMatch(_ lhs: CLLocationCoordinate2D, _ rhs: CLLocationCoordinate2D) -> Bool {
        let tolerance = favoriteOverlapToleranceDegrees
        return abs(lhs.latitude - rhs.latitude) < tolerance && abs(lhs.longitude - rhs.longitude) < tolerance
    }

    private func isFavoriteCoordinate(_ coordinate: CLLocationCoordinate2D) -> Bool {
        [favoriteService.getHomeFavorite(), favoriteService.getWorkFavorite()]
            .compactMap { $0?.coordinate }
            .contains { Self.coordinatesMatch($0, coordinate) }
    }

    /// Off in preview when it overlaps a favorite icon; on once navigation takes over.
    private func shouldDrawDestinationMarker(at coordinate: CLLocationCoordinate2D) -> Bool {
        if isNavigationActive { return true }
        return !isFavoriteCoordinate(coordinate)
    }

    /// Re-applies the rule above, for when the navigation state flips.
    private func refreshDestinationMarker() {
        guard let coordinate = destinationMarkerCoordinate else { return }
        addDestinationMarker(at: coordinate)
    }

    /// Draws the stored home and work locations as persistent markers.
    func refreshFavoriteMarkers() {
        guard Thread.isMainThread else {
            DispatchQueue.main.async { [weak self] in
                self?.refreshFavoriteMarkers()
            }
            return
        }

        guard let dataSource = favoriteMarkerDataSource,
              let projection = mapView?.getOptions()?.getBaseProjection() else { return }

        dataSource.clear()

        // Hidden during navigation; the destination flag marks the spot instead.
        guard !isNavigationActive else { return }

        let entries: [(kind: FavoriteStorageKind, favorite: SearchResult?)] = [
            (.home, favoriteService.getHomeFavorite()),
            (.work, favoriteService.getWorkFavorite())
        ]

        for (kind, storedFavorite) in entries {
            guard suppressedFavoriteMarkerKind != kind else { continue }
            guard let favorite = storedFavorite else { continue }

            // Entries stored as (0,0) are broken; they must not drop a pin off the coast.
            let coordinate = favorite.coordinate
            guard coordinate.latitude != 0.0 || coordinate.longitude != 0.0 else { continue }

            guard let builder = YBMarkerStyleBuilder() else { continue }
            // Same size and artwork as the favorite picker pin.
            let markerSize: Float = 50
            builder.setSize(markerSize)
            // Same tap target ratio as `createDestinationMarkerStyle`.
            builder.setClickSize(markerSize * 1.5)
            // Round badge, centred on the location.
            builder.setAnchorPointX(0)
            builder.setAnchorPointY(0)
            if let image = Self.favoritePinImage(for: kind),
               let bitmap = YBBitmapUtils.createBitmap(from: image) {
                builder.setBitmap(bitmap)
            }

            // Same WGS84-to-projection conversion as `addDestinationMarker`.
            let wgsPos = YBMapPos(x: coordinate.longitude, y: coordinate.latitude)
            guard let style = builder.buildStyle(),
                  let wgsPos,
                  let mapPos = projection.fromWgs84(wgsPos),
                  let marker = YBMarker(pos: mapPos, style: style) else { continue }

            // Set metadata for identification on click, like the POI markers.
            let metaData = YBStringVariantMap()
            metaData?.set(Self.favoriteKindMetaDataKey, x: YBVariant(string: Self.favoriteKindMetaDataValue(for: kind)))
            marker.setMetaData(metaData)

            dataSource.add(marker)
        }
    }

    /// Adds a destination marker at the specified coordinate
    func addDestinationMarker(at coordinate: CLLocationCoordinate2D) {
        // Ensure marker operations happen on main thread
        let addMarkerOnMain = { [weak self] in
            guard let self = self else { return }
            
            self.markerLock.lock()
            defer { self.markerLock.unlock() }
            
            guard let mapView = self.mapView,
                  let projection = mapView.getOptions()?.getBaseProjection() else {
                print("BaseMapViewModel: Cannot add marker - mapView or projection is nil")
                return
            }
            
            if self.markerDataSource == nil {
                self.setupMarkerLayer(on: mapView)
            }
            
            guard let dataSource = self.markerDataSource else {
                print("BaseMapViewModel: markerDataSource is nil after setup")
                return
            }
            
            // Remove previous destination marker
            if let existing = self.destinationMarker {
                dataSource.remove(existing)
                self.destinationMarker = nil
            }

            self.destinationMarkerCoordinate = coordinate
            guard self.shouldDrawDestinationMarker(at: coordinate) else {
                self.refreshFavoriteMarkers()
                return
            }

            let wgsPos = YBMapPos(x: coordinate.longitude, y: coordinate.latitude)
            guard let mapPos = projection.fromWgs84(wgsPos),
                  let style = self.createDestinationMarkerStyle() else {
                print("BaseMapViewModel: Failed to create marker position or style")
                return
            }
            
            let marker = YBMarker(pos: mapPos, style: style)
            dataSource.add(marker)
            self.destinationMarker = marker
            self.refreshFavoriteMarkers()
        }
        
        if Thread.isMainThread {
            addMarkerOnMain()
        } else {
            DispatchQueue.main.async(execute: addMarkerOnMain)
        }
    }
    
    /// Clears the destination marker
    func clearDestinationMarker() {
        let clearMarkerOnMain = { [weak self] in
            guard let self = self else { return }
            
            self.markerLock.lock()
            defer { self.markerLock.unlock() }
            
            // Reset unconditionally so favorite state stays in sync even if the marker is gone.
            self.destinationMarkerCoordinate = nil
            self.refreshFavoriteMarkers()

            guard let markerDataSource = self.markerDataSource else {
                return
            }
            if let marker = self.destinationMarker {
                markerDataSource.remove(marker)
                self.destinationMarker = nil
            }
        }
        
        // Ensure marker removal happens on main thread to prevent Metal command buffer errors
        if Thread.isMainThread {
            clearMarkerOnMain()
        } else {
            DispatchQueue.main.async(execute: clearMarkerOnMain)
        }
    }
    
    func showDestinationPopup(at coordinate: CLLocationCoordinate2D, title: String, desc: String = "") {
        _ = (coordinate, title, desc)
        let clearOnMain = { [weak self] in
            guard let self = self else { return }
            self.markerLock.lock()
            defer { self.markerLock.unlock() }
            if let existing = self.destinationPopup, let dataSource = self.markerDataSource {
                dataSource.remove(existing)
            }
            self.destinationPopup = nil
        }
        if Thread.isMainThread {
            clearOnMain()
        } else {
            DispatchQueue.main.async(execute: clearOnMain)
        }
    }

    // MARK: - Intermediate Stop (Waypoint) Markers

    private static let intermediateStopColor = UIColor(red: 1.0, green: 0.314, blue: 0.192, alpha: 1.0)
    private static let completedIntermediateStopColor = UIColor(red: 0x4C / 255.0, green: 0xAF / 255.0, blue: 0x50 / 255.0, alpha: 1.0)

    func updateIntermediateStopMarkers(_ stops: [RouteStop]) {
        let updateOnMain = { [weak self] in
            guard let self = self else { return }

            self.markerLock.lock()
            defer { self.markerLock.unlock() }

            guard let mapView = self.mapView,
                  let projection = mapView.getOptions()?.getBaseProjection() else {
                return
            }

            if self.markerDataSource == nil {
                self.setupMarkerLayer(on: mapView)
            }
            guard let dataSource = self.markerDataSource else { return }

            for marker in self.intermediateStopMarkers {
                dataSource.remove(marker)
            }
            self.intermediateStopMarkers.removeAll()

            for (index, stop) in stops.enumerated() {
                var position = stop.coordinate
                if index < self.snappedIntermediateStopPositions.count {
                    let snapped = self.snappedIntermediateStopPositions[index]
                    if snapped.latitude != 0.0 || snapped.longitude != 0.0 {
                        position = snapped
                    }
                }
                let isCompleted = self.completedIntermediateStopIds.contains(stop.id)
                let wgsPos = YBMapPos(x: position.longitude, y: position.latitude)
                guard let mapPos = projection.fromWgs84(wgsPos),
                      let icon = ModernMarkerIcon.createNumberedIcon(
                        number: index + 1,
                        color: isCompleted
                            ? BaseMapViewModel.completedIntermediateStopColor
                            : BaseMapViewModel.intermediateStopColor
                      ),
                      let bitmap = YBBitmapUtils.createBitmap(from: icon),
                      let builder = YBMarkerStyleBuilder() else {
                    continue
                }

                builder.setBitmap(bitmap)
                builder.setSize(35.0)
                if let constScreenSize = YBBillboardScaling(rawValue: 2) {
                    builder.setScalingMode(constScreenSize)
                }
                guard let style = builder.buildStyle(),
                      let marker = YBMarker(pos: mapPos, style: style) else { continue }
                dataSource.add(marker)
                self.intermediateStopMarkers.append(marker)
            }

            if let pending = self.pendingRouteStopCoordinate,
               let mapPos = projection.fromWgs84(YBMapPos(x: pending.longitude, y: pending.latitude)),
               let icon = ModernMarkerIcon.createNumberedIcon(
                    text: "+",
                    color: BaseMapViewModel.intermediateStopColor
               ),
               let bitmap = YBBitmapUtils.createBitmap(from: icon),
               let builder = YBMarkerStyleBuilder() {
                builder.setBitmap(bitmap)
                builder.setSize(35.0)
                if let constScreenSize = YBBillboardScaling(rawValue: 2) {
                    builder.setScalingMode(constScreenSize)
                }
                if let style = builder.buildStyle(),
                   let marker = YBMarker(pos: mapPos, style: style) {
                    dataSource.add(marker)
                    self.intermediateStopMarkers.append(marker)
                }
            }
        }

        if Thread.isMainThread {
            updateOnMain()
        } else {
            DispatchQueue.main.async(execute: updateOnMain)
        }
    }

    func clearIntermediateStopMarkers() {
        let clearOnMain = { [weak self] in
            guard let self = self else { return }

            self.markerLock.lock()
            defer { self.markerLock.unlock() }

            guard let dataSource = self.markerDataSource else {
                self.intermediateStopMarkers.removeAll()
                return
            }
            for marker in self.intermediateStopMarkers {
                dataSource.remove(marker)
            }
            self.intermediateStopMarkers.removeAll()
        }

        if Thread.isMainThread {
            clearOnMain()
        } else {
            DispatchQueue.main.async(execute: clearOnMain)
        }
    }

    /// Creates marker style for destination
    func createDestinationMarkerStyle() -> YBMarkerStyle? {
        guard let builder = YBMarkerStyleBuilder() else { return nil }

        // Android createDestinationMarkerBitmap parity:
        // 80 px source bitmap rendered as a 35f centered marker.
        let markerSize: Float = 35
        builder.setSize(markerSize)
        builder.setAnchorPointX(0)
        builder.setAnchorPointY(0)
        builder.setClickSize(markerSize * 1.5)
        builder.setPlacementPriority(11)

        if let constScreenSize = YBBillboardScaling(rawValue: 2) {
            builder.setScalingMode(constScreenSize)
        }

        if let image = createDestinationFlagIcon(),
           let bitmap = YBBitmapUtils.createBitmap(from: image) {
            builder.setBitmap(bitmap)
        }

        return builder.buildStyle()
    }

    private func createDestinationFlagIcon() -> UIImage? {
        let size = CGSize(width: 80, height: 80)
        return UIGraphicsImageRenderer(size: size).image { rendererContext in
            let context = rendererContext.cgContext
            let center = CGPoint(x: 40, y: 40)
            let circleRect = CGRect(x: 4, y: 4, width: 72, height: 72)

            context.setFillColor(UIColor(red: 33 / 255, green: 150 / 255, blue: 243 / 255, alpha: 1).cgColor)
            context.fillEllipse(in: circleRect)
            context.setStrokeColor(UIColor.white.cgColor)
            context.setLineWidth(6)
            context.strokeEllipse(in: circleRect)

            // Android finish.xml is drawn at 50% of the source bitmap (40x40).
            let iconScale: CGFloat = 40 / 24
            context.saveGState()
            context.translateBy(x: center.x - 12 * iconScale, y: center.y - 12 * iconScale)
            context.scaleBy(x: iconScale, y: iconScale)
            context.setStrokeColor(UIColor.white.cgColor)
            context.setLineWidth(1.5)
            context.setLineCap(.round)
            context.move(to: CGPoint(x: 5.75, y: 1.75))
            context.addLine(to: CGPoint(x: 5.75, y: 21.75))
            context.strokePath()

            context.setFillColor(UIColor.white.cgColor)
            context.beginPath()
            context.move(to: CGPoint(x: 6.5, y: 3.6))
            context.addLine(to: CGPoint(x: 8.22, y: 3.26))
            context.addCurve(
                to: CGPoint(x: 13.35, y: 3.79),
                control1: CGPoint(x: 9.87, y: 2.93),
                control2: CGPoint(x: 11.58, y: 3.08)
            )
            context.addCurve(
                to: CGPoint(x: 18.26, y: 4.12),
                control1: CGPoint(x: 14.91, y: 4.41),
                control2: CGPoint(x: 16.63, y: 4.53)
            )
            context.addCurve(
                to: CGPoint(x: 19.75, y: 5.29),
                control1: CGPoint(x: 19.02, y: 3.93),
                control2: CGPoint(x: 19.75, y: 4.51)
            )
            context.addLine(to: CGPoint(x: 19.75, y: 12.65))
            context.addCurve(
                to: CGPoint(x: 18.47, y: 14.07),
                control1: CGPoint(x: 19.75, y: 13.30),
                control2: CGPoint(x: 19.31, y: 13.86)
            )
            context.addCurve(
                to: CGPoint(x: 13.14, y: 13.71),
                control1: CGPoint(x: 16.70, y: 14.51),
                control2: CGPoint(x: 14.84, y: 14.39)
            )
            context.addCurve(
                to: CGPoint(x: 8.22, y: 13.26),
                control1: CGPoint(x: 11.58, y: 13.08),
                control2: CGPoint(x: 9.87, y: 12.93)
            )
            context.addLine(to: CGPoint(x: 6.5, y: 13.6))
            context.closePath()
            context.fillPath()
            context.restoreGState()
        }
    }
    
    private func createCustomIcon(for style: MarkerStyle) -> UIImage? {
        let color = style.color.uiColor
        let size = CGFloat(style.size)
        
        switch style.iconType {
        case .pin:
            return ModernMarkerIcon.createPinIcon(color: color, size: size)
        case .circle:
            return ModernMarkerIcon.createCircleIcon(color: color, size: size)
        case .locationDot:
            return ModernMarkerIcon.createLocationDotIcon(color: color, size: size)
        case .defaultIcon:
            return nil
        }
    }
    
    private func fallbackToColorMarker(_ builder: YBMarkerStyleBuilder?, style: MarkerStyle) {
        let color = style.color.rgbValue
        let markerColor = YBColor(
            r: UInt8(color.r * 255),
            g: UInt8(color.g * 255),
            b: UInt8(color.b * 255),
            a: UInt8(color.a * 255)
        )
        builder?.setColor(markerColor)
    }
    
    // MARK: - Route Drawing
    
    /// Shows route on map by creating a route layer
    func drawRoute(_ route: RouteResult) {
        let drawRouteOnMain = { [weak self] in
            guard let self = self,
                  let mapView = self.mapView else { return }
            
            self.routeLock.lock()
            defer { self.routeLock.unlock() }
            
            // Remove previous route layer if exists (synchronously since we're already on main thread)
            if let existingLayer = self.routeLayer {
                _ = mapView.getLayers()?.remove(existingLayer)
                self.routeLayer = nil
            }
            
            // Create route layer
            guard let projection = mapView.getOptions()?.getBaseProjection(),
                  let dataSource = YBLocalVectorDataSource(projection: projection) else {
                print("BaseMapViewModel: Failed to create route data source")
                return
            }
            
            self.addRouteLine(route, index: 0, isSelected: true, to: dataSource, projection: projection)

            // Route-time popups are now provided natively by the SDK;
            // no app-layer popup is created here.

            // Create and add route layer
            let layer = YBVectorLayer(dataSource: dataSource)
            mapView.getLayers()?.add(layer)
            self.routeLayer = layer
        }

        // Ensure all map operations happen on main thread to prevent Metal command buffer errors
        if Thread.isMainThread {
            drawRouteOnMain()
        } else {
            DispatchQueue.main.async(execute: drawRouteOnMain)
        }

        // Toll booths come bundled with the route; draw them on top of the route line.
        drawTollMarkers(route.tollBooths)
    }

    
    func drawRoutes(
        _ routes: [RouteResult],
        selectedIndex: Int = 0,
        usesNativeRouteLayer: Bool = false,
        sdkBundleLayers: [YBLayer] = []
    ) {
        let drawOnMain = { [weak self] in
            guard let self = self, let mapView = self.mapView else { return }

            self.routeLock.lock()
            defer { self.routeLock.unlock() }

            self.routeResults = routes
            self.selectedRouteIndex = max(0, min(selectedIndex, routes.count - 1))
            self.usesNativeRoutePreviewLayer = usesNativeRouteLayer

            // Remove previous route layer if it exists.
            if let existingLayer = self.routeLayer {
                _ = mapView.getLayers()?.remove(existingLayer)
                self.routeLayer = nil
            }

            if !usesNativeRouteLayer {
                // Fallback flows without a prepared SDK bundle still need the
                // app-owned route geometry.
                guard !routes.isEmpty,
                      let projection = mapView.getOptions()?.getBaseProjection(),
                      let dataSource = YBLocalVectorDataSource(projection: projection) else {
                    print("BaseMapViewModel: Failed to create alternative route data source")
                    return
                }

                let selected = self.selectedRouteIndex

                for (index, route) in routes.enumerated() where index != selected {
                    self.addRouteLine(route, index: index, isSelected: false, to: dataSource, projection: projection)
                }
                self.addRouteLine(routes[selected], index: selected, isSelected: true, to: dataSource, projection: projection)

                // Route-time popups are now provided natively by the SDK;
                // no app-layer popups are created here.

                let layer = YBVectorLayer(dataSource: dataSource)

                let listener = RouteSelectionEventListener()
                listener?.owner = self
                layer?.setVectorElementEventListener(listener)
                self.routeSelectionListener = listener

                mapView.getLayers()?.add(layer)
                self.routeLayer = layer
            }

            // Attach tap listeners to SDK bundle layers so alternative routes
            // can be selected even when the SDK draws the route lines natively.
            self.setupSDKRouteClickListeners(sdkBundleLayers)

            self.bringOverlayLayersToFront()
        }

        if Thread.isMainThread {
            drawOnMain()
        } else {
            DispatchQueue.main.async(execute: drawOnMain)
        }

        // Toll markers belong to the currently selected route.
        let activeIndex = max(0, min(selectedIndex, routes.count - 1))
        let activeTollBooths = routes.indices.contains(activeIndex) ? routes[activeIndex].tollBooths : []
        drawTollMarkers(activeTollBooths)
    }

    /// Adds a single route polyline to `dataSource`, tagged with its `segment_index`.
    private func addRouteLine(_ route: RouteResult, index: Int, isSelected: Bool,
                              to dataSource: YBLocalVectorDataSource, projection: YBProjection) {
        let lineStyleBuilder = YBLineStyleBuilder()
        if isSelected {
            lineStyleBuilder?.setWidth(4.0)
            lineStyleBuilder?.setColor(YBColor(r: 0, g: 150, b: 255, a: 255))
        } else {
            lineStyleBuilder?.setWidth(3.0)
            lineStyleBuilder?.setColor(YBColor(r: 165, g: 180, b: 252, a: 255))
        }
        guard let lineStyle = lineStyleBuilder?.buildStyle() else { return }

        if route.isPedestrian {
            let pedestrianStyle = isSelected
                ? (route.pedestrianLineStyle ?? makeFallbackPedestrianLineStyle())
                : PedestrianRouteLineStyleFactory.alternativePreviewStyle()
            guard let pedestrianStyle else { return }
            addRouteSegmentLine(route.geometry, style: pedestrianStyle, index: index, type: "pedestrian", to: dataSource, projection: projection)
            return
        }

        var roadSegments: [[CLLocationCoordinate2D]]
        if route.roadSegments.isEmpty {
            roadSegments = route.ferrySegments.isEmpty
                ? [route.geometry]
                : makeRoadFallbackSegments(from: route.geometry, excluding: route.ferrySegments)
        } else {
            roadSegments = route.roadSegments
        }
        if !route.ferrySegments.isEmpty {
            roadSegments = roadSegments.flatMap { segment in
                makeRoadFallbackSegments(from: segment, excluding: route.ferrySegments)
            }
        }
        print("BaseMapViewModel: draw route[\(index)] selected=\(isSelected) roadSegments=\(roadSegments.count), ferrySegments=\(route.ferrySegments.count)")
        for segment in roadSegments {
            addRouteSegmentLine(segment, style: lineStyle, index: index, type: "road", to: dataSource, projection: projection)
        }

        let ferryStyle = route.ferryLineStyle ?? makeFallbackFerryLineStyle()
        for segment in route.ferrySegments {
            guard let ferryStyle = ferryStyle else { continue }
            addRouteSegmentLine(segment, style: ferryStyle, index: index, type: "ferry", to: dataSource, projection: projection)
        }
    }

    private func makeRoadFallbackSegments(from geometry: [CLLocationCoordinate2D],
                                          excluding ferrySegments: [[CLLocationCoordinate2D]]) -> [[CLLocationCoordinate2D]] {
        guard geometry.count >= 2 else { return [] }

        let excludedRanges = ferrySegments.compactMap { segment -> ClosedRange<Int>? in
            guard let startCoordinate = segment.first,
                  let endCoordinate = segment.last,
                  let startIndex = nearestCoordinateIndex(in: geometry, to: startCoordinate, maxDistanceSquared: routePointMatchThresholdSquared),
                  let endIndex = nearestCoordinateIndex(in: geometry, to: endCoordinate, maxDistanceSquared: routePointMatchThresholdSquared) else {
                return nil
            }

            return min(startIndex, endIndex)...max(startIndex, endIndex)
        }.sorted { lhs, rhs in
            lhs.lowerBound < rhs.lowerBound
        }

        guard !excludedRanges.isEmpty else { return [geometry] }

        var segments: [[CLLocationCoordinate2D]] = []
        var cursor = 0
        for range in excludedRanges {
            let lowerBound = max(0, min(range.lowerBound, geometry.count - 1))
            let upperBound = max(0, min(range.upperBound, geometry.count - 1))

            if cursor < lowerBound {
                let roadSegment = Array(geometry[cursor...lowerBound])
                if roadSegment.count >= 2 {
                    segments.append(roadSegment)
                }
            }
            cursor = max(cursor, upperBound)
        }

        if cursor < geometry.count - 1 {
            let roadSegment = Array(geometry[cursor...(geometry.count - 1)])
            if roadSegment.count >= 2 {
                segments.append(roadSegment)
            }
        }

        return segments
    }

    private var routePointMatchThresholdSquared: Double {
        let thresholdDegrees = 0.0005
        return thresholdDegrees * thresholdDegrees
    }

    private func nearestCoordinateIndex(in coordinates: [CLLocationCoordinate2D],
                                        to coordinate: CLLocationCoordinate2D,
                                        maxDistanceSquared: Double? = nil) -> Int? {
        guard !coordinates.isEmpty else { return nil }

        var nearestIndex = 0
        var nearestDistance = Double.greatestFiniteMagnitude
        for (index, candidate) in coordinates.enumerated() {
            let distance = coordinateDistanceSquared(candidate, coordinate)
            if distance < nearestDistance {
                nearestDistance = distance
                nearestIndex = index
            }
        }
        if let maxDistanceSquared, nearestDistance > maxDistanceSquared {
            return nil
        }
        return nearestIndex
    }

    private func coordinateDistanceSquared(_ lhs: CLLocationCoordinate2D,
                                           _ rhs: CLLocationCoordinate2D) -> Double {
        let latitudeDelta = lhs.latitude - rhs.latitude
        let longitudeDelta = lhs.longitude - rhs.longitude
        return latitudeDelta * latitudeDelta + longitudeDelta * longitudeDelta
    }

    private func addRouteSegmentLine(_ coordinates: [CLLocationCoordinate2D],
                                     style: YBLineStyle,
                                     index: Int,
                                     type: String,
                                     to dataSource: YBLocalVectorDataSource,
                                     projection: YBProjection) {
        guard let points = mapPosVector(from: coordinates, projection: projection),
              points.size() >= 2 else { return }

        let routeLine = YBLine(poses: points, style: style)
        let metaData = YBStringVariantMap()
        metaData?.set("segment_index", x: YBVariant(string: "\(index)"))
        metaData?.set("route_segment_type", x: YBVariant(string: type))
        routeLine?.setMetaData(metaData)
        dataSource.add(routeLine)
    }

    private func mapPosVector(from coordinates: [CLLocationCoordinate2D],
                              projection: YBProjection) -> YBMapPosVector? {
        let routePoints = YBMapPosVector()
        for coordinate in coordinates {
            let wgs84Pos = YBMapPos(x: coordinate.longitude, y: coordinate.latitude)
            if let mapPos = projection.fromWgs84(wgs84Pos) {
                routePoints?.add(mapPos)
            }
        }
        return routePoints
    }

    private func makeFallbackFerryLineStyle() -> YBLineStyle? {
        FerryRouteLineStyleFactory.previewStyle()
    }

    private func makeFallbackPedestrianLineStyle() -> YBLineStyle? {
        PedestrianRouteLineStyleFactory.previewStyle()
    }

    func selectRoute(at index: Int) {
        // Do not switch routes while navigating; the active route state belongs to the SDK bundle.
        // Redrawing active layers or installing listeners may conflict with SDK locks.
        guard navigationState != .navigating else { return }
        guard index >= 0, index < routeResults.count, index != selectedRouteIndex else { return }
        let routes = routeResults
        let selectedRoute = routes[index]

        // Redraw with the new selection (keeps tap listener and styling consistent).
        drawRoutes(
            routes,
            selectedIndex: index,
            usesNativeRouteLayer: usesNativeRoutePreviewLayer,
            sdkBundleLayers: currentSDKBundleLayers
        )

        // Let the view model update its published summary fields.
        onRouteSelectionChanged?(index, selectedRoute)
    }

    /// Resets alternative-route state. Called whenever routes are cleared.
    private func resetAlternativeRouteState() {
        // Do not call setVectorElementEventListener(nil) on currentSDKBundleLayers.
        // These layers belong to the navigation bundle; clearing the listener may break
        // the SDK's onBetterRouteAvailable callback.
        //
        // Do not release these listeners while navigation is starting (before beginNavigation).
        // SWIG may release the listener objects and break better-route detection.
        // The selectRoute guard prevents this during active navigation.
        routeResults = []
        selectedRouteIndex = 0
        routeSelectionListener = nil
        sdkRouteSelectionListeners.removeAll()
        currentSDKBundleLayers.removeAll()
        usesNativeRoutePreviewLayer = false
    }

    /// Attaches tap listeners to each SDK bundle layer so that tapping a
    /// native route line or popup selects that alternative route.
    /// Mirrors Android's `setupRouteClickListener` in YolbilNavigationUsage.kt.
    private func setupSDKRouteClickListeners(_ layers: [YBLayer]) {
        sdkRouteSelectionListeners.removeAll()
        currentSDKBundleLayers = layers
        guard !layers.isEmpty else { return }
        for (layerIndex, layer) in layers.enumerated() {
            guard let vectorLayer = layer as? YBVectorLayer else { continue }
            let listener = SDKRouteLayerClickListener()
            listener?.owner = self
            listener?.layerIndex = Int32(layerIndex)
            vectorLayer.setVectorElementEventListener(listener)
            if let listener = listener {
                sdkRouteSelectionListeners.append(listener)
            }
        }
    }


    func fitRoutesOnMap(_ routes: [RouteResult]) {
        let combined = routes.flatMap { $0.geometry }
        guard !combined.isEmpty else { return }
        // Reuse the single-route fit by wrapping the union geometry in a RouteResult.
        let union = RouteResult(
            geometry: combined,
            roadSegments: [],
            ferrySegments: [],
            isPedestrian: false,
            distance: 0,
            duration: 0,
            fuelUsed: nil,
            instructions: [],
            bounds: RouteBounds(minLat: 0, minLon: 0, maxLat: 0, maxLon: 0),
            price: 0,
            tollBooths: [],
            ferryLineStyle: nil,
            pedestrianLineStyle: nil
        )
        fitRouteOnMap(union)
    }

    // MARK: - Toll Booth Markers (Android: MapTollCustomPopup)

    /// Draws toll booth markers supplied by the SDK along the current route.
    /// Always clears previous toll markers first so route changes refresh cleanly.
    func drawTollMarkers(_ tollBooths: [TollBooth]) {
        let drawOnMain = { [weak self] in
            guard let self = self,
                  let mapView = self.mapView else { return }

            self.routeLock.lock()
            defer { self.routeLock.unlock() }

            // Remove existing toll layer
            if let existingLayer = self.tollLayer {
                _ = mapView.getLayers()?.remove(existingLayer)
                self.tollLayer = nil
                self.tollDataSource = nil
            }

            // Gateway routes draw the snapshot gates through RouteTollPresentation.
            guard !Constants.API.useGatewayNavigation, !tollBooths.isEmpty else { return }

            guard let projection = mapView.getOptions()?.getBaseProjection(),
                  let dataSource = YBLocalVectorDataSource(projection: projection) else {
                print("BaseMapViewModel: Failed to create toll data source")
                return
            }

            for booth in tollBooths {
                let wgs84Pos = YBMapPos(x: booth.coordinate.longitude, y: booth.coordinate.latitude)
                guard let mapPos = projection.fromWgs84(wgs84Pos),
                      let icon = TollMarkerIcon.createCardIcon(for: booth),
                      let bitmap = YBBitmapUtils.createBitmap(from: icon),
                      let builder = YBMarkerStyleBuilder() else { continue }

                builder.setBitmap(bitmap)
                builder.setSize(20.0)
                builder.setScaleWithDPI(true)
                builder.setAnchorPointX(0.0)
                builder.setAnchorPointY(0.0)
                if let screenSizeScaling = YBBillboardScaling(rawValue: 2) {
                    builder.setScalingMode(screenSizeScaling)
                }

                guard let style = builder.buildStyle() else { continue }
                let marker = YBMarker(pos: mapPos, style: style)
                dataSource.add(marker)
            }

            let layer = YBVectorLayer(dataSource: dataSource)
            mapView.getLayers()?.add(layer)
            self.tollDataSource = dataSource
            self.tollLayer = layer
        }

        if Thread.isMainThread {
            drawOnMain()
        } else {
            DispatchQueue.main.async(execute: drawOnMain)
        }
    }

    /// Removes all toll booth markers from the map.
    func clearTollMarkers() {
        let clearOnMain = { [weak self] in
            guard let self = self else { return }

            self.routeLock.lock()
            defer { self.routeLock.unlock() }

            guard let mapView = self.mapView, let layer = self.tollLayer else { return }
            _ = mapView.getLayers()?.remove(layer)
            self.tollLayer = nil
            self.tollDataSource = nil
        }

        if Thread.isMainThread {
            clearOnMain()
        } else {
            DispatchQueue.main.async(execute: clearOnMain)
        }
    }
    
    /// Removes route layer from map
    func clearRouteLayer() {
        let clearRouteOnMain = { [weak self] in
            guard let self = self else { return }
            
            self.routeLock.lock()
            defer { self.routeLock.unlock() }
            
            // Clear alternative-route bookkeeping whenever the route layer is removed
            self.resetAlternativeRouteState()

            guard let mapView = self.mapView, let layer = self.routeLayer else { return }
            _ = mapView.getLayers()?.remove(layer)
            self.routeLayer = nil
        }

        // Ensure layer removal happens on main thread to prevent Metal command buffer errors
        if Thread.isMainThread {
            clearRouteOnMain()
        } else {
            DispatchQueue.main.async(execute: clearRouteOnMain)
        }

        // Toll markers belong to the route; remove them whenever the route is cleared.
        clearTollMarkers()
    }
    
    /// Fits map viewport to show the entire route
    func fitGeometryOnMap(_ geometry: [CLLocationCoordinate2D],
                          edgePadding: CGFloat = 40,
                          topPadding: CGFloat = 0,
                          bottomPadding: CGFloat = 0,
                          bottomObstruction: CGFloat = 0,
                          durationSeconds: Float = 0.3) {
        guard let mapView = mapView,
              let projection = mapView.getOptions()?.getBaseProjection(),
              !geometry.isEmpty else { return }

        // Route/geometry overview is a manual camera operation.
        isFollowingUser = false
        isDeviceOrientationFocused = false
        mapInteractionManager.setUserFollowing(false)

        var minLon = Double.greatestFiniteMagnitude
        var minLat = Double.greatestFiniteMagnitude
        var maxLon = -Double.greatestFiniteMagnitude
        var maxLat = -Double.greatestFiniteMagnitude

        for coordinate in geometry where coordinate.latitude.isFinite && coordinate.longitude.isFinite {
            minLon = min(minLon, coordinate.longitude)
            minLat = min(minLat, coordinate.latitude)
            maxLon = max(maxLon, coordinate.longitude)
            maxLat = max(maxLat, coordinate.latitude)
        }

        guard minLon.isFinite, minLat.isFinite, maxLon.isFinite, maxLat.isFinite else { return }

        if minLon == maxLon && minLat == maxLat {
            if let focus = projection.fromWgs84(YBMapPos(x: minLon, y: minLat)) {
                mapView.setFocus(focus, durationSeconds: durationSeconds)
            }
            return
        }

        guard let minPos = projection.fromWgs84(YBMapPos(x: minLon, y: minLat)),
              let maxPos = projection.fromWgs84(YBMapPos(x: maxLon, y: maxLat)) else { return }
        let bounds = YBMapBounds(min: minPos, max: maxPos)

        let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
        let viewWidth = mapView.bounds.width * scale
        let viewHeight = mapView.bounds.height * scale
        guard viewWidth > 0, viewHeight > 0 else { return }

        let edgePx = max(0, edgePadding * scale)
        let topPx = max(0, topPadding * scale + edgePx)
        let bottomReservedPx = max(0, bottomObstruction * scale + bottomPadding * scale + edgePx)

        let bottomPx: CGFloat
        if bottomReservedPx > 0 || topPx > 0 {
            bottomPx = max(viewHeight - bottomReservedPx, topPx + 1)
        } else {
            // Android heuristiği: uzun rota daha çok uzaklaşır, kısa rota daha çok yakınlaşır.
            let span = max(maxLon - minLon, maxLat - minLat)
            let fraction: CGFloat = span >= 1.0 ? 0.45 : (span >= 0.25 ? 0.60 : 0.80)
            bottomPx = max(1, viewHeight * fraction)
        }

        let screenBounds = YBScreenBounds(
            min: YBScreenPos(x: Float(edgePx), y: Float(topPx)),
            max: YBScreenPos(x: Float(viewWidth - edgePx), y: Float(bottomPx))
        )

        mapView.move(toFit: bounds, screenBounds: screenBounds, integerZoom: false, durationSeconds: durationSeconds)
    }

    func fitRouteOnMap(_ route: RouteResult) {
        guard let mapView = mapView,
              let projection = mapView.getOptions()?.getBaseProjection() else { return }
        
        guard !route.geometry.isEmpty else { return }
        
        // Calculate bounds from route geometry
        var minX = Double.greatestFiniteMagnitude
        var minY = Double.greatestFiniteMagnitude
        var maxX = -Double.greatestFiniteMagnitude
        var maxY = -Double.greatestFiniteMagnitude
        
        for coordinate in route.geometry {
            let wgs84Pos = YBMapPos(x: coordinate.longitude, y: coordinate.latitude)
            if let mapPos = projection.fromWgs84(wgs84Pos) {
                minX = min(minX, Double(mapPos.getX()))
                minY = min(minY, Double(mapPos.getY()))
                maxX = max(maxX, Double(mapPos.getX()))
                maxY = max(maxY, Double(mapPos.getY()))
            }
        }
        
        guard minX.isFinite, minY.isFinite, maxX.isFinite, maxY.isFinite else { return }
        
        let minPos = YBMapPos(x: minX, y: minY)
        let maxPos = YBMapPos(x: maxX, y: maxY)
        let bounds = YBMapBounds(min: minPos, max: maxPos)
        
        // Get screen bounds with padding
        let scale = UIScreen.main.scale
        let screenSize = UIScreen.main.bounds.size
        let widthPx = Double(screenSize.width * scale)
        let heightPx = Double(screenSize.height * scale)
        let sidePaddingPx = Double(24.0 * scale)
        let topPaddingPx = Double(80.0 * scale) // Slightly more space at the top
        let bottomPaddingPx = Double(screenSize.height * 0.52 * scale) // Clear the tall bottom sheet
        
        let minScreen = YBScreenPos(
            x: Float(max(0, sidePaddingPx)),
            y: Float(max(0, topPaddingPx))
        )
        let maxScreen = YBScreenPos(
            x: Float(max(0, widthPx - sidePaddingPx)),
            y: Float(max(0, heightPx - bottomPaddingPx))
        )
        let screenBounds = YBScreenBounds(min: minScreen, max: maxScreen)
        
        // Animate map to fit route bounds precisely without rounding to integer zoom
        mapView.move(toFit: bounds, screenBounds: screenBounds, integerZoom: false, durationSeconds: 0.5)
    }
    
    // MARK: - Map Controls
    
    /// Zooms in the map (serialized to prevent concurrent GPU access)
    func zoomIn() {
        mapOperationQueue.async { [weak self] in
            guard let self = self, let mapView = self.mapView else { return }
            
            DispatchQueue.main.async {
                self.stopFollowingUser()
                self.mapService.zoomIn(mapView, animated: true)
            }
        }
    }
    
    /// Zooms out the map (serialized to prevent concurrent GPU access)
    func zoomOut() {
        mapOperationQueue.async { [weak self] in
            guard let self = self, let mapView = self.mapView else { return }
            
            DispatchQueue.main.async {
                self.stopFollowingUser()
                self.mapService.zoomOut(mapView, animated: true)
            }
        }
    }
    
    /// Centers the map on current location (serialized to prevent concurrent GPU access)
    func centerOnCurrentLocation() {
        mapOperationQueue.async { [weak self] in
            guard let self = self, self.mapView != nil else { return }
            
            DispatchQueue.main.async {
                self.isFollowingUser = true
                self.isDeviceOrientationFocused = true
                self.mapInteractionManager.setUserFollowing(true)
                self.mapInteractionManager.exitPanMode()
                self.mapView?.setFollowBlueDot(true, zoom: Constants.Map.trackingZoom, durationSeconds: Constants.Map.followBlueDotDuration)
            }
        }
    }
    
    /// Focuses on a specific coordinate (serialized to prevent concurrent GPU access)
    func focusOn(coordinate: CLLocationCoordinate2D, zoom: Float? = nil) {
        mapOperationQueue.async { [weak self] in
            guard let self = self, let mapView = self.mapView else { return }
            
            DispatchQueue.main.async {
                self.stopFollowingUser()
                let location = CLLocation(latitude: coordinate.latitude, longitude: coordinate.longitude)
                self.mapService.setMapFocus(mapView, to: location, zoom: zoom ?? Constants.Map.closeZoom, animated: true)
            }
        }
    }
    
    /// Starts location tracking
    func startLocationTracking() {
        locationManager.startTracking()
        isFollowingUser = true
        isDeviceOrientationFocused = true
        mapInteractionManager.setUserFollowing(true)
        mapView?.setFollowBlueDot(true, zoom: Constants.Map.trackingZoom, durationSeconds: Constants.Map.followBlueDotDuration)
    }
    
    /// Stops location tracking
    func stopLocationTracking() {
        locationManager.stopTracking()
        isFollowingUser = false
        isDeviceOrientationFocused = false
    }
    
    /// Stops following user location (but keeps tracking)
    func stopFollowingUser() {
        isFollowingUser = false
        isDeviceOrientationFocused = false // Android pattern: disable orientation focus when user pans

        mapView?.setFollowBlueDot(false)
    }
    
    /// Centers map on user's current location and enables follow mode
    func centerMarker() {
        guard let mapView = mapView,
              locationManager.currentLocation != nil else {
            return
        }
        
        mapOperationQueue.async { [weak self] in
            guard let self = self else { return }
            
            DispatchQueue.main.async {
                // Enable device orientation focus (Android: isDeviceOrientationFocused = true)
                // Set focus position to current location (Android: setFocusPos(AppSession.getLastKnowLocation(), 0.5f))
                // Set zoom closer while navigating, otherwise use tracking zoom.
                let targetZoom = self.navigationState == .navigating
                    ? Constants.Map.navigationZoom
                    : Constants.Map.trackingZoom
                self.isFollowingUser = true
                self.isDeviceOrientationFocused = true
                self.mapInteractionManager.setUserFollowing(true)
                self.mapInteractionManager.exitPanMode()
                mapView.setFollowBlueDot(true, zoom: targetZoom, durationSeconds: Constants.Map.followBlueDotDuration)
                if self.navigationState == .navigating {
                    mapView.setTilt(Constants.Map.navigationTilt, durationSeconds: Constants.Map.rotationDuration)
                }
            }
        }
    }
    
    /// Updates map rotation based on device heading (Android pattern)
    /// - Parameters:
    ///   - heading: Device heading in degrees (0-360)
    ///   - duration: Animation duration in seconds (Android: 0.6f for nav, 1f for non-nav)
    ///   - forceUpdate: If true, update rotation even if isDeviceOrientationFocused is false (for non-navigation mode)
    func updateMapRotation(heading: Double, duration: Float = Constants.Map.rotationDuration, forceUpdate: Bool = false) {
        guard let mapView = mapView else {
            return
        }

        // NaN/sonsuz bir yön haritanın döndürme durumunu bozuyor; bozulan
        // rotation focusPos'u da geçersiz kılıyor ve altlık siyah kalıyor.
        // Kaynak ne olursa olsun tek noktadan süz.
        guard heading.isFinite else {
            Logger.log("Geçersiz harita yönü (NaN) yok sayıldı.", level: .warning)
            return
        }
        
        // Update rotation if device orientation is focused OR if forced (non-navigation mode)
        guard isDeviceOrientationFocused || forceUpdate else {
            return
        }
        
        // Android parity: use heading directly for map rotation.
        let mapHeading = heading.truncatingRemainder(dividingBy: 360.0)
        
        // Set map rotation
        mapView.setRotation(Float(mapHeading), durationSeconds: duration)
    }
    
    // MARK: - Navigation Helpers
    
    /// Translates navigation command to localized Turkish text (referans projeden güncellendi)
    /// Extracts command name from YBNavigationCommand (Android pattern: command.commands[0].name)
    /// Falls back to description() if commands array is not available
    func primaryTurnCommand(from command: YBNavigationCommand) -> YBTurnCommandEnum? {
        guard let commands = command.getCommands(), commands.size() > 0 else {
            return nil
        }
        return commands.get(0)
    }

    func nextTurnCommand(from command: YBNavigationCommand) -> YBTurnCommandEnum? {
        guard let commands = command.getNextCommands(), commands.size() > 0 else {
            return nil
        }
        return commands.get(0)
    }

    /// Komut adından ("TURN_COMMAND_TURN_RIGHT" ya da "TURN_RIGHT") SDK manevra kodu; bilinmeyen adda nil.
    static func turnCommand(named raw: String) -> YBTurnCommandEnum? {
        let prefix = "TURN_COMMAND_"
        let name = raw.hasPrefix(prefix) ? String(raw.dropFirst(prefix.count)) : raw
        return turnCommandsByName[name]
    }

    private static let turnCommandsByName: [String: YBTurnCommandEnum] = {
        var commands: [String: YBTurnCommandEnum] = [:]
        // getCommandName bilinmeyen değerde "NO_COMMAND" döndürür; yalnız 0 gerçekten NO_COMMAND'dır.
        for rawValue in 0...127 {
            guard let command = YBTurnCommandEnum(rawValue: rawValue) else { continue }
            let name = getCommandName(from: command)
            if name != "NO_COMMAND" || rawValue == 0 { commands[name] = command }
        }
        return commands
    }()

    static func getCommandName(from turnCommand: YBTurnCommandEnum) -> String {
        switch Int(turnCommand.rawValue) {
        case 1: return "TURN_RIGHT"
        case 2: return "TURN_RIGHT_SHARP"
        case 3: return "TURN_FAR_RIGHT"
        case 4: return "STAY_RIGHT"
        case 5: return "CONTINUE_RIGHT"
        case 6: return "TURN_SECOND_RIGHT"
        case 7: return "TURN_THIRD_RIGHT"
        case 8: return "TURN_RIGHT_AT_THE_END_OF_ROAD"
        case 9: return "TURN_RIGHT_ONTO_ACCOMODATION"
        case 10: return "TURN_LEFT"
        case 11: return "TURN_LEFT_SHARP"
        case 12: return "TURN_FAR_LEFT"
        case 13: return "STAY_LEFT"
        case 14: return "CONTINUE_LEFT"
        case 15: return "TURN_SECOND_LEFT"
        case 16: return "TURN_THIRD_LEFT"
        case 17: return "TURN_LEFT_AT_THE_END_OF_ROAD"
        case 18: return "TURN_LEFT_ONTO_ACCOMODATION"
        case 19: return "UTURN"
        case 20: return "CONTINUE_MIDDLE"
        case 21: return "TAKE_FIRST_EXIT_ON_ROUNDABOUT"
        case 22: return "TAKE_SECOND_EXIT_ON_ROUNDABOUT"
        case 23: return "TAKE_THIRD_EXIT_ON_ROUNDABOUT"
        case 24: return "TAKE_FOURTH_EXIT_ON_ROUNDABOUT"
        case 25: return "TAKE_FIFTH_EXIT_ON_ROUNDABOUT"
        case 26: return "TAKE_SIXTH_EXIT_ON_ROUNDABOUT"
        case 27: return "TAKE_SEVENTH_EXIT_ON_ROUNDABOUT"
        case 28: return "TAKE_EIGHTH_EXIT_ON_ROUNDABOUT"
        case 29: return "TAKE_NINTH_EXIT_ON_ROUNDABOUT"
        case 30: return "TAKE_TENTH_EXIT_ON_ROUNDABOUT"
        case 31: return "TAKE_ELEVENTH_EXIT_ON_ROUNDABOUT"
        case 32: return "TAKE_TWELFTH_EXIT_ON_ROUNDABOUT"
        case 33: return "WILL_REACH_YOUR_DESTINATION"
        case 34: return "REACHED_YOUR_DESTINATION"
        case 35: return "TURN_1_OCLOCK"
        case 36: return "TURN_2_OCLOCK"
        case 37: return "TURN_3_OCLOCK"
        case 38: return "TURN_4_OCLOCK"
        case 39: return "TURN_5_OCLOCK"
        case 40: return "TURN_6_OCLOCK"
        case 41: return "TURN_7_OCLOCK"
        case 42: return "TURN_8_OCLOCK"
        case 43: return "TURN_9_OCLOCK"
        case 44: return "TURN_10_OCLOCK"
        case 45: return "TURN_11_OCLOCK"
        case 46: return "TURN_12_OCLOCK"
        case 47: return "THEN"
        case 48: return "AFTERWARDS"
        case 49: return "ALONG"
        case 50: return "GO_STRAIGHT"
        case 51: return "SERVICE_ROAD"
        case 52: return "UNDERPASS"
        case 53: return "OVERPASS"
        case 54: return "PEDESTRIAN_ROAD"
        case 55: return "ABOUT_THE_ENTER_TUNNEL"
        case 56: return "IN_TUNNEL"
        case 57: return "AFTER_TUNNEL"
        case 58: return "EXCEEDED_THE_SPEED_LIMIT"
        case 59: return "TURN_SLIGHT_RIGHT"
        case 60: return "TURN_SLIGHT_LEFT"
        case 61: return "WALK_DIRECTION"
        case 62: return "CONTINUE_NAMED_ROAD"
        case 63: return "CROSS_WALK"
        case 64: return "TAKE_STAIRS"
        case 65: return "TAKE_PEDESTRIAN_OVERPASS"
        case 66: return "TAKE_PEDESTRIAN_UNDERPASS"
        case 67: return "WALK_THROUGH_PARK"
        case 68: return "BOARD_FERRY"
        case 69: return "LEAVE_FERRY"
        case 70: return "DESTINATION_RIGHT"
        case 71: return "DESTINATION_LEFT"
        case 72: return "CONTINUE_ONTO"
        // 73: GATEWAY_UNKNOWN; SDK yönü bilmediği için komut yok sayılır.
        case 74: return "WAYPOINT_ARRIVAL"
        case 75: return "ROUNDABOUT_EXIT"
        case 76: return "ENTER_MOTORWAY"
        case 77: return "LEAVE_MOTORWAY"
        case 78: return "ENTER_SERVICE_AREA"
        default: return "NO_COMMAND"
        }
    }

    /// Komut metni/ikonu üreten yardımcılar saf fonksiyondur (yalnızca gelen
    /// `YBNavigationCommand`'a bakar) ama instance metodu oldukları için
    /// çağıranlar her komutta `BaseMapViewModel()` yaratıyordu. Bu, saniyede bir
    /// kez yeni `MapService` + `NavigationService` + `RoutingService` üretip
    /// atmak ve her seferinde NotificationCenter'a iki gözlemci daha eklemek
    /// demekti. Navigasyonun sıcak yolunda bu hem gereksiz yük hem de gerçek bir
    /// yaşam döngüsü riskiydi. Metin/ikon üretmek için tek bir paylaşılan örnek
    /// kullanılır; bu örneğe asla harita bağlanmaz.
    static let commandTextFormatter = BaseMapViewModel()

    func commandName(from command: YBNavigationCommand) -> String? {
        if let primaryTurnCommand = primaryTurnCommand(from: command) {
            let commandName = BaseMapViewModel.getCommandName(from: primaryTurnCommand)
            if commandName != "NO_COMMAND" {
                return commandName
            }
        }
        return nil
    }

    func isDestinationReachedCommand(_ command: YBNavigationCommand) -> Bool {
        commandName(from: command) == "REACHED_YOUR_DESTINATION"
    }

    func commandRoadName(from command: YBNavigationCommand, fallbackStreetName: String? = nil) -> String {
        let nextRoadName = command.getNextRoadName()?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !nextRoadName.isEmpty {
            return nextRoadName
        }

        let fallback = fallbackStreetName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return fallback
    }
    
    /// Localizes command text from command name (Android getDirectionText pattern)
    /// Matches Android implementation from GetDirectionManifest.kt
    func localizedDirection(from command: YBNavigationCommand) -> String {
        Self.directionText(forDirection: (commandName(from: command) ?? "").uppercased())
    }

    /// Geçersiz SDK mesafelerinin tamsayıya dönüşmesini önler.
    static func safeManeuverDistanceMeters(_ raw: Double) -> Int? {
        guard raw.isFinite, raw >= 0, raw < Double(Int.max) else { return nil }
        return Int(raw)
    }

    /// Android ile aynı tünel yaklaşım metni; diğer manevraların metni değişmez.
    static func maneuverDisplayText(forDirection direction: String, distanceMeters: Double?) -> String {
        guard direction.uppercased().contains("ABOUT_THE_ENTER_TUNNEL") else {
            return directionText(forDirection: direction)
        }
        guard let meters = distanceMeters, meters.isFinite, meters >= 0 else {
            return String(localized: "Tünel girişi", bundle: LanguageChangeHelper.bundle)
        }
        if meters < 500 {
            return String(localized: "Tünel girişine yaklaşıyorsunuz", bundle: LanguageChangeHelper.bundle)
        }
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        formatter.usesGroupingSeparator = false
        formatter.minimumFractionDigits = 0
        formatter.maximumFractionDigits = meters >= 1000 ? 1 : 0
        formatter.roundingMode = meters >= 1000 ? .halfEven : .down
        let value = meters >= 1000 ? meters / 1000 : meters
        let distance = (formatter.string(from: NSNumber(value: value)) ?? "\(value)") + (meters >= 1000 ? " km" : " m")
        let format = String(localized: "%@ sonra tünel girişi", bundle: LanguageChangeHelper.bundle)
        return String(format: format, distance)
    }

    /// Özel komutları genel dönüşlerden önce eşleştirir; bilinmeyende boş döner.
    static func directionText(forDirection raw: String) -> String {
        guard !raw.isEmpty else { return "" }

        // SDK'nın manevra metni, uygulama dilinde (Localization API). SDK sözlüğü o dilde değilse Türkçe uygulamada SDK'nın
        // Türkçe metni, diğer dillerde ve komut adı değilse aşağıdaki tablo (uygulamanın kendi çevirisi).
        let localization = LocalizationManager.shared
        if let command = turnCommand(named: raw),
           let text = localization.resolveInAppLanguage({ YBNavigationTextResolver.getManeuverText($0, command: command) }), !text.isEmpty,
           // Uygulama Türkçe değilken Türkçe yedekle aynı metin, çevirinin olmadığı demektir: o zaman aşağıdaki katalog.
           localization.appIsTurkish || text != YBNavigationTextResolver.getManeuverText(nil, command: command) {
            return text
        }

        if raw.contains("TURN_RIGHT_SHARP") { return String(localized: "Keskin sağa dön", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("TURN_LEFT_SHARP") { return String(localized: "Keskin sola dön", bundle: LanguageChangeHelper.bundle) }

        if raw.contains("TURN_SLIGHT_RIGHT") { return String(localized: "Hafif sağa dönün", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("TURN_SLIGHT_LEFT") { return String(localized: "Hafif sola dönün", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("BOARD_FERRY") { return String(localized: "Feribota binin", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("LEAVE_FERRY") { return String(localized: "Feribottan inin", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("ENTER_SERVICE_AREA") { return String(localized: "Servis alanına girin", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("ENTER_MOTORWAY") { return String(localized: "Otoyola girin", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("LEAVE_MOTORWAY") { return String(localized: "Otoyoldan çıkın", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("WAYPOINT_ARRIVAL") { return String(localized: "Ara durağa varıyorsunuz", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("DESTINATION_RIGHT") { return String(localized: "Hedefiniz sağda", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("DESTINATION_LEFT") { return String(localized: "Hedefiniz solda", bundle: LanguageChangeHelper.bundle) }
        if raw.contains("CONTINUE_NAMED_ROAD") || raw.contains("CONTINUE_ONTO") {
            return String(localized: "Yolu takip edin", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("ROUNDABOUT") {
            let ordinals = ["FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH", "SIXTH",
                            "SEVENTH", "EIGHTH", "NINTH", "TENTH", "ELEVENTH", "TWELFTH"]
            let exit = (ordinals.firstIndex { raw.contains("TAKE_\($0)_EXIT") } ?? -1) + 1
            return exit > 0 ? String(localized: "Dönel kavşakta \(exit). çıkıştan çıkın", bundle: LanguageChangeHelper.bundle) : String(localized: "Dönel kavşaktan çıkın", bundle: LanguageChangeHelper.bundle)
        }

        // Right turns (order matters - check specific before general)
        if raw.contains("TURN_RIGHT_SHARP") {
            return String(localized: "Keskin sağa dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_1_OCLOCK") || raw.contains("TURN_2_OCLOCK") {
            return String(localized: "Hafif sağa dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_FAR_RIGHT") {
            return String(localized: "Hafif sağa dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_SECOND_RIGHT") {
            return String(localized: "İkinci sağa dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_THIRD_RIGHT") {
            return String(localized: "Üçüncü sağa dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_RIGHT_AT_THE_END_OF_ROAD") {
            return String(localized: "Yolun sonunda sağa dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_RIGHT_ONTO_ACCOMODATION") {
            return String(localized: "Konaklama noktasına doğru sağa dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_RIGHT") {
            return String(localized: "Sağa dön", bundle: LanguageChangeHelper.bundle)
        }
        
        // Left turns (order matters - check specific before general)
        if raw.contains("TURN_LEFT_SHARP") {
            return String(localized: "Keskin sola dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_10_OCLOCK") || raw.contains("TURN_11_OCLOCK") {
            return String(localized: "Hafif sola dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_FAR_LEFT") {
            return String(localized: "Hafif sola dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_SECOND_LEFT") {
            return String(localized: "İkinci sola dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_THIRD_LEFT") {
            return String(localized: "Üçüncü sola dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_LEFT_AT_THE_END_OF_ROAD") {
            return String(localized: "Yolun sonunda sola dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_LEFT_ONTO_ACCOMODATION") {
            return String(localized: "Konaklama noktasına doğru sola dön", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TURN_LEFT") {
            return String(localized: "Sola dön", bundle: LanguageChangeHelper.bundle)
        }
        
        // Stay/Continue (order matters)
        if raw.contains("STAY_RIGHT") {
            return String(localized: "Sağda kal", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("CONTINUE_RIGHT") {
            return String(localized: "Sağa devam et", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("STAY_LEFT") {
            return String(localized: "Solda kal", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("CONTINUE_LEFT") {
            return String(localized: "Sola devam et", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("CONTINUE_MIDDLE") {
            return String(localized: "Ortadan devam et", bundle: LanguageChangeHelper.bundle)
        }
        
        // U-turn
        if raw.contains("UTURN") {
            return String(localized: "U dönüşü yap", bundle: LanguageChangeHelper.bundle)
        }
        
        // Roundabout exits (order matters - check specific before general)
        if raw.contains("TAKE_FIRST_EXIT_ON_ROUNDABOUT") {
            return String(localized: "Dönel kavşaktan birinci çıkıştan çık", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TAKE_SECOND_EXIT_ON_ROUNDABOUT") {
            return String(localized: "Dönel kavşaktan ikinci çıkıştan çık", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TAKE_THIRD_EXIT_ON_ROUNDABOUT") {
            return String(localized: "Dönel kavşaktan üçüncü çıkıştan çık", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TAKE_FOURTH_EXIT_ON_ROUNDABOUT") {
            return String(localized: "Dönel kavşaktan dördüncü çıkıştan çık", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TAKE_FIFTH_EXIT_ON_ROUNDABOUT") {
            return String(localized: "Dönel kavşaktan beşinci çıkıştan çık", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("TAKE_SIXTH_EXIT_ON_ROUNDABOUT") {
            return String(localized: "Dönel kavşaktan altıncı çıkıştan çık", bundle: LanguageChangeHelper.bundle)
        }
        
        // Destination
        if raw.contains("WILL_REACH_YOUR_DESTINATION") {
            return String(localized: "Hedefinize ulaşmak üzeresiniz", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("REACHED_YOUR_DESTINATION") {
            return String(localized: "Hedefinize ulaştınız", bundle: LanguageChangeHelper.bundle)
        }
        
        // Go straight
        if raw.contains("GO_STRAIGHT") {
            return String(localized: "Düz devam et", bundle: LanguageChangeHelper.bundle)
        }
        
        // Service road
        if raw.contains("SERVICE_ROAD") {
            return String(localized: "Hizmet yoluna gir", bundle: LanguageChangeHelper.bundle)
        }
        
        // Underpass/Overpass
        if raw.contains("UNDERPASS") {
            return String(localized: "Alt geçitten geç", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("OVERPASS") {
            return String(localized: "Üst geçitten geç", bundle: LanguageChangeHelper.bundle)
        }
        
        // Pedestrian road
        if raw.contains("PEDESTRIAN_ROAD") {
            return String(localized: "Yaya yoluna dikkat et", bundle: LanguageChangeHelper.bundle)
        }
        
        // Tunnels
        if raw.contains("ABOUT_THE_ENTER_TUNNEL") {
            return String(localized: "Tünele girmek üzeresiniz", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("IN_TUNNEL") {
            return String(localized: "Tünelin içindesiniz", bundle: LanguageChangeHelper.bundle)
        }
        if raw.contains("AFTER_TUNNEL") {
            return String(localized: "Tünelden sonra devam et", bundle: LanguageChangeHelper.bundle)
        }
        
        // Speed limit
        if raw.contains("EXCEEDED_THE_SPEED_LIMIT") {
            return String(localized: "Hız sınırını aştınız", bundle: LanguageChangeHelper.bundle)
        }
        
        return ""
    }
    
    /// Gets SF Symbol icon name for navigation command
    /// Android-parity: `GetDirectionManifest.kt` → `getIconForDirection` ile birebir eşleşen
    /// asset ismi döner. Sıra kritik — daha spesifik case'ler (SHARP, SECOND, END_OF_ROAD)
    /// generic olanlardan (TURN_RIGHT, TURN_LEFT) önce kontrol edilmeli.
    func navigationIconName(from command: YBNavigationCommand) -> String {
        let raw = (commandName(from: command) ?? "").uppercased()
        let modifier = command.hasGuidance() ? (command.getManeuver()?.getModifier() ?? "") : ""
        return Self.iconAssetName(forDirection: raw, modifier: modifier)
    }

    func nextNavigationIconName(from command: YBNavigationCommand) -> String? {
        guard let nextTurnCommand = nextTurnCommand(from: command) else {
            return nil
        }
        let raw = BaseMapViewModel.getCommandName(from: nextTurnCommand).uppercased()
        guard raw != "NO_COMMAND" else {
            return nil
        }
        return Self.iconAssetName(forDirection: raw)
    }

    /// - Parameter modifier: Gateway manevrasının yönü ("slight_right", "left" vb.);
    ///   yalnızca taraf bilgisi gereken manevralarda (otoyol giriş/çıkış) kullanılır.
    static func iconAssetName(forDirection direction: String, modifier: String = "") -> String {
        guard !direction.isEmpty else { return "maneuver_none" }

        // Özel yönleri genel sağ/sol dönüşlerden önce eşleştir.
        if direction.contains("CONTINUE_NAMED_ROAD") || direction.contains("CONTINUE_ONTO") {
            return "maneuver_go_straight"
        }
        if direction.contains("TURN_SLIGHT_RIGHT") { return "maneuver_turn_far_right" }
        if direction.contains("TURN_SLIGHT_LEFT") { return "maneuver_turn_far_left" }
        if direction.contains("FERRY") { return "maneuver_ferry" }
        if direction.contains("ENTER_SERVICE_AREA") { return "maneuver_service_road" }
        if direction.contains("ENTER_MOTORWAY") || direction.contains("LEAVE_MOTORWAY") {
            let base = direction.contains("ENTER_MOTORWAY") ? "maneuver_enter_motorway" : "maneuver_leave_motorway"
            // Yön bilgisi yoksa sağdan trafik gereği sağ varsayılır.
            return modifier.lowercased().contains("left") ? "\(base)_left" : "\(base)_right"
        }
        if direction.contains("ROUNDABOUT"),
           !["FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH", "SIXTH"]
               .contains(where: { direction.contains("TAKE_\($0)_EXIT") }) {
            return "maneuver_roundabout"
        }

        if direction.contains("TURN_RIGHT_SHARP") { return "maneuver_turn_right_sharp" }
        if direction.contains("TURN_FAR_RIGHT") { return "maneuver_turn_far_right" }
        if direction.contains("TURN_SECOND_RIGHT") { return "maneuver_turn_second_right" }
        if direction.contains("TURN_THIRD_RIGHT") { return "maneuver_turn_third_right" }
        if direction.contains("TURN_RIGHT_AT_THE_END_OF_ROAD") { return "maneuver_turn_right_at_the_end_of_road" }
        if direction.contains("TURN_RIGHT") { return "maneuver_turn_right" }

        if direction.contains("TURN_LEFT_SHARP") { return "maneuver_turn_left_sharp" }
        if direction.contains("TURN_FAR_LEFT") { return "maneuver_turn_far_left" }
        if direction.contains("TURN_SECOND_LEFT") { return "maneuver_turn_second_left" }
        if direction.contains("TURN_THIRD_LEFT") { return "maneuver_turn_third_left" }
        if direction.contains("TURN_LEFT_AT_THE_END_OF_ROAD") { return "maneuver_turn_left_at_the_end_of_road" }
        if direction.contains("TURN_LEFT") { return "maneuver_turn_left" }

        if direction.contains("TAKE_FIRST_EXIT_ON_ROUNDABOUT") { return "maneuver_take_first_exit_on_roundabout" }
        if direction.contains("TAKE_SECOND_EXIT_ON_ROUNDABOUT") { return "maneuver_take_second_exit_on_roundabout" }
        if direction.contains("TAKE_THIRD_EXIT_ON_ROUNDABOUT") { return "maneuver_take_third_exit_on_roundabout" }
        if direction.contains("TAKE_FOURTH_EXIT_ON_ROUNDABOUT") { return "maneuver_take_fourth_exit_on_roundabout" }
        if direction.contains("TAKE_FIFTH_EXIT_ON_ROUNDABOUT") { return "maneuver_take_fifth_exit_on_roundabout" }
        if direction.contains("TAKE_SIXTH_EXIT_ON_ROUNDABOUT") { return "maneuver_take_sixth_exit_on_roundabout" }

        if direction.contains("GO_STRAIGHT") { return "maneuver_go_straight" }
        if direction.contains("CONTINUE_MIDDLE") { return "maneuver_continue_middle" }
        if direction.contains("STAY_LEFT") { return "maneuver_stay_left" }
        if direction.contains("STAY_RIGHT") { return "maneuver_stay_right" }
        if direction.contains("CONTINUE_LEFT") { return "maneuver_continue_left" }
        if direction.contains("CONTINUE_RIGHT") { return "maneuver_continue_right" }

        if direction.contains("IN_TUNNEL") { return "maneuver_in_tunnel" }
        if direction.contains("ABOUT_THE_ENTER_TUNNEL") { return "maneuver_about_the_enter_tunnel" }
        if direction.contains("AFTER_TUNNEL") { return "maneuver_after_tunnel" }

        if direction.contains("UTURN") { return "maneuver_uturn" }
        if direction.contains("REACHED_YOUR_DESTINATION") { return "maneuver_reached_your_destination" }
        if direction.contains("WILL_REACH_YOUR_DESTINATION") { return "maneuver_will_reach_your_destination" }
        if direction.contains("PEDESTRIAN_ROAD") { return "maneuver_pedestrian_road" }
        if direction.contains("OVERPASS") { return "maneuver_overpass" }
        if direction.contains("UNDERPASS") { return "maneuver_underpass" }
        if direction.contains("EXCEEDED_THE_SPEED_LIMIT") { return "maneuver_exceeded_the_speed_limit" }
        if direction.contains("SERVICE_ROAD") { return "maneuver_service_road" }

        return "maneuver_none"
    }
    
    /// Ensures marker layer is on top of all other layers (especially navigation layer)
    func ensureMarkerLayerOnTop() {
        guard let mapView = mapView,
              let layers = mapView.getLayers() else {
            return
        }

        // Favorite layer is hoisted too, otherwise the nav layer covers it; stays below marker.
        for layer in [favoriteMarkerLayer, markerLayer, poiLabelLayer].compactMap({ $0 }) {
            if layers.remove(layer) {
                layers.add(layer)
            }
        }
    }

    // MARK: - Traffic Layer Management
    
    /// Attaches traffic layer to map
    func attachTrafficLayer(isRoutingStarted: Bool = false) {
        guard let mapView = mapView else {
            print("BaseMapViewModel: Cannot attach traffic layer - mapView is nil")
            return
        }
        
        // Don't attach if already attached
        if trafficLayer != nil {
            return
        }
        
        mapOperationQueue.async { [weak self] in
            guard let self = self else { return }
            
            DispatchQueue.main.async {
                if let layer = self.mapService.attachTrafficLayer(
                    to: mapView,
                    isRoutingStarted: isRoutingStarted
                ) {
                    self.trafficLayer = layer
                }
            }
        }
    }
    
    /// Detaches traffic layer from map
    func detachTrafficLayer() {
        guard let mapView = mapView,
              let layer = trafficLayer else {
            return
        }
        
        mapOperationQueue.async { [weak self] in
            guard let self = self else { return }
            
            DispatchQueue.main.async {
                self.mapService.detachTrafficLayer(from: mapView, layer: layer)
                self.trafficLayer = nil
            }
        }
    }
    
    func bringOverlayLayersToFront() {
        let reorder = { [weak self] in
            guard let self = self,
                  let mapView = self.mapView,
                  let layers = mapView.getLayers() else { return }

            // Android parity: trafik overlay'lerle birlikte üste taşınmaz, altlığın
            // hemen üstüne yerleşir - rota çizgisi ve marker'lar onun üstünde kalır.
            self.placeTrafficLayerAboveBase()

            // Favorite layer hoisted too, otherwise the route line covers it; stays below marker/blueDot.
            for layer in [self.favoriteMarkerLayer, self.markerLayer, self.poiLabelLayer, self.blueDotLayer].compactMap({ $0 }) {
                if layers.remove(layer) {
                    layers.add(layer)
                }
            }
        }

        if Thread.isMainThread {
            reorder()
        } else {
            DispatchQueue.main.async(execute: reorder)
        }
    }

    /// Trafik katmanını altlığın hemen üstüne yerleştirir (Android `placeTrafficLayerAboveBase`).
    func placeTrafficLayerAboveBase() {
        guard let mapView = mapView,
              let layer = trafficLayer else {
            return
        }
        
        mapOperationQueue.async { [weak self] in
            guard let self = self else { return }
            
            DispatchQueue.main.async {
                // The layer is rebuilt rather than re-added; see MapService for why.
                guard self.trafficLayer === layer else { return }
                self.trafficLayer = self.mapService.placeTrafficLayerAboveBase(
                    on: mapView,
                    layer: layer,
                    isRoutingStarted: self.navigationState == .navigating
                )
            }
        }
    }
    
    /// Updates traffic layer route state
    func updateTrafficLayerRouteState(isRoutingStarted: Bool) {
        guard let layer = trafficLayer else { return }
        
        mapOperationQueue.async { [weak self] in
            guard let self = self else { return }
            
            DispatchQueue.main.async {
                self.mapService.updateTrafficLayerRouteState(layer, isRoutingStarted: isRoutingStarted)
            }
        }
    }
    
    /// Checks if traffic layer is attached
    var isTrafficLayerAttached: Bool {
        return trafficLayer != nil
    }
}


/// Handles taps on the persistent home/work markers.
class FavoriteMarkerEventListener: YBVectorElementEventListener {
    weak var viewModel: BaseMapViewModel?

    override func onVectorElementClicked(_ clickInfo: YBVectorElementClickInfo!) -> Bool {
        // Fall through to the map listener during picking, so the pin moves instead.
        if viewModel?.suppressedFavoriteMarkerKind != nil { return false }
        guard let element = clickInfo?.getVectorElement(),
              let kindValue = element.getMetaData()?
                .get(BaseMapViewModel.favoriteKindMetaDataKey)?.getString() else {
            return false
        }
        guard viewModel?.canSelectDestinationFromMap == true else { return false }
        viewModel?.handleFavoriteMarkerClick(kindValue: kindValue)
        return true
    }
}

class RouteSelectionEventListener: YBVectorElementEventListener {
    weak var owner: BaseMapViewModel?

    override func onVectorElementClicked(_ clickInfo: YBVectorElementClickInfo!) -> Bool {
        guard let element = clickInfo?.getVectorElement(),
              let indexString = element.getMetaData()?.get("segment_index")?.getString(),
              let index = Int(indexString) else {
            return false
        }
        DispatchQueue.main.async { [weak owner] in
            owner?.selectRoute(at: index)
        }
        return true
    }
}


/// Per-layer click listener attached to each SDK bundle VectorLayer.
/// Mirrors Android's anonymous `VectorElementEventListener` inside
/// `setupRouteClickListener` (YolbilNavigationUsage.kt).
class SDKRouteLayerClickListener: YBVectorElementEventListener {
    weak var owner: BaseMapViewModel?
    var layerIndex: Int32 = 0

    override func onVectorElementClicked(_ clickInfo: YBVectorElementClickInfo!) -> Bool {
        guard let element = clickInfo?.getVectorElement() else { return false }

        let isLine = element is YBLine
        let isBalloonPopup = element is YBBalloonPopup
        let isCustomPopup = element is YBCustomPopup
        guard isLine || isBalloonPopup || isCustomPopup else { return false }

        // Read metadata only on the SDK callback thread; do not write with setMetaData.
        // The layer lock may be held during the callback.
        let idx: Int
        if let indexString = element.getMetaData()?.get("segment_index")?.getString(),
           let parsed = Int(indexString) {
            idx = parsed
        } else {
            idx = Int(layerIndex)
        }

        DispatchQueue.main.async { [weak owner] in
            owner?.selectRoute(at: idx)
        }
        return true
    }
}
