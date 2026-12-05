//
//  NavigationService.swift
//  Yolbil Navigasyon
//
//  Navigation service for CarPlay using YBYolbilNavigationBundle
//

import Foundation
import CoreLocation
import YolbilMobileSDK
import INVSensorManager
import AVFoundation

/// Navigation state
enum NavigationState: Equatable {
    case idle
    case calculating
    case navigating
    case error(String)
    
    static func == (lhs: NavigationState, rhs: NavigationState) -> Bool {
        switch (lhs, rhs) {
        case (.idle, .idle), (.calculating, .calculating), (.navigating, .navigating):
            return true
        case (.error(let lhsMessage), .error(let rhsMessage)):
            return lhsMessage == rhsMessage
        default:
            return false
        }
    }
}

enum RouteProgressRemainingInfoSource {
    case navigationCommand
    case routeProgress
}

struct RouteProgressRemainingInfo {
    let distanceMeters: Double
    let durationSeconds: Double
    let source: RouteProgressRemainingInfoSource
}

/// Navigation service for managing routes and turn-by-turn navigation
struct NavigationSessionContext {
    let routeType: String
    let routeId: String

    static func newDirectNavigation(routeType: String) -> NavigationSessionContext {
        NavigationSessionContext(routeType: routeType, routeId: UUID().uuidString)
    }
}

class NavigationService {

    private var navigationBundle: YBYolbilNavigationBundle? {
        didSet {
            guard oldValue !== navigationBundle else { return }
            navigationBundle?.setTrafficEventDefaultAlertPolicy(TrafficEventSDK.makeAlertPolicy())
            navigationBundle?.setTrafficEventPopupsEnabled(true)
            // Dinleyici yeni pakete taşınır.
            if trafficEventAlertListener != nil {
                oldValue?.setTrafficEventAlertListener(nil)
            }
            if let trafficEventAlertListener {
                navigationBundle?.setTrafficEventAlertListener(trafficEventAlertListener)
            }
            // Hız koridoru: hız denetimi açık paket bağlanır; bırakılan paket susturulur.
            SpeedEnforcementController.shared.bundleChanged(from: oldValue, to: navigationBundle,
                                                            car: mapView is YBCarPlayMapView)
            // Telefonda trafik olayı kartı (CarPlay kendi dinleyicisini kullanır).
            if !(mapView is YBCarPlayMapView) {
                PhoneTrafficEventAlerts.shared.bundleChanged(to: navigationBundle)
            }
        }
    }

    /// Yalnız CarPlay atar; telefonda uyarıları PhoneTrafficEventAlerts gösterir.
    var trafficEventAlertListener: YBTrafficEventAlertListener? {
        didSet {
            guard oldValue !== trafficEventAlertListener else { return }
            navigationBundle?.setTrafficEventAlertListener(trafficEventAlertListener)
        }
    }

    /// Durum Bildir için sürülen rota.
    private(set) var activeNavigationResult: YBNavigationResult?
    private var addedNavigationLayers: [YBLayer] = []
    private var commandListener: YBCommandListener?
    private weak var mapView: YolbilMapViewProtocol?
    private var narrator: AssetsVoiceNarrator? {
        didSet {
            // Radar/koridor uyarıları telefonun ses paketi oynatıcısında çalar.
            if let phone = narrator as? PhoneVoiceNarrator {
                SpeedEnforcementController.shared.phoneNarrator = phone
            } else if let old = oldValue as? PhoneVoiceNarrator,
                      SpeedEnforcementController.shared.phoneNarrator === old {
                SpeedEnforcementController.shared.phoneNarrator = nil
            }
        }
    }
    private var isStopping: Bool = false // Flag to prevent race conditions
    private var isStartingNavigation: Bool = false // Flag to prevent concurrent start attempts
    private var isDestinationStopScheduled: Bool = false
    private var destinationStopWorkItem: DispatchWorkItem?
    private var betterRouteTransitionResetWorkItem: DispatchWorkItem?
    private var navigationCalculationTask: DispatchWorkItem? // Track async calculation task
    private let navigationLock = NSLock() // Thread-safe navigation state access
    private var navigationSessionId: String = ""
    private let routeProgressStateLock = NSLock()
    private let routeProgressNativeCallLock = NSLock()
    private var hasUsableRouteProgress = false
    private var routeProgressSessionStartedUptime: TimeInterval = 0
    private var lastUsableRouteProgressUptime: TimeInterval = 0
    private var lastUsableRouteProgressPointer: UnsafeMutableRawPointer?
    private var routeProgressSessionGeneration: UInt64 = 0
    private let routeProgressCommandFallbackTimeout: TimeInterval = 60

    var snapLocationSourceProxy: YBLocationSourceSnapProxy?

    private var lastRouteEnd: CLLocationCoordinate2D?
    private var lastRouteType: RouteType = .car
    private var lastLocationSource: GPSLocationSource?
    private var restartCompletion: ((Bool, RouteProgressRemainingInfo?) -> Void)?

    private var isCarPlayActive: Bool {
        SharedNavigationState.shared.navigationSource == "carplay"
    }

    // The SDK may emit intermediate stop/start callbacks during better-route promotion.
    // Keep the active navigation session until recalculation completes.
    var isBetterRouteTransition = false

    private var voiceSettingsObserver: NSObjectProtocol?
    private var driverAlertSettingsObserver: NSObjectProtocol?
    /// Aktif paketin rota tipi; yaya rotasında rota üstü uyarılar açılmaz.
    private(set) var navigationRouteType: RouteType = .car


    private var lastRouteProgressLogSignature: String?

    var navigationState: NavigationState = .idle
    var isSimulationRunning: Bool = false
    var onStateChanged: ((NavigationState) -> Void)?
    var onCommandReceived: ((YBNavigationCommand) -> Void)? // Callback when navigation command is ready
    var onCommandDistanceChanged: ((Int) -> Void)? // Callback when command distance changes (in meters)
    var onCommandRemainingTimeChanged: ((Double) -> Void)? // Callback when remaining time changes (in seconds)
    var onRouteDrawn: ((CLLocationCoordinate2D) -> Void)? // Callback when route is drawn
    var onInstructionsLoaded: (([Double], [String], [Double], [String]) -> Void)? // Callback when route instructions are loaded
    var onRouteProgressReset: (() -> Void)?
    var onRouteProgressUpdated: ((RouteProgressRemainingInfo) -> Void)?
    var onNavigationStarted: (() -> Void)? // Callback when navigation starts
    var onNavigationWillRecalculate: (() -> Void)? // Callback when navigation will recalculate
    var onNavigationRecalculated: ((YBNavigationResult?) -> Void)? // Callback when navigation recalculates
    var onDestinationReached: (() -> Void)? // Callback when destination is reached
    var onRoutingPointsReady: ((YBMapPosVector) -> Void)? // Callback when routing points are ready (for snap proxy)

    init() {
        // Ses Ayarları'ndaki seçim değişince aktif navigasyon anında yeni sese geçsin.
        voiceSettingsObserver = NotificationCenter.default.addObserver(
            forName: SettingsManager.voiceSettingsChangedNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.applyVoiceSettingsToActiveNavigation()
        }
        driverAlertSettingsObserver = NotificationCenter.default.addObserver(
            forName: SettingsManager.driverAlertSettingsChangedNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.applyDriverAlertSettingsToActiveNavigation()
        }
    }

    deinit {
        if let voiceSettingsObserver {
            NotificationCenter.default.removeObserver(voiceSettingsObserver)
        }
        if let driverAlertSettingsObserver {
            NotificationCenter.default.removeObserver(driverAlertSettingsObserver)
        }
    }

    /// Pre-warms the navigation service by triggering SDK initialization
    func preWarm() {
        DispatchQueue.global(qos: .utility).async {
            // Building a dummy bundle to trigger native library loading and caching
            let gps = GPSLocationSource()
            let builder: YBYolbilNavigationBundleBuilder?
            if Constants.API.useGatewayNavigation {
                let gatewayBuilder = YBGatewayNavigationBundleBuilder(
                    baseUrl: Constants.API.navigationRouteBaseURL,
                    locationSource: gps,
                    type: YBRouteType(rawValue: 1)!
                )
                ServicesOptV2Routing.configureAuthorization(on: gatewayBuilder)
                gatewayBuilder?.setRouteProfile("car")
                if !Constants.API.gatewayManifestProfile.isEmpty {
                    gatewayBuilder?.setManifestProfile(Constants.API.gatewayManifestProfile)
                }
                gatewayBuilder?.setTrafficAwareRouteDrawingEnabled(true)
                gatewayBuilder?.setMode(Constants.API.gatewayNavigationMode)
                gatewayBuilder?.setAllowUturns(Constants.API.gatewayAllowUturns)
                gatewayBuilder?.setSnapAvoidance(Constants.API.gatewaySnapAvoidance)
                gatewayBuilder?.setGetSegments(Constants.API.gatewayGetSegments)
                gatewayBuilder?.setMaxAlternatives(0)
                gatewayBuilder?.setRouteProgressEnabled(false)
                builder = gatewayBuilder
            } else {
                builder = YBYolbilNavigationBundleBuilder(
                    baseUrl: Constants.API.host,
                    accountId: Constants.API.accountId,
                    applicationCode: Constants.API.appCode,
                    locationSource: gps
                )
            }
            _ = builder?.build()
            Logger.log("NavigationService: Pre-warmed navigation SDK", level: .info)
        }
    }
    
    private func toYBRouteType(_ type: RouteType) -> YBRouteType {
        switch type {
        case .car:
            return YBRouteType(rawValue: 1)!
        case .pedestrian:
            return YBRouteType(rawValue: 2)!
        case .truck:
            return YBRouteType(rawValue: 3)!
        }
    }
    
    /// Get navigation object for accessing navigation state
    func getNavigation() -> YBNavigation? {
        return navigationBundle?.getNavigation()
    }

    /// Android parity: while Route Progress is enabled, remaining values are sourced
    /// from the progress endpoint. A navigation-command fallback is allowed only when
    /// a previously working progress feed has been unavailable for 60 seconds.
    func resolveRemainingRouteInfo(command: YBNavigationCommand) -> RouteProgressRemainingInfo? {
        let commandInfo = RouteProgressRemainingInfo(
            distanceMeters: command.getTotalDistanceToCommand(),
            durationSeconds: command.getRemainingTimeInSec(),
            source: .navigationCommand
        )

        // V1'de Route Progress yok; kalan süre/mesafe doğrudan SDK komutundan gelir.
        guard Constants.API.useGatewayNavigation,
              SettingsManager.shared.routeProgressRemainingInfoEnabled else {
            lastRouteProgressLogSignature = nil
            return commandInfo
        }

        if let progress = navigationBundle?.getLatestRouteProgressResult(),
           let info = validRouteProgressInfo(from: progress) {
            recordUsableRouteProgress(progress)
            if isRouteProgressFresh() {
                logUsableRouteProgress(info, origin: "latest")
                return info
            }
        }

        guard canFallbackToNavigationCommand() else {
            logRouteProgressStatus(
                signature: "waiting-for-progress",
                message: "Geçerli Route Progress yanıtı bekleniyor; navigation command kalan değerleri uygulanmadı."
            )
            return nil
        }

        logRouteProgressStatus(
            signature: "fallback-to-command",
            message: "Route Progress 60 saniyedir alınamadığı için navigation command değerlerine geçildi.",
            level: .warning
        )
        return commandInfo
    }

