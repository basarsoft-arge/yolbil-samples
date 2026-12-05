package com.basarsoft.connectedyolbil.screens.map.ui

// Harita ekranı üzerinde gösterilen dialog ve modal layer'ları bir araya getirir.

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.components.IncidentSelectionSheet
import com.basarsoft.connectedyolbil.screens.map.components.RouteStopConfirmationSheet
import com.basarsoft.connectedyolbil.screens.map.effects.MapIncidentEffects
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.ui.dialogs.DynamicMessageDialog
import com.basarsoft.connectedyolbil.ui.dialogs.WhatsNewModalHost
import com.basarsoft.connectedyolbil.core.update.AppUpdateResult
import com.basarsoft.connectedyolbil.core.update.UpdateType

// Harita ekranı üstüne binen dialog ve modal sheet'leri tek yerden render eder.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreenModalLayers(
    activity: MainActivity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    updateResult: MutableState<AppUpdateResult>,
    isStopRouteSheetVisible: MutableState<Boolean>,
    stopRouteSheetState: SheetState
) {
    // Önce güncelleme dialogu, o kapandıktan sonra release note gösterilir.
    // Force update kapatılamadığı için release note güncelleme yapılana kadar hiç açılmaz.
    val isUpdateDialogDismissed = remember { mutableStateOf(false) }
    val isUpdateDialogVisible =
        updateResult.value.updateType != UpdateType.NONE && !isUpdateDialogDismissed.value

    UpdateDialog(
        activity = activity,
        updateResult = updateResult,
        onDismissed = { isUpdateDialogDismissed.value = true }
    )
    WhatsNewModalHost(
        mapSettingsViewModel = mapSettingsViewModel,
        // Sürüm kontrolü bitmeden açılırsa force update dialogu üstüne biniyor.
        canShow = updateResult.value.checked && !isUpdateDialogVisible
    )
    MapIncidentEffects(activity, mapViewModel)

    if (mapViewModel.incidentReportSheetVisible.value) {
        IncidentSelectionSheet(
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel,
            onDismiss = { mapViewModel.closeIncidentReportSheet(resetSelection = true) }
        )
    }

    RouteStopConfirmationSheet(
        isVisible = isStopRouteSheetVisible.value,
        onDismiss = { isStopRouteSheetVisible.value = false },
        sheetState = stopRouteSheetState,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel
    )
}

@Composable
private fun UpdateDialog(
    activity: MainActivity,
    updateResult: MutableState<AppUpdateResult>,
    onDismissed: () -> Unit
) {
    // Force/optional update ayrımını burada merkezi olarak yönetir.
    if (updateResult.value.updateType == UpdateType.NONE) return

    DynamicMessageDialog(
        title = if (updateResult.value.forceUpdate == true) {
            stringResource(id = R.string.txt_mandatory_update)
        } else {
            stringResource(id = R.string.txt_optional_update)
        },
        message = if (updateResult.value.forceUpdate == true) {
            stringResource(
                id = R.string.txt_mandatory_update_message,
                updateResult.value.serverVersion.raw
            )
        } else {
            stringResource(
                id = R.string.txt_optional_update_message,
                updateResult.value.serverVersion.raw
            )
        },
        positiveButtonText = stringResource(id = R.string.txt_update),
        negativeButtonText = stringResource(id = R.string.txt_remind_later),
        iconId = R.drawable.ic_app_icon,
        showDismissButton = updateResult.value.forceUpdate == false,
        onDismiss = onDismissed,
        onConfirm = {
            try {
                val url = updateResult.value.redirectUrl
                if (!url.isNullOrEmpty()) {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    activity.startActivity(intent)
                } else {
                    Log.e("AppUpdateHandler", "No redirect URL")
                }
            } catch (e: Exception) {
                Log.e("AppUpdateHandler", "Error opening store URL", e)
            }
        }
    )
}
