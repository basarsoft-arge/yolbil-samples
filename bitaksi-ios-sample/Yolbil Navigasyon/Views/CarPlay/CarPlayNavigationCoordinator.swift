//
//  CarPlayNavigationCoordinator.swift
//  Yolbil Navigasyon
//
//  Shared helper for starting navigation flows from CarPlay templates
//

import CarPlay
import Foundation
import CoreLocation

/// Data for trip preview
struct TripPreviewData {
    let destination: SearchResult
    let distance: Double
    let duration: Double
    /// Alternative this entry represents (Android Auto: selectRouteByIndexAA index)
    var routeIndex: Int = 0
}

/// Coordinates the "start navigation" flow for CarPlay templates by:
/// 1. Calculating and drawing the route on the map
/// 2. Showing a trip preview panel
/// 3. Starting navigation when user confirms
enum CarPlayNavigationCoordinator {
    
    private static let routingService = RoutingService()
    
    /// Shows a route preview on the map, then shows trip preview panel
    static func startNavigation(
        to destination: SearchResult,
        interfaceController: CPInterfaceController,
        completion: (() -> Void)? = nil
    ) {
        // Show loading alert while calculating route
        let loadingAlert = CPAlertTemplate(
            titleVariants: [String(localized: "Rota hesaplanıyor...", bundle: LanguageChangeHelper.bundle)],
            actions: []
        )
        
        interfaceController.presentTemplate(loadingAlert, animated: true) { success, error in
            guard success else {
                if let error = error {
                    print("CarPlay: Failed to show loading alert: \(error.localizedDescription)")
                }
                completion?()
                return
            }
            
            // Get current location for route calculation
            guard let currentLocation = LocationManager.shared.currentLocation?.coordinate else {
                showErrorAlert(
                    message: String(localized: "Konum alınamadı", bundle: LanguageChangeHelper.bundle),
                    interfaceController: interfaceController,
                    completion: completion
                )
                return
            }
            
            // Calculate route to get distance, duration, and ETA
            // Ön kontrol, haritada çizilecek rotayla aynı araç profiliyle yapılır; aksi hâlde
            // kamyonla bulunamayan rota otomobille bulunup uyarı gösterilmiyordu.
            let routeType: RouteType = SettingsManager.shared.routeType == "truck" ? .truck : .car
            routingService.calculateRoute(
                from: currentLocation,
                to: destination.coordinate,
                routeType: routeType
            ) { result in
                DispatchQueue.main.async {
                    // Dismiss loading alert first
                    interfaceController.dismissTemplate(animated: false) { _, _ in
                        // Pop to root (map) first so we can draw route on it
                        interfaceController.popToRootTemplate(animated: false) { _, _ in
                            switch result {
                            case .success(let routeResult):
                                // Step 1: Draw route on map (without starting navigation)
                                NotificationCenter.default.post(
                                    name: NSNotification.Name("CarPlayDrawRoutePreview"),
                                    object: nil,
                                    userInfo: ["coordinate": destination.coordinate]
                                )
                                
                                // Step 2: Show trip preview panel on map after a short delay
                                // (to allow route to be drawn first)
                                DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) {
                                    let previewData = TripPreviewData(
                                        destination: destination,
                                        distance: routeResult.distance,
                                        duration: routeResult.duration
                                    )
                                    
                                    NotificationCenter.default.post(
                                        name: NSNotification.Name("CarPlayShowTripPreview"),
                                        object: nil,
                                        userInfo: ["data": previewData]
                                    )
                                }
                                
                                completion?()
                                
                            case .failure(let error):
                                let nsError = error as NSError
                                if nsError.domain == RoutingService.errorDomain && nsError.code == -5 {
                                    // Rota bulunamadı: küçük kart (Android Auto'daki alt bilgilendirme).
                                    showRouteNotFoundBanner(
                                        interfaceController: interfaceController,
                                        completion: completion
                                    )
                                } else {
                                    showErrorAlert(
                                        message: error.localizedDescription,
                                        interfaceController: interfaceController,
                                        completion: completion
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    
    /// Rota hatası kartının ekranda kalma süresi (Android Auto: CarToast LENGTH_LONG).
    private static let routeErrorBannerSeconds: TimeInterval = 4

    /// Rota bulunamadığında haritanın üstünde küçük, kendiliğinden kapanan bir kart gösterir
    private static func showRouteNotFoundBanner(
        interfaceController: CPInterfaceController,
        completion: (() -> Void)?
    ) {
        guard let mapTemplate = interfaceController.rootTemplate as? CPMapTemplate,
              mapTemplate.currentNavigationAlert == nil else {
            showErrorAlert(
                message: String(localized: "Tercihlerinize göre varış noktasına erişilemez", bundle: LanguageChangeHelper.bundle),
                interfaceController: interfaceController,
                completion: completion
            )
            return
        }
        let okAction = CPAlertAction(
            title: String(localized: "Tamam", bundle: LanguageChangeHelper.bundle),
            style: .cancel
        ) { _ in }
        // Yazı boyutunu CarPlay belirler ve uzun metni kırpar; kartta kısa metin gösterilir.
        let alert = CPNavigationAlert(
            titleVariants: [String(localized: "Varış noktasına erişilemez", bundle: LanguageChangeHelper.bundle)],
            subtitleVariants: nil,
            image: nil,
            primaryAction: okAction,
            secondaryAction: nil,
            duration: 0
        )
        mapTemplate.present(navigationAlert: alert, animated: true)
        DispatchQueue.main.asyncAfter(deadline: .now() + routeErrorBannerSeconds) { [weak mapTemplate, weak alert] in
            guard let mapTemplate, let alert, mapTemplate.currentNavigationAlert === alert else { return }
            mapTemplate.dismissNavigationAlert(animated: true) { _ in }
        }
        completion?()
    }

    /// Shows an error alert
    private static func showErrorAlert(
        message: String,
        interfaceController: CPInterfaceController,
        completion: (() -> Void)?
    ) {
        // Dismiss any existing template first
        interfaceController.dismissTemplate(animated: false) { _, _ in
            let okAction = CPAlertAction(title: String(localized: "Tamam", bundle: LanguageChangeHelper.bundle), style: .default) { _ in
                interfaceController.dismissTemplate(animated: true) { _, _ in
                    interfaceController.popToRootTemplate(animated: true) { _, _ in
                        completion?()
                    }
                }
            }
            
            let errorAlert = CPAlertTemplate(
                titleVariants: [String(localized: "Hata: \(message)", bundle: LanguageChangeHelper.bundle)],
                actions: [okAction]
            )
            
            interfaceController.presentTemplate(errorAlert, animated: true) { _, _ in }
        }
    }
}
