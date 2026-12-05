//
//  CarPlayMapViewModel.swift
//  Yolbil Navigasyon
//
//  ViewModel for CarPlay map and navigation management
//

import Foundation
import Combine
import CoreLocation
import YolbilMobileSDK
import CarPlay
import MapKit

/// ViewModel for managing CarPlay map state and navigation
class CarPlayMapViewModel: BaseMapViewModel {

    /// CarPlay arama ve POI ekranlarının harita alanını (WKT) okuyabilmesi için
    /// aktif araç ekranı view model'i (Android: MapVMProvider).
    private(set) static weak var active: CarPlayMapViewModel?

    override var blueDotPresentation: MapService.BlueDotPresentation { .carPlay }
    override var snapDistanceMeters: Double { Constants.Map.carPlaySnapDistanceMeters }
    override var enablesVehicleFreeRoamSnap: Bool { true }

    /// Android Auto sabit 50 m look-ahead kullanır; araç ekranı geniş ve alçak
    /// olduğu için telefonun dikey/yatay ayrımı burada geçerli değil.
    override func snapHeadingDistance(screenWidth: Int, screenHeight: Int) -> Double {
        Constants.Map.carPlayNavigationHeadingDistance
    }
    
    // MARK: - Published Properties (CarPlay-specific)
    
    @Published var currentCommand: NavigationCommand?

    private let laneGuidanceRenderer = CarPlayLaneGuidanceRenderer()
    private let laneSymbolRenderer = CarPlayLaneSymbolRenderer()
    /// Hız koridoru/radar satırı.
    private let enforcementRenderer = CarPlayEnforcementRenderer()
    /// Son gönderilen satır (aşama değişince hemen, değer değişince `refreshInterval`'da bir).
    private var submittedEnforcementLine: CarPlayEnforcementLine?
    private var lastEnforcementRebuild = Date.distantPast
    private let signGuidanceRenderer = CarPlaySignGuidanceRenderer()

    /// Oturuma kaydedilen şerit rehberi.
    private var registeredLaneGuidance: AnyObject?

    /// Ayar değişince mevcut manevrayı yenilemek için son komut tutulur.
    private var lastGuidanceCommand: YBNavigationCommand?
    private var submittedGuidancePresentation: CarPlayGuidancePresentation?
    private var submittedGuidanceManeuver: CPManeuver?
    private var submittedManeuverEstimate: (maneuver: CPManeuver, distance: Measurement<UnitLength>, time: TimeInterval)?
    @Published var isNavigating: Bool = false

    /// Android Auto `keepManualZoomOutAA`: kullanıcı navigasyon sırasında elle
    /// uzaklaştırdığında otomatik zoom devreye girmesin.
    private var keepManualZoomOut = false
    
    // MARK: - CarPlay Properties
    
    weak var mapTemplate: CPMapTemplate?
    private(set) var navigationSession: CPNavigationSession?
    private var isCleaningUpSession: Bool = false // Prevent concurrent session operations
    private let sessionLock = NSLock() // Thread-safe session access
    private var isRestartingNavigation: Bool = false // Flag to prevent SharedState update during navigation restart
    
    // Track initial route info for estimates
    private var pendingDestination: CLLocationCoordinate2D?
    private var lastReceivedTotalDistance: Double = 0
    private var lastReceivedRemainingTime: TimeInterval = 0
    
    // Combine cancellables for SharedNavigationState observation
    private var sharedStateCancellables = Set<AnyCancellable>()

    /// Set by the scene delegate, which owns the CarPlay templates.
    var onFavoriteMarkerTapped: ((SearchResult) -> Void)?
    
    // MARK: - Initialization
    
    // MARK: - Traffic Layer State
    /// Canlı trafik katmanı; varsayılan açık, telefon ve CarPlay aynı ayarı paylaşır (Android setLiveTraffic).
    @Published var isTrafficLayerEnabled: Bool = SettingsManager.shared.liveTrafficEnabled
    
    override init() {
        Logger.log("CarPlayMapViewModel initialized", level: .info)
        super.init()
        setupNavigationServiceCallbacks()
        setupRouteSelectionHandling()
        setupPhoneSync()
        setupThemeObserver()
        setupSharedStateObserver()
        setupSimulationObserver()
        // Note: applyInitialTheme() is called in setupMapView() after mapView is created
    }
    
    // MARK: - Rota Simülasyonu
    //
    // Android Auto'daki AANavigationUsage.simulateRoute karşılığı: gerçek GPS yerine
    // rota üzerinde ilerleyen mock konumlar gönderilir. LocationManager mock örneklerini
    // telefon ve CarPlay'in bağımsız SDK kaynaklarına aynı anda yayınlar.

    @Published private(set) var isSimulationRunning: Bool = false

    override var blueDotLocationSource: GPSLocationSource? {
        locationManager.carPlayGPSLocationSource
    }

    private var simulationRoutePoints: [YBMapPos] = []
    private var simulationTask: Task<Void, Never>?
    private var simulationToggleObserver: NSObjectProtocol?
    private var simulationSpeedKmh: Double = 0

    /// Aktif rota üzerinde simülasyonu başlatır.
    /// - Parameters:
    ///   - speedKmh: Simüle edilen araç hızı.
    func startRouteSimulation(speedKmh: Double = 120.0) {
        guard !isSimulationRunning else {
            print("CarPlayMapViewModel: Simülasyon zaten çalışıyor")
            return
        }
        guard !simulationRoutePoints.isEmpty else {
            print("CarPlayMapViewModel: Simülasyon başlatılamadı - rota noktası yok")
            return
        }

        // Rota noktalarını koru; bekleme süresini hedef hıza göre hesapla.
        let speedMps = max(1.0, speedKmh) * 1000.0 / 3600.0
        let points = simulationRoutePoints

        simulationSpeedKmh = speedKmh
        isSimulationRunning = true
        broadcastSimulationState()

        // Gerçek konum akışını tamamen sustur. setSimulationMode tek başına yetmiyor:
        // o yalnızca uygulama katmanındaki CoreLocation callback'ini filtreliyor,
        // SDK'nın kendi GPSLocationSource'u calismaya devam edip navigasyonu ve blue
        // dot'u gercek konumla beslemeye devam ediyordu. Sonuc: blue dot mock konumla
        // ilerliyor, sonra gercek konuma (baslangic noktasi) geri sicriyordu.
        // Android'de karsiligi: gpsLocationSourceAA?.stopLocationUpdates()
        locationManager.setSimulationMode(true)
        locationManager.setUsesMockGPSSource(true)
        locationManager.setCoreLocationActive(false)

        simulationTask?.cancel()
        simulationTask = Task { [weak self] in
            for (index, point) in points.enumerated() {
                if Task.isCancelled { break }
                let tickStartedAt = Date()
                await MainActor.run { [weak self] in
                    guard let self = self else { return }
                    let heading = self.simulationBearing(at: index, points: points)
                    let simulatedLocation = CLLocation(
                        coordinate: CLLocationCoordinate2D(
                            latitude: point.getY(),
                            longitude: point.getX()
                        ),
                        altitude: 0,
                        horizontalAccuracy: 5,
                        verticalAccuracy: 5,
                        course: heading,
                        speed: speedMps,
                        timestamp: Date()
                    )
                    self.locationManager.setCurrentLocationSilently(simulatedLocation)
                    self.feedSimulatedLocationToLocationPipeline(simulatedLocation)
                    self.applySimulationCameraRotation(at: index, points: points)
                }
                if index + 1 < points.count {
                    let next = points[index + 1]
                    let distance = self?.haversineMeters(
                        lat1: point.getY(), lon1: point.getX(),
                        lat2: next.getY(), lon2: next.getX()
                    ) ?? 0
                    let remainingSeconds = max(0.001, distance / speedMps - Date().timeIntervalSince(tickStartedAt))
                    do {
                        try await Task.sleep(nanoseconds: UInt64(remainingSeconds * 1_000_000_000))
                    } catch {
                        break
                    }
                }
            }
            await MainActor.run { [weak self] in
                self?.finishRouteSimulation()
            }
        }

        print("CarPlayMapViewModel: Simülasyon başladı - \(points.count) nokta, \(speedKmh) km/s")
    }

    /// Kamerayı hareket yönüne döndürür.
    ///
    /// Simülasyonda cihazın pusulası dönmediği için harita gerçek yönde kalıyor ve
    /// araç yandan izleniyormuş gibi görünüyordu. Yönü ardışık rota noktalarından
    /// hesaplıyoruz; snap proxy bir yön üretebiliyorsa onu tercih ediyoruz - o,
    /// rotaya oturtulmuş ve daha kararlı bir değer veriyor.
    /// Android'de karşılığı snapLocationSourceProxyAA.setmoveToHeadingDistance ile
    /// kurulan aynı mekanizma.
    private func applySimulationCameraRotation(at index: Int, points: [YBMapPos]) {
        let heading: Double
        if let snappedHeading = getSnappedHeading() {
            heading = snappedHeading
        } else {
            heading = simulationBearing(at: index, points: points)
        }
        updateMapRotation(heading: normalizedHeading(heading))
    }

    /// Simülasyon durumunu telefona bildirir; geliştirici modu paneli buton
    /// etiketini buna göre gösteriyor.
    private func broadcastSimulationState() {
        NotificationCenter.default.post(
            name: NSNotification.Name("CarPlaySimulationStateChanged"),
            object: nil,
            userInfo: ["isRunning": isSimulationRunning]
        )
    }

