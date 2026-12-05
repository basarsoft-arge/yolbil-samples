//
//  CarPlaySearchViewModel.swift
//  Yolbil Navigasyon
//

import Foundation
import CoreLocation
import CarPlay

final class CarPlaySearchViewModel: ObservableObject {

    @Published private(set) var searchResults: [SearchResult] = []
    @Published private(set) var searchHistory: [SearchResult] = []
    @Published private(set) var brandLocationResults: [SearchResult] = []
    @Published private(set) var isSearching: Bool = false
    @Published var searchError: String?
    @Published private(set) var isShowingBrandLocations: Bool = false

    private let gatewaySearchService = GatewaySearchService()
    private let searchService = SearchService()
    private let locationManager = LocationManager.shared
    private var loadCollectionPage: ((Int, @escaping ([CPListItem]) -> Void) -> Void)?
    private var collectionPageID: UUID?
    private var currentSearchText: String = ""
    private var searchTask: DispatchWorkItem?
    /// CarPlay, X'e basılınca kapanmadan önce boş metinle tekrar sonuç istiyor;
    /// ağ yanıtı kapanış animasyonunun ortasına denk gelip listeyi yeniden çizmesin.
    private(set) var historyItems: [CPListItem]?

    func performSearch(query: String, completion: @escaping ([CPListItem]) -> Void) {
        searchTask?.cancel()
        currentSearchText = query
        isShowingBrandLocations = false
        collectionPageID = nil
        loadCollectionPage = nil

        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            SearchTransactions.clearActive(.carPlay)
            if let historyItems {
                completion(historyItems)
                return
            }
            loadHistory(completion: completion)
            return
        }
        guard trimmed.count >= 2 else {
            searchResults = []
            isSearching = false
            completion([])
            return
        }

        let task = DispatchWorkItem { [weak self] in
            guard let self else {
                completion([])
                return
            }

            self.isSearching = true
            let currentLocation = self.locationManager.currentLocation?.coordinate
            self.gatewaySearchService.search(
                query: trimmed,
                latitude: currentLocation?.latitude,
                longitude: currentLocation?.longitude,
                wkt: CarPlayMapViewModel.active?.buildViewportSearchWkt(),
                transactionScope: .carPlay
            ) { [weak self] result in
                DispatchQueue.main.async {
                    guard let self else {
                        completion([])
                        return
                    }

                    self.isSearching = false
                    switch result {
                    case .success(let results):
                        self.searchResults = results
                        completion(self.convertToCPListItems(results))
                    case .failure(let error):
                        self.searchResults = []
                        self.searchError = error.localizedDescription
                        completion(self.makePlaceholderItems(title: String(localized: "Sonuç bulunamadı", bundle: LanguageChangeHelper.bundle), detail: error.localizedDescription))
                    }
                }
            }
        }

