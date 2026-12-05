//
//  CarPlaySceneDelegate.swift
//  Yolbil Navigasyon
//

import CarPlay
import Combine
import UIKit
import MapKit
import YolbilMobileSDK

class CarPlaySceneDelegate: UIResponder, CPTemplateApplicationSceneDelegate, CPInterfaceControllerDelegate {
    
    // MARK: - Static CarPlay Connection Status
    /// Indicates whether CarPlay is currently connected
    /// Used by PhoneMapViewModel to determine if navigation should start on phone or CarPlay
    static private(set) var isCarPlayConnected: Bool = false
    static private(set) var isCarPlayMapActive = false
    static let mapRenderActivityChanged = Notification.Name("CarPlayMapRenderActivityChanged")
    private weak var connectedScene: CPTemplateApplicationScene?
    private var isSceneActive = false
    private var isMapTemplateVisible = false

    private func updateMapRendering() {
        let controller = carPlayMapViewController
        let active = MapRenderPolicy.carPlay(
            sceneActive: isSceneActive,
            templateVisible: isMapTemplateVisible,
            mapViewVisible: controller?.isMapViewVisible == true,
            mapReady: controller?.viewModel.mapView != nil
        )
        controller?.viewModel.setRenderActive(active)
        guard Self.isCarPlayMapActive != active else { return }
        Self.isCarPlayMapActive = active
        Logger.log("CarPlay map rendering active=\(active)", level: .info)
        NotificationCenter.default.post(name: Self.mapRenderActivityChanged, object: nil)
    }

    func templateDidAppear(_ aTemplate: CPTemplate, animated: Bool) {
        guard aTemplate === interfaceController?.topTemplate else { return }
        isMapTemplateVisible = aTemplate === mapTemplate
        updateMapRendering()
    }

    func templateDidDisappear(_ aTemplate: CPTemplate, animated: Bool) {
        guard aTemplate === mapTemplate else { return }
        isMapTemplateVisible = false
        updateMapRendering()
    }

    func sceneDidBecomeActive(_ scene: UIScene) {
        guard scene === connectedScene else { return }
        isSceneActive = true
        updateMapRendering()
    }

    func sceneWillResignActive(_ scene: UIScene) {
        guard scene === connectedScene else { return }
        isSceneActive = false
        updateMapRendering()
    }

    var interfaceController: CPInterfaceController?
    var carPlayMapViewController: CarPlayMapViewController?
    var mapTemplate: CPMapTemplate?
    var carPlayWindow: CPWindow?
    private let settingsViewController = CarPlaySettingsViewController()
    private let favoritesViewController = CarPlayFavoritesViewController()
    private let searchViewController = CarPlaySearchViewController()
    private let poiCategoryViewController = CarPlayPOICategoryViewController()
    
    // Pan interface auto-dismiss timer
    private var panInterfaceDismissTimer: Timer?
    private let panInterfaceTimeout: TimeInterval = 6.0 // 6 seconds
    private var isNavigating: Bool = false // Track navigation state
    private var isTripPreviewVisible: Bool = false // Track trip preview state
    
    // Daha İyi Rota alert state (Android Auto: AANavigationScreen.activeBetterRouteAlertId)
    private var betterRouteOfferCancellable: AnyCancellable?
    /// Rota satırlarındaki hız denetimi özeti.
    private var enforcementSummaryCancellable: AnyCancellable?
    /// Gösterilen önizleme ve kullandığı özetler.
    private var shownTripData: TripPreviewData?
    private var shownEnforcementLines: [Int: String] = [:]
    private var activeBetterRouteAlert: CPNavigationAlert?
    private var activeBetterRouteOfferId: Int?
    private var betterRouteTimeoutWorkItem: DispatchWorkItem?
    private var dismissingBetterRouteAlert: CPNavigationAlert?
    private var pendingBetterRouteOffer: BetterRouteOffer?
    /// Durum Bildir sırasında bekletilen teklif.
    private var deferredBetterRouteOffer: (offer: BetterRouteOffer, firstShownAt: Date)?
    private var betterRouteFirstShown: (id: Int, at: Date)?
    private var isDrainScheduled = false

    private let trafficEventController = CarPlayTrafficEventController()
    private var voiceSettingsObserver: NSObjectProtocol?
    private var mapTypeObserver: NSObjectProtocol?
    private var routeTypeObserver: NSObjectProtocol?
    private var pedestrianAlert: CPAlertTemplate?

    // Back button for trip preview mode
    private lazy var backButton: CPBarButton = {
        let button = CPBarButton(image: UIImage(systemName: "chevron.left") ?? UIImage()) { [weak self] _ in
            self?.cancelTripPreview()
        }
        return button
    }()
    
    // Store original leading buttons to restore later
    private var originalLeadingButtons: [CPBarButton] = []
    
    private lazy var panToggleMapButton: CPMapButton = {
        let button = CPMapButton { [weak self] _ in
            self?.resetPanInterfaceDismissTimer() // Reset timer on interaction
            self?.togglePanInterface()
        }
        button.isEnabled = false
        let icon = panToggleIcon(isVisible: false)
        button.image = icon
        button.focusedImage = icon
        return button
    }()
    
    private lazy var zoomInButton: CPMapButton = {
        let button = CPMapButton { [weak self] _ in
            self?.resetPanInterfaceDismissTimer() // Reset timer on interaction
            self?.carPlayMapViewController?.zoomIn()
        }
        let icon = createPlusImage()
        button.image = icon
        button.focusedImage = icon
        return button
    }()
    
    private lazy var zoomOutButton: CPMapButton = {
        let button = CPMapButton { [weak self] _ in
            self?.resetPanInterfaceDismissTimer() // Reset timer on interaction
            self?.carPlayMapViewController?.zoomOut()
        }
        let icon = createMinusImage()
        button.image = icon
        button.focusedImage = icon
        return button
    }()
    
    private lazy var centerButton: CPMapButton = {
        let button = CPMapButton { [weak self] _ in
            self?.resetPanInterfaceDismissTimer() // Reset timer on interaction
            self?.carPlayMapViewController?.centerToCurrentLocation()
        }
        let icon = createLocationImage()
        button.image = icon
        button.focusedImage = icon
        return button
    }()
    
    private lazy var panUpButton: CPMapButton = {
        let button = CPMapButton { [weak self] _ in
            self?.resetPanInterfaceDismissTimer() // Reset timer on interaction
            self?.carPlayMapViewController?.panUp()
        }
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        button.image = UIImage(systemName: "arrow.up", withConfiguration: config) ?? UIImage()
        button.focusedImage = UIImage(systemName: "arrow.up", withConfiguration: config) ?? UIImage()
        return button
    }()
    
