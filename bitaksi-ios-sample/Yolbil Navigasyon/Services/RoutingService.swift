//
//  RoutingService.swift
//  Yolbil Navigasyon
//
//  Route calculation and management service
//

import Foundation
import CoreLocation
import YolbilMobileSDK
import INVSensorManager
import UIKit
import SwiftUI

/// Route calculation result
struct RouteResult {
    let geometry: [CLLocationCoordinate2D]
    let roadSegments: [[CLLocationCoordinate2D]]
    let ferrySegments: [[CLLocationCoordinate2D]]
    let isPedestrian: Bool
    let distance: Double // in meters
    let duration: Double // in seconds
    let fuelUsed: Double? // in liters
    let instructions: [RouteInstruction]
    let bounds: RouteBounds
    /// Total toll/road price for the route, in TL, as reported by the SDK.
    /// 0 means the SDK reported no priced segments on this route.
    let price: Double
    /// Toll booths along the route, supplied directly by the SDK (YBTollRoadPriceInfo).
    let tollBooths: [TollBooth]
    let ferryLineStyle: YBLineStyle?
    let pedestrianLineStyle: YBLineStyle?
    /// Önizlemede sürenin rengi için SDK'nın rota trafik seviyesi (Android previewTrafficColor).
    var trafficLevel: RouteTrafficDisplayLevel = .unknown
}

/// YBRouteTrafficLevel'in önizlemede kullanılan hali. SDK mesafe ağırlıklı skoru hesaplar
/// (orta %2, yoğun %5 eşikleri); uygulama yalnız rengi seçer.
enum RouteTrafficDisplayLevel {
    case unknown
    case light
    case moderate
    case heavy
    case severe

    init(sdkRawValue: Int) {
        switch sdkRawValue {
        case 1, 5: self = .light      // FREE_FLOW, LIGHT
        case 2: self = .moderate
        case 3: self = .heavy
        case 4: self = .severe
        default: self = .unknown      // UNKNOWN: mevcut nötr renk korunur
        }
    }

    /// Android ile aynı açık/koyu renkler; bilinmiyorsa nil.
    var color: Color? {
        switch self {
        case .unknown: return nil
        case .light: return Self.adaptive(light: 0x167A3E, dark: 0x69F0AE)
        case .moderate: return Self.adaptive(light: 0xB85C00, dark: 0xFFB300)
        case .heavy: return Self.adaptive(light: 0xD00000, dark: 0xFF6262)
        case .severe: return Self.adaptive(light: 0xA60000, dark: 0xFF4444)
        }
    }

    private static func adaptive(light: UInt32, dark: UInt32) -> Color {
        Color(UIColor { traits in
            let hex = traits.userInterfaceStyle == .dark ? dark : light
            return UIColor(
                red: CGFloat((hex >> 16) & 0xFF) / 255,
                green: CGFloat((hex >> 8) & 0xFF) / 255,
                blue: CGFloat(hex & 0xFF) / 255,
                alpha: 1
            )
        })
    }
}

/// A toll booth point on the route. Mirrors Android's `TollRoadPopupInfo`.
/// All data originates from the SDK's `YBTollRoadPriceInfo`; nothing is computed locally.
struct TollBooth {
    enum PointType {
        case entry
        case exit
    }

    let pointType: PointType
    let entry: String?
    let exit: String?
    let price: Double
    let coordinate: CLLocationCoordinate2D
}

// RouteInstruction is defined in Models/RouteModels.swift

/// Route bounds for map viewport
struct RouteBounds {
    let minLat: Double
    let minLon: Double
    let maxLat: Double
    let maxLon: Double
}

enum PedestrianRouteLineStyleFactory {
    private static let activeLineWidth: Float = 7.0
    private static let alternativeLineWidth: Float = 7.0
    private static let clickWidth: Float = 14.0
    private static let patternSize = CGSize(width: 12, height: 28)
    private static let dotDiameter: CGFloat = 9.0
    private static let dotY: CGFloat = 2.5
    private static let activeColor: YBColor? = YBColor(r: 0, g: 122, b: 255, a: 255)
    private static let completedColor: YBColor? = YBColor(r: 120, g: 120, b: 120, a: 255)
    private static let alternativeColor: YBColor? = YBColor(r: 165, g: 180, b: 252, a: 255)

    static func apply(to builder: YBYolbilNavigationBundleBuilder?, routeType: RouteType) {
        guard routeType == .pedestrian else { return }

        if let activeStyle = makeStyle(color: activeColor, width: activeLineWidth) {
            callLineStyleSetter(builder, selectorName: "setPedestrianRouteLineStyle:", style: activeStyle)
        }

        if let completedStyle = makeStyle(color: completedColor, width: activeLineWidth) {
            callLineStyleSetter(builder, selectorName: "setCompletedPedestrianRouteLineStyle:", style: completedStyle)
        }

        if let alternativeStyle = alternativePreviewStyle() {
            builder?.setAlternativeRouteLineStyle(alternativeStyle)
        }
    }

    static func previewStyle() -> YBLineStyle? {
        makeStyle(color: activeColor, width: activeLineWidth)
    }

    static func alternativePreviewStyle() -> YBLineStyle? {
        makeStyle(color: alternativeColor, width: alternativeLineWidth)
    }

    private static func makeStyle(color: YBColor?, width: Float) -> YBLineStyle? {
        guard let color = color else { return nil }

        let builder = YBLineStyleBuilder()
        builder?.setWidth(width)
        builder?.setColor(color)
        builder?.setClickWidth(clickWidth)
        builder?.setLineJoinType(.LINE_JOIN_TYPE_ROUND)
        builder?.setLineEndType(.LINE_END_TYPE_ROUND)

        UIGraphicsBeginImageContextWithOptions(patternSize, false, 1.0)
        if let context = UIGraphicsGetCurrentContext() {
            let dotX = (patternSize.width - dotDiameter) / 2.0
            context.setFillColor(UIColor.white.cgColor)
            context.fillEllipse(in: CGRect(x: dotX, y: dotY, width: dotDiameter, height: dotDiameter))
            if let image = UIGraphicsGetImageFromCurrentImageContext(),
               let bitmap = YBBitmapUtils.createBitmap(from: image) {
                builder?.setBitmap(bitmap)
                builder?.setStretchFactor(1.0)
            }
        }
        UIGraphicsEndImageContext()

        return builder?.buildStyle()
    }

    private static func callLineStyleSetter(_ object: AnyObject?, selectorName: String, style: YBLineStyle) {
        let selector = NSSelectorFromString(selectorName)
        guard let object = object as? NSObject, object.responds(to: selector) else { return }
        _ = object.perform(selector, with: style)
    }
}

