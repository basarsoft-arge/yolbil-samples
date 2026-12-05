package com.basarsoft.connectedyolbil.auto.ui

// Android Auto arayuzunde kullanilan ekran composable ve ekran siniflarini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*
import com.basarsoft.connectedyolbil.screens.map.enforcement.RadarAlertPreferences
import com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementController

import android.os.Handler
import android.os.Looper
import android.content.res.Configuration
import android.content.res.Resources
import com.basarsoft.connectedyolbil.screens.map.navigation.NavigationTtsManager

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.*
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.auto.map.applyMapTypeLayersAA
import com.basarsoft.connectedyolbil.auto.map.aaDisplayThemeMode
import com.basarsoft.connectedyolbil.auto.map.reloadVectorTileLayerAA
import com.basarsoft.connectedyolbil.auto.map.resolveEffectiveThemeModeAA
import com.basarsoft.connectedyolbil.screens.map.logic.reloadVectorTileLayer
import com.basarsoft.connectedyolbil.screens.map.navigation.GuidanceBeep
import com.basarsoft.connectedyolbil.screens.map.navigation.GuidanceSoundType
import com.basarsoft.connectedyolbil.screens.map.navigation.SoundMode
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode
import com.basarsoft.connectedyolbil.screens.map.components.applyGuidanceSoundTypeSetting
import com.basarsoft.connectedyolbil.screens.map.components.applyVoiceGuidanceModeToRuntime
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import java.util.Locale

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

private fun saveSyncedSoundMode(prefs: SharedPreferencesManager?, mode: String) {
    runCatching { prefs?.saveString("sound_mode", mode) }
    runCatching { MapVMProvider.getSettings()?.updateSoundMode(mode) }
}

class AANavigationSettingsScreen(carContext: CarContext) : Screen(carContext) {
    private val vm: MapViewModel? get() = MapVMProvider.get()
    private val settingsVm: MapSettingsViewModel? get() = MapVMProvider.getSettings()

    override fun onGetTemplate(): Template {
        return runCatching {
            val prefs = runCatching { SharedPreferencesManager.get() }.getOrNull()
            val sVm = settingsVm
            val v = vm

            val list = ItemList.Builder().apply {
                // Araç türü: dokununca sıradakine geçer (Car -> Truck -> Pedestrian)
                val vt = sVm?.vehicleType?.value ?: 0
                val vtLabel = when (vt) {
                    0 -> carContext.getString(R.string.txt_car)
                    1 -> carContext.getString(R.string.txt_truck)
                    else -> carContext.getString(R.string.txt_car)
                }
                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_vehicle_type))
                        .addText(vtLabel)
                        .setOnClickListener {
                            val next = when (sVm?.vehicleType?.value ?: 0) {
                                0 -> 1
                                1 -> 0
                                else -> 0
                            }
                            sVm?.updateTranslation(next)
                            prefs?.saveVehicleSelection(next)
                            invalidate()
                        }
                        .build()
                )

                val currentThemeMode = runCatching { prefs?.getThemeMode() }.getOrNull()
                    ?: (sVm?.themeMode?.value ?: Enums.ThemeMode.SYSTEM)

