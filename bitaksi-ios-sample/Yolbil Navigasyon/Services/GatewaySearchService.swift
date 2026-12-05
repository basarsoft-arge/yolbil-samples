//
//  GatewaySearchService.swift
//  Yolbil Navigasyon
//

import Foundation
import CoreLocation
import UIKit
import YolbilMobileSDK

struct GatewaySearchDetail {
    let item: SearchResult
    let rawResponseJSON: String?
    let detailJSON: String?
}

struct GatewayReverseGeocodeDetail {
    let item: SearchResult
    let rawResponseJSON: String?
    let detailJSON: String?
}

final class GatewaySearchService {
    private struct PoiCacheEntry {
        let createdAt: Date
        let results: [SearchResult]
    }

    private static let poiCacheLock = NSLock()
    private static var poiCache: [String: PoiCacheEntry] = [:]
    private static let poiCacheLifetime: TimeInterval = 5 * 60
    private let sdkExecutor: YolbilSDKCallExecuting
    private let userDefaults: UserDefaults

    init(
        sdkExecutor: YolbilSDKCallExecuting = YolbilSDKCallExecutor(),
        userDefaults: UserDefaults = .standard
    ) {
        self.sdkExecutor = sdkExecutor
        self.userDefaults = userDefaults
    }

    func getPoiCategories(completion: @escaping (Result<YBYolbilCategoryCatalogResponse?, Error>) -> Void) {
        loadPoiCatalog(at: Constants.API.searchCategoriesEndpoint, request: { $0.getCategories() }, completion: completion)
    }

    func getPoiBrands(categoryId: Int32 = 0, brandId: Int32 = 0, completion: @escaping (Result<YBYolbilCategoryCatalogResponse?, Error>) -> Void) {
        loadPoiCatalog(at: Constants.API.searchBrandsEndpoint, request: { service in
            guard let request = YBYolbilCategoryCatalogRequest() else { return nil }
            request.setCategoryId(categoryId)
            request.setBrandId(brandId)
            return service.getBrands(request)
        }, completion: completion)
    }

    func getPoiAttributes(categoryId: Int32 = 0, completion: @escaping (Result<YBYolbilCategoryCatalogResponse?, Error>) -> Void) {
        loadPoiCatalog(at: Constants.API.searchAttributesEndpoint, request: { service in
            guard let request = YBYolbilCategoryCatalogRequest() else { return nil }
            request.setCategoryId(categoryId)
            return service.getAttributes(request)
        }, completion: completion)
    }

    private func loadPoiCatalog(
        at endpoint: String,
        request: @escaping (YBYolbilSearchService) -> YBYolbilCategoryCatalogResponse?,
        completion: @escaping (Result<YBYolbilCategoryCatalogResponse?, Error>) -> Void
    ) {
        createSearchService { result in
            DispatchQueue.global(qos: .userInitiated).async {
                completion(result.flatMap { service in
                    self.performSDKCall({ request(service) }, endpoint: endpoint)
                })
            }
        }
    }

    func searchPoisByCategory(
        categoryId: String,
        latitude: Double?,
        longitude: Double?,
        viewportWkt: String?,
        routeWkt: String? = nil,
        attributeFilters: [PoiAttributeFilter] = [],
        completion: @escaping (Result<[SearchResult], Error>) -> Void
    ) {
        let categoryId = categoryId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !categoryId.isEmpty else {
            completion(.success([]))
            return
        }

        let normalizedRouteWkt = nonBlankWkt(routeWkt)
        guard let spatialWkt = normalizedRouteWkt ?? nonBlankWkt(viewportWkt) else {
            completion(.success([]))
            return
        }

        let cacheKey = "\(categoryId)|\(latitude ?? .nan)|\(longitude ?? .nan)|\(spatialWkt)|\(attributeFilters)"
        if let cached = Self.cachedPoiResults(for: cacheKey) {
            completion(.success(cached))
            return
        }

        createSearchService { [weak self] result in
            switch result {
            case .success(let service):
                guard let self else {
                    completion(.failure(ServiceRequestError.noData))
                    return
                }
                let request = self.createSearchRequest(
                    query: "",
                    searchType: "poi",
                    useAdvancedSearch: true,
                    detail: true,
                    latitude: latitude,
                    longitude: longitude,
                    maxSize: 100,
                    filter: self.buildStringListFilter(key: "poiSubCatId", values: [categoryId], attributes: attributeFilters),
                    wkt: spatialWkt,
                    wktBufferMeters: normalizedRouteWkt != nil
                        ? 1_000
                        : (spatialWkt.uppercased().hasPrefix("POINT") ? 10_000 : nil)
                )
                DispatchQueue.global(qos: .userInitiated).async {
                    switch self.performSDKCall({ service.searchTyped(request) }, endpoint: Constants.API.searchAdvancedEndpoint) {
                    case .success(let response):
                        if !attributeFilters.isEmpty {
                            let keys = Set(attributeFilters.map { $0.attributeName })
                            let items = response?.getItems()
                            for index in 0..<Int(items?.size() ?? 0) {
                                let attributes = items?.get(Int32(index))?.getDetail()?.getPoi()?.getAttributes()
                                guard keys.allSatisfy({ attributes?.containsObjectKey($0) == true }) else {
                                    completion(.failure(ServiceRequestError.sdkException(
                                        String(localized: "POI filtresi doğrulanamadı", bundle: LanguageChangeHelper.bundle)
                                    )))
                                    return
                                }
                            }
                        }
                        let items = self.parseSearchResponse(response).filter {
                            $0.searchResultType?.caseInsensitiveCompare("poi") == .orderedSame &&
                                $0.hasValidCoordinates
                        }
                        Self.storePoiResults(items, for: cacheKey)
                        completion(.success(items))
                    case .failure(let error):
                        completion(.failure(error))
                    }
                }
            case .failure(let error):
                completion(.failure(error))
            }
        }
    }