    private lazy var stopNavigationButton: CPBarButton = {
        let button = CPBarButton(image: createStopNavigationImage()) { [weak self] _ in
            self?.stopNavigation()
        }
        return button
    }()
    
    private lazy var favoritesButton: CPBarButton = {
        let button = CPBarButton(image: createFavoritesImage()) { [weak self] _ in
            self?.showFavoritesScreen()
        }
        return button
    }()
    
    private lazy var settingsBarButton: CPBarButton = {
        let button = CPBarButton(image: createSettingsImage()) { [weak self] _ in
            self?.showSettingsScreen()
        }
        return button
    }()
    
    private lazy var poiSearchButton: CPBarButton = {
        let button = CPBarButton(image: createPOISearchImage()) { [weak self] _ in
            self?.showPOICategoryScreen()
        }
        return button
    }()

    private lazy var searchBarButton: CPBarButton = {
        let button = CPBarButton(image: createSearchImage()) { [weak self] _ in
            self?.showSearchScreen()
        }
        return button
    }()
    
    private lazy var panToggleBarButton: CPBarButton = {
        let icon = panToggleIcon(isVisible: true) ?? UIImage(systemName: "circle") ?? UIImage()
        let button = CPBarButton(image: icon) { [weak self] _ in
            self?.resetPanInterfaceDismissTimer() // Reset timer on interaction
            self?.togglePanInterface()
        }
        return button
    }()

    private lazy var panDoneBarButton: CPBarButton = {
        let button = CPBarButton(title: String(localized: "Bitti", bundle: LanguageChangeHelper.bundle)) { [weak self] _ in
            guard let self, self.mapTemplate?.isPanningInterfaceVisible == true else { return }
            self.togglePanInterface()
        }
        return button
    }()

    private lazy var incidentReportBarButton: CPBarButton = {
        let button = CPBarButton(image: createIncidentReportImage()) { [weak self] _ in
            self?.trafficEventController.openIncidentPanel()
        }
        return button
    }()

    private lazy var voiceMuteBarButton: CPBarButton = {
        let icon = Self.voiceMuteIcon(isMuted: !SettingsManager.shared.voiceGuidanceEnabled)
        let button = CPBarButton(image: icon) { [weak self] _ in
            self?.toggleVoiceMute()
        }
        return button
    }()
    
    // MARK: - Scene Lifecycle
    
    func templateApplicationScene(
        _ templateApplicationScene: CPTemplateApplicationScene,
        didConnect interfaceController: CPInterfaceController,
        to window: CPWindow
    ) {
        self.interfaceController?.delegate = nil
        self.interfaceController = interfaceController
        connectedScene = templateApplicationScene
        isSceneActive = templateApplicationScene.activationState == .foregroundActive
        isMapTemplateVisible = false
        updateMapRendering()
        interfaceController.delegate = self

        // Hızlı ayrıl/bağlan döngüsünde önceki araç ekranı hâlâ duruyorsa
        // native sahipliğini önce bırak; iki CarPlay haritası aynı anda
        // yaşarsa blue dot yanlış haritaya bağlanıyor.
        if let staleController = carPlayMapViewController {
            staleController.viewModel.releaseMapView()
            carPlayMapViewController = nil
        }

        // Update static connection status
        CarPlaySceneDelegate.isCarPlayConnected = true
        

        
        self.carPlayWindow = window
        
        let carPlayVC = CarPlayMapViewController()
        carPlayVC.viewModel.setRenderActive(false)
        carPlayVC.mapVisibilityChanged = { [weak self, weak carPlayVC] in
            guard let self, let carPlayVC, self.carPlayMapViewController === carPlayVC else { return }
            self.updateMapRendering()
        }
        // Ekranı view yüklenmeden önce ver: YBCarPlayMapView DPI'ı buradan kuruyor.
        carPlayVC.carPlayScreen = window.screen
        // Ev/iş markerına dokununca, favoriler listesinden seçmiş gibi doğrudan oraya rota başlar.
        carPlayVC.viewModel.onFavoriteMarkerTapped = { [weak self] favorite in
            guard let interfaceController = self?.interfaceController else { return }
            CarPlayNavigationCoordinator.startNavigation(to: favorite, interfaceController: interfaceController)
        }
        carPlayVC.panInterfaceVisibilityChanged = { [weak self] isVisible in
            guard let self = self, let mapTemplate = self.mapTemplate else { return }
            self.updatePanToggleButtonAppearance(isVisible: isVisible)
            // Update buttons when pan interface visibility changes
            if isVisible {
                self.updateMapButtons(for: mapTemplate)
                self.updateNavigationBarButtons(isNavigating: self.isNavigating)
                self.startPanInterfaceDismissTimer()
            } else {
                self.updateMapButtons(for: mapTemplate)
                self.updateNavigationBarButtons(isNavigating: self.isNavigating)
                self.cancelPanInterfaceDismissTimer()
            }
        }
        carPlayVC.panInteractionHandler = { [weak self] in
            // Reset timer when user interacts with pan interface
            self?.resetPanInterfaceDismissTimer()
        }
        carPlayVC.navigationAlertDismissed = { [weak self] alert, context in
            self?.handleNavigationAlertDismissed(alert, context: context)
        }
        self.carPlayMapViewController = carPlayVC

        trafficEventController.host = self
        trafficEventController.attach(to: carPlayVC.viewModel.navigationService)

        let mapTemplate = CPMapTemplate()
        mapTemplate.mapDelegate = carPlayVC
        // CarPlay yönlendirme kartının (mesafe + talimat) arka planı. Ayarlanmazsa
        // sistem varsayılanı kırmızı çiziyor. Haritadaki manevra oku ve rota
        // çizgisiyle aynı mavi kullanılır.
        mapTemplate.guidanceBackgroundColor = UIColor(
            red: 0.0 / 255.0,
            green: 120.0 / 255.0,
            blue: 255.0 / 255.0,
            alpha: 1.0
        )
        carPlayVC.mapTemplate = mapTemplate // Set map template reference
        
        // CarPlay lifecycle callbacks run on the template UI actor. Configure the
        // window synchronously before presenting the root template so UIKit does
        // not start overlapping appearance transitions.
        window.rootViewController = carPlayVC
        window.isHidden = false
        window.makeKeyAndVisible()
        
        // CarPlay navigation bar'ı her iki tarafta en fazla 2 butona izin verir.
        // Fazlası sessizce atılır, bu yüzden butonları leading/trailing arasında paylaştırıyoruz.
        mapTemplate.leadingNavigationBarButtons = [favoritesButton, searchBarButton]
        
        // Show settings button on trailing side when not navigating (stop button replaces it during navigation)
        mapTemplate.trailingNavigationBarButtons = [poiSearchButton, settingsBarButton]
        
        // Pan toggle butonu ile birlikte tüm butonları ekle
        updateMapButtons(for: mapTemplate)
        panToggleMapButton.isEnabled = true
        
        self.mapTemplate = mapTemplate
        
        // Observe navigation state changes
        setupNavigationStateObserver()
        setupBetterRouteOfferObserver()
        setupEnforcementSummaryObserver()

        // Notify observers only after CarPlay accepts the root template.
        interfaceController.setRootTemplate(mapTemplate, animated: false) { [weak self, weak interfaceController] success, error in
            guard let self, let interfaceController, self.interfaceController === interfaceController else { return }
            if let error {
                print("CarPlaySceneDelegate: root template failed: \(error.localizedDescription)")
            }

            guard success else { return }
            self.updateMapRendering()
            NotificationCenter.default.post(
                name: NSNotification.Name("CarPlayConnectionChanged"),
                object: nil,
                userInfo: ["isConnected": true]
            )
        }
    }
    