                val themeLabel = when (
                    if (currentThemeMode == Enums.ThemeMode.SYSTEM) {
                        resolveEffectiveThemeModeAA(carContext, currentThemeMode)
                    } else {
                        currentThemeMode
                    }
                ) {
                    Enums.ThemeMode.LIGHT -> carContext.getString(R.string.txt_light_mode)
                    Enums.ThemeMode.DARK -> carContext.getString(R.string.txt_dark_mode)
                    Enums.ThemeMode.SYSTEM -> carContext.getString(R.string.txt_light_mode)
                }
                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_system_color))
                        .addText(themeLabel)
                        .setOnClickListener {
                            screenManager.push(AASystemColorSelectScreen(carContext))
                        }
                        .build()
                )

                // Çevrimdışı harita


                // Rota tercihleri toggle'ları
                addItem(toggleRow(carContext.getString(R.string.txt_alternative_route), "setAlternativeRoute", prefs, sVm))
                addItem(toggleRow(carContext.getString(R.string.txt_avoid_highways), "setAvoidHighway", prefs, sVm))
                addItem(toggleRow(carContext.getString(R.string.txt_avoid_tolls), "setAvoidTollRoad", prefs, sVm))
                addItem(toggleRow(carContext.getString(R.string.txt_avoid_private_roads), "setAvoidPrivateRoad", prefs, sVm))
                addItem(toggleRow(carContext.getString(R.string.txt_use_ferry), "setUseFerry", prefs, sVm))

                // Radar ve hız koridoru: telefondaki anahtarlarla aynı kayıt
                addItem(alertRow(R.string.txt_settings_fixed_radar, RadarAlertPreferences.Switch.FIXED_RADAR))
                addItem(alertRow(R.string.txt_settings_speed_corridor, RadarAlertPreferences.Switch.AVERAGE_SPEED_CORRIDOR))

                // Seslendirme Modu (AA + Telefon)
                val currentMode = sVm?.voiceGuidanceMode?.value
                    ?: run {
                        val saved = runCatching { prefs?.getString("voice_guidance_mode", "") }.getOrNull().orEmpty()
                        if (saved.isNotBlank()) VoiceGuidanceMode.normalize(saved)
                        else if (prefs?.getSetting("voice_guidance", true) != false) VoiceGuidanceMode.ALL else VoiceGuidanceMode.OFF
                    }

                val modeLabels = mapOf(
                    VoiceGuidanceMode.ALL to carContext.getString(R.string.txt_voice_mode_all),
                    VoiceGuidanceMode.MUST_ONLY to carContext.getString(R.string.txt_voice_mode_must_only),
                    VoiceGuidanceMode.OFF to carContext.getString(R.string.txt_voice_mode_off)
                )

                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_voice_guidance_mode))
                        .addText(modeLabels[currentMode] ?: currentMode)
                        .setOnClickListener {
                            screenManager.push(AAVoiceGuidanceModeSelectScreen(carContext))
                        }
                        .build()
                )

                // Yönlendirme Türü (AA + Telefon aynı tercihi kullanır)
                val guidanceType = GuidanceSoundType.normalize(
                    sVm?.guidanceSoundType?.value
                        ?: runCatching { prefs?.getString(GuidanceSoundType.PREF_KEY, GuidanceSoundType.VOICE) }.getOrNull()
                )
                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_guidance_sound_type))
                        .addText(
                            carContext.getString(
                                if (GuidanceSoundType.isBeep(guidanceType)) R.string.txt_guidance_sound_beep
                                else R.string.txt_guidance_sound_voice
                            )
                        )
                        .setOnClickListener {
                            screenManager.push(AAGuidanceSoundTypeSelectScreen(carContext))
                        }
                        .build()
                )


                val soundMode = SoundMode.normalize(runCatching {
                    prefs?.getString("sound_mode", SoundMode.DEFAULT)
                }.getOrNull() ?: SoundMode.DEFAULT)

                // Stored technical name (engine voice name) and a friendly label ("Ses 1", "Ses 2", ...)
                val selectedVoiceName = runCatching {
                    prefs?.getString("tts_voice_name", "")
                }.getOrNull().orEmpty()

                val selectedVoiceLabel = runCatching {
                    prefs?.getString("tts_voice_label", "")
                }.getOrNull().orEmpty()

                // Settings screen should show ONLY the currently selected item name under the button
                val selectedSummaryText = when (soundMode) {
                    SoundMode.LOCAL_AI -> "Yerel Türkçe (EMA)"
                    SoundMode.APP_VOICE -> "Dilan"
                    SoundMode.APP_VOICE_LEGACY -> "Çağla"
                    SoundMode.SYSTEM_TTS -> {
                        when {
                            // Always show friendly label like "Ses 1", "Ses 2"
                            selectedVoiceLabel.isNotBlank() -> selectedVoiceLabel
                            // If a TTS voice is selected but label is missing, fall back to generic
                            selectedVoiceName.isNotBlank() -> carContext.getString(R.string.txt_default)
                            else -> carContext.getString(R.string.txt_default)
                        }
                    }
                    else -> carContext.getString(R.string.txt_default)
                }

                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_aa_voice_selection))
                        .addText(selectedSummaryText)
                        .setOnClickListener {
                            screenManager.push(AASoundSourceSelectScreen(carContext))
                        }
                        .build()
                )



                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_zoom_profile_title))
                        .addText(
                            when (
                                (runCatching { prefs?.getString("zoom_profile", "far") }.getOrNull() ?: "far")
                            ) {
                                "far" -> carContext.getString(R.string.txt_zoom_profile_far)
                                "very_far" -> carContext.getString(R.string.txt_zoom_profile_very_far)
                                else -> carContext.getString(R.string.txt_zoom_profile_close)
                            }
                        )
                        .setOnClickListener {
                            screenManager.push(AAZoomProfileScreen(carContext))
                        }
                        .build()
                )

                val mapTypeLabel = when (
                    runCatching { prefs?.getString("map_type", "default") }.getOrNull() ?: "default"
                ) {
                    "satellite" -> carContext.getString(R.string.txt_satellite)
                    else -> carContext.getString(R.string.txt_default)
                }
                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_aa_map_type))
                        .addText(mapTypeLabel)
                        .setOnClickListener {
                            screenManager.push(AAMapTypeSelectScreen(carContext))
                        }
                        .build()
                )

                // Tehlikeli yük: sadece Kamyon (Truck) için göster
                if ((sVm?.vehicleType?.value ?: 0) == 1) {
                    addItem(sectionHeaderRow(carContext.getString(R.string.title_dangerous_goods)))
                    addItem(dangerousToggleRow(carContext.getString(R.string.label_explosive), "explosive", prefs, sVm))
                    addItem(dangerousToggleRow(carContext.getString(R.string.label_flammable), "flammable", prefs, sVm))
                    addItem(dangerousToggleRow(carContext.getString(R.string.label_toxic), "toxic", prefs, sVm))
                    addItem(dangerousToggleRow(carContext.getString(R.string.label_radioactive), "radioactive", prefs, sVm))
                    addItem(dangerousToggleRow(carContext.getString(R.string.label_corrosive), "corrosive", prefs, sVm))
                }

                // 3D Modu
                val is3d = sVm?.is3DMode == true
                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_3d_mode))
                        .addText(
                            if (is3d) carContext.getString(R.string.txt_open)
                            else carContext.getString(R.string.txt_close)
                        )                    .setOnClickListener {
                            val newVal = !is3d
                            if (sVm != null) sVm.is3DMode = newVal
                            v?.runtime?.mapViewAA?.apply {
                                setTilt(if (newVal) 70f else 80f, 0.2f)
                            }
                            val mapViewAA = v?.runtime?.mapViewAA
                            if (v != null && sVm != null && mapViewAA != null) {
                                reloadVectorTileLayerAA(
                                    context = carContext,
                                    mapView = mapViewAA,
                                    mapViewModel = v,
                                    mapSettingsViewModel = sVm,
                                    selectedMode = aaDisplayThemeMode(sVm.themeMode.value, carContext.isDarkMode),
                                    persistSelection = false
                                )
                            }
                            invalidate()
                        }
                        .build()
                )


            }.build()

            ListTemplate.Builder()
                .setSingleList(list)
                .setTitle(carContext.getString(R.string.txt_settings))
                .setHeaderAction(Action.BACK)
                .build()
        }.getOrElse { e ->
            MessageTemplate.Builder(
                carContext.getString(R.string.txt_aa_settings_open_failed, e.javaClass.simpleName)
            )
                .setTitle(carContext.getString(R.string.txt_settings))
                .setHeaderAction(Action.BACK)
                .build()
        }
    }

    private fun alertRow(titleRes: Int, switch: RadarAlertPreferences.Switch): Row {
        RadarAlertPreferences.init(carContext.applicationContext)
        val current = RadarAlertPreferences.state(switch).value
        return Row.Builder()
            .setTitle(carContext.getString(titleRes))
            .addText(carContext.getString(if (current) R.string.txt_open else R.string.txt_close))
            .setOnClickListener {
                RadarAlertPreferences.set(switch, !current, SpeedEnforcementController.currentEnforcement())
                invalidate()
            }
            .build()
    }

    private fun toggleRow(
        title: String,
        key: String,
        prefs: SharedPreferencesManager?,
        settings: MapSettingsViewModel?
    ): Row {
        val current = prefs?.getSetting(key) ?: false
        return Row.Builder()
            .setTitle(title)
            .addText(
                if (current) carContext.getString(R.string.txt_open)
                else carContext.getString(R.string.txt_close)
            )            .setOnClickListener {
                val nv = !current
                prefs?.saveSetting(key, nv)
                settings?.updateSetting(key, nv)
                // Trafik katmanını AA haritasına anında uygula
                if (key == "setLiveTraffic") {
                    val v = vm
                    if (v != null) {
                        if (nv) {
                            attachTrafficLayer(carContext, v, forAA = true)
                        } else {
                            detachTrafficLayer(v, forAA = true)
                        }
                    }
                }
                invalidate()
            }
            .build()
    }

    private fun dangerousToggleRow(
        title: String,
        key: String,
        prefs: SharedPreferencesManager?,
        settings: MapSettingsViewModel?
    ): Row {
        val current = prefs?.getSetting(key) ?: false
        return Row.Builder()
            .setTitle(title)
            .addText(
                if (current) carContext.getString(R.string.txt_open)
                else carContext.getString(R.string.txt_close)
            )            .setOnClickListener {
                val nv = !current
                prefs?.saveSetting(key, nv)
                settings?.updateDangerousGoods(key, nv)
                invalidate()
            }
            .build()
    }

    private fun sectionHeaderRow(title: String): Row =
        Row.Builder()
            .setTitle(title)
            .setEnabled(false)
            .build()

    class AATtsVoiceSelectScreen(carContext: CarContext) : Screen(carContext), TextToSpeech.OnInitListener {
        private var tts: TextToSpeech? = null
        private var voices: List<Voice> = emptyList()
        private var initDone: Boolean = false
        private var initOk: Boolean = false

        init {
            // TTS motorunu başlat (telefon tarafında çalışır)
            tts = runCatching { TextToSpeech(carContext, this) }.getOrNull()

            // Bu Screen kapanınca/atılınca TTS kaynaklarını serbest bırak
            lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    runCatching { tts?.stop() }
                    runCatching { tts?.shutdown() }
                    tts = null
                }
            })
        }

        override fun onInit(status: Int) {
            initDone = true
            initOk = status == TextToSpeech.SUCCESS

            if (!initOk) {
                Handler(Looper.getMainLooper()).post { invalidate() }
                return
            }

            // Sadece TÜRKÇE (tr) sesleri listele
            val targetLang = "tr"

            val all = runCatching { tts?.voices ?: emptySet() }.getOrNull() ?: emptySet()

            val filtered = all
                .filter { it.locale?.language.equals(targetLang, ignoreCase = true) }
                .sortedBy { it.name }

            // Yalnızca Türkçe sesler gösterilsin (fallback yok)
            voices = filtered

            Handler(Looper.getMainLooper()).post { invalidate() }
        }


        override fun onGetTemplate(): Template {
            val prefs = runCatching { SharedPreferencesManager.get() }.getOrNull()
            val selected = runCatching { prefs?.getString("tts_voice_name", "") }.getOrNull().orEmpty()

            if (!initDone) {
                return MessageTemplate.Builder(carContext.getString(R.string.txt_tts_voices_loading))
                    .setTitle(carContext.getString(R.string.txt_aa_tts_voice))
                    .setHeaderAction(Action.BACK)
                    .build()
            }

            if (!initOk) {
                return MessageTemplate.Builder(carContext.getString(R.string.txt_aa_tts_init_failed))
                    .setTitle(carContext.getString(R.string.txt_aa_tts_voice))
                    .setHeaderAction(Action.BACK)
                    .build()
            }

            if (voices.isEmpty()) {
                return MessageTemplate.Builder(carContext.getString(R.string.txt_aa_tts_no_voice_for_language))
                    .setTitle(carContext.getString(R.string.txt_aa_tts_voice))
                    .setHeaderAction(Action.BACK)
                    .build()
            }

            val list = ItemList.Builder().apply {
                // Varsayılan seçimi
                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_default))
                        .addText(if (selected.isBlank()) carContext.getString(R.string.txt_selected) else "")
                        .setOnClickListener {
                            saveSyncedSoundMode(prefs, SoundMode.SYSTEM_TTS)
                            runCatching { prefs?.saveString("tts_voice_name", "") }
                            runCatching { prefs?.saveString("tts_voice_label", "") }
                            runCatching { NavigationTtsManager.reloadFromPrefs() }
                            screenManager.pop()
                        }
                        .build()
                )

                voices.take(100).forEachIndexed { index, v ->
                    val isSelected = selected == v.name

                    addItem(
                        Row.Builder()
                            .setTitle(carContext.getString(R.string.txt_aa_voice_n, index + 1))
                            .addText(if (isSelected) carContext.getString(R.string.txt_selected) else "")
                            .setOnClickListener {
                                saveSyncedSoundMode(prefs, SoundMode.SYSTEM_TTS)
                                runCatching { prefs?.saveString("tts_voice_name", v.name) }
                                runCatching { prefs?.saveString("tts_voice_label", carContext.getString(R.string.txt_aa_voice_n, index + 1)) }
                                runCatching { NavigationTtsManager.reloadFromPrefs() }
                                screenManager.pop()
                            }
                            .build()
                    )
                }
            }.build()

            return ListTemplate.Builder()
                .setTitle(carContext.getString(R.string.txt_aa_tts_voice))
                .setHeaderAction(Action.BACK)
                .setSingleList(list)
                .build()
        }
    }
}