/// Manevra oku ve popup görünümü. Android paket kurulurken bunları veriyor;
/// iOS'ta navigasyon RoutingService'in kurduğu paketle yürüdüğü için her iki
/// kurulum yolunda da uygulanır. Verilmezse SDK varsayılanı (kırmızı ok) çizilir.
enum ManeuverStyleFactory {
    /// Android yeşil kullanıyor; CarPlay'de rota mavisi korunur.
    static var arrowColor: YBColor? { YBColor(r: 0, g: 120, b: 255, a: 255) }
    static var arrowFillColor: YBColor? { YBColor(r: 255, g: 255, b: 255, a: 255) }
    static var popupBackgroundColor: YBColor? { YBColor(r: 0x07, g: 0x52, b: 0xD9, a: 0xFF) }
    static var popupTextColor: YBColor? { YBColor(r: 255, g: 255, b: 255, a: 255) }

    static func apply(to builder: YBYolbilNavigationBundleBuilder?, settings: SettingsManager) {
        guard let builder else { return }
        builder.setManeuverArrowColor(arrowColor)
        builder.setManeuverArrowFill(arrowFillColor)
        builder.setManeuverArrowsEnabled(settings.maneuverArrowsEnabled)
        builder.setManeuverPopupBackgroundColor(popupBackgroundColor)
        builder.setManeuverPopupTextColor(popupTextColor)
        configurePhoneManeuverPopupIcons(builder)
        builder.setManeuverPopupsEnabled(settings.maneuverPopupsEnabled)
    }
}

enum VehicleRouteLineStyleFactory {
    /// Telefon navigasyonu iOS'ta bilerek 13 (Android 16f kullanıyor).
    /// CarPlay 18 iOS'a göre ayarlı: Android Auto'nun 35f/22f değerleri farklı ekran yoğunluğu içindir.
    /// Alternatif rota Android'de min(width, 10) kullanır.
    static let phoneLineWidth: Float = 13.0
    static let carPlayLineWidth: Float = 18.0
    /// Android telefon önizlemesi.
    static let previewLineWidth: Float = 8.0
    static let carPlayPreviewLineWidth: Float = 10.0
    private static let alternativeMaxWidth: Float = 10.0

    /// iOS: telefon 13, CarPlay 18.
    static func navigationLineWidth(for mapView: YolbilMapViewProtocol?) -> Float {
        mapView is YBCarPlayMapView ? carPlayLineWidth : phoneLineWidth
    }

    // Android MapStylesUtils.NavigationStyles renkleri.
    private static let incompleteColor: YBColor? = YBColor(r: 0, g: 120, b: 255, a: 220)
    private static let completedColor: YBColor? = YBColor(r: 145, g: 150, b: 156, a: 230)
    private static let alternativeColor: YBColor? = YBColor(r: 165, g: 180, b: 252, a: 255)
    private static let hiddenAlternativeColor: YBColor? = YBColor(r: 0, g: 0, b: 0, a: 0)

    static func apply(
        to builder: YBYolbilNavigationBundleBuilder?,
        routeType: RouteType,
        lineWidth: Float = phoneLineWidth,
        showAlternativeRoutes: Bool = true
    ) {
        guard routeType != .pedestrian else { return }

        if let incompleteStyle = makeStyle(color: incompleteColor, width: lineWidth) {
            builder?.setIncompleteRouteLineStyle(incompleteStyle)
        }
        if let completedStyle = makeStyle(color: completedColor, width: lineWidth) {
            builder?.setCompleteRouteLineStyle(completedStyle)
        }
        if let alternativeStyle = makeStyle(
            color: showAlternativeRoutes ? alternativeColor : hiddenAlternativeColor,
            width: min(lineWidth, alternativeMaxWidth)
        ) {
            builder?.setAlternativeRouteLineStyle(alternativeStyle)
        }
    }

    private static func makeStyle(color: YBColor?, width: Float) -> YBLineStyle? {
        guard let color else { return nil }
        let styleBuilder = YBLineStyleBuilder()
        styleBuilder?.setWidth(width)
        styleBuilder?.setColor(color)
        styleBuilder?.setLineJoinType(.LINE_JOIN_TYPE_ROUND)
        styleBuilder?.setLineEndType(.LINE_END_TYPE_ROUND)
        return styleBuilder?.buildStyle()
    }
}

enum FerryRouteLineStyleFactory {
    private static let lineWidth: Float = 6.0
    private static let clickWidth: Float = 12.0
    private static let patternSize = CGSize(width: 8, height: 24)
    private static let dashHeight: CGFloat = 14.0
    private static let routeColor = YBColor(r: 0, g: 150, b: 255, a: 255)

    static func apply(to builder: YBYolbilNavigationBundleBuilder?) {
        guard let style = makeStyle() else { return }
        builder?.setFerryRouteLineStyle(style)
    }

    static func previewStyle() -> YBLineStyle? {
        makeStyle()
    }

    private static func makeStyle() -> YBLineStyle? {
        guard let routeColor = routeColor else { return nil }

        let builder = YBLineStyleBuilder()
        builder?.setWidth(lineWidth)
        builder?.setColor(routeColor)
        builder?.setClickWidth(clickWidth)
        builder?.setLineJoinType(.LINE_JOIN_TYPE_ROUND)
        builder?.setLineEndType(.LINE_END_TYPE_ROUND)

        UIGraphicsBeginImageContextWithOptions(patternSize, false, 1.0)
        if let context = UIGraphicsGetCurrentContext() {
            context.setFillColor(UIColor.white.cgColor)
            context.fill(CGRect(x: 0, y: 0, width: patternSize.width, height: dashHeight))
            if let image = UIGraphicsGetImageFromCurrentImageContext(),
               let bitmap = YBBitmapUtils.createBitmap(from: image) {
                builder?.setBitmap(bitmap)
                builder?.setStretchFactor(1.0)
            }
        }
        UIGraphicsEndImageContext()

        return builder?.buildStyle()
    }
}

/// Native route calculation kept alive between the preview screen and the
/// "Start" action. Android keeps the same bundle/results and calls
/// beginNavigation on the selected result; this object provides the same
/// lifecycle on iOS.
final class PreparedNavigationRoute {
    let bundle: YBYolbilNavigationBundle
    let commandListener: NavigationService.NavigationCommandListener
    /// Paket yeniden kurulurken aynı sonuçlar yeni pakete devredilir (Android parity).
    fileprivate let results: YBNavigationResultVector
    fileprivate let displayedResultIndices: [Int]
    private(set) weak var mapView: YolbilMapViewProtocol?
    private(set) var attachedLayers: [YBLayer]
    let origin: CLLocationCoordinate2D
    let destination: CLLocationCoordinate2D
    let routeType: RouteType
    let waypoints: [CLLocationCoordinate2D]
    /// Navigasyon başlarken paket yeniden kurulurken aynı GPS kaynağı kullanılır.
    let locationSource: GPSLocationSource?
    /// Calculation token shared with Crashlytics so route calculation and navigation start appear under the same ID.
    let calculationId: String

    init(
        bundle: YBYolbilNavigationBundle,
        commandListener: NavigationService.NavigationCommandListener,
        results: YBNavigationResultVector,
        displayedResultIndices: [Int],
        mapView: YolbilMapViewProtocol?,
        attachedLayers: [YBLayer],
        origin: CLLocationCoordinate2D,
        destination: CLLocationCoordinate2D,
        routeType: RouteType,
        waypoints: [CLLocationCoordinate2D],
        locationSource: GPSLocationSource?,
        calculationId: String
    ) {
        self.bundle = bundle
        self.commandListener = commandListener
        self.results = results
        self.displayedResultIndices = displayedResultIndices
        self.mapView = mapView
        self.attachedLayers = attachedLayers
        self.origin = origin
        self.destination = destination
        self.routeType = routeType
        self.waypoints = waypoints
        self.locationSource = locationSource
        self.calculationId = calculationId
    }

