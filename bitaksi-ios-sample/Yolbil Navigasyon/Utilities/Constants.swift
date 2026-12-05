import Foundation

/// Application constants
enum Constants {
    enum Map {
        static let defaultZoom: Float = 16.0
        static let closeZoom: Float = 16.0      // Yakın görünüm (sokak seviyesi)
        static let veryCloseZoom: Float = 18.0  // Çok yakın görünüm (bina seviyesi)
        static let trackingZoom: Float = 17.0   // Konum takibi için zoom seviyesi
        static let navigationZoom: Float = 20.0 // Navigasyon için yakın zoom (Android: max zoom 20)
        static let phoneNavigationStartZoom: Float = 20.0
        static let phoneNavigationRefocusZoom: Float = 19.0
        // Android (25f752bb): navigasyon kamerası her mesafede 65° eğimle çalışır.
        static let phoneNavigationRefocusTilt: Float = 65.0
        static let animationDuration: Float = 0.5
        // Android (c554a8e3): setFollowBlueDot geçişleri 1 sn.
        static let followBlueDotDuration: Float = 1.0
        static let blueDotSize: Float = 48.0
        // CarPlay'de ekran yoğunluğuna göre telefonla aynı görünür boyut.
        static let carPlayBlueDotSize: Float = 48.0
        static let carPlayPedestrianCenterSize: Float = 25.0
        static let carPlayLowAccuracyFontSize: Float = 4.0
        static let phoneSnapDistanceMeters: Double = 20.0
        static let carPlaySnapDistanceMeters: Double = 15.0
        static let freeRoamRoadSnapDistanceMeters: Double = 20.0
        // Android: onNavigationWillRecalculate → setMaxSnapDistanceMeter(15.0)
        static let recalculatingSnapDistanceMeters: Double = 15.0
        // Android Auto: setLocationFollowAnchorRatio(ScreenPos(0.5f, 0.60f))
        static let carPlayFollowAnchorRatioY: Float = 0.60
        // Güvenli alan bildirilmeden konum işaretini aşağıda tutar.
        static let carPlayIdleFollowAnchorRatioY: Float = 0.80
        // Android Auto (AANavigationUsage.applyNavigationCamera):
        //   progress = clamp((manevraMesafesi - 100) / 1900, 0, 1)
        //   zoom     = taban - 0.5 * progress + profilOfseti
        //   tilt     = mesafeden bağımsız sabit
        //   animasyon süresi = 0.6 sn
        //
        // Eğim Android Auto ile aynı: 50°. Daha küçük değer daha eğimli
        // görünüm demek (90° tepeden bakış), CarPlay 60°'de düze yakın
        // kalıyordu.
        static let carPlayNavigationTilt: Float = 50.0
        // Android Auto tabanı 18.05; CarPlay'de yol ileriyi daha geniş
        // göstersin diye 1.5 kademe uzaklaştırıldı. Yakınlığı buradan
        // ayarlayın: büyütmek yakınlaştırır.
        static let carPlayNavigationBaseZoom: Float = 16.65
        static let carPlayNavigationZoomSpan: Float = 0.5
        static let carPlayNavigationZoomNearDistance: Double = 100.0
        static let carPlayNavigationZoomFarDistance: Double = 2000.0
        /// Android Auto: dynamicManifestDistance okunamazsa 1000 m varsayılır.
        static let carPlayNavigationFallbackCommandDistance: Double = 1000.0
        static let carPlayNavigationCameraDuration: Float = 0.6
        static let navigationFocusDuration: Float = 1.0
        // Android: telefon dikeyde 40, yatayda 25 (MapScreenMapContent);
        // Android Auto sabit 50 (AANavigationUsage).
        static let navigationHeadingDistance: Double = 40.0
        static let navigationHeadingDistanceLandscape: Double = 25.0
        static let carPlayNavigationHeadingDistance: Double = 50.0
        static let navigationFocusOffsetPhonePoints: CGFloat = 80.0
        static let navigationFocusOffsetTabletPoints: CGFloat = 250.0
        
        // Tilt (eğim) değerleri 
        static let navigationTilt: Float = 65.0  // Navigasyon başlangıcı için eğim (Android: 65)
        static let defaultTilt: Float = 90.0     // Varsayılan (düz görünüm)
        
        // Rotation animation duration
        static let rotationDuration: Float = 0.6
        
