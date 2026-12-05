//
//  SearchService.swift
//  Yolbil Navigasyon
//
//  POI and favorites service for destinations
//

import Foundation
import CoreLocation

enum FavoriteStorageKind {
    case home
    case work
    case regular
}

extension Notification.Name {
    /// Posted whenever a favorite is stored or removed, from whichever call site did it.
    static let favoritesDidChange = Notification.Name("FavoritesDidChange")
}

/// Represents a search result or POI
struct SearchResult: Identifiable {
    let id: UUID
    let name: String
    let address: String?
    /// Mutable so a geocoded result can be pinned to the exact point the user picked on the map.
    var coordinate: CLLocationCoordinate2D
    let category: String?
    let distance: Double? // Distance from current location in meters
    let type: String? // Address type (Province, District, P, Y, Neighbor, Town, etc.)
    
    // Additional fields from AddressInfo for display
    let mahalle: String?
    let ilce: String?
    let il: String?
    let csb: String?
    let poiadi: String?
    let buildingNO: String?
    let phone: String?
    let website: String?
    let isNightPharmacy: Bool
    let dutyStart: String?
    let dutyEnd: String?
    let code: String?
    let rawAddress: String?
    let searchResultId: Int64?
    let searchResultType: String?
    let searchSource: String?
    let searchIsUserData: Bool
    let searchHistoryDate: String?
    let searchPoiBrandId: Int64?
    let searchBrandIds: [Int64]
    let searchPoiSubCategoryId: Int64?
    let searchPoiSubCategoryIds: [Int64]?
    let searchWkt: String?
    let searchRawPayload: String?
    let searchDetailPayload: String?
    
    /// bu sonucun geldiği arama akışının tId'si; detay
    /// isteği aynı tId ile gider ve akışı kapatır.
    var searchTransactionId: String?

    // UI fields for category-specific markers
    var iconName: String?
    var iconColorHex: String?
    
    init(
        name: String,
        address: String?,
        coordinate: CLLocationCoordinate2D,
        category: String? = nil,
        distance: Double? = nil,
        type: String? = nil,
        mahalle: String? = nil,
        ilce: String? = nil,
        il: String? = nil,
        csb: String? = nil,
        poiadi: String? = nil,
        buildingNO: String? = nil,
        phone: String? = nil,
        website: String? = nil,
        isNightPharmacy: Bool = false,
        dutyStart: String? = nil,
        dutyEnd: String? = nil,
        code: String? = nil,
        rawAddress: String? = nil,
        searchResultId: Int64? = nil,
        searchResultType: String? = nil,
        searchSource: String? = nil,
        searchIsUserData: Bool = false,
        searchHistoryDate: String? = nil,
        searchPoiBrandId: Int64? = nil,
        searchBrandIds: [Int64] = [],
        searchPoiSubCategoryId: Int64? = nil,
        searchPoiSubCategoryIds: [Int64]? = nil,
        searchWkt: String? = nil,
        searchRawPayload: String? = nil,
        searchDetailPayload: String? = nil,
        iconName: String? = nil,
        iconColorHex: String? = nil
    ) {
        self.id = UUID()
        self.name = name
        self.address = address
        self.coordinate = coordinate
        self.category = category
        self.distance = distance
        self.type = type
        self.mahalle = mahalle
        self.ilce = ilce
        self.il = il
        self.csb = csb
        self.poiadi = poiadi
        self.buildingNO = buildingNO
        self.phone = phone
        self.website = website
        self.isNightPharmacy = isNightPharmacy
        self.dutyStart = dutyStart
        self.dutyEnd = dutyEnd
        self.code = code
        self.rawAddress = rawAddress
        self.searchResultId = searchResultId
        self.searchResultType = searchResultType
        self.searchSource = searchSource
        self.searchIsUserData = searchIsUserData
        self.searchHistoryDate = searchHistoryDate
        self.searchPoiBrandId = searchPoiBrandId
        self.searchBrandIds = searchBrandIds
        self.searchPoiSubCategoryId = searchPoiSubCategoryId
        self.searchPoiSubCategoryIds = searchPoiSubCategoryIds
        self.searchWkt = searchWkt
        self.searchRawPayload = searchRawPayload
        self.searchDetailPayload = searchDetailPayload
        self.iconName = iconName
        self.iconColorHex = iconColorHex
    }
    
