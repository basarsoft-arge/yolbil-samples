//
//  LanguageChangeHelper.swift
//  Yolbil Navigasyon
//
//  Android `support/locale/LanguageChangeHelper` karşılığı: uygulama dili
//  seçenekleri ve seçilen dilin uygulamaya uygulanması.
//

import Foundation

final class LanguageChangeHelper {
    let allLanguages = [
        Language(code: "en", name: "English"),
        Language(code: "tr", name: "Türkçe"),
    ]

    /// Android `changeLanguage`: uygulamaya özel dili ayarlar (iOS per-app language).
    /// Bundle üzerinden çözülen sistem metinleri sonraki açılışta bu dille başlar.
    func changeLanguage(_ languageCode: String) {
        UserDefaults.standard.set([languageCode], forKey: "AppleLanguages")
    }

    /// Android `getLanguageCode`: cihaz dilinin kodu ("tr", "en").
    /// iOS'un cihaz tercihine göre bu uygulama için seçtiği dil döner; desteklenmeyen
    /// dillerde geliştirme dili (Türkçe) gelir — Android'deki varsayılan `values` gibi.
    func getLanguageCode() -> String {
        return Bundle.main.preferredLocalizations.first ?? "tr"
    }

    /// Seçili uygulama dilinin `.lproj` paketi. Kod içinde üretilen metinler
    /// (CarPlay şablonları, uyarı ve bildirim metinleri) bu paketten çözülür;
    /// Android `applyLocalesCompat` içindeki Resources güncellemesinin karşılığıdır.
    static var bundle: Bundle {
        guard let path = Bundle.main.path(forResource: SettingsManager.shared.systemLanguage, ofType: "lproj"),
              let bundle = Bundle(path: path) else {
            return .main
        }
        return bundle
    }

    struct Language {
        let code: String
        let name: String
    }
}
