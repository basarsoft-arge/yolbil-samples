//
//  CarPlayMapViewController.swift
//  Yolbil Navigasyon
//
//  View Controller for CarPlay map display (MVVM - View Layer)
//

import UIKit
import CarPlay
import YolbilMobileSDK
import CoreLocation
import MapKit

/// View Controller for CarPlay map - handles UI only, delegates business logic to ViewModel
class CarPlayMapViewController: UIViewController {
    
    // MARK: - Properties

    let viewModel = CarPlayMapViewModel()
    var panInterfaceVisibilityChanged: ((Bool) -> Void)?
    var panInteractionHandler: (() -> Void)? // Handler for pan interactions (to reset timer)
    var navigationAlertDismissed: ((CPNavigationAlert, CPNavigationAlert.DismissalContext) -> Void)? // Daha İyi Rota banner'ı
    weak var mapTemplate: CPMapTemplate?

    var carPlayScreen: UIScreen?
    var mapVisibilityChanged: (() -> Void)?
    private(set) var isMapViewVisible = false

    // Pan speed tuning
    private let basePanDistance: Double = 0.002 // ~200 meters
    private let panPixelStep: CGFloat = 120

    fileprivate var isPanGestureActive = false

    // Speed display view
    private lazy var speedDisplayView: CarPlaySpeedDisplayView = {
        let view = CarPlaySpeedDisplayView()
        view.translatesAutoresizingMaskIntoConstraints = false
        view.isHidden = true // Initially hidden
        return view
    }()
    