    init(from info: AddressInfo) {
        self.id = UUID()
        self.name = info.displayTitle
        self.address = info.displaySubtitle
        self.coordinate = CLLocationCoordinate2D(latitude: info.enlem, longitude: info.boylam)
        self.category = nil
        self.distance = info.mesafe > 0 ? Double(info.mesafe) : nil
        self.type = info.tip
        self.mahalle = info.mahalle.isEmpty ? nil : info.mahalle
        self.ilce = info.ilce.isEmpty ? nil : info.ilce
        self.il = info.il.isEmpty ? nil : info.il
        self.csb = info.csb.isEmpty ? nil : info.csb
        self.poiadi = info.poiadi.isEmpty ? nil : info.poiadi
        self.buildingNO = info.buildingNO.isEmpty ? nil : info.buildingNO
        self.phone = nil
        self.website = nil
        self.isNightPharmacy = false
        self.dutyStart = nil
        self.dutyEnd = nil
        self.code = nil
        self.rawAddress = info.adres
        self.searchResultId = nil
        self.searchResultType = info.tip
        self.searchSource = "address"
        self.searchIsUserData = false
        self.searchHistoryDate = nil
        self.searchPoiBrandId = nil
        self.searchBrandIds = []
        self.searchPoiSubCategoryId = nil
        self.searchPoiSubCategoryIds = nil
        self.searchWkt = nil
        self.searchRawPayload = nil
        self.searchDetailPayload = nil
    }
    
    /// Check if result has valid coordinates
    var hasValidCoordinates: Bool {
        return coordinate.latitude != 0.0 && coordinate.longitude != 0.0
    }
    
    /// Localized type name for display
    var localizedTypeName: String? {
        guard let type = type else { return nil }
        switch type {
        case "Province": return "İl"
        case "District": return "İlçe"
        case "P": return "Nokta"
        case "Y": return "Yol"
        case "Neighbor": return "Mahalle"
        case "Town": return "Köy/Belde"
        default: return type
        }
    }

    var searchTypeLabel: String {
        switch searchResultType?.lowercased() {
        case "province": return "İl"
        case "district": return "İlçe"
        case "suburb", "neighbourhood", "neighbor": return "Mahalle"
        case "street": return "Cadde/Sokak"
        case "buildingnumber": return "Kapı"
        case "poi": return "POI"
        case "brand": return "Marka"
        default: return type ?? ""
        }
    }

    var searchSourceLabel: String? {
        if searchIsUserData {
            return "Geçmiş"
        }
        if searchSource?.caseInsensitiveCompare("brand") == .orderedSame {
            return "Marka"
        }
        if searchSource?.caseInsensitiveCompare("address") == .orderedSame &&
            searchResultType?.caseInsensitiveCompare("poi") == .orderedSame {
            return "POI"
        }
        if searchSource?.caseInsensitiveCompare("address") == .orderedSame {
            return "Adres"
        }
        return nil
    }

    var isCategoryResult: Bool {
        searchSource?.caseInsensitiveCompare("category") == .orderedSame ||
            searchResultType?.caseInsensitiveCompare("category") == .orderedSame
    }

    var isSearchCollection: Bool { isCategoryResult || isBrandResult }

    var isBrandResult: Bool {
        searchSource?.caseInsensitiveCompare("brand") == .orderedSame ||
            searchResultType?.caseInsensitiveCompare("brand") == .orderedSame
    }
}


struct PoiAttributeFilter {
    let key: String
    let values: [String]

    var attributeName: String {
        String(key.dropFirst("poiAttr@".count).prefix { $0 != "&" })
    }
}

enum PoiFilterPreset: String, CaseIterable, Identifiable {
    case openNow = "Şu an açık"
    case delivery = "Paket servis"
    case alcoholicDrink = "Alkollü içecek"
    case multinet = "Multinet"
    case outdoorATM = "Dış ATM"
    case fastCharging = "DC hızlı şarj"
    case highlyRated = "4+ yıldız"

    var id: Self { self }

