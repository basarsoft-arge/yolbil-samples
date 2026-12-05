//
//  RemoteConfigManager.swift
//  Yolbil Navigasyon
//

import Foundation

final class RemoteConfigManager {
    static let shared = RemoteConfigManager()

    private let session: URLSession
    private let decoder = JSONDecoder()
    private let lock = NSLock()

    private var remoteConfiguration: RemoteConfiguration?

    var current: RemoteConfiguration? {
        lock.lock()
        defer { lock.unlock() }
        return remoteConfiguration
    }

    var isLoaded: Bool {
        current != nil
    }

    private init(session: URLSession = RemoteConfigManager.makeSession()) {
        self.session = session
    }

    @discardableResult
    func load(remoteConfigURL: String) -> Bool {
        let trimmedURL = remoteConfigURL.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedURL.isEmpty, let url = URL(string: trimmedURL) else {
            print("RemoteConfigManager: Remote config URL is empty. Falling back to Constants defaults.")
            setCurrent(nil)
            return false
        }

        let semaphore = DispatchSemaphore(value: 0)
        var isSuccess = false

        let task = session.dataTask(with: url) { [weak self] data, response, error in
            defer { semaphore.signal() }

            if let error {
                print("RemoteConfigManager: Remote config load failed - \(error.localizedDescription)")
                self?.setCurrent(nil)
                return
            }

            guard let httpResponse = response as? HTTPURLResponse,
                  (200...299).contains(httpResponse.statusCode) else {
                let statusCode = (response as? HTTPURLResponse)?.statusCode ?? -1
                print("RemoteConfigManager: Remote config request failed with status \(statusCode)")
                self?.setCurrent(nil)
                return
            }

            guard let data, !data.isEmpty else {
                print("RemoteConfigManager: Remote config response body is empty")
                self?.setCurrent(nil)
                return
            }

            do {
                let parsed = try self?.decoder.decode(RemoteConfiguration.self, from: data)
                self?.setCurrent(parsed)
                isSuccess = parsed != nil
                print("RemoteConfigManager: Remote config loaded successfully from \(trimmedURL)")
            } catch {
                print("RemoteConfigManager: Remote config parse failed - \(error.localizedDescription)")
                self?.setCurrent(nil)
            }
        }
        task.resume()

        if semaphore.wait(timeout: .now() + 5) == .timedOut {
            task.cancel()
            setCurrent(nil)
            print("RemoteConfigManager: Remote config load timed out. Using Constants defaults.")
            return false
        }

        if !isSuccess {
            print("RemoteConfigManager: Using Constants defaults")
        }
        return isSuccess
    }

    private func setCurrent(_ configuration: RemoteConfiguration?) {
        lock.lock()
        remoteConfiguration = configuration
        lock.unlock()
    }

    private static func makeSession() -> URLSession {
        let configuration = URLSessionConfiguration.default
        configuration.timeoutIntervalForRequest = 5
        configuration.timeoutIntervalForResource = 5
        configuration.requestCachePolicy = .reloadIgnoringLocalCacheData
        configuration.urlCache = nil
        return URLSession(configuration: configuration)
    }
}