    func templateApplicationScene(
        _ templateApplicationScene: CPTemplateApplicationScene,
        didDisconnect interfaceController: CPInterfaceController,
        from window: CPWindow
    ) {
        print("CarPlaySceneDelegate: templateApplicationScene didDisconnect called")
        guard self.interfaceController === interfaceController, connectedScene === templateApplicationScene else { return }
        handleCarPlayDisconnection()
    }
    
    // Use sceneDidDisconnect as a fallback for invalidation events
    func sceneDidDisconnect(_ scene: UIScene) {
        if scene === connectedScene {
            print("CarPlaySceneDelegate: sceneDidDisconnect called")
            // Only trigger if we think we are still connected
            if CarPlaySceneDelegate.isCarPlayConnected {
                handleCarPlayDisconnection()
            }
        }
    }
    
    func sceneDidEnterBackground(_ scene: UIScene) {
        guard scene === connectedScene else { return }
        isSceneActive = false
        updateMapRendering()
        dismissBetterRouteOffer(rejectCandidate: true)
    }
    
    /// Ayrılma sırası önemlidir ve Android Auto `AAYolbilBridge.release()`
    /// akışını izler: önce araç ekranının native sahipliği **senkron** bırakılır,
    /// ancak ondan sonra bağlantı kesildi bildirimi yayınlanır.
    ///
    /// Eskiden bildirim önce gidiyordu; `PhoneMapViewModel.onCarPlayDisconnected()`
    /// telefon navigasyonunu başlatırken CarPlay'in navigation bundle'ı ve snap
    /// proxy'si hâlâ canlı oluyordu. İki bundle aynı anda çalıştığı için blue dot
    /// kayboluyor, rota katmanı asılı kalıyor ve harita yer yer render etmiyordu.
    private func handleCarPlayDisconnection() {
        guard Thread.isMainThread else {
            DispatchQueue.main.sync { self.handleCarPlayDisconnection() }
            return
        }

        // didDisconnect ve sceneDidDisconnect aynı ayrılma için art arda
        // gelebiliyor. İkinci çağrıda bildirimi tekrar yayınlamak telefonun
        // devralma mantığını ikinci kez tetikliyordu.
        guard CarPlaySceneDelegate.isCarPlayConnected || carPlayMapViewController != nil else {
            return
        }

        // Update static connection status
        CarPlaySceneDelegate.isCarPlayConnected = false
        connectedScene = nil
        isSceneActive = false
        isMapTemplateVisible = false
        updateMapRendering()
        interfaceController?.delegate = nil

        // Android Auto: Screen.onDestroy -> dismissBetterRouteOffer(rejectCandidate = false)
        dismissBetterRouteOffer(rejectCandidate: false)
        betterRouteOfferCancellable = nil
        enforcementSummaryCancellable = nil
        trafficEventController.teardown()

        if let observer = voiceSettingsObserver {
            NotificationCenter.default.removeObserver(observer)
            voiceSettingsObserver = nil
        }

        if let observer = mapTypeObserver {
            NotificationCenter.default.removeObserver(observer)
            mapTypeObserver = nil
        }

        if let observer = routeTypeObserver {
            NotificationCenter.default.removeObserver(observer)
            routeTypeObserver = nil
        }
        pedestrianAlert = nil

        // 1. Araç ekranının native kaynaklarını sırayla bırak. Bu, aktif
        //    navigasyonu durdurur, blue dot katmanını söker ve CarPlay'in SDK
        //    konum kaynağını kapatır. Telefonun kaynağına dokunmaz.
        carPlayMapViewController?.viewModel.releaseMapView()

        self.interfaceController = nil
        self.mapTemplate = nil
        self.carPlayMapViewController = nil
        self.carPlayWindow?.isHidden = true
        self.carPlayWindow?.rootViewController = nil
        self.carPlayWindow = nil
        resetPanToggleState()
        cancelPanInterfaceDismissTimer() // Ensure timer is cancelled

        // 2. Araç tarafı tamamen bırakıldıktan sonra telefonu haberdar et.
        NotificationCenter.default.post(
            name: NSNotification.Name("CarPlayConnectionChanged"),
            object: nil,
            userInfo: ["isConnected": false]
        )
    }
    
    // MARK: - Helper Methods
    
    private func createPlusImage() -> UIImage {
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        return UIImage(systemName: "plus", withConfiguration: config) ?? UIImage()
    }
    
    private func createMinusImage() -> UIImage {
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        return UIImage(systemName: "minus", withConfiguration: config) ?? UIImage()
    }
    
    private func createLocationImage() -> UIImage {
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        return UIImage(systemName: "location.fill", withConfiguration: config) ?? UIImage()
    }
    
    private func createSettingsImage() -> UIImage {
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        return UIImage(systemName: "gearshape.fill", withConfiguration: config) ?? UIImage()
    }
    
    private func createFavoritesImage() -> UIImage {
        return UIImage(named: "bookmarks") ?? UIImage()
    }
    
    private func createStopNavigationImage() -> UIImage {
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        return UIImage(systemName: "xmark.circle.fill", withConfiguration: config) ?? UIImage()
    }
    
    private func createPOISearchImage() -> UIImage {
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        return UIImage(systemName: "mappin.circle.fill", withConfiguration: config) ?? UIImage()
    }

    private func createSearchImage() -> UIImage {
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        return UIImage(systemName: "magnifyingglass", withConfiguration: config) ?? UIImage()
    }

    private func createIncidentReportImage() -> UIImage {
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        return UIImage(systemName: "exclamationmark.bubble.fill", withConfiguration: config) ?? UIImage()
    }