    private func validRouteProgressInfo(
        from progress: YBYolbilNavigationResult?
    ) -> RouteProgressRemainingInfo? {
        guard let progress,
              progress.getHttpStatusCode() == 200,
              progress.isRouteProgressResponse() else { return nil }

        let distanceMeters = progress.getRouteProgressRemainingDistanceMeters()
        let durationSeconds = progress.getRouteProgressRemainingDurationSeconds()
        guard distanceMeters.isFinite, distanceMeters >= 0,
              durationSeconds.isFinite, durationSeconds >= 0 else { return nil }

        return RouteProgressRemainingInfo(
            distanceMeters: distanceMeters,
            durationSeconds: durationSeconds,
            source: .routeProgress
        )
    }

    private func logUsableRouteProgress(
        _ info: RouteProgressRemainingInfo,
        origin: String
    ) {
        logRouteProgressStatus(
            signature: "progress:\(origin):\(String(format: "%.1f", info.distanceMeters)):\(String(format: "%.1f", info.durationSeconds))",
            message: "Route Progress kullanılıyor (\(origin)): kalan mesafe=\(info.distanceMeters)m, kalan süre=\(info.durationSeconds)sn."
        )
    }

    private func resetRouteProgressState() {
        routeProgressStateLock.lock()
        routeProgressSessionGeneration &+= 1
        hasUsableRouteProgress = false
        routeProgressSessionStartedUptime = ProcessInfo.processInfo.systemUptime
        lastUsableRouteProgressUptime = 0
        lastUsableRouteProgressPointer = nil
        routeProgressStateLock.unlock()
        lastRouteProgressLogSignature = nil
    }

    private func routeProgressGenerationSnapshot() -> UInt64 {
        routeProgressStateLock.lock()
        defer { routeProgressStateLock.unlock() }
        return routeProgressSessionGeneration
    }

    private func isCurrentRouteProgressGeneration(_ generation: UInt64) -> Bool {
        routeProgressStateLock.lock()
        defer { routeProgressStateLock.unlock() }
        return routeProgressSessionGeneration == generation
    }

    private func invalidateRouteProgressSession() {
        routeProgressStateLock.lock()
        routeProgressSessionGeneration &+= 1
        hasUsableRouteProgress = false
        routeProgressSessionStartedUptime = 0
        lastUsableRouteProgressUptime = 0
        lastUsableRouteProgressPointer = nil
        routeProgressStateLock.unlock()
        lastRouteProgressLogSignature = nil
    }

    private func recordUsableRouteProgress(_ progress: YBYolbilNavigationResult) {
        let pointer = progress.getCptr()
        routeProgressStateLock.lock()
        defer { routeProgressStateLock.unlock() }

        // getLatestRouteProgressResult may keep returning the same cached native
        // result. Only a genuinely new result refreshes the 60-second deadline.
        guard !hasUsableRouteProgress || pointer != lastUsableRouteProgressPointer else { return }
        hasUsableRouteProgress = true
        lastUsableRouteProgressUptime = ProcessInfo.processInfo.systemUptime
        lastUsableRouteProgressPointer = pointer
    }

    private func isRouteProgressFresh() -> Bool {
        routeProgressStateLock.lock()
        defer { routeProgressStateLock.unlock() }
        guard hasUsableRouteProgress else { return false }
        return ProcessInfo.processInfo.systemUptime - lastUsableRouteProgressUptime
            < routeProgressCommandFallbackTimeout
    }

    private func canFallbackToNavigationCommand() -> Bool {
        routeProgressStateLock.lock()
        defer { routeProgressStateLock.unlock() }
        let timeoutOrigin = hasUsableRouteProgress
            ? lastUsableRouteProgressUptime
            : routeProgressSessionStartedUptime
        guard timeoutOrigin > 0 else { return false }
        return ProcessInfo.processInfo.systemUptime - timeoutOrigin
            >= routeProgressCommandFallbackTimeout
    }

    @discardableResult
    private func executeSDKVoidCall(
        endpoint: String,
        summary: String,
        _ operation: @escaping () -> Void
    ) -> Bool {
        do {
            try YBExceptionWrapper.catchException {
                operation()
            }
            return true
        } catch {
            let nsError = error as NSError
            CrashlyticsReporter.recordSDKException(
                summary,
                errorCode: nsError.code,
                originalDomain: nsError.domain,
                endpointName: endpoint
            )
            return false
        }
    }

    /// SDK 0.0.00097 separates Gateway detail fetching from navigation start.
    /// This method must be called from the calculation worker; beginNavigation
    /// is then invoked on the main thread with the returned result.
    private func prepareNavigationResult(
        _ navigationResult: YBNavigationResult,
        using bundle: YBYolbilNavigationBundle,
        summary: String
    ) -> YBNavigationResult? {
        var preparedResult: YBNavigationResult?
        do {
            try YBExceptionWrapper.catchException {
                preparedResult = bundle.prepare(navigationResult)
            }
            return preparedResult
        } catch {
            let nsError = error as NSError
            CrashlyticsReporter.recordSDKException(
                summary,
                errorCode: nsError.code,
                originalDomain: nsError.domain,
                endpointName: Constants.API.navigationGatewayBaseURL
            )
            return nil
        }
    }

    private func requestImmediateRouteProgressInfo(
        navigationResult: YBNavigationResult,
        currentPoint: YBMapPos?,
        routeIndex: Int = 0
    ) {
        // Route Progress yalnız Gateway'de var; V1'de SDK boş vektör döndürür.
        guard Constants.API.useGatewayNavigation else { return }
        guard SettingsManager.shared.routeProgressRemainingInfoEnabled,
              let currentPoint,
              let expectedBundle = navigationBundle,
              let yolbilResult = yolbilNavigationResult(from: navigationResult) else {
            logRouteProgressStatus(
                signature: "immediate-request-missing-input",
                message: "Immediate Route Progress isteği için konum veya YolbilNavigationResult alınamadı.",
                level: .warning
            )
            return
        }
        let generation = routeProgressGenerationSnapshot()

        // Both navigation start paths execute on a background calculation queue.
        // Serialize this SDK call with stopNavigation; running refresh concurrently
        // with the SDK's asynchronous begin setup corrupts native route state.
        routeProgressNativeCallLock.lock()
        defer { routeProgressNativeCallLock.unlock() }

        guard isCurrentRouteProgressGeneration(generation),
              navigationBundle === expectedBundle,
              !isStopping else { return }

        logRouteProgressStatus(
            signature: "immediate-request-started",
            message: "Immediate Route Progress isteği gönderiliyor."
        )
        var results: YBNavigationResultVector?
        do {
            try YBExceptionWrapper.catchException {
                results = yolbilResult.refreshRouteProgress(
                    currentPoint,
                    checkAlternative: false,
                    allowRouteFallback: false,
                    getManifest: true,
                    // A fresh gateway route is always the primary one; an alternative
                    // must be measured on the route beginNavigation just activated.
                    preferFreshRoute: routeIndex == 0
                )
            }
        } catch {
            let nsError = error as NSError
            CrashlyticsReporter.recordNonFatal(
                "İlk Route Progress isteği başarısız: \(nsError.localizedDescription)",
                errorCode: nsError.code,
                endpointName: Constants.API.navigationGatewayBaseURL
            )
            logRouteProgressStatus(
                signature: "immediate-request-error",
                message: "İlk Route Progress isteği başarısız.",
                level: .warning
            )
            return
        }

        guard isCurrentRouteProgressGeneration(generation),
              let results, results.size() > 0,
              let rawResult = results.get(0),
              let progressResult = yolbilNavigationResult(from: rawResult) else {
            logRouteProgressStatus(
                signature: "immediate-request-empty",
                message: "Immediate Route Progress isteği boş veya dönüştürülemeyen sonuç döndürdü.",
                level: .warning
            )
            return
        }
        guard let info = validRouteProgressInfo(from: progressResult) else {
            let httpStatus = Int(progressResult.getHttpStatusCode())
            CrashlyticsReporter.recordNonFatal(
                "Immediate Route Progress result invalid",
                errorCode: httpStatus,
                endpointName: Constants.API.navigationGatewayBaseURL,
                httpStatus: httpStatus
            )
            logRouteProgressStatus(
                signature: "immediate-request-invalid:\(httpStatus)",
                message: "Immediate Route Progress sonucu geçersiz. HTTP=\(httpStatus), routeProgress=\(progressResult.isRouteProgressResponse()).",
                level: .warning
            )
            return
        }

        recordUsableRouteProgress(progressResult)
        logUsableRouteProgress(info, origin: "immediate")
        DispatchQueue.main.async { [weak self] in
            guard let self,
                  self.isCurrentRouteProgressGeneration(generation),
                  self.navigationBundle === expectedBundle,
                  !self.isStopping else { return }
            self.onRouteProgressUpdated?(info)
        }
    }

    private func yolbilNavigationResult(from result: YBNavigationResult) -> YBYolbilNavigationResult? {
        if let result = result as? YBYolbilNavigationResult { return result }
        guard let cptr = result.getCptr(),
              let polymorphic = YBNavigationResult.swigCreatePolymorphicInstance(
                cptr,
                swigOwnCObject: false
              ) else { return nil }
        return polymorphic as? YBYolbilNavigationResult
    }

    private func resetRouteProgressForNavigation() {
        resetRouteProgressState()
        guard SettingsManager.shared.routeProgressRemainingInfoEnabled else { return }

        DispatchQueue.main.async { [weak self] in
            self?.onRouteProgressReset?()
        }
    }

    private func requestInitialRouteProgress(
        for result: YBNavigationResult,
        currentCoordinate: CLLocationCoordinate2D,
        routeIndex: Int = 0
    ) {
        guard SettingsManager.shared.routeProgressRemainingInfoEnabled else { return }
        // Android passes its independently retained last GPS location. The snap
        // proxy can lose its last location when a navigation is stopped, which made
        // a second route wait for the SDK's periodic progress request.
        let currentPoint = YBMapPos(
            x: currentCoordinate.longitude,
            y: currentCoordinate.latitude
        )
        requestImmediateRouteProgressInfo(
            navigationResult: result,
            currentPoint: currentPoint,
            routeIndex: routeIndex
        )
    }

    private func logRouteProgressStatus(
        signature: String,
        message: String,
        level: LogLevel = .info
    ) {
        guard signature != lastRouteProgressLogSignature else { return }
        lastRouteProgressLogSignature = signature
        Logger.log("[RouteProgressRemainingInfo] \(message)", level: level)
    }

