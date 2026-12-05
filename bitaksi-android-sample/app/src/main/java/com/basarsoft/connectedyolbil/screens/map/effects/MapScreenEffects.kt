package com.basarsoft.connectedyolbil.screens.map.effects

// Harita ekranına ait LaunchedEffect tabanlı yan etkileri tek yerde toplar.

import android.util.Log
import android.widget.Toast
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.appContainer
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.contracts.MapAction
import com.basarsoft.connectedyolbil.screens.map.state.MapIncidentReportState
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.core.update.AppUpdateHandler
import com.basarsoft.connectedyolbil.core.update.AppUpdateResult
import com.basarsoft.connectedyolbil.core.update.UpdateType
import kotlinx.coroutines.delay
import com.basarsoft.connectedyolbil.screens.map.logic.consumePoiListRestoreExpand
import com.basarsoft.connectedyolbil.screens.map.logic.stopFavoriteLocationPicking

// Map ekranındaki yan etkileri composable gövdesinden ayırır.
// Update kontrolü, focus temizleme, foreground durumu ve toast akışları burada toplanır.
@Composable
fun MapScreenStartupEffects(
    activity: MainActivity,
    mapViewModel: MapViewModel,
    updateResult: MutableState<AppUpdateResult>
) {
    LaunchedEffect(Unit) {
        // Uygulama açılışında mağaza güncelleme bilgisini çekip state'e yazar.
        try {
            val handler = AppUpdateHandler(activity)
            updateResult.value = handler.checkForUpdate()
            if (updateResult.value.updateType != UpdateType.NONE) {
                Log.d(
                    "AppUpdateHandler",
                    "Device: ${updateResult.value.deviceVersion.raw}, Server: ${updateResult.value.serverVersion.raw}, Type: ${updateResult.value.updateType}, Url: ${updateResult.value.redirectUrl}"
                )
            }
        } catch (e: Exception) {
            Log.e("AppUpdateHandler", "Error checking for updates", e)
            // Kontrol başarısız olsa da release note akışının beklememesi için işaretlenir.
            updateResult.value = updateResult.value.copy(checked = true)
        }
    }

    LaunchedEffect(Unit) {
        mapViewModel.onAction(MapAction.EnsureDefaultSheet)
    }
}

