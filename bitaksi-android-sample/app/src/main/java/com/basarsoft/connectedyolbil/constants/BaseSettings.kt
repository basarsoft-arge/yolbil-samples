package com.basarsoft.connectedyolbil.constants

// Uygulama genelinde tekrar kullanilan sabitler ve enum tanimlarini icerir.

import android.content.Context
import android.util.Log
import com.basarsoft.connectedyolbil.config.RemoteConfigManager
import java.io.File

object BaseSettings {
    private const val TAG = "BaseSettings"

    const val USE_REMOTE_CONFIG = true
    const val REMOTE_CONFIG_URL =
        "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/remote-config-android.json"

    // Bu tile URL'leri credential ile lokal sabitlerden uretilir.
    private const val INTERNAL_BASE_TILE_URL_TEMPLATE =
        "https://bms.basarsoft.com.tr/service/api/v1/map/Default?appcode={appCode}&accid={accId}&&x={x}&y={y}&z={zoom}"
    private const val INTERNAL_DARK_MODE_BASE_TILE_URL_TEMPLATE =
        "https://bms.basarsoft.com.tr/service/api/v1/map/DarkMap?appcode={appCode}&accid={accId}&&x={x}&y={y}&z={zoom}"
    private const val DEFAULT_BASE_TILE_URL_PBF_TEMPLATE =
        "https://yn-stage.basarsoft.com.tr/map-service/tiles/basarmaptiles-2.0.6-mobile/{z}/{x}/{y}.pbf"
    private const val DEFAULT_WORLD_TILE_URL_PBF_TEMPLATE =
        "https://yn-stage.basarsoft.com.tr/map-service/tiles/basarmaptiles-dunya/{zoom}/{x}/{y}.pbf"
    private const val DEFAULT_LIVE_TRAFFIC_TILE_URL_TEMPLATE =
        "https://yn-stage.basarsoft.com.tr/map-service/traffic/live/{z}/{x}/{y}.mvt"

    // Uygulama icinde kullanilan sabit URL'ler.
    private const val DEFAULT_OFFLINE_MAP_DOWNLOAD_URL =
        "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/TR.vtiles"
    private const val DEFAULT_OFFLINE_TILE_VERSION_URL =
        "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/v_tiles.json"
    private const val DEFAULT_VERSION_CONTROL_URL =
        "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/version_manager_android.json"
    const val RELEASE_NOTES_URL =
        "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/release_notes.json"
    private const val DEFAULT_VEHICLE_DOWNLOAD_URL =
        "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/model.zip"

    // Uygulama servis default URL ve endpoint'leri.
    private const val DEFAULT_BASE_URL = "https://services.basarsoft.com.tr"
    private const val DEFAULT_BASE_URL_SERVICE = "https://bms.basarsoft.com.tr/Service/"
    private const val DEFAULT_SEARCH_GATEWAY_BASE_URL = "https://yn-stage.basarsoft.com.tr"
    private const val DEFAULT_GATEWAY_USER_TOKEN_ENDPOINT = "/user-service/api/token"
    private const val DEFAULT_SEARCH_GUEST_TOKEN_ENDPOINT = "/user-service/api/token/guest"
    private const val DEFAULT_SEARCH_REFRESH_TOKEN_ENDPOINT = "/user-service/api/token/refresh"
    private const val DEFAULT_GATEWAY_LOGOUT_TOKEN_ENDPOINT = "/user-service/api/token/logout"
    private const val DEFAULT_GATEWAY_VALIDATE_TOKEN_ENDPOINT = "/user-service/api/token/validate"
    private const val DEFAULT_GATEWAY_TOKEN_CONNECTION_TIMEOUT_SECONDS = 5
    private const val DEFAULT_GATEWAY_TOKEN_REQUEST_TIMEOUT_SECONDS = 10
    private const val DEFAULT_GATEWAY_TOKEN_REFRESH_LEEWAY_SECONDS = 60
    private const val DEFAULT_GATEWAY_TOKEN_DEBUG_LOGGING = true
    private const val DEFAULT_SEARCH_ENDPOINT = "/address-service/api/address/search"
    private const val DEFAULT_SEARCH_ADVANCED_ENDPOINT = "/address-service/api/address/search-advanced"
    private const val DEFAULT_SEARCH_GET_ENDPOINT = "/address-service/api/address/get"
    private const val DEFAULT_SEARCH_REVERSE_GEOCODE_ENDPOINT = "/address-service/api/address/reverse-geocode"
    private const val DEFAULT_SEARCH_DELETE_HISTORY_ENDPOINT = ""
    private const val DEFAULT_SATELLITE_TILE_URL =
        "https://d3d2rjlfumoj0p.cloudfront.net/satellite/map/{z}/{x}/{y}.png "

