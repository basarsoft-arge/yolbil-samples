package com.basarsoft.connectedyolbil.config

import android.util.Log
import com.google.gson.Gson
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

data class RemoteConfigDto(
    val offlineMapDownloadUrl: String? = null,
    val offlineTileVersionUrl: String? = null,
    val baseUrl: String? = null,
    val baseUrlService: String? = null,
    val searchGatewayBaseUrl: String? = null,
    val gatewayUserTokenEndpoint: String? = null,
    val searchGuestTokenEndpoint: String? = null,
    val searchRefreshTokenEndpoint: String? = null,
    val gatewayLogoutTokenEndpoint: String? = null,
    val gatewayValidateTokenEndpoint: String? = null,
    val gatewayTokenConnectionTimeoutSeconds: Int? = null,
    val gatewayTokenRequestTimeoutSeconds: Int? = null,
    val gatewayTokenRefreshLeewaySeconds: Int? = null,
    val gatewayTokenDebugLogging: Boolean? = null,
    val searchEndpoint: String? = null,
    val searchAdvancedEndpoint: String? = null,
    val searchGetEndpoint: String? = null,
    val searchReverseGeocodeEndpoint: String? = null,
    val searchDeleteHistoryEndpoint: String? = null,
    val searchCategoriesEndpoint: String? = null,
    val searchBrandsEndpoint: String? = null,
    val searchAttributesEndpoint: String? = null,
    val baseTileUrl: String? = null,
    val darkModeBaseTileUrl: String? = null,
    val baseTileUrlPbf: String? = null,
    val worldTileUrlPbf: String? = null,
    val satelliteTileUrl: String? = null,
    val liveTrafficTileUrl: String? = null,
    val versionControlUrl: String? = null,
    val vehicleDownloadUrl: String? = null
)

object RemoteConfigManager {
    private const val TAG = "RemoteConfigManager"
    private const val LOAD_TIMEOUT_SECONDS = 5L

    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var remoteConfig: RemoteConfigDto? = null

    val current: RemoteConfigDto?
        get() = remoteConfig

    val isLoaded: Boolean
        get() = remoteConfig != null

    fun load(remoteConfigUrl: String): Boolean {
        if (remoteConfigUrl.isBlank()) {
            Log.d(TAG, "Remote config URL is empty. Falling back to BaseSettings defaults.")
            remoteConfig = null
            return false
        }

        val executor = Executors.newSingleThreadExecutor()
        val future: Future<Boolean> = executor.submit<Boolean> {
            fetchRemoteConfig(remoteConfigUrl)
        }

        return try {
            future.get(LOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        } catch (throwable: Throwable) {
            future.cancel(true)
            remoteConfig = null
            Log.e(TAG, "Remote config load failed. BaseSettings defaults will be used.", throwable)
            false
        } finally {
            executor.shutdownNow()
        }
    }

    private fun fetchRemoteConfig(remoteConfigUrl: String): Boolean {
        return runCatching {
            val request = Request.Builder()
                .url(remoteConfigUrl)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Remote config request failed with code ${response.code}")
                }

                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    error("Remote config response body is empty")
                }

                val parsed = gson.fromJson(body, RemoteConfigDto::class.java)
                    ?: error("Remote config response could not be parsed")

                remoteConfig = parsed
                Log.d(TAG, "Remote config loaded successfully from $remoteConfigUrl")
                Log.d(TAG, "Remote config payload: $parsed")
                true
            }
        }.getOrElse { throwable ->
            remoteConfig = null
            Log.e(TAG, "Remote config load failed. BaseSettings defaults will be used.", throwable)
            false
        }
    }
}
