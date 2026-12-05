import Foundation
import SwiftUI
import CoreLocation
import YolbilMobileSDK

// Bridges the SDK's C++ location callback to PhoneMapViewModel on the main thread.
private class SnapProxyLocationListener: YBLocationListener {
    var onUpdate: ((YBLocation) -> Void)?

    override func onLocationChange(_ location: YBLocation?) {
        guard let location, let onUpdate else { return }
        DispatchQueue.main.async { onUpdate(location) }
    }
}

/// Phone map view model that mirrors the yolbilTest flow: select a destination, drop marker and draw a preview route.
class PhoneMapViewModel: BaseMapViewModel {
    private enum NavigationFocusSource: String {
        case shifted
        case snapped
        case raw
    }

    private struct NavigationFocusTarget {
        let source: NavigationFocusSource
        let mapPosition: YBMapPos?
        let location: CLLocation
    }

    // MARK: - Published UI state (Phone-specific)
    @Published var searchQuery: String = ""
    @Published var searchResults: [SearchResult] = []
    @Published var searchHistory: [SearchResult] = []
    @Published var brandLocationResults: [SearchResult] = []
    @Published var selectedBrandResult: SearchResult?
    @Published var isShowingBrandLocations: Bool = false
    @Published var isLoadingBrandLocations: Bool = false
    @Published var isSearching: Bool = false
    @Published var routeResult: RouteResult?
    @Published var errorMessage: String?
    @Published var navCommandText: String?
    @Published var navCommandRoadText: String?
    @Published var navCommandDistance: String?
    @Published var navRemainingDistanceText: String?
    @Published var navRemainingDistanceMeters: Double = 0
    @Published var navInitialDistanceMeters: Double = 0  // İlerleme çizgisinin referans mesafesi
    @Published var navProgressEpoch: Int = 0  // Rota yeniden hesaplandığında artar
    @Published var navEtaText: String?  // Kalan süre (örn: "5 dk")
    @Published var navArrivalTimeText: String?  // Varış zamanı (örn: "15:18")
    @Published var navCommandIconName: String?
    @Published var navNextCommandIconName: String?
    @Published var developerModeEnabled: Bool = false
    @Published private(set) var developerVideoMode: Bool = false
    @Published var isSimulationRunning: Bool = false

    private static let vehicleAssetsPrefKey = "vehicle_assets_downloaded"
    private var hasVehicleAssetsDownloaded = UserDefaults.standard.bool(forKey: PhoneMapViewModel.vehicleAssetsPrefKey)
    @Published private(set) var vehicleDownloadState: VehicleDownloadState =
        UserDefaults.standard.bool(forKey: PhoneMapViewModel.vehicleAssetsPrefKey) ? .success : .idle
    @Published private(set) var downloadedVehicleModels: [VehicleModel] = []
    private let vehicleDownloadManager = VehicleDownloadManager()

    /// CarPlay tarafındaki simülasyonun durumu.
    @Published private(set) var carPlaySimulationRunning: Bool = false
    private var carPlaySimulationObserver: NSObjectProtocol?

    /// Simülasyonu CarPlay mi yürütmeli? Navigasyon CarPlay'de yürüyorsa rota
    /// noktaları orada ve telefonun kendi simülasyonu çalışamaz
    /// (simulateRoute, navigationState == .navigating şartı arıyor).
    var simulationTargetsCarPlay: Bool {
        CarPlaySceneDelegate.isCarPlayConnected
            && SharedNavigationState.shared.isNavigating
            && SharedNavigationState.shared.navigationSource == "carplay"
    }

    /// Geliştirici modu butonunun gösterdiği durum.
    var isSimulationActive: Bool {
        simulationTargetsCarPlay ? carPlaySimulationRunning : isSimulationRunning
    }

    /// Simülasyonu aç/kapa. Hedef, navigasyonun nerede yürüdüğüne göre seçilir.
    func toggleSimulation() {
        if simulationTargetsCarPlay {
            NotificationCenter.default.post(
                name: NSNotification.Name("CarPlayToggleSimulation"),
                object: nil
            )
            return
        }

        if isSimulationRunning {
            stopSimulation()
        } else {
            simulateRoute()
        }
    }