    func makeFilter() -> PoiAttributeFilter {
        switch self {
        case .openNow:
            let formatter = DateFormatter()
            formatter.locale = Locale(identifier: "en_US_POSIX")
            formatter.timeZone = TimeZone(identifier: "Europe/Istanbul")
            formatter.dateFormat = "EEEE=HH:mm"
            return PoiAttributeFilter(key: "poiAttr@working hours&openat", values: [formatter.string(from: Date()).lowercased()])
        case .delivery:
            return PoiAttributeFilter(key: "poiAttr@delivery&equals", values: ["yes"])
        case .alcoholicDrink:
            return PoiAttributeFilter(key: "poiAttr@alcoholic drink&equals", values: ["yes"])
        case .multinet:
            return PoiAttributeFilter(key: "poiAttr@food card&contains", values: ["multinet"])
        case .outdoorATM:
            return PoiAttributeFilter(key: "poiAttr@atm access&contains", values: ["outdoor"])
        case .fastCharging:
            return PoiAttributeFilter(key: "poiAttr@socket&contains", values: ["dc;ccs"])
        case .highlyRated:
            return PoiAttributeFilter(key: "poiAttr@rating&ge", values: ["4"])
        }
    }
}

enum POICategory: String, CaseIterable, Identifiable {
    case chargingStation = "Şarj İstasyonu"
    case hospital = "Hastane"
    case atm = "ATM"
    case food = "Yemek"
    case bank = "Banka"
    case pharmacy = "Eczane"
    case nightPharmacy = "Nöbetçi Eczane"
    case mosque = "Camii"
    case airport = "Havaalanı"
    case busStop = "Durak"
    case park = "Park"
    case mall = "AVM"
    case cargo = "Kargo"
    case hotel = "Otel"
    case police = "Polis"
    case metro = "Metro"
    case cafe = "Kahve"
    case gasStation = "Benzin"
    
    var id: String { self.rawValue }

    /// Ekranda gösterilen kategori adı (Android `search_poi` metinleri). `rawValue`
    /// arama sorgusu olarak da kullanıldığından çeviri yalnızca gösterimde yapılır.
    var displayName: String {
        // "Benzin" yakıt tipi olarak da çevrildiği için kategori adı ayrı anahtar kullanır.
        let key = self == .gasStation ? "Benzin (POI)" : rawValue
        return LanguageChangeHelper.bundle.localizedString(forKey: key, value: rawValue, table: nil)
    }
    
    /// Android reference 'catId' values
    var catId: String {
        switch self {
        case .chargingStation: return "611012"
        case .hospital: return "417106"
        case .atm: return "209027"
        case .food: return "227079"
        case .bank: return "209028"
        case .pharmacy: return "417069"
        case .nightPharmacy: return "bms_pharmacy_night"
        case .mosque: return "405042"
        case .airport: return "610107"
        case .busStop: return "611063"
        case .park: return "611214"
        case .mall: return "201005"
        case .cargo: return "226123"
        case .hotel: return "422201"
        case .police: return "715227"
        case .metro: return "603178"
        case .cafe: return "227117"
        case .gasStation: return "611004"
        }
    }
    
    /// SF Symbol name or custom asset name for the category icon
    var iconName: String {
        switch self {
        case .chargingStation: return "ic_car_charger"
        case .hospital: return "hospital"
        case .atm: return "atm"
        case .food: return "food"
        case .bank: return "bank"
        case .pharmacy: return "pharmacy"
        case .nightPharmacy: return "pharmacy"
        case .mosque: return "ic_mosque"
        case .airport: return "airplane"
        case .busStop: return "bus"
        case .park: return "park"
        case .mall: return "avm"
        case .cargo: return "mail_cargo"
        case .hotel: return "hotel"
        case .police: return "police"
        case .metro: return "metro"
        case .cafe: return "cafe"
        case .gasStation: return "ic_gas"
        }
    }
    
