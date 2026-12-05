//
//  SearchTransactionManager.swift
//  Yolbil Navigasyon
//
//  Android parity: SearchTransactionManager.kt
//

import Foundation

/// Keeps the address-service tId stable for one user search flow.
///
/// A flow starts with the first non-blank query, continues through autocomplete
/// requests and the selected result's detail request, then ends when the detail
/// request finishes, the input is cleared, or the flow has been idle for
/// `inactivityTimeout`.
final class SearchTransactionManager {
    static let defaultInactivityTimeout: TimeInterval = 60

    /// Log etiketi: Xcode konsolunda "[SearchTx]" ile süzülür.
    private static let logTag = "[SearchTx]"
    /// Akışın hangi ekrana ait olduğunu loglarda göstermek için.
    var scopeName: String = "-"

    private let inactivityTimeout: TimeInterval
    private let now: () -> Date
    private let newTransactionId: () -> String

    private let lock = NSLock()
    private var activeTransactionId: String?
    private var lastActivity: Date?

    init(
        inactivityTimeout: TimeInterval = SearchTransactionManager.defaultInactivityTimeout,
        now: @escaping () -> Date = Date.init,
        newTransactionId: @escaping () -> String = { UUID().uuidString }
    ) {
        self.inactivityTimeout = inactivityTimeout
        self.now = now
        self.newTransactionId = newTransactionId
    }

    /// Returns the tId for this query, starting a new flow when needed.
    /// A blank query ends the flow and returns nil.
    func forSearch(query: String) -> String? {
        lock.lock()
        defer { lock.unlock() }

        guard !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            activeTransactionId = nil
            lastActivity = nil
            return nil
        }

        let current = now()
        let isExpired: Bool
        if let lastActivity, activeTransactionId != nil {
            isExpired = current.timeIntervalSince(lastActivity) > inactivityTimeout
        } else {
            isExpired = false
        }

        let previousId = activeTransactionId
        if activeTransactionId == nil || isExpired {
            activeTransactionId = newTransactionId()
        }
        lastActivity = current

        let reason: String
        if previousId == nil {
            reason = "yeni akış"
        } else if isExpired {
            reason = "önceki akış zaman aşımına uğradı (\(Int(inactivityTimeout)) sn)"
        } else {
            reason = "akış sürüyor"
        }
        Logger.log(
            "\(Self.logTag) \(scopeName) arama tId=\(activeTransactionId ?? "-") sorgu=\"\(query)\" (\(reason))",
            level: .info
        )
        return activeTransactionId
    }

    /// Ends the flow when the given tId is the active one.
    func complete(_ transactionId: String?) {
        lock.lock()
        defer { lock.unlock() }

        if let transactionId, transactionId == activeTransactionId {
            activeTransactionId = nil
            lastActivity = nil
            Logger.log(
                "\(Self.logTag) \(scopeName) akış kapandı tId=\(transactionId) (detay isteği tamamlandı)",
                level: .info
            )
        } else if let transactionId, let activeTransactionId {
            // Yalnızca gerçekten başka bir akış açıkken uyar; akışı olmayan
            // kapsam (ör. telefonda arama yapılırken CarPlay) log kirletmesin.
            Logger.log(
                "\(Self.logTag) \(scopeName) kapatma atlandı tId=\(transactionId) aktif=\(activeTransactionId)",
                level: .info
            )
        }
    }

    func reset() {
        lock.lock()
        defer { lock.unlock() }
        if let activeTransactionId {
            Logger.log("\(Self.logTag) \(scopeName) akış sıfırlandı tId=\(activeTransactionId)", level: .info)
        }
        activeTransactionId = nil
        lastActivity = nil
    }

    /// A one-off tId for requests that do not belong to a search flow.
    func standalone() -> String { newTransactionId() }
}

/// Phone and CarPlay searches are separate flows (Android: SearchTransactionScope).
enum SearchTransactionScope {
    case phone
    case carPlay
}

enum SearchTransactions {
    private static let managers: [SearchTransactionScope: SearchTransactionManager] = {
        let phone = SearchTransactionManager()
        phone.scopeName = "telefon"
        let carPlay = SearchTransactionManager()
        carPlay.scopeName = "carplay"
        return [.phone: phone, .carPlay: carPlay]
    }()

    static func manager(_ scope: SearchTransactionScope) -> SearchTransactionManager {
        managers[scope] ?? managers[.phone]!
    }

    static func standalone() -> String { UUID().uuidString }

    static func clearActive(_ scope: SearchTransactionScope = .phone) {
        manager(scope).reset()
    }
}