class AASoundSourceSelectScreen(carContext: CarContext) : Screen(carContext), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var initDone: Boolean = false
    private var initOk: Boolean = false
    private var voices: List<Voice> = emptyList()

    init {
        // TTS motorunu asenkron başlat (voices, onInit gelmeden hazır olmaz)
        tts = runCatching { TextToSpeech(carContext, this) }.getOrNull()

        // Screen kapanınca kaynakları bırak
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                runCatching { tts?.stop() }
                runCatching { tts?.shutdown() }
                tts = null
            }
        })
    }

    override fun onInit(status: Int) {
        initDone = true
        initOk = status == TextToSpeech.SUCCESS

        if (initOk) {
            val all = runCatching { tts?.voices ?: emptySet() }.getOrNull() ?: emptySet()
            // Sadece TÜRKÇE (tr) sesleri göster
            voices = all
                .filter { it.locale?.language.equals("tr", ignoreCase = true) }
                .sortedBy { it.name }
                .toList()
        } else {
            voices = emptyList()
        }

        // onInit thread'i garanti değil; UI invalidation ana thread'de olmalı
        Handler(Looper.getMainLooper()).post { invalidate() }
    }

    override fun onGetTemplate(): Template {
        val prefs = runCatching { SharedPreferencesManager.get() }.getOrNull()
        val soundMode = SoundMode.normalize(
            runCatching { prefs?.getString("sound_mode", SoundMode.DEFAULT) }.getOrNull() ?: SoundMode.DEFAULT
        )
        val selectedVoiceName = runCatching { prefs?.getString("tts_voice_name", "") }.getOrNull().orEmpty()

        if (!initDone) {
            return MessageTemplate.Builder(carContext.getString(R.string.txt_tts_voices_loading))
                .setTitle(carContext.getString(R.string.txt_aa_voice_selection))
                .setHeaderAction(Action.BACK)
                .build()
        }

        if (!initOk) {
            // Yine de uygulama seslerini gösterebiliriz
            val listBuilder = ItemList.Builder()
            listBuilder.addItem(Row.Builder().setTitle("Yerel Türkçe (EMA)")
                .addText(if (soundMode == SoundMode.LOCAL_AI) "Seçili" else "Çevrimdışı seslendirme")
                .setOnClickListener { saveSyncedSoundMode(prefs, SoundMode.LOCAL_AI); screenManager.pop() }
                .build())
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Çağla")
                    .addText(if (soundMode == SoundMode.APP_VOICE_LEGACY) carContext.getString(R.string.txt_selected) else "")
                    .setOnClickListener {
                        saveSyncedSoundMode(prefs, SoundMode.APP_VOICE_LEGACY)
                        runCatching { prefs?.saveString("tts_voice_name", "") }
                        runCatching { prefs?.saveString("tts_voice_label", "") }
                        runCatching { NavigationTtsManager.reloadFromPrefs() }
                        screenManager.pop()
                    }
                    .build()
            )
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Dilan")
                    .addText(
                        if (soundMode == SoundMode.APP_VOICE) carContext.getString(R.string.txt_selected) else ""
                    )
                    .setOnClickListener {
                        saveSyncedSoundMode(prefs, SoundMode.APP_VOICE)
                        runCatching { prefs?.saveString("tts_voice_name", "") }
                        runCatching { prefs?.saveString("tts_voice_label", "") }
                        runCatching { NavigationTtsManager.reloadFromPrefs() }
                        screenManager.pop()
                    }
                    .build()
            )

            return ListTemplate.Builder()
                .setTitle(carContext.getString(R.string.txt_aa_voice_selection))
                .setHeaderAction(Action.BACK)
                .setSingleList(listBuilder.build())
                .build()
        }

        val listBuilder = ItemList.Builder()
        listBuilder.addItem(Row.Builder().setTitle("Yerel Türkçe (EMA)")
            .addText(if (soundMode == SoundMode.LOCAL_AI) "Seçili" else "Çevrimdışı seslendirme")
            .setOnClickListener { saveSyncedSoundMode(prefs, SoundMode.LOCAL_AI); screenManager.pop() }
            .build())

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Çağla")
                .addText(if (soundMode == SoundMode.APP_VOICE_LEGACY) carContext.getString(R.string.txt_selected) else "")
                .setOnClickListener {
                    saveSyncedSoundMode(prefs, SoundMode.APP_VOICE_LEGACY)
                    runCatching { prefs?.saveString("tts_voice_name", "") }
                    runCatching { prefs?.saveString("tts_voice_label", "") }
                    runCatching { NavigationTtsManager.reloadFromPrefs() }
                    screenManager.pop()
                }
                .build()
        )

        listBuilder.addItem(
            Row.Builder()
                .setTitle("Dilan")
                .addText(
                    if (soundMode == SoundMode.APP_VOICE) carContext.getString(R.string.txt_selected) else ""
                )
                .setOnClickListener {
                    saveSyncedSoundMode(prefs, SoundMode.APP_VOICE)
                    runCatching { prefs?.saveString("tts_voice_name", "") }
                    runCatching { prefs?.saveString("tts_voice_label", "") }
                    runCatching { NavigationTtsManager.reloadFromPrefs() }
                    screenManager.pop()
                }
                .build()
        )

        // Telefon TTS sesleri (alt alta)
        if (voices.isEmpty()) {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.txt_aa_tts_no_voice))
                    .setEnabled(false)
                    .build()
            )
        } else {
            voices.take(100).forEachIndexed { index, voice ->
                val isSelected = soundMode == SoundMode.SYSTEM_TTS && selectedVoiceName == voice.name

                listBuilder.addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(R.string.txt_aa_voice_n, index + 1))
                        .addText(if (isSelected) carContext.getString(R.string.txt_selected) else "")
                        .setOnClickListener {
                            saveSyncedSoundMode(prefs, SoundMode.SYSTEM_TTS)
                            runCatching { prefs?.saveString("tts_voice_name", voice.name) }
                            runCatching { prefs?.saveString("tts_voice_label", carContext.getString(R.string.txt_aa_voice_n, index + 1)) }
                            runCatching { NavigationTtsManager.reloadFromPrefs() }
                            screenManager.pop()
                        }
                        .build()
                )
            }
        }

        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.txt_aa_voice_selection))
            .setHeaderAction(Action.BACK)
            .setSingleList(listBuilder.build())
            .build()
    }
}

