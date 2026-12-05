//
//  RadarAlertPreferences.swift
//  Yolbil Navigasyon
//
//  Android RadarAlertPreferences.kt karşılığı. Ayarlar ekranındaki iki anahtar (ikisi de varsayılan açık);
//  her biri kendi türünü tamamen kapatır: ses, ekrandaki uyarı ve haritadaki her şey (ikon, koridor bandı).
//
//  Değerlerin tek sahibi: cihazda saklanır ve hız denetimi oturumuna uygulanır. Kayıtlı kullanıcının
//  değişikliği sunucuya da yazılır (`PUT radar-alert-settings`, web paneliyle aynı kayıt); yazma
//  başarısız olursa anahtar eski değerine döner ve kullanıcıya söylenir. Sonradan gelen sunucu değerleri
//  (web, başka cihaz) anahtarları günceller. Kaydın diğer alanlarına dokunulmaz.
//

import Foundation
import YolbilMobileSDK

final class RadarAlertPreferences: ObservableObject {
    static let shared = RadarAlertPreferences()

    enum Switch: CaseIterable {
        case fixedRadar
        case averageSpeedCorridor

        fileprivate var key: String {
            switch self {
            case .fixedRadar: return "radarAlert.fixedRadar"
            case .averageSpeedCorridor: return "radarAlert.averageSpeedCorridor"
            }
        }

        /// Sunucu kaydındaki alan adı.
        fileprivate var field: String {
            switch self {
            case .fixedRadar: return "fixedRadar"
            case .averageSpeedCorridor: return "averageSpeedCorridor"
            }
        }

        fileprivate func value(in settings: YBRadarAlertSettings) -> Bool {
            switch self {
            case .fixedRadar: return settings.isFixedRadarEnabled()
            case .averageSpeedCorridor: return settings.isAverageSpeedCorridorEnabled()
            }
        }

        fileprivate func set(_ update: YBRadarAlertSettingsUpdate, _ enabled: Bool) {
            switch self {
            case .fixedRadar: update.setFixedRadar(enabled)
            case .averageSpeedCorridor: update.setAverageSpeedCorridor(enabled)
            }
        }
    }

    @Published private(set) var fixedRadar: Bool
    @Published private(set) var averageSpeedCorridor: Bool
    /// Sunucuya yazma başarısız olunca değişir; ayarlar ekranı kısa bir uyarı gösterir.
    @Published private(set) var saveFailureId: UUID?

    private let defaults = UserDefaults.standard
    private let worker = DispatchQueue(label: "RadarAlertPreferences.worker")
    /// Yanıtı gelmemiş sunucu yazmaları: bunlardan önce okunmuş READY değer anahtardan eskidir.
    private var pendingWrites = 0

    private init() {
        fixedRadar = defaults.object(forKey: Switch.fixedRadar.key) as? Bool ?? true
        averageSpeedCorridor = defaults.object(forKey: Switch.averageSpeedCorridor.key) as? Bool ?? true
    }

    func value(_ item: Switch) -> Bool {
        switch item {
        case .fixedRadar: return fixedRadar
        case .averageSpeedCorridor: return averageSpeedCorridor
        }
    }

    private func store(_ item: Switch, _ enabled: Bool) {
        switch item {
        case .fixedRadar: fixedRadar = enabled
        case .averageSpeedCorridor: averageSpeedCorridor = enabled
        }
        defaults.set(enabled, forKey: item.key)
    }

    /// Ayarlar ekranındaki anahtar değişti (ana thread).
    func set(_ item: Switch, enabled: Bool) {
        let previous = value(item)
        guard previous != enabled else { return }
        store(item, enabled)
        apply(to: SpeedEnforcementController.shared.currentEnforcement)
        guard !Self.isGuest else { return } // Misafir ayarları cihazda kalır (sunucu 403 döner).

        pendingWrites += 1
        worker.async { [weak self] in
            let ok = Self.writeToServer(item, enabled: enabled)
            DispatchQueue.main.async {
                guard let self else { return }
                self.pendingWrites -= 1
                guard !ok else { return }
                // Web'deki gibi: anahtar onaylı değere döner, kullanıcıya söylenir.
                self.store(item, previous)
                self.apply(to: SpeedEnforcementController.shared.currentEnforcement)
                self.saveFailureId = UUID()
            }
        }
    }

    /// Anahtarları oturumdaki ayarların üzerine yazar; diğer alanlar korunur.
    func apply(to enforcement: YBNavigationSpeedEnforcement?) {
        guard let enforcement,
              let current = enforcement.getSnapshot()?.getSettings() else { return }
        if Switch.allCases.allSatisfy({ $0.value(in: current) == value($0) }) { return }
        guard let json = current.toJSON(),
              let merged = withSwitches(json),
              let settings = YBRadarAlertSettings.fromJSON(merged) else {
            Logger.log("RadarAlertPreferences: anahtarlar oturuma uygulanamadı", level: .warning)
            return
        }
        enforcement.setLocalSettings(settings)
    }

    /// Sunucu onaylı değerler (READY) kazanır: web ya da başka cihaz değiştirmiş olabilir. Herhangi bir thread.
    func onServerSettings(_ settings: YBRadarAlertSettings) {
        let server = Switch.allCases.map { ($0, $0.value(in: settings)) }
        DispatchQueue.main.async {
            guard self.pendingWrites == 0 else { return }
            for (item, enabled) in server where self.value(item) != enabled {
                self.store(item, enabled)
            }
        }
    }

    private func withSwitches(_ json: String) -> String? {
        guard let data = json.data(using: .utf8),
              var object = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { return nil }
        for item in Switch.allCases { object[item.field] = value(item) }
        guard let out = try? JSONSerialization.data(withJSONObject: object) else { return nil }
        return String(data: out, encoding: .utf8)
    }

    private static func writeToServer(_ item: Switch, enabled: Bool) -> Bool {
        guard let client = YBRouteToolClient(gatewayBaseURL: Constants.API.navigationGatewayBaseURL),
              let tokenManager = GatewayAuthConfigurator.configure(),
              let update = YBRadarAlertSettingsUpdate() else { return false }
        client.setTokenManager(tokenManager)
        item.set(update, enabled) // Yalnız değişen alan.
        var ok = false
        do {
            try YBExceptionWrapper.catchException {
                ok = YBRadarAlertSettingsService(client: client)?.update(update)?.isSuccess() ?? false
            }
        } catch {
            Logger.log("RadarAlertPreferences: PUT başarısız: \(error.localizedDescription)", level: .warning)
            return false
        }
        return ok
    }

    private static var isGuest: Bool {
        // YBGatewayTokenType: USER=0, AUTO_USER=1, GUEST=2, AUTO_GUEST=3.
        guard let manager = YBGatewayTokenManager.getSharedInstance() else { return true }
        return manager.getTokenType().rawValue >= 2
    }
}
