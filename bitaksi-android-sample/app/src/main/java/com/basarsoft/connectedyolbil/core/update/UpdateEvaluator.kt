package com.basarsoft.connectedyolbil.core.update

// Yerel ve uzak sürüm bilgisini karşılaştırıp güncelleme tipini belirler.

import com.basarsoft.connectedyolbil.core.update.UpdateType
import com.basarsoft.connectedyolbil.core.update.VersionInfo

object UpdateEvaluator {
    // Legacy semver-based evaluation (kept for reference/backward-compat)
    fun evaluate(device: VersionInfo, server: VersionInfo): UpdateType {
        return when {
            device.major < server.major -> UpdateType.MAJOR
            device.major == server.major && device.minor < server.minor -> UpdateType.MINOR
            device.major == server.major && device.minor == server.minor && device.patch < server.patch -> UpdateType.PATCH
            else -> UpdateType.NONE
        }
    }

    // New versionCode-based evaluation
    fun evaluate(deviceCode: Long, serverCode: Long): UpdateType {
        return if (deviceCode < serverCode) UpdateType.PATCH else UpdateType.NONE
    }
}