    func search(
        query: String,
        latitude: Double?,
        longitude: Double?,
        wkt: String? = nil,
        transactionScope: SearchTransactionScope = .phone,
        completion: @escaping (Result<[SearchResult], Error>) -> Void
    ) {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            // boş sorgu git pull
            // akışı kapatır.
            SearchTransactions.manager(transactionScope).reset()
            completion(.success([]))
            return
        }

        //  öneri istekleri ve seçilen sonucun detayı aynı tId'yi paylaşır.
        let transactionId = SearchTransactions.manager(transactionScope).forSearch(query: trimmed)
            ?? SearchTransactions.standalone()
        Logger.log(
            "[SearchTx] istek türü=suggest tId=\(transactionId) sorgu=\"\(trimmed)\" "
                + "alanSınırı=\(wkt == nil ? "yok" : "var")",
            level: .info
        )

        print("GatewaySearchService search input query=\(trimmed) lat=\(latitude?.description ?? "nil") lon=\(longitude?.description ?? "nil") wkt=\(wkt ?? "nil")")

        createSearchService { [weak self] result in
            switch result {
            case .success(let service):
                let request = self?.createSearchRequest(
                    query: trimmed,
                    searchType: "suggest",
                    useAdvancedSearch: true,
                    detail: true,
                    latitude: latitude,
                    longitude: longitude,
                    maxSize: trimmed.isEmpty ? 8 : 12,
                    wkt: wkt,
                    transactionId: transactionId
                ) ?? YBYolbilSearchRequest()
                DispatchQueue.global(qos: .userInitiated).async {
                    switch self?.performSDKCall({ service.searchTyped(request) }, endpoint: Constants.API.searchAdvancedEndpoint) ?? .failure(ServiceRequestError.noData) {
                    case .success(let response):
                        completion(.success(
                            self?.parseSearchResponse(response, transactionId: transactionId) ?? []
                        ))
                    case .failure(let error):
                        completion(.failure(error))
                    }
                }

            case .failure(let error):
                completion(.failure(error))
            }
        }
    }

    func getHistory(
        latitude: Double?,
        longitude: Double?,
        maxSize: Int = 10,
        completion: @escaping (Result<[SearchResult], Error>) -> Void
    ) {
        createSearchService { [weak self] result in
            switch result {
            case .success(let service):
                let request = self?.createSearchRequest(
                    query: "",
                    searchType: "suggest",
                    useAdvancedSearch: true,
                    detail: true,
                    latitude: latitude,
                    longitude: longitude,
                    maxSize: maxSize
                ) ?? YBYolbilSearchRequest()
                DispatchQueue.global(qos: .userInitiated).async {
                    switch self?.performSDKCall({ service.searchTyped(request) }, endpoint: Constants.API.searchAdvancedEndpoint) ?? .failure(ServiceRequestError.noData) {
                    case .success(let response):
                        let items = self?.parseSearchResponse(response).sorted {
                            ($0.searchHistoryDate ?? "") > ($1.searchHistoryDate ?? "")
                        } ?? []
                        completion(.success(items))
                    case .failure(let error):
                        completion(.failure(error))
                    }
                }

            case .failure(let error):
                completion(.failure(error))
            }
        }
    }

    func searchCollectionLocations(
        for collection: SearchResult,
        latitude: Double?,
        longitude: Double?,
        maxSize: Int = 50,
        wkt: String? = nil,
        offset: Int = 0,
        transactionId: String,
        completion: @escaping (Result<(items: [SearchResult], nextOffset: Int?), Error>) -> Void
    ) {
        let filterKey = collection.isCategoryResult ? "poiSubCatId" : "poiBrandId"
        let categoryIds = collection.searchPoiSubCategoryIds ?? []
        let ids = collection.isCategoryResult ? categoryIds : collection.searchBrandIds
        guard !ids.isEmpty, (0..<10_000).contains(offset) else {
            completion(.success(([], nil)))
            return
        }

        createSearchService { [weak self] result in
            guard let self else {
                completion(.failure(ServiceRequestError.noData))
                return
            }
            switch result {
            case .success(let service):
                let request = self.createSearchRequest(
                    query: "",
                    searchType: "poi",
                    useAdvancedSearch: true,
                    detail: true,
                    latitude: latitude,
                    longitude: longitude,
                    maxSize: min(maxSize, 10_000 - offset),
                    filter: self.buildStringListFilter(key: filterKey, values: ids.map(String.init)),
                    wkt: self.nonBlankWkt(wkt),
                    transactionId: transactionId
                )
                request.setOffset(Int32(offset))
                DispatchQueue.global(qos: .userInitiated).async {
                    let result = self.performSDKCall(
                        { service.searchTyped(request) }, endpoint: Constants.API.searchAdvancedEndpoint
                    )
                    completion(result.map { response in
                        let items = self.parseSearchResponse(response, transactionId: transactionId).filter {
                            $0.searchResultType?.caseInsensitiveCompare("poi") == .orderedSame &&
                                $0.hasValidCoordinates
                        }
                        var nextOffset: Int?
                        if let more = response?.getHasMore(),
                           more.getType() == YBVariantType.VARIANT_TYPE_BOOL, more.getBool(),
                           let next = response?.getNextOffset() {
                            let value: Int?
                            switch next.getType() {
                            case YBVariantType.VARIANT_TYPE_INTEGER:
                                value = Int(exactly: next.getLong())
                            case YBVariantType.VARIANT_TYPE_DOUBLE:
                                value = Int(exactly: next.getDouble())
                            default:
                                value = nil
                            }
                            if let value, value > offset && value < 10_000 {
                                nextOffset = value
                            }
                        }
                        return (items, nextOffset)
                    })
                }
            case .failure(let error):
                completion(.failure(error))
            }
        }
    }

    func searchPoisByCategory(
        catId: String,
        latitude: Double?,
        longitude: Double?,
        wkt: String? = nil,
        wktBufferMeters: Int32 = 1_000,
        maxSize: Int = 100,
        completion: @escaping (Result<[SearchResult], Error>) -> Void
    ) {
        let effectiveWkt = nonBlankWkt(wkt) ?? buildPointWkt(longitude: longitude, latitude: latitude)

        createSearchService { [weak self] result in
            switch result {
            case .success(let service):
                let request = self?.createSearchRequest(
                    query: "",
                    searchType: "poi",
                    useAdvancedSearch: true,
                    detail: true,
                    latitude: latitude,
                    longitude: longitude,
                    maxSize: maxSize,
                    filter: self?.buildSubCategoryFilter(catId),
                    wkt: effectiveWkt,
                    wktBufferMeters: Int(wktBufferMeters)
                ) ?? YBYolbilSearchRequest()
                print("[POI] SDK searchTyped çağrılıyor (poi filter=\(catId))...")
                DispatchQueue.global(qos: .userInitiated).async {
                    switch self?.performSDKCall({ service.searchTyped(request) }, endpoint: Constants.API.searchAdvancedEndpoint) ?? .failure(ServiceRequestError.noData) {
                    case .success(let response):
                        let parsed = self?.parseSearchResponse(response) ?? []
                        print("[POI] SDK yanıt parsed=\(parsed.count) items (ham response items)")
                        let items = parsed.filter {
                            $0.searchResultType?.caseInsensitiveCompare("poi") == .orderedSame &&
                                $0.hasValidCoordinates
                        }
                        print("[POI] Filter sonrası (poi + valid coords)=\(items.count)")
                        completion(.success(items))
                    case .failure(let error):
                        print("[POI] SDK searchTyped hata: \(error.localizedDescription)")
                        completion(.failure(error))
                    }
                }

            case .failure(let error):
                print("[POI] createSearchService hata: \(error.localizedDescription)")
                completion(.failure(error))
            }
        }
    }

    func getDetail(
        item: SearchResult,
        latitude: Double?,
        longitude: Double?,
        completion: @escaping (Result<GatewaySearchDetail?, Error>) -> Void
    ) {
        // Android (31afab12): detay isteği aramanın tId'siyle gider ve akışı kapatır.
        let transactionId = item.searchTransactionId ?? SearchTransactions.standalone()
        Logger.log(
            "[SearchTx] istek türü=detay tId=\(transactionId) "
                + "kaynak=\(item.searchTransactionId == nil ? "TEK SEFERLİK (aramayla eşleşmedi)" : "aramayla AYNI") "
                + "sonuç=\"\(item.name)\"",
            level: .info
        )

        guard let resultId = item.searchResultId,
              let resultType = item.searchResultType,
              !resultType.isEmpty else {
            SearchTransactions.manager(.phone).complete(item.searchTransactionId)
            SearchTransactions.manager(.carPlay).complete(item.searchTransactionId)
            completion(.success(GatewaySearchDetail(
                item: item,
                rawResponseJSON: item.searchRawPayload,
                detailJSON: item.searchDetailPayload
            )))
            return
        }

        createSearchService { [weak self] result in
            switch result {
            case .success(let service):
                let request = self?.createGetRequest(
                    id: resultId,
                    type: resultType,
                    latitude: latitude,
                    longitude: longitude,
                    transactionId: transactionId
                ) ?? YBYolbilGetRequest()
                defer {
                    SearchTransactions.manager(.phone).complete(item.searchTransactionId)
                    SearchTransactions.manager(.carPlay).complete(item.searchTransactionId)
                }
                switch self?.performSDKCall({ service.getDetailTyped(request) }, endpoint: Constants.API.searchGetEndpoint) ?? .failure(ServiceRequestError.noData) {
                case .success(let response):
                    let detailed = self?.parseSearchResponse(response).first
                    let merged = detailed ?? item
                    completion(.success(GatewaySearchDetail(
                        item: merged,
                        rawResponseJSON: response?.getRawPayload().description(),
                        detailJSON: merged.searchDetailPayload
                    )))
                case .failure(let error):
                    completion(.failure(error))
                }

            case .failure(let error):
                completion(.failure(error))
            }
        }
    }

    func getMapPoiDetail(id: Int64, completion: @escaping (Result<MapPoiDetail?, Error>) -> Void) {
        guard id > 0 else {
            completion(.success(nil))
            return
        }
        createSearchService { [weak self] result in
            switch result {
            case .success(let service):
                guard let self else {
                    completion(.failure(ServiceRequestError.noData))
                    return
                }
                let request = self.createGetRequest(
                    id: id,
                    type: "poi",
                    latitude: nil,
                    longitude: nil,
                    transactionId: SearchTransactions.standalone()
                )
                DispatchQueue.global(qos: .userInitiated).async {
                    switch self.performSDKCall({ service.getDetailTyped(request) }, endpoint: Constants.API.searchGetEndpoint) {
                    case .success(let response):
                        guard let items = response?.getItems(), items.size() > 0,
                              let item = items.get(0),
                              var poi = self.parseMapPoi(item),
                              poi.basarId == id else {
                            completion(.success(nil))
                            return
                        }
                        poi.photoUrls = self.mapPoiPhotoUrls(item)
                        completion(.success(poi))
                    case .failure(let error):
                        completion(.failure(error))
                    }
                }
            case .failure(let error):
                completion(.failure(error))
            }
        }
    }

    private func parseMapPoi(_ item: YBYolbilSearchItem) -> MapPoiDetail? {
        guard item.getType().caseInsensitiveCompare("poi") == .orderedSame else { return nil }
        if item.getLongitude() == 0 && item.getLatitude() == 0 { return nil }

        let detail = item.getDetail()
        let poiDetail = detail?.getPoi()
        let poiId = poiDetail?.getId() ?? 0
        return MapPoiDetail(
            basarId: max(poiId > 0 ? poiId : item.getId(), 0),
            adi: item.getName().nilIfEmpty,
            kategori: poiDetail?.getSubCategoryName().nilIfEmpty,
            ustKategori: poiDetail?.getParentCategoryName().nilIfEmpty,
            lon: item.getLongitude(),
            lat: item.getLatitude(),
            il: detailNodeName(detail?.getProvince()),
            ilce: detailNodeName(detail?.getDistrict()),
            telefon: poiDetail?.getPhone().nilIfEmpty,
            web: poiDetail?.getWeb().nilIfEmpty,
            email: poiDetail?.getMail().nilIfEmpty,
            csbm: detailNodeName(detail?.getStreet()),
            mahalle: detailNodeName(detail?.getSuburb()) ?? detailNodeName(detail?.getNeighbourhood())
        )
    }

    private func mapPoiPhotoUrls(_ item: YBYolbilSearchItem) -> [String] {
        let payload = parseJSONObject(item.getDetail()?.getPoi()?.getRawPayload()?.description())
        guard let photos = payload["photos"] as? [Any] else { return [] }
        var urls: [String] = []
        for photo in photos {
            guard let url = ((photo as? [String: Any])?["photoUrl"] as? String)?
                .trimmingCharacters(in: .whitespacesAndNewlines),
                let scheme = MapPoiUri.scheme(url), ["https", "http"].contains(scheme),
                MapPoiUri.host(url)?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false,
                !urls.contains(url) else { continue }
            urls.append(url)
        }
        return urls
    }

    func deleteHistoryItem(_ item: SearchResult, completion: @escaping (Result<Bool, Error>) -> Void) {
        guard let resultId = item.searchResultId,
              let resultType = item.searchResultType,
              !resultType.isEmpty else {
            completion(.success(false))
            return
        }

        createSearchService { [weak self] result in
            switch result {
            case .success(let service):
                let request = YBYolbilDeleteHistoryRequest()!
                request.setUserId(self?.resolveUserId() ?? "")
                request.setType(resultType)
                request.setId(String(resultId))
                switch self?.performSDKCall({ service.deleteHistory(request) }, endpoint: Constants.API.searchDeleteHistoryEndpoint) ?? .failure(ServiceRequestError.noData) {
                case .success:
                    completion(.success(true))
                case .failure(let error):
                    completion(.failure(error))
                }

            case .failure(let error):
                completion(.failure(error))
            }
        }
    }

    func reverseGeocode(
        longitude: Double,
        latitude: Double,
        withGeometry: Bool = true,
        bufferMeters: Double? = nil,
        forceToFocusEntrance: Bool = false,
        completion: @escaping (Result<GatewayReverseGeocodeDetail?, Error>) -> Void
    ) {
        createSearchService { [weak self] result in
            switch result {
            case .success(let service):
                let request = YBYolbilReverseGeocodeRequest()!
                request.setLongitude(longitude)
                request.setLatitude(latitude)
                request.setWithGeometry(withGeometry)
                request.setForceToFocusEntrance(forceToFocusEntrance)
                request.setLanguage(self?.resolveLanguage() ?? "tr")
                request.setUserId(self?.resolveUserId() ?? "")
                request.setTransactionId(UUID().uuidString)
                request.setDeviceId(self?.resolveDeviceId() ?? "")
                if let bufferMeters {
                    request.setBuffer(bufferMeters)
                }

                switch self?.performSDKCall({ service.reverseGeocodeTyped(request) }, endpoint: Constants.API.searchReverseGeocodeEndpoint) ?? .failure(ServiceRequestError.noData) {
                case .success(let response):
                    let parsed = self?.parseReverseGeocodeResponse(response, longitude: longitude, latitude: latitude)
                    completion(.success(parsed))
                case .failure(let error):
                    completion(.failure(error))
                }

            case .failure(let error):
                completion(.failure(error))
            }
        }
    }

    private func createSearchService(completion: @escaping (Result<YBYolbilSearchService, Error>) -> Void) {
        guard let tokenManager = GatewayAuthConfigurator.configure() else {
            completion(.failure(ServiceRequestError.noData))
            return
        }
        guard let service = YBYolbilSearchService(gatewayBaseURL: Constants.API.searchGatewayBaseURL) else {
            CrashlyticsReporter.recordNonFatal(
                "Gateway search service could not be created.",
                endpointName: "search_service_init"
            )
            Logger.log("GatewaySearchService: YBYolbilSearchService başlatılamadı.", level: .warning)
            completion(.failure(ServiceRequestError.noData))
            return
        }

        service.setTokenManager(tokenManager)
        service.setSearchEndpoint(Constants.API.searchEndpoint)
        service.setAdvancedSearchEndpoint(Constants.API.searchAdvancedEndpoint)
        service.setGetEndpoint(Constants.API.searchGetEndpoint)
        service.setCategoriesEndpoint(Constants.API.searchCategoriesEndpoint)
        service.setBrandsEndpoint(Constants.API.searchBrandsEndpoint)
        service.setAttributesEndpoint(Constants.API.searchAttributesEndpoint)
        service.setReverseGeocodeEndpoint(Constants.API.searchReverseGeocodeEndpoint)
        if !Constants.API.searchDeleteHistoryEndpoint.isEmpty {
            service.setDeleteHistoryEndpoint(Constants.API.searchDeleteHistoryEndpoint)
        }
        service.setDefaultRequestContext(defaultRequestContext())
        completion(.success(service))
    }

    private func createSearchRequest(
        query: String,
        searchType: String,
        useAdvancedSearch: Bool,
        detail: Bool,
        latitude: Double?,
        longitude: Double?,
        maxSize: Int,
        filter: YBVariant? = nil,
        wkt: String? = nil,
        wktBufferMeters: Int? = 10_000,
        transactionId: String? = nil
    ) -> YBYolbilSearchRequest {
        let request = YBYolbilSearchRequest()!
        request.setQuery(query)
        request.setSearchType(searchType)
        request.setMaxSize(Int32(max(1, min(maxSize, 100))))
        request.setLanguage(resolveLanguage())
        request.setDetail(detail)
        request.setUseAdvancedSearch(useAdvancedSearch)
        request.setUserId(resolveUserId())
        request.setTransactionId(transactionId ?? SearchTransactions.standalone())
        request.setDeviceId(resolveDeviceId())
        if let longitude {
            request.setUserLongitude(longitude)
        }
        if let latitude {
            request.setUserLatitude(latitude)
        }
        if let filter {
            request.setFilter(filter)
        }
        if let wkt = nonBlankWkt(wkt) {
            request.setWKT(wkt)
            if searchType == "poi" && !wkt.uppercased().hasPrefix("POINT") {
                request.setWKTMode("FILTER")
            }
            if let wktBufferMeters, wktBufferMeters > 0 {
                request.setWKTBuffer(Int32(wktBufferMeters))
            }
        }
        return request
    }

    private func createGetRequest(
        id: Int64,
        type: String,
        latitude: Double?,
        longitude: Double?,
        transactionId: String? = nil
    ) -> YBYolbilGetRequest {
        let request = YBYolbilGetRequest()!
        request.setId(id)
        request.setType(type)
        request.setLanguage(resolveLanguage())
        request.setWithGeometry(true)
        request.setUserId(resolveUserId())
        request.setTransactionId(transactionId ?? SearchTransactions.standalone())
        request.setDeviceId(resolveDeviceId())
        if let longitude {
            request.setUserLongitude(longitude)
        }
        if let latitude {
            request.setUserLatitude(latitude)
        }
        return request
    }

    private func parseSearchResponse(
        _ response: YBYolbilSearchResponse?,
        transactionId: String? = nil
    ) -> [SearchResult] {
        guard let response else { return [] }
        let items = response.getItems()
        let count = Int(items?.size() ?? 0)
        var results: [SearchResult] = []
        results.reserveCapacity(count)

        for index in 0..<count {
            guard let item = items?.get(Int32(index)) else { continue }
            var result = parseSearchItem(item)
            result.searchTransactionId = transactionId
            results.append(result)
        }

        if let transactionId {
            Logger.log(
                "[SearchTx] yanıt tId=\(transactionId) sonuçSayısı=\(results.count) (hepsi bu tId ile etiketlendi)",
                level: .info
            )
        }
        return results
    }

    private func parseSearchItem(_ item: YBYolbilSearchItem) -> SearchResult {
        let rawPayload = item.getRawPayload().description()
        let detailPayload = item.getDetail()?.getRawPayload().description()
        let payload = parseJSONObject(rawPayload)
        let detail = parseJSONObject(detailPayload)

        let provinceName = detailNodeName(item.getDetail()?.getProvince()) ?? stringValue(payload, keys: ["il", "province", "provinceName"])
        let districtName = detailNodeName(item.getDetail()?.getDistrict()) ?? stringValue(payload, keys: ["ilce", "district", "districtName"])
        let neighbourhoodName = detailNodeName(item.getDetail()?.getNeighbourhood()) ?? stringValue(payload, keys: ["mahalle", "neighbourhood", "neighborhood"])
        let streetName = detailNodeName(item.getDetail()?.getStreet()) ?? stringValue(payload, keys: ["csb", "street", "suburb"])
        let resultSource = item.getSource().nilIfEmpty ?? stringValue(payload, keys: ["source"])
        let resultType = item.getType().nilIfEmpty ?? stringValue(payload, keys: ["tip", "type"])
        let isPoiLikeResult =
            resultType?.caseInsensitiveCompare("poi") == .orderedSame ||
            resultType?.caseInsensitiveCompare("brand") == .orderedSame ||
            resultSource?.caseInsensitiveCompare("brand") == .orderedSame ||
            resultSource?.caseInsensitiveCompare("category") == .orderedSame ||
            resultType?.caseInsensitiveCompare("category") == .orderedSame
        let poiName = isPoiLikeResult
            ? (item.getDetail()?.getPoi()?.getName().nilIfEmpty ?? stringValue(payload, keys: ["poiadi", "name"]))
            : nil
        let buildingNo = stringValue(payload, keys: ["buildingNO", "buildingNo", "kapino", "kapiNo"])
        let rawAddress = item.getAddress().nilIfEmpty ?? stringValue(payload, keys: ["adres", "address"])
        let sdkPoi = item.getDetail()?.getPoi()
        let webSite = sdkPoi?.getWeb().nilIfEmpty
            ?? stringValue(payload, keys: ["WEB", "web", "website"])
            ?? stringValue(detail, keys: ["WEB", "web", "website"])
        let phoneNumber = sdkPoi?.getPhone().nilIfEmpty
            ?? stringValue(payload, keys: ["TELEFON", "telefon", "phone"])
            ?? stringValue(detail, keys: ["TELEFON", "telefon", "phone"])
        let itemType = resultType

        let displayName = SearchResultDisplay.title(
            poiadi: poiName,
            adres: rawAddress,
            mahalle: neighbourhoodName,
            csb: streetName
        )
        let subtitle = SearchResultDisplay.subtitle(
            mahalle: neighbourhoodName,
            csb: streetName,
            buildingNO: buildingNo,
            ilce: districtName,
            il: provinceName,
            hasValidCoordinates: item.getLatitude() != 0 && item.getLongitude() != 0
        )

        return SearchResult(
            name: displayName,
            address: subtitle,
            coordinate: CLLocationCoordinate2D(latitude: item.getLatitude(), longitude: item.getLongitude()),
            distance: item.getDistance() > 0 ? item.getDistance() : nil,
            type: itemType,
            mahalle: neighbourhoodName,
            ilce: districtName,
            il: provinceName,
            csb: streetName,
            poiadi: poiName,
            buildingNO: buildingNo,
            phone: phoneNumber,
            website: webSite,
            code: item.getCode().nilIfEmpty,
            rawAddress: rawAddress,
            searchResultId: item.getId(),
            searchResultType: resultType,
            searchSource: resultSource,
            searchIsUserData: item.isUserData(),
            searchHistoryDate: item.getSearchHistoryDate().nilIfEmpty,
            searchPoiBrandId: brandId(item, payload: payload, detail: detail),
            searchBrandIds: item.getBrandIds()?.positiveInt64Array() ?? [],
            searchPoiSubCategoryId: subCategoryId(item, payload: payload, detail: detail),
            searchPoiSubCategoryIds: item.getPoiSubCatId()?.positiveInt64Array(),
            searchWkt: item.getWkt().nilIfEmpty,
            searchRawPayload: rawPayload?.nilIfEmpty,
            searchDetailPayload: detailPayload?.nilIfEmpty
        )
    }

    private func brandId(_ item: YBYolbilSearchItem, payload: [String: Any], detail: [String: Any]) -> Int64? {
        let fromDetail = item.getDetail()?.getPoi()?.getBrandId() ?? 0
        if fromDetail > 0 {
            return fromDetail
        }
        return int64Value(payload, keys: ["searchPoiBrandId", "poiBrandId", "brandId"]) ??
            int64Value(detail, keys: ["poiBrandId", "brandId"])
    }

    private func subCategoryId(_ item: YBYolbilSearchItem, payload: [String: Any], detail: [String: Any]) -> Int64? {
        let fromDetail = item.getDetail()?.getPoi()?.getSubCategoryId() ?? 0
        if fromDetail > 0 {
            return fromDetail
        }
        return int64Value(payload, keys: ["searchPoiSubCategoryId", "poiSubCategoryId", "subCategoryId"]) ??
            int64Value(detail, keys: ["poiSubCategoryId", "subCategoryId"])
    }

    private func detailNodeName(_ node: YBYolbilSearchDetailNode?) -> String? {
        node?.getName().nilIfEmpty
    }

    private func parseJSONObject(_ json: String?) -> [String: Any] {
        guard let json, let data = json.data(using: .utf8) else { return [:] }
        return (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
    }

    private func stringValue(_ object: [String: Any], keys: [String]) -> String? {
        for key in keys {
            if let value = object[key] as? String, !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                return value
            }
            if let value = object.firstCaseInsensitiveValue(for: key) as? String,
               !value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                return value
            }
        }
        return nil
    }

    private func int64Value(_ object: [String: Any], keys: [String]) -> Int64? {
        for key in keys {
            if let value = object[key] as? NSNumber {
                return value.int64Value
            }
            if let value = object.firstCaseInsensitiveValue(for: key) as? NSNumber {
                return value.int64Value
            }
            if let value = object[key] as? String, let parsed = Int64(value) {
                return parsed
            }
            if let value = object.firstCaseInsensitiveValue(for: key) as? String, let parsed = Int64(value) {
                return parsed
            }
        }
        return nil
    }

    private func defaultRequestContext() -> YBVariant {
        let builder = YBVariantObjectBuilder()
        builder?.setString("lng", str: resolveLanguage())
        builder?.setString("uId", str: resolveUserId())
        builder?.setString("tId", str: UUID().uuidString)
        builder?.setString("dId", str: resolveDeviceId())
        return builder?.buildVariant() ?? YBVariant()
    }


    private func buildStringListFilter(key: String, values: [String], attributes: [PoiAttributeFilter] = []) -> YBVariant {
        var entries = [key: values]
        for attribute in attributes {
            entries[attribute.key, default: []].append(contentsOf: attribute.values)
        }
        let filterBuilder = YBVariantObjectBuilder()
        for (key, values) in entries {
            let array = YBVariantArrayBuilder()
            values.forEach { array?.add($0) }
            if let value = array?.buildVariant() {
                filterBuilder?.setVariant(key, var: value)
            }
        }
        return filterBuilder?.buildVariant() ?? YBVariant()
    }

    private static func cachedPoiResults(for key: String) -> [SearchResult]? {
        poiCacheLock.lock()
        defer { poiCacheLock.unlock() }
        guard let entry = poiCache[key] else { return nil }
        guard Date().timeIntervalSince(entry.createdAt) <= poiCacheLifetime else {
            poiCache.removeValue(forKey: key)
            return nil
        }
        return entry.results
    }

    private static func storePoiResults(_ results: [SearchResult], for key: String) {
        poiCacheLock.lock()
        poiCache[key] = PoiCacheEntry(createdAt: Date(), results: results)
        poiCacheLock.unlock()
    }

    private func buildSubCategoryFilter(_ catId: String) -> YBVariant {
        let categoryArrayBuilder = YBVariantArrayBuilder()
        categoryArrayBuilder?.add(catId)

        let filterBuilder = YBVariantObjectBuilder()
        if let categoryArray = categoryArrayBuilder?.buildVariant() {
            filterBuilder?.setVariant("poiSubCatId", var: categoryArray)
        }
        return filterBuilder?.buildVariant() ?? YBVariant()
    }

    private func buildPointWkt(longitude: Double?, latitude: Double?) -> String? {
        guard let longitude, let latitude else { return nil }
        return "POINT (\(longitude) \(latitude))"
    }

    private func nonBlankWkt(_ wkt: String?) -> String? {
        guard let wkt,
              !wkt.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return nil
        }
        return wkt
    }

    private func resolveLanguage() -> String {
        // TODO: Gateway API şu an 'tr' dışındaki dilleri (örn. 'en') 400 Bad Request hatasıyla reddediyor. Sunucu tarafında çoklu dil desteği açılana kadar geçici olarak 'tr' zorlanmaktadır.
        return Constants.API.searchDefaultLanguage
    }

    private func resolveUserId() -> String {
        let key = "search_gateway_user_id"
        if let existing = userDefaults.string(forKey: key), !existing.isEmpty {
            return existing
        }
        let newValue = UUID().uuidString
        userDefaults.set(newValue, forKey: key)
        return newValue
    }

    private func resolveDeviceId() -> String {
        UIDevice.current.identifierForVendor?.uuidString ?? resolveUserId()
    }

    private func performSDKCall<T>(_ block: @escaping () -> T?, endpoint: String) -> Result<T?, Error> {
        sdkExecutor.run(block, endpointName: endpoint)
    }

    // MARK: - Reverse Geocode Parsing

    private func parseReverseGeocodeResponse(
        _ response: YBYolbilReverseGeocodeResponse?,
        longitude: Double,
        latitude: Double
    ) -> GatewayReverseGeocodeDetail? {
        guard let response else { return nil }
        let items = response.getItems()
        guard let items, items.size() > 0, let firstItem = items.get(0) else { return nil }
        let dto = parseReverseGeocodeItem(firstItem)
        return GatewayReverseGeocodeDetail(
            item: dto,
            rawResponseJSON: response.getRawPayload().description(),
            detailJSON: firstItem.getDetail()?.description()
        )
    }

    private func parseReverseGeocodeItem(_ item: YBYolbilReverseGeocodeItem) -> SearchResult {
        let detailValue = item.getDetail()
        let isObjectDetail = detailValue?.getType() == YBVariantType.VARIANT_TYPE_OBJECT
        let detail: YBVariant? = isObjectDetail ? detailValue : nil

        let countryName = detail?.readChildName("country")
        let provinceName = detail?.readChildName("province") ?? detail?.readChildName("state")
        let districtName = detail?.readChildName("district")
        let neighbourhoodName = detail?.readChildName("neighbourhood")
        let suburbName = detail?.readChildName("suburb")
        let streetName = detail?.readChildName("street")
        let buildingName = detail?.readChildName("buildingNumber")
        let houseNumberName = detail?.readChildName("houseNumber")
        let landUseName = detail?.readNestedString(objectKey: "landUse", fieldKey: "name")
        let poiId = detail?.readNestedLong(objectKey: "poi", fieldKey: "id") ?? 0
        let suburbPostalCode = detail?.readNestedString(objectKey: "suburb", fieldKey: "postalCode")
        let neighbourhoodPostalCode = detail?.readNestedString(objectKey: "neighbourhood", fieldKey: "postalCode")

        let resultType = item.getType().nilIfEmpty
        let resultName = item.getName().nilIfEmpty
        let resultAddress = item.getAddress().nilIfEmpty
        let resultSource = item.getSource().nilIfEmpty

        let roadLine = [streetName, buildingName ?? houseNumberName]
            .compactMap { $0 }
            .joined(separator: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .nilIfEmpty

        let addressText = resultAddress
            ?? [roadLine, neighbourhoodName ?? suburbName, districtName, provinceName]
                .compactMap { $0 }
                .joined(separator: " ")
                .trimmingCharacters(in: .whitespacesAndNewlines)
                .nilIfEmpty
            ?? resultName

        let isPoi = resultType?.caseInsensitiveCompare("poi") == .orderedSame
        let isLandUse = resultType?.caseInsensitiveCompare("landUse") == .orderedSame
        let poiadi = isPoi ? resultName : (isLandUse ? landUseName : nil)

        let displayName = addressText ?? String(format: "Hedef (%.4f, %.4f)", item.getLatitude(), item.getLongitude())
        let subtitle = SearchResultDisplay.subtitle(
            mahalle: suburbName ?? neighbourhoodName,
            csb: streetName,
            buildingNO: houseNumberName ?? buildingName,
            ilce: districtName,
            il: provinceName,
            hasValidCoordinates: item.getLatitude() != 0 && item.getLongitude() != 0
        )

        return SearchResult(
            name: displayName,
            address: subtitle,
            coordinate: CLLocationCoordinate2D(latitude: item.getLatitude(), longitude: item.getLongitude()),
            distance: nil,
            type: resultType?.legacyTip,
            mahalle: suburbName ?? neighbourhoodName,
            ilce: districtName,
            il: provinceName,
            csb: streetName,
            poiadi: poiadi,
            buildingNO: houseNumberName ?? buildingName,
            code: nil,
            rawAddress: addressText,
            searchResultId: item.getId(),
            searchResultType: resultType,
            searchSource: resultSource,
            searchIsUserData: item.isUserData(),
            searchWkt: item.getWkt().nilIfEmpty,
            searchRawPayload: item.getRawPayload().description(),
            searchDetailPayload: detail?.description()
        )
    }

}

