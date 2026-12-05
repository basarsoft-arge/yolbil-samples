package com.basarsoft.connectedyolbil.screens.map.sheets

// Harita ve navigasyon ayarlarının gösterildiği ayarlar sheet'ini yönetir.

import com.basarsoft.connectedyolbil.model.SettingItem
import com.basarsoft.connectedyolbil.model.TruckDimensionRules
import com.basarsoft.connectedyolbil.model.TruckParam
import android.app.Activity
import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.annotation.DrawableRes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.BuildConfig
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.support.locale.LanguageChangeHelper
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.logic.reloadVectorTileLayer
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.screens.map.navigation.IconPrefs
import com.basarsoft.connectedyolbil.screens.map.navigation.GuidanceBeep
import com.basarsoft.connectedyolbil.screens.map.navigation.GuidanceSoundType
import com.basarsoft.connectedyolbil.screens.map.navigation.SoundMode
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode
import com.basarsoft.connectedyolbil.screens.map.state.VehicleDownloadState
import java.util.Locale
import com.basarsoft.connectedyolbil.screens.map.components.applyGuidanceSoundTypeSetting
import com.basarsoft.connectedyolbil.screens.map.components.applyVoiceGuidanceSetting
import com.basarsoft.connectedyolbil.screens.map.offline.OfflineRoutingDownloadService
import com.basarsoft.connectedyolbil.screens.map.logic.reapplySavedBlueDotIcon
import com.basarsoft.connectedyolbil.screens.map.logic.reloadMapTypeLayers
import com.basarsoft.connectedyolbil.screens.map.logic.restartApp
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.basarsoft.connectedyolbil.screens.map.enforcement.RadarAlertPreferences.Switch as AlertSwitch