    /// Color for the category icon background
    var iconColorHex: String {
        switch self {
        case .chargingStation: return "#26C6DA" // Primary400
        case .hospital: return "#6366F1" // Indigo500
        case .atm: return "#EF4444" // Red500
        case .food: return "#22C55E" // Green500
        case .bank: return "#EAB308" // Yellow500
        case .pharmacy: return "#EF4444" // Red500
        case .nightPharmacy: return "#22C55E" // Green500 (aligned with Android)
        case .mosque: return "#22C55E" // Green500 (aligned with Android)
        case .airport: return "#26C6DA" // Primary400
        case .busStop: return "#F97316" // Orange500
        case .park: return "#3B82F6" // Blue500
        case .mall: return "#A1E651" // Lime500
        case .cargo: return "#60A5FA" // Blue400
        case .hotel: return "#EC4899" // Fuchsia500
        case .police: return "#3B82F6" // Blue500
        case .metro: return "#F97316" // Orange500
        case .cafe: return "#60A5FA" // Blue400
        case .gasStation: return "#22C55E" // Green500
        }
    }
    
    /// Primary categories shown initially (first 12)
    static var primaryCategories: [POICategory] {
        return [.chargingStation, .hospital, .atm, .food, .bank,
                .pharmacy, .nightPharmacy, .mosque, .airport, .busStop, .park,
                .mall, .cargo, .hotel, .police, .metro]
    }
    
    /// Secondary categories (shown when expanded)
    static var secondaryCategories: [POICategory] {
        return [.cafe, .gasStation]
    }
}

/// Service for POIs and persisted locations
class SearchService {
    
    // MARK: - Storage Helpers
    
    private enum StorageKeys {
        static let homeFavoriteLocation = "yb.phone.favoriteLocation.home"
        static let workFavoriteLocation = "yb.phone.favoriteLocation.work"
        static let favoriteLocations = "yb.carplay.favoriteLocations"
        static let recentSearches = "yb.phone.recentSearches"
    }
    
    private struct StoredLocation: Codable {
        let identifier: String
        let name: String
        let address: String?
        let latitude: Double
        let longitude: Double
        let category: String?
        let type: String?
        let mahalle: String?
        let ilce: String?
        let il: String?
        let csb: String?
        let poiadi: String?
        let buildingNO: String?
        let code: String?
        let rawAddress: String?
        let searchResultId: Int64?
        let searchResultType: String?
        let searchSource: String?
        let searchIsUserData: Bool
        let searchHistoryDate: String?
        let searchPoiBrandId: Int64?
        let searchBrandIds: [Int64]?
        let searchPoiSubCategoryId: Int64?
        let searchPoiSubCategoryIds: [Int64]?
        let searchWkt: String?
        let searchRawPayload: String?
        let searchDetailPayload: String?
        let timestamp: Date
        
        init(from result: SearchResult, timestamp: Date) {
            self.identifier = result.id.uuidString
            self.name = result.name
            self.address = result.address
            self.latitude = result.coordinate.latitude
            self.longitude = result.coordinate.longitude
            self.category = result.category
            self.type = result.type
            self.mahalle = result.mahalle
            self.ilce = result.ilce
            self.il = result.il
            self.csb = result.csb
            self.poiadi = result.poiadi
            self.buildingNO = result.buildingNO
            self.code = result.code
            self.rawAddress = result.rawAddress
            self.searchResultId = result.searchResultId
            self.searchResultType = result.searchResultType
            self.searchSource = result.searchSource
            self.searchIsUserData = result.searchIsUserData
            self.searchHistoryDate = result.searchHistoryDate
            self.searchPoiBrandId = result.searchPoiBrandId
            self.searchBrandIds = result.searchBrandIds
            self.searchPoiSubCategoryId = result.searchPoiSubCategoryId
            self.searchPoiSubCategoryIds = result.searchPoiSubCategoryIds
            self.searchWkt = result.searchWkt
            self.searchRawPayload = result.searchRawPayload
            self.searchDetailPayload = result.searchDetailPayload
            self.timestamp = timestamp
        }
        
        func matches(_ result: SearchResult) -> Bool {
            let sameName = name.caseInsensitiveCompare(result.name) == .orderedSame
            let sameLat = abs(latitude - result.coordinate.latitude) < 0.0001
            let sameLon = abs(longitude - result.coordinate.longitude) < 0.0001
            return sameName && sameLat && sameLon
        }
        