    // MARK: - Lifecycle
    
    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        viewModel.mapService.isCarDarkMode = traitCollection.userInterfaceStyle == .dark
        setupMapView()
        setupNotificationObserver()
        bindViewModel()
        setupThemeObserver()
    }
    
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        isMapViewVisible = true
        mapVisibilityChanged?()
        setupSpeedDisplayView()
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        isMapViewVisible = false
        mapVisibilityChanged?()
    }

    override func viewSafeAreaInsetsDidChange() {
        super.viewSafeAreaInsetsDidChange()
        viewModel.updateFollowViewportSafeArea(view.safeAreaInsets)
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        viewModel.updateFollowViewportSafeArea(view.safeAreaInsets)
        viewModel.refreshMapDPI(screenScale: carPlayScreen?.scale ?? view.window?.screen.scale)
    }
    
    override func traitCollectionDidChange(_ previousTraitCollection: UITraitCollection?) {
        super.traitCollectionDidChange(previousTraitCollection)
        
        // Check if theme changed (iOS 13+)
        if #available(iOS 13.0, *) {
            if traitCollection.hasDifferentColorAppearance(comparedTo: previousTraitCollection) {
                viewModel.applyThemeIfNeeded(isCarDark: traitCollection.userInterfaceStyle == .dark)
            }
        }
    }
    
    deinit {
        NotificationCenter.default.removeObserver(self)
    }
    
    // MARK: - Setup
    
    private func setupMapView() {
        do {
            let mapView = try viewModel.setupMapView(screen: carPlayScreen ?? view.window?.screen)
            
            view.addSubview(mapView)
            mapView.translatesAutoresizingMaskIntoConstraints = false
            
            NSLayoutConstraint.activate([
                mapView.topAnchor.constraint(equalTo: view.topAnchor),
                mapView.leadingAnchor.constraint(equalTo: view.leadingAnchor),
                mapView.trailingAnchor.constraint(equalTo: view.trailingAnchor),
                mapView.bottomAnchor.constraint(equalTo: view.bottomAnchor)
            ])
            
            // Set map template reference in view model
            viewModel.mapTemplate = mapTemplate
        } catch {
            print("CarPlayMapViewController: Map view setup failed: \(error.localizedDescription)")
        }
    }
    
    private func bindViewModel() {
        // Observe navigation state changes and notify SceneDelegate
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleViewModelNavigationStateChanged),
            name: NSNotification.Name("CarPlayNavigationStateChanged"),
            object: nil
        )
    }
    
    private func setupThemeObserver() {
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleThemeChanged),
            name: NSNotification.Name("CarPlayThemeChanged"),
            object: nil
        )
    }
    
    @objc private func handleThemeChanged() {}

    @objc private func handleViewModelNavigationStateChanged() {
        speedDisplayView.isNavigationActive = viewModel.isNavigating
    }

    
    private func setupSpeedDisplayView() {
        guard speedDisplayView.superview == nil,
              let carPlayWindow = view.window as? CPWindow else { return }
        view.addSubview(speedDisplayView)
        let guide = carPlayWindow.mapButtonSafeAreaLayoutGuide
        NSLayoutConstraint.activate([
            speedDisplayView.topAnchor.constraint(equalTo: guide.topAnchor),
            speedDisplayView.trailingAnchor.constraint(equalTo: guide.trailingAnchor, constant: -1)
        ])
        speedDisplayView.isNavigationActive = viewModel.isNavigating
    }

    private func setupNotificationObserver() {
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleNavigateToLocation(_:)),
            name: NSNotification.Name("CarPlayNavigateToLocation"),
            object: nil
        )
        
        // Listen for route drawing requests (from trip preview flow)
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleDrawRoutePreview(_:)),
            name: NSNotification.Name("CarPlayDrawRoutePreview"),
            object: nil
        )
    }
    
    @objc private func handleDrawRoutePreview(_ notification: Notification) {
        guard let userInfo = notification.userInfo,
              let coordinate = userInfo["coordinate"] as? CLLocationCoordinate2D else {
            return
        }
        
        viewModel.selectAddressAndDrawRoute(coordinate)
    }
    
    @objc private func handleNavigateToLocation(_ notification: Notification) {
        guard let userInfo = notification.userInfo,
              let coordinate = userInfo["coordinate"] as? CLLocationCoordinate2D else {
            return
        }
        
        let source = userInfo["source"] as? String
        
        // Telefondan gelen istekleri CarPlaySceneDelegate tek başına yürütüyor.
        // Burada da ele alırsak aynı navigasyon iki kez başlatılır.
        if source == "phone" {
            return
        }
        
        // Handle CarPlay-originated navigation requests (source: "carplay" or unknown)
        if let shouldNavigate = userInfo["startNavigation"] as? Bool, shouldNavigate {
            // `startNavigation(to:)` aktif oturumu kendisi durdurur ve yenisini
            // durdurma tamamlanma geri çağrısında başlatır. Burada ayrıca
            // `stopNavigation` çağırıp sabit 0.8 sn beklemek iki durdurma
            // isteğini yarıştırıyor, arada CarPlay oturumu yeniden kurulurken
            // harita boş kalabiliyordu. Sıralamayı tek sahibe bırak.
            viewModel.selectAddressAndDrawRoute(coordinate)
            viewModel.startNavigation(to: coordinate)
        } else {
            // Just draw route preview without starting navigation
            viewModel.selectAddressAndDrawRoute(coordinate)
        }
    }
    
    // MARK: - Map Controls (Delegate to ViewModel)
    
    func zoomIn() {
        viewModel.zoomIn()
    }
    
    func zoomOut() {
        viewModel.zoomOut()
    }
    
    func centerToCurrentLocation() {
        viewModel.centerToCurrentLocation()
    }
    
    func panUp() {
        // Pan map up (north)
        animate(scrollX: 0, scrollY: -80)
    }
    
    func stopNavigation() {
        viewModel.stopNavigation()
    }
    
    // MARK: - Map Scroll/Pan Operations
    
    /// Google Maps SDK'daki GMSCameraUpdate.scrollBy karşılığı
    private func scrollBy(x: CGFloat, y: CGFloat) -> (delta: YBMapVec?, isValid: Bool) {
        guard let mapView = viewModel.mapView else { return (nil, false) }
        
        let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
        var anchor = CGPoint(x: mapView.bounds.midX * scale, y: mapView.bounds.midY * scale)
        if let focus = mapView.getFocusPos(),
           let focusScreen = mapView.map(toScreen: focus),
           focusScreen.getX().isFinite, focusScreen.getY().isFinite {
            anchor = CGPoint(x: CGFloat(focusScreen.getX()), y: CGFloat(focusScreen.getY()))
        }
        let s0 = YBScreenPos(x: Float(anchor.x), y: Float(anchor.y))
        let s1 = YBScreenPos(x: Float(anchor.x + x), y: Float(anchor.y + y))
        
        if let p0 = mapView.screen(toMap: s0),
           let p1 = mapView.screen(toMap: s1),
           let delta = p0.subPos(p1) {
            return (delta, true)
        }
        return (nil, false)
    }
    
    /// Google Maps SDK'daki mapView.animate(with: scroll) karşılığı
    func animate(scrollX: CGFloat, scrollY: CGFloat) {
        // Serialize pan operations to prevent concurrent GPU access
        viewModel.mapOperationQueue.async { [weak self] in
            guard let self = self else { return }
            
            let scroll = self.scrollBy(x: scrollX, y: scrollY)
            if scroll.isValid, let delta = scroll.delta {
                DispatchQueue.main.async {
                    guard let mapView = self.viewModel.mapView,
                          let target = mapView.getFocusPos()?.add(delta) else { return }
                    mapView.setFocus(target, durationSeconds: 0.35)
                }
            }
        }
    }
    
    /// Android Auto/CarPlay uyumluluğu için pixel bazlı pan (animasyonsuz)
    func panByPixels(dx: CGFloat, dy: CGFloat) {
        // Serialize pan operations to prevent concurrent GPU access
        viewModel.mapOperationQueue.async { [weak self] in
            guard let self = self else { return }
            
            let scroll = self.scrollBy(x: dx, y: dy)
            if scroll.isValid, let delta = scroll.delta {
                DispatchQueue.main.async {
                    self.viewModel.mapView?.pan(delta, durationSeconds: 0)
                }
            }
        }
    }
    
    // MARK: - CarPlay Pan Helper
    
    private func scrollAmount(for panDirection: CPMapTemplate.PanDirection) -> CGPoint {
        let scrollDistance = 160.0
        var scrollAmount = CGPoint(x: 0, y: 0)
        
        switch panDirection {
        case .left:
            // CPMapTemplate reports pan direction relative to on-screen arrow;
            // our pan delta is p0 - p1, so we need to flip horizontal signs
            // to ensure left/right buttons move in the expected direction.
            scrollAmount.x += scrollDistance
        case .right:
            scrollAmount.x -= scrollDistance
        case .up:
            scrollAmount.y += scrollDistance
        case .down:
            scrollAmount.y -= scrollDistance
        default:
            break
        }
        
        if scrollAmount.x != 0 && scrollAmount.y != 0 {
            scrollAmount = CGPoint(x: scrollAmount.x * sqrt(1.0/2.0), y: scrollAmount.y * sqrt(1.0/2.0))
        }
        
        return scrollAmount
    }
}

