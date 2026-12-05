//
//  LocationManager.swift
//  Yolbil Navigasyon
//
//  Location tracking and management for navigation
//

import Foundation
import CoreLocation
import Combine
import YolbilMobileSDK
import INVSensorManager

/// Manages user location tracking and updates
class LocationManager: NSObject, ObservableObject {
    // MARK: - Published Properties
    @Published var currentLocation: CLLocation?
    @Published var heading: CLHeading?
    @Published var authorizationStatus: CLAuthorizationStatus
    @Published var isTracking: Bool = false
    @Published private(set) var simulationMode: Bool = false
    
    // MARK: - Private Properties
    private let locationManager: CLLocationManager
    private var coreLocationActive: Bool = true
    private var sdkGPSActive: Bool = true
    private var carPlaySDKGPSActive: Bool = false
    private var usesMockGPSSource: Bool = false

    /// Teşhis: SDK konum kaynağının çalışıp çalışmadığını tek satırda özetler.
    var diagnosticsSummary: String {
        "takip=\(isTracking) coreLocation=\(coreLocationActive) sdkKaynak=\(sdkGPSActive) mock=\(usesMockGPSSource)"
    }
    private var wantsTracking: Bool = false
    private var hasRequestedTemporaryFullAccuracy = false
    private var locationUpdateHandlers: [String: (CLLocation) -> Void] = [:]
    private var headingUpdateHandlers: [String: (CLHeading) -> Void] = [:]
    private var realGPSLocationSource: GPSLocationSource?
    private var realCarPlayGPSLocationSource: GPSLocationSource?
    var gpsLocationSource: GPSLocationSource? {
        // Navigation bundle, BlueDot ve developer mock aynı source'u kullanır.
        // Source nesnesini runtime'da değiştirmek aktif navigation'ın eski
        // source'u dinlemeye devam etmesine ve recalculate'ın tetiklenmemesine
        // neden olur.
        realGPSLocationSource
    }
    /// CarPlay owns a separate SDK location pipeline, matching Android Auto.
    /// Sharing the phone source made CarPlay's compass/focus configuration mutate
    /// the phone BlueDot while both renderers were active.
    var carPlayGPSLocationSource: GPSLocationSource? {
        realCarPlayGPSLocationSource
    }
    
    // MARK: - Singleton
    static let shared = LocationManager()
    
    // MARK: - Initialization
    override private init() {
        locationManager = CLLocationManager()
        authorizationStatus = locationManager.authorizationStatus
        super.init()
        
        locationManager.delegate = self
        locationManager.desiredAccuracy = kCLLocationAccuracyBestForNavigation
        locationManager.distanceFilter = 5
        locationManager.headingFilter = 5
        locationManager.allowsBackgroundLocationUpdates = true
        locationManager.pausesLocationUpdatesAutomatically = false
        locationManager.showsBackgroundLocationIndicator = true
        
        // Initialize GPSLocationSource for blue dot
        setupGPSLocationSource()
    }
    
    private func setupGPSLocationSource() {
        guard let phoneLocationSource = GPSLocationSource(),
              let carPlayLocationSource = GPSLocationSource() else {
            print("Failed to initialize SDK GPS location sources")
            return
        }
        realGPSLocationSource = phoneLocationSource
        realCarPlayGPSLocationSource = carPlayLocationSource
        // Vehicle direction comes from movement/snap, never from the phone compass.
        carPlayLocationSource.setPedestrianCompassHeadingEnabled(false)
    }
    
    // MARK: - Public Methods
    
    /// Request location authorization
    func requestAuthorization() {
        switch authorizationStatus {
        case .notDetermined:
            locationManager.requestWhenInUseAuthorization()
            locationManager.requestAlwaysAuthorization()
        case .restricted, .denied:
            print("Location access denied or restricted")
        case .authorizedWhenInUse, .authorizedAlways:
            print("Location access already authorized")
        @unknown default:
            break
        }
    }
    
