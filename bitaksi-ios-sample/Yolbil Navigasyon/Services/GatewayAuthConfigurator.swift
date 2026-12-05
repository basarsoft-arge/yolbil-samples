//
//  GatewayAuthConfigurator.swift
//  Yolbil Navigasyon
//

import Foundation
import YolbilMobileSDK

final class GatewayAuthFailureDebouncer {
    private let lock = NSLock()
    private let minInterval: TimeInterval
    private var lastRecordedAt: Date = .distantPast

    init(minInterval: TimeInterval) {
        self.minInterval = minInterval
    }

    func shouldRecord(at date: Date) -> Bool {
        lock.lock()
        defer { lock.unlock() }

        guard date.timeIntervalSince(lastRecordedAt) >= minInterval else {
            return false
        }
        lastRecordedAt = date
        return true
    }
}

enum GatewayAuthLogClassifier {
    private static let httpErrorStatusPattern = try? NSRegularExpression(pattern: #"(?<!\d)(401|403)(?!\d)"#)
    // Word boundary prevents false positives like "refreshing after previous failure" or "1 failed attempt".
    private static let failureKeywordPattern = try? NSRegularExpression(
        pattern: #"\b(unauthorized|exception|failed|failure)\b"#
    )

    static func isFailure(_ message: String) -> Bool {
        let lowercased = message.lowercased()
        let range = NSRange(lowercased.startIndex..., in: lowercased)
        return httpErrorStatusPattern?.firstMatch(in: lowercased, range: range) != nil
            || failureKeywordPattern?.firstMatch(in: lowercased, range: range) != nil
    }
}

private final class GatewaySDKLogListener: YBLogEventListener {
    // Tek bir auth hatasının SDK'dan ürettiği ardışık log satırları için debounce.
    private let failureDebouncer = GatewayAuthFailureDebouncer(minInterval: 10)

    override func onInfoEvent(_ message: String!) -> Bool {
        guard let message, message.contains("[GatewayToken]") else {
            return true
        }
        let isFailure = GatewayAuthLogClassifier.isFailure(message)
        guard isFailure else { return Constants.API.gatewayTokenDebugLogging }

        guard failureDebouncer.shouldRecord(at: Date()) else {
            return Constants.API.gatewayTokenDebugLogging
        }
        CrashlyticsReporter.recordNonFatal(
            "Gateway auth SDK failure: \(message)",
            endpointName: Constants.API.gatewayUserTokenEndpoint
        )
        return Constants.API.gatewayTokenDebugLogging
    }

    // SDK'nın kendi uyarı/hata olayları şimdiye kadar yalnızca Xcode konsoluna
    // düşüyordu; tile indirme hataları (401/404, decode hatası) uygulamanın
    // logunda hiç görünmüyordu. Altlık teşhisi için bunları da geçiriyoruz.
    //
    // DİKKAT: YBLog tek bir dinleyici tutuyor. Ayrı bir YBLogEventListener kurmak
    // buradaki gateway dinleyicisini devre dışı bırakır, o yüzden ikisi aynı
    // sınıfta toplanıyor.
    override func onWarnEvent(_ message: String!) -> Bool {
        if let message {
            Logger.log("[SDK-UYARI] \(message)", level: .warning)
        }
        return true
    }

    override func onErrorEvent(_ message: String!) -> Bool {
        if let message {
            Logger.log("[SDK-HATA] \(message)", level: .error)
        }
        return true
    }
}

/// Configures the single SDK token session shared by search and navigation.
enum GatewayAuthConfigurator {
    private static let lock = NSLock()
    private static let sdkLogListener = GatewaySDKLogListener()
    private static var isLogListenerInstalled = false

    @discardableResult
    static func configure() -> YBGatewayTokenManager? {
        lock.lock()
        defer { lock.unlock() }

        if !isLogListenerInstalled {
            YBLog.setEnabled(true)
            YBLog.setShowRouteHttp(false)
            // Altlık teşhisi için hata/uyarı kanalları açık olmalı; varsayılana
            // güvenmek yerine açıkça set ediliyor.
            YBLog.setShowError(true)
            YBLog.setShowWarn(true)
            YBLog.setLogEventListener(sdkLogListener)
            isLogListenerInstalled = true
        }

        guard let manager = YBGatewayTokenManager.getSharedInstance() else {
            CrashlyticsReporter.recordNonFatal(
                "Gateway token manager could not be created.",
                endpointName: Constants.API.gatewayUserTokenEndpoint
            )
            Logger.log("GatewayAuthConfigurator: Shared token manager could not be created.", level: .warning)
            return nil
        }

        manager.setBaseUrl(Constants.API.navigationGatewayBaseURL)
        manager.setUserTokenEndpoint(Constants.API.gatewayUserTokenEndpoint)
        manager.setGuestTokenEndpoint(Constants.API.searchGuestTokenEndpoint)
        manager.setRefreshTokenEndpoint(Constants.API.searchRefreshTokenEndpoint)
        manager.setLogoutEndpoint(Constants.API.gatewayLogoutTokenEndpoint)
        manager.setValidateTokenEndpoint(Constants.API.gatewayValidateTokenEndpoint)
        manager.setNetworkTimeouts(
            Int32(Constants.API.gatewayTokenConnectionTimeoutSeconds),
            requestTimeoutSeconds: Int32(Constants.API.gatewayTokenRequestTimeoutSeconds)
        )
        manager.setRefreshLeewaySeconds(Int32(Constants.API.gatewayTokenRefreshLeewaySeconds))
        manager.setTokenType(.AUTO_GUEST)
        manager.setDebugLoggingEnabled(Constants.API.gatewayTokenDebugLogging)
        return manager
    }
}