    /// Start navigation from current location to destination
    func startNavigation(
        mapView: YolbilMapViewProtocol,
        from start: CLLocationCoordinate2D,
        to destination: CLLocationCoordinate2D,
        routeType: RouteType = .car,
        waypoints: [CLLocationCoordinate2D] = [],
        locationSource: GPSLocationSource,
        preferredRouteIndex: Int = 0
    ) {
        Logger.log("startNavigation çağrıldı. Yol Tipi: \(routeType), Arama Indeksi: \(preferredRouteIndex)", level: .info)
        // Use lock to prevent concurrent navigation operations
        navigationLock.lock()

        // Prevent concurrent start attempts
        guard !isStartingNavigation else {
            Logger.log("startNavigation: Zaten navigasyon başlatılıyor, işlem iptal edildi.", level: .warning)
            navigationLock.unlock()
            return
        }
        isStartingNavigation = true
        navigationLock.unlock()

        let sessionContext = NavigationSessionContext.newDirectNavigation(routeType: "\(routeType)")
        navigationSessionId = sessionContext.routeId
        CrashlyticsReporter.setRouteContext(
            routeType: sessionContext.routeType,
            routeId: sessionContext.routeId
        )
        CrashlyticsReporter.setNavigationContext(
            state: "calculating",
            carPlayActive: isCarPlayActive
        )
        
        guard let options = mapView.getOptions(),
              let projection = options.getBaseProjection() else {
            CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: isCarPlayActive)
            Logger.log("NavigationService: Failed to get map projection", level: .error, endpointName: Constants.API.navigationGatewayBaseURL)
            navigationState = .error("Harita projeksiyonu alınamadı")
            onStateChanged?(navigationState)
            isStartingNavigation = false
            return
        }
        
        // Check if start and end are too close
        if areLocationsTooClose(start, destination) {
            Logger.log("NavigationService: Start and end locations are too close", level: .warning)
            navigationState = .error("Başlangıç ve bitiş noktaları çok yakın")
            onStateChanged?(navigationState)
            isStartingNavigation = false
            return
        }
        
        // Stop any previous navigation completely before starting new one
        stopNavigationInternal()
        
        // Reset stopping flag after stopping previous navigation
        isStopping = false
        isDestinationStopScheduled = false
        destinationStopWorkItem?.cancel()
        destinationStopWorkItem = nil
        
        self.mapView = mapView
        lastRouteEnd = destination
        lastRouteType = routeType
        lastLocationSource = locationSource

