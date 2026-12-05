//
//  FavoritesViewModel.swift
//  Yolbil Navigasyon
//
//  Manages favorite locations on the iPhone app
//

import Foundation
import CoreLocation

/// ViewModel to manage favorite locations for the phone UI
class FavoritesViewModel: ObservableObject {
    
    @Published private(set) var homeFavorite: SearchResult?
    @Published private(set) var workFavorite: SearchResult?
    @Published private(set) var favorites: [SearchResult] = []
    @Published var infoMessage: String?
    
    private let searchService = SearchService()
    
    init() {
        refreshData()
    }
    
    /// Reloads favorites and recent searches from persistent storage
    func refreshData() {
        homeFavorite = searchService.getHomeFavorite()
        workFavorite = searchService.getWorkFavorite()
        favorites = searchService.getFavorites()
    }
    
    /// Removes a favorite entry
    func removeFavorite(_ result: SearchResult, kind: FavoriteStorageKind = .regular) {
        searchService.removeFavorite(result, kind: kind)
        refreshData()
    }
    
    /// Removes rows using SwiftUI's onDelete
    func removeFavorite(at offsets: IndexSet) {
        for index in offsets {
            guard favorites.indices.contains(index) else { continue }
            let favorite = favorites[index]
            searchService.removeFavorite(favorite, kind: .regular)
        }
        refreshData()
    }
    
}

