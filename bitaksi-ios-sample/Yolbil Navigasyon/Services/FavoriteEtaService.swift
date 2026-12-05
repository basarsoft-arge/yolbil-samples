//
//  FavoriteEtaService.swift
//  Yolbil Navigasyon
//
//  Asynchronously retrieves travel times (ETAs) for favorite locations.
//
//  Uses the gateway Route Service matrix endpoint (YBRouteService) and its typed
//  result model. Authentication comes from the shared YBGatewayTokenManager that
//  GatewayAuthConfigurator sets up, so no separate account id or api key is needed.
//

import Foundation
import CoreLocation
import YolbilMobileSDK

class FavoriteEtaService {
    static let shared = FavoriteEtaService()
    private let tag = "FavoriteEtaService"
    private let endpointName = "route_service_matrix"
    private let originId = "current-location"
    private let callExecutor: YolbilSDKCallExecuting = YolbilSDKCallExecutor()

    /// Profiles the Route Service accepts. Anything else is rejected with HTTP 400.
    private static let supportedProfiles: Set<String> = ["car", "pedestrian", "truck"]

    private init() {}

    /// Fetches travel durations in minutes from the current location to a list of favorite addresses.
    /// - Parameters:
    ///   - favorites: The list of favorite search results.
    ///   - currentPosition: The coordinate of the user's current location.
    ///   - profile: Route profile, matching SettingsManager.routeType ("car", "pedestrian", "truck").
    ///   - avoidPrivateRoads: Whether the user's route settings exclude private roads.
    ///   - completion: Callback returning a dictionary of ETA key to duration in minutes.
    ///     Favorites the service could not reach are absent from the dictionary rather than
    ///     reported as zero minutes.
    func fetchFavoriteEtas(
        favorites: [SearchResult],
        currentPosition: CLLocationCoordinate2D,
        profile: String,
        avoidPrivateRoads: Bool,
        completion: @escaping ([String: Int]) -> Void
    ) {
        guard !favorites.isEmpty else {
            completion([:])
            return
        }

        DispatchQueue.global(qos: .userInitiated).async {
            let etaMap = self.requestEtas(
                favorites: favorites,
                currentPosition: currentPosition,
                profile: profile,
                avoidPrivateRoads: avoidPrivateRoads
            )
            DispatchQueue.main.async {
                completion(etaMap)
            }
        }
    }

    // MARK: - Request

    private func requestEtas(
        favorites: [SearchResult],
        currentPosition: CLLocationCoordinate2D,
        profile: String,
        avoidPrivateRoads: Bool
    ) -> [String: Int] {
        // SDK constructors, setters, request and result parsing can all raise NSException.
        // Swift cannot catch these directly, so keep the entire interaction in the executor.
        let outcome = callExecutor.run({ () -> [String: Int]? in
            guard let service = YBRouteService(gatewayBaseURL: Constants.API.navigationGatewayBaseURL),
                  let request = YBRouteMatrixRequest() else {
                return nil
            }
            service.setTimeoutMilliseconds(Int32(Constants.API.favoriteEtaTimeoutMilliseconds))

            // Ids are required by the service and identify each favorite in the response.
            var keyById = [String: String]()
            for (index, favorite) in favorites.enumerated() {
                let id = "favorite-\(index)"
                keyById[id] = favorite.etaKey()
                request.add(
                    toNode: id,
                    longitude: favorite.coordinate.longitude,
                    latitude: favorite.coordinate.latitude
                )
            }
            request.add(fromNode: self.originId, longitude: currentPosition.longitude, latitude: currentPosition.latitude)
            request.setProfile(Self.supportedProfiles.contains(profile) ? profile : "car")
            // Canlı trafik herkes için açık; mod 2 trafikli matris demek.
            request.setMode(2)
            // "deny" also excludes private roads at the origin, which makes the office
            // location fail to snap. "avoid" keeps them available when needed.
            request.setPrivateRoads(avoidPrivateRoads ? "avoid" : "use")

            guard let response = service.calculateMatrix(request),
                  let matrix = response.getMatrixResult() else {
                return nil
            }
            return self.etaMinutes(from: matrix, keyById: keyById)
        }, endpointName: endpointName)

        switch outcome {
        case .success(let etaMap):
            guard let etaMap else {
                CrashlyticsReporter.recordNonFatal(
                    "Favorite ETA matrix returned no result",
                    endpointName: endpointName
                )
                return [:]
            }
            return etaMap
        case .failure:
            // The executor already reported the exception to Crashlytics.
            return [:]
        }
    }

    // MARK: - Parsing

    private func etaMinutes(from matrix: YBRouteMatrixResult, keyById: [String: String]) -> [String: Int] {
        var etaMap = [String: Int]()
        for index in 0..<matrix.getElementCount() {
            guard let element = matrix.getElement(index) else { continue }
            guard let toId = element.getToId(), let favoriteKey = keyById[toId] else { continue }
            // Unreachable pairs come back with status "no_route" or "snap_failed_*" and a null
            // duration. Skipping them keeps the favorite without an ETA instead of showing 0 dk.
            guard element.hasDuration() else { continue }
            let minutes = Int(ceil(element.getDuration() / 60.0))
            etaMap[favoriteKey] = max(0, minutes)
        }
        return etaMap
    }
}

extension SearchResult {
    /// Generates a coordinate-based key to store and retrieve ETAs in maps.
    func etaKey() -> String {
        return String(format: "%.6f_%.6f", coordinate.longitude, coordinate.latitude)
    }
}
