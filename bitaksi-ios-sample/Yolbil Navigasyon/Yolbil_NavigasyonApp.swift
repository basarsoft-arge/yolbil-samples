//
//  Yolbil_NavigasyonApp.swift
//  Yolbil Navigasyon
//
//  Created by Dilan Çirkin on 16.10.2025.
//

import SwiftUI
import FirebaseCore

@main
struct Yolbil_NavigasyonApp: App {
    init() {
        FirebaseApp.configure()
        CrashlyticsReporter.configure()
        // Android MyApplication/MainActivity: kayıtlı uygulama dili açılışta yeniden uygulanır.
        if let language = SettingsManager.shared.userLanguage {
            LanguageChangeHelper().changeLanguage(language)
        }
        // SDK metinleri uygulama diliyle aynı dilde (seçim yoksa cihaz dili).
        LocalizationManager.shared.setLanguage(SettingsManager.shared.systemLanguage)
        if Constants.API.useRemoteConfig {
            Logger.log("Uygulama başlatıldı. RemoteConfig yükleniyor...", level: .info)
            RemoteConfigManager.shared.load(remoteConfigURL: Constants.API.remoteConfigURL)
        } else {
            Logger.log("Uygulama başlatıldı. RemoteConfig devre dışı, yerel değerler kullanılıyor.", level: .info)
        }
        GatewayAuthConfigurator.configure()
        // Altlık yüklenmediğinde nedeni (ortam uyuşmazlığı / token / HTTP durumu)
        // logdan okunabilsin diye zinciri baştan sona doğrula.
        MapDiagnostics.runBasemapDiagnostics()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
