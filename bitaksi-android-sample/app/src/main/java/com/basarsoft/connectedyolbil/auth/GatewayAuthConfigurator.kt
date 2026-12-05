package com.basarsoft.connectedyolbil.auth

import android.util.Log
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.crashlytics.CrashlyticsReporter
import com.basarsoft.yolbil.auth.GatewayTokenListener
import com.basarsoft.yolbil.auth.GatewayTokenManager
import com.basarsoft.yolbil.auth.GatewayTokenType

/** Configures the single SDK token session shared by search and navigation. */
object GatewayAuthConfigurator {
    private const val TAG = "GatewayAuth"

    fun configure(): GatewayTokenManager =
        GatewayTokenManager.getSharedInstance().apply {
            setBaseUrl(BaseSettings.NAVIGATION_GATEWAY_BASE_URL)
            setUserTokenEndpoint(BaseSettings.GATEWAY_USER_TOKEN_ENDPOINT)
            setGuestTokenEndpoint(BaseSettings.SEARCH_GUEST_TOKEN_ENDPOINT)
            setRefreshTokenEndpoint(BaseSettings.SEARCH_REFRESH_TOKEN_ENDPOINT)
            setLogoutEndpoint(BaseSettings.GATEWAY_LOGOUT_TOKEN_ENDPOINT)
            setValidateTokenEndpoint(BaseSettings.GATEWAY_VALIDATE_TOKEN_ENDPOINT)
            setNetworkTimeouts(
                BaseSettings.GATEWAY_TOKEN_CONNECTION_TIMEOUT_SECONDS,
                BaseSettings.GATEWAY_TOKEN_REQUEST_TIMEOUT_SECONDS
            )
            setRefreshLeewaySeconds(BaseSettings.GATEWAY_TOKEN_REFRESH_LEEWAY_SECONDS)
            setTokenType(GatewayTokenType.AUTO_GUEST)
            setDebugLoggingEnabled(BaseSettings.GATEWAY_TOKEN_DEBUG_LOGGING)
            setListener(object : GatewayTokenListener() {
                override fun onExternalTokenRequired(tokenType: GatewayTokenType, reason: String) {
                    // reason is logged locally only — not forwarded to Crashlytics
                    Log.w(TAG, "onExternalTokenRequired: tokenType=$tokenType reason=$reason")
                    CrashlyticsReporter.reportAuthError(
                        throwable = RuntimeException("External token required: tokenType=${tokenType.name}"),
                        endpointName = "token/${tokenType.name.lowercase()}"
                    )
                }
            })
        }
}
