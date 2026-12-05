import Foundation
import YolbilMobileSDK

struct VehicleModel: Identifiable, Equatable {
    let id: String
    let displayName: String
    let filePath: String
    let scale: Float?
}

enum VehicleDownloadState: Equatable {
    case idle
    case inProgress
    case success
    case error(String?)
}

final class VehicleDownloadManager {
    private static let vehicleManifestFile = "version.json"
    private static let vehicleAssetsSubdir = "vehicle_assets"

    static func vehicleAssetsDir() -> URL {
        let applicationSupportDirectory = FileManager.default.urls(
            for: .applicationSupportDirectory,
            in: .userDomainMask
        )[0]
        return applicationSupportDirectory.appendingPathComponent(vehicleAssetsSubdir, isDirectory: true)
    }

    static func binaryData(from data: Data) -> YBBinaryData? {
        data.withUnsafeBytes { buffer -> YBBinaryData? in
            guard let baseAddress = buffer.bindMemory(to: UInt8.self).baseAddress else { return nil }
            return YBBinaryData(dataPtr: UnsafeMutablePointer(mutating: baseAddress), size: UInt32(buffer.count))
        }
    }

    func downloadVehiclePackage(downloadUrl: String) async -> Result<[VehicleModel], Error> {
        do {
            guard let url = URL(string: downloadUrl) else {
                throw URLError(.badURL)
            }
            let (zipData, response) = try await URLSession.shared.data(from: url)
            if let httpResponse = response as? HTTPURLResponse, !(200..<300).contains(httpResponse.statusCode) {
                throw NSError(
                    domain: "VehicleDownloadManager",
                    code: httpResponse.statusCode,
                    userInfo: [NSLocalizedDescriptionKey: "HTTP \(httpResponse.statusCode)"]
                )
            }
            let targetDir = Self.vehicleAssetsDir()
            try extractArchive(zipData: zipData, targetDir: targetDir)
            return .success(loadInstalledModels(directory: targetDir))
        } catch {
            return .failure(error)
        }
    }

    func loadInstalledModels() -> [VehicleModel] {
        loadInstalledModels(directory: Self.vehicleAssetsDir())
    }

    private func loadInstalledModels(directory: URL) -> [VehicleModel] {
        let fileManager = FileManager.default
        guard fileManager.fileExists(atPath: directory.path),
              let enumerator = fileManager.enumerator(atPath: directory.path) else {
            return []
        }
        let manifestEntries = (try? loadManifestMetadata(directory: directory)) ?? [:]

        var models: [VehicleModel] = []
        for case let relativePath as String in enumerator {
            guard (relativePath as NSString).pathExtension.lowercased() == "nml" else { continue }
            var isDirectory: ObjCBool = false
            let fullPath = directory.appendingPathComponent(relativePath).path
            guard fileManager.fileExists(atPath: fullPath, isDirectory: &isDirectory),
                  !isDirectory.boolValue else { continue }
            let id = ((relativePath as NSString).lastPathComponent as NSString).deletingPathExtension
            let manifestEntry = manifestEntries[id.lowercased()]
            models.append(
                VehicleModel(
                    id: id,
                    displayName: manifestEntry?.displayName ?? formatDisplayName(id),
                    filePath: relativePath,
                    scale: manifestEntry?.scale
                )
            )
        }
        return models.sorted { $0.displayName.lowercased() < $1.displayName.lowercased() }
    }

    private func extractArchive(zipData: Data, targetDir: URL) throws {
        let fileManager = FileManager.default
        if fileManager.fileExists(atPath: targetDir.path) {
            try fileManager.removeItem(at: targetDir)
        }
        try fileManager.createDirectory(at: targetDir, withIntermediateDirectories: true)

        guard let zipBinary = Self.binaryData(from: zipData),
              let zipPackage = YBZippedAssetPackage(zip: zipBinary),
              let entryNames = zipPackage.getAssetNames() else {
            throw NSError(
                domain: "VehicleDownloadManager",
                code: -2,
                userInfo: [NSLocalizedDescriptionKey: "Invalid zip archive"]
            )
        }

        for index in 0..<Int(entryNames.size()) {
            guard let entryName = entryNames.get(Int32(index)),
                  !entryName.hasPrefix("__MACOSX") else { continue }
            let outFile = targetDir.appendingPathComponent(entryName)
            if entryName.hasSuffix("/") {
                try fileManager.createDirectory(at: outFile, withIntermediateDirectories: true)
                continue
            }
            guard let entry = zipPackage.loadAsset(entryName) else {
                throw NSError(
                    domain: "VehicleDownloadManager",
                    code: -3,
                    userInfo: [NSLocalizedDescriptionKey: "Zip entry could not be read: \(entryName)"]
                )
            }
            try fileManager.createDirectory(
                at: outFile.deletingLastPathComponent(),
                withIntermediateDirectories: true
            )
            let size = Int(entry.size())
            let bytes = size > 0 ? entry.getData() : nil
            let fileData = bytes.map { Data(bytes: $0, count: size) } ?? Data()
            try fileData.write(to: outFile)
        }
    }

    private func formatDisplayName(_ rawName: String) -> String {
        rawName
            .replacingOccurrences(of: "_", with: " ")
            .replacingOccurrences(of: "-", with: " ")
            .split(separator: " ")
            .filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
            .map { part in
                guard let first = part.first, first.isLowercase else { return String(part) }
                return String(first).uppercased() + part.dropFirst()
            }
            .joined(separator: " ")
    }

    private func loadManifestMetadata(directory: URL) throws -> [String: ManifestEntry] {
        let manifestFile = directory.appendingPathComponent(Self.vehicleManifestFile)
        guard FileManager.default.fileExists(atPath: manifestFile.path) else { return [:] }
        let manifestData = try Data(contentsOf: manifestFile)
        guard let manifestJson = try JSONSerialization.jsonObject(with: manifestData) as? [String: Any],
              let modelsArray = manifestJson["models"] as? [Any] else {
            return [:]
        }
        var manifestMap: [String: ManifestEntry] = [:]
        for case let modelObj as [String: Any] in modelsArray {
            guard let id = modelObj["id"] as? String,
                  !id.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { continue }
            let displayName = (modelObj["displayName"] as? String)
                .flatMap { $0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : $0 }
            let scale = (modelObj["scale"] as? NSNumber)?.floatValue
            manifestMap[id.lowercased()] = ManifestEntry(displayName: displayName, scale: scale)
        }
        return manifestMap
    }

    private struct ManifestEntry {
        let displayName: String?
        let scale: Float?
    }
}