    func selectedResult(at displayedIndex: Int) -> (nativeIndex: Int, result: YBNavigationResult)? {
        guard !displayedResultIndices.isEmpty else { return nil }
        let safeDisplayedIndex = max(0, min(displayedIndex, displayedResultIndices.count - 1))
        let nativeIndex = displayedResultIndices[safeDisplayedIndex]
        guard let result = results.get(Int32(nativeIndex)) else {
            return nil
        }
        return (nativeIndex, result)
    }

    func takeAttachedLayers(for mapView: YolbilMapViewProtocol) -> [YBLayer]? {
        guard self.mapView === mapView, !attachedLayers.isEmpty else { return nil }
        let layers = attachedLayers
        attachedLayers = []
        self.mapView = nil
        return layers
    }

    func detachLayers() {
        let mapView = self.mapView
        let trackedLayers = attachedLayers
        let bundle = self.bundle
        self.mapView = nil
        attachedLayers = []
        guard let mapView else { return }

        let detach = {
            guard let mapLayers = mapView.getLayers() else { return }
            // Remove the layers we explicitly tracked at attach time.
            for layer in trackedLayers {
                _ = mapLayers.remove(layer)
            }
            // Defensive: also remove any layer the bundle currently owns.
            // The SDK may create additional internal render layers after
            // startNavigation()/beginNavigation() that were not present when
            // attachBundleLayers captured the initial set.
            if let currentBundleLayers = bundle.getLayers() {
                for i in 0..<Int(currentBundleLayers.size()) {
                    if let layer = currentBundleLayers.get(Int32(i)) {
                        _ = mapLayers.remove(layer)
                    }
                }
            }
        }
        if Thread.isMainThread {
            detach()
        } else {
            DispatchQueue.main.sync(execute: detach)
        }
    }

    func matches(
        origin: CLLocationCoordinate2D,
        destination: CLLocationCoordinate2D,
        routeType: RouteType,
        waypoints: [CLLocationCoordinate2D]
    ) -> Bool {
        // Android-parity: origin is intentionally NOT matched here. GPS drifts
        // continuously so origin at Start is almost never bit-exact with the
        // origin used for preview. The SDK's live GPS source snaps navigation
        // onto the route regardless. Matching origin strictly forced a costly
        // network rebuild on every Start.
        Self.sameCoordinate(self.destination, destination)
            && self.routeType == routeType
            && self.waypoints.count == waypoints.count
            && zip(self.waypoints, waypoints).allSatisfy {
                Self.sameCoordinate($0.0, $0.1)
            }
    }

    private static func sameCoordinate(
        _ lhs: CLLocationCoordinate2D,
        _ rhs: CLLocationCoordinate2D
    ) -> Bool {
        abs(lhs.latitude - rhs.latitude) < 0.000001
            && abs(lhs.longitude - rhs.longitude) < 0.000001
    }
}

/// Routing service for calculating routes using Yolbil SDK
class RoutingService {
    static let errorDomain = "RoutingService"
    /// Code -1: başlangıç/bitiş noktaları çok yakın — kullanıcı girdisi hatası, Crashlytics'e gönderilmez.
    static func isSuppressedError(_ error: Error) -> Bool {
        let e = error as NSError
        return e.domain == errorDomain && e.code == -1
    }

    private var preparedNavigationRoute: PreparedNavigationRoute?
    private let bundleLock = NSLock()
    var onTollPriceChanged: ((String) -> Void)?
    var previewTollPriceText: String {
        bundleLock.lock()
        let bundle = preparedNavigationRoute?.bundle
        bundleLock.unlock()
        guard let bundle else { return "" }
        return RouteTollPresentation.install(on: bundle).selectedPriceText
    }
    var snapLocationSourceProxy: YBLocationSourceSnapProxy?

    private var activeCalculationWorkItem: DispatchWorkItem?
    private var activeCalculationToken: UUID?
    private let calculationLock = NSLock()

    init() {}

    func preWarm() {}