    /// CarPlay simülasyon durumunu dinler; buton etiketi buna bakıyor.
    private func observeCarPlaySimulationState() {
        if let observer = carPlaySimulationObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        carPlaySimulationObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("CarPlaySimulationStateChanged"),
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self,
                  let isRunning = notification.userInfo?["isRunning"] as? Bool else { return }
            self.carPlaySimulationRunning = isRunning
        }
    }
    @Published var isRouteSheetPresented: Bool = false {
        didSet {
            // Rota önizlemesi açılınca konum sheet'i kapanır.
            if isRouteSheetPresented, selectedLocation != nil { clearLocationSelection() }
        }
    }
    @Published var selectedDestination: CLLocationCoordinate2D?
    @Published var isStartFromCurrentLocation: Bool = true
    @Published var currentRouteType: RouteRequest.RouteType = .car
    /// Canlı trafik katmanı; varsayılan açık, telefon ve CarPlay aynı ayarı paylaşır (Android setLiveTraffic).
    @Published var isTrafficLayerEnabled: Bool = SettingsManager.shared.liveTrafficEnabled
    @Published var is3DEnabled: Bool = true
    @Published var currentTheme: String = "auto" // "light", "dark", "auto"
    @Published var isManifestVisible: Bool = false // Shows navigation manifest on phone
    @Published var selectedPOI: SearchResult?

    @Published var isRouteOverviewActive: Bool = false
    @Published var isIncidentReportSheetPresented: Bool = false
    @Published var isNavCategoriesSheetPresented: Bool = false
    @Published var poiNewRouteConfirmation: SearchResult?
    @Published var poiStopConfirmation: SearchResult?
    let mapPoiDetails = MapPoiDetailController()
    private var mapPoiTileEventListener: MapPoiTileEventListener?

    @Published var pendingIncidentType: IncidentType?
    @Published var isIncidentSubmitting: Bool = false
    @Published var incidentSubmitToast: String?

    var activeRouteWkt: String? {
        guard navigationState == .navigating,
              let geometry = routeResult?.geometry,
              geometry.count >= 2 else {
            return nil
        }
        let coords = geometry
            .filter { $0.latitude.isFinite && $0.longitude.isFinite }
            .map { String(format: "%.6f %.6f", $0.longitude, $0.latitude) }
        guard coords.count >= 2 else { return nil }
        return "LINESTRING(" + coords.joined(separator: ", ") + ")"
    }

    enum RouteFromToField {
        case origin
        case destination
    }

    // MARK: - From/To Search Detail State
    @Published var isSearchDetailFlowActive: Bool = false {
        didSet {
            if isSearchDetailFlowActive, selectedLocation != nil { clearLocationSelection() }
        }
    }
    @Published var searchTextOrigin: String = ""
    @Published var searchTextDestination: String = ""
    @Published var fromToStartAddress: SearchResult?
    @Published var fromToEndAddress: SearchResult?
    @Published var fromToSuggestions: [SearchResult] = []
    @Published var isFromToSuggestionListVisible: Bool = false
    @Published var isFromToFieldFocused: Bool = false
    @Published var lastEditedFromToField: RouteFromToField = .origin
    @Published var isFromToSearching: Bool = false

    // Measurement State
    @Published var activeMeasureMode: MeasureMode = .none {
        didSet {
            guard oldValue != activeMeasureMode else { return }
            let measuring = activeMeasureMode != .none
            mapInteractionManager.isMeasurementActive = measuring
            // Ölçüm sırasında konum güncellemeleri ve otomatik ortalama haritayı blue dot'a çekmesin.
            if measuring { stopFollowingUser() }
        }
    }
    @Published var measurementSummary: MeasurementSummary?

    // MARK: - Intermediate Stops (Waypoints / Ara Durak)
    @Published var intermediateStops: [RouteStop] = []
    @Published var isAddingStop: Bool = false
    @Published var isStopSearchPresented: Bool = false
    @Published var destinationName: String = ""
    private(set) var destinationStopId = UUID()

    @Published var startPointName: String = ""
    @Published var startPointCoordinate: CLLocationCoordinate2D?

    @Published var totalTimeText: String = ""
    /// Seçili rotanın trafik seviyesi; önizlemede süre bu renkte gösterilir.
    @Published var routeTrafficLevel: RouteTrafficDisplayLevel = .unknown
    @Published var totalDistanceText: String = ""
    @Published var arrivalTimeText: String = ""
    @Published var totalFuelConsumptionText: String = ""
    @Published var fuelTypeText: String = ""
    @Published var routePriceText: String = ""
    @Published var isRoutePriceEnabled: Bool = false

    @Published var isRouteDisplayed: Bool = false

    @Published var routePreviewTopCardBottom: CGFloat = 0
    @Published var routePreviewSheetHeight: CGFloat = 0

    let maxIntermediateStops = 3
    var canAddMoreStops: Bool { intermediateStops.count < maxIntermediateStops }

    enum StopSearchTarget: Equatable {
        case addStop
        case editStop(UUID)
        case editDestination
        case editStart
    }
    private var pendingStopSelection: StopSearchTarget?

    enum RouteNavSheet: Equatable {
        case none
        case poiResults
        case stopConfirm
    }

    struct PendingRouteStop {
        let id = UUID()
        let name: String
        let subtitle: String?
        let coordinate: CLLocationCoordinate2D
        let returnSheet: RouteNavSheet
    }

    @Published var isRouteSearchPresented: Bool = false
    @Published var routeNavSheet: RouteNavSheet = .none
    @Published var routePoiResults: [SearchResult] = []
    @Published var pendingRouteStop: PendingRouteStop?

    var isCarMode: Bool { CarPlaySceneDelegate.isCarPlayConnected }

    struct IntermediateStopStatusItem: Equatable, Identifiable {
        var id: Int { order }
        let order: Int
        let name: String
        let distanceText: String
        let timeText: String
        let isActive: Bool
    }

    @Published var intermediateStopStatusItems: [IntermediateStopStatusItem] = []

    struct RouteStopToast: Equatable {
        let id = UUID()
        let message: String
        let duration: TimeInterval
    }

    @Published var routeStopToast: RouteStopToast?

    func showRouteStopToast(_ message: String, long: Bool = false) {
        routeStopToast = RouteStopToast(message: message, duration: long ? 3.5 : 2.0)
    }

    // Speed Display State
    @Published var currentSpeedKmh: Int = 0
    @Published var currentSpeedLimitKmh: Int = 0

    // POI Search State
    @Published var poiSearchResults: [SearchResult] = []
    @Published var selectedPOICategory: POICategory?
    @Published var isPOIResultsSheetPresented: Bool = false
    
    // Tracks current POI markers to map click events back to results
    private var poiMarkers: [String: SearchResult] = [:]
    private var poiEventListener: POIMarkerEventListener?
    private var mapEventListener: PhoneMapEventListener?
    // MARK: - Kalan süre / varış saati (Android: MapManifestLogic.setDynamicManifestText)
    // iOS, Android gibi kalan süreyi doğrudan komuttan okur.
    private var navRemainingSeconds: Double = 0
    
    private var navigationResultPointsWgs84: [YBMapPos] = []

    // MARK: - Speed Display Timer
    private var speedTimer: Timer?
    private let speedUpdateInterval: TimeInterval = 0.1
    
    // MARK: - Navigation Simulation
    private var snapProxyListener: SnapProxyLocationListener?
    private var simulationTask: Task<Void, Never>?
    private var simulationBaseSpeedKmh: Double = 82.0
    private var simulationSpeedMultiplier: Double = 1.0
    private var simulationRoutePoints: [YBMapPos] = []
    private var simulationRouteDistances: [Double] = []
    private var simulationPointIndex: Int = 0
    private var simulationPointFraction: Double = 0
    private var simulationProgressMeters: Double = 0
    private var simulationTotalDistance: Double = 0
    private var pendingSimulationResumeCoordinate: CLLocationCoordinate2D?
    private var simulationPausedForRecalculation = false
    private var simulationStepDelayMillis: UInt64 = 1000
    // Geliştirici radar atlaması: istenen hedef nokta ve sürmekte olan hızlı ileri sarma.
    private var pendingSimulationJumpIndex: Int?
    private var simulationJumping = false

    private var shouldResumeSimulationAfterRecalculation: Bool = false
    private let minSimulationSpeedKmh: Double = 5.0
    private let maxSimulationSpeedKmh: Double = 150.0
    private let simulationMultiplierStep: Double = 0.25

    // MARK: - Favorite picking on the map
    /// Ev/iş seçimi sırasında harita tıklaması normal iş yerine pini taşır.
    @Published var favoritePickingKind: FavoriteStorageKind?
    /// Address resolved for the pin's current position, shown in the confirmation card.
    @Published var favoritePickingResult: SearchResult?
    @Published var favoritePickingIsResolving = false
    private var favoritePickingMarker: YBMarker?
    /// The favorite being edited, so saving replaces it instead of adding a second entry.
    private var editingFavoriteSnapshot: SearchResult?
    /// Identifies the newest reverse geocode so stale replies are discarded.
    private var favoritePickingRequestId: UInt64 = 0

    // MARK: - Location actions sheet
    @Published var selectedLocation: LocationSelection?
    @Published var locationSheetHeight: CGFloat = 0
    @Published private(set) var isStartingNavigationFromLocation = false
    private var locationRouteRequested = false
    private var pendingLocationStartRequestId: UInt64 = 0
    private var lastLocationStartRequestId: UInt64 = 0

    // MARK: - Phone-specific Services
    private let gatewaySearchService = GatewaySearchService()
    private let searchPersistenceService = SearchService()

    // MARK: - Street View
    /// Harita ekraniyla ayni yasam suresi; StreetViewHost bunu `release()` eder.
    /// Android karsiligi MapScreenScaffoldHost.kt icindeki remember { StreetViewSession(...) }.
    lazy var streetViewSession = StreetViewSession(
        origin: Constants.API.navigationGatewayBaseURL,
        context: self
    )
    // Note: routingService, navigationService, and locationManager are inherited from BaseMapViewModel
    

    // MARK: - Map state
    // Note: mapView, markerDataSource, markerLayer, destinationMarker, routeLayer, 
    // blueDotLayer, and blueDotDataSource are inherited from BaseMapViewModel

    // MARK: - Helpers
    private var suppressSearchQueryChange = false
    private var pendingSearchWorkItem: DispatchWorkItem?
    private var currentSearchRequestId: String = ""
    private var fromToSearchTask: Task<Void, Never>?
    private let fromToSearchDebounceNanos: UInt64 = 150_000_000

    // MARK: - Route Type Debounce (Solution C)
    /// Vehicle tab hızlı değişimlerinde son seçimi bekle — 200ms.
    private var routeTypeChangeWorkItem: DispatchWorkItem?
    private let routeTypeChangeDebounceMs: Int = 200
    private var isProgrammaticFromToTextUpdate = false
    private var cachedSearchViewportKey: String?
    private var cachedSearchViewportWkt: String?
    private var isHandingOffToCarPlay: Bool = false
    /// Navigasyon bitiş temizliği bu oturumda çalıştı mı?
    /// Uygulama navigasyonsuz açıldığı için başlangıç değeri true.
    private var didRunNavigationStopCleanup: Bool = true
    private var isCarPlayActive: Bool { SharedNavigationState.shared.navigationSource == "carplay" }
    fileprivate var suppressProgrammaticMapMoveUntil: Date?
    private var centerOnCurrentLocationAnimationUntil: Date?
    private var centerMarkerAnimationUntil: Date?
    #if DEBUG
    private let enableSnapDebugLogs: Bool = true
    #else
    private let enableSnapDebugLogs: Bool = false
    #endif
    private var liveSnapDebugCounter: Int = 0
    private let maxAcceptedSnapDistanceMeters: Double = 120.0
    private var needsInitialLocationFocus: Bool = true

    // MARK: - Notification observers for cleanup
    private var carPlayStopObserver: NSObjectProtocol?
    private var navigationStatsObserver: NSObjectProtocol?
    private var carPlayNavigateObserver: NSObjectProtocol?
    private var carPlayConnectionObserver: NSObjectProtocol?
    private var carPlayNavigationStateObserver: NSObjectProtocol?
    private var carPlayPedestrianPreviewObserver: NSObjectProtocol?
    private var themeObserver: NSObjectProtocol?
    private var mapTypeObserver: NSObjectProtocol?
    private var poiVisibilityObserver: NSObjectProtocol?
    private var buildingsVisibilityObserver: NSObjectProtocol?
    
    override init() {
        Logger.log("PhoneMapViewModel initialized", level: .info)
        super.init()
        let baseVectorLayerChanged = mapService.onBaseVectorLayerChanged
        mapService.onBaseVectorLayerChanged = { [weak self] layer in
            baseVectorLayerChanged?(layer)
            self?.attachMapPoiClickListener(to: layer)
        }
        routingService.onTollPriceChanged = { [weak self] text in
            guard let self, Constants.API.useGatewayNavigation else { return }
            self.routePriceText = text
            self.isRoutePriceEnabled = !text.isEmpty
        }
        applyBlueDotVariantForCurrentRouteType()
        refreshDownloadedVehicleModels()
        setupEnhancedNavigationCallbacks()

        // Wire alternative-route selection so map taps refresh the route summary
        setupRouteSelectionHandling()
        
        // Setup bidirectional sync with CarPlay
        setupCarPlaySync()
        observeCarPlaySimulationState()
        
        // Pre-warm services
        routingService.preWarm()
        navigationService.preWarm()
        
        // Setup theme management
        setupThemeObserver()
        loadInitialTheme()
        setupMapTypeObserver()
        setupPoiVisibilityObserver()
        loadSearchHistory()
    }
    
    deinit {
        Logger.log("PhoneMapViewModel deinit starting", level: .info)
        // Stop speed timer
        stopSpeedTimer()

        // Stop simulation if running
        stopSimulation()
        
        // Remove location handlers
        locationManager.removeHandlers(for: "phone")
        
        // Remove notification observers
        if let observer = carPlayStopObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = navigationStatsObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = carPlayNavigateObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = carPlayConnectionObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = carPlayNavigationStateObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = carPlayPedestrianPreviewObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = themeObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = mapTypeObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = poiVisibilityObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = buildingsVisibilityObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        
    }

    // MARK: - Map lifecycle
    /// Teşhis: serbest modda BlueDot durumunu periyodik yazar.
    private var blueDotDiagTimer: Timer?
    func startBlueDotDiagnostics() {
        blueDotDiagTimer?.invalidate()
        let timer = Timer(timeInterval: 3.0, repeats: true) { [weak self] _ in
            guard let self else { return }
            self.logBlueDotRuntimeState("periyodik")
        }
        RunLoop.main.add(timer, forMode: .common)
        blueDotDiagTimer = timer
    }

    func createMapView() -> YBMapView? {
        do {
            let mapView = try mapService.createMapView()
            setMapView(mapView)
            
            // Setup map interaction manager
            setupMapInteractionManager(for: mapView)
            
            // Setup general map event listener
            let mapListener = PhoneMapEventListener()
            mapListener?.viewModel = self
            mapView.setMapEventListener(mapListener)
            self.mapEventListener = mapListener

            startBlueDotDiagnostics()

            let initialLocation = locationManager.bestAvailableLocation
            if let initialLoc = initialLocation {
                mapService.setMapFocus(mapView, to: initialLoc, animated: false)
                setupBlueDot(on: mapView, initialLocation: initialLoc)
                needsInitialLocationFocus = false
            } else {
                let defaultLoc = CLLocation(
                    latitude: Constants.Location.defaultLatitude,
                    longitude: Constants.Location.defaultLongitude
                )
                mapService.setMapFocus(mapView, to: defaultLoc, animated: false)
                needsInitialLocationFocus = true
            }
            // Order matters: the favorite layer has to stay below the marker layer.
            setupFavoriteMarkerLayer(on: mapView)
            setupFavoriteMarkerListener()
            setupMarkerLayer(on: mapView)
            refreshFavoriteMarkers()
            
            // Attach traffic layer if enabled
            if isTrafficLayerEnabled {
                attachTrafficLayer()
            }
            
            // Apply initial theme
            applyTheme(SettingsManager.shared.carPlayTheme)

            // Listen to location updates to keep the map and blue dot in sync
            locationManager.setLocationUpdateHandler(key: "phone") { [weak self, weak mapView] location in
                guard let self = self, let mapView = mapView else { return }
                
                let isNavigating = self.navigationState == .navigating
                
                // --- NAVIGATION MODE ---
                // Camera is driven by snapProxyListener; nothing to do here.
                if isNavigating { return }

                // --- NON-NAVIGATION MODE (Free-drive) ---
                
                if self.needsInitialLocationFocus {
                    self.needsInitialLocationFocus = false
                    self.suppressProgrammaticMapMoveUntil = Date().addingTimeInterval(1.0)
                    self.resetNavigationFocusOffsetIfNeeded(on: mapView)
                    
                    if self.blueDotLayer == nil {
                        self.setupBlueDot(on: mapView, initialLocation: location)
                    }
                    
                    self.mapService.setMapFocus(
                        mapView,
                        to: location,
                        zoom: Constants.Map.trackingZoom,
                        animated: false // Android parity: Snap instantly (0f duration)
                    )
                }

                // Ensure blue dot is set up if it wasn't initialized yet
                if self.blueDotLayer == nil {
                    self.setupBlueDot(on: mapView, initialLocation: location)
                }

                // Free-drive BlueDot direction is owned by the native snap proxy.
                // Do not overwrite it with noisy compass data while stationary.
                if location.speed >= 1.0,
                   self.isDeviceOrientationFocused,
                   let stableHeading = self.getSnappedHeading(),
                   stableHeading.isFinite {
                    self.updateMapRotation(
                        heading: self.normalizedHeading(stableHeading),
                        duration: 1.0
                    )
                }
                
                // Follow user focus
                if self.isFollowingUser && !self.mapInteractionManager.isPanning {
                    self.mapInteractionManager.setUserFollowing(true)
                }
            }
            
            locationManager.startTracking()

            return mapView
        } catch {
            errorMessage = error.localizedDescription
            return nil
        }
    }

    // MARK: - Search

    func loadSearchHistory() {
        let current = currentLocation
        let localHistory = searchPersistenceService.getRecentSearches()
        
        gatewaySearchService.getHistory(
            latitude: current?.latitude,
            longitude: current?.longitude
        ) { [weak self] result in
            DispatchQueue.main.async {
                guard let self else { return }
                switch result {
                case .success(let remoteItems):
                    var seen = Set<String>()
                    var merged = [SearchResult]()
                    for item in localHistory + remoteItems {
                        let identity = item.id.uuidString
                        if !seen.contains(identity) {
                            seen.insert(identity)
                            merged.append(item)
                        }
                    }
                    self.searchHistory = merged
                case .failure:
                    self.searchHistory = localHistory
                }
            }
        }
    }

    func performSearch() {
        if suppressSearchQueryChange {
            suppressSearchQueryChange = false
            return
        }

        if isShowingBrandLocations {
            closeBrandLocations()
        }

        // Önceki bekleyen aramayı iptal et
        pendingSearchWorkItem?.cancel()

        let trimmed = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            SearchTransactions.clearActive(.phone)
            searchResults = []
            isSearching = false
            loadSearchHistory()
            return
        }

        // Koordinat formatı kontrolü (örnek: "39.91, 32.789" veya "39.91 32.789")
        let coordRegex = try? NSRegularExpression(pattern: #"^\s*([+-]?\d+(?:\.\d+)?)\s*[\s,]\s*([+-]?\d+(?:\.\d+)?)\s*$"#)
        let nsString = trimmed as NSString
        let isCoordinate = coordRegex?.firstMatch(in: trimmed, options: [], range: NSRange(location: 0, length: nsString.length)) != nil

        if !isCoordinate && trimmed.count < 2 {
            searchResults = []
            isSearching = false
            return
        }

        // Yeni sorgu başlayınca eski sonuçları hemen temizle
        searchResults = []
        isSearching = true

        let requestId = UUID().uuidString
        self.currentSearchRequestId = requestId

        let workItem = DispatchWorkItem { [weak self] in
            guard let self = self else { return }
            
            // Eğer iptal edildiyse ya da yeni bir istek başladıysa çalışmasın
            if self.currentSearchRequestId != requestId { return }
            
            if isCoordinate, let match = coordRegex?.firstMatch(in: trimmed, options: [], range: NSRange(location: 0, length: nsString.length)) {
                let latStr = nsString.substring(with: match.range(at: 1))
                let lonStr = nsString.substring(with: match.range(at: 2))
                if let lat = Double(latStr), let lon = Double(lonStr),
                   lat >= -90.0 && lat <= 90.0 && lon >= -180.0 && lon <= 180.0 {
                    
                    let coord = CLLocationCoordinate2D(latitude: lat, longitude: lon)
                    
                    // Geçici arama sonucu göster
                    let tempItem = SearchResult(
                        name: String(format: "%.5f, %.5f", lat, lon),
                        address: String(localized: "Koordinat sorgulanıyor...", bundle: LanguageChangeHelper.bundle),
                        coordinate: coord,
                        type: "poi",
                        searchSource: "coordinate"
                    )
                    
                    DispatchQueue.main.async {
                        guard self.currentSearchRequestId == requestId && self.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines) == trimmed else { return }
                        self.searchResults = [tempItem]
                    }
                    
                    self.gatewaySearchService.reverseGeocode(
                        longitude: lon,
                        latitude: lat,
                        withGeometry: true,
                        bufferMeters: 200.0
                    ) { [weak self] result in
                        guard let self = self else { return }
                        DispatchQueue.main.async {
                            guard self.currentSearchRequestId == requestId && self.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines) == trimmed else { return }
                            self.isSearching = false
                            switch result {
                            case .success(let detail):
                                let name = detail?.item.name ?? String(format: "%.5f, %.5f", lat, lon)
                                self.searchResults = [SearchResult(
                                    name: name,
                                    address: String(localized: "Koordinat: \(String(format: "%.5f, %.5f", lat, lon))", bundle: LanguageChangeHelper.bundle),
                                    coordinate: coord,
                                    type: detail?.item.type ?? "poi",
                                    mahalle: detail?.item.mahalle,
                                    ilce: detail?.item.ilce,
                                    il: detail?.item.il,
                                    csb: detail?.item.csb,
                                    poiadi: detail?.item.poiadi,
                                    buildingNO: detail?.item.buildingNO,
                                    searchSource: "coordinate"
                                )]
                            case .failure:
                                self.searchResults = [SearchResult(
                                    name: String(format: "%.5f, %.5f", lat, lon),
                                    address: String(localized: "Adres bulunamadı", bundle: LanguageChangeHelper.bundle),
                                    coordinate: coord,
                                    type: "poi",
                                    searchSource: "coordinate"
                                )]
                            }
                        }
                    }
                    return
                }
            }

            // Normal Arama
            let current = self.currentLocation
            let viewportWkt = self.buildSearchViewportWkt()
            print("PhoneMapViewModel search viewportWkt: \(viewportWkt ?? "nil")")
            self.gatewaySearchService.search(
                query: trimmed,
                latitude: current?.latitude,
                longitude: current?.longitude,
                wkt: viewportWkt
            ) { [weak self] result in
                guard let self = self else { return }
                DispatchQueue.main.async {
                    guard self.currentSearchRequestId == requestId && self.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines) == trimmed else { return }
                    self.isSearching = false
                    switch result {
                    case .success(let items):
                        self.searchResults = items
                    case .failure:
                        self.searchResults = []
                    }
                }
            }
        }

        self.pendingSearchWorkItem = workItem
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.25, execute: workItem)
    }

    /// Sesli metin tek seferde geldiği için önceki programatik değişiklikten kalan bastırma aramayı yutmamalı.
    func applyVoiceSearchQuery(_ text: String) {
        suppressSearchQueryChange = false
        searchQuery = text
        performSearch()
    }

    func clearSearch() {
        // Android (SearchBarComponent onDispose): arama kutusu kapanınca/temizlenince
        // tId akışı biter; sonraki arama yeni bir tId ile başlar.
        SearchTransactions.clearActive(.phone)
        suppressSearchQueryChange = true
        searchQuery = ""
        searchResults = []
        closeBrandLocations()
        isSearching = false
        loadSearchHistory()
    }

    func selectSearchResult(_ result: SearchResult, opensLocationSheet: Bool = true) {
        if result.isSearchCollection {
            showBrandLocations(for: result)
            return
        }

        suppressSearchQueryChange = true
        searchQuery = ""
        searchResults = []

        if result.searchSource == "coordinate" {
            applySelectedSearchResult(result, opensLocationSheet: opensLocationSheet)
            return
        }

        isSearching = true

        // Home/work keep their stored coordinate; the detail lookup can shift it.
        let isSavedPlace = searchPersistenceService.containsFavorite(result, kind: .home) ||
            searchPersistenceService.containsFavorite(result, kind: .work)
        let current = currentLocation
        gatewaySearchService.getDetail(
            item: result,
            latitude: current?.latitude,
            longitude: current?.longitude
        ) { [weak self] detailResult in
            DispatchQueue.main.async {
                guard let self else { return }
                self.isSearching = false

                switch detailResult {
                case .success(let detail):
                    var resolved = detail?.item ?? result
                    if isSavedPlace {
                        resolved.coordinate = result.coordinate
                    }
                    guard resolved.hasValidCoordinates else {
                        self.errorMessage = String(localized: "Seçilen adres için konum alınamadı.", bundle: LanguageChangeHelper.bundle)
                        return
                    }
                    self.applySelectedSearchResult(resolved, opensLocationSheet: opensLocationSheet)

                case .failure(let error):
                    guard result.hasValidCoordinates else {
                        self.errorMessage = error.localizedDescription
                        return
                    }
                    self.applySelectedSearchResult(result, opensLocationSheet: opensLocationSheet)
                }
            }
        }
    }

    func selectBrandLocation(_ result: SearchResult) {
        suppressSearchQueryChange = true
        searchQuery = ""
        searchResults = []
        isSearching = false
        closeBrandLocations()
        applySelectedSearchResult(result)
    }

    func showBrandLocations(for result: SearchResult) {
        closeBrandLocations()
        selectedBrandResult = result
        isShowingBrandLocations = true
        isSearching = false
        let transactionId = result.searchTransactionId ?? SearchTransactions.standalone()
        let sessionId = UUID()
        let current = currentLocation
        let viewportWkt = buildBrandViewportSearchWkt()
        brandLocationSessionId = sessionId
        fetchBrandLocationPage = { [weak self] offset in
            guard let self else { return }
            isLoadingBrandLocations = true
            gatewaySearchService.searchCollectionLocations(
                for: result,
                latitude: current?.latitude,
                longitude: current?.longitude,
                wkt: viewportWkt,
                offset: offset,
                transactionId: transactionId
            ) { [weak self] response in
                DispatchQueue.main.async {
                    guard let self, self.brandLocationSessionId == sessionId else { return }
                    self.isLoadingBrandLocations = false
                    switch response {
                    case .success(let page):
                        self.brandLocationResults.append(contentsOf: page.items)
                        self.nextBrandLocationOffset = page.nextOffset
                    case .failure(let error):
                        self.errorMessage = error.localizedDescription
                    }
                }
            }
        }
        loadMoreBrandLocations()
    }

    @Published private(set) var nextBrandLocationOffset: Int?
    private var brandLocationSessionId: UUID?
    private var fetchBrandLocationPage: ((Int) -> Void)?

    func loadMoreBrandLocations() {
        guard !isLoadingBrandLocations else { return }
        fetchBrandLocationPage?(nextBrandLocationOffset ?? 0)
    }

    func closeBrandLocations() {
        brandLocationSessionId = nil
        fetchBrandLocationPage = nil
        nextBrandLocationOffset = nil
        isShowingBrandLocations = false
        isLoadingBrandLocations = false
        selectedBrandResult = nil
        brandLocationResults = []
    }

    func buildSearchViewportWkt() -> String? {
        guard let mapView,
              mapView.bounds.width > 0,
              mapView.bounds.height > 0,
              let projection = mapView.getOptions()?.getBaseProjection(),
              let focus = mapView.getFocusPos() else {
            return cachedSearchViewportWkt?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false
                ? cachedSearchViewportWkt
                : nil
        }

        let scale = UIScreen.main.scale
        let width = Float(mapView.bounds.width * scale)
        let height = Float(mapView.bounds.height * scale)
        let viewportKey = [
            String(width),
            String(height),
            String(mapView.getZoom()),
            String(mapView.getRotation()),
            String(focus.getX()),
            String(focus.getY())
        ].joined(separator: "_")

        if viewportKey == cachedSearchViewportKey,
           let cachedSearchViewportWkt,
           !cachedSearchViewportWkt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return cachedSearchViewportWkt
        }

        func wgs84(x: Float, y: Float) -> YBMapPos? {
            guard let mapPosition = mapView.screen(toMap: YBScreenPos(x: x, y: y)) else {
                return nil
            }
            return projection.toWgs84(mapPosition)
        }

        guard let topLeft = wgs84(x: 0, y: 0),
              let topRight = wgs84(x: width, y: 0),
              let bottomRight = wgs84(x: width, y: height),
              let bottomLeft = wgs84(x: 0, y: height) else {
            return nil
        }

        let minLongitude = min(
            Double(topLeft.getX()),
            Double(topRight.getX()),
            Double(bottomRight.getX()),
            Double(bottomLeft.getX())
        )
        let maxLongitude = max(
            Double(topLeft.getX()),
            Double(topRight.getX()),
            Double(bottomRight.getX()),
            Double(bottomLeft.getX())
        )
        let minLatitude = min(
            Double(topLeft.getY()),
            Double(topRight.getY()),
            Double(bottomRight.getY()),
            Double(bottomLeft.getY())
        )
        let maxLatitude = max(
            Double(topLeft.getY()),
            Double(topRight.getY()),
            Double(bottomRight.getY()),
            Double(bottomLeft.getY())
        )

        let wkt = "POLYGON((\(minLongitude) \(maxLatitude), \(maxLongitude) \(maxLatitude), \(maxLongitude) \(minLatitude), \(minLongitude) \(minLatitude), \(minLongitude) \(maxLatitude)))"
        cachedSearchViewportKey = viewportKey
        cachedSearchViewportWkt = wkt
        return wkt
    }

    func buildActiveRouteWkt() -> String? {
        guard SharedNavigationState.shared.isNavigating else { return nil }
        let points = SharedNavigationState.shared.routePoints
        guard points.count >= 2 else { return nil }
        let coordinates = points.map { "\($0.longitude) \($0.latitude)" }.joined(separator: ", ")
        return "LINESTRING(\(coordinates))"
    }

    private func buildBrandViewportSearchWkt() -> String? {
        guard let mapView,
              mapView.bounds.width > 0,
              mapView.bounds.height > 0,
              let projection = mapView.getOptions()?.getBaseProjection() else {
            return cachedSearchViewportWkt?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false
                ? cachedSearchViewportWkt
                : nil
        }

        let scale = UIScreen.main.scale
        let width = Float(mapView.bounds.width * scale)
        let height = Float(mapView.bounds.height * scale)

        func wgs84(x: Float, y: Float) -> YBMapPos? {
            guard let mapPosition = mapView.screen(toMap: YBScreenPos(x: x, y: y)) else {
                return nil
            }
            return projection.toWgs84(mapPosition)
        }

        guard let topLeft = wgs84(x: 0, y: 0),
              let topRight = wgs84(x: width, y: 0),
              let bottomRight = wgs84(x: width, y: height),
              let bottomLeft = wgs84(x: 0, y: height) else {
            return nil
        }

        let topLeftCoordinate = "\(topLeft.getX()) \(topLeft.getY())"
        let wkt = "POLYGON((\(topLeftCoordinate), \(topRight.getX()) \(topRight.getY()), \(bottomRight.getX()) \(bottomRight.getY()), \(bottomLeft.getX()) \(bottomLeft.getY()), \(topLeftCoordinate)))"
        cachedSearchViewportWkt = wkt
        return wkt
    }

    func deleteSearchHistoryItem(_ result: SearchResult) {
        gatewaySearchService.deleteHistoryItem(result) { [weak self] deletionResult in
            DispatchQueue.main.async {
                guard let self else { return }
                switch deletionResult {
                case .success:
                    self.searchPersistenceService.removeRecentSearch(result)
                    self.searchHistory.removeAll { $0.id == result.id }
                    if self.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        self.loadSearchHistory()
                    }
                case .failure(let error):
                    self.errorMessage = error.localizedDescription
                }
            }
        }
    }

    private func applySelectedSearchResult(_ result: SearchResult, opensLocationSheet: Bool = true) {
        searchPersistenceService.saveRecentSearch(result)

        if navigationState == .navigating {
            guard isRouteSearchPresented else { return }
            isRouteSearchPresented = false
            let subtitle = result.address?.trimmingCharacters(in: .whitespaces)
            openRouteStopConfirmation(
                name: result.name,
                subtitle: subtitle == result.name ? nil : subtitle,
                coordinate: result.coordinate
            )
            loadSearchHistory()
            return
        }

        if let target = pendingStopSelection {
            pendingStopSelection = nil
            isAddingStop = false
            isStopSearchPresented = false
            applyStopSearchSelection(target, result: result)
            loadSearchHistory()
            return
        }

        // Rota aksiyonu konum sheet'inden seçilir.
        if opensLocationSheet {
            openLocationSheet(for: result, source: .search)
            closeBrandLocations()
            loadSearchHistory()
            return
        }

        clearIntermediateStops()
        addDestinationMarker(at: result.coordinate)
        focusOn(coordinate: result.coordinate, zoom: Constants.Map.closeZoom)
        selectedDestination = result.coordinate
        destinationName = result.name
        destinationStopId = UUID()
        selectedPOI = result
        isStartFromCurrentLocation = true
        startPointName = ""
        startPointCoordinate = nil
        routeResult = nil
        applyDefaultRouteTypeFromSettings()
        isRouteSheetPresented = true
        closeBrandLocations()
        loadSearchHistory()
    }

    // MARK: - From/To Search Detail Flow

    func beginSearchDetailFlow() {
        isSearchDetailFlowActive = true
        lastEditedFromToField = .origin
        loadSearchHistory()
    }

    func endSearchDetailFlow(clearingText: Bool = true) {
        fromToSearchTask?.cancel()
        fromToSearchTask = nil
        fromToSuggestions = []
        isFromToSuggestionListVisible = false
        isFromToFieldFocused = false
        isFromToSearching = false
        isSearchDetailFlowActive = false
        if clearingText {
            searchTextOrigin = ""
            searchTextDestination = ""
            fromToStartAddress = nil
            fromToEndAddress = nil
        }
    }

    func onFromToFieldFocused(_ field: RouteFromToField) {
        lastEditedFromToField = field
    }

    func onFromToTextChanged(_ text: String, field: RouteFromToField) {
        if isProgrammaticFromToTextUpdate {
            switch field {
            case .origin: searchTextOrigin = text
            case .destination: searchTextDestination = text
            }
            return
        }
        lastEditedFromToField = field
        switch field {
        case .origin: searchTextOrigin = text
        case .destination: searchTextDestination = text
        }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.count < 2 {
            fromToSearchTask?.cancel()
            fromToSearchTask = nil
            fromToSuggestions = []
            isFromToSuggestionListVisible = false
            isFromToSearching = false
            return
        }
        isFromToSuggestionListVisible = true
        scheduleFromToSearch(query: trimmed)
    }

    private func withProgrammaticFromToTextUpdate(_ block: () -> Void) {
        isProgrammaticFromToTextUpdate = true
        block()
        DispatchQueue.main.async { [weak self] in
            self?.isProgrammaticFromToTextUpdate = false
        }
    }

    func selectFromToSuggestion(_ result: SearchResult) {
        fromToSearchTask?.cancel()
        fromToSearchTask = nil
        isFromToSearching = false
        fromToSuggestions = []
        isFromToSuggestionListVisible = false

        withProgrammaticFromToTextUpdate {
            switch lastEditedFromToField {
            case .origin:
                searchTextOrigin = result.name
                fromToStartAddress = result
            case .destination:
                searchTextDestination = result.name
                fromToEndAddress = result
            }
        }

        tryTriggerFromToRoute()
    }

    func selectHistoryItemAsDestination(_ result: SearchResult) {
        fromToSearchTask?.cancel()
        fromToSearchTask = nil
        isFromToSearching = false
        fromToSuggestions = []
        isFromToSuggestionListVisible = false

        withProgrammaticFromToTextUpdate {
            searchTextDestination = result.name
            fromToEndAddress = result

            if fromToStartAddress == nil, let current = locationManager.currentLocation {
                let placeholder = SearchResult(
                    name: String(localized: "Konumum", bundle: LanguageChangeHelper.bundle),
                    address: nil,
                    coordinate: current.coordinate,
                    type: "current_location",
                    searchSource: "current_location"
                )
                searchTextOrigin = String(localized: "Konumum", bundle: LanguageChangeHelper.bundle)
                fromToStartAddress = placeholder
            }
        }

        lastEditedFromToField = .destination
        tryTriggerFromToRoute()
    }

    private func applyBlueDotVariantForCurrentRouteType() {
        setBlueDotVariant(.walk)
    }

    func useCurrentLocationAsOrigin() {
        guard let current = locationManager.currentLocation else {
            errorMessage = String(localized: "Geçerli konum alınamadı", bundle: LanguageChangeHelper.bundle)
            return
        }
        let placeholder = SearchResult(
            name: String(localized: "Konumum", bundle: LanguageChangeHelper.bundle),
            address: nil,
            coordinate: current.coordinate,
            type: "current_location",
            searchSource: "current_location"
        )
        withProgrammaticFromToTextUpdate {
            searchTextOrigin = String(localized: "Konumum", bundle: LanguageChangeHelper.bundle)
            fromToStartAddress = placeholder
        }
        lastEditedFromToField = fromToEndAddress == nil ? .destination : .origin
        fromToSearchTask?.cancel()
        fromToSearchTask = nil
        fromToSuggestions = []
        isFromToSuggestionListVisible = false
        tryTriggerFromToRoute()
    }

    func swapFromToAddresses() {
        let tmpText = searchTextOrigin
        let tmpAddr = fromToStartAddress
        withProgrammaticFromToTextUpdate {
            searchTextOrigin = searchTextDestination
            searchTextDestination = tmpText
        }
        fromToStartAddress = fromToEndAddress
        fromToEndAddress = tmpAddr
        tryTriggerFromToRoute()
    }

    func clearFromToField(_ field: RouteFromToField) {
        switch field {
        case .origin:
            searchTextOrigin = ""
            fromToStartAddress = nil
        case .destination:
            searchTextDestination = ""
            fromToEndAddress = nil
        }
        lastEditedFromToField = field
        fromToSearchTask?.cancel()
        fromToSearchTask = nil
        fromToSuggestions = []
        isFromToSuggestionListVisible = false
    }

    private func scheduleFromToSearch(query: String) {
        fromToSearchTask?.cancel()
        fromToSuggestions = []
        isFromToSearching = true
        let debounceNanos = fromToSearchDebounceNanos
        fromToSearchTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: debounceNanos)
            if Task.isCancelled { return }
            await self?.executeFromToSearch(query: query)
        }
    }

    @MainActor
    private func executeFromToSearch(query: String) async {
        let current = currentLocation
        let viewportWkt = buildSearchViewportWkt()
        let items: [SearchResult] = await withCheckedContinuation { continuation in
            gatewaySearchService.search(
                query: query,
                latitude: current?.latitude,
                longitude: current?.longitude,
                wkt: viewportWkt
            ) { result in
                switch result {
                case .success(let items): continuation.resume(returning: items)
                case .failure: continuation.resume(returning: [])
                }
            }
        }
        if Task.isCancelled { return }
        let activeText: String
        switch lastEditedFromToField {
        case .origin:
            activeText = searchTextOrigin.trimmingCharacters(in: .whitespacesAndNewlines)
        case .destination:
            activeText = searchTextDestination.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        guard activeText == query else { return }
        fromToSuggestions = items
        isFromToSearching = false
    }

    private func tryTriggerFromToRoute() {
        guard let origin = fromToStartAddress, let destination = fromToEndAddress else { return }
        guard destination.hasValidCoordinates else {
            errorMessage = String(localized: "Hedef için konum alınamadı.", bundle: LanguageChangeHelper.bundle)
            return
        }

        let originIsCurrentLocation = origin.searchSource == "current_location"
        if originIsCurrentLocation {
            startPointCoordinate = nil
            startPointName = ""
        } else {
            guard origin.hasValidCoordinates else {
                errorMessage = String(localized: "Başlangıç için konum alınamadı.", bundle: LanguageChangeHelper.bundle)
                return
            }
            startPointCoordinate = origin.coordinate
            startPointName = origin.name
        }

        clearIntermediateStops()
        isStartFromCurrentLocation = true
        selectedDestination = destination.coordinate
        destinationName = destination.name
        let newDestinationStopId = UUID()
        destinationStopId = newDestinationStopId
        selectedPOI = destination
        routeResult = nil
        applyDefaultRouteTypeFromSettings()
        addDestinationMarker(at: destination.coordinate)
        showDestinationPopup(at: destination.coordinate, title: destination.name, desc: destination.address ?? "")
        searchPersistenceService.saveRecentSearch(destination)
        loadSearchHistory()

        withProgrammaticFromToTextUpdate {
            searchTextOrigin = ""
            searchTextDestination = ""
        }
        fromToStartAddress = nil
        fromToEndAddress = nil
        fromToSuggestions = []
        isFromToSuggestionListVisible = false
        lastEditedFromToField = .origin

        isSearchDetailFlowActive = false
        isRouteSheetPresented = true

        autoRouteRequestedForDestination = newDestinationStopId
        calculatePlannedRoute()
    }

    // MARK: - Long press handler

    func handleLongPress(
        at coordinate: CLLocationCoordinate2D,
        onRouteReady: (() -> Void)? = nil,
        destinationName name: String? = nil,
        focusesDestination: Bool = true
    ) {
        // Favori seçerken uzun basma yalnızca pini taşır.
        if favoritePickingKind != nil {
            moveFavoritePickingPin(to: YBMapPos(x: coordinate.longitude, y: coordinate.latitude))
            return
        }

        if isAddingStop {
            let tempName = String(
                localized: "Ara Durak (\(String(format: "%.4f, %.4f", coordinate.latitude, coordinate.longitude)))",
                bundle: LanguageChangeHelper.bundle
            )
            let stop = RouteStop(name: tempName, coordinate: coordinate)
            intermediateStops.append(stop)
            onIntermediateStopsChanged()
            isAddingStop = false
            focusOn(coordinate: coordinate, zoom: Constants.Map.closeZoom)
            
            gatewaySearchService.reverseGeocode(
                longitude: coordinate.longitude,
                latitude: coordinate.latitude,
                withGeometry: true,
                bufferMeters: 200.0
            ) { [weak self] result in
                guard let self = self else { return }
                DispatchQueue.main.async {
                    if case .success(let detail) = result, let name = detail?.item.name {
                        if let index = self.intermediateStops.firstIndex(where: { $0.id == stop.id }) {
                            self.intermediateStops[index] = RouteStop(id: stop.id, name: name, coordinate: coordinate)
                            self.onIntermediateStopsChanged()
                        }
                    }
                }
            }
            return
        }

        clearIntermediateStops()
        addDestinationMarker(at: coordinate)
        let providedName = name?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false ? name : nil
        let tempName = providedName ?? String(
            localized: "Hedef (\(String(format: "%.4f, %.4f", coordinate.latitude, coordinate.longitude)))",
            bundle: LanguageChangeHelper.bundle
        )
        selectedDestination = coordinate
        destinationName = tempName
        destinationStopId = UUID()
        applyDefaultRouteTypeFromSettings()
        isRouteSheetPresented = onRouteReady == nil
        isStartFromCurrentLocation = true
        routeResult = nil
        if let onRouteReady {
            // No preview sheet to request the route on appear, so it is requested here.
            calculatePlannedRoute(onRouteReady: onRouteReady)
        } else if focusesDestination {
            focusOn(coordinate: coordinate, zoom: Constants.Map.closeZoom)
        } else {
            // Kamera yerinde kalır; yalnız takip kapatılır ki rota hesaplanırken kullanıcıya dönmesin.
            mapView?.setFollowBlueDot(false)
            stopFollowingUser()
        }

        guard providedName == nil else { return }
        gatewaySearchService.reverseGeocode(
            longitude: coordinate.longitude,
            latitude: coordinate.latitude,
            withGeometry: true,
            bufferMeters: 200.0
        ) { [weak self] result in
            guard let self = self,
                  let selected = self.selectedDestination,
                  selected.latitude == coordinate.latitude && selected.longitude == coordinate.longitude else { return }
            DispatchQueue.main.async {
                switch result {
                case .success(let detail):
                    if let name = detail?.item.name {
                        self.destinationName = name
                    }
                case .failure(let error):
                    print("Reverse geocoding error: \(error)")
                }
            }
        }
    }

    // MARK: - Routing
    private func plannedStartAndEnd() -> (CLLocationCoordinate2D, CLLocationCoordinate2D)? {
        guard let destination = selectedDestination ?? routeResult?.geometry.last else { return nil }

        let origin = startPointCoordinate
            ?? locationManager.currentLocation?.coordinate
            ?? CLLocationCoordinate2D(latitude: Constants.Location.defaultLatitude, longitude: Constants.Location.defaultLongitude)
        let start = isStartFromCurrentLocation ? origin : destination
        let end = isStartFromCurrentLocation ? destination : origin
        return (start, end)
    }

    var startPointDisplayName: String {
        let trimmed = startPointName.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? String(localized: "Konumum", bundle: LanguageChangeHelper.bundle) : trimmed
    }

    private var autoRouteRequestedForDestination: UUID?
    private var skipCarPlayPedestrianWarningForStopId: UUID?

    func shouldAutoCalculateRouteOnAppear() -> Bool {
        guard autoRouteRequestedForDestination != destinationStopId else { return false }
        autoRouteRequestedForDestination = destinationStopId
        return true
    }

    var destinationDisplayName: String {
        let trimmed = destinationName.trimmingCharacters(in: .whitespacesAndNewlines)
        if !trimmed.isEmpty { return trimmed }
        return selectedPOI?.name ?? ""
    }

    func calculateRoute(to destination: CLLocationCoordinate2D) {
        guard let current = locationManager.currentLocation else {
            errorMessage = String(localized: "Geçerli konum alınamadı", bundle: LanguageChangeHelper.bundle)
            return
        }

        navigationState = .calculating
        routingService.calculateRoutes(
            from: current.coordinate,
            to: destination,
            routeType: .car,
            locationSource: locationManager.gpsLocationSource,
            mapView: mapView
        ) { [weak self] result in
            guard let self = self else { return }
            switch result {
            case .success(let routes):
                self.applyRouteResults(routes)
                self.drawRoutes(
                    routes,
                    selectedIndex: 0,
                    usesNativeRouteLayer: self.mapView != nil,
                    sdkBundleLayers: self.routingService.previewBundleLayers
                )
                self.applyRoutePreviewCameraIfNeeded()
                self.navigationState = .idle
            case .failure(let error):
                self.clearRouteResults()
                self.clearRouteLayer()
                self.errorMessage = error.localizedDescription
                self.navigationState = .idle
                CrashlyticsReporter.setNavigationContext(
                    state: "error",
                    carPlayActive: isCarPlayActive
                )
                if !RoutingService.isSuppressedError(error) {
                    let nsError = error as NSError
                    let calcId = nsError.userInfo["calculation_id"] as? String ?? "?"
                    if nsError.domain == RoutingService.errorDomain {
                        CrashlyticsReporter.recordNonFatal(
                            "Phone route calculation failed [calcId:\(calcId)]: \(nsError.localizedDescription)",
                            errorCode: nsError.code,
                            endpointName: Constants.API.navigationGatewayBaseURL
                        )
                    } else {
                        CrashlyticsReporter.recordSDKException(
                            "Phone route calculation SDK exception [calcId:\(calcId)]: \(nsError.localizedDescription)",
                            errorCode: nsError.code,
                            originalDomain: nsError.domain,
                            endpointName: Constants.API.navigationGatewayBaseURL
                        )
                    }
                }
                Logger.log("PhoneMapViewModel: Route calculation failed.", level: .warning)
            }
        }
    }

    func calculatePlannedRoute(onRouteReady: (() -> Void)? = nil) {
        guard let (start, end) = plannedStartAndEnd() else {
            errorMessage = String(localized: "Başlangıç veya hedef bulunamadı", bundle: LanguageChangeHelper.bundle)
            return
        }

        let skipsCarPlayPedestrianWarning = skipCarPlayPedestrianWarningForStopId == destinationStopId
        skipCarPlayPedestrianWarningForStopId = nil
        if currentRouteType == .pedestrian, !skipsCarPlayPedestrianWarning {
            notifyCarPlayPedestrianNotSupportedIfNeeded()
        }

        navigationState = .calculating
        routingService.calculateRoutes(
            from: start,
            to: end,
            routeType: mapRouteType(from: currentRouteType),
            waypoints: plannedWaypoints(destination: end),
            locationSource: locationManager.gpsLocationSource,
            mapView: mapView,
            showAlternativeRoutes: onRouteReady == nil
        ) { [weak self] result in
            guard let self = self else { return }
            switch result {
            case .success(let routes):
                self.applyRouteResults(routes)
                self.drawRoutes(
                    routes,
                    selectedIndex: 0,
                    usesNativeRouteLayer: self.mapView != nil,
                    sdkBundleLayers: self.routingService.previewBundleLayers
                )
                if onRouteReady == nil {
                    self.applyRoutePreviewCameraIfNeeded()
                }
                self.updateIntermediateStopMarkers(self.intermediateStops)
                self.navigationState = .idle
                onRouteReady?()
            case .failure(let error):
                self.clearRouteResults()
                self.clearRouteLayer()
                self.errorMessage = error.localizedDescription
                self.navigationState = .idle
                CrashlyticsReporter.setNavigationContext(
                    state: "error",
                    carPlayActive: isCarPlayActive
                )
                if !RoutingService.isSuppressedError(error) {
                    let nsError = error as NSError
                    let calcId = nsError.userInfo["calculation_id"] as? String ?? "?"
                    if nsError.domain == RoutingService.errorDomain {
                        CrashlyticsReporter.recordNonFatal(
                            "Phone planned route calculation failed [calcId:\(calcId)]: \(nsError.localizedDescription)",
                            errorCode: nsError.code,
                            endpointName: Constants.API.navigationGatewayBaseURL
                        )
                    } else {
                        CrashlyticsReporter.recordSDKException(
                            "Phone planned route calculation SDK exception [calcId:\(calcId)]: \(nsError.localizedDescription)",
                            errorCode: nsError.code,
                            originalDomain: nsError.domain,
                            endpointName: Constants.API.navigationGatewayBaseURL
                        )
                    }
                }
                Logger.log("PhoneMapViewModel: Planned route calculation failed.", level: .warning)
            }
        }
    }

    private func applyRouteResults(_ routes: [RouteResult]) {
        routeResult = routes.first
        if let route = routes.first {
            updateRouteSummary(from: route)
            isRouteDisplayed = true
        }
    }


    private func clearRouteResults() {
        routeResult = nil
    }

    private func updateRouteSummary(from route: RouteResult) {
        totalTimeText = RoutingService.formatDuration(route.duration)
        routeTrafficLevel = route.isPedestrian ? .unknown : route.trafficLevel
        totalDistanceText = RoutingService.formatDistance(route.distance)
        arrivalTimeText = RoutingService.formatArrivalTime(after: route.duration)

        if let fuelUsed = route.fuelUsed, fuelUsed > 0 {
            totalFuelConsumptionText = String(format: "%.1f L", fuelUsed)
            fuelTypeText = FuelType(rawValue: SettingsManager.shared.fuelType)?.displayName ?? ""
        } else {
            totalFuelConsumptionText = ""
            fuelTypeText = ""
        }

        if Constants.API.useGatewayNavigation {
            routePriceText = routingService.previewTollPriceText
            isRoutePriceEnabled = !routePriceText.isEmpty
        } else if route.price > 0 {
            routePriceText = RoutingService.formatPrice(route.price)
            isRoutePriceEnabled = true
        } else {
            routePriceText = ""
            isRoutePriceEnabled = false
        }
    }

    private func clearRouteSummary() {
        totalTimeText = ""
        routeTrafficLevel = .unknown
        totalDistanceText = ""
        arrivalTimeText = ""
        totalFuelConsumptionText = ""
        fuelTypeText = ""
        routePriceText = ""
        isRoutePriceEnabled = false
        isRouteDisplayed = false
    }

    private func setupRouteSelectionHandling() {
        onRouteSelectionChanged = { [weak self] index, route in
            guard let self else { return }
            self.routingService.selectPreparedRoute(at: index)
            self.routeResult = route
            self.updateRouteSummary(from: route)
        }
    }

    // MARK: - Intermediate Stops (Waypoints / Ara Durak)

    private func plannedWaypoints(destination: CLLocationCoordinate2D?) -> [CLLocationCoordinate2D] {
        return intermediateStops.compactMap { stop -> CLLocationCoordinate2D? in
            let c = stop.coordinate
            let isNotEmpty = c.latitude != 0.0 || c.longitude != 0.0
            let isNotCompleted = !completedIntermediateStopIds.contains(stop.id)
            let isNotDestination = destination == nil ||
                !(abs(c.latitude - destination!.latitude) < 1e-6 && abs(c.longitude - destination!.longitude) < 1e-6)
            return (isNotEmpty && isNotCompleted && isNotDestination) ? c : nil
        }
    }

    func beginAddingStop() {
        guard canAddMoreStops else { return }
        presentStopSearch(target: .addStop)
    }

    func beginEditingStop(_ stop: RouteStop) {
        presentStopSearch(target: .editStop(stop.id))
    }

    func beginEditingDestination() {
        presentStopSearch(target: .editDestination)
    }

    func beginEditingStart() {
        presentStopSearch(target: .editStart)
    }

    /// Ana arama açılınca bekleyen durak hedefini temizler (normal hedef seçimi durak sanılmasın).
    func startHomeSearch() {
        pendingStopSelection = nil
        cacheCurrentSearchViewport()
    }

    private func presentStopSearch(target: StopSearchTarget) {
        pendingStopSelection = target
        cacheCurrentSearchViewport()
        clearSearch()
        isStopSearchPresented = true
    }

    private func cacheCurrentSearchViewport() {
        _ = buildSearchViewportWkt()
    }

    private func applyStopSearchSelection(_ target: StopSearchTarget, result: SearchResult) {
        switch target {
        case .addStop:
            guard canAddMoreStops else { return }
            addIntermediateStop(name: result.name, coordinate: result.coordinate)

        case .editStop(let id):
            if let index = intermediateStops.firstIndex(where: { $0.id == id }) {
                intermediateStops[index] = RouteStop(id: id, name: result.name, coordinate: result.coordinate)
                onIntermediateStopsChanged()
            } else {
                addIntermediateStop(name: result.name, coordinate: result.coordinate)
            }

        case .editDestination:
            selectedPOI = result
            destinationName = result.name
            selectedDestination = result.coordinate
            addDestinationMarker(at: result.coordinate)
            focusOn(coordinate: result.coordinate, zoom: Constants.Map.closeZoom)
            onIntermediateStopsChanged()

        case .editStart:
            startPointName = result.name
            startPointCoordinate = result.coordinate
            if selectedDestination != nil {
                calculatePlannedRoute()
            }
        }
    }

    func addIntermediateStop(name: String, coordinate: CLLocationCoordinate2D) {
        intermediateStops.append(RouteStop(name: name, coordinate: coordinate))
        onIntermediateStopsChanged()
    }

    func removeIntermediateStop(at offsets: IndexSet) {
        intermediateStops.remove(atOffsets: offsets)
        onIntermediateStopsChanged()
    }

    func removeIntermediateStop(_ stop: RouteStop) {
        intermediateStops.removeAll { $0.id == stop.id }
        onIntermediateStopsChanged()
    }

    func promoteStopToDestination(_ stop: RouteStop) {
        guard let index = intermediateStops.firstIndex(where: { $0.id == stop.id }) else { return }
        let promoted = intermediateStops.remove(at: index)

        destinationStopId = promoted.id
        destinationName = promoted.name
        selectedDestination = promoted.coordinate
        selectedPOI = nil
        addDestinationMarker(at: promoted.coordinate)
        onIntermediateStopsChanged()
    }

    func moveIntermediateStop(from source: IndexSet, to destination: Int) {
        intermediateStops.move(fromOffsets: source, toOffset: destination)
        onIntermediateStopsChanged()
    }

    var combinedStops: [RouteStop] {
        var list = intermediateStops
        if let dest = selectedDestination {
            let name = destinationName.isEmpty ? String(localized: "Varış", bundle: LanguageChangeHelper.bundle) : destinationName
            list.append(RouteStop(id: destinationStopId, name: name, coordinate: dest))
        }
        return list
    }

    private func applyCombinedStops(_ combined: [RouteStop]) {
        guard let last = combined.last else { return }
        destinationStopId = last.id
        destinationName = last.name
        selectedDestination = last.coordinate
        intermediateStops = Array(combined.dropLast())
        addDestinationMarker(at: last.coordinate)
        updateIntermediateStopMarkers(intermediateStops)
    }

    func moveCombinedStopLive(fromId: UUID, toId: UUID) {
        var combined = combinedStops
        guard let from = combined.firstIndex(where: { $0.id == fromId }),
              let to = combined.firstIndex(where: { $0.id == toId }),
              from != to else { return }
        let target = to > from ? to + 1 : to
        combined.move(fromOffsets: IndexSet(integer: from), toOffset: target)
        applyCombinedStops(combined)
    }

    func finishStopReorder() {
        onIntermediateStopsChanged()
    }

    func clearIntermediateStops() {
        intermediateStops.removeAll()
        completedIntermediateStopIds.removeAll()
        snappedIntermediateStopPositions.removeAll()
        clearIntermediateStopMarkers()
    }

    private func onIntermediateStopsChanged() {
        updateIntermediateStopMarkers(intermediateStops)
        if isRouteSheetPresented && selectedDestination != nil {
            calculatePlannedRoute()
        }
    }

    // MARK: - Navigasyon sırasında ara durak (Android MapPoiLogic)

    private func isPendingIntermediateStop(_ stop: RouteStop) -> Bool {
        !completedIntermediateStopIds.contains(stop.id)
    }

    var lastPendingIntermediateStopIndex: Int? {
        intermediateStops.lastIndex(where: isPendingIntermediateStop)
    }

    private var lastStopRestartAt: Date = .distantPast

    private func snapIntermediateStopsToRoute(_ routePoints: [YBMapPos]) {
        snappedIntermediateStopPositions = intermediateStops.map { stop in
            let stopLocation = CLLocation(latitude: stop.coordinate.latitude, longitude: stop.coordinate.longitude)
            var minDistance = Double.greatestFiniteMagnitude
            var snapped = stop.coordinate
            for point in routePoints {
                let distance = stopLocation.distance(from: CLLocation(latitude: point.getY(), longitude: point.getX()))
                if distance < minDistance {
                    minDistance = distance
                    snapped = CLLocationCoordinate2D(latitude: point.getY(), longitude: point.getX())
                }
            }
            return snapped
        }
    }

    private func checkAndCompleteIntermediateStops(_ command: YBNavigationCommand) {
        guard let currentLocation = locationManager.currentLocation else { return }
        let snappedStops = snappedIntermediateStopPositions
        guard !snappedStops.isEmpty, snappedStops.count == intermediateStops.count else { return }
        // Rota tipi SDK komutundan okunur; araç/kamyon (ROUTETYPE_CAR) 50 m'de kalır.
        let reachedThreshold = command.getRouteType() == .ROUTETYPE_PEDESTRIAN
            ? Constants.Navigation.pedestrianIntermediateStopReachedThresholdMeters
            : Constants.Navigation.intermediateStopReachedThresholdMeters

        for (index, stop) in intermediateStops.enumerated() {
            guard !completedIntermediateStopIds.contains(stop.id) else { continue }
            let snapped = snappedStops[index]
            guard snapped.latitude != 0.0 || snapped.longitude != 0.0 else { continue }
            let distance = currentLocation.distance(from: CLLocation(latitude: snapped.latitude, longitude: snapped.longitude))
            if distance <= reachedThreshold {
                completedIntermediateStopIds.insert(stop.id)
                updateIntermediateStopMarkers(intermediateStops)
                showRouteStopToast("Ara durak \(index + 1) tamamlandı (\(Int(distance))m)")
            }
        }
    }

    private func restartNavigationWithoutCompletedStops() {
        guard !completedIntermediateStopIds.isEmpty,
              Date().timeIntervalSince(lastStopRestartAt) >= 3 else { return }
        restartNavigationWithCurrentStops { [weak self] _, _ in
            self?.resumeSimulationAfterRecalculationIfNeeded()
        }
    }

    func searchRouteCategory(_ category: POICategory) {
        startPOICategorySearch(category) { [weak self] results in
            guard let self else { return }
            if results.isEmpty {
                if self.routeNavSheet == .poiResults {
                    self.routePoiResults = []
                    self.routeNavSheet = .none
                }
                self.showRouteStopToast(
                    String(localized: "\(category.displayName) Yakınlarda Bulunmamaktadır.", bundle: LanguageChangeHelper.bundle),
                    long: true
                )
            } else {
                self.routePoiResults = results
                self.routeNavSheet = .poiResults
                self.isRouteSearchPresented = false
            }
        }
    }

    func closeRoutePoiResults() {
        clearPOIMarkers()
        routePoiResults = []
        routeNavSheet = .none
        if navigationState == .navigating {
            centerMarker()
        }
    }

    func openRouteStopConfirmation(name: String, subtitle: String?, coordinate: CLLocationCoordinate2D) {
        guard navigationState == .navigating else { return }
        let returnSheet: RouteNavSheet = routeNavSheet == .poiResults ? .poiResults : .none
        pendingRouteStop = PendingRouteStop(
            name: name,
            subtitle: subtitle,
            coordinate: coordinate,
            returnSheet: returnSheet
        )
        pendingRouteStopCoordinate = coordinate
        updateIntermediateStopMarkers(intermediateStops)
        focusOn(coordinate: coordinate, zoom: 16)
        routeNavSheet = .stopConfirm
    }

    func dismissPendingRouteStop() {
        pendingRouteStop = nil
        if pendingRouteStopCoordinate != nil {
            pendingRouteStopCoordinate = nil
            updateIntermediateStopMarkers(intermediateStops)
        }
    }

    func cancelRouteStopConfirmation() {
        let pending = pendingRouteStop
        dismissPendingRouteStop()
        if pending?.returnSheet == .poiResults && !routePoiResults.isEmpty {
            routeNavSheet = .poiResults
        } else {
            routeNavSheet = .none
            if navigationState == .navigating {
                centerMarker()
            }
        }
    }

    func requestMapPoiStop(name: String, coordinate: CLLocationCoordinate2D) {
        DispatchQueue.main.async { [weak self] in
            guard let self, self.navigationState == .navigating else { return }
            self.poiStopConfirmation = SearchResult(name: name, address: nil, coordinate: coordinate)
        }
    }

    func addMapPoiAsRouteStop(_ poi: SearchResult) {
        poiStopConfirmation = nil
        let poiName = poi.poiadi?.trimmingCharacters(in: .whitespaces) ?? ""
        dismissPendingRouteStop()
        clearPOIMarkers()
        routePoiResults = []
        routeNavSheet = .none
        addIntermediateStopDuringNavigation(name: poiName.isEmpty ? poi.name : poiName, coordinate: poi.coordinate)
    }

    func confirmRouteStop() {
        guard let pending = pendingRouteStop else { return }
        dismissPendingRouteStop()
        clearPOIMarkers()
        routePoiResults = []
        routeNavSheet = .none
        addIntermediateStopDuringNavigation(name: pending.name, coordinate: pending.coordinate)
    }

    func addIntermediateStopDuringNavigation(
        name: String,
        coordinate: CLLocationCoordinate2D
    ) {
        guard navigationState == .navigating else { return }

        let isDuplicate = intermediateStops.contains {
            isPendingIntermediateStop($0) &&
                abs($0.coordinate.longitude - coordinate.longitude) < 1e-6 &&
                abs($0.coordinate.latitude - coordinate.latitude) < 1e-6
        }
        if isDuplicate {
            showRouteStopToast(String(localized: "Bu yer zaten ara durak olarak ekli", bundle: LanguageChangeHelper.bundle))
            return
        }
        if intermediateStops.filter(isPendingIntermediateStop).count >= maxIntermediateStops {
            showRouteStopToast(String(
                localized: "En fazla \(maxIntermediateStops) ara durak eklenebilir",
                bundle: LanguageChangeHelper.bundle
            ))
            return
        }

        let previousStops = intermediateStops
        let trimmedName = name.trimmingCharacters(in: .whitespaces)
        let stopName = trimmedName.isEmpty
            ? String(localized: "Bilinmeyen", bundle: LanguageChangeHelper.bundle)
            : trimmedName
        intermediateStops.append(RouteStop(name: stopName, coordinate: coordinate))

        restartWithCurrentStopsOrRollback(
            previousStops: previousStops,
            successMessage: String(localized: "\(stopName) ara durak olarak eklendi", bundle: LanguageChangeHelper.bundle),
            failureMessage: String(localized: "Ara durak eklenemedi, mevcut rota ile devam ediliyor", bundle: LanguageChangeHelper.bundle)
        )
    }

    func removeLastIntermediateStopDuringNavigation() {
        guard navigationState == .navigating, let index = lastPendingIntermediateStopIndex else { return }

        let previousStops = intermediateStops
        let trimmedName = intermediateStops[index].name.trimmingCharacters(in: .whitespaces)
        let stopName = trimmedName.isEmpty
            ? String(localized: "Bilinmeyen", bundle: LanguageChangeHelper.bundle)
            : trimmedName
        intermediateStops.remove(at: index)

        restartWithCurrentStopsOrRollback(
            previousStops: previousStops,
            successMessage: String(localized: "\(stopName) rotadan kaldırıldı", bundle: LanguageChangeHelper.bundle),
            failureMessage: String(localized: "Ara durak kaldırılamadı, mevcut rota ile devam ediliyor", bundle: LanguageChangeHelper.bundle)
        )
    }

    private func restartWithCurrentStopsOrRollback(
        previousStops: [RouteStop],
        successMessage: String,
        failureMessage: String
    ) {
        let queued = restartNavigationWithCurrentStops { [weak self] restarted, routeInfo in
            guard let self else { return }
            if restarted {
                if let routeInfo {
                    self.updateRemainingFromRouteProgress(routeInfo)
                }
                self.updateIntermediateStopMarkers(self.intermediateStops)
                self.showRouteStopToast(successMessage)
            } else {
                self.intermediateStops = previousStops
                self.restartNavigationWithCurrentStops { [weak self] _, routeInfo in
                    guard let self else { return }
                    if let routeInfo {
                        self.updateRemainingFromRouteProgress(routeInfo)
                    }
                    self.updateIntermediateStopMarkers(self.intermediateStops)
                }
                self.showRouteStopToast(failureMessage, long: true)
            }
        }
        if !queued {
            intermediateStops = previousStops
            showRouteStopToast(failureMessage, long: true)
        }
    }

    @discardableResult
    private func restartNavigationWithCurrentStops(onFinished: @escaping (Bool, RouteProgressRemainingInfo?) -> Void) -> Bool {
        let start: CLLocationCoordinate2D
        if let shifted = getSnappedCoordinate(),
           shifted.getX().isFinite, shifted.getY().isFinite,
           shifted.getX() != 0.0 || shifted.getY() != 0.0 {
            start = CLLocationCoordinate2D(latitude: shifted.getY(), longitude: shifted.getX())
        } else if let current = locationManager.currentLocation?.coordinate {
            start = current
        } else {
            return false
        }
        let queued = navigationService.restartNavigationWithCurrentStops(
            from: start,
            waypoints: plannedWaypoints(destination: selectedDestination),
            onFinished: onFinished
        )
        if queued {
            lastStopRestartAt = Date()
        }
        return queued
    }

    private func resetRouteStopFlow() {
        isRouteSearchPresented = false
        poiStopConfirmation = nil
        routeNavSheet = .none
        routePoiResults = []
        pendingRouteStop = nil
        pendingRouteStopCoordinate = nil
        completedIntermediateStopIds.removeAll()
        snappedIntermediateStopPositions.removeAll()
    }

    /// Başlangıç ve hedefi yer değiştirir (Android: `swapFromToAddresses`).
    func toggleRouteDirection() {
        guard let destination = selectedDestination else { return }

        let oldStartCoordinate = startPointCoordinate ?? locationManager.currentLocation?.coordinate
        guard let oldStartCoordinate else { return }
        let oldStartName = startPointDisplayName
        let oldDestinationName = destinationDisplayName

        startPointCoordinate = destination
        startPointName = oldDestinationName

        selectedDestination = oldStartCoordinate
        destinationName = oldStartName
        selectedPOI = nil
        destinationStopId = UUID()

        addDestinationMarker(at: oldStartCoordinate)

        if isRouteSheetPresented {
            calculatePlannedRoute()
        }
    }

    /// Ulaşım türü değişince yeni türle yeniden hesaplar.
    /// - Debounce (200ms): hızlıca 2-3 tab'a bastığında yalnız son seçim çalışır.
    /// - RoutingService içinde stale response filter otomatik.
    /// - **Eski route ve layer YENİ ROTA GELENE KADAR temizlenmez** → sheet flicker/kasma yok.
    ///   Sheet üzerinde inline "hesaplanıyor" state gösterilir. Yeni route gelince
    ///   `applyRouteResults` + `drawRoutes` mevcut rota üzerine yazar.
    func onRouteTypeChanged() {
        if SettingsManager.shared.routeType != currentRouteType.rawValue {
            SettingsManager.shared.routeType = currentRouteType.rawValue
        }

        // Debounce actual route recalculation
        routeTypeChangeWorkItem?.cancel()
        let workItem = DispatchWorkItem { [weak self] in
            guard let self = self,
                  self.isRouteSheetPresented,
                  self.selectedDestination != nil else { return }
            self.calculatePlannedRoute()
        }
        routeTypeChangeWorkItem = workItem
        DispatchQueue.main.asyncAfter(
            deadline: .now() + .milliseconds(routeTypeChangeDebounceMs),
            execute: workItem
        )
    }

    // MARK: - Navigation
    func startNavigation() {
        Logger.log("PhoneMapViewModel: startNavigation() tetiklendi.", level: .info)
        guard let route = routeResult,
              let destination = route.geometry.last else {
            Logger.log("PhoneMapViewModel: Rota yok, navigasyon başlatılamadı.", level: .warning)
            errorMessage = String(localized: "Navigasyon için rota hesaplanmadı", bundle: LanguageChangeHelper.bundle)
            return
        }
        
        guard let current = locationManager.currentLocation else {
            Logger.log("PhoneMapViewModel: Mevcut konum yok, navigasyon başlatılamadı.", level: .warning)
            errorMessage = String(localized: "Mevcut konum alınamadı, lütfen konum izni kontrolü yapın", bundle: LanguageChangeHelper.bundle)
            return
        }

        // Clear POI markers when starting navigation (from list or map)
        clearPOIMarkers()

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

        // Check if CarPlay is connected.
        // Android Auto (6c8fd12f): yaya rotası araç ekranına devredilmez, telefonda kalır.
        if CarPlaySceneDelegate.isCarPlayConnected, routeType != .pedestrian {
            // CarPlay is connected - start navigation ONLY on CarPlay
            // Phone will show manifest, not map navigation
            startNavigationOnCarPlayOnly(destination: destination)
        } else {
            notifyCarPlayPedestrianNotSupportedIfNeeded()

            // CarPlay is NOT connected - start navigation on phone normally
            // Ensure manifest is not visible when starting phone navigation
            isManifestVisible = false
            SharedNavigationState.shared.showManifestOnPhone = false

            guard let mapView = mapView else {
                errorMessage = String(localized: "Harita yüklenemedi, lütfen uygulamayı yeniden başlatın", bundle: LanguageChangeHelper.bundle)
                return
            }

            guard let gps = locationManager.gpsLocationSource else {
                errorMessage = String(localized: "Konum servisleri kullanılamıyor", bundle: LanguageChangeHelper.bundle)
                return
            }

            let waypoints = plannedWaypoints(destination: destination)
            if let preparedRoute = routingService.takePreparedNavigationRoute(
                from: current.coordinate,
                to: destination,
                routeType: routeType,
                waypoints: waypoints
            ) {
                // Yeni oturum: bitiş temizliği yeniden çalışabilsin.
                didRunNavigationStopCleanup = false
                mapService.markNavigationBaseMapDirty()
                navigationService.startNavigation(
                    mapView: mapView,
                    preparedRoute: preparedRoute,
                    currentCoordinate: current.coordinate,
                    preferredRouteIndex: selectedRouteIndex,
                    rebuildRoute: { [weak self] route, mapView in
                        self?.routingService.rebuildPreparedRouteForNavigation(route, mapView: mapView)
                    }
                )
            } else {
                Logger.log(
                    "Preview oturumu bulunamadı veya rota girdileri değişti; rota yeniden hesaplanacak.",
                    level: .warning
                )
                // Yeni oturum: bitiş temizliği yeniden çalışabilsin.
                didRunNavigationStopCleanup = false
                mapService.markNavigationBaseMapDirty()
                navigationService.startNavigation(
                    mapView: mapView,
                    from: current.coordinate,
                    to: destination,
                    routeType: routeType,
                    waypoints: waypoints,
                    locationSource: gps,
                    preferredRouteIndex: selectedRouteIndex
                )
            }
        }
    }

    func startNavigationFromPlanner() {
        guard let (start, end) = plannedStartAndEnd() else {
            errorMessage = String(localized: "Başlangıç veya hedef konumu belirlenmemiş", bundle: LanguageChangeHelper.bundle)
            return
        }

        navigationState = .calculating
        isRouteSheetPresented = false
        mapInteractionManager.isRoutePreviewActive = false

        let chosenIndex = selectedRouteIndex

        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            self.clearPOIMarkers()

            if CarPlaySceneDelegate.isCarPlayConnected, self.currentRouteType != .pedestrian {
                self.startNavigationOnCarPlayOnly(destination: end)
            } else {
                self.notifyCarPlayPedestrianNotSupportedIfNeeded()
                self.startNavigationOnPhone(from: start, to: end, preferredRouteIndex: chosenIndex)
            }
        }
    }

    private func notifyCarPlayPedestrianNotSupportedIfNeeded() {
        guard CarPlaySceneDelegate.isCarPlayConnected else { return }
        Logger.log(
            "Telefonda yaya rotası; CarPlay'de mod uyarısı gösteriliyor.",
            level: .info
        )
        NotificationCenter.default.post(
            name: CarPlayMapViewModel.pedestrianNotSupportedNotification,
            object: nil
        )
    }

    private func returnToRoutePreviewFromCarPlay(carPlayDestination: CLLocationCoordinate2D?) {
        Logger.log("CarPlay yaya uyarısı: telefon rota önizlemesine dönüyor.", level: .info)

        let isPhoneNavigationActive = navigationState == .navigating
            || (navigationState == .calculating && !isRouteSheetPresented)

        guard carPlayDestination != nil || isPhoneNavigationActive else { return }

        let phoneDestination = selectedDestination
        let phoneDestinationName = destinationName
        let phoneStops = intermediateStops

        if isPhoneNavigationActive {
            stopNavigation()
        }

        // onStateChanged(.idle) temizliğinden sonra çalışmalı.
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }

            if let carPlayDestination {
                self.isAddingStop = false
                self.startPointName = ""
                self.startPointCoordinate = nil
                self.handleLongPress(at: carPlayDestination)
                self.skipCarPlayPedestrianWarningForStopId = self.destinationStopId
                return
            }

            guard let phoneDestination else { return }
            self.intermediateStops = phoneStops
            self.updateIntermediateStopMarkers(phoneStops)
            self.addDestinationMarker(at: phoneDestination)
            self.selectedDestination = phoneDestination
            self.destinationName = phoneDestinationName
            self.destinationStopId = UUID()
            self.skipCarPlayPedestrianWarningForStopId = self.destinationStopId
            self.routeResult = nil
            self.applyDefaultRouteTypeFromSettings()
            self.isRouteSheetPresented = true
        }
    }

    /// Starts navigation on phone (when CarPlay is NOT connected)
    private func startNavigationOnPhone(from start: CLLocationCoordinate2D, to end: CLLocationCoordinate2D, preferredRouteIndex: Int = 0) {
        guard let mapView = mapView else {
            errorMessage = String(localized: "Harita yüklenemedi, lütfen uygulamayı yeniden başlatın", bundle: LanguageChangeHelper.bundle)
            return
        }
        
        guard let gps = locationManager.gpsLocationSource else {
            errorMessage = String(localized: "Konum servisleri kullanılamıyor, lütfen konum izinlerini kontrol edin", bundle: LanguageChangeHelper.bundle)
            return
        }
        
        // Ensure manifest is not visible when starting phone navigation
        isManifestVisible = false
        SharedNavigationState.shared.showManifestOnPhone = false
        
        // Clear POI markers when starting navigation
        clearPOIMarkers()
        
        let routeType = mapRouteType(from: currentRouteType)
        let waypoints = plannedWaypoints(destination: end)
        if let preparedRoute = routingService.takePreparedNavigationRoute(
            from: start,
            to: end,
            routeType: routeType,
            waypoints: waypoints
        ) {
            // Yeni oturum: bitiş temizliği yeniden çalışabilsin.
            didRunNavigationStopCleanup = false
            mapService.markNavigationBaseMapDirty()
            navigationService.startNavigation(
                mapView: mapView,
                preparedRoute: preparedRoute,
                currentCoordinate: start,
                preferredRouteIndex: preferredRouteIndex,
                rebuildRoute: { [weak self] route, mapView in
                    self?.routingService.rebuildPreparedRouteForNavigation(route, mapView: mapView)
                }
            )
        } else {
            Logger.log(
                "Preview oturumu bulunamadı veya rota girdileri değişti; rota yeniden hesaplanacak.",
                level: .warning
            )
            // Yeni oturum: bitiş temizliği yeniden çalışabilsin.
            didRunNavigationStopCleanup = false
            mapService.markNavigationBaseMapDirty()
            navigationService.startNavigation(
                mapView: mapView,
                from: start,
                to: end,
                routeType: routeType,
                waypoints: waypoints,
                locationSource: gps,
                preferredRouteIndex: preferredRouteIndex
            )
        }
    }

    /// Starts navigation ONLY on CarPlay (phone shows manifest, no phone navigation)
    /// If CarPlay is not connected, starts navigation on phone instead
    private func startNavigationOnCarPlayOnly(destination: CLLocationCoordinate2D) {
        // Clear POI markers when starting navigation (from list or map)
        clearPOIMarkers()
        
        // Check if CarPlay is still connected
        guard CarPlaySceneDelegate.isCarPlayConnected else {
            // CarPlay disconnected - start navigation on phone instead
            guard let mapView = mapView,
                  let gps = locationManager.gpsLocationSource,
                  let currentLocation = locationManager.currentLocation else {
                errorMessage = String(localized: "Harita yüklenemedi veya konum alınamadı", bundle: LanguageChangeHelper.bundle)
                return
            }
            
            // Set destination
            selectedDestination = destination
            
            // Start navigation on phone
            // Yeni oturum: bitiş temizliği yeniden çalışabilsin.
            didRunNavigationStopCleanup = false
            mapService.markNavigationBaseMapDirty()
            navigationService.startNavigation(
                mapView: mapView,
                from: currentLocation.coordinate,
                to: destination,
                routeType: mapRouteType(from: routeTypeFromSettings()),
                waypoints: plannedWaypoints(destination: destination),
                locationSource: gps
            )
            return
        }
        
        // CarPlay is connected - send navigation request to CarPlay
        NotificationCenter.default.post(
            name: NSNotification.Name("CarPlayNavigateToLocation"),
            object: nil,
            userInfo: [
                "coordinate": destination,
                "startNavigation": true,
                "source": "phone"
            ]
        )
        
        // Manifest visibility will be driven by SharedNavigationState when
        // CarPlay navigation actually starts. Showing it eagerly here causes
        // a brief hide/show flicker during the start pipeline.
    }
    
    /// Syncs navigation to CarPlay when started from phone (legacy - kept for compatibility)
    private func syncNavigationToCarPlay(destination: CLLocationCoordinate2D) {
        // Only sync if CarPlay is connected
        guard CarPlaySceneDelegate.isCarPlayConnected else { return }
        
        // Post notification to CarPlay to sync navigation
        NotificationCenter.default.post(
            name: NSNotification.Name("CarPlayNavigateToLocation"),
            object: nil,
            userInfo: [
                "coordinate": destination,
                "startNavigation": true,
                "source": "phone"
            ]
        )
    }
    
    // MARK: - Daha İyi Rota (telefon prompt'u)
    
    @MainActor
    func acceptBetterRoute() {
        resolveBetterRouteOffer(accept: true)
    }
    
    @MainActor
    func dismissBetterRoute() {
        resolveBetterRouteOffer(accept: false)
    }
    
    /// While CarPlay navigates the candidate belongs to CarPlayMapViewModel's NavigationService
    /// (Android Auto: navigationUsageAA), so the phone prompt's decision is forwarded there.
    @MainActor
    private func resolveBetterRouteOffer(accept: Bool) {
        let sharedState = SharedNavigationState.shared
        guard sharedState.betterRouteOffer != nil else { return }
        
        if navigationState != .navigating,
           sharedState.navigationSource == "carplay",
           CarPlaySceneDelegate.isCarPlayConnected {
            NotificationCenter.default.post(
                name: .carPlayBetterRouteDecision,
                object: nil,
                userInfo: ["accept": accept, "source": "phone"]
            )
            return
        }
        
        if accept {
            navigationService.acceptBetterRoute()
        } else {
            navigationService.dismissBetterRoute()
        }
    }
    
    /// Starts navigation from CarPlay selection (does NOT sync back to CarPlay to avoid loop)
    private func startNavigationFromCarPlay(to destination: CLLocationCoordinate2D) {
        // Ensure we're on main thread for all UI operations
        guard Thread.isMainThread else {
            DispatchQueue.main.async { [weak self] in
                self?.startNavigationFromCarPlay(to: destination)
            }
            return
        }
        
        // Check if mapView is available - if not, phone might be in background
        guard let mapView = mapView else {
            // Store destination for when user opens the app
            selectedDestination = destination
            return
        }
        
        guard let gps = locationManager.gpsLocationSource else {
            selectedDestination = destination
            return
        }
        
        guard let currentLocation = locationManager.currentLocation else {
            selectedDestination = destination
            return
        }
        
        // Stop any existing navigation first
        if navigationState == .navigating {
            navigationService.stopNavigation()
            clearNavigationUI()
            clearRouteLayer()
        }
        
        // Close route sheet if open
        isRouteSheetPresented = false
        
        // Clear POI markers when starting navigation from CarPlay
        clearPOIMarkers()
        
        // Set destination
        selectedDestination = destination
        
        // Add destination marker
        addDestinationMarker(at: destination)
        
        // First calculate route preview, then start navigation
        // This ensures proper route visualization before navigation begins
        navigationState = .calculating
        
        routingService.calculateRoute(
            from: currentLocation.coordinate,
            to: destination,
            routeType: mapRouteType(from: routeTypeFromSettings())
        ) { [weak self] result in
            guard let self = self else { return }
            
            DispatchQueue.main.async {
                switch result {
                case .success(let route):
                    self.routeResult = route
                    self.applyRoutePreviewCameraIfNeeded()
                    self.drawRoute(route)
                    
                    // Small delay to ensure route is drawn before starting navigation
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.3) { [weak self] in
                        guard let self = self,
                              let mapView = self.mapView,
                              let gps = self.locationManager.gpsLocationSource,
                              let currentLocation = self.locationManager.currentLocation else {
                            self?.navigationState = .idle
                            return
                        }
                        
                        // Clear preview route layer - navigation will draw its own
                        self.clearRouteLayer()
                        
                        // Start navigation
                        // Yeni oturum: bitiş temizliği yeniden çalışabilsin.
                        self.didRunNavigationStopCleanup = false
                        self.mapService.markNavigationBaseMapDirty()
                        self.navigationService.startNavigation(
                            mapView: mapView,
                            from: currentLocation.coordinate,
                            to: destination,
                            routeType: self.mapRouteType(from: self.routeTypeFromSettings()),
                            locationSource: gps
                        )
                    }
                    
                case .failure(let error):
                    if !RoutingService.isSuppressedError(error) {
                        let nsError = error as NSError
                        let calcId = nsError.userInfo["calculation_id"] as? String ?? "?"
                        CrashlyticsReporter.recordNonFatal(
                            "CarPlay sync route calculation failed [calcId:\(calcId)]: \(nsError.localizedDescription)",
                            errorCode: nsError.code,
                            endpointName: Constants.API.navigationGatewayBaseURL
                        )
                    }
                    self.navigationState = .idle
                    self.errorMessage = String(localized: "Tercihlerinize göre varış noktasına erişilemez", bundle: LanguageChangeHelper.bundle)
                }
            }
        }
    }
    
    private func setupEnhancedNavigationCallbacks() {
        // Enhanced callbacks to track navigation progress
        navigationService.onStateChanged = { [weak self] state in
            DispatchQueue.main.async {
                guard let self = self else { return }
                let previousState = self.navigationState
                self.navigationState = state
                if case .idle = state {} else {
                    // Yeni bir navigasyon oturumu: bitişteki temizlik yeniden çalışabilsin.
                    self.didRunNavigationStopCleanup = false
                    self.mapService.markNavigationBaseMapDirty()
                }
                if case .idle = state {
                    self.isDeviceOrientationFocused = false
                    self.isFollowingUser = false
                    self.mapInteractionManager.setUserFollowing(false)

                    // Android onNavigationStopped parity: the SDK can stop
                    // automatically at arrival, so clear both native-progress
                    // state and any app-owned preview/overlay route layer here.
                    // BlueDot katmanı ve proxy korunur; serbest sürüşe döner.
                    self.runNavigationStopCleanupIfNeeded()
                    // Clear destination marker when navigation stops
                    self.clearDestinationMarker()
                    self.selectedDestination = nil

                    if self.isHandingOffToCarPlay {
                        print("PhoneMapViewModel: Handoff to CarPlay - skipping SharedState clear")
                        self.isHandingOffToCarPlay = false
                    } else {
                        // Always hide manifest when navigation stops naturally (and not handing off)
                        self.isManifestVisible = false
                        
                        // Update SharedNavigationState when navigation stops
                        SharedNavigationState.shared.stopNavigation(source: "phone")
                    }
                }
                
                // Update traffic layer route state
                let isRouting = (state == .navigating)
                self.updateTrafficLayerRouteState(isRoutingStarted: isRouting)
                
                // Update SharedNavigationState when navigation starts
                if case .navigating = state, previousState != .navigating {
                    self.suppressProgrammaticMapMoveUntil = Date().addingTimeInterval(1.0)
                    self.isRouteOverviewActive = false
                    self.isFollowingUser = true
                    self.isDeviceOrientationFocused = true
                    self.mapInteractionManager.setUserFollowing(true)
                    self.mapInteractionManager.exitPanMode()
                    self.mapView?.setFollowBlueDot(
                        true,
                        zoom: Constants.Map.phoneNavigationStartZoom,
                        durationSeconds: Constants.Map.followBlueDotDuration
                    )

                    // Start speed timer for speed display
                    self.startSpeedTimer()

                    // Clear extraneous POI markers only on idle→navigating transition
                    self.clearPOIMarkers()

                    // Ensure manifest is not visible for phone navigation
                    self.isManifestVisible = false

                    if let destination = self.selectedDestination {
                        let destName = self.destinationName.isEmpty ? String(localized: "Hedef", bundle: LanguageChangeHelper.bundle) : self.destinationName
                        SharedNavigationState.shared.startNavigation(
                            source: "phone",
                            destination: destination,
                            destinationName: destName
                        )
                    }
                }
            }
        }
        
        navigationService.onCommandReceived = { [weak self] command in
            DispatchQueue.main.async {
                self?.handleNavCommand(command)
            }
        }

        navigationService.onRouteProgressReset = { [weak self] in
            guard let self else { return }
            self.navRemainingDistanceMeters = 0
            self.navRemainingDistanceText = nil
            self.navRemainingSeconds = 0
            self.navEtaText = nil
            self.navArrivalTimeText = nil
            self.navInitialDistanceMeters = 0
            SharedNavigationState.shared.resetProgress()
        }

        navigationService.onRouteProgressUpdated = { [weak self] info in
            guard let self else { return }
            self.updateRemainingFromRouteProgress(info)
            SharedNavigationState.shared.updateProgress(
                totalDistanceMeters: info.distanceMeters,
                remainingSeconds: info.durationSeconds,
                arrivalTimeString: self.navigationService.calculateArrivalTime(
                    remainingSeconds: info.durationSeconds
                )
            )
            if !self.isSimulationRunning {
                self.syncNavigationStatsToCarPlay()
            }
        }

        navigationService.onInstructionsLoaded = { [weak self] durations, texts, distances, icons in
            DispatchQueue.main.async {
                guard let self = self else { return }

                // Android parity: initial navigation values come from the selected SDK
                // route result; live updates are overwritten by command/route-progress.
                if !SettingsManager.shared.routeProgressRemainingInfoEnabled,
                   let route = self.routeResult {
                    self.navRemainingDistanceMeters = route.distance
                    self.navRemainingDistanceText = self.formatDistance(meters: route.distance)
                    self.setInitialDistanceIfNeeded(route.distance)
                    self.updateRemainingTime(durationSeconds: route.duration)
                }
                
                // Send initial stats to CarPlay immediately
                self.syncNavigationStatsToCarPlay()
                
                // Ensure marker layer is on top after navigation layer is added
                self.ensureMarkerLayerOnTop()
                
                // Build manifest instructions for SharedNavigationState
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

        navigationService.onRoutingPointsReady = { [weak self] routePoints in
            guard let self = self else { return }
            // Rota noktaları proxy'ye NavigationService (beginNavigation öncesi) ve
            // SDK bundle'ı (begin/recalculate) tarafından verilir. Burada tekrar
            // setRoutingPoints çağırmak ya da konumu elle beslemek proxy'nin rota
            // devrini sıfırlayıp son GPS örneğini ikinci kez işler (sıçrama).
            self.initializeLocationSnapProxy()
            if !self.isSimulationRunning {
                self.setBlueDotAnimationDuration(1.0)
            }
            self.attachSnapProxyListener()
            if let mapView = self.mapView {
                self.refreshSnapProxyCameraGeometry(for: mapView)
            } else {
                let screenWidth = Int(UIScreen.main.bounds.width * UIScreen.main.scale)
                let screenHeight = Int(UIScreen.main.bounds.height * UIScreen.main.scale)
                // Mesafe ekran oranından hesaplanır (Android: dikey 40 / yatay 25).
                self.setSnapProxyHeadingDistance(
                    screenWidth: screenWidth,
                    screenHeight: screenHeight
                )
            }

            var points: [YBMapPos] = []
            let count = Int(routePoints.size())
            points.reserveCapacity(count)
            for i in 0..<count {
                if let point = routePoints.get(Int32(i)) {
                    points.append(point)
                }
            }
            self.navigationResultPointsWgs84 = points
            self.snapIntermediateStopsToRoute(points)
            if !self.intermediateStops.isEmpty {
                self.updateIntermediateStopMarkers(self.intermediateStops)
            }

            if self.enableSnapDebugLogs {
                let firstText: String
                if let first = points.first {
                    firstText = String(format: "%.6f,%.6f", first.getY(), first.getX())
                } else {
                    firstText = "nil"
                }
                print("[SIM_SNAP][ROUTE_POINTS] count=\(points.count) first=\(firstText)")
            }
        }
        
        navigationService.onNavigationStarted = { [weak self] in
            guard let self = self else { return }

            DispatchQueue.main.async {
                self.currentCommandDistanceMeters = nil

                // Simulation applies its complete camera pose synchronously.
                // A delayed navigation-start callback must not reintroduce the
                // live 0.6s rotation/tilt animations and override that pose.
                if !self.isSimulationRunning,
                   let mapView = self.mapView,
                   let currentLocation = self.locationManager.currentLocation {
                    self.refreshSnapProxyCameraGeometry(for: mapView)
                    self.applyNavigationFocusOffsetIfNeeded(on: mapView)
                    if let snappedHeading = self.getSnappedHeading() {
                        self.updateMapRotation(heading: self.normalizedHeading(snappedHeading))
                    } else if currentLocation.course >= 0 {
                        self.updateMapRotation(heading: self.mapHeadingFromDeviceHeading(currentLocation.course))
                    }
                }

                self.navCommandDistance = nil
                self.navCommandText = "Navigasyon başlatıldı"
            }
        }
        

        
        navigationService.onNavigationWillRecalculate = { [weak self] in
            DispatchQueue.main.async {
                self?.applyRecalculationSnapDistance(true)
                self?.pauseSimulationForRecalculationIfNeeded()
                self?.navCommandDistance = nil
                self?.navCommandText = "Rota yeniden hesaplanıyor..."
                self?.restartNavigationWithoutCompletedStops()
            }
        }
        
        navigationService.onNavigationRecalculated = { [weak self] result in
            DispatchQueue.main.async {
                guard let self = self else { return }
                self.applyRecalculationSnapDistance(false)

                let wasBetterRouteAccept = self.navigationService.consumeBetterRouteTransition()

                self.navCommandDistance = nil
                self.navCommandText = "Rota güncellendi"

                if let result = result {
                    SharedNavigationState.shared.loadInstructionsFromResult(result)
                    if let routePoints = result.getPoints() {
                        self.snapIntermediateStopsToRoute((0..<Int(routePoints.size())).compactMap { routePoints.get(Int32($0)) })
                    }

                    // Yeni rotada ilerleme çizgisi sıfırdan başlasın
                    if !SettingsManager.shared.routeProgressRemainingInfoEnabled {
                        let total = Double(result.getTotalDistance())
                        if total.isFinite, total > 0 {
                            self.navRemainingDistanceMeters = total
                            self.navRemainingDistanceText = self.formatDistance(meters: total)
                        }
                    }
                    self.navInitialDistanceMeters = 0
                    self.navProgressEpoch += 1
                }

                if wasBetterRouteAccept {
                    self.restartSimulationForBetterRouteIfNeeded()
                } else {
                    self.resumeSimulationAfterRecalculationIfNeeded()
                }
            }
        }
        
        navigationService.onDestinationReached = { [weak self] in
            DispatchQueue.main.async {
                self?.handleDestinationReached()
            }
        }
    }
    
    /// Maps instruction text to SF Symbol icon name


    func stopNavigation() {
        Logger.log("PhoneMapViewModel: stopNavigation() tetiklendi. Mevcut durum: \(navigationState)", level: .info)
        let wasNavigating = navigationState == .navigating

        // Force navigation state to idle immediately for UI responsiveness
        self.navigationState = .idle
        
        // Stop simulation if running
        stopSimulation()

        // Stop speed timer
        stopSpeedTimer()

        navigationService.stopNavigation()
        runNavigationStopCleanupIfNeeded()
        
        // Tilt'i varsayılana (düz görünüm) döndür ve takibi kapat.
        if let mapView = mapView {
            resetNavigationFocusOffsetIfNeeded(on: mapView)
            mapView.setTilt(Constants.Map.defaultTilt, durationSeconds: Constants.Map.rotationDuration)

            isFollowingUser = false
            isDeviceOrientationFocused = false
            mapInteractionManager.setUserFollowing(false)
        }
        
        // Clear destination marker ONLY if we were actually navigating
        if wasNavigating {
            clearDestinationMarker()
            clearIntermediateStops()
            selectedDestination = nil
            destinationName = ""
            isRouteSheetPresented = false
            isManifestVisible = false

            // Notify CarPlay that navigation stopped (if it was active)
            syncNavigationStopToCarPlay()
            
            // Update SharedNavigationState
            SharedNavigationState.shared.stopNavigation(source: "phone")
        }
        
        // Ensure manifest is ALWAYS hidden when stopping navigation
        self.isManifestVisible = false
        SharedNavigationState.shared.showManifestOnPhone = false
    }
    
    // MARK: - Manifest Visibility
    
    /// Shows the navigation manifest view
    func showManifest() {
        guard navigationState == .navigating else { return }
        isManifestVisible = true
        SharedNavigationState.shared.showManifestOnPhone = true
    }
    
    /// Hides the navigation manifest view
    func hideManifest() {
        isManifestVisible = false
        SharedNavigationState.shared.showManifestOnPhone = false
    }
    
    /// Toggles the navigation manifest visibility
    func toggleManifest() {
        if isManifestVisible {
            hideManifest()
        } else {
            showManifest()
        }
    }
    
    /// Syncs navigation stop to CarPlay
    private func syncNavigationStopToCarPlay() {
        NotificationCenter.default.post(
            name: NSNotification.Name("CarPlayStopNavigation"),
            object: nil,
            userInfo: ["source": "phone"]
        )
    }
    
    /// Syncs navigation stats (ETA, distance, time) to CarPlay in real-time
    /// - Parameter commandDistance: Optional distance to next command (for maneuver display)
    private func syncNavigationStatsToCarPlay(commandDistance: Double? = nil) {
        guard navigationState == .navigating else { return }
        
        // Get current stats
        var totalRemainingDistance: Double = 0
        var remainingTime: TimeInterval = 0
        var commandDistanceMeters: Double = 0
        
        // Komuttan gelen son değerler (Android ile aynı kaynak)
        totalRemainingDistance = navRemainingDistanceMeters
        remainingTime = navRemainingSeconds

        // Use command distance if provided (distance to next maneuver)
        if let cmdDist = commandDistance {
            commandDistanceMeters = cmdDist
        }

        // Send notification to CarPlay with stats
        NotificationCenter.default.post(
            name: NSNotification.Name("NavigationStatsUpdated"),
            object: nil,
            userInfo: [
                "source": "phone",
                "totalRemainingDistance": totalRemainingDistance,  // meters (total to destination)
                "commandDistance": commandDistanceMeters,          // meters (to next maneuver)
                "remainingTime": remainingTime,                    // seconds
                "distanceText": navRemainingDistanceText ?? "",
                "etaText": navEtaText ?? "",
                "arrivalTimeText": navArrivalTimeText ?? "",       // varış zamanı (örn: "15:18")
                "timestamp": Date().timeIntervalSince1970
            ]
        )
    }

    private func handleNavCommand(_ command: YBNavigationCommand) {
        // Android (YolbilNavigationUsage.onLocationChanged -> setDynamicManifestText):
        // manevra mesafesi = distanceToCommand, kalan mesafe = totalDistanceToCommand,
        // kalan süre = remainingTimeInSec, varış saati = şimdi + kalan süre.
        // Android her alanı yalnızca değiştiğinde yazar; burada da aynısı yapılır.
        let distanceMeters = Self.safeManeuverDistanceMeters(
            Double(command.getDistanceToCommand())) ?? 0
        currentCommandDistanceMeters = Double(distanceMeters)
        checkAndCompleteIntermediateStops(command)
        let stopItems = buildIntermediateStopStatusItems(command)
        if intermediateStopStatusItems != stopItems {
            intermediateStopStatusItems = stopItems
        }
        navCommandText = nil
        let commandDistanceText = distanceMeters > 0 ? formatDistance(meters: Double(distanceMeters)) : String(localized: "Şimdi", bundle: LanguageChangeHelper.bundle)
        if navCommandDistance != commandDistanceText {
            navCommandDistance = commandDistanceText
        }

        // Check if destination reached
        if isDestinationReachedCommand(command) {
            handleDestinationReached()
            return
        }
        
        if let remainingInfo = navigationService.resolveRemainingRouteInfo(command: command) {
            updateRemainingFromRouteProgress(remainingInfo)
        }
        
        // Sync command distance to CarPlay (for maneuver display)
        if !isSimulationRunning {
            syncNavigationStatsToCarPlay(commandDistance: Double(distanceMeters))
        }
    }

    private func buildIntermediateStopStatusItems(_ command: YBNavigationCommand) -> [IntermediateStopStatusItem] {
        let stops = intermediateStops
        guard !stops.isEmpty else { return [] }

        var items: [IntermediateStopStatusItem] = []
        for (waypointIndex, stop) in stops.enumerated() {
            if completedIntermediateStopIds.contains(stop.id) { continue }
            var distance: Double?
            var seconds: Int32?
            try? YBExceptionWrapper.catchException {
                distance = command.getDistanceToWaypointIndex(Int32(waypointIndex))
                seconds = command.getRemainingTimeToWaypointIndex(inSec: Int32(waypointIndex))
            }
            let distanceText = distance.flatMap { $0.isFinite && $0 >= 0 ? formatWaypointDistance($0) : nil } ?? "-"
            let timeText = seconds.flatMap { $0 >= 0 ? formatWaypointTime(Int($0)) : nil } ?? "-"
            let stopName = stop.name.trimmingCharacters(in: .whitespaces)
            items.append(IntermediateStopStatusItem(
                order: waypointIndex + 1,
                name: stopName.isEmpty ? "Ara Durak \(waypointIndex + 1)" : stopName,
                distanceText: distanceText,
                timeText: timeText,
                isActive: items.isEmpty
            ))
        }
        return items
    }

    private func formatWaypointDistance(_ distanceMeters: Double) -> String {
        if distanceMeters < 1000 {
            let rounded = max(Int(distanceMeters / 10) * 10, 10)
            return "\(rounded) m"
        }
        let km = distanceMeters / 1000
        return km < 10 ? String(format: "%.1f km", km) : "\(Int(km)) km"
    }

    private func formatWaypointTime(_ seconds: Int) -> String {
        if seconds <= 0 { return "0 dk" }
        let totalMinutes = Int(ceil(Double(seconds) / 60))
        if totalMinutes < 60 { return "\(totalMinutes) dk" }
        let hour = totalMinutes / 60
        let minute = totalMinutes % 60
        return minute == 0 ? "\(hour) s" : "\(hour) s \(minute) dk"
    }

    private func updateRemainingFromRouteProgress(_ info: RouteProgressRemainingInfo) {
        navRemainingDistanceMeters = info.distanceMeters
        navRemainingDistanceText = formatDistance(meters: info.distanceMeters)
        if info.distanceMeters > 0 {
            setInitialDistanceIfNeeded(info.distanceMeters)
        }

        updateRemainingTime(durationSeconds: info.durationSeconds)
    }

    private func updateRemainingTime(durationSeconds: Double) {
        let remainingSeconds = durationSeconds.isFinite && durationSeconds > 0 ? durationSeconds : 0
        navRemainingSeconds = remainingSeconds

        let remainingTimeText = remainingSeconds > 0 ? formatRemainingTime(seconds: remainingSeconds) : String(localized: "Şimdi", bundle: LanguageChangeHelper.bundle)
        if navEtaText != remainingTimeText {
            navEtaText = remainingTimeText
        }

        let arrivalTimeText = formatArrivalTime(remainingSeconds: remainingSeconds)
        if navArrivalTimeText != arrivalTimeText {
            navArrivalTimeText = arrivalTimeText
        }
    }

    private func setInitialDistanceIfNeeded(_ meters: Double) {
        guard navInitialDistanceMeters == 0 else { return }
        navInitialDistanceMeters = max(1, meters)
    }
    
    /// Formats distance for display - uses km for >= 1000m, meters for < 1000m
    /// Android parity:
    /// - < 1000m: floor to nearest 10m
    /// - 1km..<10km: single decimal, drop trailing .0
    /// - >= 10km: integer km
    private func formatDistance(meters: Double) -> String {
        guard meters.isFinite, meters > 0 else {
            return ""
        }

        if meters < 1000 {
            let rounded = Int(meters / 10) * 10
            return rounded == 0 ? "" : "\(rounded) m"
        }

        if meters < 10_000 {
            let km = meters / 1000
            let formatter = NumberFormatter()
            formatter.numberStyle = .decimal
            formatter.minimumFractionDigits = 0
            formatter.maximumFractionDigits = 1
            return "\(formatter.string(from: NSNumber(value: km)) ?? String(format: "%.1f", km)) km"
        }

        return "\(Int(meters / 1000)) km"
    }

    /// Navigasyon bitişindeki ağır temizlik iki ayrı yoldan tetikleniyor:
    /// kullanıcı "Navigasyonu bitir" dediğinde `stopNavigation()` içinden,
    /// SDK hedefe varıp kendi durduğunda ise `.idle` callback'inden. İkisi de
    /// aynı işi yaptığı için (SDK bundle'larını durdurma, altlık stilini geri
    /// yükleme, rota/GL katmanlarını sökme) bitişte bu iş art arda iki kez
    /// çalışıyor ve ana thread'i kilitleyip gözle görülür bir donma
    /// yaratıyordu. Bir oturumda yalnızca bir kez çalışsın.
    private func runNavigationStopCleanupIfNeeded() {
        guard !didRunNavigationStopCleanup else { return }
        didRunNavigationStopCleanup = true

        stopSimulation()
        stopSpeedTimer()
        detachSnapProxyListener()
        // Android parity: yalnızca rota noktaları temizlenir; BlueDot proxy'de kalır.
        cleanupLocationSnapProxy()
        clearNavigationUI()
        resetRouteStopFlow()
        routeResult = nil
        navigationResultPointsWgs84 = []
        currentCommandDistanceMeters = nil
        // clearRoute(): rota katmanının yanı sıra SDK navigation bundle'ının
        // haritaya kendi eklediği katmanları da söker (discardPreparedNavigationRoute).
        // Yalnızca clearRouteLayer() çağrılırsa bundle katmanları haritada asılı kalır;
        // alternatif rota balonları ve çizim artıkları ekranda kalıyordu.
        clearRoute()
    }

    private func clearNavigationUI() {
        navCommandText = nil
        navCommandRoadText = nil
        navCommandDistance = nil
        navRemainingDistanceText = nil
        navRemainingDistanceMeters = 0
        navInitialDistanceMeters = 0
        navProgressEpoch = 0
        navEtaText = nil
        navArrivalTimeText = nil
        navCommandIconName = nil
        navNextCommandIconName = nil
        navRemainingSeconds = 0
        intermediateStopStatusItems = []
    }
    
    // MARK: - Android formatlayıcıları (MapManifestLogic.setDynamicManifestText)

    /// Android: totalTime < 3600 -> "ceil(dk) dk", değilse "s dk"
    private func formatRemainingTime(seconds: Double) -> String {
        guard seconds.isFinite, seconds > 0 else { return String(localized: "\(0) dk", bundle: LanguageChangeHelper.bundle) }
        if seconds < 3600 {
            return String(localized: "\(Int(ceil(seconds / 60.0))) dk", bundle: LanguageChangeHelper.bundle)
        }
        let totalMinutesCeil = Int(ceil(seconds / 60.0))
        return String(localized: "\(totalMinutesCeil / 60) s \(totalMinutesCeil % 60) dk", bundle: LanguageChangeHelper.bundle)
    }

    /// Android: LocalTime.now().plusSeconds(totalTime)
    private func formatArrivalTime(remainingSeconds: Double) -> String {
        let seconds = remainingSeconds.isFinite && remainingSeconds > 0 ? remainingSeconds : 0
        let formatter = DateFormatter()
        formatter.dateFormat = "HH:mm"
        return formatter.string(from: Date().addingTimeInterval(seconds))
    }

    private func handleDestinationReached() {
        navCommandDistance = nil
        navCommandText = "Rota tamamlandı. Hedefinize ulaştınız."
        navCommandIconName = "checkmark"
        
        // Note: SDK already provides voice guidance for arrival, no need for extra announcement

        // NavigationService owns the delayed stop. Keeping lifecycle ownership
        // in one place prevents duplicate stop calls and duplicate callbacks.
    }

    func clearRoute() {
        routingService.discardPreparedNavigationRoute()
        clearRouteResults()
        clearRouteSummary()
        clearRouteLayer()
    }

    // Note: clearRouteLayer() is inherited from BaseMapViewModel

    // MARK: - Map controls
    override func zoomIn() {
        guard let mapView = mapView else { return }
        mapView.setFollowBlueDot(false)
        stopFollowingUser()
        mapService.zoomIn(mapView, animated: true)
    }

    override func zoomOut() {
        guard let mapView = mapView else { return }
        mapView.setFollowBlueDot(false)
        stopFollowingUser()
        mapService.zoomOut(mapView, animated: true)
    }

    override func centerOnCurrentLocation() {
        guard let mapView = mapView else { return }
        let now = Date()
        if let animationUntil = centerOnCurrentLocationAnimationUntil,
           animationUntil > now {
            return
        }
        centerOnCurrentLocationAnimationUntil = now.addingTimeInterval(0.55)
        suppressProgrammaticMapMoveUntil = Date().addingTimeInterval(1.0)
        isFollowingUser = true
        // This method configures native follow explicitly below. Updating the
        // published state without synchronizing prevents a second follow call.
        updateDeviceOrientationFocusState(true, synchronizeFollowBlueDot: false)
        mapInteractionManager.setUserFollowing(true)
        mapInteractionManager.exitPanMode()
        let location = locationManager.currentLocation ?? CLLocation(
            latitude: Constants.Location.defaultLatitude,
            longitude: Constants.Location.defaultLongitude
        )
        if navigationState == .navigating {
            refreshSnapProxyCameraGeometry(for: mapView)
            applyNavigationFocusOffsetIfNeeded(on: mapView)
            // Android parity: refocus uses a temporary 19/45 camera. The next
            // location update applies the distance-based navigation profile.
            mapView.setFollowBlueDot(
                true,
                zoom: Constants.Map.phoneNavigationRefocusZoom,
                durationSeconds: Constants.Map.followBlueDotDuration
            )
            applyCurrentNavigationRotation(using: location)
            mapView.setTilt(Constants.Map.phoneNavigationRefocusTilt, durationSeconds: 0.3)
        } else {
            // 1f33902a/ae722b1a intent: normalize the free-drive viewport before
            // starting a single camera transition.
            resetNavigationFocusOffsetIfNeeded(on: mapView)
            mapView.setFollowBlueDot(
                true,
                zoom: Constants.Map.trackingZoom,
                durationSeconds: Constants.Map.animationDuration
            )
        }
    }

    override func centerMarker() {
        guard let mapView = mapView else { return }
        let now = Date()
        if let animationUntil = centerMarkerAnimationUntil,
           animationUntil > now {
            return
        }
        centerMarkerAnimationUntil = now.addingTimeInterval(1.05)
        suppressProgrammaticMapMoveUntil = Date().addingTimeInterval(1.0)
        isRouteOverviewActive = false
        isFollowingUser = true
        updateDeviceOrientationFocusState(true, synchronizeFollowBlueDot: false)
        mapInteractionManager.setUserFollowing(true)
        mapInteractionManager.exitPanMode()

        let location = locationManager.currentLocation ?? CLLocation(
            latitude: Constants.Location.defaultLatitude,
            longitude: Constants.Location.defaultLongitude
        )
        if navigationState == .navigating {
            refreshSnapProxyCameraGeometry(for: mapView)
            applyNavigationFocusOffsetIfNeeded(on: mapView)
            // Android parity: refocus uses a temporary 19/45 camera. The next
            // location update applies the distance-based navigation profile.
            mapView.setFollowBlueDot(
                true,
                zoom: Constants.Map.phoneNavigationRefocusZoom,
                durationSeconds: Constants.Map.followBlueDotDuration
            )
            applyCurrentNavigationRotation(using: location)
            mapView.setTilt(Constants.Map.phoneNavigationRefocusTilt, durationSeconds: 0.3)
        } else {
            resetNavigationFocusOffsetIfNeeded(on: mapView)
            mapView.setFollowBlueDot(
                true,
                zoom: Constants.Map.trackingZoom,
                durationSeconds: Constants.Map.animationDuration
            )
        }
    }

    override func focusOn(coordinate: CLLocationCoordinate2D, zoom: Float? = nil) {
        guard let mapView = mapView else { return }
        mapView.setFollowBlueDot(false)
        stopFollowingUser()
        let location = CLLocation(latitude: coordinate.latitude, longitude: coordinate.longitude)
        mapService.setMapFocus(mapView, to: location, zoom: zoom ?? Constants.Map.closeZoom, animated: true)
    }

    func toggleRouteOverview() {
        if isRouteOverviewActive {
            isRouteOverviewActive = false
            centerMarker()
        } else {
            guard let mapView = mapView, let geometry = routeResult?.geometry, !geometry.isEmpty else {
                return
            }
            isRouteOverviewActive = true
            isFollowingUser = false
            isDeviceOrientationFocused = false
            mapInteractionManager.setUserFollowing(false)
            mapView.setRotation(0, durationSeconds: Constants.Map.routeOverviewCameraDuration - 0.05)
            mapView.setTilt(Constants.Map.routeOverviewTilt, durationSeconds: Constants.Map.routeOverviewCameraDuration - 0.05)

            fitGeometryOnMap(
                geometry,
                edgePadding: Constants.Map.routeOverviewEdgePadding,
                topPadding: Constants.Map.routeOverviewTopPadding,
                bottomPadding: Constants.Map.routeOverviewBottomPadding,
                durationSeconds: Constants.Map.routeOverviewCameraDuration
            )
        }
    }

    override func stopFollowingUser() {
        guard isFollowingUser || isDeviceOrientationFocused || !mapInteractionManager.isPanning else { return }
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            if self.isFollowingUser { self.isFollowingUser = false }
            if self.isDeviceOrientationFocused { self.isDeviceOrientationFocused = false }
            self.mapInteractionManager.enterPanMode()
        }
    }
    
    // MARK: - Current Location Property
    
    /// Returns the current location coordinate for POI search and other features
    var currentLocation: CLLocationCoordinate2D? {
        return locationManager.currentLocation?.coordinate
    }
    
    // MARK: - POI Markers

    /// Array to store POI marker IDs for cleanup
    private var poiMarkerIds: [String] = []

    @Published var isPOICategorySearching: Bool = false

    private let poiSearchService = SearchService()

    /// Android (b894076c + 87a83aff): rota yokken kategori aramasından önce harita
    /// 13. zoom seviyesine çekilir; arama alanı (WKT) bu görünümden üretilir.
    func prepareViewportForPOICategorySearch() {
        guard navigationState != .navigating, let mapView else { return }
        mapView.setZoom(13.0, durationSeconds: 0)
        cachedSearchViewportKey = nil
        cachedSearchViewportWkt = nil
    }

    /// Kategori araması başlatır. Nav aktifse rota koridorunda arar, aksi halde yakın çevrede.
    @Published private(set) var poiFilter: PoiFilterPreset?
    private var poiCategoryRequestID: UUID?

    func startPOICategorySearch(
        _ category: POICategory,
        filter: PoiFilterPreset? = nil,
        refreshResults: Bool = false,
        completion: (([SearchResult]) -> Void)? = nil
    ) {
        guard let currentLocation = locationManager.currentLocation?.coordinate ?? currentLocation else {
            Logger.log("[POI] Konum yok, arama iptal edildi.", level: .warning)
            errorMessage = String(localized: "Konum alınamadığı için POI araması yapılamadı.", bundle: LanguageChangeHelper.bundle)
            return
        }

        prepareViewportForPOICategorySearch()

        let wkt = activeRouteWkt
        Logger.log("[POI] startPOICategorySearch cat=\(category.rawValue) catId=\(category.catId) navState=\(navigationState) hasRouteWkt=\(wkt != nil)", level: .info)

        clearPOIMarkers(keepSession: refreshResults)
        poiFilter = filter
        selectedPOICategory = category
        isPOICategorySearching = true

        let requestID = UUID()
        poiCategoryRequestID = requestID
        let searchStartTime = Date()
        let minDisplayDuration: TimeInterval = 0.7

        let handleResult: (Result<[SearchResult], Error>) -> Void = { [weak self] result in
            DispatchQueue.main.async {
                guard let self else { return }

                let elapsed = Date().timeIntervalSince(searchStartTime)
                let remaining = max(0, minDisplayDuration - elapsed)

                DispatchQueue.main.asyncAfter(deadline: .now() + remaining) {
                    guard self.poiCategoryRequestID == requestID else { return }
                    self.isPOICategorySearching = false
                    if refreshResults && !self.isPOIResultsSheetPresented { return }

                    switch result {
                    case .success(let results):
                        Logger.log("[POI] Arama başarılı — \(results.count) sonuç geldi (cat=\(category.rawValue))", level: .info)
                        let sorted = results.sorted { ($0.distance ?? .infinity) < ($1.distance ?? .infinity) }
                        self.poiSearchResults = sorted
                        self.selectedPOICategory = category

                        DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) {
                            self.showPOIMarkers(sorted)
                        }
                        completion?(sorted)

                    case .failure(let error):
                        Logger.log("[POI] Arama hatası: \(error.localizedDescription)", level: .error, endpointName: Constants.API.searchAdvancedEndpoint)
                        self.poiSearchResults = []
                        if refreshResults {
                            self.errorMessage = error.localizedDescription
                        } else if let completion {
                            completion([])
                        } else {
                            self.errorMessage = error.localizedDescription
                        }
                    }
                }
            }
        }
        poiSearchService.fetchPoiResults(
            catId: category.catId,
            query: category.rawValue,
            near: currentLocation,
            viewportWkt: wkt == nil ? buildSearchViewportWkt() : nil,
            routeWkt: wkt,
            attributeFilters: filter.map { [$0.makeFilter()] } ?? [],
            completion: handleResult
        )
    }

    /// Shows POI markers on the map for the given search results
    func showPOIMarkers(_ results: [SearchResult]) {
        // Clear any existing POI markers first, but keep the session (list state) active
        clearPOIMarkers(keepSession: true)

        Logger.log("[POI] showPOIMarkers gelen=\(results.count) markerDataSource=\(markerDataSource != nil ? "OK" : "NIL") markerLayer=\(markerLayer != nil ? "OK" : "NIL")", level: .info)

        guard let markerDataSource = markerDataSource,
              let markerLayer = markerLayer else {
            Logger.log("[POI] markerDataSource veya markerLayer nil - marker eklenemedi.", level: .warning)
            return
        }
        
        // Setup listener if not already done
        if poiEventListener == nil {
            let listener = POIMarkerEventListener()
            listener?.viewModel = self
            markerLayer.setVectorElementEventListener(listener)
            self.poiEventListener = listener
        }
        
        if let mapView {
            setupPOILabelLayer(on: mapView)
        }
        poiLabelLayer?.setVectorElementEventListener(poiEventListener)
        syncPOILabelZoom()

        let limitedResults = Array(results.prefix(400))
        
        for result in limitedResults {
            guard result.hasValidCoordinates else { continue }
            
            // Create a unique ID for this marker
            let markerId = "poi_\(result.id.uuidString)"
            poiMarkerIds.append(markerId)
            poiMarkers[markerId] = result
            
            // Create POI marker with category-based styling
            let pos = YBMapPos(x: result.coordinate.longitude, y: result.coordinate.latitude)
            
            let markerBuilder = YBMarkerStyleBuilder()
            markerBuilder?.setSize(28) // Slightly larger
            
            // Use custom icon and color if available
            let iconName = result.iconName ?? "mappin.circle.fill"
            let colorHex = result.iconColorHex ?? "#FF0000" // Default red
            
            if let markerImage = createPOIMarkerImage(iconName: iconName, colorHex: colorHex) {
                if let bitmap = YBBitmapUtils.createBitmap(from: markerImage) {
                    markerBuilder?.setBitmap(bitmap)
                    
                    // Set anchor to middle for circle-style pins
                    markerBuilder?.setAnchorPointX(0.0)
                    markerBuilder?.setAnchorPointY(0.0)
                }
            }
            
            if let style = markerBuilder?.buildStyle(),
               let marker = YBMarker(pos: pos, style: style) {

                // Set metadata for identification on click
                let metaData = YBStringVariantMap()
                metaData?.set("id", x: YBVariant(string: markerId))
                metaData?.set("type", x: YBVariant(string: "poiDataMarker"))
                marker.setMetaData(metaData)

                markerDataSource.add(marker)
            }

            let poiTrimmed = result.poiadi?.trimmingCharacters(in: .whitespaces) ?? ""
            let name = !poiTrimmed.isEmpty ? poiTrimmed : result.name.trimmingCharacters(in: .whitespaces)
            if !name.isEmpty,
               let popupStyleBuilder = YBBalloonPopupStyleBuilder() {
                popupStyleBuilder.setCornerRadius(16)
                popupStyleBuilder.setTitleFontSize(12)
                popupStyleBuilder.setPlacementPriority(20)
                popupStyleBuilder.setVerticalOffset(24)
                popupStyleBuilder.setStrokeWidth(2)
                popupStyleBuilder.setStroke(YBColor(r: 96, g: 165, b: 250, a: 255))
                popupStyleBuilder.setLeftColor(YBColor(r: 239, g: 246, b: 255, a: 255))
                popupStyleBuilder.setRightColor(YBColor(r: 219, g: 234, b: 254, a: 255))

                if let popupStyle = popupStyleBuilder.buildStyle(),
                   let popup = YBBalloonPopup(pos: pos, style: popupStyle, title: name, desc: "") {
                    let popupMeta = YBStringVariantMap()
                    popupMeta?.set("id", x: YBVariant(string: markerId))
                    popupMeta?.set("type", x: YBVariant(string: "poiDataMarker"))
                    popup.setMetaData(popupMeta)
                    poiLabelDataSource?.add(popup)
                }
            }
        }

        if navigationState == .navigating {
            fitPOIsOnMap(limitedResults)
        } else {
            centerUserAbovePOISheet()
        }

        Logger.log("[POI] \(limitedResults.count) marker + label eklendi (nav=\(navigationState == .navigating))", level: .info)
    }
    
    /// Centers the blue dot in the map area above the POI sheet (medium state = 45% of the screen).
    private func centerUserAbovePOISheet() {
        guard let mapView,
              let coordinate = currentLocation,
              let projection = mapView.getOptions()?.getBaseProjection(),
              let userPos = projection.fromWgs84(YBMapPos(x: coordinate.longitude, y: coordinate.latitude)) else { return }

        let scale = UIScreen.main.scale
        let width = Float(mapView.bounds.width * scale)
        let height = Float(mapView.bounds.height * scale)
        let sheetHeight = Float(UIScreen.main.bounds.height * 0.45 * scale)
        guard let center = mapView.screen(toMap: YBScreenPos(x: width / 2, y: height / 2)),
              let shifted = mapView.screen(toMap: YBScreenPos(x: width / 2, y: height / 2 + sheetHeight / 2)) else { return }

        mapView.setFollowBlueDot(false)
        stopFollowingUser()
        let target = YBMapPos(
            x: userPos.getX() + shifted.getX() - center.getX(),
            y: userPos.getY() + shifted.getY() - center.getY()
        )
        mapView.setFocus(target, durationSeconds: Constants.Map.animationDuration)
    }

    /// Fits map viewport to show the POI results, with padding for the bottom overlay
    func fitPOIsOnMap(_ results: [SearchResult]) {
        guard let mapView = mapView,
              let projection = mapView.getOptions()?.getBaseProjection() else { return }
        
        let validResults = results.filter { $0.hasValidCoordinates }
        guard !validResults.isEmpty else { return }
        
        // Calculate bounds from POI coordinates
        var minX = Double.greatestFiniteMagnitude
        var minY = Double.greatestFiniteMagnitude
        var maxX = -Double.greatestFiniteMagnitude
        var maxY = -Double.greatestFiniteMagnitude
        
        for result in validResults {
            let wgs84Pos = YBMapPos(x: result.coordinate.longitude, y: result.coordinate.latitude)
            if let mapPos = projection.fromWgs84(wgs84Pos) {
                minX = min(minX, Double(mapPos.getX()))
                minY = min(minY, Double(mapPos.getY()))
                maxX = max(maxX, Double(mapPos.getX()))
                maxY = max(maxY, Double(mapPos.getY()))
            }
        }
        
        // Optionally include current location in the bounds to show relative position
        if let current = locationManager.currentLocation {
            let currentWgs84 = YBMapPos(x: current.coordinate.longitude, y: current.coordinate.latitude)
            if let currentPos = projection.fromWgs84(currentWgs84) {
                minX = min(minX, Double(currentPos.getX()))
                minY = min(minY, Double(currentPos.getY()))
                maxX = max(maxX, Double(currentPos.getX()))
                maxY = max(maxY, Double(currentPos.getY()))
            }
        }
        
        guard minX.isFinite, minY.isFinite, maxX.isFinite, maxY.isFinite else { return }
        
        let minPos = YBMapPos(x: minX, y: minY)
        let maxPos = YBMapPos(x: maxX, y: maxY)
        let bounds = YBMapBounds(min: minPos, max: maxPos)
        
        // Get screen bounds with padding for the bottom overlay
        let scale = UIScreen.main.scale
        let screenSize = UIScreen.main.bounds.size
        let widthPx = Double(screenSize.width * scale)
        let heightPx = Double(screenSize.height * scale)
        
        let sidePaddingPx = Double(40.0 * scale)
        let topPaddingPx = Double(100.0 * scale)
        
        // Bottom padding should account for the POI sheet at medium state (~45% height)
        // We use 55% to be safe and keep markers well above the sheet
        let bottomPaddingPx = Double(screenSize.height * 0.55 * scale)
        
        let minScreen = YBScreenPos(
            x: Float(max(0, sidePaddingPx)),
            y: Float(max(0, topPaddingPx))
        )
        let maxScreen = YBScreenPos(
            x: Float(max(0, widthPx - sidePaddingPx)),
            y: Float(max(0, heightPx - bottomPaddingPx))
        )
        let screenBounds = YBScreenBounds(min: minScreen, max: maxScreen)
        
        // Animate map to fit POI bounds
        mapView.move(toFit: bounds, screenBounds: screenBounds, integerZoom: true, durationSeconds: 0.8)
    }
    
    /// Clears all POI markers from the map
    /// - Parameter keepSession: If true, only clears map markers but keeps the results list and category state.
    func clearPOIMarkers(keepSession: Bool = false) {
        guard let markerDataSource = markerDataSource else { return }
        
        // Only clear if we have POI markers
        if !poiMarkerIds.isEmpty {
            let destCoord = selectedDestination
            let wasPOISelected = selectedPOI != nil
            
            markerDataSource.clear()
            poiLabelDataSource?.clear()
            poiMarkerIds.removeAll()
            poiMarkers.removeAll()
            
            if !keepSession {
                selectedPOI = nil
                poiSearchResults = []
                selectedPOICategory = nil
                isPOIResultsSheetPresented = false
            }
            
            // Re-add destination marker if it exists (user long pressed/searched/selected POI)
            if let coord = destCoord {
                addDestinationMarker(at: coord)
            }
            if !intermediateStops.isEmpty || pendingRouteStopCoordinate != nil {
                updateIntermediateStopMarkers(intermediateStops)
            }
            
            print("PhoneMapViewModel: Cleared POI markers (keepSession: \(keepSession))")
        }
    }
    
    /// Creates a pin image for POI markers
    private func createPOIMarkerImage(iconName: String, colorHex: String) -> UIImage? {
        let uiColor = UIColor(hexString: colorHex) ?? .systemRed
        let config = UIImage.SymbolConfiguration(pointSize: 28, weight: .medium)
        
        // Create the composite icon: a circle background with the symbol on top
        // This makes it look like a real map pin
        let size = CGSize(width: 40, height: 40)
        UIGraphicsBeginImageContextWithOptions(size, false, 0.0)
        defer { UIGraphicsEndImageContext() }
        
        guard let context = UIGraphicsGetCurrentContext() else { return nil }
        
        // 1. Draw circle background
        context.setFillColor(uiColor.cgColor)
        context.fillEllipse(in: CGRect(x: 2, y: 2, width: 36, height: 36))
        
        // 2. Draw white border
        context.setStrokeColor(UIColor.white.cgColor)
        context.setLineWidth(2.0)
        context.strokeEllipse(in: CGRect(x: 2, y: 2, width: 36, height: 36))
        
        // 3. Draw symbol
        let symbolImage: UIImage?
        if let systemImage = UIImage(systemName: iconName, withConfiguration: config) {
            symbolImage = systemImage
        } else {
            symbolImage = UIImage(named: iconName)
        }
        
        if let image = symbolImage {
            let tintedImage = image.withTintColor(.white, renderingMode: .alwaysOriginal)
            let maxSymbolSize: CGFloat = 20.0
            let originalSize = tintedImage.size
            let aspect = originalSize.width / originalSize.height
            let targetSize: CGSize
            if originalSize.width > originalSize.height {
                targetSize = CGSize(width: maxSymbolSize, height: maxSymbolSize / aspect)
            } else {
                targetSize = CGSize(width: maxSymbolSize * aspect, height: maxSymbolSize)
            }
            let origin = CGPoint(
                x: (size.width - targetSize.width) / 2,
                y: (size.height - targetSize.height) / 2
            )
            tintedImage.draw(in: CGRect(origin: origin, size: targetSize))
        }
        
        return UIGraphicsGetImageFromCurrentImageContext()
    }

    // MARK: - Mock GPS toggle (developer mode)
    func toggleDeveloperMode() {
        developerModeEnabled.toggle()
        developerVideoMode = false
        if developerModeEnabled {
            // Stop real sensors so only mock taps move the blue dot
            locationManager.setUsesMockGPSSource(true)
            locationManager.setCoreLocationActive(false)
            isFollowingUser = true
        } else {
            // Resume normal GPS tracking
            locationManager.setUsesMockGPSSource(isSimulationRunning)
            locationManager.setCoreLocationActive(true)
            locationManager.startTracking()
        }
        // Mock ve gerçek konum aynı GPSLocationSource'tan akar; BlueDot/proxy
        // yeniden kurulmaz.
    }

    func toggleDeveloperVideoMode() {
        guard developerModeEnabled else { return }
        developerVideoMode.toggle()
    }

    // MARK: - Vehicle assets
    func refreshDownloadedVehicleModels() {
        let models = vehicleDownloadManager.loadInstalledModels()
        updateDownloadedVehicleModels(models)
    }

    func downloadVehicleAssets(downloadUrl: String = Constants.API.vehicleDownloadURL) {
        if hasVehicleAssetsDownloaded {
            vehicleDownloadState = .success
            return
        }
        if vehicleDownloadState == .inProgress {
            return
        }

        vehicleDownloadState = .inProgress
        let vehicleDownloadManager = vehicleDownloadManager
        Task { @MainActor [weak self] in
            let result = await vehicleDownloadManager.downloadVehiclePackage(downloadUrl: downloadUrl)
            guard let self else { return }
            switch result {
            case .success(let models):
                self.updateDownloadedVehicleModels(models)
                self.vehicleDownloadState = .success
            case .failure(let error):
                self.vehicleDownloadState = .error(error.localizedDescription)
            }
        }
    }

    private func updateDownloadedVehicleModels(_ models: [VehicleModel]) {
        downloadedVehicleModels = models
        let hasAssets = !models.isEmpty
        hasVehicleAssetsDownloaded = hasAssets
        UserDefaults.standard.set(hasAssets, forKey: Self.vehicleAssetsPrefKey)
        if hasAssets {
            vehicleDownloadState = .success
        } else if vehicleDownloadState == .success {
            vehicleDownloadState = .idle
        }
    }

    /// Applies a mock location from a tapped map position (developer mode)
    func applyDeveloperMockLocation(mapPos: YBMapPos) {
        guard developerModeEnabled,
              let mapView = mapView,
              let projection = mapView.getOptions()?.getBaseProjection(),
              let wgs = projection.toWgs84(mapPos) else { return }

        let lat = Double(wgs.getY())
        let lon = Double(wgs.getX())
        let location = CLLocation(latitude: lat, longitude: lon)

        // Send mock to SDK and update UI
        locationManager.sendMockLocation(mapPos)
        locationManager.injectLocation(location)

        // SDK follow mode tracks the updated BlueDot position.
    }

    func closeRouteSheet() {
        isRouteSheetPresented = false
        isAddingStop = false

        // Only clear marker if not navigating
        if navigationState != .navigating {
            clearDestinationMarker()
            clearIntermediateStops()
            clearRoute()
            selectedDestination = nil
            destinationName = ""
            selectedPOI = nil
            clearPOIMarkers()
        }

        startPointName = ""
        startPointCoordinate = nil
        autoRouteRequestedForDestination = nil
        routePreviewTopCardBottom = 0
        routePreviewSheetHeight = 0
        mapInteractionManager.isRoutePreviewActive = false
    }
    
    private func mapRouteType(from routeType: RouteRequest.RouteType) -> RouteType {
        switch routeType {
        case .car: return .car
        case .truck: return .truck
        case .pedestrian: return .pedestrian
        }
    }

    private func requestRouteType(from routeType: RouteType) -> RouteRequest.RouteType {
        switch routeType {
        case .car: return .car
        case .truck: return .truck
        case .pedestrian: return .pedestrian
        }
    }

    /// Ayarlarda seçili varsayılan ulaşım türünü döndürür.
    
    private func routeTypeFromSettings() -> RouteRequest.RouteType {
        RouteRequest.RouteType(rawValue: SettingsManager.shared.routeType) ?? .car
    }

    
    private func applyDefaultRouteTypeFromSettings() {
        currentRouteType = routeTypeFromSettings()
    }
    
    // MARK: - CarPlay Synchronization
    
    /// Sets up bidirectional sync with CarPlay
    private func setupCarPlaySync() {
        // Remove any existing observers first
        if let observer = carPlayStopObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = navigationStatsObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = carPlayNavigateObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = carPlayConnectionObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = carPlayNavigationStateObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        if let observer = carPlayPedestrianPreviewObserver {
            NotificationCenter.default.removeObserver(observer)
        }

        carPlayPedestrianPreviewObserver = NotificationCenter.default.addObserver(
            forName: CarPlayMapViewModel.pedestrianReturnToPreviewNotification,
            object: nil,
            queue: .main
        ) { [weak self] notification in
            let destination = notification.userInfo?["coordinate"] as? CLLocationCoordinate2D
            self?.returnToRoutePreviewFromCarPlay(carPlayDestination: destination)
        }
        
        // Listen for CarPlay connection/disconnection events
        carPlayConnectionObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("CarPlayConnectionChanged"),
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self,
                  let userInfo = notification.userInfo,
                  let isConnected = userInfo["isConnected"] as? Bool else { return }
            
            if isConnected {
                self.onCarPlayConnected()
            } else {
                self.onCarPlayDisconnected()
            }
        }
        
        // CarPlay navigasyonu devraldığında telefon kendi rotasını hesaplamaz.
        // Bu yüzden navigationState .calculating'de takılı kalır ve "Rota
        // Hesaplanıyor..." overlay'i hiç kapanmaz. CarPlay durumu bildirdiğinde
        // telefonun kendi durumunu serbest bırak; ekranı SharedNavigationState sürüyor.
        carPlayNavigationStateObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("CarPlayNavigationStateChanged"),
            object: nil,
            queue: .main
        ) { [weak self] _ in
            guard let self = self, self.navigationState == .calculating else { return }
            self.navigationState = .idle
        }
        
        // Listen for CarPlay navigation start events (when user selects address in CarPlay)
        carPlayNavigateObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("CarPlayNavigateToLocation"),
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self,
                  let userInfo = notification.userInfo,
                  let source = userInfo["source"] as? String,
                  source == "carplay",
                  let coordinate = userInfo["coordinate"] as? CLLocationCoordinate2D else { return }
            
            // Check if navigation should be started
            if let shouldNavigate = userInfo["startNavigation"] as? Bool, shouldNavigate {
                // Check if CarPlay is still connected
                if CarPlaySceneDelegate.isCarPlayConnected {
                    // Manifest visibility will be driven by SharedNavigationState
                    // once CarPlay navigation has actually started.
                } else {
                    // CarPlay disconnected - start navigation on phone instead
                    guard let mapView = self.mapView,
                          let gps = self.locationManager.gpsLocationSource,
                          let currentLocation = self.locationManager.currentLocation else {
                        return
                    }
                    
                    // Set destination
                    self.selectedDestination = coordinate
                    
                    // Start navigation on phone
                    // Yeni oturum: bitiş temizliği yeniden çalışabilsin.
                    self.didRunNavigationStopCleanup = false
                    self.mapService.markNavigationBaseMapDirty()
                    self.navigationService.startNavigation(
                        mapView: mapView,
                        from: currentLocation.coordinate,
                        to: coordinate,
                        routeType: self.mapRouteType(from: self.routeTypeFromSettings()),
                        locationSource: gps
                    )
                }
            }
        }
        
        // Listen for CarPlay navigation stop events
        carPlayStopObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("CarPlayStopNavigation"),
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self else { return }
            
            // Check if this notification came from CarPlay (not from phone to avoid loop)
            if let source = notification.userInfo?["source"] as? String, source == "carplay" {
                // Stop simulation if it was running on phone
                self.stopSimulation()
                
                // Hide manifest on phone
                self.isManifestVisible = false
                SharedNavigationState.shared.showManifestOnPhone = false
                
                // Clear destination marker that was shown for CarPlay navigation
                self.clearDestinationMarker()
                self.selectedDestination = nil
                
                // Navigasyonu CarPlay yürüttüğü için telefonun kendi navigationService'i
                // hiç çalışmadı; dolayısıyla onStateChanged(.idle) temizliği de tetiklenmiyor.
                // Planlama sırasında çizilen rota katmanı ve ara durak işaretleri haritada
                // asılı kalıyordu. Aynı temizliği burada yapıyoruz.
                self.clearNavigationUI()
                self.routeResult = nil
                self.navigationResultPointsWgs84 = []
                self.currentCommandDistanceMeters = nil
                self.clearRoute()
                self.clearIntermediateStops()
                
                // Clear search query and results when CarPlay navigation stops
                // Update SharedNavigationState
                SharedNavigationState.shared.stopNavigation(source: "carplay")
            }
        }
        
        // Listen for real-time navigation stats updates from CarPlay (if CarPlay ever sends them)
        navigationStatsObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("NavigationStatsUpdated"),
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self,
                  let userInfo = notification.userInfo,
                  let source = userInfo["source"] as? String,
                  source == "carplay",
                  self.navigationState == .navigating else { return }
            
            // Extract stats from notification (for future use if CarPlay sends updates)
            let distanceText = userInfo["distanceText"] as? String
            
            // Update UI with CarPlay's data
            if let distanceText = distanceText, !distanceText.isEmpty {
                self.navRemainingDistanceText = distanceText
            }
        }
    }
    
    // MARK: - CarPlay Connection Triggers
    
    /// Triggered when CarPlay connects
    private func onCarPlayConnected() {
        print("PhoneMapViewModel: CarPlay Connected Trigger Detected")
        
        // CarPlay connected - if Phone is navigating, transfer to CarPlay
        if self.navigationState == .navigating {
            print("PhoneMapViewModel: Transferring active navigation to CarPlay")
            
            // 1. Capture current navigation state before stopping
            guard let destination = self.selectedDestination else {
                return
            }

            // 2. Stop Phone navigation (clears UI, stops simulation, etc.)
            // Set handoff flag to prevent SharedNavigationState from being cleared
            self.isHandingOffToCarPlay = true
            self.stopSimulation()
            self.navigationService.stopNavigation()
            // Telefonun snap proxy'si rota noktalarını bırakmalı; aksi halde
            // araç ekranı devraldıktan sonra telefon hâlâ eski rotaya snap'liyor
            // ve blue dot iki farklı yönü göstermeye çalışıyor.
            self.cleanupLocationSnapProxy()

            // 3. Start navigation on CarPlay (and show manifest on phone)
            self.startNavigationOnCarPlayOnly(destination: destination)
        }
    }
    
    /// Triggered when CarPlay disconnects
    private func onCarPlayDisconnected() {
        print("PhoneMapViewModel: CarPlay Disconnected Trigger Detected")

        
        // CarPlay disconnected - if CarPlay was navigating, start navigation on phone instead
        if SharedNavigationState.shared.isNavigating && SharedNavigationState.shared.navigationSource == "carplay" {
            print("PhoneMapViewModel: Transferring active navigation to Phone")
            
            // Close manifest
            self.isManifestVisible = false
            SharedNavigationState.shared.showManifestOnPhone = false
            
            // Get destination from SharedNavigationState
            if let destination = SharedNavigationState.shared.destinationCoordinate {
                // Telefon, araç ekranındaki rotanın profiliyle devam eder. currentRouteType
                // yalnızca telefonda hedef seçilince güncellendiği için eski (ör. .car) kalabiliyordu.
                let carPlayRouteType = SharedNavigationState.shared.routeType
                self.currentRouteType = carPlayRouteType.map(requestRouteType(from:)) ?? routeTypeFromSettings()

                // Stop CarPlay navigation state (updates shared state)
                SharedNavigationState.shared.stopNavigation(source: "carplay")

                // Devralma anında kullanıcıya boş bir harita göstermemek için
                // "Rota Hesaplanıyor..." katmanını hemen aç.
                self.navigationState = .calculating
                self.selectedDestination = destination

                // CarPlaySceneDelegate araç tarafını bu bildirimden ÖNCE senkron
                // olarak bıraktığı için sabit bir gecikmeye gerek yok; yalnızca
                // SharedNavigationState'in main-queue yayınının oturması için bir
                // sonraki runloop'a bırakıyoruz.
                DispatchQueue.main.async { [weak self] in
                    guard let self = self else { return }
                    guard let currentLocation = self.locationManager.bestAvailableLocation else {
                        // Konum yoksa sessizce kaybolmak yerine durumu bildir;
                        // eskiden burada return edilince ekran .calculating'de
                        // ya da tamamen boş kalıyordu.
                        self.navigationState = .idle
                        self.errorMessage = String(localized: "Konum alınamadı, navigasyon telefona aktarılamadı", bundle: LanguageChangeHelper.bundle)
                        return
                    }

                    // Araç ekranındaki rota tipini ve ara duraklarını koru.
                    self.startNavigationOnPhone(
                        from: currentLocation.coordinate,
                        to: destination
                    )
                }
            } else {
                // No destination, just clean up
                SharedNavigationState.shared.stopNavigation(source: "carplay")
                self.clearDestinationMarker()
                self.selectedDestination = nil
            }
        } else {
            // CarPlay was not navigating, just close manifest if visible
            if self.isManifestVisible {
                self.isManifestVisible = false
                SharedNavigationState.shared.showManifestOnPhone = false
            }
        }
    }
    
    func simulateRoute(
        speedKmh: Double = 82.0,
        stepDelayMillis: UInt64 = 250
    ) {
        Logger.log("PhoneMapViewModel: simulateRoute() çağrıldı. Hız: \(speedKmh) km/s", level: .info)
        guard !isSimulationRunning else { return }
        guard navigationState == .navigating, mapView != nil, locationSnapProxy != nil else { return }
        guard !navigationResultPointsWgs84.isEmpty else {
            print("PhoneMapViewModel: simulateRoute aborted - no navigation points available")
            return
        }

        simulationBaseSpeedKmh = max(1.0, speedKmh)
        simulationStepDelayMillis = max(1, stepDelayMillis)
        simulationSpeedMultiplier = 1.0
        configureSimulationRoute(
            navigationResultPointsWgs84,
            spacingMeters: simulationBaseSpeedKmh * 1000.0 / 3600.0 * Double(simulationStepDelayMillis) / 1000.0
        )

        isSimulationRunning = true
        navigationService.isSimulationRunning = true
        locationManager.setSimulationMode(true)
        currentSpeedKmh = getCurrentSimulationSpeedKmh()
        SharedNavigationState.shared.updateSpeed(
            currentSpeed: currentSpeedKmh,
            speedLimit: currentSpeedLimitKmh
        )

        updatePhysicalLocationFeedsForSimulation(active: true)
        setBlueDotAnimationDuration(Float(simulationStepDelayMillis) / 1000.0)
        if let mapView {
            refreshSnapProxyCameraGeometry(for: mapView)
        }
        if let firstSample = simulationSample(at: 0, lookaheadMeters: 0) {
            let firstLocation = CLLocation(
                coordinate: CLLocationCoordinate2D(
                    latitude: firstSample.point.getY(),
                    longitude: firstSample.point.getX()
                ),
                altitude: 0,
                horizontalAccuracy: 5,
                verticalAccuracy: 5,
                course: firstSample.heading,
                speed: 0,
                timestamp: Date()
            )
            locationManager.setCurrentLocationSilently(firstLocation)
            feedSimulatedLocationToLocationPipeline(firstLocation)
            prepareSimulationStartFocus(using: firstLocation)
        }

        startSimulationTask()
    }

    func stopSimulation() {
        Logger.log("PhoneMapViewModel: stopSimulation() çağrıldı.", level: .info)
        finishSimulation()
    }

    func accelerateSimulation() {
        let minMultiplier = getMinSimulationMultiplier()
        let maxMultiplier = max(maxSimulationSpeedKmh / simulationBaseSpeedKmh, minMultiplier)
        simulationSpeedMultiplier = min(simulationSpeedMultiplier + simulationMultiplierStep, maxMultiplier)
        currentSpeedKmh = getCurrentSimulationSpeedKmh()
        SharedNavigationState.shared.updateSpeed(
            currentSpeed: currentSpeedKmh,
            speedLimit: currentSpeedLimitKmh
        )
    }

    func decelerateSimulation() {
        simulationSpeedMultiplier = max(
            simulationSpeedMultiplier - simulationMultiplierStep,
            getMinSimulationMultiplier()
        )
        currentSpeedKmh = getCurrentSimulationSpeedKmh()
        SharedNavigationState.shared.updateSpeed(
            currentSpeed: currentSpeedKmh,
            speedLimit: currentSpeedLimitKmh
        )
    }

    func getCurrentSimulationSpeedKmh() -> Int {
        Int((simulationBaseSpeedKmh * simulationSpeedMultiplier).rounded())
    }

    /// Bu kadar yakındaki radar ya da koridor kamerası navigasyon kamerasının kadrajında tutulur (Android).
    private static let enforcementFrameDistanceM = 700.0

    private func navigationCameraProfile() -> (zoom: Float, tilt: Float) {
        var profile = dynamicNavigationCameraProfile(distanceMeters: currentCommandDistanceMeters)
        // Eğik kamera 17.85 zoom'da ~350 m ileriyi gösterir; radar/koridor uyarıları 450 m ve ötesinde gelir:
        // anons edilen kamera ekranda kalacak kadar uzaklaş (Android YolbilNavigationUsage).
        let ahead = SpeedEnforcementUiState.shared.nextEnforcementAheadM
        if ahead >= 0, ahead <= Self.enforcementFrameDistanceM {
            let fit = 17.85 - Float(log2(max(ahead, 350) / 350))
            profile.zoom = min(profile.zoom, max(fit, 16.9))
        }
        return profile
    }

    private func startSimulationTask() {
        simulationTask?.cancel()
        simulationTask = Task { [weak self] in
            guard let self else { return }
            await self.runSimulation()
        }
    }

    private func runSimulation() async {
        defer {
            Task { @MainActor [weak self] in
                guard let self else { return }
                if self.simulationPausedForRecalculation {
                    self.simulationPausedForRecalculation = false
                } else {
                    self.simulationTask = nil
                    self.finishSimulation()
                }
            }
        }

        let stepDelayMillis = await MainActor.run { [weak self] in
            self?.simulationStepDelayMillis ?? 1000
        }

        let totalDistance = await MainActor.run { [weak self] in
            self?.simulationTotalDistance ?? 0
        }
        guard totalDistance > 0 else { return }

        var progress = await MainActor.run { [weak self] in
            self?.simulationProgressMeters ?? 0
        }

        while !Task.isCancelled {
            do {
                try await Task.sleep(nanoseconds: stepDelayMillis * 1_000_000)
            } catch {
                break
            }
            if Task.isCancelled { break }

            if let jumped = await runPendingSimulationJump() {
                progress = jumped
                continue
            }

            let nextProgress = await MainActor.run { [weak self] in
                guard let self else { return progress }
                guard self.simulationRoutePoints.count > 1 else {
                    progress = totalDistance
                    return progress
                }

                // Android parity: advance the resampled route by point index
                // and fractional progress, including multiplier-based skips.
                self.simulationPointFraction += self.simulationSpeedMultiplier
                while self.simulationPointFraction >= 1.0,
                      self.simulationPointIndex + 1 < self.simulationRoutePoints.count {
                    self.simulationPointFraction -= 1.0
                    self.simulationPointIndex += 1
                }

                if self.simulationPointIndex + 1 >= self.simulationRoutePoints.count {
                    self.simulationPointIndex = max(0, self.simulationRoutePoints.count - 1)
                    self.simulationPointFraction = 0
                    progress = totalDistance
                } else {
                    let startDistance = self.simulationRouteDistances[self.simulationPointIndex]
                    let endDistance = self.simulationRouteDistances[self.simulationPointIndex + 1]
                    progress = startDistance + (endDistance - startDistance)
                        * min(max(self.simulationPointFraction, 0), 1)
                }
                self.simulationProgressMeters = min(totalDistance, progress)
                return self.simulationProgressMeters
            }

            await MainActor.run { [weak self] in
                guard let self else { return }
                // The sample is fed directly to the proxy below. The physical
                // SDK sources are stopped for simulation and no longer forward
                // sendMockLocation callbacks after 52b60f2.
                if let sample = self.simulationSample(at: nextProgress, lookaheadMeters: 0) {
                    if self.isDeviceOrientationFocused {
                        self.updateMapRotation(heading: self.mapHeadingFromDeviceHeading(sample.heading), duration: 0.3)
                    }
                }
                self.feedSimulationAtDistance(nextProgress)
            }

            if nextProgress >= totalDistance { break }
        }
    }

    /// Geliştirici aracı: süren simülasyonu rotada öndeki, bu mesafeden uzak ilk radarın
    /// `beforeMeters` gerisine taşır (Android YolbilNavigationUsage.jumpBeforeNextRadar).
    /// Simülasyon yoksa ya da öyle bir radar yoksa false.
    @discardableResult
    func jumpBeforeNextRadar(beforeMeters: Double = SpeedEnforcementController.radarJumpBeforeM) -> Bool {
        let points = simulationRoutePoints
        let distances = simulationRouteDistances
        let current = simulationPointIndex
        // Süren ya da başlamamış bir atlama varken konum henüz belli değil.
        guard isSimulationRunning, !simulationJumping, pendingSimulationJumpIndex == nil,
              current >= 0, current + 1 < points.count, distances.count == points.count else { return false }
        let radars = SpeedEnforcementUiState.shared.upcomingRadars
        Logger.log("jumpBeforeNextRadar: öndeki radarlar \(radars.map { "\(Int($0.distanceM)) m" })", level: .debug)
        guard let radar = radars.first(where: { $0.distanceM > beforeMeters + 50 }) else { return false }
        // Rota mesafesinden tahmini nokta, sonra tahmin çevresinde radara en yakın nokta
        // (rotanın başka yerdeki bir dönüşü seçilmemeli).
        guard let radarPos = YBMapPos(x: radar.longitude, y: radar.latitude) else { return false }
        let estimateDistance = distances[current] + radar.distanceM
        let estimate = distances.firstIndex { $0 >= estimateDistance } ?? (points.count - 1)
        let lower = distances.firstIndex { $0 >= estimateDistance - 200 } ?? estimate
        let upper = distances.lastIndex { $0 <= estimateDistance + 200 } ?? estimate
        let window = max(current, min(lower, estimate))...max(current, max(upper, estimate))
        let radarIndex = window.min { simulationDistance(from: radarPos, to: points[$0]) <
                                      simulationDistance(from: radarPos, to: points[$1]) } ?? estimate
        // Radardan rota boyunca geri yürü.
        var target = radarIndex
        while target > current, distances[radarIndex] - distances[target] < beforeMeters {
            target -= 1
        }
        guard target > current else { return false }
        Logger.log("jumpBeforeNextRadar: nokta \(current) -> \(target), radar \(Int(radar.distanceM)) m önde, \(Int(distances[radarIndex] - distances[target])) m gerisi", level: .info)
        pendingSimulationJumpIndex = target
        return true
    }

    /// Bekleyen atlamayı ışınlamadan, 150 m'lik adımlarla hızlı ileri sararak uygular: rota çizici
    /// yalnız birkaç nokta ileriye baktığından ışınlama tamamlanan çizgiyi geride bırakır (Android).
    /// Atlama yapıldıysa yeni ilerleme, yoksa nil.
    private func runPendingSimulationJump() async -> Double? {
        let setup: (target: Int, chunk: Int)? = await MainActor.run { [weak self] in
            guard let self, let target = self.pendingSimulationJumpIndex else { return nil }
            self.pendingSimulationJumpIndex = nil
            guard target < self.simulationRoutePoints.count, self.simulationRoutePoints.count > 1 else { return nil }
            let spacing = max(0.1, self.simulationRouteDistances[1])
            self.simulationJumping = true
            return (target, max(1, Int(150.0 / spacing)))
        }
        guard let setup else { return nil }
        while !Task.isCancelled {
            let done: Bool = await MainActor.run { [weak self] in
                guard let self, self.isSimulationRunning else { return true }
                let index = self.simulationPointIndex
                guard index != setup.target else { return true }
                self.simulationPointIndex = setup.target > index
                    ? min(setup.target, index + setup.chunk)
                    : max(setup.target, index - setup.chunk)
                self.simulationPointFraction = 0
                self.simulationProgressMeters = self.simulationRouteDistances[self.simulationPointIndex]
                self.feedSimulationAtDistance(self.simulationProgressMeters)
                return false
            }
            if done { break }
            try? await Task.sleep(nanoseconds: 10_000_000)
        }
        return await MainActor.run { [weak self] in
            self?.simulationJumping = false
            return self?.simulationProgressMeters
        }
    }

    private func configureSimulationRoute(_ points: [YBMapPos], spacingMeters: Double) {
        simulationRoutePoints = resampleSimulationRoute(points, spacingMeters: spacingMeters)
        simulationPointIndex = 0
        pendingSimulationJumpIndex = nil
        simulationJumping = false
        simulationPointFraction = 0
        simulationProgressMeters = 0
        simulationTotalDistance = 0

        simulationRouteDistances = Array(repeating: 0, count: simulationRoutePoints.count)
        guard simulationRoutePoints.count > 1 else { return }
        for index in 1..<simulationRoutePoints.count {
            simulationTotalDistance += simulationDistance(
                from: simulationRoutePoints[index - 1],
                to: simulationRoutePoints[index]
            )
            simulationRouteDistances[index] = simulationTotalDistance
        }
    }

    private func resampleSimulationRoute(_ points: [YBMapPos], spacingMeters: Double) -> [YBMapPos] {
        guard points.count >= 2, spacingMeters > 0 else { return points }

        var output: [YBMapPos] = [points[0]]
        var previous = points[0]
        var accumulated = 0.0
        var target = spacingMeters

        for index in 0..<(points.count - 1) {
            let segmentEnd = points[index + 1]
            var segmentStart = previous
            var segmentLength = simulationDistance(from: segmentStart, to: segmentEnd)

            while accumulated + segmentLength >= target, segmentLength > 0 {
                let fraction = min(max((target - accumulated) / segmentLength, 0), 1)
                let nextPoint = simulationGCInterpolatedPoint(
                    from: segmentStart,
                    to: segmentEnd,
                    fraction: fraction
                )
                output.append(nextPoint)
                segmentStart = nextPoint
                segmentLength = simulationDistance(from: segmentStart, to: segmentEnd)
                accumulated = target
                target += spacingMeters
            }

            accumulated += segmentLength
            previous = segmentEnd
        }

        if let last = points.last,
           let currentLast = output.last,
           abs(currentLast.getY() - last.getY()) >= 1e-9 ||
           abs(currentLast.getX() - last.getX()) >= 1e-9 {
            output.append(last)
        }
        return output
    }

    private func simulationGCInterpolatedPoint(
        from start: YBMapPos,
        to end: YBMapPos,
        fraction: Double
    ) -> YBMapPos {
        let clamped = min(max(fraction, 0), 1)
        let latitude1 = start.getY() * .pi / 180
        let longitude1 = start.getX() * .pi / 180
        let latitude2 = end.getY() * .pi / 180
        let longitude2 = end.getX() * .pi / 180
        let delta = 2 * asin(sqrt(
            pow(sin((latitude2 - latitude1) / 2), 2) +
            cos(latitude1) * cos(latitude2) * pow(sin((longitude2 - longitude1) / 2), 2)
        ))

        guard delta > 0, delta.isFinite else { return start }
        let a = sin((1 - clamped) * delta) / sin(delta)
        let b = sin(clamped * delta) / sin(delta)
        let x = a * cos(latitude1) * cos(longitude1) + b * cos(latitude2) * cos(longitude2)
        let y = a * cos(latitude1) * sin(longitude1) + b * cos(latitude2) * sin(longitude2)
        let z = a * sin(latitude1) + b * sin(latitude2)
        let latitude = atan2(z, sqrt(x * x + y * y)) * 180 / .pi
        let longitude = atan2(y, x) * 180 / .pi
        return YBMapPos(x: longitude, y: latitude) ?? start
    }

    private func simulationSample(
        at distance: Double,
        lookaheadMeters: Double
    ) -> (point: YBMapPos, heading: Double, segmentIndex: Int)? {
        guard let firstPoint = simulationRoutePoints.first else { return nil }
        guard simulationRoutePoints.count > 1, simulationTotalDistance > 0 else {
            return (firstPoint, 0, 0)
        }

        let clampedDistance = min(max(distance.isFinite ? distance : 0, 0), simulationTotalDistance)
        guard let current = simulationCoordinate(at: clampedDistance) else { return nil }
        let lookaheadDistance = min(
            simulationTotalDistance,
            clampedDistance + max(0, lookaheadMeters)
        )
        let headingPoint = simulationCoordinate(at: lookaheadDistance)?.point ?? current.point
        let heading = lookaheadDistance > clampedDistance + 0.001
            ? simulationBearing(from: current.point, to: headingPoint)
            : simulationBearing(
                from: simulationRoutePoints[current.segmentIndex],
                to: simulationRoutePoints[current.segmentIndex + 1]
            )
        return (current.point, heading, current.segmentIndex)
    }

    private func simulationCoordinate(at distance: Double) -> (point: YBMapPos, segmentIndex: Int)? {
        guard let firstPoint = simulationRoutePoints.first else { return nil }
        guard simulationRoutePoints.count > 1, simulationTotalDistance > 0 else {
            return (firstPoint, 0)
        }

        let clampedDistance = min(max(distance.isFinite ? distance : 0, 0), simulationTotalDistance)
        let segmentIndex = simulationSegmentIndex(at: clampedDistance)
        let segmentLength = simulationRouteDistances[segmentIndex + 1] - simulationRouteDistances[segmentIndex]
        let fraction = segmentLength > 0
            ? min(max((clampedDistance - simulationRouteDistances[segmentIndex]) / segmentLength, 0), 1)
            : 0
        return (
            simulationInterpolatedPoint(
                from: simulationRoutePoints[segmentIndex],
                to: simulationRoutePoints[segmentIndex + 1],
                fraction: fraction
            ),
            segmentIndex
        )
    }

    private func simulationSegmentIndex(at distance: Double) -> Int {
        var lower = 0
        var upper = max(0, simulationRouteDistances.count - 1)
        while lower < upper {
            let middle = (lower + upper) / 2
            if simulationRouteDistances[middle] <= distance {
                lower = middle + 1
            } else {
                upper = middle
            }
        }

        var index = min(max(0, lower - 1), max(0, simulationRoutePoints.count - 2))
        while index < simulationRoutePoints.count - 2,
              simulationRouteDistances[index + 1] <= simulationRouteDistances[index] {
            index += 1
        }
        return index
    }

    private func simulationProjectedDistance(of point: YBMapPos) -> Double {
        guard let nearestIndex = simulationRoutePoints.indices.min(by: {
            simulationDistance(from: simulationRoutePoints[$0], to: point)
                < simulationDistance(from: simulationRoutePoints[$1], to: point)
        }) else { return 0 }
        return simulationRouteDistances[nearestIndex]
    }

    private func setSimulationCursor(at distance: Double) {
        guard simulationRoutePoints.count > 1,
              simulationRouteDistances.count == simulationRoutePoints.count else {
            simulationPointIndex = 0
            simulationPointFraction = 0
            return
        }

        let clampedDistance = min(max(distance, 0), simulationTotalDistance)
        if clampedDistance >= simulationTotalDistance {
            simulationPointIndex = simulationRoutePoints.count - 1
            simulationPointFraction = 0
            return
        }

        let segmentIndex = simulationSegmentIndex(at: clampedDistance)
        let segmentLength = simulationRouteDistances[segmentIndex + 1]
            - simulationRouteDistances[segmentIndex]
        simulationPointIndex = segmentIndex
        simulationPointFraction = segmentLength > 0
            ? (clampedDistance - simulationRouteDistances[segmentIndex]) / segmentLength
            : 0
    }

    private func simulationInterpolatedPoint(
        from start: YBMapPos,
        to end: YBMapPos,
        fraction: Double
    ) -> YBMapPos {
        simulationGCInterpolatedPoint(from: start, to: end, fraction: fraction)
    }

    private func simulationDistance(from start: YBMapPos, to end: YBMapPos) -> Double {
        CLLocation(
            latitude: start.getY(),
            longitude: start.getX()
        ).distance(from: CLLocation(latitude: end.getY(), longitude: end.getX()))
    }

    private func simulationBearing(from start: YBMapPos, to end: YBMapPos) -> Double {
        let lat1 = start.getY() * .pi / 180
        let lat2 = end.getY() * .pi / 180
        let deltaLon = (end.getX() - start.getX()) * .pi / 180
        let y = sin(deltaLon) * cos(lat2)
        let x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(deltaLon)
        let degrees = atan2(y, x) * 180 / .pi
        return normalizedHeading(degrees)
    }

    private func feedSimulationAtDistance(
        _ distance: Double
    ) {
        guard let sample = simulationSample(at: distance, lookaheadMeters: 0) else { return }
        guard navigationState == .navigating else { return }
        let simulatedLocation = CLLocation(
            coordinate: CLLocationCoordinate2D(latitude: sample.point.getY(), longitude: sample.point.getX()),
            altitude: 0, horizontalAccuracy: 5, verticalAccuracy: 5,
            course: sample.heading,
            speed: simulationBaseSpeedKmh * simulationSpeedMultiplier / 3.6,
            timestamp: Date()
        )
        locationManager.setCurrentLocationSilently(simulatedLocation)
        feedSimulatedLocationToLocationPipeline(simulatedLocation)
    }


    private func prepareSimulationStartFocus(using location: CLLocation) {
        guard navigationState == .navigating,
              let mapView = mapView else { return }

        suppressProgrammaticMapMoveUntil = Date().addingTimeInterval(1.0)
        isFollowingUser = true
        isDeviceOrientationFocused = true
        // The property setter may not run when focus was already true from
        // navigation start; explicitly re-arm native BlueDot follow here.
        mapView.setFollowBlueDot(true)
        mapInteractionManager.setUserFollowing(true)
        mapInteractionManager.exitPanMode()
        refreshSnapProxyCameraGeometry(for: mapView)
        applyNavigationFocusOffsetIfNeeded(on: mapView)

        // End any route-preview camera animation before native follow starts.
        // Setting the complete navigation pose in one transaction prevents the
        // overview zoom/tilt and follow rotation from competing at simulation start.
        let profile = navigationCameraProfile()
        mapView.setZoom(profile.zoom, durationSeconds: 0)
        mapView.setTilt(profile.tilt, durationSeconds: 0)
        if let snappedHeading = getSnappedHeading() {
            updateMapRotation(
                heading: normalizedHeading(snappedHeading),
                duration: 0
            )
        } else if location.course >= 0 {
            updateMapRotation(
                heading: mapHeadingFromDeviceHeading(location.course),
                duration: 0
            )
        }
    }

    private func pauseSimulationForRecalculationIfNeeded() {
        guard isSimulationRunning, simulationTask != nil else { return }
        if let sample = simulationSample(at: simulationProgressMeters, lookaheadMeters: 0) {
            pendingSimulationResumeCoordinate = CLLocationCoordinate2D(
                latitude: sample.point.getY(),
                longitude: sample.point.getX()
            )
        }
        simulationPausedForRecalculation = true
        shouldResumeSimulationAfterRecalculation = true
        simulationTask?.cancel()
    }

    private func resumeSimulationAfterRecalculationIfNeeded() {
        guard shouldResumeSimulationAfterRecalculation else { return }
        guard !navigationResultPointsWgs84.isEmpty else { return }
        shouldResumeSimulationAfterRecalculation = false
        configureSimulationRoute(
            navigationResultPointsWgs84,
            spacingMeters: simulationBaseSpeedKmh * 1000.0 / 3600.0 * Double(simulationStepDelayMillis) / 1000.0
        )
        guard let firstPoint = simulationSample(at: 0, lookaheadMeters: 0)?.point else {
            finishSimulation()
            return
        }

        if let coordinate = pendingSimulationResumeCoordinate,
           let mapPosition = YBMapPos(x: coordinate.longitude, y: coordinate.latitude) {
            simulationProgressMeters = simulationProjectedDistance(of: mapPosition)
        }
        setSimulationCursor(at: simulationProgressMeters)
        let resumeSample = simulationSample(at: simulationProgressMeters, lookaheadMeters: 0)
        let resumePoint = resumeSample?.point ?? firstPoint
        pendingSimulationResumeCoordinate = nil
        currentSpeedKmh = getCurrentSimulationSpeedKmh()

        // Keep the user's follow/pan choice when resuming on replacement geometry.
        let resumeLocation = CLLocation(
            coordinate: CLLocationCoordinate2D(
                latitude: resumePoint.getY(),
                longitude: resumePoint.getX()
            ),
            altitude: 0,
            horizontalAccuracy: 5,
            verticalAccuracy: 5,
            course: resumeSample?.heading ?? -1,
            speed: simulationBaseSpeedKmh * simulationSpeedMultiplier / 3.6,
            timestamp: Date()
        )
        locationManager.setCurrentLocationSilently(resumeLocation)
        feedSimulatedLocationToLocationPipeline(resumeLocation)
        if let mapView {
            refreshSnapProxyCameraGeometry(for: mapView)
        }
        startSimulationTask()
    }

    private func restartSimulationForBetterRouteIfNeeded() {
        guard isSimulationRunning, !navigationResultPointsWgs84.isEmpty else { return }

        if !shouldResumeSimulationAfterRecalculation {
            pendingSimulationResumeCoordinate = simulationSample(at: simulationProgressMeters, lookaheadMeters: 0).map {
                CLLocationCoordinate2D(latitude: $0.point.getY(), longitude: $0.point.getX())
            }
            shouldResumeSimulationAfterRecalculation = true
        }
        resumeSimulationAfterRecalculationIfNeeded()
        Logger.log("restartSimulationForBetterRoute: yeni rota ile simülasyon devam ettirildi.", level: .info)
    }

    private func attachSnapProxyListener() {
        detachSnapProxyListener()
        guard let proxy = locationSnapProxy else { return }
        guard let listener = SnapProxyLocationListener() else { return }
        listener.onUpdate = { [weak self] location in
            guard let self, let mapView = self.mapView else { return }
            guard self.navigationState == .navigating, self.isDeviceOrientationFocused else { return }
            // Proxy dinleyicileri ham GPS kaynağına eklenir; bu callback ham konumu
            // taşır. Kamera, blue dot ile aynı olan snap'lenmiş yönü kullanmalı
            // (Android: snapLocationSourceProxy.lastLocation.direction).
            let direction = self.getSnappedHeading().flatMap { $0.isFinite ? $0 : nil }
                ?? location.getDirection()
            if !self.isSimulationRunning {
                self.updateMapRotation(heading: self.normalizedHeading(direction), duration: 0.6)
            }
            if self.isFollowingUser && !self.mapInteractionManager.isPanning {
                let pos = location.getCoordinate()
                let fallback = CLLocation(
                    coordinate: CLLocationCoordinate2D(
                        latitude: pos?.getY() ?? self.locationManager.currentLocation?.coordinate.latitude ?? 0,
                        longitude: pos?.getX() ?? self.locationManager.currentLocation?.coordinate.longitude ?? 0
                    ),
                    altitude: 0, horizontalAccuracy: 5, verticalAccuracy: 5,
                    course: direction, speed: 0, timestamp: Date()
                )
                self.updateNavigationCamera(mapView: mapView, fallbackLocation: fallback)
            }
            if self.enableSnapDebugLogs {
                self.liveSnapDebugCounter += 1
                if self.liveSnapDebugCounter % 5 == 0 {
                    self.logSnapDebug(
                        scope: "LIVE",
                        index: self.liveSnapDebugCounter,
                        rawCoordinate: self.locationManager.currentLocation?.coordinate ?? CLLocationCoordinate2D(),
                        snappedLocation: self.getSnappedLocation(),
                        shiftedCoordinate: self.getSnappedCoordinate()
                    )
                }
            }
        }
        proxy.add(listener)
        snapProxyListener = listener
    }

    private func detachSnapProxyListener() {
        guard let listener = snapProxyListener else { return }
        locationSnapProxy?.remove(listener)
        snapProxyListener = nil
    }



    private func getMinSimulationMultiplier() -> Double {
        max(minSimulationSpeedKmh / simulationBaseSpeedKmh, 0.01)
    }

    private func finishSimulation() {
        guard isSimulationRunning else { return }
        simulationTask?.cancel()
        simulationTask = nil
        simulationRoutePoints.removeAll(keepingCapacity: false)
        simulationRouteDistances.removeAll(keepingCapacity: false)
        simulationPointIndex = 0
        simulationPointFraction = 0
        simulationProgressMeters = 0
        simulationTotalDistance = 0
        pendingSimulationJumpIndex = nil
        simulationJumping = false
        pendingSimulationResumeCoordinate = nil
        isSimulationRunning = false
        navigationService.isSimulationRunning = false
        simulationSpeedMultiplier = 1.0
        setBlueDotAnimationDuration(1.0)
        shouldResumeSimulationAfterRecalculation = false
        if let mapView {
            refreshSnapProxyCameraGeometry(for: mapView)
        }
        self.isDeviceOrientationFocused = false
        self.isFollowingUser = false
        mapInteractionManager.setUserFollowing(false)
        locationManager.setSimulationMode(false)
        updatePhysicalLocationFeedsForSimulation(active: false)

        if navigationState == .navigating {
            currentSpeedKmh = 0
            SharedNavigationState.shared.updateSpeed(
                currentSpeed: currentSpeedKmh,
                speedLimit: currentSpeedLimitKmh
            )
        }
    }

    private func updatePhysicalLocationFeedsForSimulation(active: Bool) {
        if active {
            locationManager.setUsesMockGPSSource(true)
            locationManager.setCoreLocationActive(false)
            return
        }

        if developerModeEnabled {
            locationManager.setUsesMockGPSSource(true)
            locationManager.setCoreLocationActive(false)
        } else {
            locationManager.setUsesMockGPSSource(false)
            locationManager.setCoreLocationActive(true)
            locationManager.startTracking()
        }
        // Simülasyon ve gerçek GPS aynı GPSLocationSource'u kullanır. BlueDot'u
        // yeniden kurmak aktif navigasyon bundle'ının tuttuğu proxy'yi görünmeyen
        // eski datasource'a bağlı bırakıyordu.
    }


    private func applyRoutePreviewCameraIfNeeded() {
        guard let mapView = mapView, routeResult != nil else { return }

        isFollowingUser = false
        isDeviceOrientationFocused = false
        mapInteractionManager.setUserFollowing(false)
        // Android: önizleme kadrajı kullanıcıya geri dönmez.
        mapInteractionManager.isRoutePreviewActive = true
        resetNavigationFocusOffsetIfNeeded(on: mapView)
        mapView.setRotation(0, durationSeconds: 0.3)
        mapView.setTilt(Constants.Map.defaultTilt, durationSeconds: 0.3)

        refreshRoutePreviewCamera()
    }

    func refreshRoutePreviewCamera(durationSeconds: Float = 0.35) {
        guard isRouteSheetPresented, navigationState != .navigating else { return }

        let edgePadding: CGFloat = 40
        let panelGap: CGFloat = 12
        let topPadding = max(0, routePreviewTopCardBottom + panelGap - edgePadding)

        let geometry = routeResults.count > 1
            ? routeResults.flatMap { $0.geometry }
            : (routeResult?.geometry ?? [])
        guard !geometry.isEmpty else { return }

        if let mapBounds = mapView?.bounds, mapBounds.width > mapBounds.height {
            fitGeometryOnMap(
                geometry,
                edgePadding: 32,
                topPadding: 12,
                bottomPadding: 8,
                bottomObstruction: min(routePreviewSheetHeight, mapBounds.height * 0.40),
                durationSeconds: durationSeconds
            )
            return
        }

        fitGeometryOnMap(
            geometry,
            edgePadding: edgePadding,
            topPadding: topPadding,
            bottomPadding: panelGap,
            bottomObstruction: routePreviewSheetHeight,
            durationSeconds: durationSeconds
        )
    }

    private func refreshSnapProxyCameraGeometry(
        for mapView: YolbilMapViewProtocol,
        headingDistance: Double? = nil
    ) {
        let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
        let screenWidth = Int(mapView.bounds.width * scale)
        let screenHeight = Int(mapView.bounds.height * scale)
        guard screenWidth > 0, screenHeight > 0 else { return }
        setSnapProxyHeadingDistance(
            screenWidth: screenWidth,
            screenHeight: screenHeight,
            headingDistance: headingDistance
        )
    }


    private func updateNavigationCamera(
        mapView: YolbilMapViewProtocol,
        fallbackLocation: CLLocation,
        shouldLogFocusSource: Bool = false
    ) {
        let focusTarget = navigationFocusTarget(fallback: fallbackLocation)

        if shouldLogFocusSource {
            logNavigationFocusSource(focusTarget.source, fallback: fallbackLocation)
        }

        let profile = navigationCameraProfile()
        mapView.setZoom(profile.zoom, durationSeconds: Constants.Map.rotationDuration)
        mapView.setTilt(profile.tilt, durationSeconds: Constants.Map.rotationDuration)
    }

    private func applyCurrentNavigationRotation(using fallbackLocation: CLLocation) {
        if let snappedHeading = getSnappedHeading() {
            updateMapRotation(heading: normalizedHeading(snappedHeading))
        } else if fallbackLocation.course >= 0 {
            updateMapRotation(heading: normalizedHeading(fallbackLocation.course))
        } else if let heading = locationManager.heading {
            let headingValue = heading.trueHeading >= 0 ? heading.trueHeading : heading.magneticHeading
            updateMapRotation(heading: mapHeadingFromDeviceHeading(headingValue))
        }
    }

    private func navigationFocusTarget(fallback: CLLocation) -> NavigationFocusTarget {
        if let shiftedCoordinate = validatedNavigationFocusMapPosition(
            getSnappedCoordinate(),
            raw: fallback.coordinate,
            source: .shifted
        ) {
            return NavigationFocusTarget(
                source: .shifted,
                mapPosition: shiftedCoordinate,
                location: location(from: shiftedCoordinate, fallback: fallback)
            )
        }

        if let snappedLocation = getSnappedLocation(),
           let snappedCoordinate = validatedNavigationFocusMapPosition(
                snappedLocation.getCoordinate(),
                raw: fallback.coordinate,
                source: .snapped
           ) {
            return NavigationFocusTarget(
                source: .snapped,
                mapPosition: snappedCoordinate,
                location: location(from: snappedCoordinate, fallback: fallback)
            )
        }

        return NavigationFocusTarget(source: .raw, mapPosition: nil, location: fallback)
    }

    private func navigationFocusMapPosition(fallback: CLLocation) -> YBMapPos? {
        navigationFocusTarget(fallback: fallback).mapPosition
    }

    private func logSnapDebug(
        scope: String,
        index: Int,
        rawCoordinate: CLLocationCoordinate2D,
        snappedLocation: YBLocation?,
        shiftedCoordinate: YBMapPos?
    ) {
        guard enableSnapDebugLogs else { return }

        var snappedCoordinateText = "nil"
        var snappedDirectionText = "nil"
        var snapDistanceText = "nil"
        if let snappedLocation = snappedLocation,
           let snappedCoordinate = snappedLocation.getCoordinate() {
            snappedCoordinateText = String(
                format: "%.6f,%.6f",
                snappedCoordinate.getY(),
                snappedCoordinate.getX()
            )
            snappedDirectionText = String(format: "%.1f", snappedLocation.getDirection())
            let distance = haversineMeters(
                lat1: rawCoordinate.latitude,
                lon1: rawCoordinate.longitude,
                lat2: snappedCoordinate.getY(),
                lon2: snappedCoordinate.getX()
            )
            snapDistanceText = String(format: "%.1fm", distance)
        }

        let shiftedText: String
        if let shiftedCoordinate = shiftedCoordinate {
            shiftedText = String(
                format: "%.6f,%.6f",
                shiftedCoordinate.getY(),
                shiftedCoordinate.getX()
            )
        } else {
            shiftedText = "nil"
        }

        print("[SIM_SNAP][\(scope)][\(index)] snapped=\(snappedCoordinateText != "nil") shifted=\(shiftedText != "nil") snapDir=\(snappedDirectionText) snapDist=\(snapDistanceText)")
    }

    private func navigationFocusLocation(fallback: CLLocation) -> CLLocation {
        navigationFocusTarget(fallback: fallback).location
    }

    // Note: pushLocationToSnapProxy, isSnapCoordinateValid, snapInvalidReason
    // are inherited from BaseMapViewModel

    private func validatedNavigationFocusMapPosition(
        _ candidate: YBMapPos?,
        raw: CLLocationCoordinate2D,
        source: NavigationFocusSource
    ) -> YBMapPos? {
        guard let candidate = candidate else { return nil }

        let lat = candidate.getY()
        let lon = candidate.getX()
        guard lat.isFinite, lon.isFinite,
              (-90.0...90.0).contains(lat),
              (-180.0...180.0).contains(lon),
              !(abs(lat) < 0.000001 && abs(lon) < 0.000001) else {
            if enableSnapDebugLogs {
                print("[SIM_SNAP][FOCUS_REJECT][\(source.rawValue)] reason=invalid_coordinate")
            }
            return nil
        }

        if let reason = snapInvalidReason(raw: raw, snapped: candidate) {
            if enableSnapDebugLogs {
                print("[SIM_SNAP][FOCUS_REJECT][\(source.rawValue)] reason=\(reason)")
            }
            return nil
        }

        return candidate
    }

    private func location(from mapPosition: YBMapPos, fallback: CLLocation) -> CLLocation {
        CLLocation(
            coordinate: CLLocationCoordinate2D(
                latitude: mapPosition.getY(),
                longitude: mapPosition.getX()
            ),
            altitude: fallback.altitude,
            horizontalAccuracy: fallback.horizontalAccuracy,
            verticalAccuracy: fallback.verticalAccuracy,
            course: fallback.course,
            speed: fallback.speed,
            timestamp: fallback.timestamp
        )
    }

    private func logNavigationFocusSource(_ source: NavigationFocusSource, fallback: CLLocation) {
        guard enableSnapDebugLogs else { return }
        let coordinate = fallback.coordinate
        print(
            "[SIM_SNAP][FOCUS_SOURCE] source=\(source.rawValue) raw=\(String(format: "%.6f,%.6f", coordinate.latitude, coordinate.longitude))"
        )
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


    // MARK: - Speed Display Timer

    private func startSpeedTimer() {
        stopSpeedTimer()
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
            currentSpeedKmh = getCurrentSimulationSpeedKmh()
        } else if let blueDotDS = blueDotDataSource {
            // BlueDotDataSource'dan anlık hız
            let speedMs = blueDotDS.getCurrentSpeed()
            if !speedMs.isNaN && speedMs >= 0 {
                // Android (e6d82914): ondalık hassasiyeti koruyarak yuvarla.
                currentSpeedKmh = Int((speedMs * 3.6).rounded())
            }
        }

        // NavigationState'den hız limiti.
        // Android (cbf0d7da): yaya modunda hız limiti gösterilmez.
        if currentRouteType == .pedestrian {
            currentSpeedLimitKmh = 0
        } else if let nav = navigationService.getNavigation(),
                  let state = nav.getState() {
            currentSpeedLimitKmh = max(0, Int(state.getCurrentSpeedLimit()))
        }

        // Sync speed data to SharedNavigationState (for CarPlay)
        SharedNavigationState.shared.updateSpeed(
            currentSpeed: currentSpeedKmh,
            speedLimit: currentSpeedLimitKmh
        )
    }

    // MARK: - Traffic Layer Toggle
    
    /// Toggles traffic layer on/off
    func toggleTrafficLayer() {
        isTrafficLayerEnabled.toggle()
        SettingsManager.shared.liveTrafficEnabled = isTrafficLayerEnabled

        if isTrafficLayerEnabled {
            attachTrafficLayer()
        } else {
            detachTrafficLayer()
        }
    }

    /// Yukseltilmis bina anahtari (Android: setElevatedBuildings).
    ///
    /// Kamerayi **oynatmaz**. Eskiden 2D/3B pili ayni anda tilt de degistiriyordu;
    /// kullanici yalniz binalari acmak isterken harita gereksiz yere egilip
    /// yakinlasiyordu. Egim artik yalniz navigasyonun kendi akisinda degisir.
    func setElevatedBuildings(_ enabled: Bool) {
        guard is3DEnabled != enabled else { return }
        is3DEnabled = enabled
        mapService.setMapDimension(is3D: enabled)
    }
    
    /// Attaches traffic layer (internal helper)
    private func attachTrafficLayer() {
        let isRouting = (navigationState == .navigating)
        super.attachTrafficLayer(isRoutingStarted: isRouting)
        
        // Bring traffic layer to front after attaching
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) { [weak self] in
            self?.placeTrafficLayerAboveBase()
        }
    }
    
    // Note: detachTrafficLayer() is inherited from BaseMapViewModel, no need to override
    
    // MARK: - Theme Management
    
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
            self.currentTheme = theme
            self.applyTheme(theme)
        }
    }
    
    /// Loads initial theme from settings
    private func loadInitialTheme() {
        currentTheme = SettingsManager.shared.carPlayTheme
    }
    
    
    private var deviceSystemTheme: String {
        let style = UIScreen.main.traitCollection.userInterfaceStyle
        guard style != .unspecified else { return mapService.getSystemTheme() }
        return style == .dark ? "dark" : "light"
    }

    /// Applies theme to map
    func applyTheme(_ themeSetting: String) {
        guard let mapView = mapView else { return }
        
        let themeToApply: String
        if themeSetting == "auto" {
            // Auto mode: use system theme
            themeToApply = deviceSystemTheme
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
    
    private func setupMapTypeObserver() {
        if let observer = mapTypeObserver {
            NotificationCenter.default.removeObserver(observer)
        }
        
        mapTypeObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("MapTypeChanged"),
            object: nil,
            queue: .main
        ) { [weak self] notification in
            guard let self = self,
                  let rawValue = notification.userInfo?["mapType"] as? String,
                  let mapType = AppMapType(rawValue: rawValue),
                  let mapView = self.mapView else { return }
            
            self.mapOperationQueue.async { [weak self] in
                guard let self = self else { return }
                DispatchQueue.main.async {
                    self.mapService.changeMapType(to: mapView, mapType: mapType)
                }
            }
        }
    }

    private func setupPoiVisibilityObserver() {
        if let observer = poiVisibilityObserver {
            NotificationCenter.default.removeObserver(observer)
        }

        poiVisibilityObserver = NotificationCenter.default.addObserver(
            forName: SettingsManager.poiVisibilityChangedNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            guard let self = self, let mapView = self.mapView else { return }

            let themeToApply: String
            if self.currentTheme == "auto" {
                themeToApply = self.deviceSystemTheme
            } else {
                themeToApply = self.currentTheme
            }

            self.mapOperationQueue.async { [weak self] in
                guard let self = self else { return }
                DispatchQueue.main.async {
                    self.mapService.reloadVectorTileLayer(to: mapView, theme: themeToApply)
                }
            }
        }
    }

    /// Changes theme and saves to settings
    func changeTheme(_ theme: String) {
        SettingsManager.shared.carPlayTheme = theme
        currentTheme = theme
        applyTheme(theme)
    }
    
    /// Gets theme display name
    func getThemeDisplayName(_ theme: String) -> String {
        switch theme {
        case "light": return "Açık"
        case "dark": return "Koyu"
        case "auto": return "Sistem"
        default: return "Sistem"
        }
    }

    /// Saves the current preview destination as a favorite location.
    func saveCurrentDestinationAsFavorite(kind: FavoriteStorageKind = .regular) {
        guard let coordinate = selectedDestination ?? routeResult?.geometry.last else { return }

        if let poi = selectedPOI {
            let favorite = SearchResult(
                name: destinationName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? poi.name : destinationName,
                address: poi.address,
                coordinate: coordinate,
                category: poi.category,
                distance: nil,
                type: poi.type,
                mahalle: poi.mahalle,
                ilce: poi.ilce,
                il: poi.il,
                csb: poi.csb,
                poiadi: poi.poiadi,
                buildingNO: poi.buildingNO,
                phone: poi.phone,
                isNightPharmacy: poi.isNightPharmacy,
                dutyStart: poi.dutyStart,
                dutyEnd: poi.dutyEnd,
                code: poi.code,
                rawAddress: poi.rawAddress,
                searchResultId: poi.searchResultId,
                searchResultType: poi.searchResultType,
                searchSource: poi.searchSource,
                searchIsUserData: poi.searchIsUserData,
                searchHistoryDate: poi.searchHistoryDate,
                searchPoiBrandId: poi.searchPoiBrandId,
                searchBrandIds: poi.searchBrandIds,
                searchPoiSubCategoryId: poi.searchPoiSubCategoryId,
                searchWkt: poi.searchWkt,
                searchRawPayload: poi.searchRawPayload,
                searchDetailPayload: poi.searchDetailPayload,
                iconName: poi.iconName,
                iconColorHex: poi.iconColorHex
            )
            searchPersistenceService.saveFavorite(favorite, kind: kind)
            return
        }

        let trimmedName = destinationName.trimmingCharacters(in: .whitespacesAndNewlines)
        let fallbackName: String
        switch kind {
        case .home:
            fallbackName = trimmedName.isEmpty ? "Ev" : trimmedName
        case .work:
            fallbackName = trimmedName.isEmpty ? "İş" : trimmedName
        case .regular:
            fallbackName = trimmedName.isEmpty ? "Favori Konum" : trimmedName
        }
        let favorite = SearchResult(
            name: fallbackName,
            address: trimmedName.isEmpty ? nil : trimmedName,
            coordinate: coordinate,
            type: "address",
            rawAddress: trimmedName.isEmpty ? nil : trimmedName,
            searchResultType: "address",
            searchSource: "address"
        )
        searchPersistenceService.saveFavorite(favorite, kind: kind)
    }
    
    // MARK: - POI Marker Interactions
    
    /// Selects a POI, focuses map and opening the detail sheet
    func selectPOI(_ result: SearchResult) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            
            // Set selected POI
            self.selectedPOI = result

            // Hide the results list
            self.isPOIResultsSheetPresented = false

            self.clearIntermediateStops()
            
            // Add destination marker and popup balloon
            self.addDestinationMarker(at: result.coordinate)

            // Set destination for the route sheet
            self.selectedDestination = result.coordinate
            self.destinationName = result.name
            self.destinationStopId = UUID()
            self.isStartFromCurrentLocation = true
            self.routeResult = nil
            self.applyDefaultRouteTypeFromSettings()

            // Focus on the POI
            self.focusOn(coordinate: result.coordinate, zoom: Constants.Map.closeZoom)

            // Open route sheet with POI info
            withAnimation(.easeInOut(duration: 0.3)) {
                self.isRouteSheetPresented = true
            }
        }
    }
    
    /// Handles click on a POI marker (legacy signature kept for external callers)
    func handlePOIMarkerClick(marker: YBMarker) {
        let metaData = marker.getMetaData()
        guard let idString = metaData?.get("id")?.getString() else { return }
        handlePOIElementClick(markerId: idString)
    }

    /// Handles clicks on POI markers OR their balloon popups (both share the same id metadata).
    func handlePOIElementClick(markerId: String) {
        guard let result = poiMarkers[markerId] else { return }
        DispatchQueue.main.async {
            if self.navigationState == .navigating && !self.isCarMode {
                self.poiStopConfirmation = result
            } else {
                self.poiNewRouteConfirmation = result
            }
        }
    }

    private func attachMapPoiClickListener(to layer: YBVectorTileLayer) {
        let listener = MapPoiTileEventListener()
        listener?.viewModel = self
        listener?.layer = layer
        layer.setVectorTileEventListener(listener)
        mapPoiTileEventListener = listener
    }

    func routeToMapPoi(longitude: Double, latitude: Double, name: String) {
        guard locationManager.currentLocation != nil else {
            incidentSubmitToast = "Konumunuz henüz alınamadı"
            return
        }
        guard canSelectDestinationFromMap else { return }
        mapPoiDetails.dismiss()
        handleLongPress(
            at: CLLocationCoordinate2D(latitude: latitude, longitude: longitude),
            destinationName: name
        )
    }

    /// Confirms user's intent to route to the tapped POI. Stops active nav and starts a new route.
    func startNewRouteFromPOI(_ poi: SearchResult) {
        poiNewRouteConfirmation = nil
        clearPOIMarkers()

        if navigationState == .navigating {
            stopNavigation()
        }

        // Onay alert'te verildi; konum sheet'i yeniden sormadan önizleme açılır.
        selectSearchResult(poi, opensLocationSheet: false)
    }

    // MARK: - Incident Report Submission

    /// Android ile aynı: türe dokununca onay sorulmadan gönderilir; sheet hemen kapanır,
    /// sonuç toast'ta gösterilir.
    func selectIncidentType(_ type: IncidentType) {
        guard isIncidentReportSheetPresented, !isIncidentSubmitting else { return }
        pendingIncidentType = type
        submitIncidentReport()
        dismissIncidentFlow()
    }

    func dismissIncidentFlow() {
        pendingIncidentType = nil
        isIncidentReportSheetPresented = false
    }

    func submitIncidentReport() {
        guard let type = pendingIncidentType else { return }
        guard !isIncidentSubmitting else { return }

        let location = locationManager.gpsLocationSource?.getLastLocation()
        let route = navigationService.activeNavigationResult

        isIncidentSubmitting = true
        Logger.log("[Incident] Submit başladı type=\(type.title)", level: .info)

        TrafficEventReportService.shared.report(
            type: type,
            location: location,
            route: route,
            logPrefix: "report(phone)"
        ) { [weak self] result in
            guard let self else { return }
            self.isIncidentSubmitting = false

            if result == .accepted {
                UINotificationFeedbackGenerator().notificationOccurred(.success)
                Logger.log("[Incident] Gönderim başarılı: \(type.title)", level: .info)
                self.incidentSubmitToast = String(localized: "\"\(type.title)\" bildiriminiz gönderildi.", bundle: LanguageChangeHelper.bundle)
                self.pendingIncidentType = nil
                self.isIncidentReportSheetPresented = false
            } else {
                UINotificationFeedbackGenerator().notificationOccurred(.error)
                Logger.log("[Incident] Gönderim başarısız: \(result)", level: .warning, endpointName: "traffic_event_report")
                self.incidentSubmitToast = result.userMessage
            }
        }
    }
    
    /// Handles general map clicks (including base map POIs)
    override func setMapView(_ mapView: YolbilMapViewProtocol) {
        super.setMapView(mapView)
        // Radar/koridor işaret kartı telefon haritasının üstünde çizilir.
        SpeedEnforcementCallout.shared.mapView = mapView
    }

    func handleMapClick(clickInfo: YBMapClickInfo) {
        // Boş haritaya dokunmak açık radar/koridor kartını kapatır (işaret dokunuşu SDK'da tüketilir).
        SpeedEnforcementCallout.shared.close()
        guard let mapView = self.mapView else { return }

        // Favorite picking owns the map while it is active.
        if favoritePickingKind != nil {
            moveFavoritePickingPin(to: clickInfo.getClickPos())
            return
        }

        // Street View kapsama kipi acikken dokunma sokak secimine gider.
        if streetViewSession.consumeMapClick(clickInfo) {
            return
        }

        // Handle developer mock location first (if enabled)
        if developerModeEnabled {
            applyDeveloperMockLocation(mapPos: clickInfo.getClickPos())
            return
        }
        
        let settings = SettingsManager.shared
        
        // 1. Distance Measurement Tool
        if settings.distanceToolEnabled {
            if activeMeasureMode != .distance {
                activeMeasureMode = .distance
                MapMeasurementController.shared.activate(mapView: mapView, mode: .distance)
                MapMeasurementController.shared.onUpdateUI = { [weak self] summary in
                    DispatchQueue.main.async {
                        self?.measurementSummary = summary
                    }
                }
            }
            MapMeasurementController.shared.handleMapClick(clickInfo: clickInfo, mode: .distance, mapView: mapView)
            return
        }
        
        // 2. Area Measurement Tool
        if settings.areaToolEnabled {
            if activeMeasureMode != .area {
                activeMeasureMode = .area
                MapMeasurementController.shared.activate(mapView: mapView, mode: .area)
                MapMeasurementController.shared.onUpdateUI = { [weak self] summary in
                    DispatchQueue.main.async {
                        self?.measurementSummary = summary
                    }
                }
            }
            MapMeasurementController.shared.handleMapClick(clickInfo: clickInfo, mode: .area, mapView: mapView)
            return
        }
        
        // If tools are disabled, clear points
        if activeMeasureMode != .none {
            activeMeasureMode = .none
            MapMeasurementController.shared.deactivate(mapView: mapView)
            self.measurementSummary = nil
        }
        
        // If we clicked on the map background, but not a marker
        // (Markers are handled by POIMarkerEventListener)
        print("PhoneMapViewModel: Map background clicked at \(clickInfo.getClickPos().getX()), \(clickInfo.getClickPos().getY())")
        
        // Check for map features (POIs) at this position
        // This is a more advanced SDK feature, for now we just log it
        // and ensure the click isn't swallowed
    }
    
    // MARK: - Favorite picking

    /// Starts picking a favorite address on the map. The pin starts at the favorite being edited,
    /// then at the stored home/work entry, and otherwise at the user's current position.
    /// - Parameter editing: the favorite to replace; required when editing a plain favorite,
    ///   since those are a list rather than a single slot.
    func startFavoritePicking(kind: FavoriteStorageKind, editing: SearchResult? = nil) {
        let existing: SearchResult?
        if let editing {
            existing = editing
        } else {
            switch kind {
            case .home: existing = searchPersistenceService.getHomeFavorite()
            case .work: existing = searchPersistenceService.getWorkFavorite()
            case .regular: existing = nil
            }
        }
        editingFavoriteSnapshot = kind == .regular ? editing : nil

        let start: YBMapPos?
        if let existing {
            start = YBMapPos(x: existing.coordinate.longitude, y: existing.coordinate.latitude)
        } else if let current = locationManager.currentLocation?.coordinate {
            start = YBMapPos(x: current.longitude, y: current.latitude)
        } else {
            start = nil
        }

        favoritePickingKind = kind
        favoritePickingResult = nil
        // The persistent marker of the edited kind is hidden, otherwise it stacks with the pin.
        suppressedFavoriteMarkerKind = kind
        refreshFavoriteMarkers()
        clearSearch()

        guard let start else { return }
        mapView?.setFocus(start, durationSeconds: 0.3)
        moveFavoritePickingPin(to: start)
    }

    func cancelFavoritePicking() {
        favoritePickingKind = nil
        favoritePickingResult = nil
        favoritePickingIsResolving = false
        editingFavoriteSnapshot = nil
        removeFavoritePickingPin()
        suppressedFavoriteMarkerKind = nil
        refreshFavoriteMarkers()
    }

    /// Stores the resolved address under the picked kind. Returns false when nothing is resolved yet.
    @discardableResult
    func saveFavoritePicking() -> Bool {
        guard let kind = favoritePickingKind, let result = favoritePickingResult else { return false }
        // Home and work overwrite their single slot; a plain favorite is a list entry, so the
        // edited original is removed before the new one is stored.
        if let editingFavoriteSnapshot {
            searchPersistenceService.removeFavorite(editingFavoriteSnapshot, kind: kind)
        }
        searchPersistenceService.saveFavorite(result, kind: kind)
        cancelFavoritePicking()
        // The favorite set changed, so the durations are recomputed instead of showing stale ones.
        FavoriteEtaStore.shared.refresh(force: true)
        return true
    }

    private func moveFavoritePickingPin(to position: YBMapPos) {
        showFavoritePickingPin(at: position)
        favoritePickingIsResolving = true
        favoritePickingRequestId &+= 1
        let requestId = favoritePickingRequestId
        let coordinate = CLLocationCoordinate2D(latitude: position.getY(), longitude: position.getX())
        gatewaySearchService.reverseGeocode(
            longitude: position.getX(),
            latitude: position.getY(),
            withGeometry: true,
            bufferMeters: 200.0
        ) { [weak self] result in
            DispatchQueue.main.async {
                guard let self, self.favoritePickingKind != nil else { return }
                // A slower reply for an earlier tap must not overwrite the point picked since.
                guard requestId == self.favoritePickingRequestId else { return }
                self.favoritePickingIsResolving = false

                var picked: SearchResult?
                if case .success(let detail) = result, let item = detail?.item {
                    picked = item
                }
                // The reverse geocode snaps to the nearest address, but the favorite has to sit
                // where the user tapped, so the tapped coordinate always wins. When the lookup
                // finds nothing the point is still usable, matching Android, which falls back to
                // an empty address rather than blocking the save.
                if picked == nil {
                    picked = SearchResult(
                        name: Self.coordinateLabel(for: coordinate),
                        address: nil,
                        coordinate: coordinate
                    )
                }
                picked?.coordinate = coordinate
                self.favoritePickingResult = picked
            }
        }
    }

    private static func coordinateLabel(for coordinate: CLLocationCoordinate2D) -> String {
        String(format: "%.5f, %.5f", coordinate.latitude, coordinate.longitude)
    }

    private func showFavoritePickingPin(at position: YBMapPos) {
        guard let markerDataSource else { return }
        removeFavoritePickingPin()
        let builder = YBMarkerStyleBuilder()
        // Same pin artwork and size as the Android favorite picker.
        builder?.setSize(50)
        if let image = Self.favoritePinImage(for: favoritePickingKind ?? .home),
           let bitmap = YBBitmapUtils.createBitmap(from: image) {
            builder?.setBitmap(bitmap)
        }
        guard let style = builder?.buildStyle(),
              let marker = YBMarker(pos: position, style: style) else { return }
        markerDataSource.add(marker)
        favoritePickingMarker = marker
    }

    /// Same precondition as the long press gesture (`YBMapViewRepresentable`).
    /// Ekran yönü değişince kamera ve yön mesafesini yeniler.
    override func refreshNavigationCameraGeometry() {
        super.refreshNavigationCameraGeometry()
        guard navigationState == .navigating, let mapView = mapView else { return }
        refreshSnapProxyCameraGeometry(for: mapView)
    }

    override var canSelectDestinationFromMap: Bool {
        navigationState != .navigating && !isRouteSheetPresented && activeMeasureMode == .none
    }

    override func openFavoriteDestination(_ favorite: SearchResult, kind: FavoriteStorageKind) {
        if isAddingStop {
            handleLongPress(at: favorite.coordinate)
            return
        }
        openLocationSheet(for: favorite, source: .savedPlace, savedPlaceKind: kind)
    }

    func savedPlaceFavorite(for kind: FavoriteStorageKind) -> SearchResult? {
        let favorite: SearchResult?
        switch kind {
        case .home: favorite = searchPersistenceService.getHomeFavorite()
        case .work: favorite = searchPersistenceService.getWorkFavorite()
        case .regular: favorite = nil
        }
        guard let favorite,
              favorite.coordinate.latitude != 0.0,
              favorite.coordinate.longitude != 0.0 else { return nil }
        return favorite
    }

    // MARK: - Location actions sheet (Android MapLocationSelectionLogic)

    /// Yakın noktalar için kadrajın aşırı yakınlaşmasını engeller.
    private static let locationFitMinHalfSpanDegrees = 0.0015
    private static let locationFitDurationSeconds: Float = 0.5

    /// Uzun basmada rota yerine konum aksiyon sheet'i açılır.
    func handleMapLongPress(at coordinate: CLLocationCoordinate2D) {
        if favoritePickingKind != nil || isAddingStop {
            handleLongPress(at: coordinate)
            return
        }
        openLocationSheet(forMapPoint: coordinate)
    }

    /// Konum aksiyon sheet'ini açar ve seçim pinini hazırlar.
    func openLocationSheet(
        for result: SearchResult,
        source: LocationSelection.Source,
        savedPlaceKind: FavoriteStorageKind? = nil
    ) {
        guard result.hasValidCoordinates, navigationState != .navigating else { return }

        // Önceki seçim artık geçersizdir.
        if selectedLocation != nil {
            clearLocationSelection()
        }
        locationRouteRequested = false

        let kind = savedPlaceKind ?? savedPlaceKindAt(result.coordinate)
        if kind == nil {
            addDestinationMarker(at: result.coordinate)
        }
        selectedLocation = LocationSelection(
            result: result,
            savedPlaceKind: kind,
            source: source,
            isNameResolved: source != .mapPoint
        )
    }

    /// Uzun basılan noktanın adını ters geokodlamayla sonradan doldurur.
    func openLocationSheet(forMapPoint coordinate: CLLocationCoordinate2D) {
        let placeholder = SearchResult(name: "", address: nil, coordinate: coordinate)
        openLocationSheet(for: placeholder, source: .mapPoint)
        guard let selectionId = selectedLocation?.id,
              selectedLocation?.savedPlaceKind == nil else { return }

        gatewaySearchService.reverseGeocode(
            longitude: coordinate.longitude,
            latitude: coordinate.latitude,
            withGeometry: true,
            bufferMeters: 200.0
        ) { [weak self] result in
            DispatchQueue.main.async {
                // Eski geokodlama sonuçları atılır.
                guard let self, self.selectedLocation?.id == selectionId else { return }
                guard case .success(let detail) = result, var item = detail?.item else { return }
                // Koordinat kullanıcının bastığı noktada kalır.
                item.coordinate = coordinate
                self.selectedLocation?.result = item
                self.selectedLocation?.isNameResolved = true
            }
        }
    }

    /// Sheet kapanınca gerekiyorsa rota önizleme kadrajına dönülür.
    func closeLocationSheet() {
        let returnsToPreview = isRouteSheetPresented && !locationRouteRequested
        clearLocationSelection()
        if returnsToPreview {
            refreshRoutePreviewCamera()
        }
    }

    /// Sheet kapanınca seçimi, pini ve bekleyen Başlat isteğini temizler.
    func clearLocationSelection() {
        guard let selection = selectedLocation else { return }
        // Hazırlanan Başlat isteği vazgeçildiyse iptal edilir.
        cancelLocationStartInProgress()
        pendingLocationStartRequestId = 0
        isStartingNavigationFromLocation = false

        // Başka akışa geçmeyen marker ve rota seçime aittir.
        if !isRouteSheetPresented, navigationState != .navigating,
           selection.savedPlaceKind == nil || locationRouteRequested {
            clearLocationDestination(clearingRoute: locationRouteRequested)
        }
        selectedLocation = nil
    }

    /// Yol Tarifi önizleme açar, Başlat rota hazır olunca navigasyonu başlatır.
    func startRoutingToLocation(startNavigationWhenReady: Bool) {
        guard let selection = selectedLocation,
              navigationState != .calculating,
              navigationState != .navigating else { return }

        // Ev/iş için güncel kayıt kullanılır.
        let target = selection.savedPlaceKind.flatMap(savedPlaceFavorite(for:)) ?? selection.result
        locationRouteRequested = true
        isStartingNavigationFromLocation = false
        let requestId: UInt64
        if startNavigationWhenReady {
            lastLocationStartRequestId += 1
            requestId = lastLocationStartRequestId
        } else {
            requestId = 0
        }
        pendingLocationStartRequestId = requestId

        // Rota her zaman mevcut konumdan başlar.
        startPointName = ""
        startPointCoordinate = nil

        // Ev/iş ve çözülmemiş uzun basmada ad eski akıştan gelir.
        let trimmedName = target.name.trimmingCharacters(in: .whitespacesAndNewlines)
        let name: String? = selection.savedPlaceKind == nil && selection.isNameResolved && !trimmedName.isEmpty
            ? trimmedName
            : nil

        // Yol Tarifi akışı önizleme açınca seçimi kapatır.
        handleLongPress(
            at: target.coordinate,
            onRouteReady: startNavigationWhenReady ? { [weak self] in
                self?.onLocationStartRouteReady(requestId: requestId)
            } : nil,
            destinationName: name,
            // Rota hazır olunca doğrudan rota kadrajına geçilir.
            focusesDestination: false
        )
        if selection.source == .search {
            // Arama sonucu bilgisi önizleme kartında kalır.
            selectedPOI = target
        }
    }

    /// Kamerayı kullanıcı ve seçilen konumu birlikte gösterecek şekilde ayarlar.
    func fitLocationSelectionOnMap(topInset: CGFloat) {
        guard let selection = selectedLocation,
              let mapView = mapView,
              locationSheetHeight > 0,
              // Rota akışında mevcut kamera davranışı korunur.
              !locationRouteRequested,
              navigationState == .idle else { return }

        var points = [selection.result.coordinate]
        if let current = locationManager.currentLocation?.coordinate {
            points.append(current)
        }
        let lats = points.map(\.latitude)
        let lons = points.map(\.longitude)
        guard let minLat = lats.min(), let maxLat = lats.max(),
              let minLon = lons.min(), let maxLon = lons.max() else { return }
        let centerLat = (minLat + maxLat) / 2
        let centerLon = (minLon + maxLon) / 2
        let halfLat = max((maxLat - minLat) / 2, Self.locationFitMinHalfSpanDegrees)
        let halfLon = max((maxLon - minLon) / 2, Self.locationFitMinHalfSpanDegrees)
        let geometry = points + [
            CLLocationCoordinate2D(latitude: centerLat - halfLat, longitude: centerLon - halfLon),
            CLLocationCoordinate2D(latitude: centerLat + halfLat, longitude: centerLon + halfLon)
        ]

        // Takip kamerası kadrajı bozmasın.
        mapView.setFollowBlueDot(false)
        stopFollowingUser()
        // Kuşbakışı kadraj daha stabil olur.
        mapView.setTilt(Constants.Map.defaultTilt, durationSeconds: 0.3)

        let mapBounds = mapView.bounds
        let isLandscape = mapBounds.width > mapBounds.height
        fitGeometryOnMap(
            geometry,
            edgePadding: 56,
            topPadding: topInset,
            bottomPadding: 12,
            bottomObstruction: isLandscape
                ? min(locationSheetHeight, mapBounds.height * 0.40)
                : locationSheetHeight,
            durationSeconds: Self.locationFitDurationSeconds
        )
    }

    /// Başlat isteğinin rotası hazır. İstek hâlâ geçerliyse navigasyon başlar.
    private func onLocationStartRouteReady(requestId: UInt64) {
        guard requestId != 0, requestId == pendingLocationStartRequestId else {
            discardCancelledLocationStartRoute()
            return
        }
        pendingLocationStartRequestId = 0

        // CarPlay bağlıyken istek telefonda değil CarPlay'de başlar.
        if CarPlaySceneDelegate.isCarPlayConnected, currentRouteType != .pedestrian {
            isStartingNavigationFromLocation = false
            selectedLocation = nil
            startNavigationFromPlanner()
            return
        }

        isStartingNavigationFromLocation = true
        startNavigationFromPlanner()
    }

    /// Başlat hazırlığı sırasında vazgeçildiyse navigasyonu durdurur.
    private func cancelLocationStartInProgress() {
        guard isStartingNavigationFromLocation, navigationState == .calculating else { return }
        isStartingNavigationFromLocation = false
        Logger.log("Konum sheet'i kapatıldı: hazırlanan navigasyon iptal ediliyor.", level: .info)
        stopNavigation()
        // Geç temizlenen marker varsa yeni seçim pini geri konur.
        DispatchQueue.main.async { [weak self] in
            self?.restoreLocationSelectionPin()
        }
    }

    /// Vazgeçildikten sonra tamamlanan sahipsiz rota temizlenir.
    private func discardCancelledLocationStartRoute() {
        // Başka rota akışı başladıysa dokunulmaz.
        guard navigationState != .navigating, !isRouteSheetPresented else { return }
        clearLocationDestination(clearingRoute: true)
        // Yeni seçim pini geri konur.
        restoreLocationSelectionPin()
    }

    private func restoreLocationSelectionPin() {
        guard let selection = selectedLocation,
              selection.savedPlaceKind == nil,
              !locationRouteRequested,
              navigationState != .navigating else { return }
        addDestinationMarker(at: selection.result.coordinate)
    }

    private func clearLocationDestination(clearingRoute: Bool) {
        clearDestinationMarker()
        selectedDestination = nil
        destinationName = ""
        if clearingRoute {
            clearRoute()
            mapInteractionManager.isRoutePreviewActive = false
        }
    }

    /// Seçilen konum kayıtlı ev/iş adresine denk geliyorsa o kaydın türünü döndürür.
    private func savedPlaceKindAt(_ coordinate: CLLocationCoordinate2D) -> FavoriteStorageKind? {
        [FavoriteStorageKind.home, .work].first { kind in
            guard let favorite = savedPlaceFavorite(for: kind) else { return false }
            return Self.coordinatesMatch(favorite.coordinate, coordinate)
        }
    }

    private func removeFavoritePickingPin() {
        if let favoritePickingMarker {
            markerDataSource?.remove(favoritePickingMarker)
        }
        favoritePickingMarker = nil
    }

    func clearMeasurements() {
        activeMeasureMode = .none
        SettingsManager.shared.distanceToolEnabled = false
        SettingsManager.shared.areaToolEnabled = false
        MapMeasurementController.shared.deactivate(mapView: mapView)
        measurementSummary = nil
    }

    func beginMeasurement(_ mode: MeasureMode) {
        guard let mapView = mapView else { return }

        switch mode {
        case .distance:
            SettingsManager.shared.distanceToolEnabled = true
            SettingsManager.shared.areaToolEnabled = false
        case .area:
            SettingsManager.shared.areaToolEnabled = true
            SettingsManager.shared.distanceToolEnabled = false
        case .none:
            clearMeasurements()
            return
        }

        activeMeasureMode = mode
        MapMeasurementController.shared.onUpdateUI = { [weak self] summary in
            DispatchQueue.main.async {
                self?.measurementSummary = summary
            }
        }
        MapMeasurementController.shared.activate(mapView: mapView, mode: mode)
    }
    
    func undoMeasurement() {
        if activeMeasureMode != .none {
            MapMeasurementController.shared.undoLastPoint(mode: activeMeasureMode)
        }
    }
}

