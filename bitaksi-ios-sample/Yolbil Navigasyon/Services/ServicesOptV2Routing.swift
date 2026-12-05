import Foundation
import YolbilMobileSDK

/// BiTaksi örneği: SDK'nın V2 (Gateway) rota akışını servicesopt'a apiKey ile bağlar.
///
/// SDK 3.0.13-rc.1 ile gelen ayarlar: `setApiKey`, `useServicesOptV2`, `setRouteEndpoint`,
/// `setRequestFieldNaming`. Hiçbiri çağrılmazsa SDK eskisi gibi Yerli Navigasyon gateway'ine
/// token ile gider.
enum ServicesOptV2Routing {
    /// Rota isteklerinin yetkisini kurar. Token alınamazsa (yalnız gateway modunda) false döner.
    @discardableResult
    static func configureAuthorization(on builder: YBGatewayNavigationBundleBuilder?) -> Bool {
        guard Constants.API.useServicesOptV2Routing else {
            // Yerli Navigasyon gateway'i: değişmedi.
            guard let tokenManager = GatewayAuthConfigurator.configure() else { return false }
            builder?.setTokenManager(tokenManager)
            return true
        }
        switch Constants.API.servicesOptMode {
        case .apiKeyOnly:
            // Yeni yöntem: yollar ve alan adları Yerli Navigasyon ile aynı, yalnız yetki apiKey.
            // Token yöneticisi verilmez; Authorization başlığı gönderilmez.
            builder?.setApiKey(Constants.API.routingApiKey)
        case .v2Paths:
            // Ara yöntem: tek çağrı ile üç V2 yolu + apiKey; alanlar snake_case.
            builder?.useServicesOptV2(Constants.API.routingApiKey)
            builder?.setRequestFieldNaming("snake_case")
            // Aynı ayarlar tek tek de verilebilir:
            //   builder?.setRouteEndpoint("/api/v2/Basar/BasarRouting")
            //   builder?.setRouteDetailEndpoint("/api/v2/Basar/RouteDetail")
            //   builder?.setRouteProgressEndpoint("/api/v2/Basar/RouteProgress")
            //   builder?.setApiKey(Constants.API.routingApiKey)
        }
        return true
    }
}