    private static func voiceMuteIcon(isMuted: Bool) -> UIImage {
        let config = UIImage.SymbolConfiguration(pointSize: 20, weight: .medium)
        let symbolName = isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill"
        return UIImage(systemName: symbolName, withConfiguration: config) ?? UIImage()
    }

    private func updateVoiceMuteButtonIcon() {
        let isMuted = !SettingsManager.shared.voiceGuidanceEnabled
        let icon = Self.voiceMuteIcon(isMuted: isMuted)
        voiceMuteBarButton.image = icon
    }

    private func toggleVoiceMute() {
        SettingsManager.shared.voiceGuidanceEnabled.toggle()
    }

    private func showSettingsScreen() {
        guard let interfaceController = interfaceController,
              let mapViewModel = carPlayMapViewController?.viewModel else { return }
        let settingsTemplate = settingsViewController.createSettingsTemplate(
            interfaceController: interfaceController,
            mapViewModel: mapViewModel
        )
        interfaceController.pushTemplate(settingsTemplate, animated: true)
    }
    
    private func showFavoritesScreen() {
        guard let interfaceController = interfaceController else { return }
        let template = favoritesViewController.createFavoritesTemplate(interfaceController: interfaceController)
        interfaceController.pushTemplate(template, animated: true)
    }

    private func showSearchScreen() {
        guard let interfaceController = interfaceController else { return }
        let template = searchViewController.createSearchTemplate(interfaceController: interfaceController)
        interfaceController.pushTemplate(template, animated: true)
    }
    
    private func showPOICategoryScreen() {
        guard let interfaceController = interfaceController else { return }
        let template = poiCategoryViewController.createCategoryTemplate(interfaceController: interfaceController)
        interfaceController.pushTemplate(template, animated: true)
    }
    
    // MARK: - Pan Interface Controls
    
