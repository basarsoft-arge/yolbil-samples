package com.basarsoft.connectedyolbil.core.update

// Sürüm bilgisini toplayıp repository ve evaluator katmanlarını birleştiren servis katmanıdır.

import android.content.Context
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import com.basarsoft.connectedyolbil.core.update.AppUpdateResult
import com.basarsoft.connectedyolbil.core.update.UpdateType
import com.basarsoft.connectedyolbil.core.update.VersionInfo

class UpdateManager(
    private val repository: UpdateRepository = UpdateRepository.create()
) {
    suspend fun getReleaseNote(appVersion: String): ReleaseNoteDto? {
        val release = repository.fetchReleaseNotes()
        if (
            !release.enabled ||
            release.version != appVersion ||
            release.id.isBlank() ||
            release.title.isBlank()
        ) return null

        val items = release.items.filter { it.isNotBlank() }
        return release.copy(items = items).takeIf { items.isNotEmpty() }
    }

    suspend fun check(context: Context): AppUpdateResult {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val deviceVersionName = VersionInfo.fromString(packageInfo.versionName)
        val deviceVersionCode = PackageInfoCompat.getLongVersionCode(packageInfo)
        Log.d(TAG_UPDATE_MANAGER, "Device versionName=${deviceVersionName.raw}, versionCode=$deviceVersionCode")

        val dto = repository.fetchVersionConfig()
        val serverVersion = VersionInfo.fromString(dto.version)
        val serverVersionCode = dto.versionCode
        Log.d(TAG_UPDATE_MANAGER, "Server versionName=${serverVersion.raw}, versionCode=${serverVersionCode ?: "<null>"}")

        val type: UpdateType = if (serverVersionCode != null) {
            UpdateEvaluator.evaluate(deviceVersionCode, serverVersionCode)
        } else {
            // Fallback to legacy semver evaluation if versionCode is not provided by server
            UpdateEvaluator.evaluate(deviceVersionName, serverVersion)
        }
        Log.d(TAG_UPDATE_MANAGER, "Evaluated type=$type (versionCode-first), forceUpdate=${dto.forceUpdate}")

        val extraMap = mutableMapOf<String, Any>()
        dto.description?.let { extraMap["description"] = it }
        dto.releaseDate?.let { extraMap["releaseDate"] = it }

        return AppUpdateResult(
            deviceVersion = deviceVersionName,
            serverVersion = serverVersion,
            deviceVersionCode = deviceVersionCode,
            serverVersionCode = serverVersionCode,
            forceUpdate = dto.forceUpdate,
            updateType = type,
            redirectUrl = dto.redirectUrl,
            extra = extraMap,
            checked = true
        )
    }

    companion object {
        private const val TAG_UPDATE_MANAGER = "UpdateManager"
    }
}