@Composable
fun MapScreenFocusEffects(
    mapViewModel: MapViewModel,
    focusManager: FocusManager,
    keyboardController: SoftwareKeyboardController?
) {
    LaunchedEffect(mapViewModel.uiState.value.isLoading) {
        if (mapViewModel.uiState.value.isLoading) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(mapViewModel.uiState.value.isLoadingPoi) {
        if (mapViewModel.uiState.value.isLoadingPoi) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
}

@Composable
fun MapScreenForegroundEffect(
    activity: MainActivity,
    mapViewModel: MapViewModel
) {
    LaunchedEffect(mapViewModel.isCarMode.value) {
        val shouldMarkForeground = !mapViewModel.isCarMode.value
        val changed = activity.applicationContext.appContainer.appRuntimeState
            .setPhoneForeground(shouldMarkForeground)
        if (changed) {
            runCatching {
                com.basarsoft.connectedyolbil.auto.controls.AAMapControls.phoneForegroundChanged(
                    shouldMarkForeground
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapSheetEffects(
    activity: MainActivity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    bottomSheetState: SheetState,
    keyboardController: SoftwareKeyboardController?,
    landscape: Boolean,
    isTablet: Boolean
) {
    LaunchedEffect(mapViewModel.currentSheet.value, landscape, isTablet) {
        when (mapViewModel.currentSheet.value) {
            Enums.SheetType.NONE -> {
                bottomSheetState.hide()
                if (
                    !mapViewModel.isRoutingStarted.value &&
                    !mapViewModel.isOnlyMapVisible.value &&
                    !mapViewModel.suppressAutoSearchSheet.value &&
                    !mapViewModel.isMultiSelectionMode.value
                ) {
                    delay(15)
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                }
            }

            Enums.SheetType.SHEET_SELECT_SEARCHBAR -> {
                // POI listesi geri açılıyorsa sheet tam yükseklikte açılır.
                val restoringPoiList = consumePoiListRestoreExpand()
                if ((landscape && isTablet) || restoringPoiList) bottomSheetState.expand() else bottomSheetState.partialExpand()
            }

            Enums.SheetType.SHEET_ROUTE_POI_RESULTS -> bottomSheetState.partialExpand()

            else -> bottomSheetState.expand()
        }
    }

    LaunchedEffect(bottomSheetState) {
        // Sheet durumu değiştikçe routing ve görünürlük state'leri senkronize edilir.
        snapshotFlow { bottomSheetState.currentValue }.collect { currentValue ->
            val currentSheet = mapViewModel.currentSheet.value
            if (currentSheet == Enums.SheetType.SHEET_SELECT_SEARCHBAR) {
                if (currentValue == SheetValue.PartiallyExpanded &&
                    !mapViewModel.isLoading.value &&
                    !mapViewModel.isLoadingPoi.value
                ) {
                    keyboardController?.hide()
                }
            } else if (currentSheet == Enums.SheetType.SHEET_ROUTE_POI_RESULTS) {
            } else if (currentValue == SheetValue.PartiallyExpanded || currentValue == SheetValue.Hidden) {
                if (!mapViewModel.isRoutingStarted.value) {
                    mapViewModel.updateRoutingState(false)
                    mapViewModel.updateButtonOffsetY(0.dp)
                    // Kip kapanirken harita dinleyicisinden de cikarilmali.
                    stopFavoriteLocationPicking(mapViewModel)
                    mapViewModel.updateSelectingFavoriteLocation(false)
                }
                if (!mapSettingsViewModel.checkSheetSetting.value && mapViewModel.isRoutingStarted.value) {
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                }
                mapSettingsViewModel.isNavigationInfoVisible.value = true
            }
        }
    }

    val density = LocalDensity.current
    val screenHeightPx = with(density) {
        androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp.toPx()
    }
    LaunchedEffect(bottomSheetState, screenHeightPx, density) {
        snapshotFlow { bottomSheetState.requireOffset() }.collect { offsetPx ->
            val sheetHeightPx = (screenHeightPx - offsetPx).coerceAtLeast(0f)
            mapViewModel.sheetHeight.value = with(density) { sheetHeightPx.toDp() }
        }
    }
}

@Composable
fun MapIncidentEffects(
    activity: MainActivity,
    mapViewModel: MapViewModel
) {
    LaunchedEffect(mapViewModel.incidentReportSubmissionCounter.value) {
        if (mapViewModel.incidentReportSubmissionCounter.value > 0) {
            val lastType = mapViewModel.incidentReportLastSubmittedType.value ?: return@LaunchedEffect
            val typeName = activity.getString(lastType.titleRes)
            val message = activity.getString(R.string.msg_incident_report_stub, typeName)
            Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(mapViewModel.incidentReportErrorCounter.value) {
        if (mapViewModel.incidentReportErrorCounter.value > 0) {
            val messageRes = when (mapViewModel.incidentReportLastError.value) {
                MapIncidentReportState.IncidentReportError.MISSING_LOCATION -> R.string.msg_incident_report_missing_location
                MapIncidentReportState.IncidentReportError.ROAD_NOT_MATCHED -> R.string.msg_incident_report_no_road
                MapIncidentReportState.IncidentReportError.RATE_LIMITED -> R.string.msg_incident_report_rate_limited
                MapIncidentReportState.IncidentReportError.SERVICE_ERROR -> R.string.msg_incident_report_failed
                null -> null
            }
            messageRes?.let {
                Toast.makeText(activity, activity.getString(it), Toast.LENGTH_LONG).show()
            }
        }
    }
}
