//
//  CarPlayPOICategoryViewController.swift
//  Yolbil Navigasyon
//
//  View Controller for CarPlay POI category selection
//

import CarPlay
import UIKit
import CoreLocation

/// View Controller for displaying POI categories in CarPlay
class CarPlayPOICategoryViewController: NSObject {
    
    // MARK: - Properties
    
    private var interfaceController: CPInterfaceController?
    private let searchService = SearchService()
    private let locationManager = LocationManager.shared
    
    // MARK: - Public Methods
    
    func createCategoryTemplate(interfaceController: CPInterfaceController) -> CPListTemplate {
        self.interfaceController = interfaceController
        
        // Create list items for each category
        let categoryItems = POICategory.allCases.map { category -> CPListItem in
            let item = CPListItem(
                text: category.displayName,
                detailText: nil,
                image: UIImage.categoryIcon(named: category.iconName, pointSize: 20)
            )
            item.userInfo = category
            item.handler = { [weak self] _, completion in
                self?.showPOIResults(for: category, completion: completion)
            }
            return item
        }
        
        let section = CPListSection(items: categoryItems)
        let template = CPListTemplate(title: String(localized: "POI Ara", bundle: LanguageChangeHelper.bundle), sections: [section])
        
        return template
    }
    
    // MARK: - Private Methods
    
    private func showPOIResults(for category: POICategory, completion: @escaping () -> Void) {
        guard let currentLocation = locationManager.currentLocation?.coordinate else {
            print("CarPlayPOICategory: No current location available")
            completion()
            return
        }
        
        // Show loading state
        let loadingItem = CPListItem(text: String(localized: "Aranıyor...", bundle: LanguageChangeHelper.bundle), detailText: category.displayName)
        loadingItem.isEnabled = false
        let loadingSection = CPListSection(items: [loadingItem])
        let loadingTemplate = CPListTemplate(title: category.displayName, sections: [loadingSection])
        loadingTemplate.delegate = self
        
        interfaceController?.pushTemplate(loadingTemplate, animated: true) { [weak self] success, error in
            if let error = error {
                print("CarPlayPOICategory: Error pushing loading template: \(error)")
            }
            
            
            // Perform POI search using catId (new method)
            self?.searchService.fetchPoiResults(
                catId: category.catId,
                query: category.rawValue,
                near: currentLocation,
                viewportWkt: CarPlayMapViewModel.active?.buildViewportSearchWkt()
            ) { [weak self] result in
                DispatchQueue.main.async {
                    switch result {
                    case .success(let results):
                        self?.updateResultsTemplate(
                            for: category,
                            results: results,
                            loadingTemplate: loadingTemplate
                        )
                    case .failure(let error):
                        print("CarPlayPOICategory: Search error: \(error.localizedDescription)")
                        self?.showErrorState(for: category, loadingTemplate: loadingTemplate)
                    }
                }
            }
            
            completion()
        }
    }
    
    private func updateResultsTemplate(for category: POICategory, results: [SearchResult], loadingTemplate: CPListTemplate) {
        // Sort results by distance
        let sortedResults = results.sorted { ($0.distance ?? .infinity) < ($1.distance ?? .infinity) }
        
        if sortedResults.isEmpty {
            let emptyItem = CPListItem(
                text: String(localized: "Sonuç bulunamadı", bundle: LanguageChangeHelper.bundle),
                detailText: String(localized: "Yakınınızda \(category.displayName) bulunamadı", bundle: LanguageChangeHelper.bundle)
            )
            emptyItem.isEnabled = false
            let section = CPListSection(items: [emptyItem])
            loadingTemplate.updateSections([section])
            return
        }
        
        // Create list items from results (max 12 for CarPlay)
        let resultItems = sortedResults.prefix(12).map { result -> CPListItem in
            let distanceText = formatDistance(result.distance)
            let item = CPListItem(
                text: result.name,
                detailText: "\(result.address ?? "") • \(distanceText)",
                image: UIImage.categoryIcon(named: category.iconName, pointSize: 16)
            )
            item.userInfo = result
            item.handler = { [weak self] _, completion in
                self?.startNavigation(to: result, completion: completion)
            }
            return item
        }
        
        let section = CPListSection(items: Array(resultItems))
        loadingTemplate.updateSections([section])
    }
    
    private func showErrorState(for category: POICategory, loadingTemplate: CPListTemplate) {
        let errorItem = CPListItem(
            text: String(localized: "Arama başarısız", bundle: LanguageChangeHelper.bundle),
            detailText: String(localized: "Lütfen tekrar deneyin", bundle: LanguageChangeHelper.bundle)
        )
        errorItem.isEnabled = false
        let section = CPListSection(items: [errorItem])
        loadingTemplate.updateSections([section])
    }
    
    private func startNavigation(to result: SearchResult, completion: @escaping () -> Void) {
        guard let interfaceController else {
            completion()
            return
        }

        CarPlayNavigationCoordinator.startNavigation(
            to: result,
            interfaceController: interfaceController
        ) {
            completion()
        }
    }
    
    private func formatDistance(_ meters: Double?) -> String {
        guard let meters = meters else { return "" }
        if meters < 1000 {
            return String(format: "%.0f m", meters)
        } else {
            return String(format: "%.1f km", meters / 1000)
        }
    }
}

// MARK: - CPListTemplateDelegate

extension CarPlayPOICategoryViewController: CPListTemplateDelegate {
    func listTemplate(_ listTemplate: CPListTemplate, didSelect item: CPListItem, completionHandler: @escaping () -> Void) {
        // Handle selection - already handled by item.handler
        completionHandler()
    }
}
