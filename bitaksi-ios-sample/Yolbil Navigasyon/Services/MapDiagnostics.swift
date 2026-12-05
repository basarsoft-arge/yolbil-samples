//
//  MapDiagnostics.swift
//  Yolbil Navigasyon
//
//  Altlık (base map) yüklenmediğinde nedeni tek bakışta gösteren teşhis akışı.
//
//  Altlık şu zincirden geçiyor:
//    GatewayTokenManager (token)  ->  YBHTTPTileDataSource (basarmaptiles + dünya)
//      ->  YBMergedMBVTTileDataSource  ->  SQLite cache  ->  decoder  ->  layer
//  Bu zincirdeki hataların hiçbiri şu an uygulamanın loguna düşmüyordu: MapService
//  yalnızca nesne oluşturulamazsa yazıyor, tile isteğinin 401/404 dönmesi sessiz
//  kalıyordu. Burada zincirin her halkası ayrı ayrı doğrulanıp yazılıyor.
//

import Foundation
import YolbilMobileSDK

enum MapDiagnostics {

    private static let prefix = "[AltlıkTanı]"

    /// Altlık zincirini baştan sona doğrular ve her adımı loglar.
    /// Uygulama açılışında bir kez çağrılır; ağ işi yaptığı için arka planda çalışır.
    static func runBasemapDiagnostics(near latitude: Double = 39.9208, longitude: Double = 32.8541) {
        DispatchQueue.global(qos: .utility).async {
            logConfiguration()
            let token = logTokenState()
            probeTile(
                label: "Türkiye (basarmaptiles)",
                template: Constants.API.basarMapTilesURL,
                latitude: latitude,
                longitude: longitude,
                zoom: Int(Constants.API.basarMapTilesMaxZoom),
                token: token
            )
            probeTile(
                label: "Dünya (basarmaptiles-dunya)",
                template: Constants.API.worldMapTilesURL,
                latitude: latitude,
                longitude: longitude,
                zoom: Int(Constants.API.worldMapTilesMaxZoom),
                token: token
            )
        }
    }

    // MARK: - 1. Yapılandırma

    private static func logConfiguration() {
        Logger.log("\(prefix) --- yapılandırma ---", level: .info)
        Logger.log("\(prefix) remoteConfig=\(Constants.API.useRemoteConfig) yüklendi=\(RemoteConfigManager.shared.current != nil)", level: .info)
        Logger.log("\(prefix) gatewayBaseUrl=\(Constants.API.navigationGatewayBaseURL)", level: .info)
        Logger.log("\(prefix) türkiyeTile=\(Constants.API.basarMapTilesURL)", level: .info)
        Logger.log("\(prefix) dünyaTile=\(Constants.API.worldMapTilesURL)", level: .info)

        // Tile adresleri Constants içinde SABİT kodlu; gateway adresi ise remote
        // config'ten/ayardan geliyor. İkisi farklı ortama bakarsa token A ortamından
        // alınıp B ortamının tile servisine sunulur ve istekler 401 döner. Bu, altlığın
        // sessizce boş kalmasının en sık nedeni.
        let gatewayHost = URL(string: Constants.API.navigationGatewayBaseURL)?.host
        let tileHost = URL(string: Constants.API.basarMapTilesURL)?.host
        if let gatewayHost, let tileHost, gatewayHost != tileHost {
            Logger.log(
                "\(prefix) ⚠️ ORTAM UYUŞMAZLIĞI: token '\(gatewayHost)' ortamından alınıyor ama "
                    + "tile'lar '\(tileHost)' ortamından isteniyor. Bu ikisi aynı olmalı; "
                    + "değilse tile istekleri 401 döner ve altlık boş kalır.",
                level: .error
            )
        } else if let tileHost {
            Logger.log("\(prefix) ortam tutarlı (host=\(tileHost))", level: .info)
        }
    }

    // MARK: - 2. Token

