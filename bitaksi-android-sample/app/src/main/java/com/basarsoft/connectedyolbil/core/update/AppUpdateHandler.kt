package com.basarsoft.connectedyolbil.core.update

// Uygulama sürüm kontrolünü yapıp güncelleme sonucunu üst katmana taşıyan yardımcıdır.

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.basarsoft.connectedyolbil.core.update.UpdateManager
 

data class VersionInfo(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val raw: String
) {
    companion object {
        fun fromString(version: String?): VersionInfo {
            val parts = version?.split(".") ?: listOf()
            return VersionInfo(
                major = parts.getOrNull(0)?.toIntOrNull() ?: 0,
                minor = parts.getOrNull(1)?.toIntOrNull() ?: 0,
                patch = parts.getOrNull(2)?.toIntOrNull() ?: 0,
                raw = version ?: "0.0.0"
            )
        }
    }
}

enum class UpdateType {
    NONE, PATCH, MINOR, MAJOR
}

data class AppUpdateResult(
    val deviceVersion: VersionInfo,
    val serverVersion: VersionInfo,
    val deviceVersionCode: Long? = null,
    val serverVersionCode: Long? = null,
    val forceUpdate: Boolean = false,
    val updateType: UpdateType,
    val redirectUrl: String? = null,
    val extra: Map<String, Any>? = null,
    // Sürüm kontrolü tamamlandı mı? Release note'un erken açılmaması için kullanılır.
    val checked: Boolean = false
)

class AppUpdateHandler(private val context: Context) {
    suspend fun checkForUpdate(): AppUpdateResult = withContext(Dispatchers.IO) {
        Log.d(TAG_APP_UPDATE, "Checking for app update via UpdateManager...")
        UpdateManager().check(context)
    }
}

private const val TAG_APP_UPDATE = "AppUpdateHandler"
