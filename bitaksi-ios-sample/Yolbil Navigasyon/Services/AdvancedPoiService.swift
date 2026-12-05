//
//  AdvancedPoiService.swift
//  Yolbil Navigasyon
//

import Foundation
import CoreLocation
import YolbilMobileSDK

class AdvancedPoiService {

    // MARK: - Singleton
    static let shared = AdvancedPoiService()

    // MARK: - Properties

    private let sdkExecutor: YolbilSDKCallExecuting

    private init(sdkExecutor: YolbilSDKCallExecuting = YolbilSDKCallExecutor()) {
        self.sdkExecutor = sdkExecutor
    }

    // MARK: - Models

    /// SDK'dan donen POI kaydinin uygulama modeli.
    struct AdvancedPoi {
        let BASAR_ID: Int64
        let ADI: String?
        let KATEGORI: String?
        let LONGX: Double
        let LATY: Double
        let MESAFE: Double
        let IL: String?
        let ILCE: String?
        let MAHALLE: String?
        let CSBM: String?
    }

    // MARK: - API Methods

    func search(
        catId: String,
        near coordinate: CLLocationCoordinate2D,
        radius: Int = 10000, // Default 10km radius as in Android reference
        completion: @escaping (Result<[AdvancedPoi], Error>) -> Void
    ) {
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            guard let self else { return }

            let outcome = self.performSearch(catId: catId, near: coordinate, radius: radius)
            DispatchQueue.main.async {
                completion(outcome)
            }
        }
    }

    // MARK: - Private

    private func performSearch(
        catId: String,
        near coordinate: CLLocationCoordinate2D,
        radius: Int
    ) -> Result<[AdvancedPoi], Error> {
        guard let service = PoiServiceProvider.shared,
              let projection = YBEPSG4326(),
              let location = YBMapPos(x: coordinate.longitude, y: coordinate.latitude),
              let request = YBYolbilPoiAdvancedSearchRequest() else {
            return .failure(ServiceRequestError.sdkException("POI servisi olusturulamadi"))
        }

        request.setCategoryIds(catId)
        request.setLocation(projection, location: location)
        request.setRadius(Int32(radius))

        print("AdvancedPoiService: SDK POI search for catId: \(catId)")

        switch sdkExecutor.run({ service.advancedSearchPois(request) }, endpointName: Constants.API.advancedPoiSearchPath) {
        case .success(let vector):
            return .success(Self.mapPois(vector))
        case .failure(let error):
            return .failure(error)
        }
    }

    private static func mapPois(_ vector: YBYolbilPoiVector?) -> [AdvancedPoi] {
        guard let vector else { return [] }

        return (0..<vector.size()).compactMap { index in
            guard let poi = vector.get(Int32(index)) else { return nil }

            return AdvancedPoi(
                BASAR_ID: Int64(poi.getBasarId() ?? "") ?? 0,
                ADI: poi.getName(),
                KATEGORI: poi.getCategory(),
                LONGX: poi.getLongitude(),
                LATY: poi.getLatitude(),
                MESAFE: poi.getDistance(),
                IL: poi.getProvince(),
                ILCE: poi.getTown(),
                MAHALLE: poi.getNeighborhood(),
                CSBM: poi.getStreet()
            )
        }
    }
}
