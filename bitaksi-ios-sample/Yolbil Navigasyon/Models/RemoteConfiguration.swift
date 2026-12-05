//
//  RemoteConfiguration.swift
//  Yolbil Navigasyon
//

import Foundation

struct RemoteConfiguration: Codable {
    let host: String?
    let serviceHost: String?
    let searchGatewayBaseURL: String?
    let gatewayUserTokenEndpoint: String?
    let searchGuestTokenEndpoint: String?
    let searchRefreshTokenEndpoint: String?
    let gatewayLogoutTokenEndpoint: String?
    let gatewayValidateTokenEndpoint: String?
    let gatewayTokenConnectionTimeoutSeconds: Int?
    let gatewayTokenRequestTimeoutSeconds: Int?
    let gatewayTokenRefreshLeewaySeconds: Int?
    let gatewayTokenDebugLogging: Bool?
    let searchEndpoint: String?
    let searchAdvancedEndpoint: String?
    let searchCategoriesEndpoint: String?
    let searchBrandsEndpoint: String?
    let searchAttributesEndpoint: String?
    let searchGetEndpoint: String?
    let searchDeleteHistoryEndpoint: String?
    let searchReverseGeocodeEndpoint: String?
    let searchDefaultLanguage: String?
    let routingHost: String?
    let routingBasePath: String?
    let mapBasePath: String?
    let vectorTileBasePath: String?
    let baseTileUrlPbf: String?
    let worldTileUrlPbf: String?
    let autoSuggestionPath: String?
    let advancedPoiSearchPath: String?
    let pharmacyPath: String?
    let satelliteTileURL: String?
    let liveTrafficTileURL: String?
    let versionControlUrl: String?
    let releaseNotesUrl: String?
    let feedbackBaseURL: String?
    let vehicleDownloadUrl: String?
}
