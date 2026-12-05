package com.basarsoft.connectedyolbil.core.prefs

// SharedPreferences tabanli kalici ayar erisimi icin kullanilan yardimcilari icerir.

import android.content.Context
import android.content.SharedPreferences
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.Locale

class SharedPreferencesManager(context: Context) {

    private val sharedPreferences: SharedPreferences = context.getSharedPreferences("user_preferences", Context.MODE_PRIVATE)
    private val gson = Gson()

    private fun saveItem(key:String,locations: List<DTOAddressInfo>) {
        val json = gson.toJson(locations)
        sharedPreferences.edit().putString(key, json).apply()
        notifySavedPlaceChange(key)
    }

    fun getItem(key: String, limit: Int? = null): List<DTOAddressInfo> {
        val json = sharedPreferences.getString(key, "[]")
        val type = object : TypeToken<List<DTOAddressInfo>>() {}.type
        val list: List<DTOAddressInfo> = gson.fromJson(json, type)

        if (list.isEmpty()) return emptyList()

        val deduped = mutableListOf<DTOAddressInfo>()
        val seenKeys = mutableSetOf<String>()
        list.forEach { item ->
            val keyForItem = item.historyKey()
            if (seenKeys.add(keyForItem)) {
                deduped.add(item)
            }
        }

        // Eğer limit tanımlıysa, list'i belirtilen sayıda elemanla sınırla
        return limit?.let { deduped.take(it) } ?: deduped
    }

    // Offline Map Durumunu Kaydetme
    fun saveMapState(state: Boolean, key: String) {
        sharedPreferences.edit().putBoolean(key, state).commit()
    }

    // Offline Map Durumunu Alma
    fun getMapState(key: String): Boolean {
        return sharedPreferences.getBoolean(key, false)
    }

    fun addItem(size: Int,key:String,addressInfo: DTOAddressInfo) {
        val currentHistory = getItem(key).toMutableList()
        val targetKey = addressInfo.historyKey()
        val filteredHistory = currentHistory.filterNot { it.historyKey() == targetKey }.toMutableList()

        filteredHistory.add(0, addressInfo)
        if (filteredHistory.size > size) {
            filteredHistory.subList(size, filteredHistory.size).clear()
        }

        saveItem(key,filteredHistory)
    }

    fun removeItem(key:String,addressInfo: DTOAddressInfo) {
        val targetKey = addressInfo.historyKey()
        val filtered = getItem(key).filterNot { it.historyKey() == targetKey }
        saveItem(key,filtered)
    }

    // Favoriler gibi listelerden koordinata göre silme (eşitlikten bağımsız)
    fun removeByCoordinate(key: String, lon: Double, lat: Double, epsilon: Double = 1e-6) {
        val current = getItem(key)
        if (current.isEmpty()) return
        val filtered = current.filterNot { kotlin.math.abs(it.boylam - lon) < epsilon && kotlin.math.abs(it.enlem - lat) < epsilon }
        if (filtered.size != current.size) {
            saveItem(key, filtered)
        }
    }

    fun saveUserLanguage(language: String) {
        sharedPreferences.edit().putString("selected_language", language).apply()
    }

    fun getUserLanguage(language: String ?= null): String? {
        return sharedPreferences.getString("selected_language", language)
    }

    fun saveVehicleSelection(vehicleType: Int) {
        val editor = sharedPreferences.edit()
        editor.putInt("selected_vehicle", vehicleType)
        editor.apply()    }

    fun getVehicleSelection(): Int {
        return sharedPreferences.getInt("selected_vehicle", 0) // Varsayılan olarak 0 (Araba)
    }


    fun saveTopSpeedVisible(state: Boolean, key: String) {
        sharedPreferences.edit().putBoolean(key, state).apply()
    }

    // Offline Map Durumunu Alma
    fun getTopSpeedVisible(key: String): Boolean {
        return sharedPreferences.getBoolean(key, true)
    }

