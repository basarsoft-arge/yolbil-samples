//
//  CrashlyticsReporter.swift
//  Yolbil Navigasyon
//

import Foundation
import FirebaseCrashlytics
import UIKit

enum CrashlyticsReporter {
    private static let contextLock = NSLock()

    // MARK: - Lifecycle

    /// Must be called immediately after FirebaseApp.configure().
    static func configure() {
        let enabled = collectionEnabled
        Crashlytics.crashlytics().setCrashlyticsCollectionEnabled(enabled)
        if enabled {
            setGlobalKeys()
        }
    }

    // MARK: - Context: Global (set once at startup, persists)

    private static func setGlobalKeys() {
        let info = Bundle.main.infoDictionary
        set("app_version",  to: info?["CFBundleShortVersionString"] as? String ?? "unknown")
        set("build_number", to: info?["CFBundleVersion"] as? String ?? "unknown")
        set("device_model", to: UIDevice.current.model)
        set("ios_version",  to: UIDevice.current.systemVersion)
        set("environment",  to: currentEnvironment)

        // Try known bundle identifier first, fall back to searching all frameworks
        let sdkVersion: String? =
            Bundle(identifier: "com.basarsoft.YolbilMobileSDK")?
                .infoDictionary?["CFBundleShortVersionString"] as? String
            ?? Bundle.allFrameworks
                .first { $0.bundleIdentifier?.contains("YolbilMobileSDK") == true }?
                .infoDictionary?["CFBundleShortVersionString"] as? String
        set("sdk_version", to: sdkVersion ?? "unknown")
    }

    // MARK: - Context: Session-level (persists, updated on state changes)

    static func setNavigationContext(state: String, carPlayActive: Bool) {
        guard collectionEnabled else { return }
        contextLock.lock()
        defer { contextLock.unlock() }
        set("navigation_state", to: state)
        set("carplay_active",   to: carPlayActive)
    }

    static func setRouteContext(routeType: String, routeId: String? = nil) {
        guard collectionEnabled else { return }
        contextLock.lock()
        defer { contextLock.unlock() }
        set("route_type", to: routeType)
        set("route_id",   to: routeId ?? "")
    }

    // MARK: - Recording

    /// Reports SDK exceptions (YBExceptionWrapper) as non-fatals.
    static func recordSDKException(
        _ message: String,
        errorCode: Int = -1,
        originalDomain: String = "com.basarsoft.yolbil.sdk",
        endpointName: String? = nil,
        httpStatus: Int? = nil
    ) {
        guard collectionEnabled else { return }
        contextLock.lock()
        defer { contextLock.unlock() }
        let sanitized = sanitize(message)
        Crashlytics.crashlytics().log("[SDK] \(sanitized)")
        var userInfo: [String: Any] = [NSLocalizedDescriptionKey: sanitized]
        userInfo["error_code"] = errorCode
        if let endpointName {
            userInfo["endpoint_name"] = endpointName
            userInfo["http_status"] = httpStatus.map { String($0) } ?? ""
        }
        Crashlytics.crashlytics().record(error: NSError(
            domain: originalDomain,
            code: errorCode,
            userInfo: userInfo
        ))
    }

    /// Reports app-layer non-fatal errors.
    static func recordNonFatal(
        _ message: String,
        errorCode: Int = -1,
        endpointName: String? = nil,
        httpStatus: Int? = nil
    ) {
        guard collectionEnabled else { return }
        contextLock.lock()
        defer { contextLock.unlock() }
        let sanitized = sanitize(message)
        var userInfo: [String: Any] = [NSLocalizedDescriptionKey: sanitized]
        userInfo["error_code"] = errorCode
        if let endpointName {
            userInfo["endpoint_name"] = endpointName
            userInfo["http_status"] = httpStatus.map { String($0) } ?? ""
        }
        Crashlytics.crashlytics().record(error: NSError(
            domain: "com.basarsoft.yolbil",
            code: errorCode,
            userInfo: userInfo
        ))
    }

    /// Adds a breadcrumb log entry. Does not call record(), does not create an event.
    static func log(_ message: String) {
        guard collectionEnabled else { return }
        Crashlytics.crashlytics().log(sanitize(message))
    }

    // MARK: - Private: helpers

    private static var currentEnvironment: String {
        if let configured = Bundle.main.object(forInfoDictionaryKey: "YB_BUILD_ENVIRONMENT") as? String,
           !configured.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            let environment = configured.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            if environment != "production" {
                return environment
            }
            if Bundle.main.appStoreReceiptURL?.lastPathComponent == "sandboxReceipt" {
                return "testflight"
            }
            return environment
        }
#if DEBUG
        return "debug"
#else
        return "production"
#endif
    }

    private static var collectionEnabled: Bool {
        if let configured = Bundle.main.object(forInfoDictionaryKey: "YB_CRASHLYTICS_COLLECTION_ENABLED") as? String {
            return ["YES", "TRUE", "1"].contains(configured.uppercased())
        }
#if DEBUG
        return false
#else
        return true
#endif
    }

    private static func set(_ key: String, to value: Any) {
        Crashlytics.crashlytics().setCustomValue(value, forKey: key)
    }

    // MARK: - Sanitization

    /// Strips PII and secrets from any string before sending to Crashlytics.
    static func sanitize(_ input: String) -> String {
        var result = input
        for regex in sensitivePatterns {
            let range = NSRange(result.startIndex..., in: result)
            result = regex.stringByReplacingMatches(in: result, range: range, withTemplate: "[REDACTED]")
        }
        return result
    }

    // Bearer tokens, JWT fields, user IDs, raw coordinates (decimal, WKT, JSON fields)
    private static let sensitivePatterns: [NSRegularExpression] = {
        let patterns = [
            #"(?i)bearer\s+\S+"#,
            #"(?i)(?:access_token|refresh_token|id_token|token)\s*[:=]\s*[^\s,;|]+"#,
            #"(?i)"(?:access_token|refresh_token|id_token|token)"\s*:\s*"[^"]+""#,
            #"(?i)user[_\-]?id["'\s]*[:=]["'\s]*\S+"#,
            #"(?i)latitude:\s*-?\d+\.\d+"#,
            #"(?i)longitude:\s*-?\d+\.\d+"#,
            #"(?i)(?:latitude|longitude|lat|lon|lng)\s*[:=]\s*-?\d+(?:\.\d+)?"#,
            #"(?i)coordinate\s*[:=]\s*\(?\s*-?\d+(?:\.\d+)?\s*,\s*-?\d+(?:\.\d+)?\s*\)?"#,
            #"(?i)\b-?\d{1,3}\.\d{4,}\s*,\s*-?\d{1,3}\.\d{4,}\b"#,
            // WKT geometry strings (POINT, LINESTRING) contain raw coordinates
            #"(?i)POINT\s*\([^)]+\)"#,
            #"(?i)LINESTRING\s*\([^)]*\)"#,
            // JSON coordinate fields
            #"(?i)"(?:lat|latitude|lon|longitude|lng)"\s*:\s*-?\d+\.?\d*"#,
            #"(?i)"(?:address|adres|street|cadde|sokak)"\s*:\s*"[^"]*"#,
            #"(?i)(?:address|adres|street|cadde|sokak)\s*[:=]\s*[^,;|\n]+"#,
        ]
        return patterns.compactMap { pattern in
            do {
                return try NSRegularExpression(pattern: pattern)
            } catch {
                assertionFailure("Invalid sensitive pattern: \(pattern) — \(error)")
                return nil
            }
        }
    }()
}