    // Local credential / sabit değerler.
    const val CACHE_TILE_PATH = "/storage/emulated/0/.cachetile.db"
    const val TILE_ACCOUNT_ID = "YOUR_TILE_ACCOUNT_ID"
    const val TILE_APP_CODE = "YOUR_TILE_APP_CODE"
    const val ACCOUNT_ID = "YOUR_ACCOUNT_ID"
    const val APP_CODE = "YOUR_APP_CODE"
    const val API_KEY = "YOUR_SERVICESOPT_API_KEY"
    const val SEARCH_JWT_TOKEN = ""

    // BiTaksi V2: SDK'nın V2 (Gateway) rota akışının rota, rota detayı ve rota ilerleme istekleri
    // servicesopt'a apiKey ile gider (SDK 3.0.13-rc.1, bkz. ServicesOptV2Routing).
    /** true: servicesopt (apiKey). false: Yerli Navigasyon gateway'i (token) — önceki davranış. */
    const val USE_SERVICESOPT_V2_ROUTING = true
    const val SERVICESOPT_V2_BASE_URL = "https://servicesopt.basarsoft.com.tr"

    /** servicesopt'a bağlanma yöntemi (bkz. ServicesOptV2Routing). */
    enum class ServicesOptMode {
        /**
         * Yeni yöntem: istek yapısı Yerli Navigasyon ile aynı (`/route-service/api/route…`, camelCase),
         * yalnız yetki apiKey. servicesopt detay ve ilerleme uçlarını da bu yollara taşıyınca kullanılır
         * (05.12.2026 itibarıyla rota çalışıyor, detay/ilerleme 404).
         */
        API_KEY_ONLY,

        /** Ara yöntem: `/api/v2/Basar/...` yolları + snake_case alanlar + apiKey. Bugün uçtan uca çalışan. */
        V2_PATHS,
    }

    val SERVICESOPT_MODE = ServicesOptMode.API_KEY_ONLY
    /** Rota servisi adresi: V2 akışının rota/detay/ilerleme isteklerinin gittiği yer. */
    val NAVIGATION_ROUTE_BASE_URL: String
        get() = if (USE_SERVICESOPT_V2_ROUTING) SERVICESOPT_V2_BASE_URL else NAVIGATION_GATEWAY_BASE_URL
    /**
     * Token isteyen gateway özellikleri (hız denetimi, gişe eşleme, rota üstü trafik olayları) rota
     * servisinin adresini kullanır; apiKey servisinde yokturlar.
     */
    const val GATEWAY_TOKEN_FEATURES_ENABLED = !USE_SERVICESOPT_V2_ROUTING
    const val SEARCH_DEFAULT_LANGUAGE = "tr"
    const val VECTOR_TILE_ACCOUNT_ID = "YOUR_VECTOR_TILE_ACCOUNT_ID"
    const val VECTOR_TILE_APP_CODE = "YOUR_VECTOR_TILE_APP_CODE"
    const val LIVE_TRAFFIC_ACC_ID = "YOUR_LIVE_TRAFFIC_ACCOUNT_ID"
    const val LIVE_TRAFFIC_APP_CODE = "YOUR_LIVE_TRAFFIC_APP_CODE"

    // Internal tile URL'leri.
    val BASE_TILE_URL: String
        get() = buildTileUrl(
            remoteValue(
                remote = RemoteConfigManager.current?.baseTileUrl,
                default = INTERNAL_BASE_TILE_URL_TEMPLATE
            )
        )

    val DARK_MODE_BASE_TILE_URL: String
        get() = buildTileUrl(
            remoteValue(
                remote = RemoteConfigManager.current?.darkModeBaseTileUrl,
                default = INTERNAL_DARK_MODE_BASE_TILE_URL_TEMPLATE
            )
        )

