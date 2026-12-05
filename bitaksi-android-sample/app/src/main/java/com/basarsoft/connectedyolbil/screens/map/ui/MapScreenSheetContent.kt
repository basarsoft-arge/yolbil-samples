package com.basarsoft.connectedyolbil.screens.map.ui

// Aktif sheet tipine göre hangi bottom sheet içeriğinin gösterileceğini seçer.

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.toMapPos
import com.basarsoft.connectedyolbil.screens.map.logic.clearLocationSelection
import com.basarsoft.connectedyolbil.screens.map.logic.closeLocationSheet
import com.basarsoft.connectedyolbil.screens.map.logic.drawOfflineArea
import com.basarsoft.connectedyolbil.screens.map.logic.fetchPoiResults
import com.basarsoft.connectedyolbil.screens.map.logic.onAddressSelected
import com.basarsoft.connectedyolbil.screens.map.logic.saveFavorite
import com.basarsoft.connectedyolbil.screens.map.logic.savedPlaceAddress
import com.basarsoft.connectedyolbil.screens.map.logic.setAddressData
import com.basarsoft.connectedyolbil.screens.map.logic.startRoutingProcess
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearData
import com.basarsoft.connectedyolbil.screens.map.logic.updateListVisibility
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetFromToAddressHandler
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetManifestLayout
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetNavigationPreview
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetRoutePoiResultsHandler
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetRouteStopConfirmHandler
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetLocationActionsHandler
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetSearchBarHandler
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetSelectFavoriteHandler
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetSettingsHandler
import com.basarsoft.connectedyolbil.screens.map.sheets.RouteSettingsDialog
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import kotlinx.coroutines.launch
import com.basarsoft.connectedyolbil.support.device.isLandscape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapBottomSheetContent(
    activity: MainActivity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    sheetSwipeEnabled: MutableState<Boolean>,
    onHideKeyboard: () -> Unit,
    onSearchBarFocused: () -> Unit,
    onRequestStopRoute: () -> Unit
) {
    StatusBarAwareSheet(
        activity = activity,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel
    ) {
        when (mapViewModel.currentSheet.value) {
            Enums.SheetType.NONE -> Unit

            Enums.SheetType.SHEET_SELECT_ADDRESS -> {
                SheetWrapper(
                    modifier = Modifier,
                    title = stringResource(R.string.txt_search_detail),
                    mapSettingsViewModel = mapSettingsViewModel,
                    headerBottomPadding = 0.dp,
                    onClose = {
                        mapViewModel.resetFromToFlowState()
                        mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                    }
                ) {
                    BottomSheetFromToAddressHandler(
                        fetchPoiResults = { categoryId, iconResId, callback ->
                            activity.lifecycleScope.launch {
                                fetchPoiResults(
                                    categoryId,
                                    iconResId,
                                    callback,
                                    mapViewModel,
                                    mapSettingsViewModel
                                )
                            }
                        },
                        onPoiFetched = { },
                        onClose = { },
                        mapViewModel = mapViewModel,
                        mapSettingsViewModel = mapSettingsViewModel,
                        mainActivity = activity,
                        onSearchBarFocused = onSearchBarFocused,
                        searchTextOrigin = mapViewModel.searchTextOrigin,
                        searchTextDestination = mapViewModel.searchTextDestination,
                        onTextChange = { newText ->
                            mapViewModel.isListVisible.value =
                                updateListVisibility(newText, mapViewModel.isListVisible)
                        },
                        isListVisible = mapViewModel.isListVisible,
                        setAddressData = ::setAddressData,
                        onAddressSelected = { address: DTOAddressInfo, isStartPoint: Boolean ->
                            onAddressSelected(address, isStartPoint, mapViewModel, mapSettingsViewModel)
                        },
                        addressInfoArrayList = mapViewModel.addressInfoArrayList
                    ).BottomSheetContent()
                }
                sheetSwipeEnabled.value = false
            }

            Enums.SheetType.SHEET_SELECT_SEARCHBAR -> {
                val content: @Composable () -> Unit = {
                    BottomSheetSearchBarHandler(
                        fetchPoiResults = { categoryId, iconResId, callback ->
                            activity.lifecycleScope.launch {
                                fetchPoiResults(
                                    categoryId,
                                    iconResId,
                                    callback,
                                    mapViewModel,
                                    mapSettingsViewModel
                                )
                            }
                        },
                        onPoiFetched = { },
                        onClose = { },
                        mapViewModel = mapViewModel,
                        mapSettingsViewModel = mapSettingsViewModel,
                        mainActivity = activity,
                        onSearchBarFocused = onSearchBarFocused
                    ).BottomSheetContent()
                }

                if (mapViewModel.isRoutingStarted.value) {
                    SheetWrapper(
                        modifier = Modifier,
                        title = stringResource(R.string.txt_bookmarks),
                        mapSettingsViewModel = mapSettingsViewModel,
                        onClose = {
                            onHideKeyboard()
                            mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                        },
                        content = content
                    )
                } else {
                    content()
                }
                sheetSwipeEnabled.value = true
            }

            Enums.SheetType.SHEET_SETTINGS -> {
                AppSession.getSharedPreferencesManager()?.let { prefs ->
                    SheetWrapper(
                        title = stringResource(R.string.txt_settings),
                        mapSettingsViewModel = mapSettingsViewModel,
                        onClose = {
                            mapSettingsViewModel.checkSheetSetting.value = false
                            mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                        }
                    ) {
                        BottomSheetSettingsHandler(
                            drawOfflineArea = { drawOfflineArea(mapViewModel, activity) },
                            sharedPreferencesManager = prefs,
                            mainActivity = activity,
                            mapSettingsViewModel = mapSettingsViewModel,
                            mapViewModel
                        ).BottomSheetContent()
                    }
                }
                sheetSwipeEnabled.value = false
            }

            Enums.SheetType.SHEET_NAVIGATION_INFO -> {
                NavigationInfoSheet(
                    activity = activity,
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel = mapSettingsViewModel
                )
                sheetSwipeEnabled.value = false
            }

            Enums.SheetType.SHEET_MANIFEST_LIST -> {
                mapRuntimeController.navigationResult?.let {
                    BottomSheetManifestLayout(
                        navigationResult = it,
                        mapSettingsViewModel = mapSettingsViewModel,
                        mapViewModel = mapViewModel,
                        onRequestClose = {
                            if (mapViewModel.isCarMode.value) {
                                onRequestStopRoute()
                            } else {
                                mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                            }
                        }
                    )
                        .BottomSheetContent()
                    // Android Auto aktifken manifest zorunlu acik kalir; telefonda carpi ile kapanabilir.
                    sheetSwipeEnabled.value = false
                }
            }

            Enums.SheetType.SHEET_SELECT_FAVORITE -> {
                SheetWrapper(
                    title = stringResource(R.string.txt_favorite_location),
                    mapSettingsViewModel = mapSettingsViewModel,
                    onClose = {
                        stopNavigationAndClearData(mapViewModel)
                        mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                        mapViewModel.isSelectingFavoriteLocation.value = false
                    }
                ) {
                    BottomSheetSelectFavoriteHandler(
                        mapViewModel.favoriteLocationText.value,
                        saveFavorite = { saveFavorite(mapViewModel) },
                        mapViewModel
                    ).BottomSheetContent()
                }
                sheetSwipeEnabled.value = false
            }

            Enums.SheetType.SHEET_LOCATION_ACTIONS -> {
                val selection = mapViewModel.selectedLocation.value
                val preferenceKey = selection?.savedPlaceKey
                val closeSheet = { closeLocationSheet(mapViewModel) }
                // Sheet başka bir sheet'e geçerek kapanırsa (rota önizlemesi, arama vb.)
                // seçim ve geçici pin temizlenir.
                DisposableEffect(Unit) {
                    onDispose {
                        if (mapViewModel.currentSheet.value != Enums.SheetType.SHEET_LOCATION_ACTIONS) {
                            clearLocationSelection(mapViewModel)
                        }
                    }
                }
                // Seçim yoksa ya da kayıtlı ev/iş adresi bu arada silindiyse sheet kapanır.
                if (selection == null || (preferenceKey != null && savedPlaceAddress(preferenceKey) == null)) {
                    LaunchedEffect(Unit) { closeSheet() }
                } else {
                    SheetWrapper(
                        title = stringResource(
                            when (preferenceKey) {
                                SharedPreferencesManager.KEY_WORK -> R.string.txt_aa_work
                                SharedPreferencesManager.KEY_HOME -> R.string.txt_aa_home
                                else -> R.string.tile_poi_location
                            }
                        ),
                        mapSettingsViewModel = mapSettingsViewModel,
                        onClose = closeSheet,
                        headerBottomPadding = 4.dp,
                        compactHeader = true
                    ) {
                        BottomSheetLocationActionsHandler(
                            selection = selection,
                            mapViewModel = mapViewModel,
                            mapSettingsViewModel = mapSettingsViewModel,
                            onClose = closeSheet
                        ).BottomSheetContent()
                    }
                }
                sheetSwipeEnabled.value = false
            }

            Enums.SheetType.SHEET_ROUTE_POI_RESULTS -> {
                BottomSheetRoutePoiResultsHandler(
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel = mapSettingsViewModel,
                    mainActivity = activity
                ).BottomSheetContent()
                sheetSwipeEnabled.value = true
            }

            Enums.SheetType.SHEET_ROUTE_STOP_CONFIRM -> {
                val pendingStop = mapViewModel.pendingRouteStop.value
                if (pendingStop == null) {
                    LaunchedEffect(Unit) { mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE) }
                } else {
                    BottomSheetRouteStopConfirmHandler(
                        pendingStop = pendingStop,
                        mapViewModel = mapViewModel,
                        mapSettingsViewModel = mapSettingsViewModel
                    ).BottomSheetContent()
                }
                sheetSwipeEnabled.value = false
            }
        }
    }
}