        // Zoom limits
        // Android: options.setZoomRange(MapRange(4f, 20f))
        static let minZoomLevel: Float = 4.0
        static let maxZoomLevel: Float = 20.0   // max zoom
        static let zoomStep: Float = 1.0        // Her zoom adımında kaç seviye

        // Route overview (tüm güzergâhı ekrana sığdırma)
        static let routeOverviewEdgePadding: CGFloat = 32
        static let routeOverviewTopPadding: CGFloat = 130
        static let routeOverviewBottomPadding: CGFloat = 220
        static let routeOverviewCameraDuration: Float = 0.4
        static let routeOverviewTilt: Float = 90
    }
    enum Navigation {
        // Android: BETTER_ROUTE_OFFER_TIMEOUT_MILLIS (telefon prompt'u ve Android Auto alert'i aynı süreyi kullanır)
        static let betterRouteOfferTimeoutSeconds: Double = 15
        static let betterRouteDismissGraceSeconds: Double = 1
        static let recalculateDeviationThresholdMeters: Double = 40.0
        // Yaya rotası için daha kısa yeniden hesaplama eşiği; araç/kamyon 40 m'de kalır.
        static let pedestrianRecalculateDeviationThresholdMeters: Double = 20.0
        // Ara durak "ulaşıldı" eşiği (kuş uçuşu). Yaya: 10 m; araç/kamyon 50 m.
        static let intermediateStopReachedThresholdMeters: Double = 50.0
        static let pedestrianIntermediateStopReachedThresholdMeters: Double = 10.0
        static let maximumAcceptedHorizontalAccuracyMeters: Double = 50.0
        static let bottomSheetCornerRadius: CGFloat = 20
    }
    enum Location {
        static let defaultLatitude: Double = 39.91
        static let defaultLongitude: Double = 32.789
    }
    enum API {
        // iOS remote config JSON URL
        static let useRemoteConfig = true
        static let remoteConfigURL = "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/remote-api-config-ios.json"

        private static func remoteValue(_ remote: String?, default defaultValue: String) -> String {
            if !useRemoteConfig {
                return defaultValue
            }
            if let remote, !remote.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                return remote
            }
            return defaultValue
        }

        private static func remoteValue(_ remote: Int?, default defaultValue: Int) -> Int {
            guard useRemoteConfig, let remote else {
                return defaultValue
            }
            return remote
        }

        private static func remoteValue(_ remote: Bool?, default defaultValue: Bool) -> Bool {
            guard useRemoteConfig, let remote else {
                return defaultValue
            }
            return remote
        }

