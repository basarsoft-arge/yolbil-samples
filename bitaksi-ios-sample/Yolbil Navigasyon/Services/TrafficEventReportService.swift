//
//  TrafficEventReportService.swift
//  Yolbil Navigasyon
//
//  Durum Bildir gönderimi (SDK Traffic Event servisi).
//

import Foundation
import YolbilMobileSDK

enum TrafficEventReportResult {
    case accepted
    case noLocation
    case noRoad
    case rateLimited
    case failed

    var userMessage: String {
        switch self {
        case .accepted:
            return String(localized: "Bildirim gönderildi", bundle: LanguageChangeHelper.bundle)
        case .noLocation:
            return String(localized: "Konum alınamadı. Lütfen tekrar deneyin.", bundle: LanguageChangeHelper.bundle)
        case .noRoad:
            return String(localized: "Konum bir yola eşlenemedi. Yol üzerindeyken tekrar deneyin.", bundle: LanguageChangeHelper.bundle)
        case .rateLimited:
            return String(localized: "Çok fazla bildirim gönderildi. Biraz sonra tekrar deneyin.", bundle: LanguageChangeHelper.bundle)
        case .failed:
            return String(localized: "Durum bildirimi gönderilemedi. Lütfen tekrar deneyin.", bundle: LanguageChangeHelper.bundle)
        }
    }

    static func from(outcomeRawValue: Int?) -> TrafficEventReportResult {
        switch outcomeRawValue {
        case TrafficEventSDK.outcomeAccepted: return .accepted
        case TrafficEventSDK.outcomeNoRoad: return .noRoad
        case TrafficEventSDK.outcomeRateLimited: return .rateLimited
        default: return .failed
        }
    }
}

/// SDK enum ham değerleri.
enum TrafficEventSDK {
    // YBTrafficEventReportOutcome
    static let outcomeAccepted = 0
    static let outcomeNoRoad = 1
    static let outcomeRateLimited = 2

    // YBTrafficEventKind
    static let kindAccident = 1
    static let kindPolice = 2
    static let kindRoadwork = 3
    static let kindDebris = 4
    static let kindBreakdown = 5
    static let kindLaneClosure = 12
    static let kindRoadClosure = 16
    static let kindClosure = 100
    static let kindAnomaly = 101

    /// SDK 30 sn altını kabul etmez.
    static let refreshIntervalSeconds: Int32 = 60

    /// Telefon ve CarPlay: 250 m kala göster/sor, olay bitişini 100 m geçince kaldır.
    static func makeAlertPolicy() -> YBTrafficEventAlertPolicy {
        let policy = YBTrafficEventAlertPolicy()!
        policy.setAlertDistanceMeters(500)
        policy.setVoteDistanceMeters(250)
        policy.setCloseDistanceMeters(100)
        return policy
    }

    static func enableTrafficEvents(on builder: YBYolbilNavigationBundleBuilder?, routeType: RouteType) {
        // Rota üstü trafik olayları rota servisinin adresinden token ile okunur; servicesopt V2'de yok.
        guard routeType != .pedestrian, Constants.API.gatewayTokenFeaturesEnabled else { return }
        builder?.setTrafficEventsEnabled(true)
        builder?.setTrafficEventsRefreshIntervalSeconds(refreshIntervalSeconds)
    }

    static func title(forKindRawValue kind: Int) -> String {
        if let type = IncidentType(trafficEventKindRawValue: kind) {
            return type.title
        }
        switch kind {
        case kindRoadClosure, kindClosure:
            return String(localized: "Yol Kapalı", bundle: LanguageChangeHelper.bundle)
        case kindAnomaly:
            return IncidentType.slowdown.title
        case kindBreakdown:
            return String(localized: "Arızalı Araç", bundle: LanguageChangeHelper.bundle)
        default:
            return String(localized: "Yol Durumu", bundle: LanguageChangeHelper.bundle)
        }
    }
}

extension IncidentType {
    var trafficEventTypeRawValue: Int? {
        switch self {
        case .accident: return TrafficEventSDK.kindAccident
        case .police: return TrafficEventSDK.kindPolice
        case .roadWork: return TrafficEventSDK.kindRoadwork
        case .objectOnRoad: return TrafficEventSDK.kindDebris
        case .laneClosed: return TrafficEventSDK.kindLaneClosure
        case .breakdown: return TrafficEventSDK.kindBreakdown
        case .slowdown: return nil
        }
    }

    init?(trafficEventKindRawValue kind: Int) {
        guard let match = IncidentType.allCases.first(where: { $0.trafficEventTypeRawValue == kind }) else {
            return nil
        }
        self = match
    }

    static let carReportableTypes: [IncidentType] = [.accident, .roadWork, .police, .laneClosed, .objectOnRoad, .breakdown]

    /// Yavaşlama SDK'ya bildirilemez.
    static let reportableTypes: [IncidentType] = allCases.filter { $0.trafficEventTypeRawValue != nil }
}

final class TrafficEventReportService {

    static let shared = TrafficEventReportService()

    /// SDK çağrısı senkron; ana thread dışında çalışır.
    private let queue = DispatchQueue(label: "com.yolbil.trafficEventReport", qos: .userInitiated)
    private var service: YBTrafficEventService?

    private init() {}

    /// completion ana thread'de çağrılır.
    func report(
        type: IncidentType,
        location: YBLocation?,
        route: YBNavigationResult?,
        logPrefix: String,
        completion: @escaping (TrafficEventReportResult) -> Void
    ) {
        guard let typeRaw = type.trafficEventTypeRawValue,
              let sdkType = YBTrafficEventType(rawValue: typeRaw) else {
            DispatchQueue.main.async { completion(.failed) }
            return
        }
        guard let location, location.getCoordinate() != nil else {
            DispatchQueue.main.async { completion(.noLocation) }
            return
        }
        let description = type.title

        queue.async { [weak self] in
            guard let self, let service = self.resolveService() else {
                DispatchQueue.main.async { completion(.failed) }
                return
            }
            let trafficRoute = route.flatMap { YBTrafficRoute(result: $0) }
            let result = service.report(
                atLocation: sdkType,
                location: location,
                description: description,
                route: trafficRoute
            )
            let outcome = result.map { Int($0.getOutcome().rawValue) }
            let mapped = TrafficEventReportResult.from(outcomeRawValue: outcome)
            Logger.log(
                "[TrafficEvent] \(logPrefix) type=\(typeRaw) route=\(trafficRoute != nil) -> outcome=\(outcome.map(String.init) ?? "nil") HTTP \(result?.getHttpStatusCode() ?? 0) \(result?.getErrorMessage() ?? "")",
                level: mapped == .accepted ? .info : .warning,
                endpointName: "traffic_event_report"
            )
            DispatchQueue.main.async { completion(mapped) }
        }
    }

    private func resolveService() -> YBTrafficEventService? {
        if let service { return service }
        guard let created = YBTrafficEventService(gatewayBaseURL: Constants.API.navigationGatewayBaseURL) else {
            return nil
        }
        if let tokenManager = GatewayAuthConfigurator.configure() {
            created.setTokenManager(tokenManager)
        }
        service = created
        return created
    }
}
