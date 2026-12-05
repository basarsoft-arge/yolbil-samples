//
//  PharmacyService.swift
//  Yolbil Navigasyon
//

import Foundation
import CoreLocation
import YolbilMobileSDK

/// Service for BMS all/night pharmacy endpoint.
/// Istekler SDK'daki YBYolbilOnlinePoiService uzerinden yapilir; endpoint yolu,
/// accId/appCode kullanimi ve hata yonetimi SDK icinde kalir.
final class PharmacyService {
    static let shared = PharmacyService()

    private let sdkExecutor: YolbilSDKCallExecuting

    private init(sdkExecutor: YolbilSDKCallExecuting = YolbilSDKCallExecutor()) {
        self.sdkExecutor = sdkExecutor
    }

    // MARK: - Models

    /// SDK'dan donen eczane kaydinin uygulama modeli.
    struct Pharmacy {
        let Adi: String?
        let Il: String?
        let Ilce: String?
        let Mahalle: String?
        let Cadde: String?
        let Adres: String?
        let Telefon: String?
        let NobetBaslangic: String?
        let NobetBitis: String?
        let BinaKapiNo: String?
        let latitude: Double
        let longitude: Double
        let isNightPharmacy: Bool
    }

    // MARK: - API Methods

    func search(
        near coordinate: CLLocationCoordinate2D,
        diameter: Float = 10000,
        limit: Int = 30,
        province: String? = nil,
        town: String? = nil,
        allPharmacy: Bool,
        completion: @escaping (Result<[Pharmacy], Error>) -> Void
    ) {
        DispatchQueue.global(qos: .userInitiated).async { [weak self] in
            guard let self else { return }

            let outcome = self.performSearch(
                near: coordinate,
                diameter: diameter,
                limit: limit,
                province: province,
                town: town,
                allPharmacy: allPharmacy
            )
            DispatchQueue.main.async {
                completion(outcome)
            }
        }
    }

    // MARK: - Private

    private func performSearch(
        near coordinate: CLLocationCoordinate2D,
        diameter: Float,
        limit: Int,
        province: String?,
        town: String?,
        allPharmacy: Bool
    ) -> Result<[Pharmacy], Error> {
        guard let service = PoiServiceProvider.shared,
              let projection = YBEPSG4326(),
              let location = YBMapPos(x: coordinate.longitude, y: coordinate.latitude),
              let request = YBYolbilPharmacyRequest(projection: projection, location: location) else {
            return .failure(ServiceRequestError.sdkException("Eczane servisi olusturulamadi"))
        }

        request.setRadius(diameter)
        request.setLimit(Int32(limit))
        request.setAllPharmacy(allPharmacy)

        if let province = province?.trimmingCharacters(in: .whitespacesAndNewlines), !province.isEmpty {
            request.setProvince(province)
        }
        if let town = town?.trimmingCharacters(in: .whitespacesAndNewlines), !town.isEmpty {
            request.setTown(town)
        }

        print("PharmacyService: SDK pharmacy search, allPharmacy: \(allPharmacy)")

        switch sdkExecutor.run({ service.getPharmacies(request) }, endpointName: Constants.API.pharmacyPath) {
        case .success(let vector):
            return .success(Self.mapPharmacies(vector))
        case .failure(let error):
            return .failure(error)
        }
    }

    private static func mapPharmacies(_ vector: YBYolbilPharmacyVector?) -> [Pharmacy] {
        guard let vector else { return [] }

        return (0..<vector.size()).compactMap { index in
            guard let pharmacy = vector.get(Int32(index)) else { return nil }

            return Pharmacy(
                Adi: nilIfEmpty(pharmacy.getName()),
                Il: nilIfEmpty(pharmacy.getProvince()),
                Ilce: nilIfEmpty(pharmacy.getTown()),
                Mahalle: nilIfEmpty(pharmacy.getNeighborhood()),
                Cadde: nilIfEmpty(pharmacy.getBoulevardStreet()) ?? nilIfEmpty(pharmacy.getStreet()),
                Adres: nilIfEmpty(pharmacy.getAddress()),
                Telefon: nilIfEmpty(pharmacy.getPhone()),
                NobetBaslangic: nilIfEmpty(pharmacy.getDutyStart()),
                NobetBitis: nilIfEmpty(pharmacy.getDutyEnd()),
                BinaKapiNo: nilIfEmpty(pharmacy.getBuildingDoorNo()),
                latitude: pharmacy.getLatitude(),
                longitude: pharmacy.getLongitude(),
                isNightPharmacy: pharmacy.isNightPharmacy()
            )
        }
    }

    private static func nilIfEmpty(_ value: String?) -> String? {
        guard let value = value?.trimmingCharacters(in: .whitespacesAndNewlines),
              !value.isEmpty else {
            return nil
        }
        return value
    }
}