    /// Start tracking user location
    func startTracking() {
        wantsTracking = true
        Logger.log("startTracking çağrıldı. wantsTracking: \(wantsTracking), isTracking: \(isTracking), authorizationStatus: \(authorizationStatus.rawValue)", level: .info)

        guard authorizationStatus == .authorizedWhenInUse || authorizationStatus == .authorizedAlways else {
            requestAuthorization()
            return
        }

        requestPreciseLocationIfNeeded()
        
        isTracking = true
        if coreLocationActive {
            locationManager.startUpdatingLocation()
            locationManager.startUpdatingHeading()
        }
        
        if sdkGPSActive && !usesMockGPSSource {
            realGPSLocationSource?.startLocationUpdates()
            if carPlaySDKGPSActive {
                realCarPlayGPSLocationSource?.startLocationUpdates()
            }
        }
    }

    private func requestPreciseLocationIfNeeded() {
        guard locationManager.accuracyAuthorization == .reducedAccuracy,
              !hasRequestedTemporaryFullAccuracy else {
            return
        }

        hasRequestedTemporaryFullAccuracy = true
        locationManager.requestTemporaryFullAccuracyAuthorization(
            withPurposeKey: "NavigationPreciseLocation"
        ) { [weak self] error in
            if let error {
                Logger.log("Precise location request failed: \(error.localizedDescription)", level: .error)
                return
            }
            guard let self else { return }
            Logger.log(
                "Precise location authorization updated: \(self.locationManager.accuracyAuthorization.rawValue)",
                level: .info
            )
        }
    }
    
    /// Stop tracking user location
    func stopTracking() {
        wantsTracking = false
        isTracking = false
        Logger.log("stopTracking çağrıldı. isTracking: \(isTracking)", level: .info)
        locationManager.stopUpdatingLocation()
        locationManager.stopUpdatingHeading()
        
        realGPSLocationSource?.stopLocationUpdates()
        realCarPlayGPSLocationSource?.stopLocationUpdates()
    }

    /// Enable/disable CoreLocation updates without losing tracking state (used for mock GPS)
    func setCoreLocationActive(_ active: Bool) {
        coreLocationActive = active
        if isTracking {
            if active {
                locationManager.startUpdatingLocation()
                locationManager.startUpdatingHeading()
            } else {
                locationManager.stopUpdatingLocation()
                locationManager.stopUpdatingHeading()
            }
        }
    }

    /// Enable/disable SDK GPS source updates (used for mock GPS)
    func setSDKGPSActive(_ active: Bool) {
        sdkGPSActive = active
        if isTracking {
            if active {
                if !usesMockGPSSource {
                    realGPSLocationSource?.startLocationUpdates()
                    if carPlaySDKGPSActive {
                        realCarPlayGPSLocationSource?.startLocationUpdates()
                    }
                }
            } else {
                realGPSLocationSource?.stopLocationUpdates()
                realCarPlayGPSLocationSource?.stopLocationUpdates()
            }
        }
    }

    /// Starts/stops only the CarPlay SDK source. The phone source remains
    /// untouched across CarPlay connect/disconnect transitions.
    func setCarPlaySDKGPSActive(_ active: Bool) {
        carPlaySDKGPSActive = active
        guard isTracking else { return }

        if active && sdkGPSActive && !usesMockGPSSource {
            realCarPlayGPSLocationSource?.startLocationUpdates()
        } else {
            realCarPlayGPSLocationSource?.stopLocationUpdates()
        }
    }

    /// Inject a mock CLLocation to consumers (used in developer mode)
    func injectLocation(_ location: CLLocation) {
        currentLocation = location
        locationUpdateHandlers.values.forEach { $0(location) }
    }

    /// Updates the stored location without broadcasting handler callbacks.
    func setCurrentLocationSilently(_ location: CLLocation) {
        currentLocation = location
    }

    func setSimulationMode(_ enabled: Bool) {
        simulationMode = enabled
    }

    func setUsesMockGPSSource(_ enabled: Bool) {
        usesMockGPSSource = enabled

        if isTracking {
            if enabled {
                realGPSLocationSource?.stopLocationUpdates()
                realCarPlayGPSLocationSource?.stopLocationUpdates()
            } else if sdkGPSActive {
                realGPSLocationSource?.startLocationUpdates()
                if carPlaySDKGPSActive {
                    realCarPlayGPSLocationSource?.startLocationUpdates()
                }
            }
        }
    }