class BottomSheetSettingsHandler(
    private val drawOfflineArea: () -> Unit,
    private val sharedPreferencesManager: SharedPreferencesManager,
    private val mainActivity: MainActivity,
    private val mapSettingsViewModel: MapSettingsViewModel,
    private val mapViewModel: MapViewModel

) {

    private fun openSearchSheetFromSettings() {
        mapSettingsViewModel.checkSheetSetting.value = false


        runCatching { mapViewModel.updateIsOnlyMapVisible(false) }

        mapViewModel.isRouteCreateMode.value = true
        mapViewModel.shouldAutoFocusSearchBar.value = true
        mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
    }

    @Composable
    fun BottomSheetContent() {
        LifecycleAwareBackHandler(
            enabled = true, onBack = {
                mapSettingsViewModel.checkSheetSetting.value = false
                mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
            })
        val isLandscape = isLandscape()

        val contentItems = listOf<(@Composable () -> Unit)?>( // nullable blok listesi
            { ActionButtonRow() },
            { DarkModeCard(mainActivity, mapSettingsViewModel, mapViewModel) },
            { VehicleSelectorCard(mainActivity, mapSettingsViewModel, mapViewModel) },
            { RouteSettingsCard(mapSettingsViewModel) },
            mapSettingsViewModel.developerMode.takeIf { it && !mapSettingsViewModel.developerVideoMode }?.let {
                { PoiVisibilityCard(mainActivity, mapSettingsViewModel, mapViewModel) }
            },
            { SpeedLimitCard() },
            { SpeedEnforcementSettingsCard() },
            {
                OfflineMapSettingsCardModern(
                    mainActivity = mainActivity,
                    drawOfflineArea = drawOfflineArea
                )
            },
            mapSettingsViewModel.vehicleType.value.takeIf { it != 2 }?.let {
                { FuelTypeSelectorCard(mapSettingsViewModel) }
            },
            { MeasureToolsCard() },
            //{ ZoomProfileCard() },
            { SoundSettingsCard() },
            mapSettingsViewModel.vehicleType.value.takeIf { it == 1 }?.let {
                { TruckSettingsInline(mapSettingsViewModel = mapSettingsViewModel) }
            },
            mapSettingsViewModel.vehicleType.value.takeIf { it == 1 }?.let {
                { DangerousGoodsSettingsInline(mapSettingsViewModel = mapSettingsViewModel) }
            },
            { NavigationToggleSettings(mainActivity, mapSettingsViewModel, mapViewModel) },
            { AppLanguageCard() },
            { VersionInfoBox(viewModel = mapSettingsViewModel) }).filterNotNull() //

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isLandscape) 12.dp else 16.dp)
                .padding(bottom = 35.dp)
                .verticalScroll(rememberScrollState())
        ) {
            contentItems.withThemedDividers().forEach { it() }
        }
    }



    @Composable
    fun List<@Composable () -> Unit>.withThemedDividers(): List<@Composable () -> Unit> {
        val dividerColor = when (mapSettingsViewModel.themeMode.value) {
            Enums.ThemeMode.DARK -> Color.White.copy(alpha = 0.3f)
            Enums.ThemeMode.LIGHT -> Color.Black.copy(alpha = 0.3f)
            Enums.ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) {
                Color.White.copy(alpha = 0.3f)
            } else {
                Color.Black.copy(alpha = 0.3f)
            }
        }

        return flatMapIndexed { index, item ->
            if (index == lastIndex) listOf(item)
            else listOf(item, {
                Divider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    thickness = 1.dp,
                    color = dividerColor
                )
            })
        }
    }




    @Composable
    fun DarkModeCard(
        mainActivity: Activity,
        mapSettingsViewModel: MapSettingsViewModel,
        mapViewModel: MapViewModel
    ) {
        val options = listOf(
            Triple(Enums.ThemeMode.SYSTEM, R.string.txt_system_mode, R.drawable.img_traffic_off_min),
            Triple(Enums.ThemeMode.LIGHT, R.string.txt_light_mode, R.drawable.img_traffic_off_min),
            Triple(Enums.ThemeMode.DARK, R.string.txt_dark_mode, R.drawable.img_dark)
        )

        val selectedItem = mapSettingsViewModel.themeMode.value

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.txt_dark_mode),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                options.forEach { (mode, labelRes, imageRes) ->
                    val isSelected = selectedItem == mode

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f) //
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = 2.dp,
                                color = if (isSelected) colorResource(id = R.color.primaryBlue) else Color.Transparent,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                if (mapSettingsViewModel.themeMode.value == mode) {
                                    return@clickable
                                }
                                mapSettingsViewModel.themeMode.value = mode
                                sharedPreferencesManager.saveThemeMode(mode)

                                reloadVectorTileLayer(
                                    context = mainActivity,
                                    mapView = mapViewModel.runtime.mapView!!,
                                    mapViewModel = mapViewModel,
                                    mapSettingsViewModel = mapSettingsViewModel,
                                    selectedMode = mode
                                )

                                if (mapViewModel.isCarMode.value){
                                    AAMapControls.bridge?.refreshHostTheme()
                                }
                            }
                    ) {
                        Image(
                            painter = painterResource(id = imageRes),
                            contentDescription = stringResource(labelRes),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2.5f) //
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(id = labelRes),
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) colorResource(id = R.color.primaryBlue) else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }


    @Composable
    fun PoiVisibilityCard(
        mainActivity: Activity,
        mapSettingsViewModel: MapSettingsViewModel,
        mapViewModel: MapViewModel
    ) {
        var isExpanded by rememberSaveable { mutableStateOf(false) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.txt_poi_visibility),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            if (isExpanded) {
                Enums.PoiVisibilityType.values().forEach { poiType ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(poiType.labelRes),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )

                        CustomSwitchToggle(
                            checked = mapSettingsViewModel.isPoiCategoryVisible(poiType),
                            onCheckedChange = { isVisible ->
                                mapSettingsViewModel.updatePoiCategoryVisible(poiType, isVisible)
                                mapViewModel.runtime.mapView?.let { mapView ->
                                    reloadMapTypeLayers(
                                        context = mainActivity,
                                        mapView = mapView,
                                        mapViewModel = mapViewModel,
                                        mapSettingsViewModel = mapSettingsViewModel,
                                        selectedMapType = mapSettingsViewModel.selectedMapType.value,
                                        // POI gorunurlugu decoder'a kurulum aninda
                                        // isleniyor; katman yeniden kurulmali.
                                        forceRebuild = true
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }



    @Composable
    fun OfflineMapSettingsCardModern(
        mainActivity: Activity,
        drawOfflineArea: () -> Unit
    ) {
        val coroutineScope = rememberCoroutineScope()
        var showOptions by remember { mutableStateOf(false) }
        var isAutoDownloadEnabled by remember {
            mutableStateOf(sharedPreferencesManager.getMapState("auto_download_map"))
        }
        var showDialog by remember { mutableStateOf(false) }
        var pendingSwitchValue by remember { mutableStateOf(isAutoDownloadEnabled) }
        var waitForPromptResult by remember { mutableStateOf(false) }
        var waitForDownloadBeforeDialog by remember { mutableStateOf(false) }

        LaunchedEffect(mapViewModel.isOfflineDownloadPromptVisible.value, waitForPromptResult) {
            if (waitForPromptResult && !mapViewModel.isOfflineDownloadPromptVisible.value) {
                waitForPromptResult = false
                if (mapViewModel.isOfflineDownloadRunning.value) {
                    waitForDownloadBeforeDialog = true
                } else {
                    showDialog = true
                }
            }
        }

        LaunchedEffect(mapViewModel.isOfflineDownloadRunning.value, waitForDownloadBeforeDialog) {
            if (waitForDownloadBeforeDialog && !mapViewModel.isOfflineDownloadRunning.value) {
                if (BaseSettings.offlineDataFile(mainActivity).exists()) {
                    waitForDownloadBeforeDialog = false
                    showDialog = true
                } else {
                    waitForDownloadBeforeDialog = false
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Üst başlık satırı
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.txt_use_offline_map_data),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clickable {     mapViewModel.updateIsOnlyMapVisible(true)
                            drawOfflineArea()  }
                        .padding(end = 8.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_download_map),
                        contentDescription =stringResource(R.string.txt_download),
                        tint = colorResource(id = R.color.primaryBlue),
                        modifier = Modifier.size(13.5.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.txt_download),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorResource(id = R.color.primaryBlue)
                    )
                }

                CustomSwitchToggle(
                    checked = isAutoDownloadEnabled,
                    onCheckedChange = { isChecked ->
                        waitForDownloadBeforeDialog = false
                        if (isChecked && !BaseSettings.offlineDataFile(mainActivity).exists()) {
                            Toast.makeText(
                                mainActivity,
                                mainActivity.getString(R.string.txt_offline_download_required_before_switch),
                                Toast.LENGTH_SHORT
                            ).show()
                            mapViewModel.requestOfflineDownloadConfirmation(mandatory = false)
                            return@CustomSwitchToggle
                        }
                        coroutineScope.launch {
                            var promptShown = false
                            if (isChecked) {
                                promptShown = OfflineRoutingDownloadService.promptUpdateIfNeeded(mapViewModel)
                            }
                            pendingSwitchValue = isChecked
                            if (promptShown) {
                                waitForPromptResult = true
                            } else {
                                showDialog = true
                            }
                        }
                    }
                )
            }

        }

        // Switch tetiklenince uyarı dialogu
        if (showDialog) {
            AlertDialog(
                onDismissRequest = { showDialog = false },
                title = { Text(text = stringResource(R.string.txt_change_mode)) },
                text = { Text(text = stringResource(R.string.txt_offline_confirm)) },
                confirmButton = {
                    TextButton(onClick = {
                        isAutoDownloadEnabled = pendingSwitchValue
                        sharedPreferencesManager.saveMapState(
                            pendingSwitchValue,
                            "auto_download_map"
                        )
                        mapViewModel.updateOfflineModeActive(pendingSwitchValue == true)
                        showDialog = false
                        restartApp(mainActivity)
                    }) {
                        Text(text = stringResource(R.string.txt_yes),color = mapSettingsViewModel.appColors.NeutralTers50)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        pendingSwitchValue = isAutoDownloadEnabled
                        showDialog = false
                    }) {
                            Text(text = stringResource(R.string.txt_no), color = mapSettingsViewModel.appColors.NeutralTers50)
                    }
                }
            )
        }
    }


    @Composable
    fun AppLanguageCard() {
        val languageChangeHelper = remember { LanguageChangeHelper() }
        val availableLanguages = languageChangeHelper.allLanguages
        val currentCode = mapSettingsViewModel.systemLanguage.value

        val safeCurrentLanguage = availableLanguages.firstOrNull { it.code == currentCode }
            ?: availableLanguages.firstOrNull() ?: return

        val onCurrentLanguageChange: (String) -> Unit = let@{ newLanguage ->
            if (newLanguage == mapSettingsViewModel.systemLanguage.value) return@let
            sharedPreferencesManager.saveUserLanguage(newLanguage)
            mapSettingsViewModel.updateSystemLanguage(newLanguage)
            applyLocalesCompat(mainActivity, newLanguage)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.txt_app_language),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )

            LanguagesDropdown(
                languagesList = availableLanguages,
                currentLanguage = safeCurrentLanguage.code,
                onCurrentLanguageChange = onCurrentLanguageChange
            )
        }
    }

    private fun applyLocalesCompat(activity: android.app.Activity, tag: String) {
        // SDK metinleri de yeni dile geçer.
        com.basarsoft.connectedyolbil.support.locale.LocalizationManager.setLanguage(activity, tag)
        // "tr_TR" -> "tr-TR" normalizasyonu
        val norm = tag.trim().replace('_', '-')

        // Seçilecek locale
        val locale = if (norm.isBlank()) java.util.Locale.getDefault()
        else java.util.Locale.forLanguageTag(norm)

        // 0) Varsayılan Locale'i güncelle (bazı OEM'ler için kritik)
        java.util.Locale.setDefault(locale)

        // 1) AppCompat: Uygulama dili (in-app locales)
        runCatching {
            val compat = if (norm.isBlank())
                androidx.core.os.LocaleListCompat.getEmptyLocaleList()
            else
                androidx.core.os.LocaleListCompat.forLanguageTags(norm)
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(compat)
        }

        // 2) Android 13+ per-app dil (platform API)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val lm = activity.getSystemService(android.app.LocaleManager::class.java)
            lm?.applicationLocales = if (norm.isBlank())
                android.os.LocaleList.getEmptyLocaleList()
            else
                android.os.LocaleList.forLanguageTags(norm)
        }

        // 3) Eski cihazlar & bazı OEM'ler: HEM Activity hem Application Resources'u güncelle
        fun updateRes(res: android.content.res.Resources) {
            val cfg = android.content.res.Configuration(res.configuration).apply {
                if (android.os.Build.VERSION.SDK_INT >= 24) {
                    setLocales(android.os.LocaleList(locale))
                } else {
                    @Suppress("DEPRECATION")
                    setLocale(locale)
                }
                setLayoutDirection(locale)
            }
            @Suppress("DEPRECATION")
            res.updateConfiguration(cfg, res.displayMetrics)
        }
        updateRes(activity.resources)
        updateRes(activity.applicationContext.resources)

        if (android.os.Build.VERSION.SDK_INT < 33) {
            activity.recreate()
        }
    }





    @Composable
    fun VersionInfoBox(viewModel: MapSettingsViewModel) {
        var clickCount by remember { mutableStateOf(0) }
        var videoClickCount by remember(viewModel.developerMode) { mutableStateOf(0) }

        Column(
            modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)) {
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                fontSize = 13.sp,
                color = Color.Gray,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().clickable {
                    clickCount++
                    if (clickCount >= 5) {
                        viewModel.toggleDeveloperMode()
                        clickCount = 0
                    }
                }
            )

            if (viewModel.developerMode) {
                Text(
                    text = stringResource(R.string.txt_developer_mode_on) +
                        if (viewModel.developerVideoMode) " · Video" else "",
                    fontSize = 13.sp,
                    color = Color.Red,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            videoClickCount++
                            if (videoClickCount >= 5) {
                                viewModel.toggleDeveloperVideoMode()
                                videoClickCount = 0
                            }
                        }
                        .padding(top = 4.dp)
                )
            }
        }
    }


    @Composable
    fun LanguagesDropdown(
        modifier: Modifier = Modifier,
        languagesList: List<LanguageChangeHelper.Language>,
        currentLanguage: String,
        onCurrentLanguageChange: (String) -> Unit,
    ) {
        var expanded by remember { mutableStateOf(false) }
        var selectedItem by remember { mutableStateOf(languagesList.first { it.code == currentLanguage }) }

        Box(
            modifier = modifier.wrapContentSize(Alignment.TopEnd)
        ) {
            Button(onClick = { expanded = true }) {
                Text(selectedItem.name, color = MaterialTheme.colorScheme.onSurface)
            }

            DropdownMenu(
                expanded = expanded, onDismissRequest = { expanded = false }) {
                languagesList.forEach { item ->
                    DropdownMenuItem(text = {
                        Text(
                            item.name, color = MaterialTheme.colorScheme.onSurface
                        )
                    }, onClick = {
                        selectedItem = item
                        expanded = false
                        onCurrentLanguageChange(selectedItem.code)
                    })
                }
            }
        }
    }

    @Composable
    fun ActionButtonRow() {
        var selectedIndex by remember { mutableStateOf(sharedPreferencesManager.getVehicleSelection()) }

        val items = listOf(
            Triple(R.drawable.ic_car, stringResource(R.string.txt_car), 0),
            Triple(R.drawable.ic_truck, stringResource(R.string.txt_truck), 1),
            Triple(R.drawable.ic_walk, stringResource(R.string.txt_pedestrian), 2)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = stringResource(R.string.txt_selected_vehicle),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = mapSettingsViewModel.appColors.Neutral800
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEach { (iconRes, label, index) ->
                    val isSelected = selectedIndex == index
                    val backgroundColor = if (isSelected) Color(0xFFCCF4F9) else Color.Transparent
                    val contentColor =
                        if (isSelected) colorResource(id = R.color.primaryBlue) else MaterialTheme.colorScheme.onSurface

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(32.dp))
                            .background(backgroundColor)
                            .clickable {
                                selectedIndex = index
                                sharedPreferencesManager.saveVehicleSelection(index)
                                mapSettingsViewModel.updateTranslation(index)
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            painter = painterResource(id = iconRes),
                            contentDescription = label,
                            tint = contentColor,
                            modifier = Modifier.size(25.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = label,
                            color = contentColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow= TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun MeasureToolsCard() {
        val measureButtons = listOf(
            Triple(
                R.drawable.mesafe_hesapla,
                stringResource(R.string.txt_measure_distance),
                Enums.MeasureMode.DISTANCE
            ),
            Triple(
                R.drawable.alanhesapla,
                stringResource(R.string.txt_measure_area),
                Enums.MeasureMode.AREA
            )
        )
        var isExpanded by rememberSaveable { mutableStateOf(false) }
        val iconTint = MaterialTheme.colorScheme.onSurface
        val textColor = MaterialTheme.colorScheme.onSurface
        val measureItemContentColor = when (mapSettingsViewModel.themeMode.value) {
            Enums.ThemeMode.DARK -> Color.White
            Enums.ThemeMode.LIGHT -> MaterialTheme.colorScheme.onSurface
            Enums.ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) {
                Color.White
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            val activeMeasureMode = mapViewModel.activeMeasureMode.value
            val pendingMeasureMode = mapViewModel.pendingMeasureMode.value
            val selectedMode =
                if (pendingMeasureMode != Enums.MeasureMode.NONE) pendingMeasureMode else activeMeasureMode

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(id = R.string.txt_measurement_tools),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.txt_measurement_tools_toggle_desc),
                    tint = iconTint
                )
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    measureButtons.forEach { (imageRes, label, mode) ->
                        val isSelected = selectedMode == mode
                        val cardInteraction = remember { MutableInteractionSource() }
                        val isPressed by cardInteraction.collectIsPressedAsState()
                        val borderColor =
                            if (isSelected || isPressed) colorResource(id = R.color.primaryBlue) else Color.Transparent

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    color = if (isPressed) colorResource(id = R.color.primaryBlue).copy(alpha = 0.06f) else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable(
                                    interactionSource = cardInteraction,
                                    indication = null
                                ) {
                                    mapSettingsViewModel.checkSheetSetting.value = false
                                    mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                                    mapViewModel.requestMeasureStart(mode)
                                }
                                .testTag(
                                    if (mode == Enums.MeasureMode.DISTANCE) {
                                        "distanceToggleButton"
                                    } else {
                                        "areaToggleButton"
                                    }
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(2.4f)
                                    .clip(RoundedCornerShape(10.dp))
                            ) {
                                Image(
                                    painter = painterResource(id = imageRes),
                                    contentDescription = label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = measureItemContentColor,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun FuelTypeSelectorCard(mapSettingsViewModel: MapSettingsViewModel) {
        val selectedFuelType = mapSettingsViewModel.fuelType.value
        val fuelConsumption = mapSettingsViewModel.fuelConsumption.value
        var isExpanded by remember { mutableStateOf(false) }
        val isDarkTheme = when (mapSettingsViewModel.themeMode.value) {
            Enums.ThemeMode.DARK -> true
            Enums.ThemeMode.LIGHT -> false
            Enums.ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }

        val fuelOptions = listOf(
            Triple(0, stringResource(R.string.txt_fuel_diesel), R.drawable.dizel),
            Triple(1, stringResource(R.string.txt_fuel_gasoline), R.drawable.benzin),
            Triple(2, stringResource(R.string.txt_fuel_lpg), R.drawable.gas)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            // Toggle button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { isExpanded = !isExpanded }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(id = R.string.txt_fuel_preferences),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            // Collapsible content
            if (isExpanded) {
                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.txt_fuel_type),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = mapSettingsViewModel.appColors.Neutral800,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    fuelOptions.forEach { (typeId, label, iconRes) ->
                        val isSelected = selectedFuelType == typeId
                        val backgroundColor = if (isSelected) Color(0xFFCCF4F9) else Color.Transparent
                        val contentColor =
                            if (isSelected) colorResource(id = R.color.primaryBlue) else MaterialTheme.colorScheme.onSurface

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(32.dp))
                                .background(backgroundColor)
                                .clickable {
                                    mapSettingsViewModel.fuelType.value = typeId
                                    sharedPreferencesManager.saveString("fuel_type_int", typeId.toString())
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            val iconSize = if (typeId == 0) 15.dp else 14.dp
                            Image(
                                painter = painterResource(id = iconRes),
                                contentDescription = stringResource(R.string.txt_icon_with_label, label),
                                modifier = Modifier.size(iconSize),
                                colorFilter = if (isDarkTheme && !isSelected) {
                                    ColorFilter.tint(Color.White)
                                } else {
                                    null
                                },
                                contentScale = ContentScale.Fit
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = label,
                                color = contentColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.txt_fuel_consumption),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = mapSettingsViewModel.appColors.Neutral800,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                Spacer(modifier = Modifier.height(8.dp))

                val consumptionText = remember(fuelConsumption) {
                    mutableStateOf(if (fuelConsumption > 0f) fuelConsumption.toString() else "")
                }

                OutlinedTextField(
                    value = consumptionText.value,
                    onValueChange = { newValue ->
                        if (newValue.isEmpty() || newValue.matches(Regex("^\\d*\\.?\\d*$"))) {
                            consumptionText.value = newValue
                            val parsedValue = newValue.toFloatOrNull() ?: 0f
                            mapSettingsViewModel.fuelConsumption.value = parsedValue
                            sharedPreferencesManager.saveFloat("fuel_consumption", parsedValue)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.txt_fuel_consumption_example)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = mapSettingsViewModel.appColors.Primary500,
                        unfocusedBorderColor = mapSettingsViewModel.appColors.Neutral300
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }




    @Composable
    fun SpeedLimitCard() {
        var isSpeedLimitEnabled by remember {
            mutableStateOf(sharedPreferencesManager.getTopSpeedVisible("speed_limit"))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.txt_enable_speed_limit),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )

            CustomSwitchToggle(
                checked = isSpeedLimitEnabled, onCheckedChange = { isChecked ->
                    isSpeedLimitEnabled = isChecked
                    sharedPreferencesManager.saveTopSpeedVisible(isChecked, "speed_limit")
                    mapSettingsViewModel.updateTopSpeedVisible(isChecked) //
                }
            )
        }
    }


    /** Fixed radar and average-speed corridor switches; both on by default, each turns its whole kind off. */
    @Composable
    fun SpeedEnforcementSettingsCard() {
        val prefs = com.basarsoft.connectedyolbil.screens.map.enforcement.RadarAlertPreferences
        val controller = com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementController
        prefs.init(mainActivity.applicationContext) // Once; loads the saved switches before the first frame.
        val rows = listOf(
            AlertSwitch.FIXED_RADAR to R.string.txt_settings_fixed_radar,
            AlertSwitch.AVERAGE_SPEED_CORRIDOR to R.string.txt_settings_speed_corridor
        )
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            rows.forEachIndexed { index, (switch, label) ->
                if (index > 0) Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(label),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    CustomSwitchToggle(
                        checked = prefs.state(switch).value,
                        onCheckedChange = { prefs.set(switch, it, controller.currentEnforcement()) }
                    )
                }
            }
        }
    }

    @Composable
    fun NavigationToggleSettings(
        mainActivity: MainActivity,
        mapSettingsViewModel: MapSettingsViewModel,
        mapViewModel: MapViewModel
    ) {
        val isDarkTheme = when (mapSettingsViewModel.themeMode.value) {
            Enums.ThemeMode.DARK -> true
            Enums.ThemeMode.LIGHT -> false
            Enums.ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }
        val routeCreateBannerRes = when (mapSettingsViewModel.themeMode.value) {
            Enums.ThemeMode.DARK -> R.drawable.dark_rotalama
            Enums.ThemeMode.LIGHT -> R.drawable.rota_olustur
            Enums.ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) {
                R.drawable.dark_rotalama
            } else {
                R.drawable.rota_olustur
            }
        }
        val lightBannerPainter = painterResource(id = R.drawable.rota_olustur)
        val lightBannerAspectRatio = remember(lightBannerPainter) {
            val size = lightBannerPainter.intrinsicSize
            if (size.width > 0f && size.height > 0f) {
                size.width / size.height
            } else {
                3f
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                val routeBannerInteraction = remember { MutableInteractionSource() }
                val isRouteBannerPressed by routeBannerInteraction.collectIsPressedAsState()
                var showRouteBannerSelected by remember { mutableStateOf(false) }
                val routeBannerBorderColor =
                    if (showRouteBannerSelected || isRouteBannerPressed) {
                        colorResource(id = R.color.primaryBlue)
                    } else {
                        Color.Transparent
                    }

                LaunchedEffect(showRouteBannerSelected) {
                    if (showRouteBannerSelected) {
                        delay(140)
                        openSearchSheetFromSettings()
                        showRouteBannerSelected = false
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .widthIn(min = 220.dp, max = 320.dp)
                        .align(Alignment.CenterHorizontally)
                        .aspectRatio(lightBannerAspectRatio)
                        .clip(RoundedCornerShape(12.dp))
                        .border(
                            width = 2.dp,
                            color = routeBannerBorderColor,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable(
                            interactionSource = routeBannerInteraction,
                            indication = null
                        ) {
                            if (!showRouteBannerSelected) {
                                showRouteBannerSelected = true
                            }
                        }
                ) {
                    Image(
                        painter = painterResource(id = routeCreateBannerRes),
                        contentDescription = stringResource(R.string.txt_routing_banner_desc),
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (isDarkTheme) {
                                    scaleX = 1.30f
                                    scaleY = 1.30f
                                }
                            },
                        contentScale = ContentScale.Fit
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.txt_plan_trip),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    @Composable
    fun RouteSettingsCard(mapSettingsViewModel: MapSettingsViewModel) {
        var isExpanded by rememberSaveable { mutableStateOf(false) }
        val toggleItems = listOf(
            SettingItem(
                "setAvoidHighway",
                stringResource(R.string.txt_highway),
                R.drawable.ic_highway
            ),
            SettingItem(
                "setAvoidTollRoad",
                stringResource(R.string.txt_toll_road),
                R.drawable.ic_toll
            ),
            SettingItem(
                "setAvoidPrivateRoad",
                stringResource(R.string.txt_private_road),
                R.drawable.ic_private
            ),
            SettingItem("setUseFerry", stringResource(R.string.txt_ferry), R.drawable.ic_ferry),
            SettingItem(
                "setRoadSignCardEnabled",
                stringResource(R.string.txt_road_sign_card),
                R.drawable.ic_info
            ),
        ).let { items ->
            items + listOf(
                SettingItem(
                    "setManeuverArrowsEnabled",
                    stringResource(R.string.txt_maneuver_line_visibility),
                    R.drawable.ic_direction
                ),
                SettingItem(
                    "setManeuverPopupsEnabled",
                    stringResource(R.string.txt_maneuver_popup_visibility),
                    R.drawable.ic_info
                ),
                SettingItem(
                    "setDriverAlertsOnRouteEnabled",
                    stringResource(R.string.txt_driver_alerts_on_route),
                    R.drawable.ic_info
                ),
                SettingItem(
                    "setRouteProgressRemainingInfoEnabled",
                    stringResource(R.string.txt_route_progress_remaining_info),
                    R.drawable.ic_info
                )
            ).filter { item ->
                item.key == "setDriverAlertsOnRouteEnabled" ||
                    (mapSettingsViewModel.developerMode && !mapSettingsViewModel.developerVideoMode)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.txt_settings_route),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            if (isExpanded) {
                toggleItems.forEachIndexed { index, item ->
                    val defaultEnabled = item.key == "setManeuverArrowsEnabled" ||
                        item.key == "setManeuverPopupsEnabled" ||
                        item.key == "setDriverAlertsOnRouteEnabled" ||
                        item.key == "setRouteProgressRemainingInfoEnabled"
                    // Karşılıklı kapanan ayarlar aynı durumu izler.
                    val isChecked = when (item.key) {
                        "setRoadSignCardEnabled" -> mapSettingsViewModel.roadSignCardEnabled
                        "setDriverAlertsOnRouteEnabled" -> mapSettingsViewModel.driverAlertsOnRouteEnabled
                        else -> remember(item.key) {
                            mutableStateOf(sharedPreferencesManager.getSetting(item.key, defaultEnabled))
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = item.iconRes),
                            contentDescription = item.label,
                            modifier = Modifier
                                .size(24.dp)
                                .padding(end = 12.dp),
                            tint = Color.Unspecified
                        )
                        Text(
                            text = item.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        CustomSwitchToggle(
                            checked = isChecked.value,
                            onCheckedChange = { newValue ->
                                isChecked.value = newValue
                                sharedPreferencesManager.saveSetting(item.key, newValue)
                                mapSettingsViewModel.updateSetting(item.key, newValue)
                            }
                        )
                    }

                    Divider(
                        color = Color.LightGray.copy(alpha = 0.5f),
                        thickness = 1.dp
                    )
                }

                IstanbulCrossingsAccordion(
                    labelStyle = LocalTextStyle.current.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    activeColor = mapSettingsViewModel.appColors.Primary500,
                    inactiveColor = mapSettingsViewModel.appColors.Primary100,
                    truckMode = mapSettingsViewModel.vehicleType.value == 1,
                    avoidJuly15MartyrsBridge = mapSettingsViewModel.avoidJuly15MartyrsBridge.value,
                    avoidFatihSultanMehmetBridge = mapSettingsViewModel.avoidFatihSultanMehmetBridge.value,
                    avoidYavuzSultanSelimBridge = mapSettingsViewModel.avoidYavuzSultanSelimBridge.value,
                    avoidOsmangaziBridge = mapSettingsViewModel.avoidOsmangaziBridge.value,
                    avoidEurasiaTunnel = mapSettingsViewModel.avoidEurasiaTunnel.value,
                    onChange = { key, enabled ->
                        sharedPreferencesManager.saveSetting(key, enabled)
                        mapSettingsViewModel.updateSetting(key, enabled)
                    }
                )
                ManeuverInfoPositionRow(mapSettingsViewModel)
            }
        }
    }

    /** Yönlendirme bandında ok ve mesafenin solda mı sağda mı gösterileceğini seçtirir. */
    @Composable
    private fun ManeuverInfoPositionRow(mapSettingsViewModel: MapSettingsViewModel) {
        var expanded by remember { mutableStateOf(false) }
        val options = listOf(
            "left" to stringResource(R.string.txt_maneuver_info_left),
            "right" to stringResource(R.string.txt_maneuver_info_right)
        )
        val selected = mapSettingsViewModel.maneuverInfoPosition.value

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_direction),
                contentDescription = null,
                modifier = Modifier
                    .size(24.dp)
                    .padding(end = 12.dp),
                tint = Color.Unspecified
            )
            Text(
                text = stringResource(R.string.txt_maneuver_info_position),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Box(modifier = Modifier.wrapContentSize(Alignment.TopEnd)) {
                TextButton(onClick = { expanded = true }) {
                    Text(
                        text = options.firstOrNull { it.first == selected }?.second ?: options.first().second,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    options.forEach { (key, label) ->
                        DropdownMenuItem(
                            text = { Text(label, color = MaterialTheme.colorScheme.onSurface) },
                            onClick = {
                                expanded = false
                                mapSettingsViewModel.updateManeuverInfoPosition(key)
                            }
                        )
                    }
                }
            }
        }
    }


    @Composable
    fun ZoomProfileCard() {
        var selected by remember { mutableStateOf(sharedPreferencesManager.getString("zoom_profile", "close")) }

        val options = listOf(
            Triple("very_close", R.string.txt_zoom_profile_very_close, R.drawable.img_very_close),
            Triple("close", R.string.txt_zoom_profile_close, R.drawable.img_close),
            Triple("far", R.string.txt_zoom_profile_far, R.drawable.img_far),
            Triple("very_far", R.string.txt_zoom_profile_very_far, R.drawable.img_very_far)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.txt_zoom_profile_title),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            val imageAspectByRes = mapOf(
                R.drawable.img_very_close to 1.20f,
                R.drawable.img_close to 1.20f,
                R.drawable.img_far to 1.20f,
                R.drawable.img_very_far to 1.20f
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                options.forEach { (value, labelRes, imageRes) ->
                    val isSelected = selected == value
                    val aspect = imageAspectByRes[imageRes] ?: 1.5f

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = 2.dp,
                                color = if (isSelected) colorResource(id = R.color.primaryBlue) else Color.Transparent,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                selected = value
                                sharedPreferencesManager.saveString("zoom_profile", value)
                            }
                    ) {
                        Image(
                            painter = painterResource(id = imageRes),
                            contentDescription = stringResource(id = labelRes),
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(aspect)
                                .clip(RoundedCornerShape(10.dp))
                        )



                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(id = labelRes),
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) colorResource(id = R.color.primaryBlue) else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun CustomSwitchToggle(
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit
    ) {
        val toggleColor = if (checked) mapSettingsViewModel.appColors.Primary500 else mapSettingsViewModel.appColors.Primary100
        val thumbIcon = if (checked) R.drawable.check else R.drawable.close
        val thumbOffset by animateDpAsState(targetValue = if (checked) 24.dp else 6.dp)

        Box(
            modifier = Modifier
                .width(52.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(50))
                .background(toggleColor)
                .clickable { onCheckedChange(!checked) },
             contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
           Icon(
               painter = painterResource(thumbIcon),
               tint = Color.Black,
               contentDescription = stringResource(R.string.txt_toggle_button),
               modifier = Modifier.size(15.dp)
           )
            }
        }
    }


    @Composable
    fun TruckSettingsInline(
        mapSettingsViewModel: MapSettingsViewModel
    ) {
        val truckParams = listOf(
            truckDimensionParam(TruckDimensionRules.WEIGHT, stringResource(R.string.label_weight), "ton"),
            truckDimensionParam(TruckDimensionRules.LENGTH, stringResource(R.string.label_length), "m"),
            truckDimensionParam(TruckDimensionRules.WIDTH, stringResource(R.string.label_width), "m"),
            truckDimensionParam(TruckDimensionRules.HEIGHT, stringResource(R.string.label_height), "m"),
            TruckParam("param_speed", stringResource(R.string.label_speed), "km/h", 30f, 130f, 90f)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.truck_settings_title),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            truckParams.forEachIndexed { index, param ->
                TruckParamSliderCompact(
                    param = param,
                    mapSettingsViewModel = mapSettingsViewModel
                )

                if (index != truckParams.lastIndex) {
                    Divider(
                        color = mapSettingsViewModel.appColors.Primary500,
                        thickness = 0.7.dp,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            }
        }
    }


    // Ölçü slider'larının aralığı ve varsayılanı ortak kuraldan gelir
    private fun truckDimensionParam(key: String, label: String, unit: String): TruckParam {
        val rule = TruckDimensionRules.ruleFor(key) ?: error("Unknown truck dimension: $key")
        return TruckParam(key, label, unit, rule.min, rule.max, rule.defaultValue)
    }

    @Composable
    fun TruckParamSliderCompact(
        param: TruckParam,
        mapSettingsViewModel: MapSettingsViewModel
    ) {
        val isDimension = param.key in TruckDimensionRules.keys
        val initialFloat = if (isDimension) {
            mapSettingsViewModel.storedTruckDimension(param.key)
        } else {
            sharedPreferencesManager!!.getFloat(param.key, param.defaultValue)
        }
        var sliderValue by rememberSaveable(param.key) { mutableStateOf(initialFloat) }
        var textValue by rememberSaveable(param.key + "_text") {
            mutableStateOf(String.format("%.1f", initialFloat))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            // Etiket (Küçük yazı)
            Text(
                text = param.label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Slider
                Slider(
                    value = sliderValue,
                    onValueChange = {
                        if (isDimension) {
                            // Gösterilen, kaydedilen ve ViewModel'deki değer aynı (0.1 adımına yuvarlanmış) değerdir.
                            val accepted = mapSettingsViewModel.saveTruckDimension(param.key, it) ?: return@Slider
                            sliderValue = accepted
                            textValue = String.format("%.1f", accepted)
                            return@Slider
                        }
                        sliderValue = it
                        textValue = String.format("%.1f", it)
                        sharedPreferencesManager!!.saveFloat(param.key, it)
                        mapSettingsViewModel.updateTruckParamInViewModel(
                            param.key,
                            it,
                            mapSettingsViewModel
                        )
                    },
                    valueRange = param.min..param.max,
                    modifier = Modifier
                        .weight(1f)
                        .height(24.dp), // ⬅️ Yükseklik küçültüldü
                    colors = SliderDefaults.colors(
                        thumbColor = mapSettingsViewModel.appColors.Primary100,
                        activeTrackColor = mapSettingsViewModel.appColors.Primary500,
                        inactiveTrackColor = Color.LightGray
                    )
                )

                Spacer(modifier = Modifier.width(6.dp))

                // Küçük değer kutusu
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFF0F0F0)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${textValue} ${param.unit}",
                        fontSize = 11.sp,
                        color = Color.Black
                    )
                }
            }
        }
    }


    @Composable
    fun DangerousGoodsSettingsInline(
        mapSettingsViewModel: MapSettingsViewModel
    ) {
        val options = listOf(
            Triple("explosive", R.string.label_explosive, R.drawable.ic_explosive),
            Triple("flammable", R.string.label_flammable, R.drawable.ic_flammable),
            Triple("toxic", R.string.label_toxic, R.drawable.ic_toxic),
            Triple("radioactive", R.string.label_radioactive, R.drawable.ic_radioactive),
            Triple("corrosive", R.string.label_corrosive, R.drawable.ic_corrosive)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.title_dangerous_goods),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 8.dp)
            )

            options.forEachIndexed { index, (key, labelRes, iconRes) ->
                var isChecked by remember { mutableStateOf(sharedPreferencesManager!!.getSetting(key)) }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(id = iconRes),
                        contentDescription = stringResource(R.string.txt_toggle_button),
                        modifier = Modifier
                            .size(24.dp)
                            .padding(end = 12.dp),
                        tint = Color.Unspecified
                    )

                    Text(
                        text = stringResource(id = labelRes),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )

                    CustomSwitchToggle(
                        checked = isChecked,
                        onCheckedChange = { newValue ->
                            isChecked = newValue
                            sharedPreferencesManager!!.saveSetting(key, newValue)
                            mapSettingsViewModel.updateDangerousGoods(key, newValue)
                        }
                    )
                }

                if (index != options.lastIndex) {
                    Divider(
                        color = Color.LightGray.copy(alpha = 0.5f),
                        thickness = 1.dp
                    )
                }
            }
        }
    }

    @Composable
    fun VehicleSelectorCard(
        mainActivity: Activity,
        mapSettingsViewModel: MapSettingsViewModel,
        mapViewModel: MapViewModel
    ) {
        val defaultVehicles = listOf(
            Triple(IconPrefs.TYPE_CAR, R.drawable.caricon, stringResource(R.string.txt_car)),
            Triple(IconPrefs.TYPE_TRUCK, R.drawable.truckicon_white, stringResource(R.string.txt_truck)),
            Triple(IconPrefs.TYPE_WALK, R.drawable.icon, stringResource(R.string.txt_blue_arrow))
        )
        var selectedIconType by rememberSaveable { mutableStateOf(IconPrefs.get(mainActivity)) }
        var selectedCustomModelId by rememberSaveable { mutableStateOf(IconPrefs.getCustomModelId(mainActivity)) }
        val downloadedModels = mapSettingsViewModel.downloadedVehicleModels
        val hasDownloadedVehicles = downloadedModels.isNotEmpty()
        val downloadState = mapSettingsViewModel.vehicleDownloadState.value
        LaunchedEffect(Unit) {
            mapSettingsViewModel.refreshDownloadedVehicleModels()
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.txt_select_vehicle_type),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                items(defaultVehicles) { (type, iconRes, label) ->
                    val isSelected = selectedIconType == type && type != IconPrefs.TYPE_CUSTOM
                    VehicleOptionCard(
                        label = label,
                        iconRes = iconRes,
                        isSelected = isSelected
                    ) {
                        selectedIconType = type
                        selectedCustomModelId = null
                        IconPrefs.set(mainActivity, type)
                        reapplySavedBlueDotIcon(mainActivity, mapViewModel)
                    }
                }
                if (hasDownloadedVehicles) {
                    items(downloadedModels, key = { it.id }) { model ->
                        val isSelected = selectedIconType == IconPrefs.TYPE_CUSTOM && selectedCustomModelId == model.id
                        VehicleOptionCard(
                            label = model.displayName,
                            iconRes = vehicleIconResForModel(mainActivity, model.id),
                            isSelected = isSelected
                        ) {
                            selectedIconType = IconPrefs.TYPE_CUSTOM
                            selectedCustomModelId = model.id
                            IconPrefs.setCustomModel(mainActivity, model.id, model.filePath, model.scale)
                            reapplySavedBlueDotIcon(mainActivity, mapViewModel)
                        }
                    }
                } else {
                    item {
                        DownloadVehicleCard(
                            downloadState = downloadState,
                            onDownload = {
                                mapSettingsViewModel.downloadVehicleAssets()
                            }
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun SoundSettingsCard() {
        val prefModeRaw = remember {
            sharedPreferencesManager.getString(
                "sound_mode",
                mapSettingsViewModel.soundMode.value.ifEmpty { SoundMode.DEFAULT }
            ) ?: SoundMode.DEFAULT
        }

        val prefMode = remember {
            SoundMode.normalize(prefModeRaw)
        }

        var selectedMode by rememberSaveable {
            mutableStateOf(
                when (prefMode) {
                    SoundMode.LOCAL_AI -> SoundMode.LOCAL_AI
                    SoundMode.APP_VOICE_LEGACY -> "YOLBIL_LEGACY"
                    SoundMode.SYSTEM_TTS -> "TTS"
                    else -> "YOLBIL"
                }
            )
        }

        var isExpanded by remember { mutableStateOf(false) }
        val guidanceContext = LocalContext.current

        LaunchedEffect(prefModeRaw) {
            mapSettingsViewModel.updateSoundMode(prefMode)
            if (prefModeRaw != prefMode) {
                sharedPreferencesManager.saveString("sound_mode", prefMode)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            // Toggle header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { isExpanded = !isExpanded }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(id = R.string.txt_sound_settings),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            // Collapsible content
            if (isExpanded) {
                Spacer(modifier = Modifier.height(8.dp))

                // Seslendirme Modu
                Text(
                    text = stringResource(id = R.string.txt_voice_guidance_mode),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                val voiceModeOptions = listOf(
                    VoiceGuidanceMode.ALL to stringResource(R.string.txt_voice_mode_all),
                    VoiceGuidanceMode.MUST_ONLY to stringResource(R.string.txt_voice_mode_must_only),
                    VoiceGuidanceMode.OFF to stringResource(R.string.txt_voice_mode_off)
                )
                val selectedVoiceMode = mapSettingsViewModel.voiceGuidanceMode.value
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    voiceModeOptions.forEach { (mode, label) ->
                        val isSelected = selectedVoiceMode == mode
                        val bgColor = if (isSelected) Color(0xFFCCF4F9) else Color.Transparent
                        val borderColor = if (isSelected) colorResource(id = R.color.primaryBlue) else Color.LightGray.copy(alpha = 0.5f)
                        val textColor = if (isSelected) colorResource(id = R.color.primaryBlue) else MaterialTheme.colorScheme.onSurface
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(bgColor)
                                .border(width = 1.5.dp, color = borderColor, shape = RoundedCornerShape(12.dp))
                                .clickable { applyVoiceGuidanceSetting(mapSettingsViewModel, mapViewModel, mode) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Yönlendirme Türü
                Text(
                    text = stringResource(id = R.string.txt_guidance_sound_type),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                val guidanceTypeOptions = listOf(
                    GuidanceSoundType.VOICE to stringResource(R.string.txt_guidance_sound_voice),
                    GuidanceSoundType.BEEP to stringResource(R.string.txt_guidance_sound_beep)
                )
                val selectedGuidanceType = mapSettingsViewModel.guidanceSoundType.value
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    guidanceTypeOptions.forEach { (type, label) ->
                        val isSelected = selectedGuidanceType == type
                        val bgColor = if (isSelected) Color(0xFFCCF4F9) else Color.Transparent
                        val borderColor = if (isSelected) colorResource(id = R.color.primaryBlue) else Color.LightGray.copy(alpha = 0.5f)
                        val textColor = if (isSelected) colorResource(id = R.color.primaryBlue) else MaterialTheme.colorScheme.onSurface
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(bgColor)
                                .border(width = 1.5.dp, color = borderColor, shape = RoundedCornerShape(12.dp))
                                .clickable {
                                    applyGuidanceSoundTypeSetting(mapSettingsViewModel, mapViewModel, type)
                                    // Bip seçildiğinde kullanıcı yeni yönlendirme sesini hemen duyar.
                                    if (type == GuidanceSoundType.BEEP) GuidanceBeep.playPreview(guidanceContext)
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Ses Kaynağı
                Text(
                    text = stringResource(id = R.string.txt_sound_source),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val options = listOf(
                        SoundMode.LOCAL_AI to "EMA",
                        "YOLBIL" to stringResource(R.string.txt_sound_mode_yolbil_voice),
                        "YOLBIL_LEGACY" to stringResource(R.string.txt_sound_mode_yolbil_voice_2),
                        "TTS" to stringResource(R.string.txt_sound_mode_tts_voice)
                    )

                    options.forEach { (mode, label) ->
                        val isSelected = selectedMode == mode
                        val backgroundColor = if (isSelected) Color(0xFFCCF4F9) else Color.Transparent
                        val borderColor = if (isSelected) {
                            colorResource(id = R.color.primaryBlue)
                        } else {
                            Color.LightGray.copy(alpha = 0.5f)
                        }
                        val textColor = if (isSelected) {
                            colorResource(id = R.color.primaryBlue)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(backgroundColor)
                                .border(
                                    width = 1.5.dp,
                                    color = borderColor,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    selectedMode = mode
                                    val prefValue = when (mode) {
                                        SoundMode.LOCAL_AI -> SoundMode.LOCAL_AI
                                        "YOLBIL_LEGACY" -> SoundMode.APP_VOICE_LEGACY
                                        "TTS" -> SoundMode.SYSTEM_TTS
                                        else -> SoundMode.APP_VOICE
                                    }
                                    sharedPreferencesManager.saveString("sound_mode", prefValue)
                                    mapSettingsViewModel.updateSoundMode(prefValue)
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = textColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (selectedMode == "TTS") {
                    Spacer(modifier = Modifier.height(8.dp))
                    TtsVoiceSelector()
                }
            }
        }
    }

    @Composable
    fun TtsVoiceSelector() {
        val context = LocalContext.current

        val ttsVoices = remember { androidx.compose.runtime.mutableStateListOf<Voice>() }
        var isLoading by remember { mutableStateOf(true) }
        var initError by remember { mutableStateOf(false) }

        val savedVoiceName = remember {
            sharedPreferencesManager.getString("tts_voice_name", "") ?: ""
        }
        var selectedVoiceName by rememberSaveable { mutableStateOf(savedVoiceName) }

        val savedVolume = remember {
            sharedPreferencesManager.getFloat("tts_volume", 1.0f)
        }
        var ttsVolume by rememberSaveable { mutableStateOf(if (savedVolume == 0f) 1.0f else savedVolume) }

        val savedRate = remember {
            sharedPreferencesManager.getFloat("tts_rate", 1.0f)
        }
        var ttsRate by rememberSaveable { mutableStateOf(if (savedRate == 0f) 1.0f else savedRate) }

        val ttsRef = remember { mutableStateOf<TextToSpeech?>(null) }

        DisposableEffect(Unit) {
            val tts = TextToSpeech(context) { status ->
                val engine = ttsRef.value ?: return@TextToSpeech

                if (status == TextToSpeech.SUCCESS) {
                    val appLang = mapSettingsViewModel.systemLanguage.value
                    val targetLang = when {
                        appLang.startsWith("tr", ignoreCase = true) -> "tr"
                        appLang.startsWith("en", ignoreCase = true) -> "en"
                        else -> engine.defaultVoice?.locale?.language ?: Locale.getDefault().language
                    }

                    val allVoices: Set<Voice> = engine.voices ?: emptySet()

                    val filteredVoices: List<Voice> = allVoices
                        .filter { voice ->
                            val lang = voice.locale?.language
                            lang == targetLang && !voice.isNetworkConnectionRequired
                        }
                        .sortedBy { it.name }

                    val engineVoices: List<Voice> = (if (filteredVoices.isNotEmpty()) {
                        filteredVoices
                    } else {
                        allVoices.toList().sortedBy { it.name }
                    }).take(8)

                    ttsVoices.clear()
                    ttsVoices.addAll(engineVoices)
                    isLoading = false

                    if (selectedVoiceName.isNotEmpty()) {
                        val previouslySelected = engineVoices.firstOrNull { it.name == selectedVoiceName }
                        if (previouslySelected != null) {
                            ttsRef.value?.voice = previouslySelected
                        }
                    }

                    if (selectedVoiceName.isEmpty() && ttsVoices.isNotEmpty()) {
                        val firstVoice = ttsVoices.first()
                        selectedVoiceName = firstVoice.name
                        sharedPreferencesManager.saveString("tts_voice_name", firstVoice.name)
                        ttsRef.value?.voice = firstVoice
                    }
                } else {
                    initError = true
                    isLoading = false
                }
            }

            ttsRef.value = tts

            onDispose {
                ttsRef.value?.shutdown()
                ttsRef.value = null
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            Text(
                text = stringResource(R.string.txt_tts_voice),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            when {
                isLoading -> {
                    Text(
                        text = stringResource(R.string.txt_tts_voices_loading),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
                initError || ttsVoices.isEmpty() -> {
                    Text(
                        text = stringResource(R.string.txt_tts_voice_not_found),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
                else -> {
                    val currentVoice: Voice = ttsVoices.firstOrNull { it.name == selectedVoiceName }
                        ?: ttsVoices.first()

                    fun simpleLabelForVoice(voice: Voice): String {
                        val index = ttsVoices.indexOf(voice).coerceAtLeast(0)
                        return context.getString(R.string.txt_tts_voice_number, index + 1)
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ttsVoices.forEach { voice ->
                            val isSelected = voice.name == currentVoice.name

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isSelected) Color(0xFFCCF4F9) else Color.Transparent
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected)
                                            colorResource(id = R.color.primaryBlue)
                                        else
                                            Color.LightGray.copy(alpha = 0.6f),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        selectedVoiceName = voice.name
                                        sharedPreferencesManager.saveString("tts_voice_name", voice.name)

                                        // Bip ile yönlendirme seçiliyken ses denemesi çift bip olarak çalar.
                                        if (GuidanceBeep.isSelected()) {
                                            GuidanceBeep.playPreview(context)
                                        } else ttsRef.value?.let { engine ->
                                            engine.voice = voice

                                            // Konuşma hızını uygula
                                            engine.setSpeechRate(ttsRate.coerceIn(0.5f, 2.0f))

                                            val params = android.os.Bundle().apply {
                                                putFloat(
                                                    TextToSpeech.Engine.KEY_PARAM_VOLUME,
                                                    ttsVolume.coerceIn(0.0f, 1.0f)
                                                )
                                            }

                                            engine.speak(
                                                context.getString(R.string.txt_navigation_voice_sample),
                                                TextToSpeech.QUEUE_FLUSH,
                                                params,
                                                "YOLBIL_TTS_PREVIEW"
                                            )
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isSelected)
                                                colorResource(id = R.color.primaryBlue)
                                            else
                                                Color.LightGray.copy(alpha = 0.6f)
                                        )
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                Text(
                                    text = simpleLabelForVoice(voice),
                                    fontSize = 12.sp,
                                    color = if (isSelected)
                                        colorResource(id = R.color.primaryBlue)
                                    else
                                        MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = stringResource(R.string.txt_command_volume),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
                        )

                        Slider(
                            value = ttsVolume,
                            onValueChange = { newValue ->
                                ttsVolume = newValue
                                sharedPreferencesManager.saveFloat("tts_volume", newValue)
                            },
                            valueRange = 0.2f..1.0f,
                            steps = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = mapSettingsViewModel.appColors.Primary100,
                                activeTrackColor = mapSettingsViewModel.appColors.Primary500,
                                inactiveTrackColor = Color.LightGray.copy(alpha = 0.7f)
                            )
                        )

                        Text(
                            text = "${(ttsVolume * 100).toInt()}%",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(end = 8.dp, top = 2.dp)
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = stringResource(R.string.txt_speech_rate),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
                        )

                        Slider(
                            value = ttsRate,
                            onValueChange = { newValue ->
                                ttsRate = newValue
                                sharedPreferencesManager.saveFloat("tts_rate", newValue)
                            },
                            valueRange = 0.5f..1.5f,
                            steps = 4,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = mapSettingsViewModel.appColors.Primary100,
                                activeTrackColor = mapSettingsViewModel.appColors.Primary500,
                                inactiveTrackColor = Color.LightGray.copy(alpha = 0.7f)
                            )
                        )

                        Text(
                            text = String.format("%.1fx", ttsRate),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(end = 8.dp, top = 2.dp)
                        )
                    }
                }
            }
        }
    }

    @DrawableRes
    private fun vehicleIconResForModel(context: Context, modelId: String): Int {
        val resourceName = when (modelId.lowercase(Locale.getDefault())) {
            "bus" -> "bus_model"
            "black_car" -> "black_car"
            "motorcycle" -> "motorcycle"
            "truck_green" ->"truck_green"
            "sedan" -> "sedan"
            else -> null
        } ?: return R.drawable.caricon
        val resId = context.resources.getIdentifier(resourceName, "drawable", context.packageName)
        return if (resId != 0) resId else R.drawable.caricon
    }

    @Composable
    private fun DownloadVehicleCard(
        downloadState: VehicleDownloadState,
        onDownload: () -> Unit
    ) {
        val isLoading = downloadState is VehicleDownloadState.InProgress
        val isError = downloadState is VehicleDownloadState.Error
        val isCompleted = downloadState is VehicleDownloadState.Success
        val borderColor = when {
            isCompleted -> colorResource(R.color.primaryBlue)
            isError -> MaterialTheme.colorScheme.error
            else -> Color.Transparent
        }
        val textColor = when {
            isCompleted -> colorResource(R.color.primaryBlue)
            isError -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurface
        }
        val buttonLabel = when {
            isLoading -> stringResource(R.string.txt_downloading_vehicle)
            isError -> stringResource(R.string.txt_retry_download_vehicle)
            else -> stringResource(R.string.txt_download_vehicle)
        }
        val errorMessage = (downloadState as? VehicleDownloadState.Error)?.message

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(132.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(
                    width = 2.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(12.dp)
                )
                .clickable(enabled = !isLoading) {
                    onDownload()
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2.5f)
                    .clip(RoundedCornerShape(10.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_traffic_off_min),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                when {
                    isLoading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            strokeWidth = 2.dp
                        )
                    }
                    isCompleted -> {
                        Icon(
                            painter = painterResource(id = R.drawable.check),
                            contentDescription = stringResource(R.string.txt_download_vehicle),
                            tint = colorResource(R.color.primaryBlue),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(32.dp)
                        )
                    }
                    else -> {
                        Icon(
                            painter = painterResource(id = R.drawable.cars),
                            contentDescription = stringResource(R.string.txt_download_vehicle),
                            tint = Color.Unspecified,
                             modifier = Modifier
                                .align(Alignment.Center)
                                .size(92.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = buttonLabel,
                fontSize = 13.sp,
                fontWeight = if (isCompleted) FontWeight.Bold else FontWeight.Normal,
                color = textColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 8.dp)
            )

        }
    }

    @Composable
    private fun VehicleOptionCard(
        label: String,
        @DrawableRes iconRes: Int,
        isSelected: Boolean,
        onClick: () -> Unit
    ) {
        val borderColor = if (isSelected) colorResource(R.color.primaryBlue) else Color.Transparent
        val textColor = if (isSelected) colorResource(R.color.primaryBlue) else MaterialTheme.colorScheme.onSurface

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(132.dp)
                .clip(RoundedCornerShape(12.dp))
                .border(
                    width = 2.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(12.dp)
                )
                .clickable {
                    onClick()
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2.5f)
                    .clip(RoundedCornerShape(10.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_traffic_off_min),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                Image(
                    painter = painterResource(id = iconRes),
                    contentDescription = label,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(60.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = textColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
    }

}