        func asSearchResult() -> SearchResult {
            return SearchResult(
                name: name,
                address: address,
                coordinate: CLLocationCoordinate2D(latitude: latitude, longitude: longitude),
                category: category,
                distance: nil,
                type: type,
                mahalle: mahalle,
                ilce: ilce,
                il: il,
                csb: csb,
                poiadi: poiadi,
                buildingNO: buildingNO,
                code: code,
                rawAddress: rawAddress,
                searchResultId: searchResultId,
                searchResultType: searchResultType,
                searchSource: searchSource,
                searchIsUserData: searchIsUserData,
                searchHistoryDate: searchHistoryDate,
                searchPoiBrandId: searchPoiBrandId,
                searchBrandIds: searchBrandIds ?? [],
                searchPoiSubCategoryId: searchPoiSubCategoryId,
                searchPoiSubCategoryIds: searchPoiSubCategoryIds,
                searchWkt: searchWkt,
                searchRawPayload: searchRawPayload,
                searchDetailPayload: searchDetailPayload
            )
        }
    }
    
    private let userDefaults = UserDefaults.standard
    private let gatewaySearchService = GatewaySearchService()
    
    /// Search for POIs by specific category ID
    /// - Parameters:
    ///   - catId: Category ID
    ///   - coordinate: Search location
    ///   - routeWkt: Rota koridoru WKT (LINESTRING). Verilirse arama koridora daraltılır.
    ///   - routeBufferMeters: Rota koridoru genişliği (metre). Varsayılan 1km, Android referansıyla uyumlu.
    ///   - completion: Result with SearchResults
    func fetchPoiResults(
        catId: String,
        query: String,
        near coordinate: CLLocationCoordinate2D? = nil,
        viewportWkt: String? = nil,
        routeWkt: String? = nil,
        routeBufferMeters: Int32 = 1_000,
        attributeFilters: [PoiAttributeFilter] = [],
        completion: @escaping (Result<[SearchResult], Error>) -> Void
    ) {
        guard let userLoc = coordinate else {
            completion(.success([]))
            return
        }

        if attributeFilters.isEmpty, let routeWkt, !routeWkt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let currentCat = POICategory.allCases.first(where: { $0.catId == catId })
            gatewaySearchService.searchPoisByCategory(
                catId: catId,
                latitude: userLoc.latitude,
                longitude: userLoc.longitude,
                wkt: routeWkt,
                wktBufferMeters: routeBufferMeters
            ) { result in
                switch result {
                case .success(let items):
                    print("[POI] Gateway response \(items.count) items")
                    let enriched = items.map { item -> SearchResult in
                        var updated = item
                        if updated.iconName == nil {
                            updated.iconName = currentCat?.iconName
                        }
                        if updated.iconColorHex == nil {
                            updated.iconColorHex = currentCat?.iconColorHex
                        }
                        return updated
                    }
                    let sorted = enriched.sorted { ($0.distance ?? .infinity) < ($1.distance ?? .infinity) }
                    completion(.success(sorted))
                case .failure(let error):
                    print("[POI] Route corridor POI search failed: \(error.localizedDescription)")
                    completion(.failure(error))
                }
            }
            return
        } else {
        }
        
        // Use the more accurate AdvancedPoiService for category searches
        // radius: 10000 (10km) is matching Android reference
        let currentCat = POICategory.allCases.first(where: { $0.catId == catId })

