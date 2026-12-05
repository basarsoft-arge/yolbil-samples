//
//  CarPlayFavoritesViewController.swift
//  Yolbil Navigasyon
//
//  Presents the favorites list on CarPlay
//

import CarPlay
import Combine
import CoreLocation
import UIKit

/// CarPlay controller that displays favorite locations
class CarPlayFavoritesViewController: NSObject {

    private let viewModel = CarPlayFavoritesViewModel()
    private weak var interfaceController: CPInterfaceController?
    private weak var listTemplate: CPListTemplate?
    private var favorites: [SearchResult] = []
    private var homeFavorite: SearchResult?
    private var workFavorite: SearchResult?
    /// Shared cache, so durations are already known when the list is built.
    private let etaStore = FavoriteEtaStore.shared
    private var etaMinutes: [String: Int] = [:]
    private var etaSubscription: AnyCancellable?

    func createFavoritesTemplate(interfaceController: CPInterfaceController) -> CPListTemplate {
        self.interfaceController = interfaceController
        favorites = viewModel.loadFavorites()
        homeFavorite = viewModel.loadHomeFavorite()
        workFavorite = viewModel.loadWorkFavorite()
        // Cached durations are read up front so the list is never shown without them.
        etaMinutes = etaStore.minutes
        let template = CPListTemplate(title: String(localized: "Yerlerim", bundle: LanguageChangeHelper.bundle), sections: buildSections())
        template.delegate = self
        listTemplate = template
        observeEtaUpdates()
        etaStore.refresh()
        return template
    }

    // MARK: - ETA

    /// Keeps the rows in sync when a refresh finishes after the list was built.
    private func observeEtaUpdates() {
        etaSubscription = etaStore.$minutes
            .receive(on: DispatchQueue.main)
            .sink { [weak self] etaMap in
                guard let self, etaMap != self.etaMinutes else { return }
                self.etaMinutes = etaMap
                self.listTemplate?.updateSections(self.buildSections())
            }
    }

    // MARK: - Section Builders

    private func buildSections() -> [CPListSection] {
        return [createSavedPlacesSection(), createFavoritesSection()]
    }

    private func createSavedPlacesSection() -> CPListSection {
        return CPListSection(items: [
            createSavedPlaceItem(
                title: String(localized: "Ev", bundle: LanguageChangeHelper.bundle),
                favorite: homeFavorite,
                iconSystemName: "house.fill",
                emptyMessage: String(localized: "Ev konumunuzu telefon uygulamasından kaydedebilirsiniz.", bundle: LanguageChangeHelper.bundle)
            ),
            createSavedPlaceItem(
                title: String(localized: "İş", bundle: LanguageChangeHelper.bundle),
                favorite: workFavorite,
                iconSystemName: "briefcase.fill",
                emptyMessage: String(localized: "İş konumunuzu telefon uygulamasından kaydedebilirsiniz.", bundle: LanguageChangeHelper.bundle)
            )
        ])
    }

    private func createFavoritesSection() -> CPListSection {
        let items: [CPListItem]

        if favorites.isEmpty {
            let placeholder = CPListItem(
                text: String(localized: "Burası henüz boş", bundle: LanguageChangeHelper.bundle),
                detailText: String(localized: "Telefonunuzda Favoriler'e yer ekleyebilirsiniz", bundle: LanguageChangeHelper.bundle)
            )
            placeholder.userInfo = String(localized: "Telefonunuzda Favoriler'e yer ekleyebilirsiniz", bundle: LanguageChangeHelper.bundle)
            items = [placeholder]
        } else {
            items = favorites.map { createListItem(for: $0, iconSystemName: "bookmark.fill") }
        }

        return CPListSection(items: items, header: String(localized: "Favoriler", bundle: LanguageChangeHelper.bundle), sectionIndexTitle: nil)
    }

    private func createSavedPlaceItem(
        title: String,
        favorite: SearchResult?,
        iconSystemName: String,
        emptyMessage: String
    ) -> CPListItem {
        let detail = favorite.map { formattedDetailText(for: $0) } ?? String(localized: "Adresi telefonunuzda belirtin", bundle: LanguageChangeHelper.bundle)
        let item = CPListItem(text: title, detailText: detail, image: circleIcon(systemName: iconSystemName))
        if let favorite {
            item.userInfo = favorite
        } else {
            item.userInfo = emptyMessage
        }
        return item
    }

    private func presentAddOnPhoneAlert(message: String) {
        guard let interfaceController, interfaceController.presentedTemplate == nil else { return }
        let dismiss: CPAlertActionHandler = { [weak interfaceController] _ in
            interfaceController?.dismissTemplate(animated: true, completion: nil)
        }
        let understood: CPAlertAction
        if #available(iOS 16.0, *) {
            understood = CPAlertAction(title: String(localized: "Anladım", bundle: LanguageChangeHelper.bundle), color: .systemBlue, handler: dismiss)
        } else {
            understood = CPAlertAction(title: String(localized: "Anladım", bundle: LanguageChangeHelper.bundle), style: .default, handler: dismiss)
        }
        let alert = CPAlertTemplate(titleVariants: [message], actions: [understood])
        interfaceController.presentTemplate(alert, animated: true, completion: nil)
    }

    private func circleIcon(systemName: String) -> UIImage {
        let size = CPListItem.maximumImageSize
        return UIGraphicsImageRenderer(size: size).image { _ in
            UIColor.systemBlue.setFill()
            UIBezierPath(ovalIn: CGRect(origin: .zero, size: size)).fill()
            let config = UIImage.SymbolConfiguration(pointSize: size.height * 0.4, weight: .semibold)
            guard let symbol = UIImage(systemName: systemName, withConfiguration: config)?
                .withTintColor(.white, renderingMode: .alwaysOriginal) else { return }
            symbol.draw(at: CGPoint(
                x: (size.width - symbol.size.width) / 2,
                y: (size.height - symbol.size.height) / 2
            ))
        }
    }
    private func createListItem(for result: SearchResult, iconSystemName: String) -> CPListItem {
        let detail = formattedDetailText(for: result)
        let icon = UIImage(systemName: iconSystemName)
        let item = CPListItem(text: result.name, detailText: detail, image: icon)
        item.userInfo = result
        return item
    }

    private func formattedDetailText(for result: SearchResult) -> String? {
        var parts: [String] = []
        // Unreachable favorites have no entry, so the row simply shows no duration.
        if let minutes = etaMinutes[result.etaKey()] {
            parts.append(String(localized: "\(minutes) dk", bundle: LanguageChangeHelper.bundle))
        }
        if let address = result.address, !address.isEmpty {
            parts.append(address)
        } else {
            parts.append(String(format: "%.4f, %.4f", result.coordinate.latitude, result.coordinate.longitude))
        }
        return parts.joined(separator: " · ")
    }
}

// MARK: - CPListTemplateDelegate

extension CarPlayFavoritesViewController: CPListTemplateDelegate {
    func listTemplate(_ listTemplate: CPListTemplate, didSelect item: CPListItem, completionHandler: @escaping () -> Void) {
        if let message = item.userInfo as? String {
            presentAddOnPhoneAlert(message: message)
            completionHandler()
            return
        }

        guard let result = item.userInfo as? SearchResult,
              let interfaceController = interfaceController else {
            completionHandler()
            return
        }

        CarPlayNavigationCoordinator.startNavigation(
            to: result,
            interfaceController: interfaceController
        ) {
            completionHandler()
        }
    }
}