        // Base host
        static var host: String { remoteValue(RemoteConfigManager.shared.current?.host, default: "https://bms.basarsoft.com.tr") }
        // Service base URL (for API calls)
        static var serviceHost: String { remoteValue(RemoteConfigManager.shared.current?.serviceHost, default: "https://bms.basarsoft.com.tr/Service") }
        // Search gateway base URL (matches connected Android app)
        static let searchGatewayBaseURLDefault = "https://yn-stage.basarsoft.com.tr"
        static var searchGatewayBaseURL: String { remoteValue(RemoteConfigManager.shared.current?.searchGatewayBaseURL, default: searchGatewayBaseURLDefault) }
        static var navigationGatewayBaseURL: String { searchGatewayBaseURL }
        // BiTaksi V2: SDK'nın V2 (Gateway) rota akışı açık; rota, rota detayı ve rota ilerleme
        // istekleri servicesopt V2 uçlarına apiKey ile gider (SDK 3.0.13-rc.1, ServicesOptV2Routing).
        static let useGatewayNavigation = true
        /// true: servicesopt V2 (apiKey). false: Yerli Navigasyon gateway'i (token) — önceki davranış.
        static let useServicesOptV2Routing = true
        /// servicesopt'a bağlanma yöntemi (bkz. ServicesOptV2Routing).
        enum ServicesOptMode {
            /// Yeni yöntem: istek yapısı Yerli Navigasyon ile aynı (`/route-service/api/route…`, camelCase),
            /// yalnız yetki apiKey. servicesopt detay ve ilerleme uçlarını da bu yollara taşıyınca kullanılır
            /// (05.12.2026 itibarıyla rota çalışıyor, detay/ilerleme 404).
            case apiKeyOnly
            /// Ara yöntem: `/api/v2/Basar/...` yolları + snake_case alanlar + apiKey. Bugün uçtan uca çalışan.
            case v2Paths
        }
        static let servicesOptMode: ServicesOptMode = .apiKeyOnly
        /// servicesopt V2 adresi. Uzaktan yapılandırmadaki `routingHost` (V1) bunu değiştirmez.
        static let servicesOptV2BaseURL = "https://servicesopt.basarsoft.com.tr"
        /// Rota servisi adresi: V2 akışının rota/detay/ilerleme isteklerinin gittiği yer.
        static var navigationRouteBaseURL: String { useServicesOptV2Routing ? servicesOptV2BaseURL : navigationGatewayBaseURL }
        /// Token isteyen gateway özellikleri (hız denetimi, gişe eşleme, rota üstü trafik olayları)
        /// rota servisinin adresini kullanır; apiKey servisinde yokturlar.
        static var gatewayTokenFeaturesEnabled: Bool { useGatewayNavigation && !useServicesOptV2Routing }
        static let gatewayNavigationMode: Int32 = 2
        static let gatewayAllowUturns = false
        static let gatewaySnapAvoidance = true
        static let gatewayGetSegments = true
        static let gatewayManifestProfile = ""
        static let gatewayMaxAlternatives: Int32 = 2
        static let gatewayRouteProgressIntervalSeconds: Int32 = 10
        // Android: betterRouteCheckIntervalSeconds = 180 (YolbilNavigationUsage / AANavigationUsage)
        static let gatewayBetterRouteCheckIntervalSeconds: Int32 = 180
        static var gatewayUserTokenEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.gatewayUserTokenEndpoint, default: "/user-service/api/token") }
        static var searchGuestTokenEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchGuestTokenEndpoint, default: "/user-service/api/token/guest") }
        static var searchRefreshTokenEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchRefreshTokenEndpoint, default: "/user-service/api/token/refresh") }
        static var gatewayLogoutTokenEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.gatewayLogoutTokenEndpoint, default: "/user-service/api/token/logout") }
        static var gatewayValidateTokenEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.gatewayValidateTokenEndpoint, default: "/user-service/api/token/validate") }
        static var gatewayTokenConnectionTimeoutSeconds: Int { remoteValue(RemoteConfigManager.shared.current?.gatewayTokenConnectionTimeoutSeconds, default: 5) }
        static var gatewayTokenRequestTimeoutSeconds: Int { remoteValue(RemoteConfigManager.shared.current?.gatewayTokenRequestTimeoutSeconds, default: 10) }
        /// Favorite ETA matrix requests are a background convenience, so they time out quickly.
        static let favoriteEtaTimeoutMilliseconds = 15000
        static var gatewayTokenRefreshLeewaySeconds: Int { remoteValue(RemoteConfigManager.shared.current?.gatewayTokenRefreshLeewaySeconds, default: 60) }
        static var gatewayTokenDebugLogging: Bool { remoteValue(RemoteConfigManager.shared.current?.gatewayTokenDebugLogging, default: false) }
        static var searchEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchEndpoint, default: "/address-service/api/address/search") }
        static var searchAdvancedEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchAdvancedEndpoint, default: "/address-service/api/address/search-advanced") }
        static var searchGetEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchGetEndpoint, default: "/address-service/api/address/get") }
        static var searchCategoriesEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchCategoriesEndpoint, default: "/address-service/api/category/categories") }
        static var searchBrandsEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchBrandsEndpoint, default: "/address-service/api/category/brands") }
        static var searchAttributesEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchAttributesEndpoint, default: "/address-service/api/category/attributes") }
        static var searchDeleteHistoryEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchDeleteHistoryEndpoint, default: "") }
        static var searchReverseGeocodeEndpoint: String { remoteValue(RemoteConfigManager.shared.current?.searchReverseGeocodeEndpoint, default: "/address-service/api/address/reverse-geocode") }
        static var searchDefaultLanguage: String { remoteValue(RemoteConfigManager.shared.current?.searchDefaultLanguage, default: "tr") }
        // Routing host (prod, same as Android). The dev host returns wrong
        // truck/pedestrian routes.
        static var routingHost: String { remoteValue(RemoteConfigManager.shared.current?.routingHost, default: "https://servicesopt.basarsoft.com.tr") }
        // API key for the routing service
        static let routingApiKey = "YOUR_SERVICESOPT_API_KEY"
        // Routing endpoint
        static var routingBasePath: String { remoteValue(RemoteConfigManager.shared.current?.routingBasePath, default: "/service/api/v1/Routing/BasarRouting") }
        // Raster tile base (Default altlık)
        static var mapBasePath: String { remoteValue(RemoteConfigManager.shared.current?.mapBasePath, default: "/service/api/v1/map/Default") }
        // Vector tile base (PBF format for vector tiles)
        static var vectorTileBasePath: String { remoteValue(RemoteConfigManager.shared.current?.vectorTileBasePath, default: "/Service/api/v1/VectorMap/Pbf") }
        // AutoSuggestion endpoint (for address search)
        static var autoSuggestionPath: String { remoteValue(RemoteConfigManager.shared.current?.autoSuggestionPath, default: "/api/v1/autosuggestion/Search") }
        // Advanced POI Search endpoint (for category-based POI search)
        static var advancedPoiSearchPath: String { remoteValue(RemoteConfigManager.shared.current?.advancedPoiSearchPath, default: "/api/v1/POI/AdvancedPoiSearch") }
        // Pharmacy endpoint (all pharmacies / night pharmacies)
        static var pharmacyPath: String { remoteValue(RemoteConfigManager.shared.current?.pharmacyPath, default: "/api/v1/POI/GetAllAndNightPharmacy") }
        // Uydu görünümü raster tile şablonu
        static var satelliteTileURL: String { remoteValue(RemoteConfigManager.shared.current?.satelliteTileURL, default: "https://d3d2rjlfumoj0p.cloudfront.net/satellite/final/2026/10/{zoom}/{x}/{y}.png") }
        // For tiles and services we may append appcode/accid as query params where needed
        static var baseURL: String { host + mapBasePath }
        static var vectorTileURL: String { host + vectorTileBasePath }
        // Türkiye ve dünya altlıkları ayrı adreslerden alınıp tek kaynakta birleştirilir.
        static var basarMapTilesURL: String {
            let value = "https://yn-stage.basarsoft.com.tr/map-service/tiles/basarmaptiles-2.0.6-mobile/{z}/{x}/{y}.pbf"
            return remoteValue(RemoteConfigManager.shared.current?.baseTileUrlPbf, default: value)
        }
        static var worldMapTilesURL: String {
            remoteValue(
                RemoteConfigManager.shared.current?.worldTileUrlPbf,
                default: "https://yn-stage.basarsoft.com.tr/map-service/tiles/basarmaptiles-dunya/{zoom}/{x}/{y}.pbf"
            )
        }
        static let basarMapTilesMinZoom: Int32 = 0
        static let basarMapTilesMaxZoom: Int32 = 15
        static let worldMapTilesMinZoom: Int32 = 0
        static let worldMapTilesMaxZoom: Int32 = 10
        static let appCode = "YOUR_VECTOR_TILE_APP_CODE"
        static let accountId = "YOUR_VECTOR_TILE_ACCOUNT_ID"
        // Search API limit
        static let searchLimit = 20
        // Search type (5 = all types according to reference)
        static let searchType = 5
        // Optional: Mapbox access token for fallback online geocoding
        static let mapboxAccessToken: String = ""
        
        // Live Traffic
        static let liveTrafficAccId = "YOUR_LIVE_TRAFFIC_ACCOUNT_ID"
        static let liveTrafficAppCode = "YOUR_LIVE_TRAFFIC_APP_CODE"

        // Feedback / Incident reporting
        static var feedbackBaseURL: String {
            remoteValue(RemoteConfigManager.shared.current?.feedbackBaseURL, default: "https://feedback.basarsoft.com.tr:444/")
        }
        static let feedbackCustomerId = "YOLBIL"
        static let feedbackIssueCreatePath = "api/v1/Issue/Create"
        static var versionControlURL: String {
            remoteValue(
                RemoteConfigManager.shared.current?.versionControlUrl,
                default: "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/version_manager_ios.json"
            )
        }
        static var releaseNotesURL: String {
            remoteValue(
                RemoteConfigManager.shared.current?.releaseNotesUrl,
                default: "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/release_notes.json"
            )
        }
        static var vehicleDownloadURL: String {
            remoteValue(
                RemoteConfigManager.shared.current?.vehicleDownloadUrl,
                default: "https://artifactory.basarsoft.com.tr/artifactory/gradle-apk-release-local/com/basarsoft/yolbilconnected/config/model.zip"
            )
        }
        static var liveTrafficTileURL: String {
            remoteValue(
                RemoteConfigManager.shared.current?.liveTrafficTileURL,
                default: "https://yn-stage.basarsoft.com.tr/map-service/traffic/live/{z}/{x}/{y}.mvt"
            )
        }
    }
}
