package com.basarsoft.connectedyolbil.core.update

// Uzak sürüm yapılandırmasını ağ üzerinden indirip ham veri olarak sağlayan repository'dir.

import android.util.Log
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import com.basarsoft.connectedyolbil.constants.BaseSettings

class UpdateRepository(
    private val api: UpdateApi
) {
    suspend fun fetchVersionConfig(): VersionConfigDto {
        Log.d(TAG_UPDATE_REPO, "Fetching version config from ${BaseSettings.VERSION_CONTROL_URL}")
        return api.getVersionConfig(BaseSettings.VERSION_CONTROL_URL)
    }

    suspend fun fetchReleaseNotes(): ReleaseNoteDto {
        Log.d(TAG_UPDATE_REPO, "Fetching release notes from ${BaseSettings.RELEASE_NOTES_URL}")
        return api.getReleaseNotes(BaseSettings.RELEASE_NOTES_URL)
    }

    companion object {
        private const val TAG_UPDATE_REPO = "UpdateManager"

        fun create(): UpdateRepository {
            val baseUrl = ensureBaseUrl(BaseSettings.VERSION_CONTROL_URL)
            val retrofit = Retrofit.Builder()
                .baseUrl(baseUrl)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
            val api = retrofit.create(UpdateApi::class.java)
            return UpdateRepository(api)
        }

        private fun ensureBaseUrl(fullUrl: String): String {
            val idx = fullUrl.lastIndexOf('/')
            return if (idx > 0) fullUrl.substring(0, idx + 1) else fullUrl
        }
    }
}