        if currentCat == .nightPharmacy {
            PharmacyService.shared.search(
                near: userLoc,
                diameter: 10000,
                limit: 30,
                allPharmacy: false
            ) { result in
                switch result {
                case .success(let pharmacies):
                    let origin = CLLocation(latitude: userLoc.latitude, longitude: userLoc.longitude)
                    let searchResults = pharmacies.map { pharmacy -> SearchResult in
                        let latitude = pharmacy.latitude
                        let longitude = pharmacy.longitude
                        let coordinate = CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
                        let distance = origin.distance(from: CLLocation(latitude: latitude, longitude: longitude))
                        let address = SearchService.buildPharmacyAddress(pharmacy)
                        let isNight = pharmacy.isNightPharmacy

                        return SearchResult(
                            name: pharmacy.Adi ?? "Eczane",
                            address: address.isEmpty ? pharmacy.Adres : address,
                            coordinate: coordinate,
                            category: POICategory.nightPharmacy.rawValue,
                            distance: distance,
                            type: isNight ? "NightPharmacy" : "Pharmacy",
                            mahalle: pharmacy.Mahalle,
                            ilce: pharmacy.Ilce,
                            il: pharmacy.Il,
                            csb: pharmacy.Cadde,
                            poiadi: pharmacy.Adi,
                            buildingNO: pharmacy.BinaKapiNo,
                            phone: pharmacy.Telefon,
                            isNightPharmacy: isNight,
                            dutyStart: pharmacy.NobetBaslangic,
                            dutyEnd: pharmacy.NobetBitis,
                            iconName: isNight ? POICategory.nightPharmacy.iconName : POICategory.pharmacy.iconName,
                            iconColorHex: isNight ? POICategory.nightPharmacy.iconColorHex : POICategory.pharmacy.iconColorHex
                        )
                    }

                    let sorted = searchResults.sorted { ($0.distance ?? .infinity) < ($1.distance ?? .infinity) }
                    completion(.success(sorted))

                case .failure(let error):
                    print("SearchService: Pharmacy search failed: \(error.localizedDescription)")
                    completion(.failure(error))
                }
            }
            return
        }
        