class AAVoiceGuidanceModeSelectScreen(carContext: CarContext) : Screen(carContext) {
    private val vm: MapViewModel? get() = MapVMProvider.get()
    private val settingsVm: MapSettingsViewModel? get() = MapVMProvider.getSettings()

    override fun onGetTemplate(): Template {
        val sharedPrefs = runCatching { SharedPreferencesManager.get() }.getOrNull()
        val mapSettings = settingsVm
        val mapVm = vm

        val currentMode = mapSettings?.voiceGuidanceMode?.value
            ?: run {
                val saved = runCatching { sharedPrefs?.getString("voice_guidance_mode", "") }.getOrNull().orEmpty()
                if (saved.isNotBlank()) VoiceGuidanceMode.normalize(saved)
                else if (sharedPrefs?.getSetting("voice_guidance", true) != false) VoiceGuidanceMode.ALL else VoiceGuidanceMode.OFF
            }

        fun applyMode(newMode: String) {
            if (mapSettings != null) {
                mapSettings.updateVoiceGuidanceMode(newMode)
            } else {
                runCatching { sharedPrefs?.saveString("voice_guidance_mode", newMode) }
                if (newMode != VoiceGuidanceMode.OFF) {
                    runCatching { sharedPrefs?.saveString("last_active_voice_mode", newMode) }
                }
            }
            mapVm?.let { applyVoiceGuidanceModeToRuntime(newMode, it) }
        }

        val list = ItemList.Builder().apply {
            addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.txt_voice_mode_all))
                    .addText(if (currentMode == VoiceGuidanceMode.ALL) carContext.getString(R.string.txt_selected) else "")
                    .setOnClickListener {
                        applyMode(VoiceGuidanceMode.ALL)
                        screenManager.pop()
                    }
                    .build()
            )
            addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.txt_voice_mode_must_only))
                    .addText(if (currentMode == VoiceGuidanceMode.MUST_ONLY) carContext.getString(R.string.txt_selected) else "")
                    .setOnClickListener {
                        applyMode(VoiceGuidanceMode.MUST_ONLY)
                        screenManager.pop()
                    }
                    .build()
            )
            addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.txt_voice_mode_off))
                    .addText(if (currentMode == VoiceGuidanceMode.OFF) carContext.getString(R.string.txt_selected) else "")
                    .setOnClickListener {
                        applyMode(VoiceGuidanceMode.OFF)
                        screenManager.pop()
                    }
                    .build()
            )
        }.build()

        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.txt_voice_guidance_mode))
            .setHeaderAction(Action.BACK)
            .setSingleList(list)
            .build()
    }
}