    /// Forwards a map position to the SDK GPS source for simulation or developer mock use.
    func sendMockLocation(_ mapPos: YBMapPos) {
        realGPSLocationSource?.sendMockLocation(mapPos)
        realCarPlayGPSLocationSource?.sendMockLocation(mapPos)
    }

    /// Forwards a map position with explicit heading so the snap proxy carries direction from the start.
    func sendMockLocation(_ mapPos: YBMapPos, heading: CLLocationDirection, accuracy: CLLocationDirectionAccuracy) {
        realGPSLocationSource?.sendMockLocation(mapPos, heading: heading, accuracy: accuracy)
        realCarPlayGPSLocationSource?.sendMockLocation(mapPos, heading: heading, accuracy: accuracy)
    }

    /// Set location update handler with a unique key to support multiple observers
    func setLocationUpdateHandler(key: String = "default", handler: @escaping (CLLocation) -> Void) {
        print("LocationManager: Registering location handler for key: \(key)")
        self.locationUpdateHandlers[key] = handler
    }
    
    /// Set heading update handler with a unique key
    func setHeadingUpdateHandler(key: String = "default", handler: @escaping (CLHeading) -> Void) {
        print("LocationManager: Registering heading handler for key: \(key)")
        self.headingUpdateHandlers[key] = handler
    }
    
    /// Remove handlers for a specific key
    func removeHandlers(for key: String) {
        print("LocationManager: Removing handlers for key: \(key)")
        locationUpdateHandlers.removeValue(forKey: key)
        headingUpdateHandlers.removeValue(forKey: key)
    }
    
    /// Get current coordinate
    var currentCoordinate: CLLocationCoordinate2D? {
        return currentLocation?.coordinate
    }

    /// Best available location for initial camera focus before live callbacks arrive.
    var bestAvailableLocation: CLLocation? {
        if let currentLocation = currentLocation {
            return currentLocation
        }

        guard let cachedLocation = locationManager.location else {
            return nil
        }

        let age = abs(cachedLocation.timestamp.timeIntervalSinceNow)
        let accuracy = cachedLocation.horizontalAccuracy
       
        guard age <= 86400 * 30,
              accuracy > 0,
              accuracy <= 2000 else {
            return nil
        }

        return cachedLocation
    }
    
    /// Get current speed in m/s
    var currentSpeed: CLLocationSpeed? {
        return currentLocation?.speed
    }
    
    /// Get current course (bearing)
    var currentCourse: CLLocationDirection? {
        return currentLocation?.course
    }
}

// MARK: - CLLocationManagerDelegate
extension LocationManager: CLLocationManagerDelegate {
    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        authorizationStatus = manager.authorizationStatus
        Logger.log("locationManagerDidChangeAuthorization tetiklendi. Yetki durumu: \(manager.authorizationStatus.rawValue)", level: .info)
        
        switch authorizationStatus {
        case .authorizedWhenInUse, .authorizedAlways:
            requestPreciseLocationIfNeeded()
            if wantsTracking {
                startTracking()
            }
        case .denied, .restricted:
            stopTracking()
        default:
            break
        }
    }
    
    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        if simulationMode { return }
        guard let location = locations.last else { return }
        
        // Log at debug level to keep main log cleaner but visible if debugging accuracy issues
        Logger.log("didUpdateLocations: Lat: \(location.coordinate.latitude), Lon: \(location.coordinate.longitude), H-Accuracy: \(location.horizontalAccuracy)m, Hız: \(location.speed)m/s", level: .debug)
        
        currentLocation = location
        locationUpdateHandlers.values.forEach { $0(location) }
    }
    
    func locationManager(_ manager: CLLocationManager, didUpdateHeading newHeading: CLHeading) {
        heading = newHeading
        headingUpdateHandlers.values.forEach { $0(newHeading) }
    }
    
    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        if let clError = error as? CLError, clError.code == .locationUnknown {
            // CLError.locationUnknown (0) is temporary and can be safely ignored. Core Location will keep trying.
            Logger.log("LocationManager temporary error: \(error.localizedDescription) (locationUnknown, retrying...)", level: .debug)
            return
        }
        Logger.log("LocationManager error: \(error.localizedDescription)", level: .error)
    }
}