// MARK: - CPMapTemplateDelegate

extension CarPlayMapViewController: CPMapTemplateDelegate {

    /// Manevra ve şerit verilerinin araç ekranına iletilmesini açar (iOS 17.4+).
    @available(iOS 17.4, *)
    func mapTemplateShouldProvideNavigationMetadata(_ mapTemplate: CPMapTemplate) -> Bool {
        true
    }

    func mapTemplate(_ mapTemplate: CPMapTemplate, panBeganWith direction: CPMapTemplate.PanDirection) {
        // Stop following user when user starts panning
        stopFollowingUserForPan()
        
        // Reset auto-dismiss timer on pan interaction
        panInteractionHandler?()
    }
    
    func mapTemplate(_ mapTemplate: CPMapTemplate, panWith direction: CPMapTemplate.PanDirection) {
        stopFollowingUserForPan()
        let scrollAmount = scrollAmount(for: direction)
        animate(scrollX: scrollAmount.x, scrollY: scrollAmount.y)
        // Reset auto-dismiss timer on pan interaction
        panInteractionHandler?()
    }
    
    func mapTemplate(_ mapTemplate: CPMapTemplate, panEndedWith direction: CPMapTemplate.PanDirection) {
        // Reset auto-dismiss timer on pan interaction
        panInteractionHandler?()
    }
    
    private func stopFollowingUserForPan() {
        guard let mapView = viewModel.mapView, mapView.isFollowBlueDot() else { return }
        let focusOffset = mapView.getOptions()?.getFocusPointOffset()
        viewModel.stopFollowingUser()
        if let focusOffset {
            mapView.getOptions()?.setFocusPointOffset(focusOffset)
        }
    }
    
    // CarPlay dokunma olaylarını uygulamanın penceresine iletmez; parmak
    // sürüklemesini bu üç callback ile bildirir.
    //
    // DİKKAT: Apple parametreye "translation" dese de gönderilen değer jestin
    // başından beri kümülatif DEĞİL, bir önceki callback'ten bu yana ARTIMLI
    // deltadır. CPSMapTemplateViewController her olayda referans noktasını
    // (lastPanGesturePoint) sıfırlayıp aradaki farkı yolluyor.
    func mapTemplateDidBeginPanGesture(_ mapTemplate: CPMapTemplate) {
        stopFollowingUserForPan()
        isPanGestureActive = true
        panInteractionHandler?()
    }
    