        continueStartNavigation(
            mapView: mapView,
            projection: projection,
            start: start,
            destination: destination,
            routeType: routeType,
            waypoints: waypoints,
            locationSource: locationSource,
            preferredRouteIndex: preferredRouteIndex
        )
    }

    /// Starts turn-by-turn navigation from the route already calculated for
    /// preview. This mirrors Android's navigationCreate -> beginNavigation flow
    /// and deliberately does not call bundle.startNavigation again.
    func startNavigation(
        mapView: YolbilMapViewProtocol,
        preparedRoute: PreparedNavigationRoute,
        currentCoordinate: CLLocationCoordinate2D,
        preferredRouteIndex: Int = 0,
        rebuildRoute: @escaping (PreparedNavigationRoute, YolbilMapViewProtocol) -> PreparedNavigationRoute?
    ) {
        Logger.log(
            "Prepared preview ile navigasyon başlatılıyor. Rota indeksi: \(preferredRouteIndex)",
            level: .info
        )

        navigationLock.lock()
        guard !isStartingNavigation else {
            Logger.log("startNavigation: Zaten navigasyon başlatılıyor, işlem iptal edildi.", level: .warning)
            navigationLock.unlock()
            return
        }
        isStartingNavigation = true
        navigationLock.unlock()

        guard let projection = mapView.getOptions()?.getBaseProjection(),
              let selected = preparedRoute.selectedResult(at: preferredRouteIndex) else {
            guard !isStopping else { isStartingNavigation = false; return }
            CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: isCarPlayActive)
            Logger.log("NavigationService: Önizleme projeksiyonu veya seçili rota alınamadı.", level: .error, endpointName: Constants.API.navigationGatewayBaseURL)
            cleanupNavigationLayerOnError()
            navigationState = .error("Önizleme rotası başlatılamadı")
            onStateChanged?(navigationState)
            isStartingNavigation = false
            return
        }

        stopNavigationInternal()
        isStopping = false
        isDestinationStopScheduled = false
        destinationStopWorkItem?.cancel()
        destinationStopWorkItem = nil
        self.mapView = mapView
        lastRouteEnd = preparedRoute.destination
        lastRouteType = preparedRoute.routeType
        lastLocationSource = preparedRoute.locationSource
        navigationBundle = preparedRoute.bundle
        navigationRouteType = preparedRoute.routeType
        RouteTollPresentation.attach(preparedRoute.bundle, to: mapView)
        navigationSessionId = preparedRoute.calculationId
        // setRouteContext, RoutingService.calculateRoutes tarafından aynı calculationId ile zaten set edildi.

        // Android-parity: listener was attached at BUILDER time (RoutingService.buildBundle).
        // We only claim ownership here so callbacks reach NavigationService — no
        // setCommandListener call because that would overwrite the SDK's internal
        // route drawer wiring established at build time.
        let listener = preparedRoute.commandListener
        listener.owner = self
        commandListener = listener
        if SettingsManager.shared.voiceGuidanceEnabled {
            configureVoiceNarratorIfAvailable(preparedRoute.bundle.getNavigation())
        }

        if let previewLayers = preparedRoute.takeAttachedLayers(for: mapView) {
            // Layers were attached before preview calculation, matching Android.
            // Adopt them for normal stop/cleanup lifecycle without adding again.
            addedNavigationLayers = previewLayers
            Logger.log(
                "NavigationService: Preview bundle katmanları yeniden eklenmeden devralındı.",
                level: .info
            )
        } else {
            attachNavigationLayers(from: preparedRoute.bundle, to: mapView)
        }

        let navigationResult = selected.result

        navigationState = .calculating
        onStateChanged?(navigationState)
        navigationCalculationTask?.cancel()

        let destination = preparedRoute.destination
        let calculationTask = DispatchWorkItem { [weak self] in
            guard let self,
                  !self.isStopping,
                  self.navigationBundle === preparedRoute.bundle else {
                DispatchQueue.main.async { self?.isStartingNavigation = false }
                return
            }

            guard let readyResult = self.prepareNavigationResult(
                navigationResult,
                using: preparedRoute.bundle,
                summary: "Navigation prepare SDK exception [calcId:\(preparedRoute.calculationId)]"
            ) else {
                DispatchQueue.main.async {
                    guard !self.isStopping else {
                        self.isStartingNavigation = false
                        return
                    }
                    Logger.log(
                        "NavigationService: SDK rota sonucunu navigasyon için hazırlayamadı.",
                        level: .error,
                        endpointName: Constants.API.navigationGatewayBaseURL
                    )
                    CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: self.isCarPlayActive)
                    self.cleanupNavigationLayerOnError()
                    self.navigationState = .error("Navigasyon rotası hazırlanamadı")
                    self.onStateChanged?(self.navigationState)
                    self.isStartingNavigation = false
                }
                return
            }

            guard !self.isStopping,
                  self.navigationBundle === preparedRoute.bundle else {
                DispatchQueue.main.async { self.isStartingNavigation = false }
                return
            }

            let totalDistance = readyResult.getTotalDistance()
            guard totalDistance > 0,
                  let routePoints = readyResult.getPoints(),
                  routePoints.size() > 0 else {
                DispatchQueue.main.async {
                    guard !self.isStopping else {
                        self.isStartingNavigation = false
                        return
                    }
                    Logger.log(
                        "NavigationService: Hazırlanan önizleme rotası geçersiz (distance=\(totalDistance), points=\(readyResult.getPoints()?.size() ?? 0)).",
                        level: .error,
                        endpointName: Constants.API.navigationGatewayBaseURL
                    )
                    CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: self.isCarPlayActive)
                    self.cleanupNavigationLayerOnError()
                    self.navigationState = .error("Önizleme rotası geçersiz")
                    self.onStateChanged?(self.navigationState)
                    self.isStartingNavigation = false
                }
                return
            }

            // Android prepares Gateway details while the preview bundle still
            // owns the result. Rebuild the styled bundle only after that work
            // finishes, then hand the prepared result to the new bundle.
            var navigationRoute: PreparedNavigationRoute?
            DispatchQueue.main.sync {
                guard !self.isStopping,
                      self.navigationBundle === preparedRoute.bundle else { return }
                navigationRoute = rebuildRoute(preparedRoute, mapView)
                guard let navigationRoute else { return }
                self.navigationBundle = navigationRoute.bundle
                RouteTollPresentation.attach(navigationRoute.bundle, to: mapView)
                self.commandListener = navigationRoute.commandListener
                navigationRoute.commandListener.owner = self
                if let layers = navigationRoute.takeAttachedLayers(for: mapView) {
                    self.addedNavigationLayers = layers
                } else {
                    self.attachNavigationLayers(from: navigationRoute.bundle, to: mapView)
                }
                if SettingsManager.shared.voiceGuidanceEnabled {
                    self.configureVoiceNarratorIfAvailable(navigationRoute.bundle.getNavigation())
                }
            }

            guard let navigationRoute else {
                DispatchQueue.main.async {
                    guard !self.isStopping else {
                        self.isStartingNavigation = false
                        return
                    }
                    Logger.log("NavigationService: Hazırlanan rota için navigasyon paketi kurulamadı.", level: .error)
                    self.cleanupNavigationLayerOnError()
                    self.navigationState = .error("Navigasyon paketi oluşturulamadı")
                    self.onStateChanged?(self.navigationState)
                    self.isStartingNavigation = false
                }
                return
            }

            var routeCoordinates: [CLLocationCoordinate2D] = []
            for index in 0..<Int(routePoints.size()) {
                if let point = routePoints.get(Int32(index)),
                   let wgs84 = projection.toWgs84(point) {
                    routeCoordinates.append(
                        CLLocationCoordinate2D(
                            latitude: Double(wgs84.getY()),
                            longitude: Double(wgs84.getX())
                        )
                    )
                }
            }

            var instructionDurations: [Double] = []
            var instructionTexts: [String] = []
            var instructionDistances: [Double] = []
            var instructionIcons: [String] = []
            if let instructions = readyResult.getInstructions() {
                for index in 0..<Int(instructions.size()) {
                    if let instruction = instructions.get(Int32(index)) {
                        instructionDurations.append(Double(instruction.getTime()))
                        instructionTexts.append(instruction.getInstruction() ?? "")
                        instructionDistances.append(instruction.getDistance())
                        instructionIcons.append(ManifestInstruction.iconAsset(for: instruction))
                    }
                }
            }

            Logger.log("Hazırlanan preview sonucu ana thread'de başlatılıyor.", level: .info)
            self.snapLocationSourceProxy?.setRoutingPoints(routePoints)
            navigationRoute.bundle.setBackOffsetDeg(0.0)
            self.resetRouteProgressForNavigation()
            var didBeginNavigation = false
            DispatchQueue.main.sync {
                guard !self.isStopping,
                      self.navigationBundle === navigationRoute.bundle else { return }
                didBeginNavigation = self.executeSDKVoidCall(
                    endpoint: Constants.API.navigationGatewayBaseURL,
                    summary: "Navigation begin SDK exception [calcId:\(preparedRoute.calculationId)]"
                ) {
                    navigationRoute.bundle.beginNavigation(readyResult)
                }
                if didBeginNavigation {
                    self.activeNavigationResult = readyResult
                }
            }
            guard didBeginNavigation else {
                DispatchQueue.main.async {
                    guard !self.isStopping else {
                        self.isStartingNavigation = false
                        return
                    }
                    CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: self.isCarPlayActive)
                    self.cleanupNavigationLayerOnError()
                    self.navigationState = .error("Navigasyon başlatılamadı")
                    self.onStateChanged?(self.navigationState)
                    self.isStartingNavigation = false
                }
                return
            }
            self.requestInitialRouteProgress(
                for: readyResult,
                currentCoordinate: currentCoordinate,
                routeIndex: selected.nativeIndex
            )

            DispatchQueue.main.async {
                guard !self.isStopping,
                      self.navigationBundle === navigationRoute.bundle else {
                    self.isStartingNavigation = false
                    return
                }

                self.onRoutingPointsReady?(routePoints)
                SharedNavigationState.shared.routePoints = routeCoordinates
                if !instructionDurations.isEmpty {
                    self.onInstructionsLoaded?(instructionDurations, instructionTexts, instructionDistances, instructionIcons)
                }
                self.onRouteDrawn?(destination)
                self.navigationState = .navigating
                CrashlyticsReporter.setNavigationContext(state: "navigating", carPlayActive: self.isCarPlayActive)
                self.onStateChanged?(.navigating)
                self.isStartingNavigation = false
                self.onNavigationStarted?()
            }
        }

        navigationCalculationTask = calculationTask
        DispatchQueue.global(qos: .userInitiated).async(execute: calculationTask)
    }
    
    private func continueStartNavigation(
        mapView: YolbilMapViewProtocol,
        projection: YBProjection,
        start: CLLocationCoordinate2D,
        destination: CLLocationCoordinate2D,
        routeType: RouteType,
        waypoints: [CLLocationCoordinate2D],
        locationSource: GPSLocationSource,
        preferredRouteIndex: Int
    ) {
        let settings = SettingsManager.shared
        let builder: YBYolbilNavigationBundleBuilder?
        if Constants.API.useGatewayNavigation {
            let alternativesEnabled = settings.alternativeRouteEnabled && routeType != .pedestrian
            let maxAlternatives: Int32 = alternativesEnabled ? Constants.API.gatewayMaxAlternatives : 0
            let gatewayBuilder = YBGatewayNavigationBundleBuilder(
                baseUrl: Constants.API.navigationRouteBaseURL,
                locationSource: locationSource,
                type: toYBRouteType(routeType),
                alternativeRoute: alternativesEnabled
            )
            // servicesopt V2: apiKey + uç yolları; YN gateway: token yöneticisi.
            guard ServicesOptV2Routing.configureAuthorization(on: gatewayBuilder) else {
                CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: isCarPlayActive)
                failNavigationStart("Gateway kimlik doğrulaması başlatılamadı")
                isStartingNavigation = false
                return
            }
            
            let finalProfile: String
            switch routeType {
            case .car:
                finalProfile = "car"
            case .pedestrian:
                finalProfile = "pedestrian"
            case .truck:
                finalProfile = "truck"
            }
            gatewayBuilder?.setRouteProfile(finalProfile)
            if !Constants.API.gatewayManifestProfile.isEmpty {
                gatewayBuilder?.setManifestProfile(Constants.API.gatewayManifestProfile)
            }
            gatewayBuilder?.setTrafficAwareRouteDrawingEnabled(true)
            gatewayBuilder?.setMode(Constants.API.gatewayNavigationMode)
            gatewayBuilder?.setTolls(settings.avoidTollsEnabled ? "avoid" : "use")
            gatewayBuilder?.setHighways(settings.avoidHighwaysEnabled ? "avoid" : "use")
            gatewayBuilder?.setPrivateRoads(settings.avoidPrivateRoadsEnabled ? "avoid" : "use")
            gatewayBuilder?.setAvoidFerries(!settings.useFerryEnabled)
            gatewayBuilder?.applyBosphorusCrossingPreferences(settings)
            gatewayBuilder?.setAllowUturns(Constants.API.gatewayAllowUturns)
            gatewayBuilder?.setSnapAvoidance(Constants.API.gatewaySnapAvoidance)
            gatewayBuilder?.setGetSegments(Constants.API.gatewayGetSegments)
            gatewayBuilder?.setMaxAlternatives(maxAlternatives)
            gatewayBuilder?.setRouteProgressEnabled(true)
            gatewayBuilder?.setRouteProgressIntervalSeconds(Constants.API.gatewayRouteProgressIntervalSeconds)
            gatewayBuilder?.setBetterRouteCheckEnabled(true)
            gatewayBuilder?.setBetterRouteCheckIntervalSeconds(Constants.API.gatewayBetterRouteCheckIntervalSeconds)
            gatewayBuilder?.setAutoApplyBetterRoute(false)
            // Trafik olayı uyarıları: telefon ve CarPlay (Android ile aynı).
            TrafficEventSDK.enableTrafficEvents(on: gatewayBuilder, routeType: routeType)

            builder = gatewayBuilder
        } else {
            // Kamyon araç tipini constructor'a verir; profile+setIsTruck bu backend'de boş rota döndürüyor.
            if routeType == .truck {
                // V1: rota önizlemesiyle (RoutingService) aynı servis ve apiKey.
                builder = YBYolbilNavigationBundleBuilder(
                    baseUrl: Constants.API.routingHost,
                    apiKey: Constants.API.routingApiKey,
                    locationSource: locationSource,
                    type: YBRouteType(rawValue: 3)!, // YB_Truck = 3
                    alternativeRoute: settings.alternativeRouteEnabled
                )
            } else {
                builder = YBYolbilNavigationBundleBuilder(
                    baseUrl: Constants.API.routingHost,
                    apiKey: Constants.API.routingApiKey,
                    locationSource: locationSource
                )
            }
        }
        
        // Apply route options from settings
      //  builder?.setAlternativeRoute(settings.alternativeRouteEnabled)
      //  builder?.setAvoidHighway(settings.avoidHighwaysEnabled)
       // builder?.setAvoidTollRoad(settings.avoidTollsEnabled)
      //  builder?.setAvoidPrivateRoad(settings.avoidPrivateRoadsEnabled)
        builder?.setTrafficAwareRouteDrawingEnabled(true)
        builder?.setUseFerry(settings.useFerryEnabled)
        builder?.setLiveTraffic(true)
        ManeuverStyleFactory.apply(to: builder, settings: settings)

        builder?.setGetManifest(true)
        builder?.setBackOffsetMeters(0.0)

        // Configure route type - use provided routeType, or fall back to settings
        let finalRouteType = routeType
        builder?.setRoutingProfile(finalRouteType.valhallaProfile)
        builder?.setVehicleRecalculateDeviationThresholdMeters(
            Constants.Navigation.recalculateDeviationThresholdMeters
        )
        builder?.setPedestrianRecalculateDeviationThresholdMeters(
            Constants.Navigation.pedestrianRecalculateDeviationThresholdMeters
        )
        builder?.setMaximumAcceptedHorizontalAccuracyMeters(
            Constants.Navigation.maximumAcceptedHorizontalAccuracyMeters
        )

        if !Constants.API.useGatewayNavigation {
            switch finalRouteType {
            case .car:
                builder?.setIsCar(true)
                builder?.setIsTruck(false)
                builder?.setIsPedestrian(false)
            case .truck:
                break // tip constructor'da verildi
            case .pedestrian:
                builder?.setIsCar(false)
                builder?.setIsTruck(false)
                builder?.setIsPedestrian(true)
            }
        }

        FerryRouteLineStyleFactory.apply(to: builder)
        PedestrianRouteLineStyleFactory.apply(to: builder, routeType: finalRouteType)
        DriverAlertStyleFactory.apply(
            to: builder,
            routeType: finalRouteType,
            settings: settings,
            carPlay: mapView is YBCarPlayMapView
        )
        VehicleRouteLineStyleFactory.apply(
            to: builder,
            routeType: finalRouteType,
            // Android: YolbilNavigationUsage 16f, AANavigationUsage 18f.
            lineWidth: mapView is YBCarPlayMapView
                ? VehicleRouteLineStyleFactory.carPlayLineWidth
                : VehicleRouteLineStyleFactory.phoneLineWidth
        )

        if let snapProxy = snapLocationSourceProxy {
            builder?.setLocationSourceSnapProxy(snapProxy)
        }
        // Harita yazıları (radar/koridor, trafik olayı başlığı, düşük doğruluk uyarısı) uygulama dilinde.
        builder?.setLocalizationService(LocalizationManager.shared.service)

        builder?.setBlueDotDataSourceEnabled(false)

        // Configure underpass dark mode transition.
        // Android parity: alt geçit karanlık modu yalnızca telefonda açılır
        // (Android Auto tarafında hiç kullanılmıyor). SDK bu modda altlığın
        // derlenmiş stil setini değiştirip katmanı senkron yenileme kipine
        // alıyor ve bunu yalnızca hedefe varışta geri alıyor; kullanıcı
        // navigasyonu elle bitirdiğinde araç ekranında altlık karanlık/boş
        // kalabiliyordu.
        let isCarPlayMap = mapView is YBCarPlayMapView
        if !isCarPlayMap,
           let baseMapLayer = findBaseVectorLayer(from: mapView),
           let darkStyleData = YBAssetUtils.loadAsset(MapService.StyleTarget.phone.styleAssetName),
           let darkStyleAssetPackage = YBZippedAssetPackage(zip: darkStyleData) {
            builder?.setUnderpassDarkMode(true, baseMapLayer: baseMapLayer, darkStyleAssetPackage: darkStyleAssetPackage)
            Logger.log("NavigationService: Underpass dark mode enabled.", level: .info)
        } else {
            Logger.log(
                "NavigationService: Underpass dark mode not enabled (carPlay=\(isCarPlayMap)).",
                level: .info
            )
        }

        if !waypoints.isEmpty, let wayPointsVector = YBMapPosVector() {
            for coordinate in waypoints {
                if let mapPos = coordinateToMapPos(coordinate, projection: projection) {
                    wayPointsVector.add(mapPos)
                }
            }
            if wayPointsVector.size() > 0 {
                builder?.setSeparateWaypoints(false)
                builder?.setWayPoints(wayPointsVector)
                builder?.setWayPointsPassedThresholdMeters(100.0)
            }
        }

        // Configure voice narrator if voice guidance is enabled
        if SettingsManager.shared.voiceGuidanceEnabled {
            configureVoiceNarratorIfAvailable(builder)
        }
        
        // Create command listener
        let listener = NavigationCommandListener()
        listener?.owner = self
        builder?.setCommandListener(listener)
        self.commandListener = listener
        
        // External popup provider owns duration/price rendering.
        RouteTollPresentation.configure(builder, routeType: finalRouteType)
        // Ortalama hız koridoru ve radar: telefon ve CarPlay.
        SpeedEnforcementController.configure(builder, routeType: finalRouteType)
        // Build bundle
        guard let bundle = builder?.build() else {
            CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: isCarPlayActive)
            Logger.log("NavigationService: Failed to build navigation bundle", level: .error, endpointName: Constants.API.navigationGatewayBaseURL)
            failNavigationStart("Navigasyon paketi oluşturulamadı")
            isStartingNavigation = false
            return
        }
        
        navigationBundle = bundle
        navigationRouteType = finalRouteType
        RouteTollPresentation.attach(bundle, to: mapView)
        bundle.setBackOffsetDeg(0.0)

        // Add every layer created by the bundle, matching Connected Android:
        // blue dot, route, maneuver arrows and maneuver popups.
        attachNavigationLayers(from: bundle, to: mapView)
        
        // Convert coordinates to map projection
        guard let startPos = coordinateToMapPos(start, projection: projection),
              let endPos = coordinateToMapPos(destination, projection: projection) else {
            CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: isCarPlayActive)
            Logger.log("NavigationService: Failed to convert coordinates", level: .error, endpointName: Constants.API.navigationGatewayBaseURL)
            cleanupNavigationLayerOnError()
            failNavigationStart("Koordinatlar dönüştürülemedi")
            isStartingNavigation = false
            return
        }
        
        // Start navigation calculation on background thread
        if restartCompletion == nil {
            navigationState = .calculating
            onStateChanged?(navigationState)
        }
        
        // Cancel any previous calculation task
        navigationCalculationTask?.cancel()
        
        Logger.log("Arka planda rota hesaplama başlatılıyor...", level: .info)
        // Create new calculation task
        let calculationTask = DispatchWorkItem { [weak self] in
            guard let self = self,
                  !self.isStopping,
                  let bundle = self.navigationBundle,
                  let mapView = self.mapView else {
                Logger.log("Rota hesaplama görevi iptal edildi veya nesneler serbest bırakıldı.", level: .warning)
                DispatchQueue.main.async {
                    self?.isStartingNavigation = false
                }
                return
            }
            
            Logger.log("Navigasyon bundle startNavigation çağrılıyor...", level: .info)
            var results: YBNavigationResultVector?
            do {
                try YBExceptionWrapper.catchException {
                    results = bundle.startNavigation(startPos, to: endPos)
                }
            } catch {
                let nsError = error as NSError
                CrashlyticsReporter.recordSDKException(
                    "Navigation route SDK exception [sessionId:\(navigationSessionId)]",
                    errorCode: nsError.code,
                    originalDomain: nsError.domain,
                    endpointName: Constants.API.navigationGatewayBaseURL
                )
                DispatchQueue.main.async {
                    guard !self.isStopping else {
                        self.isStartingNavigation = false
                        return
                    }
                    self.cleanupNavigationLayerOnError()
                    self.failNavigationStart("Rota hesaplanamadı")
                    self.isStartingNavigation = false
                }
                return
            }

            guard let results,
                  results.size() > 0,
                  let firstRaw = results.get(Int32(max(0, min(preferredRouteIndex, Int(results.size()) - 1)))),
                  let firstResult = YBNavigationResult.swigCreatePolymorphicInstance(firstRaw.getCptr(), swigOwnCObject: false) else {
                Logger.log("Rota hesaplanamadı. startNavigation başarısız.", level: .error, endpointName: Constants.API.navigationGatewayBaseURL)
                DispatchQueue.main.async {
                    guard !self.isStopping else {
                        self.isStartingNavigation = false
                        return
                    }
                    CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: self.isCarPlayActive)
                    self.cleanupNavigationLayerOnError()
                    self.failNavigationStart("Rota hesaplanamadı")
                    self.isStartingNavigation = false
                }
                return
            }

            guard let readyResult = self.prepareNavigationResult(
                firstResult,
                using: bundle,
                summary: "Navigation prepare SDK exception [sessionId:\(self.navigationSessionId)]"
            ) else {
                DispatchQueue.main.async {
                    guard !self.isStopping else {
                        self.isStartingNavigation = false
                        return
                    }
                    Logger.log(
                        "NavigationService: SDK rota sonucunu navigasyon için hazırlayamadı.",
                        level: .error,
                        endpointName: Constants.API.navigationGatewayBaseURL
                    )
                    CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: self.isCarPlayActive)
                    self.cleanupNavigationLayerOnError()
                    self.failNavigationStart("Navigasyon rotası hazırlanamadı")
                    self.isStartingNavigation = false
                }
                return
            }

            guard !self.isStopping,
                  self.navigationBundle === bundle else {
                DispatchQueue.main.async { self.isStartingNavigation = false }
                return
            }
            
            // Check if route result is valid (has points and valid distance)
            let totalDistance = readyResult.getTotalDistance()
            let routePoints = readyResult.getPoints()
            let hasValidRoute = totalDistance > 0 && routePoints != nil && (routePoints?.size() ?? 0) > 0
            
            Logger.log("Rota hesaplandı. Mesafe: \(totalDistance) m, Rota geçerli mi: \(hasValidRoute)", level: .info)
            
            if !hasValidRoute {
                Logger.log("Rota oluşturulamadı - geçersiz rota verisi (Mesafe <= 0 veya Nokta sayısı 0)", level: .error, endpointName: Constants.API.navigationGatewayBaseURL)
                DispatchQueue.main.async {
                    guard !self.isStopping else {
                        self.isStartingNavigation = false
                        return
                    }
                    CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: self.isCarPlayActive)
                    self.cleanupNavigationLayerOnError()
                    self.failNavigationStart("Rota oluşturulamadı - geçersiz rota verisi")
                    self.isStartingNavigation = false
                }
                return
            }
            
            // Get route geometry to fit map (already validated above)
            var routeGeometry: [YBMapPos] = []
            if let points = routePoints {
                for i in 0..<Int(points.size()) {
                    if let point = points.get(Int32(i)) {
                        routeGeometry.append(point)
                    }
                }
            }
            
            // Extract instruction segments for manifest rendering.
            var instructionDurations: [Double] = []
            var instructionTexts: [String] = []
            var instructionDistances: [Double] = []
            var instructionIcons: [String] = []
            if let instructions = readyResult.getInstructions() {
                let count = Int(instructions.size())
                if count > 0 {
                    for i in 0..<count {
                        if let ins = instructions.get(Int32(i)) {
                            let t = Double(ins.getTime())
                            instructionDurations.append(t)
                            instructionTexts.append(ins.getInstruction() ?? "")
                            instructionDistances.append(ins.getDistance())
                            instructionIcons.append(ManifestInstruction.iconAsset(for: ins))
                        }
                    }
                }
            }
            
            // Check again before beginning navigation
            guard !self.isStopping,
                  self.navigationBundle === bundle else {
                DispatchQueue.main.async {
                    self.isStartingNavigation = false
                }
                return
            }
            
            if let rp = routePoints {
                self.snapLocationSourceProxy?.setRoutingPoints(rp)
            }

            Logger.log("Hazırlanan rota sonucu ana thread'de başlatılıyor.", level: .info)
            self.resetRouteProgressForNavigation()
            var didBeginNavigation = false
            DispatchQueue.main.sync {
                guard !self.isStopping,
                      self.navigationBundle === bundle else { return }
                didBeginNavigation = self.executeSDKVoidCall(
                    endpoint: Constants.API.navigationGatewayBaseURL,
                    summary: "Navigation begin SDK exception [sessionId:\(self.navigationSessionId)]"
                ) {
                    bundle.beginNavigation(readyResult)
                }
                if didBeginNavigation {
                    self.activeNavigationResult = readyResult
                }
            }
            guard didBeginNavigation else {
                DispatchQueue.main.async {
                    guard !self.isStopping else {
                        self.isStartingNavigation = false
                        return
                    }
                    CrashlyticsReporter.setNavigationContext(state: "error", carPlayActive: self.isCarPlayActive)
                    self.cleanupNavigationLayerOnError()
                    self.failNavigationStart("Navigasyon başlatılamadı")
                    self.isStartingNavigation = false
                }
                return
            }
            self.requestInitialRouteProgress(
                for: readyResult,
                currentCoordinate: start
            )

            DispatchQueue.main.async {
                guard !self.isStopping else {
                    Logger.log("Navigasyon hesaplama sırasında durduruldu, temizleniyor.", level: .warning)
                    bundle.stopNavigation()
                    self.isStartingNavigation = false
                    return
                }

                if let rp = routePoints { self.onRoutingPointsReady?(rp) }

                Logger.log("Navigasyon başarıyla başladı. Durum: .navigating", level: .info)
                self.navigationState = .navigating
                CrashlyticsReporter.setNavigationContext(state: "navigating", carPlayActive: self.isCarPlayActive)
                self.onStateChanged?(.navigating)
                self.isStartingNavigation = false  // Reset after successful start
                
                // Convert route geometry to CLLocationCoordinate2D and update SharedNavigationState
                var routeCoordinates: [CLLocationCoordinate2D] = []
                for mapPos in routeGeometry {
                    if let wgs84Pos = projection.toWgs84(mapPos) {
                        let coordinate = CLLocationCoordinate2D(
                            latitude: Double(wgs84Pos.getY()),
                            longitude: Double(wgs84Pos.getX())
                        )
                        routeCoordinates.append(coordinate)
                    }
                }
                if !routeCoordinates.isEmpty {
                    SharedNavigationState.shared.routePoints = routeCoordinates
                }
                
                // Notify instruction segments loaded for enhanced ETA tracking
                if !instructionDurations.isEmpty {
                    self.onInstructionsLoaded?(instructionDurations, instructionTexts, instructionDistances, instructionIcons)
                }
                
                // Notify that route is drawn with destination coordinate
                let destinationCoord = CLLocationCoordinate2D(
                    latitude: Double(endPos.getY()),
                    longitude: Double(endPos.getX())
                )
                self.onRouteDrawn?(destinationCoord)
                
                self.onNavigationStarted?()

                if let completion = self.restartCompletion {
                    self.restartCompletion = nil
                    completion(true, RouteProgressRemainingInfo(
                        distanceMeters: Double(totalDistance),
                        durationSeconds: Double(readyResult.getTotalTime()),
                        source: .navigationCommand
                    ))
                }
            }
        }
        
        // Store and execute the task
        navigationCalculationTask = calculationTask
        DispatchQueue.global(qos: .userInitiated).async(execute: calculationTask)
    }
    
    private func failNavigationStart(_ message: String) {
        if let completion = restartCompletion {
            restartCompletion = nil
            completion(false, nil)
            return
        }
        navigationState = .error(message)
        onStateChanged?(navigationState)
    }

    @discardableResult
    func restartNavigationWithCurrentStops(
        from start: CLLocationCoordinate2D,
        waypoints: [CLLocationCoordinate2D],
        onFinished: @escaping (Bool, RouteProgressRemainingInfo?) -> Void
    ) -> Bool {
        navigationLock.lock()
        guard !isStartingNavigation,
              restartCompletion == nil,
              navigationState == .navigating,
              let mapView,
              let end = lastRouteEnd,
              let locationSource = lastLocationSource,
              let projection = mapView.getOptions()?.getBaseProjection() else {
            navigationLock.unlock()
            return false
        }
        isStartingNavigation = true
        navigationLock.unlock()

        restartCompletion = { result, routeInfo in
            DispatchQueue.main.async { onFinished(result, routeInfo) }
        }
        stopNavigationSilent()
        continueStartNavigation(
            mapView: mapView,
            projection: projection,
            start: start,
            destination: end,
            routeType: lastRouteType,
            waypoints: waypoints,
            locationSource: locationSource,
            preferredRouteIndex: 0
        )
        return true
    }

    private func stopNavigationSilent() {
        invalidateRouteProgressSession()
        clearBetterRouteTransition()
        destinationStopWorkItem?.cancel()
        destinationStopWorkItem = nil
        isDestinationStopScheduled = false
        navigationCalculationTask?.cancel()
        navigationCalculationTask = nil

        (commandListener as? NavigationCommandListener)?.owner = nil
        if let bundle = navigationBundle {
            routeProgressNativeCallLock.lock()
            bundle.stopNavigation()
            routeProgressNativeCallLock.unlock()
        }
        if let mapView {
            detachNavigationLayers(from: mapView)
        }
        if let emptyPoints = YBMapPosVector() {
            snapLocationSourceProxy?.setRoutingPoints(emptyPoints)
        }

        addedNavigationLayers.removeAll()
        navigationBundle = nil
        activeNavigationResult = nil
        commandListener = nil
        narrator = nil

        DispatchQueue.main.async {
            SharedNavigationState.shared.betterRouteOffer = nil
        }
    }

    /// Stop current navigation completely (public API)
    func stopNavigation() {
        navigationLock.lock()
        defer { navigationLock.unlock() }

        stopNavigationInternal()
        isStartingNavigation = false
    }

    @discardableResult
    @MainActor
    func acceptBetterRoute() -> Bool {
        guard let bundle = navigationBundle else {
            Logger.log("acceptBetterRoute: bundle nil, kabul edilemedi", level: .error)
            SharedNavigationState.shared.betterRouteOffer = nil
            return false
        }

        // The SDK promotes the pending candidate and emits the recalculation callback.
        isBetterRouteTransition = true
        betterRouteTransitionResetWorkItem?.cancel()
        let resetWorkItem = DispatchWorkItem { [weak self] in
            self?.isBetterRouteTransition = false
            self?.betterRouteTransitionResetWorkItem = nil
        }
        betterRouteTransitionResetWorkItem = resetWorkItem
        DispatchQueue.main.asyncAfter(deadline: .now() + 10.0, execute: resetWorkItem)
        let accepted = bundle.acceptBetterRoute()
        Logger.log("acceptBetterRoute: result=\(accepted)", level: .info)

        if !accepted {
            clearBetterRouteTransition()
        }

        SharedNavigationState.shared.betterRouteOffer = nil
        return accepted
    }

    @discardableResult
    @MainActor
    func dismissBetterRoute() -> Bool {
        let result = navigationBundle?.dismissBetterRoute() ?? false
        SharedNavigationState.shared.betterRouteOffer = nil
        Logger.log("dismissBetterRoute: \(result)", level: .info)
        return result
    }

    /// SDK guide: an offer that closes without being accepted must answer dismissBetterRoute().
    @MainActor
    func dismissPendingBetterRoute() {
        guard SharedNavigationState.shared.betterRouteOffer != nil else { return }
        dismissBetterRoute()
    }

    // MARK: - Trafik Olayı Uyarıları

    @discardableResult
    @MainActor
    func dismissTrafficEventAlert(id alertId: Int64) -> Bool {
        let result = navigationBundle?.dismissTrafficEventAlert(alertId) ?? false
        Logger.log("dismissTrafficEventAlert(\(alertId)): \(result)", level: .info)
        return result
    }

    /// Sonuç onVoteResult ile gelir.
    @discardableResult
    @MainActor
    func voteTrafficEventAlert(id alertId: Int64, stillThere: Bool) -> Bool {
        let result = navigationBundle?.voteTrafficEventAlert(alertId, stillThere: stillThere) ?? false
        Logger.log("voteTrafficEventAlert(\(alertId), stillThere=\(stillThere)): \(result)", level: .info)
        return result
    }

    /// Internal stop method (called from within locked context or during start)
    private func stopNavigationInternal() {
        Logger.log("stopNavigationInternal çağrıldı. Mevcut durum: \(navigationState)", level: .info)
        // Set stopping flag to prevent race conditions
        isStopping = true
        restartCompletion = nil
        invalidateRouteProgressSession()
        clearBetterRouteTransition()
        destinationStopWorkItem?.cancel()
        destinationStopWorkItem = nil
        isDestinationStopScheduled = false
        
        // Cancel any ongoing calculation
        navigationCalculationTask?.cancel()
        navigationCalculationTask = nil

        // Stop navigation bundle if it exists
        if let bundle = navigationBundle {
            Logger.log("NavigationBundle durduruluyor.", level: .info)
            // Android parity: stop the native bundle first. Stopping may update
            // complete/incomplete progress layers one final time.
            routeProgressNativeCallLock.lock()
            bundle.stopNavigation()
            routeProgressNativeCallLock.unlock()
        }

        // Remove every bundle layer only after the native stop has completed,
        // otherwise the SDK can redraw the traversed route segment during stop.
        if let mapView {
            Logger.log("Navigasyon katmanları haritadan kaldırılıyor.", level: .info)
            detachNavigationLayers(from: mapView)
        }

        // Clear all references
        addedNavigationLayers.removeAll()
        navigationBundle = nil
        activeNavigationResult = nil
        commandListener = nil
        narrator = nil
        navigationSessionId = ""
        NavigationTtsAnnouncer.shared.reset()

        // Ensure map rendering is enabled after navigation stops
        // This fixes the issue where map becomes black after navigation ends
        if let mapView = mapView {
            // mapView.setRenderDisabled(false) - Removed as requested
        }
        
        // Reset state
        if navigationState != .idle {
            Logger.log("Navigasyon durumu .idle olarak sıfırlandı.", level: .info)
            navigationState = .idle
            CrashlyticsReporter.setNavigationContext(state: "idle", carPlayActive: isCarPlayActive)
            onStateChanged?(.idle)
        }

        DispatchQueue.main.async {
            SharedNavigationState.shared.betterRouteOffer = nil
        }
    }

    @MainActor
    func consumeBetterRouteTransition() -> Bool {
        let wasTransition = isBetterRouteTransition
        clearBetterRouteTransition()
        return wasTransition
    }

    private func clearBetterRouteTransition() {
        isBetterRouteTransition = false
        betterRouteTransitionResetWorkItem?.cancel()
        betterRouteTransitionResetWorkItem = nil
    }

    /// Remove destination marker (called when navigation stops)
    func clearDestinationMarker() {
        onRouteDrawn = nil
    }
    
    /// Ensures all bundle layers are still on the map after recalculation.
    func ensureNavigationLayersOnMap() {
        guard let mapView = mapView,
              let bundle = navigationBundle else {
            print("NavigationService: Cannot ensure navigation layers - missing components")
            return
        }

        attachNavigationLayers(from: bundle, to: mapView)
    }
    
    /// Clean up navigation layer when route calculation fails
    private func cleanupNavigationLayerOnError() {
        Logger.log("cleanupNavigationLayerOnError çağrıldı. Rota katmanları ve referansları temizleniyor.", level: .warning)
        invalidateRouteProgressSession()
        // Remove every bundle layer from the map if it was added.
        if let mapView {
            detachNavigationLayers(from: mapView)
        }
        
        // Stop navigation bundle to clean up internal state
        if let bundle = navigationBundle {
            routeProgressNativeCallLock.lock()
            bundle.stopNavigation()
            routeProgressNativeCallLock.unlock()
        }
        
        // Ensure map rendering is enabled after cleanup
        // This fixes the issue where map becomes black after navigation error
        if let mapView = mapView {
            // mapView.setRenderDisabled(false) - Removed as requested
        }
        
        // Clear references
        addedNavigationLayers.removeAll()
        navigationBundle = nil
        activeNavigationResult = nil
        commandListener = nil
    }
    
    // MARK: - Private Helpers

    private func attachNavigationLayers(
        from bundle: YBYolbilNavigationBundle,
        to mapView: YolbilMapViewProtocol
    ) {
        RouteTollPresentation.attach(bundle, to: mapView)
        guard let mapLayers = mapView.getLayers(),
              let bundleLayers = bundle.getLayers() else {
            Logger.log("NavigationService: Bundle katmanları haritaya eklenemedi.", level: .warning)
            return
        }

        detachNavigationLayers(from: mapView)

        for index in 0..<Int(bundleLayers.size()) {
            guard let layer = bundleLayers.get(Int32(index)) else { continue }
            mapLayers.add(layer)
            addedNavigationLayers.append(layer)
        }

        Logger.log(
            "NavigationService: \(addedNavigationLayers.count) bundle katmanı haritaya eklendi.",
            level: .info
        )
    }

    private func detachNavigationLayers(from mapView: YolbilMapViewProtocol) {
        guard let mapLayers = mapView.getLayers() else {
            addedNavigationLayers.removeAll()
            return
        }

        // Katman sökmek shader/texture gibi GL kaynaklarını serbest bırakır ve SDK
        // bunları ana thread'de HEMEN yok eder (bkz. withOwnedGLContext). Telefon ve
        // CarPlay haritaları aynı thread'de çizdiği için, o sırada bağlı context
        // diğer haritanınki olabilir; o zaman silme GL_INVALID_VALUE ile başarısız
        // olur ve context bozulur. Bu yüzden sökme işlemi haritanın kendi context'i
        // bağlıyken yapılır.
        mapView.withOwnedGLContext {
            for layer in addedNavigationLayers {
                _ = mapLayers.remove(layer)
            }
        }
        addedNavigationLayers.removeAll()
    }

    private func coordinateToMapPos(_ coordinate: CLLocationCoordinate2D, projection: YBProjection) -> YBMapPos? {
        let wgs84Pos = YBMapPos(x: coordinate.longitude, y: coordinate.latitude)
        return projection.fromWgs84(wgs84Pos)
    }
    
    private func areLocationsTooClose(_ a: CLLocationCoordinate2D, _ b: CLLocationCoordinate2D, thresholdMeters: Double = 10) -> Bool {
        let locationA = CLLocation(latitude: a.latitude, longitude: a.longitude)
        let locationB = CLLocation(latitude: b.latitude, longitude: b.longitude)
        let distance = locationA.distance(from: locationB)
        return distance < thresholdMeters
    }
    
    private func fitMapToRoute(routeGeometry: [YBMapPos], mapView: YolbilMapViewProtocol, projection: YBProjection) {
        guard !routeGeometry.isEmpty else { return }
        
        var minX = Double.greatestFiniteMagnitude
        var minY = Double.greatestFiniteMagnitude
        var maxX = -Double.greatestFiniteMagnitude
        var maxY = -Double.greatestFiniteMagnitude
        
        for pos in routeGeometry {
            minX = min(minX, Double(pos.getX()))
            minY = min(minY, Double(pos.getY()))
            maxX = max(maxX, Double(pos.getX()))
            maxY = max(maxY, Double(pos.getY()))
        }
        
        guard minX.isFinite, minY.isFinite, maxX.isFinite, maxY.isFinite else {
            print("NavigationService: Invalid route bounds")
            return
        }
        
        let minPos = YBMapPos(x: minX, y: minY)
        let maxPos = YBMapPos(x: maxX, y: maxY)
        let bounds = YBMapBounds(min: minPos, max: maxPos)
        
        // Get screen bounds
        let scale = UIScreen.main.scale
        let screenSize = UIScreen.main.bounds.size
        let widthPx = Double(screenSize.width * scale)
        let heightPx = Double(screenSize.height * scale)
        
        // Add padding
        let sidePaddingPx = Double(40.0 * scale)
        let topPaddingPx = Double(40.0 * scale)
        let bottomPaddingPx = Double(40.0 * scale)
        
        let minScreen = YBScreenPos(
            x: Float(max(0, sidePaddingPx)),
            y: Float(max(0, topPaddingPx))
        )
        let maxScreen = YBScreenPos(
            x: Float(max(0, widthPx - sidePaddingPx)),
            y: Float(max(0, heightPx - bottomPaddingPx))
        )
        let screenBounds = YBScreenBounds(min: minScreen, max: maxScreen)
        
        // Animate map to fit route
        mapView.move(toFit: bounds, screenBounds: screenBounds, integerZoom: true, durationSeconds: 0.5)
    }

    // MARK: - Command Listener

    class NavigationCommandListener: YBCommandListener {
        weak var owner: NavigationService?
        
        override func onCommandReady(_ command: YBNavigationCommand!) -> Bool {
            guard let command = command else {
                Logger.log("onCommandReady: command nesnesi nil geldi.", level: .warning)
                return false
            }

            // SDK narrator kararı bu thread'de senkron alınır; TTS yolu announce() içinde yeniden doğrular.
            let mode = SettingsManager.shared.voiceGuidanceMode
            let category = NavigationTtsAnnouncer.commandCategory(from: command)
            let suppressNarrator = NavigationTtsAnnouncer.shouldSuppressNarrator(
                mode: mode,
                category: category
            )

            DispatchQueue.main.async { [weak self] in
                guard let self = self else { return }
                guard self.owner?.isStopping == false,
                      self.owner?.navigationState == .navigating else { return }
                
                // Extract command details (referans projeden alındı)
                let distanceMeters = BaseMapViewModel.safeManeuverDistanceMeters(
                    Double(command.getDistanceToCommand())) ?? 0
                let remainingTimeSeconds = command.getRemainingTimeInSec()
                
                let baseViewModel = BaseMapViewModel.commandTextFormatter
                let commandName = baseViewModel.commandName(from: command) ?? "BİLİNMEYEN"
                Logger.log("onCommandReady: Komut: \(commandName), Mesafe: \(distanceMeters)m, Kalan Süre: \(remainingTimeSeconds)sn, ManifestIndex: \(command.getStaticManifestCommandIndex())", level: .info)
                
                // Check if destination reached
                if baseViewModel.isDestinationReachedCommand(command) {
                    Logger.log("onCommandReady: Hedefe ulaşma komutu tespit edildi.", level: .info)
                    // Bip modunda TTS seçiliyken varış anı da diğer manevra anları gibi bir kez bip çalar.
                    if GuidanceBeep.shared.isSelected {
                        NavigationTtsAnnouncer.shared.announce(command: command)
                    }
                    if self.owner?.handleDestinationReached() == true {
                        self.owner?.onDestinationReached?()
                    }
                    return
                }
                
                // Update SharedNavigationState (Android Auto AANavigationDataHolder pattern)
                let iconName = self.owner?.mapCommandToIconName(command) ?? "arrow.up"
                SharedNavigationState.shared.updateCommand(
                    command: command,
                    iconName: iconName,
                    updatePrimaryManeuver: true
                )

                NavigationTtsAnnouncer.shared.announce(command: command)

                // Forward command details to owner
                self.owner?.onCommandReceived?(command)
                self.owner?.onCommandDistanceChanged?(distanceMeters)
                if remainingTimeSeconds.isFinite && remainingTimeSeconds > 0 {
                    self.owner?.onCommandRemainingTimeChanged?(remainingTimeSeconds)
                }
            }

            return suppressNarrator
        }

        override func onNavigationStarted() -> Bool {
            Logger.log("onNavigationStarted: SDK navigasyonu başlattı.", level: .info)
            SharedNavigationState.shared.gatewayNavigationStarted()
            // Bip modunun tekrar önleme kaydı yeni navigasyona ya da yeni rotaya taşınmaz.
            DispatchQueue.main.async {
                GuidanceBeep.shared.resetManeuverBeeps()
            }
            DispatchQueue.main.async { [weak self] in
                // The navigation screen is already active during better-route promotion;
                // ignore only the SDK's intermediate start callback.
                guard self?.owner?.isBetterRouteTransition == false else { return }
                self?.owner?.onNavigationStarted?()
            }
            return false
        }
        
        override func onNavigationWillRecalculate() -> Bool {
            Logger.log("onNavigationWillRecalculate: Rota yeniden hesaplanıyor (off-route durumu).", level: .info)
            // Runs before beginNavigationRecalculation's async reset clears the offer
            DispatchQueue.main.async { [weak self] in
                self?.owner?.dismissPendingBetterRoute()
            }
            SharedNavigationState.shared.beginNavigationRecalculation()
            SharedNavigationState.shared.gatewayWillRecalculate()
            DispatchQueue.main.async { [weak self] in
                self?.owner?.onNavigationWillRecalculate?()
            }
            // Bip modunda TTS seçiliyken yeniden rota hesaplaması başlarken bir kez bip çalar.
            DispatchQueue.main.async {
                NavigationTtsAnnouncer.shared.beepRouteRecalculation()
            }
            return false
        }
        
        override func onNavigationRecalculated(_ navigationResult: YBNavigationResult!) -> Bool {
            let ptsCount = navigationResult?.getPoints()?.size() ?? 0
            let totalDist = navigationResult?.getTotalDistance() ?? 0.0
            Logger.log("onNavigationRecalculated: points=\(ptsCount) dist=\(Int(totalDist))m", level: .info)
            
            SharedNavigationState.shared.gatewayRecalculated()
            // Bip modunun tekrar önleme kaydı yeni navigasyona ya da yeni rotaya taşınmaz.
            DispatchQueue.main.async {
                GuidanceBeep.shared.resetManeuverBeeps()
            }
            DispatchQueue.main.async { [weak self] in
                           guard let self = self else { return }

                           NavigationTtsAnnouncer.shared.announceRouteRecalculating()

                           // Update route points in SharedNavigationState after recalculation
                           if let result = navigationResult,
                              let mapView = self.owner?.mapView,
                              let projection = mapView.getOptions()?.getBaseProjection(),
                              let routePoints = result.getPoints() {
                               self.owner?.onRoutingPointsReady?(routePoints)
                               var routeCoordinates: [CLLocationCoordinate2D] = []
                               for i in 0..<Int(routePoints.size()) {
                                   if let mapPos = routePoints.get(Int32(i)),
                                      let wgs84Pos = projection.toWgs84(mapPos) {
                                       let coordinate = CLLocationCoordinate2D(
                                           latitude: Double(wgs84Pos.getY()),
                                           longitude: Double(wgs84Pos.getX())
                                       )
                                       routeCoordinates.append(coordinate)
                                   }
                               }
                               if !routeCoordinates.isEmpty {
                                   SharedNavigationState.shared.routePoints = routeCoordinates
                               }
                           }
                           
                           self.owner?.navigationBundle?.setBackOffsetDeg(0.0)
                           if let navigationResult {
                               self.owner?.activeNavigationResult = navigationResult
                           }
                           self.owner?.onNavigationRecalculated?(navigationResult)

                           // Reload instruction segments after recalculation
                           if let result = navigationResult, let instructions = result.getInstructions() {
                               var durations: [Double] = []
                               var texts: [String] = []
                               var distances: [Double] = []
                               var icons: [String] = []
                               let count = Int(instructions.size())
                               if count > 0 {
                                   for i in 0..<count {
                                       if let ins = instructions.get(Int32(i)) {
                                           durations.append(Double(ins.getTime()))
                                           texts.append(ins.getInstruction() ?? "")
                                           distances.append(ins.getDistance())
                                           icons.append(ManifestInstruction.iconAsset(for: ins))
                                       }
                                   }
                               }
                               // Empty instructions are meaningful: replace the previous
                               // route manifest instead of leaving it visible after recalculation.
                               self.owner?.onInstructionsLoaded?(durations, texts, distances, icons)
                            }
            }
            return false
        }
        
        override func onBetterRouteAvailable(_ navigationResult: YBNavigationResult!, savingsSeconds: Double) -> Bool {
            let pts = navigationResult?.getPoints()?.size() ?? 0
            Logger.log("onBetterRouteAvailable: savings=\(savingsSeconds)s points=\(pts)", level: .info)

            // Android Auto: candidate == null -> dismissBetterRoute()
            guard navigationResult != nil else {
                DispatchQueue.main.async { [weak self] in
                    self?.owner?.dismissBetterRoute()
                }
                return true
            }

            // Android Auto: candidate.totalDistance / totalTime (alert subtitle)
            let candidateDistance = navigationResult?.getTotalDistance() ?? 0
            let candidateDuration = navigationResult?.getTotalTime() ?? 0
            DispatchQueue.main.async {
                SharedNavigationState.shared.showBetterRouteOffer(
                    savingsSeconds: savingsSeconds,
                    candidateDistanceMeters: candidateDistance,
                    candidateDurationSeconds: candidateDuration
                )
            }
            return true
        }

        override func onNavigationStopped() -> Bool {
            Logger.log("onNavigationStopped: SDK navigasyonun durduğunu bildirdi.", level: .info)
            SharedNavigationState.shared.gatewayNavigationStopped()
            // Bip modunun tekrar önleme kaydı yeni navigasyona ya da yeni rotaya taşınmaz.
            DispatchQueue.main.async {
                GuidanceBeep.shared.resetManeuverBeeps()
            }
            DispatchQueue.main.async { [weak self] in
                self?.owner?.handleNavigationStoppedBySDK()
            }
            return false
        }
        
        override func onLocationChanged(_ command: YBNavigationCommand!) -> Bool {
            guard let command = command else { return false }

            let distanceMeters = BaseMapViewModel.safeManeuverDistanceMeters(
                Double(command.getDistanceToCommand())) ?? 0
            let remainingTimeSeconds = command.getRemainingTimeInSec()
            
            DispatchQueue.main.async { [weak self] in
                guard let self = self else { return }
                guard self.owner?.isStopping == false,
                      self.owner?.navigationState == .navigating else { return }
                
                // Check if destination reached in location updates too
                let baseViewModel = BaseMapViewModel.commandTextFormatter
                if baseViewModel.isDestinationReachedCommand(command) {
                    Logger.log("onLocationChanged: Hedefe ulaşma komutu tespit edildi.", level: .info)
                    if self.owner?.handleDestinationReached() == true {
                        self.owner?.onDestinationReached?()
                    }
                    return
                }
                
                SharedNavigationState.shared.updateGatewayGuidance(from: command)

                // Update SharedNavigationState (Android Auto AANavigationDataHolder pattern)
                let iconName = self.owner?.mapCommandToIconName(command) ?? "arrow.up"
                let hasNoCommand = baseViewModel.primaryTurnCommand(from: command) == nil
                SharedNavigationState.shared.updateCommand(
                    command: command,
                    iconName: iconName,
                    updatePrimaryManeuver: hasNoCommand && command.getDistanceToCommand() > 300
                )
                
                // Progress açıkken navigation command değerleri ilk geçerli progress
                // yanıtı gelene kadar kalan bilgi alanlarını ezmez.
                if let routeInfo = self.owner?.resolveRemainingRouteInfo(command: command) {
                    let totalDistance = routeInfo.distanceMeters
                    let totalRemainingSeconds = routeInfo.durationSeconds
                    let arrivalTime = self.owner?.calculateArrivalTime(
                        remainingSeconds: totalRemainingSeconds
                    ) ?? ""
                    SharedNavigationState.shared.updateProgress(
                        totalDistanceMeters: totalDistance,
                        remainingSeconds: totalRemainingSeconds,
                        arrivalTimeString: arrivalTime
                    )
                }
                
                // Forward command details for updates
                self.owner?.onCommandReceived?(command)
                self.owner?.onCommandDistanceChanged?(distanceMeters)
                if remainingTimeSeconds.isFinite && remainingTimeSeconds > 0 {
                    self.owner?.onCommandRemainingTimeChanged?(remainingTimeSeconds)
                }
            }
            return false // Don't consume, allow narrator to handle
        }
    }
    
    @discardableResult
    private func handleDestinationReached() -> Bool {
        guard !isDestinationStopScheduled, !isStopping else { return false }
        isDestinationStopScheduled = true
        Logger.log("handleDestinationReached: Hedefe ulaşıldı; SDK doğal stop için bekleniyor.", level: .info)
        // Note: SDK already provides voice guidance for arrival, no need for extra announcement

        SharedNavigationState.shared.markAllInstructionsCompleted()

        // Android normally lets the SDK stop itself at arrival. Keep a
        // cancellable fallback only for SDK versions that fail to emit
        // onNavigationStopped; natural stop cancels this work item.
        let workItem = DispatchWorkItem { [weak self] in
            guard let self,
                  !self.isStopping,
                  self.navigationState == .navigating,
                  self.navigationBundle != nil else { return }
            self.destinationStopWorkItem = nil
            Logger.log("handleDestinationReached: SDK stop gelmedi, güvenli fallback tetiklendi.", level: .warning)
            self.stopNavigation()
        }
        destinationStopWorkItem = workItem
        DispatchQueue.main.asyncAfter(deadline: .now() + 4.0, execute: workItem)
        return true
    }

    /// Mirrors Android's onNavigationStopped cleanup. The SDK may stop itself
    /// when the destination is reached, so cleanup cannot depend solely on an
    /// explicit stopNavigation() call from the UI.
    private func handleNavigationStoppedBySDK() {
        // Better-route promotion may emit an intermediate stop before recalculation.
        // Do not tear down the active navigation session in that case.
        guard !isBetterRouteTransition else {
            Logger.log("handleNavigationStoppedBySDK: better route geçişi, yok sayıldı.", level: .info)
            return
        }
        Logger.log("SDK durdurma sonrası navigasyon katmanları temizleniyor.", level: .info)

        isStopping = true
        invalidateRouteProgressSession()
        destinationStopWorkItem?.cancel()
        destinationStopWorkItem = nil
        isDestinationStopScheduled = false

        navigationCalculationTask?.cancel()
        navigationCalculationTask = nil

        if let mapView {
            detachNavigationLayers(from: mapView)
        } else {
            addedNavigationLayers.removeAll()
        }

        navigationBundle = nil
        commandListener = nil
        narrator = nil
        NavigationTtsAnnouncer.shared.reset()
        isStartingNavigation = false

        if navigationState != .idle {
            navigationState = .idle
            CrashlyticsReporter.setNavigationContext(state: "idle", carPlayActive: isCarPlayActive)
            onStateChanged?(.idle)
        }
    }

    // MARK: - SharedNavigationState Helpers
    
    /// Maps navigation command to SF Symbol icon name
    /// Uses same command extraction logic as BaseMapViewModel to avoid JSON issues
    func mapCommandToIconName(_ command: YBNavigationCommand) -> String {
        BaseMapViewModel.commandTextFormatter.navigationIconName(from: command)
    }
    
    /// Calculates arrival time from remaining seconds
    func calculateArrivalTime(remainingSeconds: Double) -> String {
        guard remainingSeconds.isFinite && remainingSeconds > 0 else {
            return ""
        }
        
        let arrivalDate = Date().addingTimeInterval(remainingSeconds)
        let formatter = DateFormatter()
        formatter.dateFormat = "HH:mm"
        return formatter.string(from: arrivalDate)
    }
    
    // MARK: - Voice guidance
    private func prepareVoiceAudioSession() {
        // Setup audio session for playback (non-blocking)
        do {
            try AVAudioSession.sharedInstance().setCategory(.playback, mode: .spokenAudio, options: [.mixWithOthers])
            try AVAudioSession.sharedInstance().setActive(true)
        } catch {
            print("NavigationService: Audio session setup failed: \(error.localizedDescription)")
        }
    }

    /// Builds the narrator for the selected sound mode. Returns `nil` when the
    /// user picked the system TTS voice; announcements are then produced by
    /// `NavigationTtsAnnouncer` instead of the SDK.
    private func makeVoiceNarrator() -> AssetsVoiceNarrator? {
        let soundMode = SettingsManager.shared.soundMode
        guard let assetName = soundMode.voiceAssetName else { return nil }

#if YOLBIL_LOCAL_SPEECH
        // EMA kayıt çalamadığı için bip seçiliyken bipi çalan normal oynatıcı kullanılır.
        if soundMode == .localAi && !GuidanceBeep.shared.isSelected {
            if let localNarrator = makeLocalSpeechNarrator() {
                print("NavigationService: Local Turkish speech (EMA) configured")
                return localNarrator
            }
            // Yerel ses açılamadı (model paketi yok vb.): aşağıda kayıtlı ses paketiyle devam edilir.
            print("NavigationService: Local speech unavailable, using recorded voice \(assetName)")
        }
#endif

        if let voiceNarrator = loadVoiceNarrator(named: assetName) {
            print("NavigationService: Voice narrator configured with \(assetName)")
            return voiceNarrator
        }

        // Android parity: fall back to the default package when the selected one is missing.
        if let defaultAssetName = SoundMode.defaultMode.voiceAssetName,
           defaultAssetName != assetName,
           let fallbackNarrator = loadVoiceNarrator(named: defaultAssetName) {
            print("NavigationService: \(assetName) not found, falling back to \(defaultAssetName)")
            return fallbackNarrator
        }

        print("NavigationService: Voice assets not found. Add \(assetName) to the app bundle to enable guidance.")
        return nil
    }