        searchTask = task
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.1, execute: task)
    }

    func loadHistory(completion: @escaping ([CPListItem]) -> Void) {
        isShowingBrandLocations = false
        collectionPageID = nil
        loadCollectionPage = nil
        let currentLocation = locationManager.currentLocation?.coordinate
        gatewaySearchService.getHistory(
            latitude: currentLocation?.latitude,
            longitude: currentLocation?.longitude
        ) { [weak self] result in
            DispatchQueue.main.async {
                guard let self else {
                    completion([])
                    return
                }

                let localHistory = self.searchService.getRecentSearches()
                switch result {
                case .success(let remoteHistory):
                    self.searchHistory = self.mergeHistory(localHistory: localHistory, remoteHistory: remoteHistory)
                case .failure:
                    self.searchHistory = localHistory
                }

                let items: [CPListItem]
                if self.searchHistory.isEmpty {
                    items = self.makePlaceholderItems(
                        title: String(localized: "Geçmiş arama yok", bundle: LanguageChangeHelper.bundle),
                        detail: String(localized: "Telefondan veya CarPlay aramasından bir konum seçin", bundle: LanguageChangeHelper.bundle)
                    )
                } else {
                    items = self.convertToCPListItems(self.searchHistory, limit: 15)
                }
                self.historyItems = items
                completion(items)
            }
        }
    }

    func resolveSearchResult(_ result: SearchResult, completion: @escaping (Result<SearchResult, Error>) -> Void) {
        if result.isSearchCollection {
            completion(.failure(ServiceRequestError.noData))
            return
        }

        let currentLocation = locationManager.currentLocation?.coordinate
        gatewaySearchService.getDetail(
            item: result,
            latitude: currentLocation?.latitude,
            longitude: currentLocation?.longitude
        ) { [weak self] detailResult in
            DispatchQueue.main.async {
                guard let self else { return }

                switch detailResult {
                case .success(let detail):
                    let resolved = detail?.item ?? result
                    if resolved.hasValidCoordinates {
                        self.searchService.saveRecentSearch(resolved)
                        completion(.success(resolved))
                    } else {
                        completion(.failure(ServiceRequestError.noData))
                    }

                case .failure(let error):
                    if result.hasValidCoordinates {
                        self.searchService.saveRecentSearch(result)
                        completion(.success(result))
                    } else {
                        completion(.failure(error))
                    }
                }
            }
        }
    }

    func selectBrandLocation(_ result: SearchResult, completion: @escaping (Result<SearchResult, Error>) -> Void) {
        isShowingBrandLocations = false
        collectionPageID = nil
        loadCollectionPage = nil
        brandLocationResults = []

        guard result.hasValidCoordinates else {
            completion(.failure(ServiceRequestError.noData))
            return
        }

        searchService.saveRecentSearch(result)
        completion(.success(result))
    }

    func loadBrandLocations(for result: SearchResult, completion: @escaping ([CPListItem]) -> Void) {
        let location = locationManager.currentLocation?.coordinate
        let transactionId = result.searchTransactionId ?? SearchTransactions.standalone()
        let pageID = UUID()
        collectionPageID = pageID
        isShowingBrandLocations = true
        brandLocationResults = []
        loadCollectionPage = { [weak self] offset, completion in
            guard let self else {
                completion([])
                return
            }
            isSearching = true
            gatewaySearchService.searchCollectionLocations(
                for: result,
                latitude: location?.latitude,
                longitude: location?.longitude,
                maxSize: 19,
                offset: offset,
                transactionId: transactionId
            ) { [weak self] response in
                DispatchQueue.main.async {
                    guard let self, self.collectionPageID == pageID else {
                        completion([])
                        return
                    }
                    self.isSearching = false
                    switch response {
                    case .success(let page):
                        self.brandLocationResults = page.items
                        var items = page.items.isEmpty ? [] : self.convertToCPListItems(page.items)
                        if let nextOffset = page.nextOffset {
                            items.append(self.makeCollectionPageItem(
                                title: String(localized: "Daha fazla göster", bundle: LanguageChangeHelper.bundle),
                                offset: nextOffset
                            ))
                        }
                        completion(items.isEmpty ? self.makePlaceholderItems(
                            title: String(localized: "Sonuç bulunamadı", bundle: LanguageChangeHelper.bundle),
                            detail: String(localized: "Bu arama için konum bulunamadı", bundle: LanguageChangeHelper.bundle)
                        ) : items)
                    case .failure(let error):
                        completion(self.makePlaceholderItems(
                            title: String(localized: "Arama başarısız", bundle: LanguageChangeHelper.bundle),
                            detail: error.localizedDescription
                        ) + [self.makeCollectionPageItem(
                            title: String(localized: "Tekrar dene", bundle: LanguageChangeHelper.bundle),
                            offset: offset
                        )])
                    }
                }
            }
        }
        loadMoreCollectionLocations(offset: 0, completion: completion)
    }

    func loadMoreCollectionLocations(offset: Int, completion: @escaping ([CPListItem]) -> Void) {
        guard let loadCollectionPage else {
            completion([])
            return
        }
        loadCollectionPage(offset, completion)
    }

    private func makeCollectionPageItem(title: String, offset: Int) -> CPListItem {
        let item = CPListItem(text: title, detailText: nil)
        item.userInfo = offset
        return item
    }

    private func convertToCPListItems(_ results: [SearchResult], limit: Int = 20) -> [CPListItem] {
        let items = results.prefix(limit).map { result -> CPListItem in
            let item = CPListItem(
                text: result.name.isEmpty ? "Adres" : result.name,
                detailText: buildDetailText(for: result),
                image: image(for: result)
            )
            item.userInfo = result
            return item
        }

        if items.isEmpty, !currentSearchText.isEmpty {
            return makePlaceholderItems(
                title: String(localized: "Sonuç bulunamadı: \(currentSearchText)", bundle: LanguageChangeHelper.bundle),
                detail: String(localized: "Örnek: Ankara, Kızılay veya sokak adı", bundle: LanguageChangeHelper.bundle)
            )
        }

        return Array(items)
    }

    private func buildDetailText(for result: SearchResult) -> String? {
        var parts: [String] = []

        if let address = result.address?.trimmingCharacters(in: .whitespacesAndNewlines), !address.isEmpty {
            parts.append(address)
        }

        var badges: [String] = []
        if !result.searchTypeLabel.isEmpty {
            badges.append(result.searchTypeLabel)
        }
        if let source = result.searchSourceLabel, !source.isEmpty {
            badges.append(source)
        }
        if let distance = result.distance, distance > 0 {
            badges.append(formatDistance(distance))
        }

        if !badges.isEmpty {
            parts.append(badges.joined(separator: " • "))
        }

        return parts.isEmpty ? nil : parts.joined(separator: " | ")
    }

    private func image(for result: SearchResult) -> UIImage? {
        let symbolName: String
        switch result.type {
        case "Province":
            symbolName = "building.2.fill"
        case "District":
            symbolName = "building.fill"
        case "Y":
            symbolName = "road.lanes"
        case "Neighbor":
            symbolName = "house.fill"
        case "Town":
            symbolName = "tree.fill"
        case "brand":
            symbolName = "tag.fill"
        default:
            symbolName = "mappin.circle.fill"
        }

        let config = UIImage.SymbolConfiguration(pointSize: 18, weight: .medium)
        return UIImage(systemName: symbolName, withConfiguration: config)
    }

    private func formatDistance(_ meters: Double) -> String {
        if meters < 1000 {
            return String(format: "%.0f m", meters)
        }
        return String(format: "%.1f km", meters / 1000)
    }

    private func makePlaceholderItems(title: String, detail: String) -> [CPListItem] {
        let placeholder = CPListItem(text: title, detailText: detail)
        placeholder.isEnabled = false
        return [placeholder]
    }

    private func mergeHistory(localHistory: [SearchResult], remoteHistory: [SearchResult]) -> [SearchResult] {
        var merged: [SearchResult] = []
        var seenKeys = Set<String>()

        for item in localHistory + remoteHistory {
            let key = historyIdentity(for: item)
            if seenKeys.insert(key).inserted {
                merged.append(item)
            }
        }

        return merged
    }

    private func historyIdentity(for item: SearchResult) -> String {
        if let resultId = item.searchResultId,
           let resultType = item.searchResultType,
           !resultType.isEmpty {
            return "\(resultType.lowercased())-\(resultId)"
        }

        let lat = String(format: "%.6f", item.coordinate.latitude)
        let lon = String(format: "%.6f", item.coordinate.longitude)
        return "\(item.name.lowercased())-\(lat)-\(lon)"
    }
}
