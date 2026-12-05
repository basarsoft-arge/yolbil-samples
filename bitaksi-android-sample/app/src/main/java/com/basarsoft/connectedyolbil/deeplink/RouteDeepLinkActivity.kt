package com.basarsoft.connectedyolbil.deeplink

// Deeplink ile gelen rota veya ekran acilis isteklerini karsilayan activity dosyasidir.

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import com.basarsoft.connectedyolbil.MainActivity

class RouteDeepLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val data: Uri? = intent?.data
        Log.d("RouteDeepLink", "onCreate çağrıldı. intent.data = $data")

        if (data != null) {
            val parsed = parseNav(data)
            Log.d("RouteDeepLink", "parseNav sonucu = $parsed")

            if (parsed != null) {
                val (lat, lon, title) = parsed


                val mainIntent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("deeplink_lat", lat)
                    putExtra("deeplink_lon", lon)
                    putExtra("deeplink_title", title)
                }
                startActivity(mainIntent)
            } else {
                val q = safeGetQueryParameter(data, "q") ?: data.schemeSpecificPart
                if (!q.isNullOrBlank()) {
                    val mainIntent = Intent(this, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra("deeplink_query", q)
                    }
                    startActivity(mainIntent)
                }
            }
        }

        finish()
    }

    private fun parseNav(u: Uri): Triple<Double, Double, String?>? {
        Log.d("RouteDeepLink", "parseNav input = $u (${u.scheme})")

        return when (u.scheme) {
            "google.navigation" -> {
                val q = if (u.isHierarchical) u.getQueryParameter("q") else u.schemeSpecificPart
                parseLatLonOrQuery(q)
            }


            "geo" -> {
                val ssp = u.schemeSpecificPart
                val base = ssp.substringBefore("?")
                val queryPart = ssp.substringAfter("?", "")
                Log.d("RouteDeepLink", "geo ssp=$ssp queryPart=$queryPart")

                val ll = base.split(",")
                val decodedQ = if (queryPart.startsWith("q=")) {
                    java.net.URLDecoder.decode(queryPart.removePrefix("q="), "UTF-8")
                } else null

                // Önce queryPart içinde koordinat ara
                val coordFromQ = parseLatLonOrQuery(decodedQ)
                if (coordFromQ != null) {
                    val (lat, lon, _) = coordFromQ
                    Log.d("RouteDeepLink", "geo q’den koordinat bulundu → $lat,$lon")
                    return Triple(lat, lon, decodedQ)
                }

                // Query içinde koordinat yoksa → base kullan
                if (ll.size == 2) {
                    val lat = ll[0].toDoubleOrNull()
                    val lon = ll[1].toDoubleOrNull()
                    if (lat != null && lon != null) {
                        Log.d("RouteDeepLink", "geo base koordinat kullanılıyor → $lat,$lon")
                        return Triple(lat, lon, decodedQ)
                    }
                }

                null
            }




            "https" -> {
                when {
                    (u.host?.contains("google.com") == true && (u.path?.contains("/maps") == true || u.path.isNullOrBlank())) ||
                            (u.host?.contains("maps.google.com") == true) ||
                            (u.host?.contains("goo.gl") == true && (u.path?.contains("/maps") == true)) ||
                            (u.host?.contains("goo.gle") == true && (u.path?.contains("/maps") == true)) ||
                            (u.host?.equals("g.co", ignoreCase = true) == true && (u.path?.contains("/maps") == true)) ||
                            (u.host?.contains("maps.app.goo.gl") == true) -> {
                        val full = u.toString()
                        val q = safeGetQueryParameter(u, "q")?.removePrefix("loc:")
                            ?: safeGetQueryParameter(u, "destination")
                            ?: safeGetQueryParameter(u, "daddr")
                            ?: safeGetQueryParameter(u, "ll")
                            ?: safeGetQueryParameter(u, "latlng")
                            ?: safeGetQueryParameter(u, "sll")

                        parseLatLonOrQuery(q) ?: run {
                            val coordRegex = Regex("([-+]?\\d+(?:\\.\\d+)?)[ ,]+([-+]?\\d+(?:\\.\\d+)?)")
                            coordRegex.find(full)?.let { m ->
                                val lat = m.groupValues.getOrNull(1)?.toDoubleOrNull()
                                val lon = m.groupValues.getOrNull(2)?.toDoubleOrNull()
                                if (lat != null && lon != null) Triple(lat, lon, q)
                                else null
                            }
                        }
                    }
                    else -> null
                }
            }

            else -> null
        }
    }

    private fun parseLatLonOrQuery(q: String?): Triple<Double, Double, String?>? {
        Log.d("RouteDeepLink", "parseLatLonOrQuery input = $q")
        val s = q?.trim()?.removePrefix("loc:").orEmpty()
        if (s.isBlank()) return null

        // 1) Regex ile lat,lon yakala
        val coordRegex = Regex("([-+]?\\d+(?:\\.\\d+)?)[ ,]+([-+]?\\d+(?:\\.\\d+)?)")
        coordRegex.find(s)?.let { m ->
            val lat = m.groupValues.getOrNull(1)?.toDoubleOrNull()
            val lon = m.groupValues.getOrNull(2)?.toDoubleOrNull()
            if (lat != null && lon != null) {
                return Triple(lat, lon, if (s != "$lat,$lon") q else null)
            }
        }

        // 2) Split fallback
        val parts = s.split(",")
        if (parts.size == 2) {
            val lat = parts[0].trim().toDoubleOrNull()
            val lon = parts[1].trim().toDoubleOrNull()
            if (lat != null && lon != null) {
                return Triple(lat, lon, if (s != "$lat,$lon") q else null)
            }
        }

        // 3) Koordinat değil → koordinat yoksa triple dönme, null dön
        return null
    }

    private fun safeGetQueryParameter(u: Uri, key: String): String? {
        return try {
            if (u.isHierarchical) u.getQueryParameter(key) else null
        } catch (e: Exception) {
            Log.w("RouteDeepLink", "Query parse hatası: ${e.message}")
            null
        }
    }
}