private enum SearchResultDisplay {
    static func title(poiadi: String?, adres: String?, mahalle: String?, csb: String?) -> String {
        if let poiadi = poiadi?.nilIfEmpty {
            return poiadi
        }
        if let adres = adres?.nilIfEmpty {
            return adres
        }

        let combined = [mahalle, csb]
            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        return combined.isEmpty ? "Adres" : combined
    }

    static func subtitle(
        mahalle: String?,
        csb: String?,
        buildingNO: String?,
        ilce: String?,
        il: String?,
        hasValidCoordinates: Bool
    ) -> String {
        var parts: [String] = []

        if let mahalle = mahalle?.nilIfEmpty {
            parts.append(mahalle)
        }

        var streetPart = csb?.nilIfEmpty ?? ""
        if let buildingNO = buildingNO?.nilIfEmpty {
            streetPart = streetPart.isEmpty ? "No: \(buildingNO)" : "\(streetPart) No: \(buildingNO)"
        }
        if !streetPart.isEmpty {
            parts.append(streetPart)
        }

        if let ilce = ilce?.nilIfEmpty {
            parts.append(ilce)
        }
        if let il = il?.nilIfEmpty {
            parts.append(il)
        }

        var subtitle = parts.joined(separator: ", ")
        if !hasValidCoordinates {
            subtitle = subtitle.isEmpty ? "Konum yok" : "\(subtitle) • Konum yok"
        }
        return subtitle.isEmpty ? " " : subtitle
    }
}

