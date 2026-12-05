package com.basarsoft.connectedyolbil.screens.map.navigation

import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.constants.BaseSettings.ServicesOptMode
import com.basarsoft.yolbil.auth.GatewayTokenManager
import com.basarsoft.yolbil.navigation.GatewayNavigationBundleBuilder

/**
 * BiTaksi örneği: SDK'nın V2 (Gateway) rota akışını servicesopt'a apiKey ile bağlar.
 *
 * SDK 3.0.13-rc.1 ile gelen ayarlar: `setApiKey`, `useServicesOptV2`, `setRouteEndpoint`,
 * `setRequestFieldNaming`. Hiçbiri çağrılmazsa SDK eskisi gibi Yerli Navigasyon gateway'ine
 * token ile gider.
 */
object ServicesOptV2Routing {
    /** Rota isteklerinin yetkisini kurar. */
    fun configureAuthorization(builder: GatewayNavigationBundleBuilder) {
        if (!BaseSettings.USE_SERVICESOPT_V2_ROUTING) {
            // Yerli Navigasyon gateway'i: değişmedi.
            builder.setTokenManager(GatewayTokenManager.getSharedInstance())
            return
        }
        when (BaseSettings.SERVICESOPT_MODE) {
            ServicesOptMode.API_KEY_ONLY -> {
                // Yeni yöntem: yollar ve alan adları Yerli Navigasyon ile aynı, yalnız yetki apiKey.
                // Token yöneticisi verilmez; Authorization başlığı gönderilmez.
                builder.setApiKey(BaseSettings.API_KEY)
            }
            ServicesOptMode.V2_PATHS -> {
                // Ara yöntem: tek çağrı ile üç V2 yolu + apiKey; alanlar snake_case.
                builder.useServicesOptV2(BaseSettings.API_KEY)
                builder.setRequestFieldNaming("snake_case")
                // Aynı ayarlar tek tek de verilebilir:
                //   builder.setRouteEndpoint("/api/v2/Basar/BasarRouting")
                //   builder.setRouteDetailEndpoint("/api/v2/Basar/RouteDetail")
                //   builder.setRouteProgressEndpoint("/api/v2/Basar/RouteProgress")
                //   builder.setApiKey(BaseSettings.API_KEY)
            }
        }
    }
}
