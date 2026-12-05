package com.basarsoft.connectedyolbil.auto.support

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.yolbil.core.MapPos
import org.json.JSONObject

/**
 * Favori varış sürelerinin paylaşılan ve kalıcı önbelleği. Favorileri gösteren her ekran
 * açılır açılmaz bir değer bulur; matris yanıtı beklenmez.
 */
object FavoriteEtaStore {
    private const val PREFS_NAME = "favorite_eta_cache"
    private const val KEY_MINUTES = "minutes"
    private const val KEY_UPDATED_AT = "updated_at"

    /** Bu süreden eski önbellek güncel gibi gösterilmez. */
    private const val MAX_CACHE_AGE_MS = 15 * 60 * 1000L
    /** Girdiler değişmediyse bu aralıkta yeniden istek atılmaz. */
    private const val REFRESH_INTERVAL_MS = 60 * 1000L

    /** etaKey() -> dakika. Compose bu state'i okuyup kendini yeniler. */
    var minutes by mutableStateOf<Map<String, Int>>(emptyMap())
        private set

    private var signature: String? = null
    private var lastRefreshedAt: Long = 0
    private var isFetching = false
    private var loaded = false

    private val prefs by lazy {
        MyApplication.instance.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    /**
     * Girdiler aynıysa ve önbellek tazeyse hemen döner; aksi hâlde matrisi yeniler.
     * Yanıt mevcut haritayla birleştirilir, böylece hedef listesi iki aşamada dolduğunda
     * (önce iş, sonra ev gibi) erken gelen değerler silinmez.
     */
    @Synchronized
    fun refresh(
        targets: List<DTOAddressInfo>,
        currentPosition: MapPos,
        liveTraffic: Boolean,
        profile: String,
        avoidPrivateRoads: Boolean,
        force: Boolean = false
    ) {
        loadPersisted()
        if (targets.isEmpty()) return

        val newSignature = buildSignature(targets, currentPosition, liveTraffic, profile, avoidPrivateRoads)
        val isStale = System.currentTimeMillis() - lastRefreshedAt > REFRESH_INTERVAL_MS
        if (!force && signature == newSignature && !isStale) return
        if (isFetching) return
        isFetching = true

        FavoriteEtaService.fetchFavoriteEtas(
            favorites = targets,
            currentPosition = currentPosition,
            liveTraffic = liveTraffic,
            profile = profile,
            avoidPrivateRoads = avoidPrivateRoads,
            onSuccess = { etaMap ->
                isFetching = false
                if (etaMap.isNotEmpty()) {
                    apply(minutes + etaMap, newSignature)
                }
            },
            onError = {
                isFetching = false
                // Önceki değerler ekranda kalır; favoriler boşalmaz.
            }
        )
    }

    /** Favori silindiğinde veya oturum kapandığında önbelleği boşaltır. */
    @Synchronized
    fun clear() {
        minutes = emptyMap()
        signature = null
        lastRefreshedAt = 0
        prefs.edit().remove(KEY_MINUTES).remove(KEY_UPDATED_AT).apply()
    }

    private fun buildSignature(
        targets: List<DTOAddressInfo>,
        currentPosition: MapPos,
        liveTraffic: Boolean,
        profile: String,
        avoidPrivateRoads: Boolean
    ): String = buildString {
        append(String.format(java.util.Locale.US, "%.5f,%.5f", currentPosition.x, currentPosition.y))
        append('|')
        append(targets.joinToString("|") { it.etaKey() })
        append("|traffic=").append(liveTraffic)
        append("|profile=").append(profile)
        append("|privateRoads=").append(avoidPrivateRoads)
    }

    private fun apply(etaMap: Map<String, Int>, newSignature: String?) {
        minutes = etaMap
        signature = newSignature
        lastRefreshedAt = System.currentTimeMillis()
        persist(etaMap)
    }

    private fun persist(etaMap: Map<String, Int>) {
        val json = JSONObject()
        etaMap.forEach { (key, value) -> json.put(key, value) }
        prefs.edit()
            .putString(KEY_MINUTES, json.toString())
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            .apply()
    }

    private fun loadPersisted() {
        if (loaded) return
        loaded = true
        val updatedAt = prefs.getLong(KEY_UPDATED_AT, 0)
        if (updatedAt <= 0 || System.currentTimeMillis() - updatedAt > MAX_CACHE_AGE_MS) return
        val raw = prefs.getString(KEY_MINUTES, null) ?: return
        runCatching {
            val json = JSONObject(raw)
            val restored = mutableMapOf<String, Int>()
            json.keys().forEach { key -> restored[key] = json.getInt(key) }
            minutes = restored
        }
    }
}