private extension String {
    var nilIfEmpty: String? {
        let trimmed = trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    var legacyTip: String {
        switch lowercased() {
        case "province": return "Province"
        case "district": return "District"
        case "suburb", "neighbourhood", "neighbor": return "Neighbor"
        case "street": return "Y"
        case "poi": return "P"
        case "town": return "Town"
        default: return self
        }
    }
}

private extension YBVariant {
    func positiveInt64Array() -> [Int64] {
        guard getType() == YBVariantType.VARIANT_TYPE_ARRAY else { return [] }

        var values: [Int64] = []
        var seen = Set<Int64>()
        for index in 0..<getArraySize() {
            guard let element = getArrayElement(index) else { continue }
            let value: Int64?
            switch element.getType() {
            case YBVariantType.VARIANT_TYPE_INTEGER:
                value = element.getLong()
            case YBVariantType.VARIANT_TYPE_DOUBLE:
                value = Int64(exactly: element.getDouble())
            case YBVariantType.VARIANT_TYPE_STRING:
                value = Int64(element.getString())
            default:
                value = nil
            }
            if let value, value > 0, seen.insert(value).inserted {
                values.append(value)
            }
        }
        return values
    }

    func readChildName(_ key: String) -> String? {
        readNestedString(objectKey: key, fieldKey: "name")
    }