    func mapTemplate(_ mapTemplate: CPMapTemplate, didUpdatePanGestureWithTranslation delta: CGPoint, velocity: CGPoint) {
        // Bazı ünitelerde "begin" hiç gelmiyor (Apple: "May not be called when
        // connected to some CarPlay systems"), o yüzden gerekirse kendimiz açıyoruz.
        if !isPanGestureActive {
            mapTemplateDidBeginPanGesture(mapTemplate)
        }
        if let mapView = viewModel.mapView {
            let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
            panByPixels(dx: delta.x * scale, dy: delta.y * scale)
        }
        panInteractionHandler?()
    }
    
    func mapTemplate(_ mapTemplate: CPMapTemplate, didEndPanGestureWithVelocity velocity: CGPoint) {
        guard isPanGestureActive else { return }
        isPanGestureActive = false
        panInteractionHandler?()
    }
    
    func mapTemplateDidShowPanningInterface(_ mapTemplate: CPMapTemplate) {
        let begin = #selector(CPMapTemplateDelegate.mapTemplateDidBeginPanGesture(_:))
        let update = #selector(CPMapTemplateDelegate.mapTemplate(_:didUpdatePanGestureWithTranslation:velocity:))
        let end = #selector(CPMapTemplateDelegate.mapTemplate(_:didEndPanGestureWithVelocity:))
        panInterfaceVisibilityChanged?(true)
    }
    
    func mapTemplateWillDismissPanningInterface(_ mapTemplate: CPMapTemplate) {}
    
    func mapTemplateDidDismissPanningInterface(_ mapTemplate: CPMapTemplate) {
        panInterfaceVisibilityChanged?(false)
    }
    
    /// Tabela açıkken dönüşü ve ikinci sıradaki şerit rehberini yalnızca simgeyle göster.
    func mapTemplate(_ mapTemplate: CPMapTemplate,
                     displayStyleFor maneuver: CPManeuver) -> CPManeuverDisplayStyle {
        let tag = maneuver.userInfo as? String
        if tag == CarPlayEnforcementRenderer.maneuverUserInfo { return .leadingSymbol }
        let isLaneManeuver = tag == CarPlayMapViewModel.laneManeuverUserInfo
        return isLaneManeuver || maneuver.junctionImage != nil ? .symbolOnly : .leadingSymbol
    }
    
    // MARK: - Navigation Alert Delegate (Daha İyi Rota)
    
    func mapTemplate(
        _ mapTemplate: CPMapTemplate,
        didDismiss navigationAlert: CPNavigationAlert,
        dismissalContext: CPNavigationAlert.DismissalContext
    ) {
        navigationAlertDismissed?(navigationAlert, dismissalContext)
    }
    
    // MARK: - Trip Preview Delegate
    
    /// CPRouteChoice is NSCopying, so the index comes from userInfo; identity is a fallback
    private func routeIndex(for routeChoice: CPRouteChoice, in trip: CPTrip) -> Int? {
        if let data = routeChoice.userInfo as? TripPreviewData {
            return data.routeIndex
        }
        return trip.routeChoices.firstIndex(where: { $0 === routeChoice })
    }

    func mapTemplate(_ mapTemplate: CPMapTemplate, selectedPreviewFor trip: CPTrip, using routeChoice: CPRouteChoice) {
        guard let index = routeIndex(for: routeChoice, in: trip) else { return }
        viewModel.selectRouteOption(at: index)
        // Trip estimates are shared by every row; retarget them at the browsed route
        guard index < viewModel.routeResults.count else { return }
        let route = viewModel.routeResults[index]
        mapTemplate.updateEstimates(
            CPTravelEstimates(
                distanceRemaining: viewModel.formatDistanceForCarPlay(meters: route.distance),
                timeRemaining: route.duration
            ),
            for: trip
        )
    }

    func mapTemplate(_ mapTemplate: CPMapTemplate, startedTrip trip: CPTrip, using routeChoice: CPRouteChoice) {
        if let index = routeIndex(for: routeChoice, in: trip) {
            viewModel.selectRouteOption(at: index)
        }
        let data = (routeChoice.userInfo as? TripPreviewData) ?? (trip.userInfo as? TripPreviewData)
        guard let data else { return }
        mapTemplate.hideTripPreviews()
        viewModel.startNavigation(to: data.destination.coordinate)
    }

    func mapTemplateDidCancelNavigation(_ mapTemplate: CPMapTemplate) {
        mapTemplate.hideTripPreviews()
        viewModel.clearRouteLayer()
        viewModel.clearDestinationMarker()
    }
}
