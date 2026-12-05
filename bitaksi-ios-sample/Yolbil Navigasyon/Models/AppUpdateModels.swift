//
//  AppUpdateModels.swift
//  Yolbil Navigasyon
//

import Foundation

struct VersionConfigDTO: Decodable {
    let version: String
    let versionCode: Int?
    let forceUpdate: Bool
    let description: String?
    let releaseDate: String?
    let redirectUrl: String?
}

struct ReleaseNoteDTO: Decodable, Equatable {
    let id: String
    let version: String
    let publishedAt: String?
    let enabled: Bool
    let showOncePerVersion: Bool
    let title: String
    let items: [String]
}

struct VersionInfo {
    let major: Int
    let minor: Int
    let patch: Int
    let raw: String

    static func fromString(_ version: String?) -> VersionInfo {
        let parts = (version ?? "").split(separator: ".")
        return VersionInfo(
            major: Int(parts[safe: 0] ?? "") ?? 0,
            minor: Int(parts[safe: 1] ?? "") ?? 0,
            patch: Int(parts[safe: 2] ?? "") ?? 0,
            raw: version ?? "0.0.0"
        )
    }
}

enum UpdateType {
    case none
    case patch
    case minor
    case major
}

struct AppUpdateResult: Identifiable {
    let id = UUID()
    let deviceVersion: VersionInfo
    let serverVersion: VersionInfo
    let deviceVersionCode: Int?
    let serverVersionCode: Int?
    let forceUpdate: Bool
    let updateType: UpdateType
    let redirectURL: String?
    let description: String?
    let releaseDate: String?
}

private extension Collection {
    subscript(safe index: Index) -> Element? {
        indices.contains(index) ? self[index] : nil
    }
}