    private static func logTokenState() -> String? {
        Logger.log("\(prefix) --- token ---", level: .info)
        guard let manager = YBGatewayTokenManager.getSharedInstance() else {
            Logger.log("\(prefix) ❌ token manager oluşturulamadı; tile istekleri yetkisiz gidecek", level: .error)
            return nil
        }

        let acquired = manager.ensureAccessToken(false)
        let token = manager.getAccessToken()
        let expiry = manager.getExpirationEpochSeconds()
        let remaining = expiry > 0 ? Double(expiry) - Date().timeIntervalSince1970 : -1
        let lastError = manager.getLastError() ?? ""

        Logger.log(
            "\(prefix) ensureAccessToken=\(acquired) authState=\(manager.getAuthState().rawValue) "
                + "tokenUzunluk=\(token?.count ?? 0) kalanSüre=\(Int(remaining))s "
                + "yenidenGirişGerekli=\(manager.isReLoginRequired())",
            level: acquired ? .info : .error
        )
        if !lastError.isEmpty {
            Logger.log("\(prefix) tokenSonHata=\(lastError)", level: .error)
        }
        guard let token, !token.isEmpty else {
            Logger.log("\(prefix) ❌ erişim token'ı boş; altlık kesin yüklenmez", level: .error)
            return nil
        }
        return token
    }

    // MARK: - 3. Gerçek tile isteği

    /// Zincirin kesin testi: SDK'nın istediği tile'ın aynısını aynı token ile ister
    /// ve HTTP durumunu yazar. 200 = sunucu tarafı sağlam, sorun SDK/stil tarafında.
    /// 401/403 = token veya ortam sorunu. 404 = adres/zoom yanlış.
    private static func probeTile(
        label: String,
        template: String,
        latitude: Double,
        longitude: Double,
        zoom: Int,
        token: String?
    ) {
        let tile = tileIndex(latitude: latitude, longitude: longitude, zoom: zoom)
        let urlString = template
            .replacingOccurrences(of: "{zoom}", with: String(zoom))
            .replacingOccurrences(of: "{x}", with: String(tile.x))
            .replacingOccurrences(of: "{y}", with: String(tile.y))

        guard let url = URL(string: urlString) else {
            Logger.log("\(prefix) \(label): geçersiz URL \(urlString)", level: .error)
            return
        }

        var request = URLRequest(url: url)
        request.timeoutInterval = 15
        if let token, !token.isEmpty {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }

        let semaphore = DispatchSemaphore(value: 0)
        URLSession.shared.dataTask(with: request) { data, response, error in
            defer { semaphore.signal() }

            if let error {
                Logger.log("\(prefix) \(label): ağ hatası — \(error.localizedDescription)", level: .error)
                return
            }
            let status = (response as? HTTPURLResponse)?.statusCode ?? -1
            let bytes = data?.count ?? 0
            let level: LogLevel = (200...299).contains(status) ? .info : .error
            Logger.log(
                "\(prefix) \(label): z\(zoom)/\(tile.x)/\(tile.y) -> HTTP \(status), \(bytes) bayt",
                level: level
            )
            if !(200...299).contains(status), let data, let body = String(data: data.prefix(300), encoding: .utf8) {
                Logger.log("\(prefix) \(label): gövde=\(body)", level: .error)
            }
            if (200...299).contains(status), bytes == 0 {
                Logger.log("\(prefix) \(label): ⚠️ 200 döndü ama gövde boş — bu zoom/kare için veri yok", level: .warning)
            }
        }.resume()
        _ = semaphore.wait(timeout: .now() + 20)
    }

    /// WGS84 -> XYZ tile indeksi (slippy map).
    private static func tileIndex(latitude: Double, longitude: Double, zoom: Int) -> (x: Int, y: Int) {
        let n = pow(2.0, Double(zoom))
        let x = Int((longitude + 180.0) / 360.0 * n)
        let latRad = latitude * .pi / 180.0
        let y = Int((1.0 - log(tan(latRad) + 1.0 / cos(latRad)) / .pi) / 2.0 * n)
        return (max(0, x), max(0, y))
    }
}
