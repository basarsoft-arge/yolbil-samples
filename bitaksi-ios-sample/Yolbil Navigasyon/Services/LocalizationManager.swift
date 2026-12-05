//
//  LocalizationManager.swift
//  Yolbil Navigasyon
//
//  SDK lokalizasyonu (Android `LocalizationManager` karşılığı): harita yazıları (radar/koridor etiketleri, trafik olayı
//  başlıkları, düşük doğruluk uyarısı), manevra metinleri ve sesli yönlendirme uygulama diliyle aynı dilde gösterilir.
//  Uygulama genelinde tek servis tutulur.
//

import Foundation
import YolbilMobileSDK

final class LocalizationManager {
    static let shared = LocalizationManager()

    /// Yalnız gateway adresi geçersizse nil; o durumda SDK metinleri Türkçe kalır.
    let service: YBYolbilLocalizationService?

    // Yükleme çağrıları bloklayıcıdır: tek bir seri kuyrukta sırayla çalışır, ana thread beklemez.
    private let worker = DispatchQueue(label: "yolbil.sdk.localization")
    // Diğer dillerin önceden indirilmesi ayrı ve düşük öncelikli: yeni dil seçimi onu beklemez.
    private let preloadWorker = DispatchQueue(label: "yolbil.sdk.localization.preload", qos: .utility)

    private init() {
        let support = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let directory = support.appendingPathComponent("yolbil-localization", isDirectory: true)
        // Application Support varsayılan olarak yoktur; SDK klasör oluşturmaz.
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        service = YBYolbilLocalizationService(gatewayBaseURL: Constants.API.navigationGatewayBaseURL, cacheDirectory: directory.path)
    }

    /// SDK metinleri uygulama dilinde mi (SDK'nın aktif sözlüğü uygulamanın dilinde mi)? Sözlük henüz yüklenmediyse
    /// (ilk açılış, internet yok) ya da internetsiz dil değişiminde önceki dilde kaldıysa hayır.
    var speaksAppLanguage: Bool {
        Self.languageCode(service?.getActiveLanguage() ?? "") == Self.languageCode(SettingsManager.shared.systemLanguage)
    }

    /// Servis, SDK sözlüğü uygulama dilindeyse; değilse nil (SDK'nın Türkçe yedeği): manevra yazısı ve sesli cümle
    /// uygulamanın diliyle karışmasın.
    var serviceInAppLanguage: YBYolbilLocalizationService? { speaksAppLanguage ? service : nil }

    /// Metni serviceInAppLanguage ile çözer; SDK'nın dili tam o sırada değişirse bir kez daha dener.
    func resolveInAppLanguage<T>(_ resolve: (YBYolbilLocalizationService?) -> T) -> T {
        for _ in 0..<2 {
            let localization = serviceInAppLanguage
            let before = localization?.getActiveLanguage()
            let value = resolve(localization)
            if localization == nil || localization?.getActiveLanguage() == before { return value }
        }
        return resolve(nil)
    }

    /// Uygulama dili Türkçe mi; SDK'nın Türkçe yedek metni o zaman her zaman uygundur.
    var appIsTurkish: Bool { Self.languageCode(SettingsManager.shared.systemLanguage) == "tr" }

    private static func languageCode(_ tag: String) -> String {
        tag.trimmingCharacters(in: .whitespaces).lowercased().split(whereSeparator: { $0 == "-" || $0 == "_" }).first.map(String.init) ?? ""
    }

    /// Uygulama dili (ör. "tr", "en", "tr-TR").
    func setLanguage(_ languageTag: String) {
        guard let service else { return }
        worker.async {
            let result = service.setActiveLanguage(languageTag)
            Logger.log("SDK lokalizasyon setActiveLanguage(\(languageTag)): success=\(result?.isSuccess() ?? false) " +
                       "active=\(result?.getActiveLanguage() ?? "") error=\(result?.getError()?.getMessage() ?? "")", level: .info)
            // Uygulamanın diğer dilleri de indirilir: internet yokken dil değişirse SDK metinleri kayıtlı sözlükten gelir.
            // Taze kayıt varsa istek atılmaz.
            let loaded: Set<String> = [result?.getRequestedLanguage() ?? "", result?.getActiveLanguage() ?? ""]
            self.preloadWorker.async {
                for other in LanguageChangeHelper().allLanguages.map(\.code) where !loaded.contains(other) {
                    let preload = service.loadTranslations(other)
                    Logger.log("SDK lokalizasyon loadTranslations(\(other)): success=\(preload?.isSuccess() ?? false) " +
                               "error=\(preload?.getError()?.getMessage() ?? "")", level: .info)
                }
            }
        }
    }
}