/** Android Auto'da sesli ya da bip ile yönlendirme seçimi yapılan ekrandır. */
class AAGuidanceSoundTypeSelectScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val prefs = runCatching { SharedPreferencesManager.get() }.getOrNull()
        val settings = MapVMProvider.getSettings()
        val current = GuidanceSoundType.normalize(
            settings?.guidanceSoundType?.value
                ?: runCatching { prefs?.getString(GuidanceSoundType.PREF_KEY, GuidanceSoundType.VOICE) }.getOrNull()
        )

        fun select(type: String) {
            if (settings != null) {
                applyGuidanceSoundTypeSetting(settings, MapVMProvider.get(), type)
            } else {
                runCatching { prefs?.saveString(GuidanceSoundType.PREF_KEY, type) }
            }
            // Bip seçildiğinde sürücü yeni yönlendirme sesini araç hoparlöründen hemen duyar.
            if (GuidanceSoundType.isBeep(type)) GuidanceBeep.playPreview(carContext)
        }

        val list = ItemList.Builder().apply {
            listOf(
                GuidanceSoundType.VOICE to R.string.txt_guidance_sound_voice,
                GuidanceSoundType.BEEP to R.string.txt_guidance_sound_beep
            ).forEach { (type, label) ->
                addItem(
                    Row.Builder()
                        .setTitle(carContext.getString(label))
                        .addText(if (current == type) "Seçili" else "")
                        .setOnClickListener {
                            select(type)
                            screenManager.pop()
                        }
                        .build()
                )
            }
        }.build()

        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.txt_guidance_sound_type))
            .setHeaderAction(Action.BACK)
            .setSingleList(list)
            .build()
    }
}