    val OFFLINE_MAP_DOWNLOAD_URL: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.offlineMapDownloadUrl,
            default = DEFAULT_OFFLINE_MAP_DOWNLOAD_URL
        )

    val OFFLINE_TILE_VERSION_URL: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.offlineTileVersionUrl,
            default = DEFAULT_OFFLINE_TILE_VERSION_URL
        )

    val BASE_URL: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.baseUrl,
            default = DEFAULT_BASE_URL
        )

    val BASE_URL_SERVICE: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.baseUrlService,
            default = DEFAULT_BASE_URL_SERVICE
        )

    val SEARCH_GATEWAY_BASE_URL: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchGatewayBaseUrl,
            default = DEFAULT_SEARCH_GATEWAY_BASE_URL
        )

    val NAVIGATION_GATEWAY_BASE_URL: String
        get() = SEARCH_GATEWAY_BASE_URL

    val GATEWAY_USER_TOKEN_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.gatewayUserTokenEndpoint,
            default = DEFAULT_GATEWAY_USER_TOKEN_ENDPOINT
        )

    val SEARCH_GUEST_TOKEN_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchGuestTokenEndpoint,
            default = DEFAULT_SEARCH_GUEST_TOKEN_ENDPOINT
        )

    val SEARCH_REFRESH_TOKEN_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchRefreshTokenEndpoint,
            default = DEFAULT_SEARCH_REFRESH_TOKEN_ENDPOINT
        )

    val GATEWAY_LOGOUT_TOKEN_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.gatewayLogoutTokenEndpoint,
            default = DEFAULT_GATEWAY_LOGOUT_TOKEN_ENDPOINT
        )

    val GATEWAY_VALIDATE_TOKEN_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.gatewayValidateTokenEndpoint,
            default = DEFAULT_GATEWAY_VALIDATE_TOKEN_ENDPOINT
        )

    val GATEWAY_TOKEN_CONNECTION_TIMEOUT_SECONDS: Int
        get() = remoteIntValue(
            remote = RemoteConfigManager.current?.gatewayTokenConnectionTimeoutSeconds,
            default = DEFAULT_GATEWAY_TOKEN_CONNECTION_TIMEOUT_SECONDS
        )

    val GATEWAY_TOKEN_REQUEST_TIMEOUT_SECONDS: Int
        get() = remoteIntValue(
            remote = RemoteConfigManager.current?.gatewayTokenRequestTimeoutSeconds,
            default = DEFAULT_GATEWAY_TOKEN_REQUEST_TIMEOUT_SECONDS
        )

    val GATEWAY_TOKEN_REFRESH_LEEWAY_SECONDS: Int
        get() = remoteIntValue(
            remote = RemoteConfigManager.current?.gatewayTokenRefreshLeewaySeconds,
            default = DEFAULT_GATEWAY_TOKEN_REFRESH_LEEWAY_SECONDS
        )

    val GATEWAY_TOKEN_DEBUG_LOGGING: Boolean
        get() = remoteBooleanValue(
            remote = RemoteConfigManager.current?.gatewayTokenDebugLogging,
            default = DEFAULT_GATEWAY_TOKEN_DEBUG_LOGGING
        )

    val SEARCH_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchEndpoint,
            default = DEFAULT_SEARCH_ENDPOINT
        )

    val SEARCH_ADVANCED_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchAdvancedEndpoint,
            default = DEFAULT_SEARCH_ADVANCED_ENDPOINT
        )

    val SEARCH_GET_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchGetEndpoint,
            default = DEFAULT_SEARCH_GET_ENDPOINT
        )

    val SEARCH_REVERSE_GEOCODE_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchReverseGeocodeEndpoint,
            default = DEFAULT_SEARCH_REVERSE_GEOCODE_ENDPOINT
        )

    val SEARCH_DELETE_HISTORY_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchDeleteHistoryEndpoint,
            default = DEFAULT_SEARCH_DELETE_HISTORY_ENDPOINT
        )

    val SEARCH_CATEGORIES_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchCategoriesEndpoint,
            default = "/address-service/api/category/categories"
        )

    val SEARCH_BRANDS_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchBrandsEndpoint,
            default = "/address-service/api/category/brands"
        )

    val SEARCH_ATTRIBUTES_ENDPOINT: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.searchAttributesEndpoint,
            default = "/address-service/api/category/attributes"
        )

    // Template remote'dan gelebilir; credential local kalir.
    val BASE_TILE_URL_PBF: String
        get() = buildVectorTileUrl(
            remoteValue(
                remote = RemoteConfigManager.current?.baseTileUrlPbf,
                default = DEFAULT_BASE_TILE_URL_PBF_TEMPLATE
            )
        )

    val WORLD_TILE_URL_PBF: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.worldTileUrlPbf,
            default = DEFAULT_WORLD_TILE_URL_PBF_TEMPLATE
        )


    val SATELLITE_TILE_URL: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.satelliteTileUrl,
            default = DEFAULT_SATELLITE_TILE_URL
        )

    val VERSION_CONTROL_URL: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.versionControlUrl,
            default = DEFAULT_VERSION_CONTROL_URL
        )

    val LIVE_TRAFFIC_TILE_URL: String
        get() = buildLiveTrafficTileUrl(
            remoteValue(
                remote = RemoteConfigManager.current?.liveTrafficTileUrl,
                default = DEFAULT_LIVE_TRAFFIC_TILE_URL_TEMPLATE
            )
        )

    val VEHICLE_DOWNLOAD_URL: String
        get() = remoteValue(
            remote = RemoteConfigManager.current?.vehicleDownloadUrl,
            default = DEFAULT_VEHICLE_DOWNLOAD_URL
        )

    // Local file system path'leri.
    private const val OFFLINE_SUBDIR = "yolbilxdata"
    private const val OFFLINE_FILE = "TR.vtiles"
    private const val INDOOR_MAP_SUBDIR = "indoor_map"
    const val INDOOR_MBTILES_ASSET = "indoor/ououRcPNsf.mbtiles"
    const val INDOOR_STYLE_ASSET = "indoor/inavistyle.zip"
    private const val INDOOR_MBTILES_FILE = "ououRcPNsf.mbtiles"
    private const val INDOOR_STYLE_FILE = "inavistyle.zip"
    private const val VEHICLE_ASSETS_SUBDIR = "vehicle_assets"

    fun offlineDataDir(context: Context): File = File(context.filesDir, OFFLINE_SUBDIR)

    fun offlineDataFile(context: Context): File = File(offlineDataDir(context), OFFLINE_FILE)

    fun offlineDataPath(context: Context): String = offlineDataFile(context).absolutePath

    fun ensureOfflineDir(context: Context) {
        val dir = offlineDataDir(context)
        if (!dir.exists()) {
            dir.mkdirs()
        }
    }

    fun indoorMapDir(context: Context): File = File(context.filesDir, INDOOR_MAP_SUBDIR)

    fun indoorMbtilesFile(context: Context): File = File(indoorMapDir(context), INDOOR_MBTILES_FILE)

    fun indoorStyleFile(context: Context): File = File(indoorMapDir(context), INDOOR_STYLE_FILE)

    fun ensureIndoorMapDir(context: Context) {
        val dir = indoorMapDir(context)
        if (!dir.exists()) {
            dir.mkdirs()
        }
    }

    fun vehicleAssetsDir(context: Context): File = File(context.filesDir, VEHICLE_ASSETS_SUBDIR)

    private fun buildTileUrl(template: String): String =
        template
            .replace("{appCode}", TILE_APP_CODE)
            .replace("{accId}", TILE_ACCOUNT_ID)

    private fun buildVectorTileUrl(template: String): String =
        template
            .replace("{vectorAccId}", VECTOR_TILE_ACCOUNT_ID)
            .replace("{vectorAppCode}", VECTOR_TILE_APP_CODE)

    private fun buildLiveTrafficTileUrl(template: String): String =
        template
            .replace("{liveTrafficAccId}", LIVE_TRAFFIC_ACC_ID)
            .replace("{liveTrafficAppCode}", LIVE_TRAFFIC_APP_CODE)

    private fun remoteValue(remote: String?, default: String): String {
        if (!USE_REMOTE_CONFIG) {
            return default
        }

        val value = remote?.takeIf { it.isNotBlank() }
        if (value != null) {
            Log.d(TAG, "Using remote config value: $value")
            return value
        }

        if (RemoteConfigManager.isLoaded) {
            Log.d(TAG, "Remote config loaded but value missing/blank. Using default: $default")
        } else {
            Log.d(TAG, "Remote config unavailable. Using default: $default")
        }
        return default
    }

    private fun remoteIntValue(remote: Int?, default: Int): Int {
        if (!USE_REMOTE_CONFIG) {
            return default
        }

        return remote ?: default
    }

    private fun remoteBooleanValue(remote: Boolean?, default: Boolean): Boolean {
        if (!USE_REMOTE_CONFIG) {
            return default
        }

        return remote ?: default
    }
}
