//
//  MapInteractionManager.swift
//  Yolbil Navigasyon
//
//  Manages map pan mode state, inactivity timer, and camera control
//

import Foundation
import SwiftUI
import YolbilMobileSDK
import CoreLocation

/// Direction for panning the map camera
enum PanDirection {
    case up
    case down
    case left
    case right
}

/// Manages map pan mode state and auto-recenter timer
class MapInteractionManager: ObservableObject {
    // MARK: - Published Properties
    @Published var isPanning: Bool = false
    @Published var isUserFollowing: Bool = true
    
    // MARK: - Private Properties
    private var inactivityWorkItem: DispatchWorkItem?
    private let inactivityTimeout: TimeInterval = 10.0 // 10 seconds
    private weak var mapView: YolbilMapViewProtocol?
    private weak var locationManager: LocationManager?
    
    // Callback for when following state changes (to sync with ViewModel)
    var onFollowingStateChanged: ((Bool) -> Void)?
    var onRecenterRequested: (() -> Void)?

    var isRoutePreviewActive: Bool = false
    /// Mesafe/alan ölçümü sırasında kamera kullanıcının konumuna geri çekilmemeli.
    var isMeasurementActive: Bool = false
    
    // MARK: - Initialization
    init(mapView: YolbilMapViewProtocol? = nil, locationManager: LocationManager? = nil) {
        self.mapView = mapView
        self.locationManager = locationManager
    }
    
    // MARK: - Public Methods

    private func performOnMain(_ work: @escaping () -> Void) {
        if Thread.isMainThread {
            work()
        } else {
            DispatchQueue.main.async(execute: work)
        }
    }
    
    /// Sets the map view reference (call after map is created)
    func setMapView(_ mapView: YolbilMapViewProtocol) {
        self.mapView = mapView
    }
    
    /// Sets the location manager reference
    func setLocationManager(_ locationManager: LocationManager) {
        self.locationManager = locationManager
    }

    /// Ekran kapanırken harita referansını ve bekleyen zamanlayıcıyı bırakır.
    /// Aksi halde CarPlay ayrıldıktan sonra tetiklenen inaktivite zamanlayıcısı
    /// artık var olmayan haritayı yeniden merkezlemeye çalışıyor.
    func detachMapView() {
        performOnMain { [weak self] in
            guard let self else { return }
            self.inactivityWorkItem?.cancel()
            self.inactivityWorkItem = nil
            self.isPanning = false
            self.mapView = nil
        }
    }
    
    /// Enters pan mode (called when user starts panning or taps pan button)
    func enterPanMode() {
        performOnMain { [weak self] in
            guard let self else { return }
            guard !self.isPanning else {
                self.resetInactivityTimer()
                return
            }

            self.isPanning = true
            self.isUserFollowing = false
            self.onFollowingStateChanged?(false)
            self.startInactivityTimer()
        }
    }
    
    /// Exits pan mode (called manually or by timer)
    func exitPanMode() {
        performOnMain { [weak self] in
            guard let self, self.isPanning else { return }
            self.isPanning = false
            self.cancelInactivityTimer()
        }
    }
    
    /// Resets the inactivity timer (call on any user interaction)
    func resetInactivityTimer() {
        performOnMain { [weak self] in
            guard let self else { return }
            self.cancelInactivityTimer()
            self.startInactivityTimer()
        }
    }

    func setUserFollowing(_ isFollowing: Bool) {
        performOnMain { [weak self] in
            self?.isUserFollowing = isFollowing
        }
    }
    
    /// Moves the camera in the specified direction
    func moveCamera(direction: PanDirection) {
        guard let mapView = mapView else { return }
        
        // Reset timer on interaction
        resetInactivityTimer()
        
        // Get current camera state by converting screen center to map position
        let currentZoom = mapView.getZoom()
        let screenBounds = mapView.bounds
        let centerX = Float(screenBounds.midX * CGFloat(UIScreen.main.scale))
        let centerY = Float(screenBounds.midY * CGFloat(UIScreen.main.scale))
        let screenCenter = YBScreenPos(x: centerX, y: centerY)
        
        guard let currentMapPos = mapView.screen(toMap: screenCenter),
              let projection = mapView.getOptions()?.getBaseProjection(),
              let currentWgs = projection.toWgs84(currentMapPos) else {
            return
        }
        
        // Calculate pan distance based on zoom level (higher zoom = smaller pan)
        // At zoom level 10, pan ~0.01 degrees (~1km)
        let panDistance = 0.01 / pow(2.0, Double(currentZoom - 10))
        
        var newLatitude = Double(currentWgs.getY())
        var newLongitude = Double(currentWgs.getX())
        
        switch direction {
        case .up:
            newLatitude += panDistance
        case .down:
            newLatitude -= panDistance
        case .left:
            newLongitude -= panDistance
        case .right:
            newLongitude += panDistance
        }
        
        // Clamp coordinates to valid range
        newLatitude = max(-85.0, min(85.0, newLatitude))
        newLongitude = max(-180.0, min(180.0, newLongitude))
        
        // Convert back to map position
        let newWgs = YBMapPos(x: newLongitude, y: newLatitude)
        guard let newMapPos = projection.fromWgs84(newWgs) else { return }
        
        // Animate camera movement
        mapView.setFocus(newMapPos, durationSeconds: 0.2)
    }
    
    /// Recenters the map on the user's current location
    func recenterCamera() {
        performOnMain { [weak self] in
            self?.onRecenterRequested?()
        }
    }

    /// Auto-recenter called by inactivity timer
    private func autoRecenterMap() {
        guard !isRoutePreviewActive, !isMeasurementActive else { return }
        recenterCamera()
    }
    
    // MARK: - Timer Management

    private func startInactivityTimer() {
        cancelInactivityTimer()

        let workItem = DispatchWorkItem { [weak self] in
            self?.autoRecenterMap()
        }
        inactivityWorkItem = workItem
        DispatchQueue.main.asyncAfter(deadline: .now() + inactivityTimeout, execute: workItem)
    }

    private func cancelInactivityTimer() {
        inactivityWorkItem?.cancel()
        inactivityWorkItem = nil
    }

    // MARK: - Cleanup

    deinit {
        cancelInactivityTimer()
    }
}
