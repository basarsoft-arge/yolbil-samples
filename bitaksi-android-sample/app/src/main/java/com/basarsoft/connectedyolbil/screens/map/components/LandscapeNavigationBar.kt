package com.basarsoft.connectedyolbil.screens.map.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.ui.theme.controlPalette
import androidx.compose.ui.res.stringResource

/** A fixed-height landscape dock; optional tools cannot push the route summary off screen. */
@Composable
internal fun LandscapeNavigationBar(
    mapViewModel: MapViewModel,
    settings: MapSettingsViewModel,
    modifier: Modifier = Modifier,
    onBarTopChanged: (Float) -> Unit,
    onStop: () -> Unit
) {
    val colors = controlPalette(settings.isDarkMode)
    val voiceEnabled = VoiceGuidanceMode.isEnabled(settings.voiceGuidanceMode.value)
    var toolsOpen by remember { mutableStateOf(false) }
    LaunchedEffect(settings.developerVideoMode, mapViewModel.isSimulationRunning.value) {
        if (settings.developerVideoMode && mapViewModel.isSimulationRunning.value) toolsOpen = false
    }
    val configuration = LocalConfiguration.current
    Row(
        modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            .onGloballyPositioned { onBarTopChanged(it.positionInWindow().y) }
            .fillMaxWidth().background(colors.bar, RoundedCornerShape(18.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(onClick = { mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_MANIFEST_LIST) }) {
            Icon(painterResource(R.drawable.ic_expand), stringResource(R.string.txt_route_steps), tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            if (!mapViewModel.isOfflineModeActive.value) {
                Text(mapViewModel.totalTime.value, color = Color.White, fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${mapViewModel.totalDistance.value}  ·  ${mapViewModel.arrivalTime.value}",
                    color = Color(0xFFB9CBDD), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(stringResource(R.string.txt_manifest_title), color = Color.White, fontSize = 16.sp, maxLines = 1)
            }
        }
        if (configuration.screenWidthDp >= 640 && mapViewModel.isDeviceOrientationFocused.value) {
            Column(Modifier.padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${settings.currentSpeed.value}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.txt_speed_unit), color = Color(0xFFB9CBDD), fontSize = 10.sp)
            }
        }
        PoiSearchClearChip(mapViewModel = mapViewModel, mapSettingsViewModel = settings, compact = true)
        IconButton(onClick = { mapViewModel.runtime.navigationUsage?.focusUserAgain(mapViewModel) }) {
            Icon(painterResource(R.drawable.ic_car), stringResource(R.string.txt_back_to_my_location), tint = Color.White, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = {
            mapViewModel.isRouteOverview.value = !mapViewModel.isRouteOverview.value
            if (mapViewModel.isRouteOverview.value) mapViewModel.runtime.navigationUsage?.showRouteOverview(mapViewModel)
            else mapViewModel.runtime.navigationUsage?.focusUserAgain(mapViewModel)
        }) {
            Icon(painterResource(R.drawable.full), stringResource(R.string.txt_route_overview), tint = Color.White, modifier = Modifier.size(22.dp))
        }
        IconButton(onClick = { toggleVoiceGuidanceSetting(settings, mapViewModel) }) {
            Icon(painterResource(if (voiceEnabled) R.drawable.ic_speaker else R.drawable.ic_speaker_off),
                if (voiceEnabled) stringResource(R.string.txt_voice_guidance_turn_off) else stringResource(R.string.txt_voice_guidance_turn_on),
                tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Box {
            IconButton(onClick = { toolsOpen = !toolsOpen }) {
                Icon(Icons.Default.MoreVert, stringResource(R.string.txt_navigation_tools), tint = Color.White)
            }
            DropdownMenu(expanded = toolsOpen, onDismissRequest = { toolsOpen = false },
                modifier = Modifier.width(270.dp).heightIn(max = (configuration.screenHeightDp - 100).coerceAtLeast(120).dp),
                containerColor = colors.surface) {
                DropdownMenuItem(text = { Text(stringResource(R.string.txt_report_road_alert), color = colors.foreground) }, onClick = {
                    toolsOpen = false; mapViewModel.openIncidentReportSheet()
                })
                DropdownMenuItem(text = { Text(stringResource(R.string.txt_search_on_road), color = colors.foreground) }, onClick = {
                    toolsOpen = false
                    mapViewModel.isRouteSearchVisible.value = true
                })
                if (settings.developerMode && (!settings.developerVideoMode || !mapViewModel.isSimulationRunning.value)) {
                    HorizontalDivider(color = colors.border)
                    if (!settings.developerVideoMode) DropdownMenuItem(text = { Text(stringResource(R.string.txt_ar_view), color = colors.foreground) }, onClick = {
                        toolsOpen = false; mapViewModel.changeArNavigation.value = true
                    })
                    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        DeveloperSimulationButton(mapViewModel, settings, compact = true)
                        DeveloperMaxSnapSlider(mapViewModel, settings)
                        if (mapViewModel.isSimulationRunning.value) {
                            DeveloperSimulationPedals(mapViewModel, settings)
                            DeveloperRadarJumpButton(mapViewModel, settings)
                        }
                    }
                }
            }
        }
        IconButton(onClick = onStop) {
            Icon(Icons.Default.Close, stringResource(R.string.txt_end_route), tint = colors.closeForeground,
                modifier = Modifier.background(colors.closeBackground, RoundedCornerShape(50)).padding(6.dp).size(20.dp))
        }
    }
}
