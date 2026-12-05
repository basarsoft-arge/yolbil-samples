package com.basarsoft.connectedyolbil.license

// Lisans kontrolu ve lisans sonuc modelini yoneten siniflari icerir.

import android.content.Context
import com.basarsoft.connectedyolbil.core.network.NetworkUtils
import java.io.File

object LicenseManager {
    private const val LICENSE_FILE_NAME = "license.dat"

    fun checkLicense(context: Context, projectId: Int, apiKey: String): LicenseResult {
        if (projectId <= 0 || apiKey.isBlank()) {
            return LicenseResult.NOT_FOUND
        }

        if (!NetworkUtils.isInternetAvailable(context)) {
            return LicenseResult.NETWORK_ERROR
        }

        return try {
            val licenseFile = File(context.filesDir, LICENSE_FILE_NAME)
            if (!licenseFile.exists()) {
                return LicenseResult.NOT_FOUND
            }

            val content = licenseFile.readText().trim()
            if (content.isBlank()) {
                return LicenseResult.INVALID_HASH
            }

            when {
                content.contains("EXPIRED", ignoreCase = true) -> LicenseResult.UNAUTHORIZED
                content.contains("INVALID", ignoreCase = true) -> LicenseResult.INVALID_HASH
                else -> LicenseResult.OK
            }
        } catch (e: SecurityException) {
            LicenseResult.PERMISSION_DENIED
        } catch (e: Exception) {
            LicenseResult.ERROR
        }
    }
}
