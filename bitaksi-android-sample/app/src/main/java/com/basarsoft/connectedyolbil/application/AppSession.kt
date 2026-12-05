package com.basarsoft.connectedyolbil.application

// Uygulama oturumu boyunca paylasilan gecici durum ve erisim noktalarini toplar.

import android.content.Context
import android.content.res.Configuration
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.yolbil.core.MapPos

class AppSession {
    companion object {

        // 📌 Konum cache
        private var lastKnowLocation: MapPos? = null
        private var lastLat: Double? = null
        private var lastLon: Double? = null

        // 📌 Pending deep link (harita/JNI hazır değilken kuyruğa alınan veri)
        private var pendingDeepLinkLat: Double? = null
        private var pendingDeepLinkLon: Double? = null
        private var pendingDeepLinkTitle: String? = null

        // 📌 SharedPreferencesManager (global erişim için)
        private var sharedPreferencesManager: SharedPreferencesManager? = null
        // -------------------------------
        // 📍 Konum Yönetimi
        // -------------------------------
        fun setLastKnowLocation(mapPos: MapPos?) {
            lastKnowLocation = mapPos
        }

        fun getLastKnowLocation(): MapPos? {
            return lastKnowLocation
        }

        fun setLastKnowLocationRaw(lon: Double, lat: Double) {
            lastLon = lon
            lastLat = lat
        }

        fun getLastKnowLocationBackground(): MapPos? {
            // Öncelik: canlı konum
            lastKnowLocation?.let { return it }

            // Eğer sadece ham lon/lat var ise MapPos oluştur
            return if (lastLon != null && lastLat != null) {
                try {
                    MapPos(lastLon!!, lastLat!!)
                } catch (_: UnsatisfiedLinkError) {
                    null // JNI henüz yüklenmemiş olabilir
                }
            } else {
                null
            }
        }


        // -------------------------------
        // 🚀 Deep Link Kuyruğu
        // -------------------------------
        fun setPendingDeepLink(lat: Double, lon: Double, title: String?) {
            pendingDeepLinkLat = lat
            pendingDeepLinkLon = lon
            pendingDeepLinkTitle = title
        }

        fun consumePendingDeepLink(): Triple<Double, Double, String?>? {
            val lat = pendingDeepLinkLat
            val lon = pendingDeepLinkLon
            val title = pendingDeepLinkTitle

            return if (lat != null && lon != null) {
                // okunduktan sonra temizle
                pendingDeepLinkLat = null
                pendingDeepLinkLon = null
                pendingDeepLinkTitle = null
                Triple(lat, lon, title)
            } else {
                null
            }
        }


        // -------------------------------
        // 🌙 Tema Yönetimi
        // -------------------------------
        fun isDarkModeEnabled(context: Context): Boolean {
            return when (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
                Configuration.UI_MODE_NIGHT_YES -> true
                Configuration.UI_MODE_NIGHT_NO -> false
                else -> false
            }
        }


        // -------------------------------
        // ⚙️ SharedPreferences Manager
        // -------------------------------
        fun setSharedPreferencesManager(manager: SharedPreferencesManager) {
            sharedPreferencesManager = manager
        }

        fun getSharedPreferencesManager(): SharedPreferencesManager? {
            return sharedPreferencesManager
        }
    }
}