    /// Telefondaki geliştirici modu butonundan gelen aç/kapa isteğini dinler.
    /// Tetik telefonda: sürüş sırasında CarPlay ekranında ayar sunmak istemiyoruz.
    private func setupSimulationObserver() {
        simulationToggleObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("CarPlayToggleSimulation"),
            object: nil,
            queue: .main
        ) { [weak self] _ in
            guard let self = self else { return }
            if self.isSimulationRunning {
                self.stopRouteSimulation()
            } else {
                self.startRouteSimulation()
            }
        }
    }

    func stopRouteSimulation() {
        guard isSimulationRunning else { return }
        simulationTask?.cancel()
        simulationTask = nil
        finishRouteSimulation()
    }

    private func finishRouteSimulation() {
        guard isSimulationRunning else { return }
        isSimulationRunning = false
        broadcastSimulationState()
        simulationTask = nil

        // Gercek konum akisini geri ac (Android: gpsLocationSourceAA?.startLocationUpdates())
        locationManager.setSimulationMode(false)
        locationManager.setUsesMockGPSSource(false)
        locationManager.setCoreLocationActive(true)
        locationManager.startTracking()
        // Simülasyon mock konumları da aynı GPSLocationSource'tan geldiği için
        // BlueDot/proxy yeniden kurulmaz; aktif navigasyon aynı proxy ile sürer.

        print("CarPlayMapViewModel: Simülasyon durdu")
    }

    // MARK: - Speed Display Timer

    private var speedTimer: Timer?
    private let speedUpdateInterval: TimeInterval = 0.1
    private var currentSpeedKmh: Int = 0
    private var currentSpeedLimitKmh: Int = 0

    private func startSpeedTimer() {
        guard speedTimer == nil else { return }
        speedTimer = Timer.scheduledTimer(withTimeInterval: speedUpdateInterval, repeats: true) { [weak self] _ in
            self?.updateSpeedData()
        }
        RunLoop.main.add(speedTimer!, forMode: .common)
    }

    private func stopSpeedTimer() {
        speedTimer?.invalidate()
        speedTimer = nil
        currentSpeedKmh = 0
        currentSpeedLimitKmh = 0
    }

    private func updateSpeedData() {
        guard navigationState == .navigating else { return }

        if isSimulationRunning {
            currentSpeedKmh = Int(simulationSpeedKmh.rounded())
        } else if let blueDotDS = blueDotDataSource {
            let speedMs = blueDotDS.getCurrentSpeed()
            if !speedMs.isNaN && speedMs >= 0 {
                currentSpeedKmh = Int((speedMs * 3.6).rounded())
            }
        }

        if let nav = navigationService.getNavigation(),
           let state = nav.getState() {
            currentSpeedLimitKmh = max(0, Int(state.getCurrentSpeedLimit()))
        }

        SharedNavigationState.shared.updateSpeed(
            currentSpeed: currentSpeedKmh,
            speedLimit: currentSpeedLimitKmh
        )
    }

    /// YBMapPosVector -> WGS84 nokta dizisi
    private static func wgs84Points(from vector: YBMapPosVector?) -> [YBMapPos] {
        guard let vector else { return [] }
        var points: [YBMapPos] = []
        for index in 0..<Int(vector.size()) {
            if let point = vector.get(Int32(index)) {
                points.append(point)
            }
        }
        return points
    }

    /// Rota noktalarını verilen aralıkla yeniden örnekler.
    /// Telefon ve CarPlay simülasyonlarının ortak yardımcısı.
    private struct LL {
        let lon: Double
        let lat: Double
    }

    private func haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double) -> Double {
        let radius = 6_371_000.0
        let dLat = (lat2 - lat1) * .pi / 180
        let dLon = (lon2 - lon1) * .pi / 180
        let lat1Rad = lat1 * .pi / 180
        let lat2Rad = lat2 * .pi / 180
        let s1 = sin(dLat / 2)
        let s2 = sin(dLon / 2)
        let value = s1 * s1 + cos(lat1Rad) * cos(lat2Rad) * s2 * s2
        let c = 2 * atan2(sqrt(value), sqrt(max(0, 1 - value)))
        return radius * c
    }
    private func gcInterpolate(
        lon1: Double,
        lat1: Double,
        lon2: Double,
        lat2: Double,
        fraction: Double
    ) -> LL {
        let phi1 = lat1 * .pi / 180
        let lambda1 = lon1 * .pi / 180
        let phi2 = lat2 * .pi / 180
        let lambda2 = lon2 * .pi / 180

        let delta = 2 * asin(
            sqrt(
                pow(sin((phi2 - phi1) / 2), 2) +
                cos(phi1) * cos(phi2) * pow(sin((lambda2 - lambda1) / 2), 2)
            )
        )

        if delta == 0 {
            return LL(lon: lon1, lat: lat1)
        }

        let a = sin((1 - fraction) * delta) / sin(delta)
        let b = sin(fraction * delta) / sin(delta)
        let x = a * cos(phi1) * cos(lambda1) + b * cos(phi2) * cos(lambda2)
        let y = a * cos(phi1) * sin(lambda1) + b * cos(phi2) * sin(lambda2)
        let z = a * sin(phi1) + b * sin(phi2)
        let phi = atan2(z, sqrt(x * x + y * y))
        let lambda = atan2(y, x)
        return LL(lon: lambda * 180 / .pi, lat: phi * 180 / .pi)
    }

    private func bearing(from start: YBMapPos, to end: YBMapPos) -> Double {
        let lat1 = start.getY() * .pi / 180
        let lat2 = end.getY() * .pi / 180
        let dLon = (end.getX() - start.getX()) * .pi / 180

        let y = sin(dLon) * cos(lat2)
        let x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        let rawBearing = atan2(y, x) * 180 / .pi
        return normalizedHeading(rawBearing)
    }

    /// Ardışık rota noktalarından hareket yönünü hesaplar.
    /// Telefon ve CarPlay simülasyonlarının ortak yardımcısı.
    private func simulationBearing(at index: Int, points: [YBMapPos]) -> Double {
        guard points.count >= 2 else { return 0 }

        if index + 1 < points.count {
            return bearing(from: points[index], to: points[index + 1])
        }

        if index > 0 {
            return bearing(from: points[index - 1], to: points[index])
        }

        return 0
    }

    private func resampleRouteWgs84(_ points: [YBMapPos], spacingMeters: Double) -> [YBMapPos] {
        guard points.count >= 2, spacingMeters > 0 else { return points }

        var output: [YBMapPos] = [points[0]]
        var previous = points[0]
        var accumulated = 0.0
        var target = spacingMeters

        for i in 0..<(points.count - 1) {
            var segmentStart = previous
            let segmentEnd = points[i + 1]
            var segmentLength = haversineMeters(
                lat1: segmentStart.getY(),
                lon1: segmentStart.getX(),
                lat2: segmentEnd.getY(),
                lon2: segmentEnd.getX()
            )

            while accumulated + segmentLength >= target, segmentLength > 0 {
                let remaining = target - accumulated
                let fraction = max(0, min(1, remaining / segmentLength))
                let ll = gcInterpolate(
                    lon1: segmentStart.getX(),
                    lat1: segmentStart.getY(),
                    lon2: segmentEnd.getX(),
                    lat2: segmentEnd.getY(),
                    fraction: fraction
                )
                guard let nextPoint = YBMapPos(x: ll.lon, y: ll.lat) else {
                    break
                }
                output.append(nextPoint)
                segmentStart = nextPoint
                segmentLength = haversineMeters(
                    lat1: segmentStart.getY(),
                    lon1: segmentStart.getX(),
                    lat2: segmentEnd.getY(),
                    lon2: segmentEnd.getX()
                )
                accumulated = target
                target += spacingMeters
            }

            accumulated += segmentLength
            previous = segmentEnd
        }

        if let last = points.last {
            if let currentLast = output.last {
                let isSamePoint =
                    abs(currentLast.getY() - last.getY()) < 1e-9 &&
                    abs(currentLast.getX() - last.getX()) < 1e-9
                if !isSamePoint {
                    output.append(last)
                }
            } else {
                output.append(last)
            }
        }

        return output
    }

    // MARK: - Map Setup
    
    /// - Parameter screen: CarPlay ünitesinin ekranı. DPI/ölçek buradan kurulur.
    func setupMapView(screen: UIScreen?) throws -> YolbilMapViewProtocol {
        print("CarPlayMapViewModel: setupMapView called")
        let mapView = try mapService.createCarPlayMapView(screen: screen)
        setMapView(mapView)
        Self.active = self
        
        // Order matters: the favorite layer has to stay below the marker layer.
        setupFavoriteMarkerLayer(on: mapView)
        setupFavoriteMarkerListener()

        // Setup marker layer
        setupMarkerLayer(on: mapView)

        refreshFavoriteMarkers()
        
        // Attach traffic layer if enabled
        if isTrafficLayerEnabled {
            attachTrafficLayer()
        }
        
        // Setup map interaction manager
        setupMapInteractionManager(for: mapView)
        
        // Apply initial theme based on settings
        let theme = SettingsManager.shared.carPlayTheme
        applyTheme(theme)
        
        // Start location tracking with heading support
        // Android Auto parity: in the vehicle context the proxy/GPS movement bearing
        // owns marker direction; device compass must not rotate the vehicle sideways.
        locationManager.carPlayGPSLocationSource?.setPedestrianCompassHeadingEnabled(false)
        locationManager.setCarPlaySDKGPSActive(true)
        locationManager.setLocationUpdateHandler(key: "carplay") { [weak self] location in
            self?.handleLocationUpdate(location)
        }
        
        startLocationTracking()
        
        // Force initial update if location is available
        // This ensures the map focuses immediately even if no new location update comes from CoreLocation
        if let currentLocation = locationManager.currentLocation {
            // Use async to ensure map view is attached and ready
            DispatchQueue.main.async { [weak self] in
                self?.handleLocationUpdate(currentLocation)
                 // Also ensure blue dot is set initially
                self?.setupBlueDot(on: mapView, initialLocation: currentLocation)
            }
        } else {
             print("CarPlayMapViewModel: No initial location, waiting for updates")
             // Set default blue dot location just in case
             let defaultLoc = CLLocation(latitude: Constants.Location.defaultLatitude, longitude: Constants.Location.defaultLongitude)
             setupBlueDot(on: mapView, initialLocation: defaultLoc)
             mapService.setMapFocus(mapView, to: defaultLoc)
        }
        
        return mapView
    }
    
    private func handleLocationUpdate(_ location: CLLocation) {
        guard let mapView = mapView else { return }
        
        let isNavigatingNow = self.isNavigating
        
        // --- NAVIGATION MODE ---
        if isNavigatingNow {
            // Proxy GPS kaynağını kendisi dinliyor; konumu burada ayrıca beslemek
            // her örneği iki kez işletip blue dot'u titretiyordu.
            if self.isDeviceOrientationFocused {
                if let snappedMapLocation = self.getSnappedLocation() {
                    
                    // Update rotation from snapped direction
                    let snappedDirection = snappedMapLocation.getDirection()
                    let targetRotation = self.normalizedHeading(snappedDirection)
                    self.updateMapRotation(heading: targetRotation, duration: 0.6)
                    
                  
                    if self.isFollowingUser && !self.mapInteractionManager.isPanning {
                        let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
                        let screenWidth = Int(mapView.bounds.width * scale)
                        let screenHeight = Int(mapView.bounds.height * scale)
                        if screenWidth > 0, screenHeight > 0 {
                            self.setSnapProxyHeadingDistance(screenWidth: screenWidth, screenHeight: screenHeight)
                        }
                        
                        // Android Auto: her konum güncellemesinde applyNavigationCamera.
                        self.applyNavigationCamera()
                    }
                } else {
                    if location.course >= 0 {
                        self.updateMapRotation(heading: self.normalizedHeading(location.course), duration: 0.6)
                    }
                }
            }
            return
        }

        // --- NON-NAVIGATION MODE (Free-drive) ---
        
        // Free-drive BlueDot direction is owned by the native snap proxy. Rotate
        // the camera only while moving and use the same stable direction as the marker.
        if location.speed >= 1.0,
           self.isDeviceOrientationFocused,
           let stableHeading = self.getSnappedHeading(),
           stableHeading.isFinite {
            self.updateMapRotation(heading: self.normalizedHeading(stableHeading), duration: 1.0)
        }
        
        // Focus is updated by the SDK's blue-dot follow mode.
    }

    /// Android Auto'nun 24 Eylül mesafe tablosu, varsayılan "far" profili.
    /// Android Auto `AANavigationUsage.applyNavigationCamera` ile aynı hesap:
    /// manevraya kalan mesafe 100 m → 2000 m arasında ilerledikçe zoom kademesiz
    /// biçimde tabandan 0.5 düşer, üzerine kullanıcının seçtiği yakınlık
    /// profilinin ofseti eklenir. Eğim mesafeden bağımsızdır.
    ///
    /// Taban zoom ve eğim `Constants.Map` içindedir; CarPlay'de yol ileriyi
    /// daha geniş göstermek için taban Android Auto'dan uzaktır.
    private func carPlayNavigationCameraProfile(distanceMeters: Double?) -> (zoom: Float, tilt: Float) {
        let distance = distanceMeters.flatMap { $0.isFinite && $0 >= 0 ? $0 : nil }
            ?? Constants.Map.carPlayNavigationFallbackCommandDistance
        let near = Constants.Map.carPlayNavigationZoomNearDistance
        let far = Constants.Map.carPlayNavigationZoomFarDistance
        let progress = Float(min(max((distance - near) / (far - near), 0), 1))
        let zoom = Constants.Map.carPlayNavigationBaseZoom
            - Constants.Map.carPlayNavigationZoomSpan * progress
            + SettingsManager.shared.zoomProfile.zoomOffset
        return (zoom, Constants.Map.carPlayNavigationTilt)
    }

    /// Android Auto'daki `applyNavigationCamera` karşılığı: rota başlangıcı,
    /// konum güncellemeleri ve yeniden ortalama aynı kamerayı uygular.
    /// Kullanıcı navigasyon sırasında elle uzaklaştırdıysa (keepManualZoomOut)
    /// zoom'a dokunulmaz, yalnızca eğim korunur.
    func applyNavigationCamera(animated: Bool = true) {
        guard let mapView else { return }
        applyCarPlayFollowViewport()
        let duration = animated ? Constants.Map.carPlayNavigationCameraDuration : 0
        let profile = carPlayNavigationCameraProfile(distanceMeters: currentCommandDistanceMeters)
        if !keepManualZoomOut {
            mapView.setZoom(profile.zoom, durationSeconds: duration)
        }
        mapView.setTilt(profile.tilt, durationSeconds: duration)
    }

    /// Android Auto: navigasyon sırasında elle uzaklaştırma otomatik zoom'u dondurur.
    func keepManualZoomOutEnabled() {
        keepManualZoomOut = true
    }

    /// Android Auto: `recenter` otomatik zoom'u geri açar.
    func restoreAutomaticNavigationZoom() {
        keepManualZoomOut = false
    }

    override func zoomIn() {
        zoomCarPlayMap(by: Constants.Map.zoomStep)
    }

    override func zoomOut() {
        zoomCarPlayMap(by: -Constants.Map.zoomStep)
    }

    private func zoomCarPlayMap(by delta: Float) {
        guard let mapView else { return }
        let duration = Constants.Map.animationDuration

        // Android Auto (AAYolbilBridge.zoom): navigasyon sırasında takip modunda
        // elle uzaklaştırıldıysa otomatik zoom'u dondur.
        if delta < 0, isNavigating, mapView.isFollowBlueDot() {
            keepManualZoomOut = true
        }

        if mapView.isFollowBlueDot() {
            let target = getSnappedLocation()?.getCoordinate()
                ?? locationManager.currentLocation.flatMap {
                    YBMapPos(x: $0.coordinate.longitude, y: $0.coordinate.latitude)
                }
            if let target, target.getX().isFinite, target.getY().isFinite {
                mapView.zoom(delta, targetPos: target, durationSeconds: duration)
                return
            }
        }

        mapView.zoom(delta, durationSeconds: duration)
    }

    // MARK: - Follow Viewport (Android Auto: setHomeFollowViewportEnabled)

    /// CarPlay'in harita üzerine çizdiği paneller (kenar çubuğu, manevra kartı,
    /// rota önizleme listesi) kök görünümün safe area'sını daraltır.
    private var followViewportSafeAreaInsets: UIEdgeInsets = .zero

    /// Android Auto'daki stable area → setLocationFollowViewportInsets karşılığı:
    /// takip kamerası BlueDot'u panellerin dışında kalan harita alanına yerleştirir.
    /// Araç ekranının ölçeği ancak pencere bağlandıktan sonra kesinleşebiliyor.
    /// Harita yoğunluğunu o anki ölçekle tazeler (BlueDot ve etiket boyutları buna bağlı).
    func refreshMapDPI(screenScale: CGFloat?) {
        guard let mapView else { return }
        let scale = screenScale
            ?? mapView.window?.screen.scale
            ?? (mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale)
        mapService.applyDPI(to: mapView, screenScale: scale)
    }

    func updateFollowViewportSafeArea(_ insets: UIEdgeInsets) {
        guard insets != followViewportSafeAreaInsets else { return }
        followViewportSafeAreaInsets = insets
        applyCarPlayFollowViewport()
    }

    override var usesLandscapeNavigationAnchor: Bool { false }

    override func resetNavigationFocusOffsetIfNeeded(on mapView: YolbilMapViewProtocol) {
        super.resetNavigationFocusOffsetIfNeeded(on: mapView)
        applyCarPlayFollowViewport()
    }

    private func applyCarPlayFollowViewport() {
        guard let mapView else { return }
        let options = mapView.getOptions()

        // CarPlay manevra panelinin dışında kalan güvenli harita alanını kullan.
        // Navigasyonda da bu alan korunmalı; tüm ekranı ortalamak panelin altına taşır.
        // Güvenli alan bilinmiyorsa konum işaretini aşağıda tut.
        let insets = followViewportSafeAreaInsets
        guard insets != .zero else {
            options?.setLocationFollowViewportInsets(0, top: 0, right: 0, bottom: 0)
            options?.setLocationFollowAnchorRatio(
                YBScreenPos(x: 0.5, y: Constants.Map.carPlayIdleFollowAnchorRatioY)
            )
            return
        }

        let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
        options?.setLocationFollowViewportInsets(
            Float(insets.left * scale),
            top: Float(insets.top * scale),
            right: Float(insets.right * scale),
            bottom: Float(insets.bottom * scale)
        )
        options?.setLocationFollowAnchorRatio(
            YBScreenPos(x: 0.5, y: Constants.Map.carPlayFollowAnchorRatioY)
        )
    }
    
    // MARK: - Navigation
    
    /// Android Auto (6c8fd12f): yaya rotası telefonda kalır; araç ekranında
    /// yalnızca araç navigasyonu desteklenir.
    static let pedestrianNotSupportedNotification = Notification.Name("CarPlayPedestrianNotSupported")
    static let pedestrianReturnToPreviewNotification = Notification.Name("CarPlayPedestrianReturnToPreview")

    var isPedestrianRouteSelected: Bool {
        getRouteTypeFromSettings() == .pedestrian
    }

    private func notifyPedestrianNotSupported(destination: CLLocationCoordinate2D) {
        Logger.log(
            "Yaya navigasyonu CarPlay'de başlatılmaz; telefonda devam eder.",
            level: .info
        )
        NotificationCenter.default.post(
            name: Self.pedestrianNotSupportedNotification,
            object: nil,
            userInfo: ["coordinate": destination]
        )
    }

    func startNavigation(to destination: CLLocationCoordinate2D) {
        guard !isPedestrianRouteSelected else {
            notifyPedestrianNotSupported(destination: destination)
            return
        }

        guard mapView != nil else {
            print("CarPlayMapViewModel: Cannot start navigation - mapView is nil")
            return
        }
        
        guard locationManager.currentLocation != nil else {
            print("CarPlayMapViewModel: Cannot start navigation - current location is nil")
            return
        }
        
        guard locationManager.carPlayGPSLocationSource != nil else {
            print("CarPlayMapViewModel: Cannot start navigation - GPS location source is nil")
            return
        }
        
        // Stop any existing navigation first
        if isNavigating || navigationSession != nil {
            isRestartingNavigation = true
            stopNavigation(syncToPhone: false, updateSharedState: false) { [weak self] in
                guard let self = self else { return }
                self.isRestartingNavigation = false
                
                // Double-check state
                if self.navigationSession == nil && !self.isNavigating {
                    self.startNavigationInternal(to: destination)
                } else {
                    // Force cleanup one last time if needed
                    self.clearCarPlayNavigationSession()
                    self.startNavigationInternal(to: destination)
                }
            }
            return
        }
        
        startNavigationInternal(to: destination)
    }
    
    /// Internal method to start navigation (called after ensuring no active session)
    private func startNavigationInternal(to destination: CLLocationCoordinate2D) {
        // Ensure all map operations happen on main thread
        DispatchQueue.main.async { [weak self] in
            guard let self = self,
                  let mapView = self.mapView,
                  let currentLocation = self.locationManager.currentLocation,
                  let gpsLocationSource = self.locationManager.carPlayGPSLocationSource else {
                print("CarPlayMapViewModel: Cannot start navigation - missing requirements")
                return
            }
            
            // Final check - ensure session is nil
            if self.navigationSession != nil {
                print("CarPlayMapViewModel: Warning - navigation session is not nil, forcing cleanup")
                self.clearCarPlayNavigationSession()
            }
            
            // clearRouteLayer() resets the selection, so capture it first
            let preferredRouteIndex = self.selectedRouteIndex

            // Clear route preview AND previous artifacts before starting
            self.clearRouteLayer()

            // Focus on current location immediately
            self.focusOnStartLocation()
            
            // Wait one runloop to ensure drawing state is clean, then start
            // This replaces the arbitrary 0.1s delay with a cleaner async dispatch
            DispatchQueue.main.async { [weak self] in
                guard let self = self else { return }
                
                // Get route type from settings
                let settings = SettingsManager.shared
                let routeType: RouteType
                switch settings.routeType {
                case "car":
                    routeType = .car
                case "truck":
                    routeType = .truck
                case "pedestrian":
                    routeType = .pedestrian
                default:
                    routeType = .car
                }
                
                // Start from the previewed bundle so the selected alternative is used
                // (Android Auto: beginNavigation(selectedResultAA))
                if let preparedRoute = self.routingService.takePreparedNavigationRoute(
                    from: currentLocation.coordinate,
                    to: destination,
                    routeType: routeType,
                    waypoints: []
                ) {
                    self.navigationService.startNavigation(
                        mapView: mapView,
                        preparedRoute: preparedRoute,
                        currentCoordinate: currentLocation.coordinate,
                        preferredRouteIndex: preferredRouteIndex,
                        rebuildRoute: { [weak self] route, mapView in
                            self?.routingService.rebuildPreparedRouteForNavigation(route, mapView: mapView)
                        }
                    )
                } else {
                    Logger.log(
                        "Preview oturumu bulunamadı; rota yeniden hesaplanacak.",
                        level: .warning
                    )
                    self.navigationService.startNavigation(
                        mapView: mapView,
                        from: currentLocation.coordinate,
                        to: destination,
                        routeType: routeType,
                        locationSource: gpsLocationSource
                    )
                }
            }
        }
    }
    
    /// Calculates and draws route preview when address is selected (before navigation starts)
    func selectAddressAndDrawRoute(_ destination: CLLocationCoordinate2D) {
        // First, clear any previous route
        clearRouteLayer()

        // Calculate and draw route preview with route type from settings
        calculateAndDrawRoute(to: destination, routeType: getRouteTypeFromSettings())
    }

    /// Gets route type from SettingsManager
    private func getRouteTypeFromSettings() -> RouteType {
        switch SettingsManager.shared.routeType {
        case "car": return .car
        case "truck": return .truck
        case "pedestrian": return .pedestrian
        default: return .car
        }
    }
    
    /// Stops navigation
    /// - Parameters:
    ///   - syncToPhone: Whether to send stop notification to phone
    ///   - updateSharedState: Deprecated - SharedState is now updated via onStateChanged callback with isRestartingNavigation flag
    ///   - completion: Completion handler called when stop navigation operations are finished
    func stopNavigation(syncToPhone: Bool = true, updateSharedState: Bool = true, completion: (() -> Void)? = nil) {
        // Serialize map operations to prevent concurrent GPU access
        mapOperationQueue.async { [weak self] in
            guard let self = self else { 
                DispatchQueue.main.async { completion?() }
                return 
            }
            
            // Ensure all map operations happen on main thread to prevent Metal command buffer errors
            DispatchQueue.main.async {
                // Bitişteki donmayı ölçebilmek için adım süreleri tutulur.
                let stopStartedAt = CFAbsoluteTimeGetCurrent()

                // First, clear CarPlay navigation session and maneuvers properly
                // This must be done before stopping the navigation service
                // to ensure CarPlay's internal state is cleaned up first
                self.clearCarPlayNavigationSession()
                let afterSessionClear = CFAbsoluteTimeGetCurrent()
                
                // Stop navigation service (this removes navigation layer from map)
                // This triggers onStateChanged(.idle) callback which handles SharedNavigationState update
                self.navigationService.stopNavigation()
                let afterServiceStop = CFAbsoluteTimeGetCurrent()
                
                // Perform cleanup immediately after stopping navigation service
                // We rely on the internal state of mapService rather than fixed delays
                
                // Android parity: yalnızca rota noktaları temizlenir; BlueDot
                // proxy'de kalır ve serbest sürüşte araç modunda devam eder.
                self.cleanupLocationSnapProxy()
                let afterProxyCleanup = CFAbsoluteTimeGetCurrent()
                
                // Tilt'i varsayılana (düz görünüm) döndür. Android Auto parity:
                // ana ekrana dönüldüğünde takip butonuna basılmış gibi BlueDot'u
                // görünür harita alanında takip etmeye devam et.
                if let mapView = self.mapView {
                    self.resetNavigationFocusOffsetIfNeeded(on: mapView)
                    mapView.setTilt(Constants.Map.defaultTilt, durationSeconds: Constants.Map.rotationDuration)

                    self.isFollowingUser = true
                    self.isDeviceOrientationFocused = true
                    self.mapInteractionManager.setUserFollowing(true)
                    mapView.setFollowBlueDot(
                        true,
                        zoom: Constants.Map.trackingZoom,
                        durationSeconds: Constants.Map.followBlueDotDuration
                    )
                }
                
                // Clear destination marker
                self.clearDestinationMarker()
                
                // Clear route preview layer (if exists)
                self.clearRouteLayer()
                
                // Update navigation state
                self.navigationState = .idle
                self.isNavigating = false
                self.currentCommand = nil
                
                // Note: SharedNavigationState is updated in onStateChanged(.idle) callback
                // This prevents duplicate calls and uses isRestartingNavigation flag
                
                // Clear stored route info
                self.pendingDestination = nil
                self.lastReceivedTotalDistance = 0
                self.lastReceivedRemainingTime = 0
                
                // Sync stop to phone if requested
                if syncToPhone {
                    self.syncNavigationStopToPhone()
                }

                let finishedAt = CFAbsoluteTimeGetCurrent()
                let totalMs = (finishedAt - stopStartedAt) * 1000
                if totalMs >= 50 {
                    Logger.log(
                        String(
                            format: "CarPlay stopNavigation %.0f ms (oturum %.0f ms, servis %.0f ms, proxy/altlık %.0f ms, kalan %.0f ms)",
                            totalMs,
                            (afterSessionClear - stopStartedAt) * 1000,
                            (afterServiceStop - afterSessionClear) * 1000,
                            (afterProxyCleanup - afterServiceStop) * 1000,
                            (finishedAt - afterProxyCleanup) * 1000
                        ),
                        level: .warning
                    )
                }

                completion?()
            }
        }
    }
    
    /// Syncs navigation stop to phone
    private func syncNavigationStopToPhone() {
        NotificationCenter.default.post(
            name: NSNotification.Name("CarPlayStopNavigation"),
            object: nil,
            userInfo: ["source": "carplay"]
        )
    }
    
    // MARK: - Route Drawing
    
    /// Calculates and draws a route preview from current location to destination
    func calculateAndDrawRoute(to destination: CLLocationCoordinate2D, routeType: RouteType = .car) {
        guard routeType != .pedestrian else {
            notifyPedestrianNotSupported(destination: destination)
            return
        }

        guard mapView != nil,
              let currentLocation = locationManager.currentLocation else {
            print("CarPlayMapViewModel: Cannot calculate route - missing mapView or location")
            return
        }
        
        // Remove previous route before calculating new one
        clearRouteLayer()

        // Calculate route (with alternatives) using RoutingService
        routingService.calculateRoutes(
            from: currentLocation.coordinate,
            to: destination,
            routeType: routeType,
            locationSource: locationManager.carPlayGPSLocationSource,
            mapView: mapView
        ) { [weak self] result in
            guard let self = self else { return }

            switch result {
            case .success(let routes):
                DispatchQueue.main.async {
                    guard !routes.isEmpty else { return }
                    self.drawRoutes(
                        routes,
                        selectedIndex: 0,
                        usesNativeRouteLayer: self.mapView != nil,
                        sdkBundleLayers: self.routingService.previewBundleLayers
                    )
                    // Add destination marker
                    self.addDestinationMarker(at: destination)
                    // Fit route on map with CarPlay-specific padding for trip preview
                    self.fitRoutesOnMapForCarPlay(routes)
                    NotificationCenter.default.post(
                        name: NSNotification.Name("CarPlayRoutePreviewReady"),
                        object: nil
                    )
                }
            case .failure(let error):
                CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: true)
                if !RoutingService.isSuppressedError(error) {
                    let nsError = error as NSError
                    let calcId = nsError.userInfo["calculation_id"] as? String ?? "?"
                    if nsError.domain == RoutingService.errorDomain {
                        CrashlyticsReporter.recordNonFatal(
                            "CarPlay route calculation failed [calcId:\(calcId)]: \(nsError.localizedDescription)",
                            errorCode: nsError.code,
                            endpointName: Constants.API.navigationGatewayBaseURL
                        )
                    } else {
                        CrashlyticsReporter.recordSDKException(
                            "CarPlay route calculation SDK exception [calcId:\(calcId)]: \(nsError.localizedDescription)",
                            errorCode: nsError.code,
                            originalDomain: nsError.domain,
                            endpointName: Constants.API.navigationGatewayBaseURL
                        )
                    }
                }
                Logger.log("CarPlayMapViewModel: Route calculation failed.", level: .warning)
            }
        }
    }

    /// Applies the route picked in the trip preview (Android Auto: selectRouteByIndexAA)
    func selectRouteOption(at index: Int) {
        guard !isNavigating else { return }
        guard index >= 0, index < routeResults.count else { return }
        selectRoute(at: index)
    }

    private func setupRouteSelectionHandling() {
        onRouteSelectionChanged = { [weak self] index, _ in
            guard let self else { return }
            self.routingService.selectPreparedRoute(at: index)
        }
    }
    
    /// Telefon (refreshRoutePreviewCamera) ve Android Auto (fitPointsInStableArea) modeli:
    /// çizilen tüm rotalar, rota kartının dışında kalan alana tek seferde sığdırılır.
    private func fitRoutesOnMapForCarPlay(_ routes: [RouteResult]) {
        guard !isNavigating,
              let mapView = mapView,
              let projection = mapView.getOptions()?.getBaseProjection() else { return }
        
        let geometry = routes.flatMap { $0.geometry }
        guard !geometry.isEmpty else { return }
        
        // Calculate bounds from route geometry
        var minX = Double.greatestFiniteMagnitude
        var minY = Double.greatestFiniteMagnitude
        var maxX = -Double.greatestFiniteMagnitude
        var maxY = -Double.greatestFiniteMagnitude
        
        for coordinate in geometry {
            let wgs84Pos = YBMapPos(x: coordinate.longitude, y: coordinate.latitude)
            if let mapPos = projection.fromWgs84(wgs84Pos) {
                minX = min(minX, Double(mapPos.getX()))
                minY = min(minY, Double(mapPos.getY()))
                maxX = max(maxX, Double(mapPos.getX()))
                maxY = max(maxY, Double(mapPos.getY()))
            }
        }
        
        guard minX.isFinite, minY.isFinite, maxX.isFinite, maxY.isFinite else { return }
        
        let bounds = YBMapBounds(min: YBMapPos(x: minX, y: minY), max: YBMapPos(x: maxX, y: maxY))
        
        var insets = followViewportSafeAreaInsets
        insets.left = mapView.bounds.width * 0.55
        let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
        let area = mapView.bounds.inset(by: insets).insetBy(dx: 24, dy: 24)
        guard !area.isEmpty else { return }
        
        let screenBounds = YBScreenBounds(
            min: YBScreenPos(x: Float(area.minX * scale), y: Float(area.minY * scale)),
            max: YBScreenPos(x: Float(area.maxX * scale), y: Float(area.maxY * scale))
        )
        
        // Takip açık kalırsa her konum güncellemesi kamerayı BlueDot'a geri çeker
        stopFollowingUser()
        mapView.move(
            toFit: bounds,
            screenBounds: screenBounds,
            integerZoom: false,
            resetRotation: true,
            resetTilt: true,
            durationSeconds: 0.5
        )
    }
    
    private func clearCarPlayNavigationSession() {
        // Use lock to prevent concurrent session operations
        sessionLock.lock()
        defer { sessionLock.unlock() }
        
        // Prevent re-entry during cleanup
        guard !isCleaningUpSession else {
            return
        }
        
        isCleaningUpSession = true
        pendingGuidanceTitle = nil
        registeredLaneGuidance = nil
        lastGuidanceCommand = nil
        submittedGuidancePresentation = nil
        submittedEnforcementLine = nil
        submittedGuidanceManeuver = nil
        submittedManeuverEstimate = nil
        
        // Clear all upcoming maneuvers and cancel session
        guard let session = navigationSession else {
            // Ensure session is nil even if it wasn't set
            navigationSession = nil
            isCleaningUpSession = false
            return
        }
        
        // First, get all existing maneuvers before clearing
        let existingManeuvers = session.upcomingManeuvers
        
        // Clear travel estimates for all existing maneuvers before clearing them
        // This ensures km/dk information is removed from CarPlay UI
        let emptyEstimates = CPTravelEstimates(
            distanceRemaining: Measurement(value: 0, unit: UnitLength.meters),
            timeRemaining: 0
        )
        
        // Update all existing maneuvers with empty estimates to clear km/dk display
        for maneuver in existingManeuvers {
            session.updateEstimates(emptyEstimates, for: maneuver)
        }
        
        // Then clear all maneuvers - this removes navigation instructions from CarPlay UI
        session.upcomingManeuvers = []
        
        // Explicitly cancel the trip so CarPlay dismisses the navigation HUD
        // Do this after clearing maneuvers to ensure clean state
        session.cancelTrip()
        
        // Set session to nil to fully release it
        // This is critical - CarPlay needs the session reference to be nil
        // before a new session can be started
        navigationSession = nil
        isCleaningUpSession = false
    }
    
    // MARK: - Map Controls (CarPlay-specific convenience methods)
    
    func centerToCurrentLocation() {
        // Android Auto (AAYolbilBridge.recenter): navigasyon sürerken yeniden
        // ortalama, elle yapılan uzaklaştırmayı iptal edip otomatik navigasyon
        // kamerasına döner; serbest sürüşte normal takip zoom'u kullanılır.
        guard isNavigating else {
            restoreAutomaticNavigationZoom()
            centerOnCurrentLocation()
            return
        }

        restoreAutomaticNavigationZoom()
        mapOperationQueue.async { [weak self] in
            guard let self, self.mapView != nil else { return }
            DispatchQueue.main.async {
                self.isFollowingUser = true
                self.isDeviceOrientationFocused = true
                self.mapInteractionManager.setUserFollowing(true)
                self.mapInteractionManager.exitPanMode()
                self.mapView?.setFollowBlueDot(true)
                self.applyNavigationCamera()
            }
        }
    }
    
    func focusOnStartLocation() {
        guard mapView != nil,
              locationManager.currentLocation != nil else {
            print("CarPlayMapViewModel: Cannot focus on start location - missing mapView or location")
            return
        }
        
        // Serialize map operations
        mapOperationQueue.async { [weak self] in
            guard let self = self else { return }
            
            DispatchQueue.main.async {
                self.isFollowingUser = true
                self.isDeviceOrientationFocused = true
                self.mapInteractionManager.setUserFollowing(true)
                self.mapInteractionManager.exitPanMode()
                self.mapView?.setFollowBlueDot(true, zoom: Constants.Map.trackingZoom, durationSeconds: Constants.Map.followBlueDotDuration)
            }
        }
    }
    
    func centerToLocation(_ coordinate: CLLocationCoordinate2D, zoom: Float) {
        focusOn(coordinate: coordinate, zoom: zoom)
    }
    
    // MARK: - CarPlay Navigation Session
    
    func startCarPlayNavigation(to destination: CLLocationCoordinate2D) {
        guard mapTemplate != nil,
              locationManager.currentLocation != nil else {
            print("CarPlayMapViewModel: Cannot start navigation - missing mapTemplate or location")
            return
        }
        
        // Final check: ensure no active session exists
        if navigationSession != nil {
            clearCarPlayNavigationSession()
            // Wait slightly to ensure CarPlay has fully released the session
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) { [weak self] in
                guard let self = self else { return }
                if self.navigationSession == nil {
                    self.startCarPlayNavigationInternal(to: destination)
                }
            }
            return
        }
        
        startCarPlayNavigationInternal(to: destination)
    }
    
    /// Internal method to start CarPlay navigation session (called after ensuring no active session)
    private func startCarPlayNavigationInternal(to destination: CLLocationCoordinate2D) {
        // Use lock to prevent concurrent session operations
        sessionLock.lock()
        defer { sessionLock.unlock() }
        
        guard let mapTemplate = mapTemplate,
              let currentLocation = locationManager.currentLocation else {
            print("CarPlayMapViewModel: Cannot start navigation - missing mapTemplate or location")
            return
        }
        
        // Final verification: ensure session is nil and not cleaning up
        guard navigationSession == nil, !isCleaningUpSession else {
            print("CarPlayMapViewModel: Error - navigation session is not nil or cleanup in progress, aborting")
            return
        }
        
        // Store destination for later use
        pendingDestination = destination
        
        // Create trip
        let startItem = MKMapItem(placemark: MKPlacemark(coordinate: currentLocation.coordinate))
        startItem.name = String(localized: "Mevcut Konum", bundle: LanguageChangeHelper.bundle)
        
        let destinationItem = MKMapItem(placemark: MKPlacemark(coordinate: destination))
        destinationItem.name = String(localized: "Hedef", bundle: LanguageChangeHelper.bundle)
        
        let trip = CPTrip(origin: startItem, destination: destinationItem, routeChoices: [])
        
        // Start new session
        // Note: startNavigationSession can throw NSInternalInconsistencyException
        // if a session is already active, so we ensure it's nil before calling
        // Since Swift can't catch Objective-C exceptions, we rely on thorough nil checks
        navigationSession = mapTemplate.startNavigationSession(for: trip)
        pendingGuidanceTitle = nil
        registeredLaneGuidance = nil
        submittedGuidancePresentation = nil
        submittedEnforcementLine = nil
        submittedGuidanceManeuver = nil
        submittedManeuverEstimate = nil
        
        if let session = navigationSession {
            // Add initial maneuver with proper estimates
            let startManeuver = CPManeuver()
            startManeuver.instructionVariants = [String(localized: "Navigasyon başladı", bundle: LanguageChangeHelper.bundle)]
            if CarPlaySignTestData.enabled {
                startManeuver.junctionImage = signGuidanceRenderer.image(for: nil)
                startManeuver.instructionVariants = []
            }
            if let symbolImage = UIImage(systemName: "location.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 30, weight: .medium)) {
                startManeuver.symbolImage = symbolImage
            }
            
            // Calculate initial distance estimate (straight line distance * 1.3 for route factor)
            let startLocation = CLLocation(latitude: currentLocation.coordinate.latitude, longitude: currentLocation.coordinate.longitude)
            let destLocation = CLLocation(latitude: destination.latitude, longitude: destination.longitude)
            let straightLineDistance = startLocation.distance(from: destLocation)
            let estimatedRouteDistance = straightLineDistance * 1.3  // Route is usually ~30% longer than straight line
            
            // Use previously received values if available, otherwise calculate estimate
            let initialDistance = lastReceivedTotalDistance > 0 ? lastReceivedTotalDistance : estimatedRouteDistance
            let calculatedTime = lastReceivedRemainingTime > 0 ? lastReceivedRemainingTime : (estimatedRouteDistance / 13.9) // ~50 km/h average speed
            // Ensure minimum 60 seconds (1 minute) to match phone formatting
            let initialTime = max(60, calculatedTime)
            
            // Set initial travel estimates with proper km/m formatting
            let initialEstimates = CPTravelEstimates(
                distanceRemaining: formatDistanceForCarPlay(meters: initialDistance),
                timeRemaining: initialTime
            )
            startManeuver.initialTravelEstimates = initialEstimates
            
            if #available(iOS 17.4, *) {
                session.add([startManeuver])
                startManeuver.maneuverType = .startRoute
                session.maneuverState = .initial
            }
            session.upcomingManeuvers = [startManeuver]
            
            // Update trip estimates
            mapTemplate.updateEstimates(initialEstimates, for: trip)
        }
    }
    
    /// CarPlay manevra mesafesi 10'ar metre yuvarlandigi icin bu esigin altindaki
    /// degerler banner'da "0 m" olarak gorunur; o yuzden hic yazilmaz.
    private static let minimumManeuverDistanceMeters = 10
    
    func updateNavigationCommand(_ command: YBNavigationCommand) {
        guard let navigationSession = navigationSession else { return }
        lastGuidanceCommand = command

        // Önce Gateway mesafesini, yoksa eski komut mesafesini kullan.
        let guidance = SharedNavigationState.shared.gatewayGuidance
        let gatewayDistance = guidance?.distanceToManeuver.flatMap { $0.isFinite && $0 >= 0 ? $0 : nil }

        // Yeni yönlendirme gelene kadar eski manevrayı gösterme.
        let activeCommand: String = {
            if let active = guidance?.maneuverCommand, !active.isEmpty { return active }
            return SharedNavigationState.shared.currentCommandIcon
        }()
        let rawDistance = Double(command.getDistanceToCommand())
        let currentDistance = gatewayDistance ?? (rawDistance.isFinite ? rawDistance : nil)
        let waitingForGuidance = Self.shouldWaitForGuidance(
            pending: SharedNavigationState.shared.navigationGuidancePending,
            hasGuidance: guidance != nil,
            rawDistance: currentDistance,
            legacyCommand: activeCommand
        )
        if waitingForGuidance {
            showPendingGuidanceSnapshot()
            return
        }
        pendingGuidanceTitle = nil

        let distanceMeters = Self.safeManeuverDistanceMeters(gatewayDistance ?? rawDistance) ?? 0
        self.currentCommandDistanceMeters = Double(distanceMeters)
        
        // Telefonla birebir aynı yönergeyi almak için SharedNavigationState'i kullanıyoruz.
        // Çünkü "command" objesi anlık lokasyon güncellemelerinde bulunduğu küçük segmentin
        // adını hesaplayabiliyor (örn: yol ayrımı gelene kadar sürekli "Devam et" üretiyor).
        // SharedNavigationState ise sadece gerçek ve kalıcı bir sonraki manevrayı tutuyor.
        // CarPlay dar panel için kısa metin seçenekleri de alır.
        let instructionVariants: [String] = {
            let direction: String
            let road: String
            if let guidance {
                direction = BaseMapViewModel.directionText(forDirection: guidance.maneuverCommand)
                road = guidance.nextRoadName
            } else {
                direction = SharedNavigationState.shared.currentCommandText.isEmpty
                    ? localizedDirection(from: command)
                    : SharedNavigationState.shared.currentCommandText
                road = SharedNavigationState.shared.currentRoadText
            }
            let trimmedDirection = direction.trimmingCharacters(in: .whitespacesAndNewlines)
            let trimmedRoad = road.trimmingCharacters(in: .whitespacesAndNewlines)
            let full = [trimmedDirection, trimmedRoad].filter { !$0.isEmpty }.joined(separator: " · ")
            var variants = [full, trimmedRoad, trimmedDirection]
                .filter { !$0.isEmpty }
            // Tekrarlanan seçenekleri çıkar.
            var seen = Set<String>()
            variants = variants.filter { seen.insert($0).inserted }
            return variants
        }()
        let newText = instructionVariants.first ?? ""

        let newIconName: String = {
            if let active = guidance?.maneuverCommand, !active.isEmpty {
                return BaseMapViewModel.iconAssetName(forDirection: active,
                                                      modifier: guidance?.modifier ?? "")
            }
            return SharedNavigationState.shared.currentCommandIcon.isEmpty
                ? navigationIconName(from: command)
                : SharedNavigationState.shared.currentCommandIcon
        }()

        // Host sonradan eklenen şeridi almaz; önce manevraya iliştir.
        let signImage = signGuidanceRenderer.image(for: guidance)
        let visibleInstructions = signImage == nil ? instructionVariants : []
        let laneSymbols = laneSymbolRenderer.imageSet(for: guidance)
        var laneGuidance: AnyObject?
        if #available(iOS 18.0, *) {
            laneGuidance = laneGuidanceRenderer.laneGuidance(for: guidance)
        }
        // Nesne kimliği veya mesafe yerine gerçekten gösterilen içeriği karşılaştır.
        let roadSignCardEnabled = SettingsManager.shared.roadSignCardEnabled
        let presentation = CarPlayGuidancePresentation(
            instructions: visibleInstructions, command: activeCommand, icon: newIconName,
            guidance: guidance, roadSignCardEnabled: roadSignCardEnabled)
        let previous = submittedGuidancePresentation
        let maneuver: CPManeuver
        // linkedLaneGuidance nil kabul etmez; şerit kalktığında temiz bir manevra gerekir.
        let removingLinkedLanes = previous?.laneArrows.isEmpty == false && presentation.laneArrows.isEmpty
        if let submitted = submittedGuidanceManeuver, !removingLinkedLanes {
            maneuver = submitted
        } else {
            maneuver = createManeuver(variants: instructionVariants, iconName: newIconName,
                                      distance: distanceMeters)
        }

        let isNewManeuver = maneuver !== submittedGuidanceManeuver
        // Koridor/radar satırı şerit oklarının yerini alır.
        let enforcementLine = CarPlayEnforcementLine.current(dark: mapService.isCarDarkMode)
        let enforcementPhaseChanged = (enforcementLine == nil) != (submittedEnforcementLine == nil)
            || (enforcementLine.map { !$0.samePhase(as: submittedEnforcementLine) } ?? false)
        let enforcementTextChanged = enforcementLine?.variants != submittedEnforcementLine?.variants
        let enforcementTextDue = enforcementTextChanged
            && Date().timeIntervalSince(lastEnforcementRebuild) >= (enforcementLine?.refreshInterval ?? 0)
        if presentation != previous || isNewManeuver || enforcementPhaseChanged || enforcementTextDue {
            // Aynı nesneyi koru: her SDK komutunda yeni kart/geçiş animasyonu üretme.
            if isNewManeuver || previous?.instructions != presentation.instructions || previous?.alertCode != presentation.alertCode {
                // Tabela açıkken yalnızca dönüş simgesi; tabela kapanınca metni geri yükle.
                maneuver.instructionVariants = visibleInstructions
                maneuver.attributedInstructionVariants = signImage == nil
                    ? TrafficSignImage.attributedInstructions(instructionVariants, alerts: guidance?.alerts ?? [],
                                                             enabled: roadSignCardEnabled)
                    : []
            }
            if isNewManeuver || previous?.icon != presentation.icon {
                maneuver.symbolImage = UIImage(named: newIconName)?.withRenderingMode(.alwaysTemplate)
            }
            // Tabela yalnızca görünür içeriği değişince, açılınca veya kapanınca güncellenir.
            if isNewManeuver || previous?.signs != presentation.signs {
                maneuver.junctionImage = signImage
            }
            attachGuidance(laneGuidance: laneGuidance, activeCommand: activeCommand, to: maneuver)
            if isNewManeuver, #available(iOS 17.4, *) {
                navigationSession.add([maneuver])
            }
            var extras: [CPManeuver] = []
            let existingExtra = navigationSession.upcomingManeuvers.dropFirst().first
            if let enforcementLine {
                // Değişmeyen satırı koru.
                if !enforcementPhaseChanged, !enforcementTextChanged,
                   let existing = existingExtra,
                   (existing.userInfo as? String) == CarPlayEnforcementRenderer.maneuverUserInfo {
                    extras.append(existing)
                } else {
                    let card = enforcementRenderer.maneuver(for: enforcementLine)
                    extras.append(card)
                    if #available(iOS 17.4, *) { navigationSession.add([card]) }
                    lastEnforcementRebuild = Date()
                }
            } else if let lane = Self.makeSymbolManeuver(symbols: laneSymbols, tag: Self.laneManeuverUserInfo) {
                // Değişmeyen şerit manevrasını da koru.
                if previous?.laneArrows == presentation.laneArrows,
                   let existing = existingExtra,
                   (existing.userInfo as? String) == Self.laneManeuverUserInfo {
                    extras.append(existing)
                } else {
                    extras.append(lane)
                    if #available(iOS 17.4, *) { navigationSession.add([lane]) }
                }
            }
            Logger.log("CarPlay kart güncellemesi: yeni=\(isNewManeuver) ikon=\(previous?.icon != presentation.icon) metin=\(previous?.instructions != presentation.instructions) tabela=\(previous?.signs != presentation.signs) şerit=\(previous?.laneArrows != presentation.laneArrows) uyarı=\(previous?.alertCode != presentation.alertCode) hızDenetimi=\(enforcementPhaseChanged || enforcementTextDue)", level: .info)
            navigationSession.upcomingManeuvers = [maneuver] + extras
            submittedGuidanceManeuver = maneuver
            submittedGuidancePresentation = presentation
            submittedEnforcementLine = enforcementLine
        }

        // Set initial estimates from SDK command (will be updated by SharedNavigationState observer for accuracy)
        // This ensures mesafe is shown immediately in the maneuver banner
        // Manevra noktasina varildiginda SDK 0 m gonderiyor. CarPlay banner'inda
        // anlik "0 m" gorunmemesi icin bu degeri yazmiyoruz; onceki mesafe kalir.
        if distanceMeters >= Self.minimumManeuverDistanceMeters {
            let calculatedTime = lastReceivedRemainingTime > 0 ? lastReceivedRemainingTime : TimeInterval(distanceMeters / 15)
            // Ensure minimum 60 seconds (1 minute) to match phone formatting
            let normalizedTime = max(60, calculatedTime)
            let initialEstimates = CPTravelEstimates(
                distanceRemaining: formatDistanceForCarPlay(meters: Double(distanceMeters)),
                timeRemaining: normalizedTime
            )
            let displayedDistance = initialEstimates.distanceRemaining
            let previousEstimate = submittedManeuverEstimate
            if previousEstimate?.maneuver !== maneuver || previousEstimate?.distance != displayedDistance || previousEstimate?.time != normalizedTime {
                navigationSession.updateEstimates(initialEstimates, for: maneuver)
                submittedManeuverEstimate = (maneuver, displayedDistance, normalizedTime)
            }
        }
        
        applySessionGuidance(guidance, laneGuidance: laneGuidance,
                             distanceMeters: distanceMeters)

        // Update published property (for internal use only)
        currentCommand = NavigationCommand(
            text: newText,
            distance: distanceMeters,
            iconName: newIconName
        )
    }

    /// Yeniden hesaplama sırasında eski komutla ilerlemeyi önler.
    static func shouldWaitForGuidance(pending: Bool, hasGuidance: Bool,
                                      rawDistance: Double?, legacyCommand: String) -> Bool {
        if pending && !hasGuidance { return true }
        guard let rawDistance, rawDistance.isFinite, rawDistance >= 0 else { return true }
        return !hasGuidance && legacyCommand.isEmpty
    }

    /// Aynı bekleme manevrasının tekrar gönderilmesini önler.
    private var pendingGuidanceTitle: String?

    /// Oturumu durdurmadan bekleme manevrası gösterir.
    private func showPendingGuidanceSnapshot() {
        guard let navigationSession else { return }
        let title = SharedNavigationState.shared.navigationGuidancePending
            ? "Rota yeniden hesaplanıyor" : "Yönlendirme hazırlanıyor"
        guard pendingGuidanceTitle != title else { return }
        let maneuver = CPManeuver()
        maneuver.instructionVariants = [title]
        if CarPlaySignTestData.enabled {
            maneuver.junctionImage = signGuidanceRenderer.image(for: nil)
            maneuver.instructionVariants = []
        }
        maneuver.symbolImage = UIImage(systemName: "arrow.triangle.2.circlepath")
        if #available(iOS 17.4, *) { navigationSession.add([maneuver]) }
        navigationSession.upcomingManeuvers = [maneuver]
        if #available(iOS 17.4, *) {
            navigationSession.currentLaneGuidance = nil
            navigationSession.currentRoadNameVariants = []
            navigationSession.maneuverState = .initial
        }
        currentCommand = nil
        submittedGuidancePresentation = nil
        submittedEnforcementLine = nil
        submittedGuidanceManeuver = nil
        submittedManeuverEstimate = nil
        pendingGuidanceTitle = title
    }

    /// Şerit manevrasını simge görünümü için işaretler.
    static let laneManeuverUserInfo = "gatewayLaneGuidance"

    /// Simge manevrasında metin boş kalır.
    private static func makeSymbolManeuver(symbols: CPImageSet?, tag: String) -> CPManeuver? {
        guard let symbols else { return nil }
        let maneuver = CPManeuver()
        maneuver.symbolSet = symbols
        maneuver.instructionVariants = []
        maneuver.userInfo = tag
        return maneuver
    }

    private func attachGuidance(laneGuidance: AnyObject?,
                                activeCommand: String,
                                to maneuver: CPManeuver) {
        // Manevra tipi, host görselini ve anonsunu belirler.
        if #available(iOS 17.4, *) {
            maneuver.maneuverType = carPlayManeuverType(forDirection: activeCommand)
        }
        if #available(iOS 18.0, *), let lane = laneGuidance as? CPLaneGuidance {
            maneuver.linkedLaneGuidance = lane
        }
    }

    /// Oturum verilerini her konum güncellemesinde yeniler.
    private func applySessionGuidance(_ guidance: GatewayGuidance?, laneGuidance: AnyObject?,
                                      distanceMeters: Int) {
        guard let navigationSession else { return }

        // Manevra aşamasını kalan mesafeye göre bildir.
        if #available(iOS 17.4, *) {
            let state: CPManeuverState
            switch distanceMeters {
            case ..<150: state = .execute
            case ..<1500: state = .prepare
            default: state = .continue
            }
            if navigationSession.maneuverState != state {
                navigationSession.maneuverState = state
            }
        }

        // Güncel yol adını oturuma aktar.
        if #available(iOS 17.4, *) {
            let road = guidance?.currentRoadName.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            let variants = road.isEmpty ? [] : [road]
            if navigationSession.currentRoadNameVariants != variants {
                navigationSession.currentRoadNameVariants = variants
            }
        }

        // Şerit rehberini etkinleştirmeden önce oturuma kaydet.
        if #available(iOS 18.0, *) {
            if let lane = laneGuidance as? CPLaneGuidance {
                if registeredLaneGuidance !== lane {
                    navigationSession.add([lane])
                    registeredLaneGuidance = lane
                }
                if navigationSession.currentLaneGuidance !== lane {
                    navigationSession.currentLaneGuidance = lane
                }
            } else {
                registeredLaneGuidance = nil
                if navigationSession.currentLaneGuidance != nil {
                    navigationSession.currentLaneGuidance = nil
                }
            }
        }
    }
    
    /// Updates CarPlay travel estimates with synced data from phone
    /// - Parameters:
    ///   - commandDistance: Distance to next maneuver (for maneuver display in banner)
    ///   - totalDistance: Total remaining distance to destination (for trip display)
    ///   - time: Remaining time to destination
    private func updateTravelEstimates(commandDistance: Double, totalDistance: Double, time: TimeInterval) {
        // Sol manevra kartının mesafesini yalnızca updateNavigationCommand günceller.
        // Telefon bildirimi ve Combine aynı kartı eski/farklı mesafeyle tekrar yazmasın.
        updateTripEstimatesOnly(totalDistance: totalDistance, time: time)
    }

    /// Updates only trip estimates without touching maneuver estimates
    /// Used when we don't have command distance yet (maneuver distance is set by updateNavigationCommand)
    private func updateTripEstimatesOnly(totalDistance: Double, time: TimeInterval) {
        guard let navigationSession = navigationSession else { return }
        
        // Ensure minimum 60 seconds (1 minute) to match phone formatting
        let normalizedTime = max(60, time)
        
        let tripEstimates = CPTravelEstimates(
            distanceRemaining: formatDistanceForCarPlay(meters: totalDistance),
            timeRemaining: normalizedTime
        )
        mapTemplate?.updateEstimates(tripEstimates, for: navigationSession.trip)
    }
    
    // MARK: - SharedNavigationState Observer
    
    /// Sets up Combine observation of SharedNavigationState to sync CarPlay travel estimates
    private func setupSharedStateObserver() {
        // Observe progress changes (distance, time, arrival)
        SharedNavigationState.shared.$totalDistanceMeters
            .combineLatest(
                SharedNavigationState.shared.$remainingTimeSeconds,
                SharedNavigationState.shared.$commandDistanceMeters
            )
            .receive(on: DispatchQueue.main)
            .sink { [weak self] totalDistance, remainingTime, commandDistance in
                guard let self = self,
                      self.isNavigating,
                      totalDistance > 0 || remainingTime > 0 else { return }
                
                // Update stored values
                if totalDistance > 0 {
                    self.lastReceivedTotalDistance = totalDistance
                }
                if remainingTime > 0 {
                    self.lastReceivedRemainingTime = remainingTime
                }
                
                // Update CarPlay travel estimates from SharedNavigationState
                // This ensures both phone manifest and CarPlay show the same values
                if commandDistance > 0 {
                    self.updateTravelEstimates(
                        commandDistance: commandDistance,
                        totalDistance: totalDistance,
                        time: remainingTime
                    )
                } else if totalDistance > 0 {
                    self.updateTripEstimatesOnly(
                        totalDistance: totalDistance,
                        time: remainingTime
                    )
                }
            }
            .store(in: &sharedStateCancellables)

        // Ayar değişikliğini mevcut manevraya uygula.
        NotificationCenter.default.publisher(for: SettingsManager.driverAlertSettingsChangedNotification)
            .receive(on: DispatchQueue.main)
            .sink { [weak self] _ in
                guard let self, let command = self.lastGuidanceCommand else { return }
                self.updateNavigationCommand(command)
            }
            .store(in: &sharedStateCancellables)
    }
    
    override func openFavoriteDestination(_ favorite: SearchResult, kind: FavoriteStorageKind) {
        onFavoriteMarkerTapped?(favorite)
    }

    // MARK: - Private Helpers
    
    private func setupNavigationServiceCallbacks() {
        navigationService.onStateChanged = { [weak self] state in
            DispatchQueue.main.async {
                guard let self = self else { return }
                
                self.navigationState = state
                let isNavigating = (state == .navigating)
                self.isNavigating = isNavigating

                if case .idle = state {} else {
                    // Navigasyon sırasında SDK altlık stilini değiştirebilir;
                    // bitişte bir kez geri yüklensin.
                    self.mapService.markNavigationBaseMapDirty()
                }
                
                // Update traffic layer route state
                self.updateTrafficLayerRouteState(isRoutingStarted: isNavigating)
                
                // Handle different navigation states
                switch state {
                case .idle:
                    // Android Auto parity: ana ekrana dönünce BlueDot takibi açık
                    // kalır. stopNavigation() takibi açtıktan sonra bu callback
                    // asenkron geldiği için burada kapatmak onu geri alıyordu.
                    self.isFollowingUser = true
                    self.isDeviceOrientationFocused = true
                    self.mapInteractionManager.setUserFollowing(true)
                    self.stopSpeedTimer()
                    // If navigation stopped, clear CarPlay session and UI
                    self.clearCarPlayNavigationSession()
                    self.currentCommand = nil
                    
                    // Update SharedNavigationState only if not restarting navigation
                    // (prevents manifest flicker when stopping to immediately restart)
                    if !self.isRestartingNavigation && !self.isReleasingScreen {
                        SharedNavigationState.shared.stopNavigation(source: "carplay")
                        // Also notify phone to clean up its local state (like simulation)
                        self.syncNavigationStopToPhone()
                    }
                    
                case .error(let errorMessage):
                    // When route creation fails, ensure proper cleanup to prevent black screen
                    print("CarPlayMapViewModel: Navigation error - \(errorMessage)")
                    self.stopSpeedTimer()

                    // Clear CarPlay navigation session to prevent UI issues
                    self.clearCarPlayNavigationSession()
                    self.currentCommand = nil
                    
                    // Ensure map view stays visible by focusing on current location
                    // This prevents the black screen issue
                    // Use focusOnStartLocation which properly serializes map operations
                    self.focusOnStartLocation()
                    
                case .calculating:
                    // Calculating state, no special handling needed
                    break
                    
                case .navigating:
                    self.startSpeedTimer()

                    // Enable device orientation focus and follow user (Android pattern)
                    self.isDeviceOrientationFocused = true
                    self.isFollowingUser = true
                    
                    // Android Auto: rota başlarken de applyNavigationCamera çalışır.
                    if let mapView = self.mapView {
                        self.keepManualZoomOut = false
                        let profile = self.carPlayNavigationCameraProfile(distanceMeters: self.currentCommandDistanceMeters)
                        mapView.setFollowBlueDot(true, zoom: profile.zoom, durationSeconds: Constants.Map.followBlueDotDuration)
                        mapView.setTilt(profile.tilt, durationSeconds: Constants.Map.carPlayNavigationCameraDuration)
                    }
                    
                }
                
                // Notify SceneDelegate about navigation state change
                NotificationCenter.default.post(
                    name: NSNotification.Name("CarPlayNavigationStateChanged"),
                    object: nil,
                    userInfo: ["isNavigating": isNavigating]
                )
            }
        }
        
        navigationService.onCommandReceived = { [weak self] command in
            DispatchQueue.main.async {
                self?.updateNavigationCommand(command)
            }
        }

        navigationService.onRoutingPointsReady = { [weak self] routePoints in
            guard let self = self else { return }

            // Simülasyon bu noktalar üzerinden yürüyor
            // (Android: AANavigationDataHolder.routePoints)
            self.simulationRoutePoints = Self.wgs84Points(from: routePoints)

            // Rota noktaları proxy'ye NavigationService ve SDK bundle'ı tarafından
            // verilir (recalculate devri dahil); burada tekrar vermek devri bozar.
            self.initializeLocationSnapProxy()

            if let mapView = self.mapView {
                let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
                let screenWidth = Int(mapView.bounds.width * scale)
                let screenHeight = Int(mapView.bounds.height * scale)
                if screenWidth > 0, screenHeight > 0 {
                    self.setSnapProxyHeadingDistance(screenWidth: screenWidth, screenHeight: screenHeight)
                }
            } else {
                let screenWidth = Int(UIScreen.main.bounds.width * UIScreen.main.scale)
                let screenHeight = Int(UIScreen.main.bounds.height * UIScreen.main.scale)
                self.setSnapProxyHeadingDistance(screenWidth: screenWidth, screenHeight: screenHeight)
            }

            print("CarPlayMapViewModel: Snap proxy initialized with \(routePoints.size()) routing points")
        }
        
        navigationService.onRouteDrawn = { [weak self] destination in
            DispatchQueue.main.async {
                guard let self = self else { return }

                SharedNavigationState.shared.startNavigation(
                    source: "carplay",
                    destination: destination,
                    destinationName: self.pendingDestination != nil ? String(localized: "Hedef", bundle: LanguageChangeHelper.bundle) : String(localized: "Hedef", bundle: LanguageChangeHelper.bundle),
                    routeType: self.navigationService.navigationRouteType
                )

                // Clear route preview when navigation starts (navigation bundle draws its own route)
                self.clearRouteLayer()
                
                // Ensure any previous CarPlay navigation session is cleared before starting new one
                self.clearCarPlayNavigationSession()
                
                self.addDestinationMarker(at: destination)
                self.focusOnStartLocation()
                
                // Longer delay to ensure CarPlay has fully released previous session
                // This prevents "Attempted to start a new navigation session while one is already active" error
                // CarPlay needs more time to fully clean up internal state
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { [weak self] in
                    guard let self = self else { return }
                    
                    // Double-check that session is still nil before starting
                    if self.navigationSession != nil {
                        self.clearCarPlayNavigationSession()
                        // Wait a bit more before retrying
                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
                            // Final check before starting
                            if self.navigationSession == nil {
                                self.startCarPlayNavigation(to: destination)
                            }
                        }
                    } else {
                        self.startCarPlayNavigation(to: destination)
                    }
                }
            }
        }
        
        // Focus on user location when navigation actually starts (SDK callback)
        navigationService.onNavigationStarted = { [weak self] in
            DispatchQueue.main.async {
                guard let self = self,
                      let mapView = self.mapView else { return }
                
                print("CarPlayMapViewModel: onNavigationStarted - focusing on user location")
                
                self.keepManualZoomOut = false
                let profile = self.carPlayNavigationCameraProfile(distanceMeters: self.currentCommandDistanceMeters)
                mapView.setFollowBlueDot(true, zoom: profile.zoom, durationSeconds: Constants.Map.followBlueDotDuration)
                mapView.setTilt(profile.tilt, durationSeconds: Constants.Map.carPlayNavigationCameraDuration)
            }
        }


        navigationService.onRouteProgressReset = {
            SharedNavigationState.shared.resetProgress()
        }

        navigationService.onRouteProgressUpdated = { [weak self] info in
            guard let self else { return }
            SharedNavigationState.shared.updateProgress(
                totalDistanceMeters: info.distanceMeters,
                remainingSeconds: info.durationSeconds,
                arrivalTimeString: self.navigationService.calculateArrivalTime(
                    remainingSeconds: info.durationSeconds
                )
            )
        }

        navigationService.onNavigationWillRecalculate = { [weak self] in
            DispatchQueue.main.async {
                self?.applyRecalculationSnapDistance(true)
                // Yeni komut gelmese de eski manevrayı bekleme kartıyla değiştir.
                self?.showPendingGuidanceSnapshot()
            }
        }
        
        navigationService.onNavigationRecalculated = { [weak self] result in
            DispatchQueue.main.async {
                guard let self = self else { return }
                self.applyRecalculationSnapDistance(false)
                
                // Better-route accept ends with this recalculation
                _ = self.navigationService.consumeBetterRouteTransition()
                
                // Clear any old route layers when route is recalculated
                // NavigationService updates its own navigation layer automatically
                self.clearRouteLayer()
                
                // Update SharedNavigationState manifest after recalculation
                if let result = result {
                    SharedNavigationState.shared.loadInstructionsFromResult(result)
                }
            }
        }
        
        // Load instructions for SharedNavigationState
        navigationService.onInstructionsLoaded = { durations, texts, distances, icons in
            DispatchQueue.main.async {
                var manifestItems: [ManifestInstruction] = []
                for i in 0..<min(durations.count, texts.count) {
                    let instruction = ManifestInstruction(
                        index: i,
                        instruction: texts[i],
                        streetName: "",
                        distance: distances[i],
                        time: durations[i],
                        iconName: i < icons.count ? icons[i] : ManifestInstruction.iconAsset(for: texts[i])
                    )
                    manifestItems.append(instruction)
                }
                SharedNavigationState.shared.updateManifestInstructions(manifestItems)
            }
        }
        
        navigationService.onDestinationReached = { [weak self] in
            DispatchQueue.main.async {
                self?.stopNavigation()
            }
        }
    }
    
    
    /// Creates a maneuver without travel estimates - estimates come from phone via notification
    private func createManeuverWithoutEstimates(from command: YBNavigationCommand) -> CPManeuver {
        let maneuver = CPManeuver()
        maneuver.instructionVariants = [localizedDirection(from: command)]
        
        if let symbolImage = createSymbolImage(for: command) {
            maneuver.symbolImage = symbolImage
        }
        
        // NOTE: initialTravelEstimates is NOT set here!
        // Estimates come from phone via NavigationStatsUpdated notification
        // This ensures single source of truth for all navigation stats
        
        return maneuver
    }
    
    /// Creates a maneuver with initial estimates (used only for session start before phone sends data)
    private func createManeuver(variants: [String], iconName: String, distance: Int) -> CPManeuver {
        let maneuver = CPManeuver()
        // Host, panele sığan ilk metin seçeneğini kullanır.
        maneuver.instructionVariants = variants.isEmpty ? [""] : variants
        
        if let symbolImage = UIImage(named: iconName)?.withRenderingMode(.alwaysTemplate) {
            maneuver.symbolImage = symbolImage
        }
        
        // Ensure minimum 60 seconds (1 minute) to match phone formatting
        let calculatedTime = TimeInterval(distance / 50)
        let normalizedTime = max(60, calculatedTime)
        
        // 0 m'lik (yuvarlanmis) mesafe banner'da "0 m" olarak gorunur; bu durumda
        // mesafe hic yazilmaz, ilk gecerli guncellemede dolar.
        if distance >= Self.minimumManeuverDistanceMeters {
            maneuver.initialTravelEstimates = CPTravelEstimates(
                distanceRemaining: formatDistanceForCarPlay(meters: Double(distance)),
                timeRemaining: normalizedTime
            )
        }
        
        return maneuver
    }
    
    private func createSymbolImage(for command: YBNavigationCommand) -> UIImage? {
        let assetName = navigationIconName(from: command)
        return UIImage(named: assetName)?.withRenderingMode(.alwaysTemplate)
    }
    
    /// Formats distance for CarPlay - uses km for >= 1000m, meters for < 1000m (telefon formatıyla aynı mantık)
    func formatDistanceForCarPlay(meters: Double) -> Measurement<UnitLength> {
        guard meters.isFinite, meters > 0 else {
            return Measurement(value: 0, unit: UnitLength.meters)
        }
        
        if meters < 1000 {
            // Metre bazında mesafeyi 10'ar 10'ar düşür (Telefon görünümü simülasyonu)
            let rounded = Double(Int(meters / 10) * 10)
            return Measurement(value: rounded, unit: UnitLength.meters)
        } else {
            return Measurement(value: meters / 1000, unit: UnitLength.kilometers)
        }
    }
    
    // MARK: - Theme Management
    
    private var themeObserver: NSObjectProtocol?
    // mapTypeObserver: CarPlaySceneDelegate handles CarPlayMapTypeChanged to update
    // both the button icon and the map view in a single path via applyMapType(_:).
    private var traitCollectionObserver: NSObjectProtocol?
    
    /// Sets up theme change observer
    private func setupThemeObserver() {
        // Remove existing observer first
        if let observer = themeObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        
        // Listen for theme changes
        themeObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("CarPlayThemeChanged"),
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self,
                  let userInfo = notification.userInfo,
                  let theme = userInfo["theme"] as? String else { return }
            self.applyTheme(theme)
        }
        
        // Note: System theme changes are handled via traitCollectionDidChange in ViewController
        // This ensures we can detect theme changes even in CarPlay context
    }
    
    /// Applies theme to map
    private func applyTheme(_ themeSetting: String) {
        guard let mapView = mapView else { return }
        
        let themeToApply: String
        if mapService.isCarDarkMode {
            themeToApply = "dark"
        } else if themeSetting == "auto" {
            themeToApply = "light"
        } else {
            // Manual mode: use selected theme
            themeToApply = themeSetting
        }
        
        mapOperationQueue.async { [weak self] in
            guard let self = self else { return }
            
            DispatchQueue.main.async {
                self.mapService.reloadVectorTileLayer(to: mapView, theme: themeToApply)
            }
        }
    }
    
    /// Checks and updates theme if in auto mode
    private func checkAndUpdateAutoTheme() {
        let theme = SettingsManager.shared.carPlayTheme
        if theme == "auto" {
            applyTheme(theme)
        }
    }
    
    func applyMapType(_ mapType: AppMapType) {
        guard let mapView else { return }
        mapOperationQueue.async { [weak self] in
            guard let self else { return }
            DispatchQueue.main.async {
                self.mapService.changeMapType(to: mapView, mapType: mapType)
            }
        }
    }

    /// Public method to apply theme if needed (called from ViewController when trait collection changes)
    func applyThemeIfNeeded(isCarDark: Bool) {
        guard isCarDark != mapService.isCarDarkMode else { return }
        mapService.isCarDarkMode = isCarDark
        applyTheme(SettingsManager.shared.carPlayTheme)
    }
    
    // MARK: - Phone Synchronization
    
    // Notification observers for cleanup
    private var phoneStopObserver: NSObjectProtocol?
    private var phoneStatsObserver: NSObjectProtocol?
    private var phoneBetterRouteObserver: NSObjectProtocol?
    
    /// Sets up bidirectional sync with phone
    private func setupPhoneSync() {
        // Remove any existing observers first
        removePhoneSyncObservers()
        
        // Listen for phone stop navigation events
        phoneStopObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("CarPlayStopNavigation"),
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self else { return }
            
          
            // Check if this notification came from phone (not from CarPlay to avoid loop)
            if let source = notification.userInfo?["source"] as? String, source == "phone" {
             
                // Stop navigation on CarPlay if it's running
                // Check multiple conditions to be sure
                let shouldStop = self.isNavigating || 
                                self.navigationState == .navigating ||
                                self.navigationService.navigationState == .navigating ||
                                self.navigationSession != nil
                
                if shouldStop {
                    print("CarPlayMapViewModel: Stopping navigation from phone notification")
                    self.stopNavigation(syncToPhone: false)
                } else {
                    print("CarPlayMapViewModel: Navigation is not active, ignoring stop request")
                }
            } else {
                print("CarPlayMapViewModel: Notification source is not 'phone', ignoring")
            }
        }
        
       
        
        // Phone prompt decision for the candidate owned by this bundle
        phoneBetterRouteObserver = NotificationCenter.default.addObserver(
            forName: .carPlayBetterRouteDecision,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self,
                  let userInfo = notification.userInfo,
                  let source = userInfo["source"] as? String,
                  source == "phone",
                  let accept = userInfo["accept"] as? Bool,
                  self.isNavigating else { return }
            
            DispatchQueue.main.async {
                if accept {
                    self.navigationService.acceptBetterRoute()
                } else {
                    self.navigationService.dismissBetterRoute()
                }
            }
        }
        
        // Listen for real-time navigation stats updates from phone
        phoneStatsObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("NavigationStatsUpdated"),
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self,
                  let userInfo = notification.userInfo,
                  let source = userInfo["source"] as? String,
                  source == "phone" else { return }
            
            // Extract stats from notification
            let commandDistance = userInfo["commandDistance"] as? Double ?? 0
            let totalDistance = userInfo["totalRemainingDistance"] as? Double ?? 0
            let remainingTime = userInfo["remainingTime"] as? TimeInterval ?? 0
            let timestamp = userInfo["timestamp"] as? TimeInterval ?? 0
            let arrivalTimeText = userInfo["arrivalTimeText"] as? String ?? ""
            
            // Store received values for later use (e.g., when session starts)
            if totalDistance > 0 {
                self.lastReceivedTotalDistance = totalDistance
            }
            if remainingTime > 0 {
                self.lastReceivedRemainingTime = remainingTime
            }
            
            // Only update CarPlay UI if navigating
            guard self.isNavigating else { return }
            
            // Update CarPlay travel estimates with phone's data
            if totalDistance > 0 && remainingTime > 0 {
                // Only update maneuver estimates if we have a valid command distance
                // (maneuver banner should show distance to next turn, not total distance)
                if commandDistance > 0 {
                    self.updateTravelEstimates(
                        commandDistance: commandDistance,
                        totalDistance: totalDistance,
                        time: remainingTime
                    )
                } else {
                    // Only update trip estimates, not maneuver (maneuver distance comes from command)
                    self.updateTripEstimatesOnly(totalDistance: totalDistance, time: remainingTime)
                }
            }
        }
    }
    
    /// Removes phone sync observers to prevent memory leaks
    private func removePhoneSyncObservers() {
        if let observer = phoneStopObserver {
            NotificationCenter.default.removeObserver(observer)
            phoneStopObserver = nil
        }
        if let observer = phoneStatsObserver {
            NotificationCenter.default.removeObserver(observer)
            phoneStatsObserver = nil
        }
        if let observer = phoneBetterRouteObserver {
            NotificationCenter.default.removeObserver(observer)
            phoneBetterRouteObserver = nil
        }
    }
    
    // MARK: - Traffic Layer Toggle
    
    /// Toggles traffic layer on/off
    func toggleTrafficLayer() {
        isTrafficLayerEnabled.toggle()
        SettingsManager.shared.liveTrafficEnabled = isTrafficLayerEnabled
        
        if isTrafficLayerEnabled {
            let isRouting = (navigationState == .navigating)
            attachTrafficLayer(isRoutingStarted: isRouting)
            
            // Bring traffic layer to front after attaching
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) { [weak self] in
                self?.placeTrafficLayerAboveBase()
            }
        } else {
            detachTrafficLayer()
        }
    }
    
    // MARK: - Teardown

    /// CarPlay ünitesi ayrılırken native sahipliği bırakır.
    ///
    /// Android Auto'da bunun karşılığı `AAYolbilBridge.release()`'tir; iOS'te
    /// eşdeğeri yoktu: `CarPlaySceneDelegate` yalnızca view controller referansını
    /// nil'liyor, aktif navigation bundle'ı, blue dot katmanını ve snap proxy'yi
    /// ARC'ın belirsiz yok etme sırasına bırakıyordu. Telefon bu sırada kendi
    /// navigasyonunu başlattığı için iki bundle aynı anda canlı kalabiliyor,
    /// blue dot kayboluyor veya ekranda artık katman asılı kalıyordu.
    ///
    /// `releaseMapView()` bu metodu `releaseScreenSpecificResources()` üzerinden
    /// çağırır; senkron ve main thread'dedir.
    /// Ünite ayrılırken navigasyonun durdurulması, kullanıcının "Navigasyonu
    /// Durdur" demesiyle aynı şey değildir. Bu bayrak açıkken `.idle` geri
    /// çağrısı `SharedNavigationState`'i temizlemez ve telefona "durdum" sinyali
    /// göndermez; telefon rotayı devralabilsin diye hedef ve rota bilgisi durur.
    private var isReleasingScreen = false

    override func willReleaseMapView() {
        isReleasingScreen = true
    }

    override func releaseScreenSpecificResources() {
        Logger.log("CarPlayMapViewModel: ekran kaynakları bırakılıyor", level: .info)

        // Simülasyon çalışıyorsa gerçek konum akışını geri açar; aksi halde
        // CarPlay ayrıldıktan sonra telefon mock konumla kalıyor.
        stopRouteSimulation()

        speedTimer?.invalidate()
        speedTimer = nil

        // CarPlay'in kendi navigasyon HUD'ını kapat. navigationService zaten
        // releaseMapView() tarafından durduruldu.
        clearCarPlayNavigationSession()

        // Araç ekranının SDK konum hattını kapat. Telefonun kaynağı etkilenmez.
        locationManager.removeHandlers(for: "carplay")
        locationManager.setCarPlaySDKGPSActive(false)

        removePhoneSyncObservers()
        removeThemeObservers()
        if let observer = simulationToggleObserver {
            NotificationCenter.default.removeObserver(observer)
            simulationToggleObserver = nil
        }
        sharedStateCancellables.removeAll()

        mapTemplate = nil
        isNavigating = false
        currentCommand = nil

        if CarPlayMapViewModel.active === self {
            CarPlayMapViewModel.active = nil
        }
    }

    deinit {
        Logger.log("CarPlayMapViewModel deinit starting", level: .info)
        // Normal akışta releaseMapView() ayrılma anında çağrılır ve buraya
        // iş kalmaz. Beklenmedik bir dealloc'ta güvenlik ağı olarak dursun.
        speedTimer?.invalidate()
        locationManager.setCarPlaySDKGPSActive(false)
        removePhoneSyncObservers()
        removeThemeObservers()
        if let observer = simulationToggleObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        sharedStateCancellables.removeAll()
        locationManager.removeHandlers(for: "carplay")
    }
    
    /// Removes theme observers to prevent memory leaks
    private func removeThemeObservers() {
        if let observer = themeObserver {
            NotificationCenter.default.removeObserver(observer)
            themeObserver = nil
        }
        if let observer = traitCollectionObserver {
            NotificationCenter.default.removeObserver(observer)
            traitCollectionObserver = nil
        }
    }
}

// MARK: - Notification Names Extension
extension NSNotification.Name {
    static let carPlayNavigateToLocation = NSNotification.Name("CarPlayNavigateToLocation")
    static let carPlayStopNavigation = NSNotification.Name("CarPlayStopNavigation")
    static let carPlayNavigationStateChanged = NSNotification.Name("CarPlayNavigationStateChanged")
    static let navigationStatsUpdated = NSNotification.Name("NavigationStatsUpdated")
    static let carPlayBetterRouteDecision = NSNotification.Name("CarPlayBetterRouteDecision")
}

// MARK: - Navigation Command Model

struct NavigationCommand {
    let text: String
    let distance: Int
    let iconName: String
}
