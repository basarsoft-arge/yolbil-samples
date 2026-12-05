//
//  CarPlayFavoritesViewModel.swift
//  Yolbil Navigasyon
//
//  Provides data for the CarPlay favorites list
//

import Foundation

/// ViewModel responsible for exposing favorite locations to CarPlay UI
class CarPlayFavoritesViewModel {
    
    private let searchService = SearchService()
    
    /// Returns stored favorite locations (synced from the phone app)
    func loadFavorites() -> [SearchResult] {
        return searchService.getFavorites()
    }

    func loadHomeFavorite() -> SearchResult? {
        return searchService.getHomeFavorite()
    }

    func loadWorkFavorite() -> SearchResult? {
        return searchService.getWorkFavorite()
    }
}