class AAMapTypeSelectScreen(carContext: CarContext) : Screen(carContext) {
    private val vm: MapViewModel? get() = MapVMProvider.get()
    private val settingsVm: MapSettingsViewModel? get() = MapVMProvider.getSettings()

    override fun onGetTemplate(): Template {
        val prefs = runCatching { SharedPreferencesManager.get() }.getOrNull()
        val current = runCatching { prefs?.getString("map_type", "default") }.getOrNull() ?: "default"

        val options = listOf(
            "default" to carContext.getString(R.string.txt_default),
            "satellite" to carContext.getString(R.string.txt_satellite)
        )

        val list = ItemList.Builder().apply {
            options.forEach { (key, label) ->
                addItem(
                    Row.Builder()
                        .setTitle(label)
                        .addText(if (current == key) carContext.getString(R.string.txt_selected) else "")
                        .setOnClickListener {
                            runCatching { prefs?.saveString("map_type", key) }
                            val mapType = if (key == "satellite") Enums.MapType.SATELLITE else Enums.MapType.DEFAULT
                            val mapViewAA = vm?.runtime?.mapViewAA
                            val v = vm
                            val s = settingsVm
                            if (v != null && s != null && mapViewAA != null) {
                                runCatching { applyMapTypeLayersAA(mapViewAA, v, s, mapType) }
                            }
                            screenManager.pop()
                        }
                        .build()
                )
            }
        }.build()

        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.txt_aa_map_type))
            .setHeaderAction(Action.BACK)
            .setSingleList(list)
            .build()
    }
}