    // Carry existing Bosphorus preferences forward. Osmangazi is a newly added crossing.
    fun migrateCrossingPreferences() {
        if (!sharedPreferences.contains("setAvoidBridges") && !sharedPreferences.contains("setAvoidTunnels")) return
        val editor = sharedPreferences.edit()
        fun inherit(oldKey: String, vararg newKeys: String) {
            val enabled = getSetting(oldKey)
            for (key in newKeys) {
                if (!sharedPreferences.contains(key)) editor.putBoolean(key, enabled)
            }
            editor.remove(oldKey)
        }
        inherit("setAvoidBridges", "setAvoidJuly15MartyrsBridge", "setAvoidFatihSultanMehmetBridge", "setAvoidYavuzSultanSelimBridge")
        inherit("setAvoidTunnels", "setAvoidEurasiaTunnel")
        editor.apply()
    }

    fun getSetting(key: String, default: Boolean = false): Boolean {
        return sharedPreferences.getBoolean(key, default)
    }

    fun saveSetting(key: String,value: Boolean ) {
        sharedPreferences.edit().putBoolean(key, value).apply()
    }

    fun saveBoolean(key: String, value: Boolean) {
        sharedPreferences.edit().putBoolean(key, value).apply()
    }

    fun getBoolean(key: String, default: Boolean = false): Boolean {
        return sharedPreferences.getBoolean(key, default)
    }

    fun saveString(key: String, value: String) {
        sharedPreferences.edit().putString(key, value).apply()
    }

    fun getString(key: String, default: String = ""): String {
        return sharedPreferences.getString(key, default) ?: default
    }

    fun saveFloat(key: String, value: Float) {
        sharedPreferences.edit().putFloat(key, value).apply()
    }

    fun getFloat(key: String, default: Float = 0f): Float {
        return sharedPreferences.getFloat(key, default)
    }

    fun remove(key: String) {
        sharedPreferences.edit().remove(key).apply()
        notifySavedPlaceChange(key)
    }

    fun clearAll() {
        sharedPreferences.edit().clear().apply()
    }

    fun getThemeMode(): Enums.ThemeMode {
        val value = sharedPreferences.getString("theme_mode", "SYSTEM") ?: "SYSTEM"
        return Enums.ThemeMode.valueOf(value)
    }

    fun saveThemeMode(mode: Enums.ThemeMode) {
        sharedPreferences.edit().putString("theme_mode", mode.name).apply()
    }

    fun isTutorialShown(): Boolean {
        return sharedPreferences.getBoolean("tutorial_shown", false)
    }

    fun setTutorialShown(shown: Boolean) {
        sharedPreferences.edit().putBoolean("tutorial_shown", shown).apply()
    }

    fun isWhatsNewDontShow(): Boolean {
        return sharedPreferences.getBoolean("whats_new_dont_show", false)
    }

    fun setWhatsNewDontShow(dontShow: Boolean) {
        sharedPreferences.edit().putBoolean("whats_new_dont_show", dontShow).apply()
    }


    companion object {
        @Volatile private var instance: SharedPreferencesManager? = null

        const val KEY_HOME = "home"
        const val KEY_WORK = "work"

        private val savedPlaceKeys = setOf(KEY_HOME, KEY_WORK)

        private val _savedPlaceChanges = MutableSharedFlow<Unit>(replay = 0, extraBufferCapacity = 4)

        /** Ev/iş kaydı değiştiğinde tetiklenir; harita katmanları bunu dinler. */
        val savedPlaceChanges = _savedPlaceChanges.asSharedFlow()

        private fun notifySavedPlaceChange(key: String) {
            if (key in savedPlaceKeys) _savedPlaceChanges.tryEmit(Unit)
        }

        /** Uygulama/AA başlarken 1 kez çağır: */
        fun ensure(ctx: Context) {
            if (instance == null) {
                synchronized(this) {
                    if (instance == null) {
                        instance = SharedPreferencesManager(ctx.applicationContext)
                    }
                }
            }
        }

        /** Her yerden tekili al: ensure() çağrılmış olmalı. */
        fun get(): SharedPreferencesManager =
            requireNotNull(instance) {
                "SharedPreferencesManager not initialized. Call ensure(ctx) first."
            }
    }

}

private fun DTOAddressInfo.historyKey(): String {
    val primary = (poiadi ?: adres ?: "").orEmpty().trim().lowercase(Locale.getDefault())
    return if (primary.isNotEmpty()) primary else "${boylam.toHistoryCoordKey()}_${enlem.toHistoryCoordKey()}"
}

private fun Double.toHistoryCoordKey(): String = String.format(Locale.US, "%.6f", this)