    private func togglePanInterface() {
        guard let mapTemplate = mapTemplate else { return }
        if mapTemplate.isPanningInterfaceVisible {
            mapTemplate.dismissPanningInterface(animated: true)
            updatePanToggleButtonAppearance(isVisible: false)
        } else {
            mapTemplate.showPanningInterface(animated: true)
            updatePanToggleButtonAppearance(isVisible: true)
        }
        // Panning interface açıldığında/kapandığında butonları yeniden ayarla
        // Delegate metodları da çağrılacak ama burada da güncelleyelim
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            self.updateMapButtons(for: mapTemplate)
            self.updateNavigationBarButtons(isNavigating: self.isNavigating)
        }
    }
    
    private func updateMapButtons(for mapTemplate: CPMapTemplate) {
        // Panning interface açıkken maksimum 2 buton gösterilir
        if mapTemplate.isPanningInterfaceVisible {
            mapTemplate.mapButtons = [zoomInButton, zoomOutButton]
        } else {
            mapTemplate.mapButtons = [panToggleMapButton, zoomInButton, zoomOutButton, centerButton]
        }
    }
    
    private func updatePanToggleButtonAppearance(isVisible: Bool) {
        let icon = panToggleIcon(isVisible: isVisible)
        panToggleMapButton.image = icon
        panToggleMapButton.focusedImage = icon
        // Update navigation bar button icon as well
        panToggleBarButton.image = icon
    }
    
    private func resetPanToggleState() {
        panToggleMapButton.isEnabled = false
        updatePanToggleButtonAppearance(isVisible: false)
        cancelPanInterfaceDismissTimer()
    }
    
    private func panToggleIcon(isVisible: Bool) -> UIImage? {
        let symbolName = isVisible ? "xmark.circle.fill" : "arrow.up.left.and.arrow.down.right.circle"
        return UIImage(systemName: symbolName) ?? UIImage(systemName: "circle")
    }
    
    // MARK: - Navigation Controls
    
    private func setupNavigationStateObserver() {
        // Observe navigation state changes from ViewModel
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleNavigationStateChanged(_:)),
            name: NSNotification.Name("CarPlayNavigationStateChanged"),
            object: nil
        )

        // Observe trip preview requests
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleShowTripPreview(_:)),
            name: NSNotification.Name("CarPlayShowTripPreview"),
            object: nil
        )

        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleRoutePreviewReady),
            name: NSNotification.Name("CarPlayRoutePreviewReady"),
            object: nil
        )

        // Observe navigation requests from Phone
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleCarPlayNavigateToLocation(_:)),
            name: NSNotification.Name("CarPlayNavigateToLocation"),
            object: nil
        )

        voiceSettingsObserver = NotificationCenter.default.addObserver(
            forName: SettingsManager.voiceSettingsChangedNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.updateVoiceMuteButtonIcon()
        }

        mapTypeObserver = NotificationCenter.default.addObserver(
            forName: NSNotification.Name("CarPlayMapTypeChanged"),
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.carPlayMapViewController?.viewModel.applyMapType(SettingsManager.shared.carPlayMapType)
        }

        // Android Auto (6c8fd12f): yaya modunda araç ekranı açıklama gösterir.
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handlePedestrianNotSupported(_:)),
            name: CarPlayMapViewModel.pedestrianNotSupportedNotification,
            object: nil
        )

        routeTypeObserver = NotificationCenter.default.addObserver(
            forName: SettingsManager.routeTypeChangedNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.handleRouteTypeChanged()
        }
    }

    private func handleRouteTypeChanged() {
        if SettingsManager.shared.routeType == "pedestrian" {
            guard isNavigating || isTripPreviewVisible,
                  interfaceController?.presentedTemplate == nil else { return }
            NotificationCenter.default.post(
                name: CarPlayMapViewModel.pedestrianNotSupportedNotification,
                object: nil
            )
        } else if let pedestrianAlert, interfaceController?.presentedTemplate === pedestrianAlert {
            self.pedestrianAlert = nil
            interfaceController?.dismissTemplate(animated: true) { _, _ in }
        }
    }

    @objc private func handlePedestrianNotSupported(_ notification: Notification) {
        guard let interfaceController else { return }

        // İkinci sunum NSGenericException ile çöker.
        guard interfaceController.presentedTemplate == nil else { return }

        let destination = notification.userInfo?["coordinate"] as? CLLocationCoordinate2D

        let alert = CPAlertTemplate(
            titleVariants: [
                String(
                    localized: "Rotayı CarPlay'de izlemek için arabayla yol tarifine geçip navigasyonu tekrar başlatın",
                    bundle: LanguageChangeHelper.bundle
                )
            ],
            actions: [
                CPAlertAction(title: String(localized: "Navigasyondan çık", bundle: LanguageChangeHelper.bundle), style: .cancel) { [weak self] _ in
                    guard let self else { return }
                    self.pedestrianAlert = nil
                    self.interfaceController?.dismissTemplate(animated: true) { _, _ in }
                    if self.isNavigating {
                        // Telefon, aşağıdaki bildirimle kendi oturumunu kapatıp
                        // rota önizlemesine geçer; burada ikinci kez senkron durdurma yapma.
                        self.carPlayMapViewController?.viewModel.stopNavigation(syncToPhone: false)
                    } else if self.isTripPreviewVisible {
                        self.cancelTripPreview()
                    }
                    var userInfo: [AnyHashable: Any] = [:]
                    if let destination {
                        userInfo["coordinate"] = destination
                    }
                    NotificationCenter.default.post(
                        name: CarPlayMapViewModel.pedestrianReturnToPreviewNotification,
                        object: nil,
                        userInfo: userInfo
                    )
                }
            ]
        )
        pedestrianAlert = alert
        interfaceController.presentTemplate(alert, animated: true) { _, error in
            if let error {
                print("CarPlay: Yaya uyarısı gösterilemedi: \(error.localizedDescription)")
            }
        }
    }
    
    // MARK: - Trip Preview
    
    private var pendingTripData: TripPreviewData?
    
    @objc private func handleShowTripPreview(_ notification: Notification) {
        guard let userInfo = notification.userInfo,
              let data = userInfo["data"] as? TripPreviewData else {
            print("CarPlay: Cannot show trip preview - missing data")
            return
        }
        pendingTripData = data
        presentPendingTripPreview()
    }

    @objc private func handleRoutePreviewReady() {
        presentPendingTripPreview()
    }

    /// Builds the preview from the routes drawn by the view model, so the row
    /// indexes match the prepared bundle navigation starts from.
    private func presentPendingTripPreview() {
        guard let pending = pendingTripData,
              let mapTemplate = mapTemplate,
              let viewModel = carPlayMapViewController?.viewModel else { return }

        let drawnRoutes = viewModel.routeResults
        guard !drawnRoutes.isEmpty else { return }
        pendingTripData = nil
        shownTripData = pending

        let data = TripPreviewData(
            destination: pending.destination,
            distance: drawnRoutes[0].distance,
            duration: drawnRoutes[0].duration
        )

        // Create trip origin (current location)
        guard let currentLocation = LocationManager.shared.currentLocation?.coordinate else {
            print("CarPlay: Cannot show trip preview - no current location")
            return
        }
        
        let origin = MKMapItem(placemark: MKPlacemark(coordinate: currentLocation))
        origin.name = String(localized: "Konumunuz", bundle: LanguageChangeHelper.bundle)
        
        // Create trip destination with full details
        let destinationPlacemark = MKPlacemark(coordinate: data.destination.coordinate)
        let destinationMapItem = MKMapItem(placemark: destinationPlacemark)
        destinationMapItem.name = data.destination.name.isEmpty ? String(localized: "Hedef", bundle: LanguageChangeHelper.bundle) : data.destination.name
        
        // Format route information for display
        let arrivalTime = calculateArrivalTime(durationSeconds: data.duration)
        let durationFormatted = formatDuration(data.duration)
        let distanceFormatted = formatDistanceMeters(data.distance)
        
        // One route choice per alternative (Android Auto: updateRouteOptionsAA).
        // CarPlay shows summaryVariants as the row title and selectionSummaryVariants
        // beneath it; the trip-level estimates are shared by every row.
        let maxRouteChoices = Int(Constants.API.gatewayMaxAlternatives) + 1
        // Hız denetimi özeti ("1 hız koridoru · 7 radar").
        let enforcementLines = SpeedEnforcementUiState.shared.routeSummaryLines
        shownEnforcementLines = enforcementLines
        let routeChoices = drawnRoutes.prefix(maxRouteChoices).enumerated().map { index, route -> CPRouteChoice in
            let title = routeChoiceTitle(for: index)
            var detail = "\(formatDuration(route.duration)) · \(formatDistanceMeters(route.distance))"
            if let native = viewModel.routingService.previewNativeRouteIndex(forDisplayed: index),
               let enforcement = enforcementLines[native] {
                detail += " · \(enforcement)"
            }
            let choice = CPRouteChoice(
                summaryVariants: [title],
                additionalInformationVariants: [detail],
                selectionSummaryVariants: [detail]
            )
            // CPRouteChoice is NSCopying, so the index travels in userInfo
            var routeData = data
            routeData.routeIndex = index
            choice.userInfo = routeData
            return choice
        }

        let trip = CPTrip(
            origin: origin,
            destination: destinationMapItem,
            routeChoices: routeChoices
        )
        trip.userInfo = data

        // Estimates follow the browsed alternative via the map delegate
        let travelEstimates = CPTravelEstimates(
            distanceRemaining: viewModel.formatDistanceForCarPlay(meters: data.distance),
            timeRemaining: data.duration
        )

        // Configure button text (Android Auto: txt_aa_lets_go / txt_aa_routes_title)
        let textConfig = CPTripPreviewTextConfiguration(
            startButtonTitle: String(localized: "Gidelim", bundle: LanguageChangeHelper.bundle),
            additionalRoutesButtonTitle: routeChoices.count > 1 ? String(localized: "Rotalar", bundle: LanguageChangeHelper.bundle) : nil,
            overviewButtonTitle: String(localized: "Önizleme", bundle: LanguageChangeHelper.bundle)
        )
        
        // Store original leading buttons before changing (not on refresh)
        if !isTripPreviewVisible {
            originalLeadingButtons = mapTemplate.leadingNavigationBarButtons
        }
        
        // Replace search/favorites buttons with back button during trip preview
        mapTemplate.leadingNavigationBarButtons = [backButton]
        isTripPreviewVisible = true
        
        // Show trip preview panel on map (this overlays on the map, doesn't push new screen)
        mapTemplate.showTripPreviews([trip], textConfiguration: textConfig)
        mapTemplate.updateEstimates(travelEstimates, for: trip)

        print("CarPlay: Trip preview shown - \(routeChoices.count) rota, \(arrivalTime) varış, \(durationFormatted), \(distanceFormatted)")
    }
    
    private func cancelTripPreview() {
        guard let mapTemplate = mapTemplate else { return }
        
        // Hide trip preview panel
        mapTemplate.hideTripPreviews()
        
        // Restore original leading buttons
        mapTemplate.leadingNavigationBarButtons = originalLeadingButtons
        isTripPreviewVisible = false
        shownTripData = nil
        shownEnforcementLines = [:]

        // Clear route from map
        // Telefon (clearRoute): önizleme rotası SDK paketinin katmanlarıyla çizilir
        carPlayMapViewController?.viewModel.routingService.discardPreparedNavigationRoute()
        carPlayMapViewController?.viewModel.clearRouteLayer()
        carPlayMapViewController?.viewModel.clearDestinationMarker()
        
        // Konum butonuyla aynı: takip açılır, kamera kullanıcıya döner
        carPlayMapViewController?.centerToCurrentLocation()
        
        print("CarPlay: Trip preview cancelled - route cleared")
    }
    
    /// Route choice labels (Android Auto: updateRouteOptionsAA)
    private func routeChoiceTitle(for index: Int) -> String {
        switch index {
        case 0: return "İdeal"
        case 1: return "Alternatif"
        default: return "Alternatif \(index)"
        }
    }

    private func formatDistanceMeters(_ meters: Double) -> String {
        if meters < 1000 {
            // 1 km altında: tam sayı metre göster
            return String(format: "%.0f m", meters)
        } else {
            // 1 km üstü: 1 ondalık basamak ile km göster
            return String(format: "%.1f km", meters / 1000)
        }
    }
    
    private func formatDistance(_ meters: Double) -> String {
        if meters < 1000 {
            return String(format: "%.0f m", meters)
        } else {
            return String(format: "%.1f km", meters / 1000)
        }
    }
    
    private func formatDuration(_ seconds: Double) -> String {
        let totalMinutes = Int(seconds / 60)
        if totalMinutes < 60 {
            return String(localized: "\(totalMinutes) dk", bundle: LanguageChangeHelper.bundle)
        } else {
            let hours = totalMinutes / 60
            let minutes = totalMinutes % 60
            if minutes == 0 {
                return String(localized: "\(hours) sa", bundle: LanguageChangeHelper.bundle)
            }
            return String(localized: "\(hours) sa \(minutes) dk", bundle: LanguageChangeHelper.bundle)
        }
    }
    
    private func calculateArrivalTime(durationSeconds: Double) -> String {
        let arrivalDate = Date().addingTimeInterval(durationSeconds)
        let formatter = DateFormatter()
        formatter.dateFormat = "HH:mm"
        formatter.locale = Locale(identifier: "tr_TR")
        return formatter.string(from: arrivalDate)
    }
    
    // MARK: - Pan Interface Auto-Dismiss Timer
    
    private func startPanInterfaceDismissTimer() {
        cancelPanInterfaceDismissTimer()
        // Pan yalnızca çarpı / "Bitti" ile kapanır; otomatik kapanma zamanlayıcısı kurulmaz.
    }
    
    private func cancelPanInterfaceDismissTimer() {
        panInterfaceDismissTimer?.invalidate()
        panInterfaceDismissTimer = nil
    }
    
    private func resetPanInterfaceDismissTimer() {
        guard let mapTemplate = mapTemplate,
              mapTemplate.isPanningInterfaceVisible else {
            return
        }
        startPanInterfaceDismissTimer()
    }
    
    private func autoDismissPanInterface() {
        guard let mapTemplate = mapTemplate,
              mapTemplate.isPanningInterfaceVisible else {
            return
        }
        
        mapTemplate.dismissPanningInterface(animated: true)
        updatePanToggleButtonAppearance(isVisible: false)
        updateMapButtons(for: mapTemplate)
        updateNavigationBarButtons(isNavigating: isNavigating)
    }
    
    @objc private func handleCarPlayNavigateToLocation(_ notification: Notification) {
        guard let userInfo = notification.userInfo,
              let coordinate = userInfo["coordinate"] as? CLLocationCoordinate2D,
              let source = userInfo["source"] as? String,
              source == "phone" else { return }
        
        let startNavigation = userInfo["startNavigation"] as? Bool ?? false
        
        if startNavigation {
            // Dismiss any presented templates (like search) to show map
            if interfaceController?.topTemplate != mapTemplate && interfaceController?.topTemplate != nil {
                interfaceController?.popToRootTemplate(animated: true)
            }
            
            // Start navigation
            carPlayMapViewController?.viewModel.startNavigation(to: coordinate)
            
            // Set nav state immediately to update buttons
            isNavigating = true
            updateNavigationBarButtons(isNavigating: true)
        }
    }
    
    @objc private func handleNavigationStateChanged(_ notification: Notification) {
        guard let mapTemplate = mapTemplate,
              let navigating = notification.userInfo?["isNavigating"] as? Bool else {
            return
        }
        
        isNavigating = navigating
        
        // Android Auto: onNavigationStopped -> dismissBetterRouteOffer(rejectCandidate = false)
        if !navigating {
            dismissBetterRouteOffer(rejectCandidate: false)
        }
        trafficEventController.navigationStateChanged(isNavigating: navigating)
        
        // If navigation started and trip preview was visible, restore original buttons
        if navigating && isTripPreviewVisible {
            mapTemplate.leadingNavigationBarButtons = originalLeadingButtons
            isTripPreviewVisible = false
        }
        
        updateNavigationBarButtons(isNavigating: navigating)
    }
    
    private func updateNavigationBarButtons(isNavigating: Bool) {
        guard let mapTemplate = mapTemplate else { return }
        
        // Pan açıkken üst çubuk ve +/- butonları otomatik gizlenmesin.
        mapTemplate.automaticallyHidesNavigationBar = !mapTemplate.isPanningInterfaceVisible

        // Önizlemede geri butonu kalır.
        if !isTripPreviewVisible {
            mapTemplate.leadingNavigationBarButtons = isNavigating
                ? [searchBarButton, incidentReportBarButton]
                : [favoritesButton, searchBarButton]
        }

        // Navigation bar her tarafta en fazla 2 butona izin verdiği için dizileri 2 ile sınırlıyoruz.
        // Pan interface açıkken pan toggle butonunu navigation bar'a ekle
        if mapTemplate.isPanningInterfaceVisible {
            if isNavigating {
                mapTemplate.trailingNavigationBarButtons = [panDoneBarButton]
            } else {
                mapTemplate.trailingNavigationBarButtons = [panToggleBarButton, settingsBarButton]
            }
        } else {
            // Pan interface kapalıyken normal butonları göster
            if isNavigating {
                mapTemplate.trailingNavigationBarButtons = [stopNavigationButton, voiceMuteBarButton]
            } else {
                mapTemplate.trailingNavigationBarButtons = [poiSearchButton, settingsBarButton]
            }
        }
    }
    
    private func stopNavigation() {
        // Android Auto: cancelAAAndClear -> dismissBetterRouteOffer(rejectCandidate = true)
        dismissBetterRouteOffer(rejectCandidate: true)
        // Stop navigation on CarPlay and sync to phone
        carPlayMapViewController?.viewModel.stopNavigation(syncToPhone: true)
    }
    
    // MARK: - Daha İyi Rota (Android Auto: AANavigationScreen.showBetterRouteOffer)
    
    /// Özet önizleme açıldıktan sonra gelir: satırlar bir kez yenilenir.
    private func setupEnforcementSummaryObserver() {
        enforcementSummaryCancellable = SpeedEnforcementUiState.shared.$routeSummaryLines
            .receive(on: DispatchQueue.main)
            .sink { [weak self] lines in
                // Yalnız ilk gelişte (yenileme seçimi ilk rotaya döndürür).
                guard let self, self.isTripPreviewVisible, let data = self.shownTripData,
                      !lines.isEmpty, self.shownEnforcementLines.isEmpty else { return }
                self.pendingTripData = data
                self.presentPendingTripPreview()
            }
    }

    /// Offer non-nil: show the banner. Offer nil: it was answered elsewhere, only drop the banner.
    private func setupBetterRouteOfferObserver() {
        betterRouteOfferCancellable = SharedNavigationState.shared.$betterRouteOffer
            .receive(on: DispatchQueue.main)
            .sink { [weak self] offer in
                guard let self else { return }
                if let offer {
                    self.showBetterRouteOffer(offer)
                } else {
                    self.dismissBetterRouteOffer(rejectCandidate: false)
                }
            }
    }
    
    private func showBetterRouteOffer(_ offer: BetterRouteOffer) {
        guard offer.id != activeBetterRouteOfferId else { return }
        // Android Auto: isRoutingActive(); otherwise the offer belongs to the phone bundle
        guard let mapTemplate,
              carPlayMapViewController?.viewModel.isNavigating == true else { return }

        // Durum Bildir akışı bitene kadar bekletilir.
        if trafficEventController.isHoldingAlerts {
            if deferredBetterRouteOffer?.offer.id != offer.id {
                deferredBetterRouteOffer = (offer, Date())
            }
            return
        }
        trafficEventController.suspendForBetterRoute()

        // Android Auto: dismissAlert(previousAlertId). CarPlay drops a present() issued before
        // the old banner's didDismiss, so the replacement is presented from that callback.
        betterRouteTimeoutWorkItem?.cancel()
        betterRouteTimeoutWorkItem = nil
        let previousAlert = activeBetterRouteAlert ?? mapTemplate.currentNavigationAlert
        activeBetterRouteAlert = nil
        activeBetterRouteOfferId = offer.id
        
        guard let previousAlert else {
            pendingBetterRouteOffer = nil
            presentBetterRouteAlert(for: offer, on: mapTemplate)
            return
        }
        pendingBetterRouteOffer = offer
        dismissingBetterRouteAlert = previousAlert
        mapTemplate.dismissNavigationAlert(animated: false) { [weak self] dismissed in
            guard !dismissed else { return } // nothing was visible, no didDismiss will follow
            self?.dismissingBetterRouteAlert = nil
            self?.presentPendingBetterRouteOfferIfNeeded()
        }
    }
    
    private func presentPendingBetterRouteOfferIfNeeded() {
        guard let offer = pendingBetterRouteOffer else { return }
        pendingBetterRouteOffer = nil
        guard activeBetterRouteOfferId == offer.id, let mapTemplate else { return }
        presentBetterRouteAlert(for: offer, on: mapTemplate)
    }
    
    private func presentBetterRouteAlert(for offer: BetterRouteOffer, on mapTemplate: CPMapTemplate) {
        let title = BetterRoutePromptView.titleText(for: offer.savingsSeconds)
        var details: [String] = []
        if offer.candidateDistanceMeters > 0 {
            details.append(formatDistanceMeters(offer.candidateDistanceMeters))
        }
        if offer.candidateDurationSeconds > 0 {
            details.append(formatDuration(offer.candidateDurationSeconds))
        }
        let subtitle = details.joined(separator: " · ")
        
        // Android Auto: Kabul et = FLAG_PRIMARY (CarPlay fills the primaryAction blue)
        let acceptAction = CPAlertAction(title: String(localized: "Kabul et", bundle: LanguageChangeHelper.bundle), style: .default) { [weak self] _ in
            self?.resolveBetterRouteOffer(offer.id, accept: true)
        }
        let rejectAction = CPAlertAction(title: String(localized: "Reddet", bundle: LanguageChangeHelper.bundle), style: .default) { [weak self] _ in
            self?.resolveBetterRouteOffer(offer.id, accept: false)
        }
        
        let alert = CPNavigationAlert(
            titleVariants: [title],
            subtitleVariants: subtitle.isEmpty ? nil : [subtitle],
            image: createBetterRouteAlertImage(),
            primaryAction: acceptAction,
            secondaryAction: rejectAction,
            // 0: sistem süre sayacı yok (Kabul et dolmaz, otomatik kapanmaz); 15 sn'yi aşağıdaki iş yönetir.
            duration: 0
        )
        activeBetterRouteAlert = alert
        if betterRouteFirstShown?.id != offer.id {
            betterRouteFirstShown = (offer.id, Date())
        }
        mapTemplate.present(navigationAlert: alert, animated: true)
        
        // Android Auto: betterRouteTimeoutRunnable — süre dolunca otomatik kabul.
        let timeoutWorkItem = DispatchWorkItem { [weak self] in
            self?.resolveBetterRouteOffer(offer.id, accept: false)
        }
        betterRouteTimeoutWorkItem = timeoutWorkItem
        DispatchQueue.main.asyncAfter(
            deadline: .now() + Constants.Navigation.betterRouteOfferTimeoutSeconds,
            execute: timeoutWorkItem
        )
        
        print("CarPlay: Better-route alert shown - \(title) [\(subtitle)]")
    }
    
    // Android Auto: dismissBetterRouteOffer(rejectCandidate)
    private func dismissBetterRouteOffer(rejectCandidate: Bool) {
        // Gösterilmemiş teklif kabul edilmez.
        if let deferred = deferredBetterRouteOffer {
            deferredBetterRouteOffer = nil
            if rejectCandidate,
               SharedNavigationState.shared.betterRouteOffer?.id == deferred.offer.id {
                carPlayMapViewController?.viewModel.navigationService.dismissBetterRoute()
            }
        }
        guard let offerId = activeBetterRouteOfferId else { return }
        if rejectCandidate {
            resolveBetterRouteOffer(offerId, accept: false)
        } else {
            clearBetterRouteAlert(offerId)
        }
    }
    
    // Android Auto: resolveBetterRouteOffer(alertId, accept)
    private func resolveBetterRouteOffer(_ offerId: Int, accept: Bool) {
        guard activeBetterRouteOfferId == offerId else { return }
        clearBetterRouteAlert(offerId)
        
        // Already answered from the phone prompt (or cleared by stop/recalculation)
        guard SharedNavigationState.shared.betterRouteOffer?.id == offerId,
              let navigationService = carPlayMapViewController?.viewModel.navigationService else { return }
        if accept {
            navigationService.acceptBetterRoute()
        } else {
            navigationService.dismissBetterRoute()
        }
    }
    
    // Android Auto: clearBetterRouteAlert(alertId)
    private func clearBetterRouteAlert(_ offerId: Int) {
        guard activeBetterRouteOfferId == offerId else { return }
        activeBetterRouteOfferId = nil
        pendingBetterRouteOffer = nil
        betterRouteTimeoutWorkItem?.cancel()
        betterRouteTimeoutWorkItem = nil
        let alert = activeBetterRouteAlert
        activeBetterRouteAlert = nil
        guard let mapTemplate else { return }
        guard alert != nil || mapTemplate.currentNavigationAlert != nil else {
            // Banner zaten kapalı (X): didDismiss gelmeyecek, bekleyen uyarılar burada sürdürülür.
            scheduleNavigationAlertDrain()
            return
        }
        mapTemplate.dismissNavigationAlert(animated: true) { [weak self] dismissed in
            guard !dismissed else { return } // didDismiss sırayı zaten sürdürür
            self?.scheduleNavigationAlertDrain()
        }
    }
    
    // Android Auto: AlertCallback.onCancel/onDismiss -> reject.
    // CarPlay reports .userDismissed before the button handler runs; the handler answers.
    private func handleNavigationAlertDismissed(_ alert: CPNavigationAlert, context: CPNavigationAlert.DismissalContext) {
        let handledByTrafficEvents = trafficEventController.handleNavigationAlertDismissed(alert, context: context)
        if !handledByTrafficEvents {
            handleBetterRouteAlertDismissed(alert, context: context)
        }
        scheduleNavigationAlertDrain()
    }

    private func handleBetterRouteAlertDismissed(_ alert: CPNavigationAlert, context: CPNavigationAlert.DismissalContext) {
        if alert === dismissingBetterRouteAlert {
            dismissingBetterRouteAlert = nil
            presentPendingBetterRouteOfferIfNeeded()
            return
        }
        guard alert === activeBetterRouteAlert, let offerId = activeBetterRouteOfferId else { return }
        guard context == .userDismissed else {
            resolveBetterRouteOffer(offerId, accept: false)
            return
        }
        activeBetterRouteAlert = nil // banner kapandı; clearBetterRouteAlert tekrar dismiss etmesin
        betterRouteTimeoutWorkItem?.cancel()
        let graceWorkItem = DispatchWorkItem { [weak self] in
            self?.resolveBetterRouteOffer(offerId, accept: false)
        }
        betterRouteTimeoutWorkItem = graceWorkItem
        DispatchQueue.main.asyncAfter(
            deadline: .now() + Constants.Navigation.betterRouteDismissGraceSeconds,
            execute: graceWorkItem
        )
    }
    
    // Android Auto: R.drawable.subtract, as a template image so CarPlay tints it
    private func createBetterRouteAlertImage() -> UIImage? {
        guard let source = UIImage(named: "subtract") else { return nil }
        let size = CGSize(width: 24, height: 24)
        let format = UIGraphicsImageRendererFormat()
        format.opaque = false
        format.scale = carPlayWindow?.screen.scale ?? UIScreen.main.scale
        let image = UIGraphicsImageRenderer(size: size, format: format).image { _ in
            let scale = min(size.width / source.size.width, size.height / source.size.height)
            let drawSize = CGSize(width: source.size.width * scale, height: source.size.height * scale)
            source.draw(in: CGRect(
                x: (size.width - drawSize.width) / 2,
                y: (size.height - drawSize.height) / 2,
                width: drawSize.width,
                height: drawSize.height
            ))
        }
        return image.withRenderingMode(.alwaysTemplate)
    }

    // MARK: - Navigasyon uyarı sırası

    /// didDismiss içinden present() düşebildiği için sonraki runloop'ta çalışır.
    private func scheduleNavigationAlertDrain() {
        guard !isDrainScheduled else { return }
        isDrainScheduled = true
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.isDrainScheduled = false
            self.performNavigationAlertDrain()
        }
    }

    /// Sıra: bildirim sonucu > Daha İyi Rota > trafik uyarısı.
    private func performNavigationAlertDrain() {
        guard mapTemplate != nil else { return }
        if trafficEventController.presentPendingReportFeedbackIfPossible() { return }
        if trafficEventController.isHoldingAlerts { return }
        if resumeDeferredBetterRouteOfferIfNeeded() { return }
        if activeBetterRouteOfferId != nil || pendingBetterRouteOffer != nil || dismissingBetterRouteAlert != nil {
            return
        }
        trafficEventController.presentTrafficAlertIfPossible()
    }

    /// Süresi dolan bekletilmiş teklif reddedilir.
    private func resumeDeferredBetterRouteOfferIfNeeded() -> Bool {
        guard let deferred = deferredBetterRouteOffer else { return false }
        deferredBetterRouteOffer = nil

        guard SharedNavigationState.shared.betterRouteOffer?.id == deferred.offer.id,
              let viewModel = carPlayMapViewController?.viewModel,
              viewModel.isNavigating else { return false }

        let age = Date().timeIntervalSince(deferred.firstShownAt)
        guard age < Constants.Navigation.betterRouteOfferTimeoutSeconds else {
            Logger.log("CarPlay: Bekletilen daha iyi rota teklifi süresi dolduğu için reddedildi.", level: .info)
            viewModel.navigationService.dismissBetterRoute()
            return false
        }
        showBetterRouteOffer(deferred.offer)
        return activeBetterRouteOfferId == deferred.offer.id
    }
}

// MARK: - CarPlayTrafficEventHost

extension CarPlaySceneDelegate: CarPlayTrafficEventHost {
    var trafficEventInterfaceController: CPInterfaceController? { interfaceController }
    var trafficEventMapTemplate: CPMapTemplate? { mapTemplate }
    var trafficEventMapViewModel: CarPlayMapViewModel? { carPlayMapViewController?.viewModel }
    var trafficEventScreenScale: CGFloat { carPlayWindow?.screen.scale ?? UIScreen.main.scale }

    func deferBetterRouteOfferForIncidentFlow() {
        guard let offerId = activeBetterRouteOfferId else { return }
        let offer = SharedNavigationState.shared.betterRouteOffer
        clearBetterRouteAlert(offerId)
        guard let offer, offer.id == offerId else { return }
        let firstShownAt = betterRouteFirstShown.flatMap { $0.id == offerId ? $0.at : nil } ?? Date()
        deferredBetterRouteOffer = (offer, firstShownAt)
    }

    func drainNavigationAlerts() {
        scheduleNavigationAlertDrain()
    }
}