class AASystemColorSelectScreen(carContext: CarContext) : Screen(carContext) {
    private val vm: MapViewModel? get() = MapVMProvider.get()
    private val settingsVm: MapSettingsViewModel? get() = MapVMProvider.getSettings()

    override fun onGetTemplate(): Template {
        val prefs = runCatching { SharedPreferencesManager.get() }.getOrNull()
        val current = runCatching { prefs?.getThemeMode() }.getOrNull()
            ?: (settingsVm?.themeMode?.value ?: Enums.ThemeMode.SYSTEM)

        val selected = when (current) {
            Enums.ThemeMode.SYSTEM -> resolveEffectiveThemeModeAA(carContext, current)
            else -> current
        }

        fun applyMode(mode: Enums.ThemeMode) {
            if (settingsVm?.themeMode?.value == mode) {
                return
            }
            runCatching { prefs?.saveThemeMode(mode) }
            runCatching { settingsVm?.themeMode?.value = mode }

            // AA haritasını anında güncelle (varsa)
            val v = vm
            val s = settingsVm
            val mapViewAA = v?.runtime?.mapViewAA
            if (v != null && s != null && mapViewAA != null) {
                runCatching {
                    val aaMode = if (carContext.isDarkMode) Enums.ThemeMode.DARK else mode
                    reloadVectorTileLayerAA(
                        context = carContext,
                        mapView = mapViewAA,
                        mapViewModel = v,
                        mapSettingsViewModel = s,
                        selectedMode = aaMode,
                        persistSelection = false
                    )
                }
            }

            // Telefon tarafındaki harita katmanını da güncelle (uygulama haritası)
            val phoneMapView = v?.runtime!!.mapView
            if (v != null && s != null && phoneMapView != null) {
                runCatching {
                    reloadVectorTileLayer(
                        // Telefon uygulamasının sistem temasını baz almak için global app context kullan
                        context = MyApplication.instance,
                        mapView = phoneMapView,
                        mapViewModel = v,
                        mapSettingsViewModel = s,
                        selectedMode = mode
                    )
                }
            }
        }

        val list = ItemList.Builder().apply {
            addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.txt_light_mode))
                    .addText(if (selected == Enums.ThemeMode.LIGHT) carContext.getString(R.string.txt_selected) else "")
                    .setOnClickListener {
                        applyMode(Enums.ThemeMode.LIGHT)
                        screenManager.pop()
                    }
                    .build()
            )

            addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.txt_dark_mode))
                    .addText(if (selected == Enums.ThemeMode.DARK) carContext.getString(R.string.txt_selected) else "")
                    .setOnClickListener {
                        applyMode(Enums.ThemeMode.DARK)
                        screenManager.pop()
                    }
                    .build()
            )
        }.build()

        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.txt_system_color))
            .setHeaderAction(Action.BACK)
            .setSingleList(list)
            .build()
    }
}