/// Event listener for POI marker clicks
class POIMarkerEventListener: YBVectorElementEventListener {
    weak var viewModel: PhoneMapViewModel?

    override func onVectorElementClicked(_ clickInfo: YBVectorElementClickInfo!) -> Bool {
        // Returning false during favorite picking lets the click fall through to the map
        // listener, which moves the pin instead of opening the POI sheet.
        if viewModel?.favoritePickingKind != nil { return false }
        guard let element = clickInfo?.getVectorElement() else { return false }
        guard element.containsMetaDataKey("id") else { return false }
        guard let idString = element.getMetaDataElement("id")?.getString() else {
            return false
        }
        viewModel?.handlePOIElementClick(markerId: idString)
        return true
    }
}

/// General map event listener for clicks and interactions
class PhoneMapEventListener: YBMapEventListener {
    weak var viewModel: PhoneMapViewModel?
    
    override func onMapClicked(_ clickInfo: YBMapClickInfo!) {
        guard let viewModel = viewModel, let clickInfo = clickInfo else { return }
        
        DispatchQueue.main.async {
            viewModel.handleMapClick(clickInfo: clickInfo)
        }
    }
    
    override func onMapMoved() {
        if let suppressUntil = viewModel?.suppressProgrammaticMapMoveUntil,
           suppressUntil > Date() {
            return
        }

        DispatchQueue.main.async { [weak self] in
            guard let viewModel = self?.viewModel else { return }
            viewModel.mapInteractionManager.resetInactivityTimer()

            if viewModel.mapInteractionManager.isPanning {
                viewModel.stopFollowingUser()
            }
        }
    }
    
