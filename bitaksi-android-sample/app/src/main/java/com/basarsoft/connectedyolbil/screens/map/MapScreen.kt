package com.basarsoft.connectedyolbil.screens.map

// Harita ekranının üst seviye giriş composable'ını tanımlar.

import android.Manifest
import android.util.Log
import androidx.annotation.RequiresPermission
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.components.LocationAndInternetScreen
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.navigation.BetterRoutePrompt
import com.basarsoft.connectedyolbil.screens.map.ui.MapScreenModalLayers
import com.basarsoft.connectedyolbil.screens.map.ui.MapScreenScaffoldHost
import com.basarsoft.connectedyolbil.screens.map.effects.MapScreenStartupEffects
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.core.update.AppUpdateResult
import com.basarsoft.connectedyolbil.core.update.UpdateType
import com.basarsoft.connectedyolbil.core.update.VersionInfo
import com.basarsoft.connectedyolbil.viewmodel.LocationAndInternetViewModel
import com.basarsoft.inavi.libs.sensormanager.SensorManager
import com.basarsoft.yolbil.location.LocationSourceSnapProxy
import com.basarsoft.connectedyolbil.R

var snapLocationSourceProxy: LocationSourceSnapProxy? = null

@RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
@Composable
fun MainScreen(
    mapViewModel: MapViewModel,
    activity: MainActivity,
    locationViewModel: LocationAndInternetViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {

    val isLocationReady = locationViewModel.isLocationEnabled.collectAsState()
    if (isLocationReady.value) {
        MapScreen(mapViewModel, activity, locationViewModel, mapSettingsViewModel)
    } else {
        LocationAndInternetScreen(locationViewModel, mapViewModel, activity)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
@Composable
fun MapScreen(
    mapViewModel: MapViewModel,
    activity: MainActivity,
    locationViewModel: LocationAndInternetViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    val mapUiState by mapViewModel.uiState.collectAsState()
    val isStopRouteSheetVisible = remember { mutableStateOf(false) }
    val stopRouteSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val updateResult = remember {
        mutableStateOf(
            AppUpdateResult(
                deviceVersion = VersionInfo(0, 0, 0, "0.0.0"),
                serverVersion = VersionInfo(0, 0, 0, "0.0.0"),
                updateType = UpdateType.NONE
            )
        )
    }

    androidx.compose.runtime.DisposableEffect(mapViewModel) {
        onDispose { mapViewModel.mapPoiDetails.dismiss() }
    }
    androidx.compose.runtime.LaunchedEffect(mapUiState.isInPipMode, mapUiState.isRoutingStarted) {
        if (mapUiState.isInPipMode || mapUiState.isRoutingStarted) mapViewModel.mapPoiDetails.dismiss()
    }
    MapScreenStartupEffects(activity, mapViewModel, updateResult)
    LifecycleAwareBackHandler(
        enabled = true,
        onBack = {
            if (mapViewModel.mapPoiDetails.state != null) {
                mapViewModel.mapPoiDetails.dismiss()
            } else if (mapUiState.activeMeasureMode != Enums.MeasureMode.NONE) {
                mapViewModel.deactivateMeasure()
            } else if (
                mapUiState.currentSheet == Enums.SheetType.SHEET_MANIFEST_LIST &&
                !mapViewModel.isCarMode.value
            ) {
                mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
            } else if (mapUiState.isRoutingStarted) {
                isStopRouteSheetVisible.value = true
            } else if (mapViewModel.isMultiSelectionMode.value) {
                mapViewModel.isMultiSelectionMode.value = false
                mapViewModel.clearMultiSelectionPoints()
                com.basarsoft.connectedyolbil.application.mapRuntimeController.vectorDataSourceMarker?.clear()
                com.basarsoft.connectedyolbil.application.mapRuntimeController.balloonPopupDataSource?.clear()
                if (mapViewModel.isRouteCreateMode.value) {
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                }
            } else {
                activity.finish()
            }
        }
    )
    Log.e("sensormanager", SensorManager.getModuleInfo())

    MapScreenScaffoldHost(
        mapViewModel = mapViewModel,
        activity = activity,
        locationViewModel = locationViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        mapUiState = mapUiState,
        onRequestStopRoute = { isStopRouteSheetVisible.value = true }
    )
    MapScreenModalLayers(
        activity = activity,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        updateResult = updateResult,
        isStopRouteSheetVisible = isStopRouteSheetVisible,
        stopRouteSheetState = stopRouteSheetState
    )
    // Rotada yaklaşılan trafik olayı popup'ının kabı; PiP'te gizlenir, popup'ı SDK açıp kapatır.
    com.basarsoft.connectedyolbil.traffic.TrafficEventsUi(visible = !mapUiState.isInPipMode)
    if (!mapUiState.isInPipMode) {
        com.basarsoft.connectedyolbil.screens.map.components.MapPoiDetailDialog(
            controller = mapViewModel.mapPoiDetails,
            onRoute = { longitude, latitude, name ->
                val start = com.basarsoft.connectedyolbil.application.AppSession.getLastKnowLocation()
                if (start == null) {
                    android.widget.Toast.makeText(activity, activity.getString(R.string.txt_location_not_ready), android.widget.Toast.LENGTH_SHORT).show()
                } else if (com.basarsoft.connectedyolbil.screens.map.logic.canSelectDestinationFromMap(mapViewModel)) {
                    mapViewModel.mapPoiDetails.dismiss()
                    com.basarsoft.connectedyolbil.screens.map.logic.startRoutingToSelectedPoint(
                        endPos = com.basarsoft.yolbil.core.MapPos(longitude, latitude),
                        mapViewModel = mapViewModel,
                        mapSettingsViewModel = mapSettingsViewModel,
                        destinationName = name
                    )
                }
            }
        )
    }
    BetterRoutePrompt(
        mapViewModel = mapViewModel,
        visible = !mapUiState.isInPipMode
    )
}