@Composable
private fun NavigationInfoSheet(
    activity: MainActivity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    val isRouteSettingsVisible = remember { mutableStateOf(false) }

    if (isRouteSettingsVisible.value) {
        RouteSettingsDialog(
            mapSettingsViewModel = mapSettingsViewModel,
            sharedPreferencesManager = AppSession.getSharedPreferencesManager(),
            onDismiss = { isRouteSettingsVisible.value = false },
            onSave = { newSettings ->
                val prefs = AppSession.getSharedPreferencesManager()
                val defaultValues = mapOf(
                    "setAvoidHighway" to false,
                    "setAvoidTollRoad" to false,
                    "setAvoidPrivateRoad" to false,
                    "setUseFerry" to false,
                    "setAlternativeRoute" to true
                )
                val hasSettingChanges = newSettings.any { (key, value) ->
                    val defaultValue = defaultValues[key] ?: false
                    val currentValue = prefs?.getSetting(key, defaultValue) ?: defaultValue
                    currentValue != value
                }

                if (!hasSettingChanges) {
                    isRouteSettingsVisible.value = false
                } else {
                    newSettings.forEach { (key, value) ->
                        prefs?.saveSetting(key, value)
                        mapSettingsViewModel.updateSetting(key, value)
                    }
                    stopNavigationAndClearData(mapViewModel, false)
                    if (mapViewModel.startAdressType != null && mapViewModel.endAdressType != null) {
                        mapViewModel.favoriteAlternativeState.value = 0
                        startRoutingProcess(
                            start = mapViewModel.startAdressType!!.toMapPos(),
                            end = mapViewModel.endAdressType!!.toMapPos(),
                            searchTextOrigin = mapViewModel.searchTextOrigin.value,
                            searchTextDestination = mapViewModel.searchTextDestination.value,
                            mapViewModel = mapViewModel,
                            mapSettingsViewModel = mapSettingsViewModel
                        )
                    }
                    isRouteSettingsVisible.value = false
                }
            }
        )
    }

    SheetWrapper(
        title = when (mapSettingsViewModel.vehicleType.value) {
            1 -> stringResource(R.string.txt_truck)
            2 -> stringResource(R.string.txt_pedestrian)
            else -> stringResource(R.string.txt_car)
        },
        mapSettingsViewModel = mapSettingsViewModel,
        headerBottomPadding = 0.dp,
        compactHeader = true,
        onClose = {
            val saved = AppSession.getSharedPreferencesManager()?.getVehicleSelection() ?: 0
            mapViewModel.updateIsRoutingStartedState(false)
            mapSettingsViewModel.updateTranslation(saved)
            mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
            stopNavigationAndClearData(mapViewModel)
            mapViewModel.searchTextOrigin.value = ""
            mapViewModel.clearNavigationPreviewData()
        },
        action = {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable { isRouteSettingsVisible.value = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_tune),
                    contentDescription = stringResource(R.string.txt_settings_route),
                    tint = mapSettingsViewModel.appColors.Neutral800,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    ) {
        BottomSheetNavigationPreview(
            searchTextOrigin = mapViewModel.searchTextOrigin,
            searchTextDestination = mapViewModel.searchTextDestination,
            onTextChange = { newText ->
                mapViewModel.isListVisible.value =
                    updateListVisibility(newText, mapViewModel.isListVisible)
            },
            isListVisible = mapViewModel.isListVisible,
            setAddressData = ::setAddressData,
            onAddressSelected = { address: DTOAddressInfo, isStartPoint: Boolean ->
                onAddressSelected(address, isStartPoint, mapViewModel, mapSettingsViewModel)
            },
            addressInfoArrayList = mapViewModel.addressInfoArrayList,
            mainActivity = activity,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel,
            onClose = {},
            showRouteLocationsInSheet = isLandscape()
        ).BottomSheetContent()
    }
}
