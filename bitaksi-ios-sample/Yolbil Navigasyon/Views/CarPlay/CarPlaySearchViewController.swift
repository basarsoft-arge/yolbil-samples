//
//  CarPlaySearchViewController.swift
//  Yolbil Navigasyon
//

import CarPlay
import Foundation

final class CarPlaySearchViewController: NSObject {

    private var viewModel = CarPlaySearchViewModel()
    private weak var interfaceController: CPInterfaceController?
    private var searchTemplate: CPSearchTemplate?
    private var currentSearchText: String = ""

    /// Arama ekranı her açıldığında önceki akış kapanır; yeni arama yeni tId alır.
    func createSearchTemplate(interfaceController: CPInterfaceController) -> CPSearchTemplate {
        SearchTransactions.clearActive(.carPlay)
        viewModel = CarPlaySearchViewModel()
        self.interfaceController = interfaceController
        let template = CPSearchTemplate()
        template.delegate = self
        self.searchTemplate = template
        return template
    }

    private func showResultList() {
        guard let interfaceController else { return }

        let completion: ([CPListItem]) -> Void = { [weak self] items in
            guard let self else { return }
            let title = self.currentSearchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                ? String(localized: "Geçmiş Aramalar", bundle: LanguageChangeHelper.bundle)
                : String(localized: "Arama Sonuçları", bundle: LanguageChangeHelper.bundle)
            let listTemplate = CPListTemplate(title: title, sections: [CPListSection(items: items)])
            listTemplate.delegate = self
            interfaceController.pushTemplate(listTemplate, animated: true) { _, error in
                if let error {
                    print("CarPlay search push error: \(error.localizedDescription)")
                }
            }
        }

        if currentSearchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            viewModel.loadHistory(completion: completion)
        } else {
            viewModel.performSearch(query: currentSearchText, completion: completion)
        }
    }

    private func handleSelection(of result: SearchResult, completionHandler: @escaping () -> Void) {
        guard let interfaceController else {
            completionHandler()
            return
        }

        if viewModel.isShowingBrandLocations {
            viewModel.selectBrandLocation(result) { resolved in
                switch resolved {
                case .success(let item):
                    CarPlayNavigationCoordinator.startNavigation(
                        to: item,
                        interfaceController: interfaceController
                    ) {
                        completionHandler()
                    }
                case .failure(let error):
                    let alert = CPAlertTemplate(
                        titleVariants: [String(localized: "Hata: \(error.localizedDescription)", bundle: LanguageChangeHelper.bundle)],
                        actions: [
                            CPAlertAction(title: String(localized: "Tamam", bundle: LanguageChangeHelper.bundle), style: .default) { _ in
                                interfaceController.dismissTemplate(animated: true) { _, _ in
                                    completionHandler()
                                }
                            }
                        ]
                    )
                    interfaceController.presentTemplate(alert, animated: true) { _, _ in }
                }
            }
            return
        }

        if result.isSearchCollection {
            viewModel.loadBrandLocations(for: result) { [weak self] items in
                guard let self else {
                    completionHandler()
                    return
                }

                let title = result.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                    ? String(localized: "Marka Konumları", bundle: LanguageChangeHelper.bundle)
                    : result.name
                let listTemplate = CPListTemplate(title: title, sections: [CPListSection(items: items)])
                listTemplate.delegate = self
                interfaceController.pushTemplate(listTemplate, animated: true) { _, error in
                    if let error {
                        print("CarPlay brand locations push error: \(error.localizedDescription)")
                    }
                    completionHandler()
                }
            }
            return
        }

        viewModel.resolveSearchResult(result) { resolved in
            switch resolved {
            case .success(let item):
                CarPlayNavigationCoordinator.startNavigation(
                    to: item,
                    interfaceController: interfaceController
                ) {
                    completionHandler()
                }
            case .failure(let error):
                let alert = CPAlertTemplate(
                    titleVariants: [String(localized: "Hata: \(error.localizedDescription)", bundle: LanguageChangeHelper.bundle)],
                    actions: [
                        CPAlertAction(title: String(localized: "Tamam", bundle: LanguageChangeHelper.bundle), style: .default) { _ in
                            interfaceController.dismissTemplate(animated: true) { _, _ in
                                completionHandler()
                            }
                        }
                    ]
                )
                interfaceController.presentTemplate(alert, animated: true) { _, _ in }
            }
        }
    }
}

extension CarPlaySearchViewController: CPSearchTemplateDelegate {
    func searchTemplate(
        _ searchTemplate: CPSearchTemplate,
        updatedSearchText searchText: String,
        completionHandler: @escaping ([CPListItem]) -> Void
    ) {
        // X'e basılınca CarPlay, metin zaten boşken tekrar boş metin gönderip ekranı
        // solarak kapatıyor; liste önceden boşaltılır ki geçmiş yazıları görünmesin.
        let isClosing = searchText.isEmpty && currentSearchText.isEmpty && viewModel.historyItems != nil
        currentSearchText = searchText
        if isClosing {
            // Hemen boşaltmak klavyenin kapanmasını geciktiriyor; kapanış başlasın diye beklenir.
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) {
                completionHandler([])
            }
            return
        }
        viewModel.performSearch(query: searchText, completion: completionHandler)
    }

    func searchTemplate(
        _ searchTemplate: CPSearchTemplate,
        selectedResult item: CPListItem,
        completionHandler: @escaping () -> Void
    ) {
        guard let result = item.userInfo as? SearchResult else {
            completionHandler()
            return
        }

        handleSelection(of: result, completionHandler: completionHandler)
    }

    @available(iOS 14.0, *)
    func searchTemplateSearchButtonPressed(_ searchTemplate: CPSearchTemplate) {
        showResultList()
    }
}

extension CarPlaySearchViewController: CPListTemplateDelegate {
    func listTemplate(
        _ listTemplate: CPListTemplate,
        didSelect item: CPListItem,
        completionHandler: @escaping () -> Void
    ) {
        if let offset = item.userInfo as? Int {
            viewModel.loadMoreCollectionLocations(offset: offset) { items in
                if !items.isEmpty {
                    listTemplate.updateSections([CPListSection(items: items)])
                }
                completionHandler()
            }
            return
        }

        guard let result = item.userInfo as? SearchResult else {
            completionHandler()
            return
        }

        handleSelection(of: result, completionHandler: completionHandler)
    }
}