    func readNestedString(objectKey: String, fieldKey: String) -> String? {
        guard getType() == YBVariantType.VARIANT_TYPE_OBJECT, containsObjectKey(objectKey) else { return nil }
        let nested = getObjectElement(objectKey)
        guard nested?.getType() == YBVariantType.VARIANT_TYPE_OBJECT else { return nil }
        let value = nested?.getObjectElement(fieldKey)
        guard value?.getType() == YBVariantType.VARIANT_TYPE_STRING else { return nil }
        let str = value?.getString()
        return str?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
    }

    func readNestedLong(objectKey: String, fieldKey: String) -> Int64? {
        guard getType() == YBVariantType.VARIANT_TYPE_OBJECT, containsObjectKey(objectKey) else { return nil }
        let nested = getObjectElement(objectKey)
        guard nested?.getType() == YBVariantType.VARIANT_TYPE_OBJECT else { return nil }
        let value = nested?.getObjectElement(fieldKey)
        guard let type = value?.getType() else { return nil }
        switch type {
        case YBVariantType.VARIANT_TYPE_INTEGER:
            return value?.getLong()
        case YBVariantType.VARIANT_TYPE_DOUBLE:
            return Int64(value?.getDouble() ?? 0)
        default:
            return nil
        }
    }
}

private extension Dictionary where Key == String, Value == Any {
    func firstCaseInsensitiveValue(for key: String) -> Any? {
        first { $0.key.caseInsensitiveCompare(key) == .orderedSame }?.value
    }
}