        let effectiveViewportWkt = viewportWkt ?? "POINT (\(userLoc.longitude) \(userLoc.latitude))"
        GatewaySearchService().searchPoisByCategory(
            categoryId: catId,
            latitude: userLoc.latitude,
            longitude: userLoc.longitude,
            viewportWkt: effectiveViewportWkt,
            routeWkt: routeWkt,
            attributeFilters: attributeFilters
        ) { result in
            switch result {
            case .success(let pois):
                let searchResults = pois.map { poi -> SearchResult in
                    var styled = poi
                    styled.iconName = currentCat?.iconName
                    styled.iconColorHex = currentCat?.iconColorHex
                    return styled
                }
                
                // AdvancedPoi API already returns sorted by distance, but we re-sort to be sure
                let sorted = searchResults.sorted { ($0.distance ?? .infinity) < ($1.distance ?? .infinity) }
                completion(.success(sorted))
                
            case .failure(let error):
                print("SearchService: Advanced POI search failed: \(error.localizedDescription)")
                completion(.failure(error))
            }
        }
    }

    private static func buildPharmacyAddress(_ pharmacy: PharmacyService.Pharmacy) -> String {
        [
            pharmacy.Mahalle,
            pharmacy.Cadde,
            pharmacy.BinaKapiNo,
            pharmacy.Ilce,
            pharmacy.Il
        ]
            .compactMap { $0 }
            .joined(separator: ", ")
    }

    /// Get favorite/saved locations
    func getFavorites() -> [SearchResult] {
        let stored = loadLocations(forKey: StorageKeys.favoriteLocations)
        return stored.map { $0.asSearchResult() }
    }

    func getHomeFavorite() -> SearchResult? {
        loadLocations(forKey: StorageKeys.homeFavoriteLocation).first?.asSearchResult()
    }

    func getWorkFavorite() -> SearchResult? {
        loadLocations(forKey: StorageKeys.workFavoriteLocation).first?.asSearchResult()
    }

    func containsFavorite(_ favorite: SearchResult, kind: FavoriteStorageKind) -> Bool {
        switch kind {
        case .home:
            return loadLocations(forKey: StorageKeys.homeFavoriteLocation).contains { $0.matches(favorite) }
        case .work:
            return loadLocations(forKey: StorageKeys.workFavoriteLocation).contains { $0.matches(favorite) }
        case .regular:
            return loadLocations(forKey: StorageKeys.favoriteLocations).contains { $0.matches(favorite) }
        }
    }
    
    /// Replace favorite locations (can be synced from phone app)
    func setFavorites(_ favorites: [SearchResult]) {
        let stored = favorites.map { StoredLocation(from: $0, timestamp: Date()) }
        saveLocations(stored, forKey: StorageKeys.favoriteLocations)
        notifyFavoritesChanged()
    }
    
    /// Append a favorite location
    func saveFavorite(_ favorite: SearchResult) {
        var stored = loadLocations(forKey: StorageKeys.favoriteLocations)
        stored.removeAll { $0.matches(favorite) }
        stored.insert(StoredLocation(from: favorite, timestamp: Date()), at: 0)
        saveLocations(stored, forKey: StorageKeys.favoriteLocations)
        notifyFavoritesChanged()
    }

    func saveFavorite(_ favorite: SearchResult, kind: FavoriteStorageKind) {
        switch kind {
        case .home:
            saveLocations([StoredLocation(from: favorite, timestamp: Date())], forKey: StorageKeys.homeFavoriteLocation)
        case .work:
            saveLocations([StoredLocation(from: favorite, timestamp: Date())], forKey: StorageKeys.workFavoriteLocation)
        case .regular:
            // The single-argument overload posts the notification itself.
            saveFavorite(favorite)
            return
        }
        notifyFavoritesChanged()
    }
    
    /// Remove a favorite location
    func removeFavorite(_ favorite: SearchResult) {
        var stored = loadLocations(forKey: StorageKeys.favoriteLocations)
        stored.removeAll { $0.matches(favorite) }
        saveLocations(stored, forKey: StorageKeys.favoriteLocations)
        notifyFavoritesChanged()
    }

    func removeFavorite(_ favorite: SearchResult, kind: FavoriteStorageKind) {
        switch kind {
        case .home:
            var stored = loadLocations(forKey: StorageKeys.homeFavoriteLocation)
            stored.removeAll { $0.matches(favorite) }
            saveLocations(stored, forKey: StorageKeys.homeFavoriteLocation)
        case .work:
            var stored = loadLocations(forKey: StorageKeys.workFavoriteLocation)
            stored.removeAll { $0.matches(favorite) }
            saveLocations(stored, forKey: StorageKeys.workFavoriteLocation)
        case .regular:
            // The single-argument overload posts the notification itself.
            removeFavorite(favorite)
            return
        }
        notifyFavoritesChanged()
    }

    /// Notifies listeners, such as the persistent home/work markers on the map.
    private func notifyFavoritesChanged() {
        if Thread.isMainThread {
            NotificationCenter.default.post(name: .favoritesDidChange, object: nil)
        } else {
            DispatchQueue.main.async {
                NotificationCenter.default.post(name: .favoritesDidChange, object: nil)
            }
        }
    }

    /// Returns locally persisted recent searches.
    func getRecentSearches(limit: Int = 15) -> [SearchResult] {
        Array(loadLocations(forKey: StorageKeys.recentSearches).prefix(max(0, limit))).map { $0.asSearchResult() }
    }

    /// Persists a recent search selection similar to Android's local search_history list.
    func saveRecentSearch(_ result: SearchResult, limit: Int = 15) {
        var stored = loadLocations(forKey: StorageKeys.recentSearches)
        stored.removeAll { $0.matches(result) }
        stored.insert(StoredLocation(from: result, timestamp: Date()), at: 0)
        if stored.count > limit {
            stored = Array(stored.prefix(limit))
        }
        saveLocations(stored, forKey: StorageKeys.recentSearches)
    }

    /// Removes a recent search entry from local persistence.
    func removeRecentSearch(_ result: SearchResult) {
        var stored = loadLocations(forKey: StorageKeys.recentSearches)
        stored.removeAll { $0.matches(result) }
        saveLocations(stored, forKey: StorageKeys.recentSearches)
    }
    
    // MARK: - Persistence
    
    private func loadLocations(forKey key: String) -> [StoredLocation] {
        guard let data = userDefaults.data(forKey: key) else { return [] }
        let decoder = JSONDecoder()
        return (try? decoder.decode([StoredLocation].self, from: data)) ?? []
    }
    
    private func saveLocations(_ items: [StoredLocation], forKey key: String) {
        let encoder = JSONEncoder()
        guard let data = try? encoder.encode(items) else { return }
        userDefaults.set(data, forKey: key)
    }
    
}

// MARK: - CLLocationCoordinate2D Extension
extension CLLocationCoordinate2D {
    /// Calculate distance between two coordinates in meters
    func distance(from coordinate: CLLocationCoordinate2D) -> Double {
        let from = CLLocation(latitude: self.latitude, longitude: self.longitude)
        let to = CLLocation(latitude: coordinate.latitude, longitude: coordinate.longitude)
        return from.distance(from: to)
    }
}