    private func buildBundle(routeType: RouteType = .car,
                             waypoints: [CLLocationCoordinate2D] = [],
                             locationSource: GPSLocationSource? = nil,
                             routeLineWidth: Float = VehicleRouteLineStyleFactory.phoneLineWidth,
                             showAlternativeRoutes: Bool = true,
                             carPlay: Bool = false,
                             trafficEvents: Bool = false) -> (bundle: YBYolbilNavigationBundle, commandListener: NavigationService.NavigationCommandListener)? {
        bundleLock.lock()
        defer { bundleLock.unlock() }

        // Create GPS location source (required for bundle)
        let gpsSource = locationSource ?? GPSLocationSource()
        let settings = SettingsManager.shared

        let alternativesEnabled = settings.alternativeRouteEnabled && routeType != .pedestrian
        let maxAlternatives: Int32 = alternativesEnabled ? Constants.API.gatewayMaxAlternatives : 0

        // Kamyon araç tipini constructor'a verir; profile+setIsTruck bu backend'de boş rota döndürüyor.
        let builder: YBYolbilNavigationBundleBuilder?
        if Constants.API.useGatewayNavigation {
            let gatewayBuilder = YBGatewayNavigationBundleBuilder(
                baseUrl: Constants.API.navigationRouteBaseURL,
                locationSource: gpsSource,
                type: RoutingService.ybRouteType(for: routeType),
                alternativeRoute: alternativesEnabled
            )
            // servicesopt V2: apiKey + uç yolları; YN gateway: token yöneticisi.
            guard ServicesOptV2Routing.configureAuthorization(on: gatewayBuilder) else {
                return nil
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
            if trafficEvents {
                TrafficEventSDK.enableTrafficEvents(on: gatewayBuilder, routeType: routeType)
            }

            builder = gatewayBuilder
        } else {
            if routeType == .truck {
                builder = YBYolbilNavigationBundleBuilder(
                    baseUrl: Constants.API.routingHost,
                    apiKey: Constants.API.routingApiKey,
                    locationSource: gpsSource,
                    type: YBRouteType(rawValue: 3)!, // YB_Truck = 3
                    alternativeRoute: alternativesEnabled
                )
            } else {
                builder = YBYolbilNavigationBundleBuilder(
                    baseUrl: Constants.API.routingHost,
                    apiKey: Constants.API.routingApiKey,
                    locationSource: gpsSource
                )
            }
        }

        // Apply route options from settings
        builder?.setAlternativeRoute(alternativesEnabled)
        builder?.setAvoidHighway(settings.avoidHighwaysEnabled)
        builder?.setAvoidTollRoad(settings.avoidTollsEnabled)
        builder?.setAvoidPrivateRoad(settings.avoidPrivateRoadsEnabled)
        builder?.setUseFerry(settings.useFerryEnabled)
        builder?.setLiveTraffic(true)
        builder?.setTrafficAwareRouteDrawingEnabled(true)
        
        builder?.setRoutingProfile(routeType.valhallaProfile)
        if !Constants.API.useGatewayNavigation {
            switch routeType {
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

        // Fuel settings (skip for pedestrian)
        if routeType != .pedestrian {
            builder?.setFuelType(Int32(settings.fuelType))
            builder?.setFuelConsumption(settings.averageFuelConsumption)
        }
        ManeuverStyleFactory.apply(to: builder, settings: settings)
        DriverAlertStyleFactory.apply(to: builder, routeType: routeType, settings: settings, carPlay: carPlay)

        FerryRouteLineStyleFactory.apply(to: builder)
        PedestrianRouteLineStyleFactory.apply(to: builder, routeType: routeType)
        VehicleRouteLineStyleFactory.apply(
            to: builder,
            routeType: routeType,
            lineWidth: routeLineWidth,
            showAlternativeRoutes: showAlternativeRoutes
        )
        builder?.setGetPrices(true)
        builder?.setGetManifest(true)
        builder?.setVehicleRecalculateDeviationThresholdMeters(
            Constants.Navigation.recalculateDeviationThresholdMeters
        )
        builder?.setPedestrianRecalculateDeviationThresholdMeters(
            Constants.Navigation.pedestrianRecalculateDeviationThresholdMeters
        )
        builder?.setMaximumAcceptedHorizontalAccuracyMeters(
            Constants.Navigation.maximumAcceptedHorizontalAccuracyMeters
        )
        if let snapProxy = snapLocationSourceProxy {
            builder?.setLocationSourceSnapProxy(snapProxy)
        }
        // Harita yazıları (radar/koridor, trafik olayı başlığı, düşük doğruluk uyarısı) uygulama dilinde.
        builder?.setLocalizationService(LocalizationManager.shared.service)
        builder?.setBlueDotDataSourceEnabled(false)
        builder?.setBackOffsetMeters(0.0)

        if !waypoints.isEmpty, let projection = YBEPSG4326(), let wayPointsVector = YBMapPosVector() {
            for coordinate in waypoints {
                let wgs84 = YBMapPos(x: coordinate.longitude, y: coordinate.latitude)
                if let mapPos = projection.fromWgs84(wgs84) {
                    wayPointsVector.add(mapPos)
                }
            }
            if wayPointsVector.size() > 0 {
                builder?.setSeparateWaypoints(false)
                builder?.setWayPoints(wayPointsVector)
                builder?.setWayPointsPassedThresholdMeters(100.0)
            }
        }

        // Android-parity: attach CommandListener at BUILDER time so the SDK's
        // internal route drawer wires its callbacks correctly. Owner stays nil
        // during preview — NavigationService assigns it when the bundle is
        // adopted for guidance.
        guard let listener = NavigationService.NavigationCommandListener() else {
            return nil
        }
        builder?.setCommandListener(listener)

        RouteTollPresentation.configure(builder, routeType: routeType)
        // Ortalama hız koridoru ve radar: telefon ve CarPlay.
        SpeedEnforcementController.configure(builder, routeType: routeType)
        guard let bundle = builder?.build() else { return nil }
        RouteTollPresentation.install(on: bundle, onSelectedPriceChanged: { [weak self, weak bundle] text in
            guard let self, let bundle else { return }
            self.bundleLock.lock()
            let isCurrent = self.preparedNavigationRoute?.bundle === bundle
            self.bundleLock.unlock()
            if isCurrent { self.onTollPriceChanged?(text) }
        })
        return (bundle, listener)
    }

    /// Transfers ownership of the latest matching preview to NavigationService.
    /// A mismatch means the route inputs changed after the preview was calculated,
    /// so callers must fall back to a fresh calculation.
    func takePreparedNavigationRoute(
        from origin: CLLocationCoordinate2D,
        to destination: CLLocationCoordinate2D,
        routeType: RouteType,
        waypoints: [CLLocationCoordinate2D]
    ) -> PreparedNavigationRoute? {
        bundleLock.lock()
        defer { bundleLock.unlock() }

        guard let preparedNavigationRoute,
              preparedNavigationRoute.matches(
                origin: origin,
                destination: destination,
                routeType: routeType,
                waypoints: waypoints
              ) else {
            return nil
        }
        self.preparedNavigationRoute = nil
        return preparedNavigationRoute
    }

    /// Android parity (YolbilNavigationUsage.startNavigation): önizleme paketi
    /// önizleme stiliyle kurulur. Navigasyon başlarken rota yeniden istenmeden,
    /// önizleme paketi durdurulup navigasyon stiliyle yeni bir paket kurulur.
    func rebuildPreparedRouteForNavigation(
        _ prepared: PreparedNavigationRoute,
        mapView: YolbilMapViewProtocol
    ) -> PreparedNavigationRoute? {
        // Dikkat: buildBundle kendi içinde bundleLock alır. Burada ayrıca
        // kilitlemek özyinelemeli olmayan NSLock'ta kilitlenmeye yol açar.
        let navigationLineWidth = VehicleRouteLineStyleFactory.navigationLineWidth(for: mapView)

        // Önce önizleme katmanlarını kaldır, sonra önizleme paketini durdur.
        prepared.detachLayers()
        prepared.bundle.stopNavigation()

        guard let built = buildBundle(
            routeType: prepared.routeType,
            waypoints: prepared.waypoints,
            locationSource: prepared.locationSource,
            routeLineWidth: navigationLineWidth,
            carPlay: mapView is YBCarPlayMapView,
            // Trafik olayı uyarıları: telefon ve CarPlay (Android ile aynı).
            trafficEvents: true
        ) else {
            Logger.log(
                "RoutingService: Navigasyon paketi yeniden kurulamadı, önizleme paketiyle devam ediliyor.",
                level: .warning
            )
            return nil
        }

        let attachedLayers = attachBundleLayers(from: built.bundle, to: mapView)
        Logger.log(
            "RoutingService: Navigasyon için paket \(navigationLineWidth) px rota stiliyle yeniden kuruldu.",
            level: .info
        )

        return PreparedNavigationRoute(
            bundle: built.bundle,
            commandListener: built.commandListener,
            results: prepared.results,
            displayedResultIndices: prepared.displayedResultIndices,
            mapView: mapView,
            attachedLayers: attachedLayers,
            origin: prepared.origin,
            destination: prepared.destination,
            routeType: prepared.routeType,
            waypoints: prepared.waypoints,
            locationSource: prepared.locationSource,
            calculationId: prepared.calculationId
        )
    }

    /// Thread-safe accessor for the SDK bundle layers used during route preview.
    /// These layers are attached to the map by the SDK bundle and can be used
    /// to set up tap listeners for alternative route selection.
    var previewBundleLayers: [YBLayer] {
        bundleLock.lock()
        defer { bundleLock.unlock() }
        guard let prepared = preparedNavigationRoute else { return [] }
        // Radar/koridor katmanları kendi işaret dokunuşlarını yönetir: rota seçimi dinleyicisi
        // bunları ezerse SDK'nın işaret bilgi kartı çalışmaz (Android YolbilNavigationUsage).
        var enforcementLayers: [YBLayer] = []
        if let vector = prepared.bundle.getSpeedEnforcementMapLayers() {
            for index in 0..<Int(vector.size()) {
                if let layer = vector.get(Int32(index)) { enforcementLayers.append(layer) }
            }
        }
        guard !enforcementLayers.isEmpty else { return prepared.attachedLayers }
        return prepared.attachedLayers.filter { layer in
            !enforcementLayers.contains { $0.isEqual(layer) }
        }
    }

    /// Önizlemedeki rota sırasının SDK rota sırası.
    func previewNativeRouteIndex(forDisplayed displayedIndex: Int) -> Int? {
        bundleLock.lock()
        defer { bundleLock.unlock() }
        return preparedNavigationRoute?.selectedResult(at: displayedIndex)?.nativeIndex
    }

    func selectPreparedRoute(at displayedIndex: Int) {
        bundleLock.lock()
        defer { bundleLock.unlock() }
        guard let selected = preparedNavigationRoute?.selectedResult(at: displayedIndex) else { return }
        preparedNavigationRoute?.bundle.setActiveNavigationResult(Int32(selected.nativeIndex))
    }

    func discardPreparedNavigationRoute() {
        bundleLock.lock()
        let route = preparedNavigationRoute
        preparedNavigationRoute = nil
        bundleLock.unlock()
        route?.detachLayers()
        route?.bundle.stopNavigation()
        // Başlatılmamış yaya önizlemesinde SDK yaya bayrağını kapatmadığı için burada kapatılır.
        if route?.routeType == .pedestrian, !SharedNavigationState.shared.isNavigating {
            snapLocationSourceProxy?.setPedestrianRouteActive(false)
        }
        if let bundle = route?.bundle {
            SpeedEnforcementController.shared.releasePreview(bundle)
        }
    }

    private static func isLayer(_ layer: YBLayer, attachedTo layers: YBLayers) -> Bool {
        let target = layer.getCptr()
        for index in 0..<layers.count() {
            if let existing = layers.get(index), existing.getCptr() == target {
                return true
            }
        }
        return false
    }

    private func attachBundleLayers(
        from bundle: YBYolbilNavigationBundle,
        to mapView: YolbilMapViewProtocol?
    ) -> [YBLayer] {
        guard let mapView else { return [] }
        var attached: [YBLayer] = []
        let attach = {
            RouteTollPresentation.attach(bundle, to: mapView)
            guard let mapLayers = mapView.getLayers(),
                  let bundleLayers = bundle.getLayers() else { return }
            for index in 0..<Int(bundleLayers.size()) {
                guard let layer = bundleLayers.get(Int32(index)) else { continue }
                if !Self.isLayer(layer, attachedTo: mapLayers) {
                    mapLayers.add(layer)
                }
                attached.append(layer)
            }
        }
        if Thread.isMainThread {
            attach()
        } else {
            DispatchQueue.main.sync(execute: attach)
        }
        return attached
    }

    private func detachBundleLayers(_ layers: [YBLayer], from mapView: YolbilMapViewProtocol?) {
        guard let mapView, !layers.isEmpty else { return }
        let detach = {
            guard let mapLayers = mapView.getLayers() else { return }
            for layer in layers {
                _ = mapLayers.remove(layer)
            }
        }
        if Thread.isMainThread {
            detach()
        } else {
            DispatchQueue.main.sync(execute: detach)
        }
    }

    private static func ybRouteType(for routeType: RouteType) -> YBRouteType {
        switch routeType {
        case .car: return YBRouteType(rawValue: 1)!
        case .pedestrian: return YBRouteType(rawValue: 2)!
        case .truck: return YBRouteType(rawValue: 3)!
        }
    }

    private static func valhallaProfile(for routeType: RouteType) -> String {
        switch routeType {
        case .car: return "auto"
        case .truck: return "truck"
        case .pedestrian: return "pedestrian"
        }
    }

    /// Calculate route between two coordinates using Yolbil Navigation Bundle
    func calculateRoute(
        from origin: CLLocationCoordinate2D,
        to destination: CLLocationCoordinate2D,
        routeType: RouteType = .car,
        waypoints: [CLLocationCoordinate2D] = [],
        completion: @escaping (Result<RouteResult, Error>) -> Void
    ) {
        calculateRoutes(from: origin, to: destination, routeType: routeType, waypoints: waypoints) { result in
            switch result {
            case .success(let routes):
                if let main = routes.first {
                    completion(.success(main))
                } else {
                    completion(.failure(NSError(domain: "RoutingService", code: -5, userInfo: [NSLocalizedDescriptionKey: String(localized: "Tercihlerinize göre varış noktasına erişilemez", bundle: LanguageChangeHelper.bundle)])))
                }
            case .failure(let error):
                completion(.failure(error))
            }
        }
    }

    
    func calculateRoutes(
        from origin: CLLocationCoordinate2D,
        to destination: CLLocationCoordinate2D,
        routeType: RouteType = .car,
        waypoints: [CLLocationCoordinate2D] = [],
        locationSource: GPSLocationSource? = nil,
        mapView: YolbilMapViewProtocol? = nil,
        showAlternativeRoutes: Bool = true,
        completion: @escaping (Result<[RouteResult], Error>) -> Void
    ) {
        // Check if locations are too close
        if areLocationsTooClose(origin, destination) {
            completion(.failure(NSError(domain: "RoutingService", code: -1, userInfo: [NSLocalizedDescriptionKey: String(localized: "Başlangıç ve bitiş noktaları çok yakın", bundle: LanguageChangeHelper.bundle)])))
            return
        }

        // MARK: - Cancel Previous Calculation (Solution C)
        calculationLock.lock()
        activeCalculationWorkItem?.cancel()
        let currentToken = UUID()
        activeCalculationToken = currentToken
        calculationLock.unlock()

        CrashlyticsReporter.setRouteContext(
            routeType: "\(routeType)",
            routeId: currentToken.uuidString
        )
        CrashlyticsReporter.setNavigationContext(
            state: "calculating",
            carPlayActive: SharedNavigationState.shared.navigationSource == "carplay"
        )

        let runRouteCalculation = {
            let workItem = DispatchWorkItem { [weak self] in
                guard let self = self else { return }
                // Stale response filter — token değişmişse çık.
                self.calculationLock.lock()
                let isStillActive = (self.activeCalculationToken == currentToken)
                self.calculationLock.unlock()
                guard isStillActive else { return }

                // Discard önceki preview'ı — background thread'te (main donmaz).
                self.discardPreparedNavigationRoute()

                // Check cancellation again after discard
                self.calculationLock.lock()
                let isStillActive2 = (self.activeCalculationToken == currentToken)
                self.calculationLock.unlock()
                guard isStillActive2 else { return }

                do {
                    // Create projection
                    guard let projection = YBEPSG4326() else {
                        throw NSError(domain: "RoutingService", code: -2, userInfo: [NSLocalizedDescriptionKey: String(localized: "Projeksiyon oluşturulamadı", bundle: LanguageChangeHelper.bundle)])
                    }

                    // Convert coordinates to map positions
                    let originWgs84 = YBMapPos(x: origin.longitude, y: origin.latitude)
                    let destWgs84 = YBMapPos(x: destination.longitude, y: destination.latitude)

                    guard let originPos = projection.fromWgs84(originWgs84),
                          let destPos = projection.fromWgs84(destWgs84) else {
                        throw NSError(domain: "RoutingService", code: -3, userInfo: [NSLocalizedDescriptionKey: String(localized: "Koordinatlar dönüştürülemedi", bundle: LanguageChangeHelper.bundle)])
                    }

                    guard let built = self.buildBundle(
                        routeType: routeType,
                        waypoints: waypoints,
                        locationSource: locationSource,
                        // Android: telefon önizlemesi 8f, Android Auto 10f.
                        routeLineWidth: mapView is YBCarPlayMapView
                            ? VehicleRouteLineStyleFactory.carPlayPreviewLineWidth
                            : VehicleRouteLineStyleFactory.previewLineWidth,
                        showAlternativeRoutes: showAlternativeRoutes,
                        carPlay: mapView is YBCarPlayMapView
                    ) else {
                        throw NSError(domain: "RoutingService", code: -4, userInfo: [NSLocalizedDescriptionKey: String(localized: "Navigasyon paketi oluşturulamadı", bundle: LanguageChangeHelper.bundle)])
                    }
                    let bundle = built.bundle
                    let commandListener = built.commandListener

                    // Android adds bundle layers before startNavigation. Keeping
                    // this order avoids a late native route redraw on "Start".
                    let attachedLayers = self.attachBundleLayers(from: bundle, to: mapView)
                    
                    // Calculate route (without starting navigation)
                    var rawResults: YBNavigationResultVector?
                    try YBExceptionWrapper.catchException {
                        rawResults = bundle.startNavigation(originPos, to: destPos)
                    }
                    guard let results = rawResults,
                          results.size() > 0,
                          results.get(0) != nil else {
                        self.detachBundleLayers(attachedLayers, from: mapView)
                        bundle.stopNavigation()
                        throw NSError(domain: "RoutingService", code: -5, userInfo: [NSLocalizedDescriptionKey: String(localized: "Tercihlerinize göre varış noktasına erişilemez", bundle: LanguageChangeHelper.bundle)])
                    }

                    var routeResults: [RouteResult] = []
                    var displayedResultIndices: [Int] = []
                    for i in 0..<Int(results.size()) {
                        guard let navResult = results.get(Int32(i)) else {
                            continue
                        }
                        // Fuel consumption is read from the SDK (computed server-side)
                        let fuelUsed = Double(navResult.getFuelUsed())
                        Logger.log("RoutingService: route[\(i)] diag -> profile=\(routeType.valhallaProfile), distance=\(navResult.getTotalDistance()), time=\(navResult.getTotalTime()), getFuelUsed=\(navResult.getFuelUsed())", level: .debug)
                        let routeResult = self.convertNavigationResultToRouteResult(
                            navResult: navResult,
                            projection: projection,
                            fuelUsed: fuelUsed,
                            ferryLineStyle: bundle.getFerryRouteLineStyle(),
                            isPedestrian: routeType == .pedestrian,
                            pedestrianLineStyle: self.callLineStyle(bundle, selectorName: "getPedestrianRouteLineStyle"),
                            routeIndex: i
                        )
                        // Skip degenerate results that have no drawable geometry.
                        if routeResult.geometry.count >= 2 {
                            routeResults.append(routeResult)
                            displayedResultIndices.append(i)
                        }
                    }

                    guard !routeResults.isEmpty else {
                        self.detachBundleLayers(attachedLayers, from: mapView)
                        bundle.stopNavigation()
                        Logger.log("RoutingService: çizilebilir rota yok (profile=\(routeType.valhallaProfile))", level: .warning)
                        throw NSError(domain: "RoutingService", code: -5, userInfo: [NSLocalizedDescriptionKey: String(localized: "Tercihlerinize göre varış noktasına erişilemez", bundle: LanguageChangeHelper.bundle)])
                    }

                    let preparedRoute = PreparedNavigationRoute(
                        bundle: bundle,
                        commandListener: commandListener,
                        results: results,
                        displayedResultIndices: displayedResultIndices,
                        mapView: mapView,
                        attachedLayers: attachedLayers,
                        origin: origin,
                        destination: destination,
                        routeType: routeType,
                        waypoints: waypoints,
                        locationSource: locationSource,
                        calculationId: currentToken.uuidString
                    )
                    self.bundleLock.lock()
                    let previousPreparedRoute = self.preparedNavigationRoute
                    self.preparedNavigationRoute = preparedRoute
                    self.bundleLock.unlock()
                    // Yalnız kabul edilen önizleme bağlanır (rota özeti, telefonda işaret kartı).
                    SpeedEnforcementController.shared.attachPreview(bundle, car: mapView is YBCarPlayMapView)
                    previousPreparedRoute?.detachLayers()
                    previousPreparedRoute?.bundle.stopNavigation()

                    // Stale response filter — completion sadece hala aktifse çalışsın.
                    self.calculationLock.lock()
                    let stillActiveAtEnd = (self.activeCalculationToken == currentToken)
                    self.calculationLock.unlock()
                    guard stillActiveAtEnd else { return }

                    DispatchQueue.main.async {
                        RouteTollPresentation.install(on: bundle).refresh()
                        completion(.success(routeResults))
                    }
                } catch {
                    // Stale response filter for errors as well
                    self.calculationLock.lock()
                    let stillActiveAtEnd = (self.activeCalculationToken == currentToken)
                    self.calculationLock.unlock()
                    guard stillActiveAtEnd else { return }

                    let nsError = error as NSError
                    var userInfo = nsError.userInfo
                    userInfo["calculation_id"] = currentToken.uuidString
                    let taggedError = NSError(domain: nsError.domain, code: nsError.code, userInfo: userInfo)
                    DispatchQueue.main.async {
                        completion(.failure(taggedError))
                    }
                }
            }

            self.calculationLock.lock()
            self.activeCalculationWorkItem = workItem
            self.calculationLock.unlock()

            DispatchQueue.global(qos: .userInitiated).async(execute: workItem)
        }

        runRouteCalculation()
    }
    
    /// Convert YBNavigationResult to RouteResult
    private func convertNavigationResultToRouteResult(
        navResult: YBNavigationResult,
        projection: YBProjection,
        fuelUsed: Double? = nil,
        ferryLineStyle: YBLineStyle? = nil,
        isPedestrian: Bool = false,
        pedestrianLineStyle: YBLineStyle? = nil,
        routeIndex: Int = 0
    ) -> RouteResult {
        // Extract route geometry
        var geometry: [CLLocationCoordinate2D] = []
        if let points = navResult.getPoints() {
            for i in 0..<Int(points.size()) {
                if let point = points.get(Int32(i)),
                   let wgs84Point = projection.toWgs84(point) {
                    geometry.append(CLLocationCoordinate2D(
                        latitude: Double(wgs84Point.getY()),
                        longitude: Double(wgs84Point.getX())
                    ))
                }
            }
        }
        
        // Extract distance and duration
        let distance = Double(navResult.getTotalDistance())
        let duration = Double(navResult.getTotalTime())

        // Extract total toll/road price reported by the SDK (TL).
        // Mirrors Android's NavigationResult.getPrice(); a non-positive value
        // means there are no priced segments and the UI hides the field.
        let price = Double(navResult.getPrice())
        
        let routeFuelUsed = fuelUsed ?? Double(navResult.getFuelUsed())

        // Extract instructions
        var instructions: [RouteInstruction] = []
        if let navInstructions = navResult.getInstructions() {
            for i in 0..<Int(navInstructions.size()) {
                if let instruction = navInstructions.get(Int32(i)) {
                    let instructionText = instruction.getInstruction() ?? "Devam et"
                    let instructionDistance = Double(instruction.getDistance())
                    let instructionDuration = Double(instruction.getTime())
                    
                    // Get instruction location
                    var instructionCoord = geometry.first ?? CLLocationCoordinate2D(latitude: 0, longitude: 0)
                    if let points = navResult.getPoints(),
                       i < Int(points.size()),
                       let point = points.get(Int32(i)),
                       let wgs84Point = projection.toWgs84(point) {
                        instructionCoord = CLLocationCoordinate2D(
                            latitude: Double(wgs84Point.getY()),
                            longitude: Double(wgs84Point.getX())
                        )
                    }
                    
                    // Map action to icon name
                    let action = instruction.getAction()
                    let iconName = mapActionToIconName(action: action)
                    
                    // Convert coordinate to LocationData
                    let location = LocationData(
                        latitude: instructionCoord.latitude,
                        longitude: instructionCoord.longitude
                    )
                    
                    instructions.append(RouteInstruction(
                        text: instructionText,
                        distance: instructionDistance,
                        duration: instructionDuration,
                        location: location,
                        icon: iconName
                    ))
                }
            }
        }
        
        // Calculate bounds
        let bounds = calculateBounds(for: geometry)

        // Extract toll booths directly from the SDK (no local generation)
        let tollBooths = extractTollBooths(from: navResult)
        let yolbilResult = yolbilNavigationResult(from: navResult)
        let roadSegments = convertLineGroups(yolbilResult?.getRoadRouteLines(), projection: projection)
        var ferrySegments = convertLineGroups(yolbilResult?.getFerryRouteLines(), projection: projection)
        if ferrySegments.isEmpty {
            ferrySegments = extractFerrySegmentsFromRawResponse(navResult.getRawResponse(), routeIndex: routeIndex)
        }
        Logger.log("RoutingService: route[\(routeIndex)] segment diag -> roadSegments=\(roadSegments.count), ferrySegments=\(ferrySegments.count)", level: .debug)

        return RouteResult(
            geometry: geometry,
            roadSegments: roadSegments,
            ferrySegments: ferrySegments,
            isPedestrian: isPedestrian,
            distance: distance,
            duration: duration,
            fuelUsed: routeFuelUsed,
            instructions: instructions,
            bounds: bounds,
            price: price,
            tollBooths: tollBooths,
            ferryLineStyle: ferryLineStyle,
            pedestrianLineStyle: pedestrianLineStyle,
            trafficLevel: RouteTrafficDisplayLevel(sdkRawValue: Int(navResult.getTrafficLevel().rawValue))
        )
    }

    private func extractFerrySegmentsFromRawResponse(_ rawResponse: String?, routeIndex: Int) -> [[CLLocationCoordinate2D]] {
        guard let rawResponse = rawResponse,
              !rawResponse.isEmpty,
              let data = rawResponse.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let routeFeatures = root["features"] as? [[String: Any]],
              !routeFeatures.isEmpty else {
            return []
        }

        let safeRouteIndex = routeFeatures.indices.contains(routeIndex) ? routeIndex : 0
        let routeFeature = routeFeatures[safeRouteIndex]
        guard let routeProperties = routeFeature["properties"] as? [String: Any],
              let segments = routeProperties["segments"] as? [String: Any],
              let segmentFeatures = segments["features"] as? [[String: Any]] else {
            return []
        }

        var ferrySegments: [[CLLocationCoordinate2D]] = []
        for segmentFeature in segmentFeatures {
            guard let properties = segmentFeature["properties"] as? [String: Any],
                  let constructionName = properties["constructionName"] as? String,
                  sanitizeConstructionName(constructionName) == "Deniz Yolu" else {
                continue
            }

            let coordinates = coordinates(fromGeoJsonFeature: segmentFeature)
            if coordinates.count >= 2 {
                ferrySegments.append(coordinates)
            }
        }
        return ferrySegments
    }

    private func sanitizeConstructionName(_ value: String) -> String {
        value.replacingOccurrences(of: "\u{0000}", with: "")
    }

    private func coordinates(fromGeoJsonFeature feature: [String: Any]) -> [CLLocationCoordinate2D] {
        guard let geometry = feature["geometry"] as? [String: Any],
              let rawCoordinates = geometry["coordinates"] as? [[Any]] else {
            return []
        }

        return rawCoordinates.compactMap { coordinate in
            guard coordinate.count >= 2,
                  let longitude = coordinate[0] as? Double,
                  let latitude = coordinate[1] as? Double else {
                return nil
            }
            return CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
        }
    }

    private func yolbilNavigationResult(from navResult: YBNavigationResult) -> YBYolbilNavigationResult? {
        if let yolbilResult = navResult as? YBYolbilNavigationResult {
            return yolbilResult
        }

        guard let cptr = navResult.getCptr(),
              let polymorphicResult = YBNavigationResult.swigCreatePolymorphicInstance(cptr, swigOwnCObject: false) else {
            return nil
        }
        return polymorphicResult as? YBYolbilNavigationResult
    }

    private func callLineStyle(_ object: AnyObject?, selectorName: String) -> YBLineStyle? {
        let selector = NSSelectorFromString(selectorName)
        guard let object = object as? NSObject, object.responds(to: selector) else { return nil }
        return object.perform(selector)?.takeUnretainedValue() as? YBLineStyle
    }

    private func callMapPosVectorVector(_ object: AnyObject?, selectorName: String) -> YBMapPosVectorVector? {
        let selector = NSSelectorFromString(selectorName)
        guard let object = object as? NSObject, object.responds(to: selector) else { return nil }
        return object.perform(selector)?.takeUnretainedValue() as? YBMapPosVectorVector
    }

    private func convertLineGroups(_ groups: YBMapPosVectorVector?, projection: YBProjection) -> [[CLLocationCoordinate2D]] {
        guard let groups = groups else { return [] }

        var result: [[CLLocationCoordinate2D]] = []
        for groupIndex in 0..<Int(groups.size()) {
            guard let points = groups.get(Int32(groupIndex)) else { continue }

            var coordinates: [CLLocationCoordinate2D] = []
            for pointIndex in 0..<Int(points.size()) {
                guard let point = points.get(Int32(pointIndex)),
                      let wgs84Point = projection.toWgs84(point) else {
                    continue
                }
                coordinates.append(
                    CLLocationCoordinate2D(
                        latitude: Double(wgs84Point.getY()),
                        longitude: Double(wgs84Point.getX())
                    )
                )
            }

            if coordinates.count >= 2 {
                result.append(coordinates)
            }
        }
        return result
    }

    /// Extracts toll booth points from the SDK navigation result.
    ///
    /// Mirrors the Android implementation (`extractTollRoadPopupInfos`): each
    /// `YBTollRoadPriceInfo` yields an ENTRY point and, when distinct, an EXIT point.
    /// All coordinates and prices come straight from the SDK.
    private func extractTollBooths(from navResult: YBNavigationResult) -> [TollBooth] {
        guard let infoVector = navResult.getTollRoadPriceInfo() else { return [] }

        var result: [TollBooth] = []
        for i in 0..<Int(infoVector.size()) {
            guard let info = infoVector.get(Int32(i)) else { continue }

            let price = info.getPrice()
            if price <= 0.0 { continue }

            let entry = info.getEntry()
            let exit = info.getExit()
            let entryLat = info.getEntryLat()
            let entryLng = info.getEntryLng()
            let exitLat = info.getExitLat()
            let exitLng = info.getExitLng()

            let hasEntryPoint = isValidCoordinate(lat: entryLat, lng: entryLng)
            if hasEntryPoint {
                result.append(
                    TollBooth(
                        pointType: .entry,
                        entry: entry,
                        exit: exit,
                        price: price,
                        coordinate: CLLocationCoordinate2D(latitude: entryLat, longitude: entryLng)
                    )
                )
            }

            let hasDistinctExitPoint = isValidCoordinate(lat: exitLat, lng: exitLng) &&
                (!hasEntryPoint || entryLat != exitLat || entryLng != exitLng)
            if hasDistinctExitPoint {
                result.append(
                    TollBooth(
                        pointType: .exit,
                        entry: entry,
                        exit: exit,
                        price: price,
                        coordinate: CLLocationCoordinate2D(latitude: exitLat, longitude: exitLng)
                    )
                )
            }
        }
        return result
    }

    /// Guards against missing/zeroed coordinates returned by the SDK.
    private func isValidCoordinate(lat: Double, lng: Double) -> Bool {
        return CLLocationCoordinate2DIsValid(CLLocationCoordinate2D(latitude: lat, longitude: lng))
            && (abs(lat) > 0.0001 || abs(lng) > 0.0001)
    }
    
    /// Map YBRoutingAction to icon name (SF Symbol name)
    private func mapActionToIconName(action: YBRoutingAction) -> String {
        // Map YBRoutingAction enum values to SF Symbol icon names
        // YBRoutingAction is NS_ENUM(NSInteger), convert to Int32 for comparison
        let actionValue = Int32(action.rawValue)
        
        switch actionValue {
        case 0: return "location.fill" // depart
        case 1: return "arrow.left" // turnLeft
        case 2: return "arrow.right" // turnRight
        case 3: return "arrowshape.turn.up.left" // turnSharpLeft
        case 4: return "arrowshape.turn.up.right" // turnSharpRight
        case 5: return "arrow.left" // turnSlightLeft
        case 6: return "arrow.right" // turnSlightRight
        case 7: return "arrow.up" // straight
        case 8: return "arrow.uturn.left" // uturn
        case 9: return "arrow.triangle.2.circlepath" // roundabout
        default: return "arrow.forward"
        }
    }
    
    /// Check if two locations are too close
    private func areLocationsTooClose(_ a: CLLocationCoordinate2D, _ b: CLLocationCoordinate2D, thresholdMeters: Double = 10) -> Bool {
        let locationA = CLLocation(latitude: a.latitude, longitude: a.longitude)
        let locationB = CLLocation(latitude: b.latitude, longitude: b.longitude)
        let distance = locationA.distance(from: locationB)
        return distance < thresholdMeters
    }
    
    /// Calculate bounding box for route geometry
    private func calculateBounds(for coordinates: [CLLocationCoordinate2D]) -> RouteBounds {
        guard !coordinates.isEmpty else {
            return RouteBounds(minLat: 0, minLon: 0, maxLat: 0, maxLon: 0)
        }
        
        var minLat = coordinates[0].latitude
        var maxLat = coordinates[0].latitude
        var minLon = coordinates[0].longitude
        var maxLon = coordinates[0].longitude
        
        for coord in coordinates {
            minLat = min(minLat, coord.latitude)
            maxLat = max(maxLat, coord.latitude)
            minLon = min(minLon, coord.longitude)
            maxLon = max(maxLon, coord.longitude)
        }
        
        return RouteBounds(minLat: minLat, minLon: minLon, maxLat: maxLat, maxLon: maxLon)
    }
    
    /// Format distance for display
    static func formatDistance(_ meters: Double) -> String {
        if meters < 1000 {
            return String(format: "%.0f m", meters)
        } else {
            return String(format: "%.1f km", meters / 1000)
        }
    }
    
    /// Format duration for display
    static func formatDuration(_ seconds: Double) -> String {
        let minutes = Int(seconds / 60)
        if minutes < 60 {
            return String(localized: "\(minutes) dk", bundle: LanguageChangeHelper.bundle)
        } else {
            let hours = minutes / 60
            let remainingMinutes = minutes % 60
            return String(localized: "\(hours) sa \(remainingMinutes) dk", bundle: LanguageChangeHelper.bundle)
        }
    }

    /// Estimated arrival time (now + duration) formatted as "HH:mm".
    /// Mirrors Android's arrivalTime shown in the on-map route popup.
    static func formatArrivalTime(after durationSeconds: Double) -> String {
        let arrival = Date().addingTimeInterval(durationSeconds)
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "tr_TR")
        formatter.dateFormat = "HH:mm"
        return formatter.string(from: arrival)
    }

    /// Format toll/road price for display.
    /// Mirrors Android's DecimalFormat("#,##0.##") + " TL" behaviour.
    static func formatPrice(_ price: Double) -> String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        formatter.minimumFractionDigits = 0
        formatter.maximumFractionDigits = 2
        let formatted = formatter.string(from: NSNumber(value: price)) ?? String(format: "%.0f", price)
        return "\(formatted) TL"
    }
}

extension YBGatewayNavigationBundleBuilder {
    /// İstanbul Boğaz geçiş tercihleri (Android YolbilNavigationUsage / AANavigationUsage ile aynı).
    func applyBosphorusCrossingPreferences(_ settings: SettingsManager) {
        setAvoidJuly15MartyrsBridge(settings.avoidJuly15MartyrsBridge)
        setAvoidFatihSultanMehmetBridge(settings.avoidFatihSultanMehmetBridge)
        setAvoidYavuzSultanSelimBridge(settings.avoidYavuzSultanSelimBridge)
        setAvoidOsmangaziBridge(settings.avoidOsmangaziBridge)
        setAvoidEurasiaTunnel(settings.avoidEurasiaTunnel)
    }
}