    // Android parity: YolbilNavigationUsage.kt → onMapInteraction
    // Haritada pan/zoom/rotate etkileşimi algılandığında takip modunu kapat
    override func onMapInteraction(_ mapInteractionInfo: YBMapInteractionInfo!) {
        guard let viewModel = viewModel, let info = mapInteractionInfo else { return }

        if info.isPanAction() || info.isZoomAction() || info.isRotateAction() {
            DispatchQueue.main.async {
                viewModel.stopFollowingUser()
            }
        }
    }
}

private extension UIColor {
    convenience init?(hexString: String) {
        let hex = hexString.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        var int: UInt64 = 0
        guard Scanner(string: hex).scanHexInt64(&int) else {
            return nil
        }

        let a, r, g, b: UInt64
        switch hex.count {
        case 3:
            (a, r, g, b) = (255, (int >> 8) * 17, (int >> 4 & 0xF) * 17, (int & 0xF) * 17)
        case 6:
            (a, r, g, b) = (255, int >> 16, int >> 8 & 0xFF, int & 0xFF)
        case 8:
            (a, r, g, b) = (int >> 24, int >> 16 & 0xFF, int >> 8 & 0xFF, int & 0xFF)
        default:
            return nil
        }

        self.init(
            red: CGFloat(r) / 255.0,
            green: CGFloat(g) / 255.0,
            blue: CGFloat(b) / 255.0,
            alpha: CGFloat(a) / 255.0
        )
    }
}
