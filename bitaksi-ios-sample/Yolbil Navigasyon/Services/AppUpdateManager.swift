//
//  AppUpdateManager.swift
//  Yolbil Navigasyon
//

import Foundation

final class AppUpdateManager {
    private let session: URLSession
    private let decoder = JSONDecoder()

    init(session: URLSession = AppUpdateManager.makeSession()) {
        self.session = session
    }

    func checkForUpdate() async -> AppUpdateResult? {
        let urlString = Constants.API.versionControlURL.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !urlString.isEmpty, let url = URL(string: urlString) else {
            print("AppUpdateManager: Version control URL is empty")
            return nil
        }

        do {
            var request = URLRequest(url: url)
            request.cachePolicy = .reloadIgnoringLocalCacheData
            let (data, response) = try await session.data(for: request)
            guard let httpResponse = response as? HTTPURLResponse,
                  (200...299).contains(httpResponse.statusCode) else {
                let statusCode = (response as? HTTPURLResponse)?.statusCode ?? -1
                print("AppUpdateManager: Version config request failed with status \(statusCode)")
                return nil
            }

            let dto = try decoder.decode(VersionConfigDTO.self, from: data)
            return evaluate(dto: dto)
        } catch {
            print("AppUpdateManager: Update check failed - \(error.localizedDescription)")
            return nil
        }
    }

    func getReleaseNote(appVersion: String? = nil) async -> ReleaseNoteDTO? {
        let urlString = Constants.API.releaseNotesURL.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !urlString.isEmpty, let url = URL(string: urlString) else {
            print("AppUpdateManager: Release notes URL is empty")
            return nil
        }

        do {
            var request = URLRequest(url: url)
            request.cachePolicy = .reloadIgnoringLocalCacheData
            let (data, response) = try await session.data(for: request)
            guard let httpResponse = response as? HTTPURLResponse,
                  (200...299).contains(httpResponse.statusCode) else {
                let statusCode = (response as? HTTPURLResponse)?.statusCode ?? -1
                print("AppUpdateManager: Release notes request failed with status \(statusCode)")
                return nil
            }

            let dto = try decoder.decode(ReleaseNoteDTO.self, from: data)
            let currentVersion = appVersion ??
                (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "")
            return evaluateReleaseNote(dto, appVersion: currentVersion)
        } catch {
            print("AppUpdateManager: Release notes check failed - \(error.localizedDescription)")
            return nil
        }
    }

    private func evaluate(dto: VersionConfigDTO) -> AppUpdateResult {
        let deviceVersion = VersionInfo.fromString(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String)
        let deviceVersionCode = Int(Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "")
        let serverVersion = VersionInfo.fromString(dto.version)
        let updateType: UpdateType

        if let deviceVersionCode, let serverVersionCode = dto.versionCode {
            updateType = deviceVersionCode < serverVersionCode ? .patch : .none
        } else {
            updateType = evaluateSemver(device: deviceVersion, server: serverVersion)
        }

        return AppUpdateResult(
            deviceVersion: deviceVersion,
            serverVersion: serverVersion,
            deviceVersionCode: deviceVersionCode,
            serverVersionCode: dto.versionCode,
            forceUpdate: dto.forceUpdate,
            updateType: updateType,
            redirectURL: dto.redirectUrl,
            description: dto.description,
            releaseDate: dto.releaseDate
        )
    }

    private func evaluateSemver(device: VersionInfo, server: VersionInfo) -> UpdateType {
        if device.major < server.major {
            return .major
        }
        if device.major == server.major && device.minor < server.minor {
            return .minor
        }
        if device.major == server.major && device.minor == server.minor && device.patch < server.patch {
            return .patch
        }
        return .none
    }

    private func evaluateReleaseNote(_ dto: ReleaseNoteDTO, appVersion: String) -> ReleaseNoteDTO? {
        let id = dto.id.trimmingCharacters(in: .whitespacesAndNewlines)
        let version = dto.version.trimmingCharacters(in: .whitespacesAndNewlines)
        let title = dto.title.trimmingCharacters(in: .whitespacesAndNewlines)
        let items = dto.items
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }

        guard dto.enabled,
              version == appVersion.trimmingCharacters(in: .whitespacesAndNewlines),
              !id.isEmpty,
              !title.isEmpty,
              !items.isEmpty else {
            return nil
        }

        return ReleaseNoteDTO(
            id: id,
            version: version,
            publishedAt: dto.publishedAt,
            enabled: dto.enabled,
            showOncePerVersion: dto.showOncePerVersion,
            title: title,
            items: items
        )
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