#if YOLBIL_LOCAL_SPEECH
    /// Android `ConnectedLocalSpeech` karşılığı: yalnız EMA (ortak LocalSpeechPlayer) ile kurulan anlatıcı.
    /// Kayıtlı sese yedek, sistem TTS'e devretme ve yol adı okuma yok. Oyuncu açılamazsa nil.
    private func makeLocalSpeechNarrator() -> AssetsVoiceNarrator? {
        guard let player = LocalSpeechHub.player else { return nil }
        return PhoneVoiceNarrator(speechPlayer: player)
    }
#endif

    private func loadVoiceNarrator(named assetName: String) -> AssetsVoiceNarrator? {
        guard let zipData = YBAssetUtils.loadAsset(assetName),
              let assetPackage = YBZippedAssetPackage(zip: zipData) else {
            return nil
        }
        // Radar/koridor kayıtları da manevra sesleriyle aynı oynatıcıda çalar.
        return PhoneVoiceNarrator(voiceAssets: assetPackage)
    }

    private func configureVoiceNarratorIfAvailable(_ builder: YBYolbilNavigationBundleBuilder?) {
        prepareVoiceAudioSession()

        guard let voiceNarrator = makeVoiceNarrator() else {
            // System TTS mode: the SDK stays silent, VoiceGuidanceManager speaks.
            VoiceGuidanceManager.shared.prepareForNavigation()
            narrator = nil
            return
        }

        // Seçili yönlendirme türü (sesli / bip) oynatıcının 1. derece anonslarına uygulanır.
        GuidanceBeep.shared.configure(voiceNarrator)
        builder?.setNarrator(voiceNarrator)
        // Keep strong reference to avoid ARC releasing it
        self.narrator = voiceNarrator
    }

    /// The preview bundle is already built, so configure narration directly on
    /// its Navigation instance instead of rebuilding the route bundle.
    private func configureVoiceNarratorIfAvailable(_ navigation: YBNavigation?) {
        prepareVoiceAudioSession()

        guard let voiceNarrator = makeVoiceNarrator() else {
            VoiceGuidanceManager.shared.prepareForNavigation()
            navigation?.setNarrator(nil)
            narrator = nil
            return
        }

        // Seçili yönlendirme türü (sesli / bip) oynatıcının 1. derece anonslarına uygulanır.
        GuidanceBeep.shared.configure(voiceNarrator)
        navigation?.setNarrator(voiceNarrator)
        narrator = voiceNarrator
    }

    /// Android `applyVoiceGuidance` karşılığı: sesli yönlendirme ya da ses
    /// kaynağı değiştiğinde aktif navigasyonun narrator'ını yeniden kurar.
    func applyVoiceSettingsToActiveNavigation() {
        NavigationTtsAnnouncer.shared.reset()

        guard let navigation = getNavigation() else { return }

        if SettingsManager.shared.voiceGuidanceEnabled {
            configureVoiceNarratorIfAvailable(navigation)
        } else {
            navigation.setNarrator(nil)
            narrator = nil
        }
    }

    /// Rota üstü uyarı ayarlarını navigasyonu yeniden başlatmadan uygular.
    func applyDriverAlertSettingsToActiveNavigation() {
        DriverAlertStyleFactory.applySettings(
            to: navigationBundle,
            routeType: navigationRouteType,
            settings: SettingsManager.shared,
            carPlay: mapView is YBCarPlayMapView
        )
    }

    // MARK: - Helper Methods

    private func findBaseVectorLayer(from mapView: YolbilMapViewProtocol) -> YBVectorTileLayer? {
        guard let layers = mapView.getLayers() else { return nil }
        let count = layers.count()
        for i in 0..<count {
            if let layer = layers.get(i) as? YBVectorTileLayer {
                if let decoder = layer.getTileDecoder() as? YBMBVectorTileDecoder,
                   let styleSet = decoder.getCompiledStyleSet(),
                   styleSet.getStyleName() == "transport_style" {
                    return layer
                }
            }
        }
        return nil
    }
}

/// Route type for navigation
enum RouteType {
    case car
    case truck
    case pedestrian

    /// Valhalla costing profile sent to the SDK via `setRoutingProfile`.
    var valhallaProfile: String {
        switch self {
        case .car: return "auto"
        case .truck: return "truck"
        case .pedestrian: return "pedestrian"
        }
    }
}
