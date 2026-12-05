package com.basarsoft.connectedyolbil.screens.map.components

// Simülasyon modunda görünen harita kontrol bileşenlerini içerir.

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementController
import com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementUi
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.R
import androidx.compose.ui.res.stringResource

@Composable
fun DeveloperSimulationButton(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val simulationRunning = mapViewModel.isSimulationRunning.value
    if (mapSettingsViewModel.developerVideoMode && simulationRunning) return
    val backgroundColor = if (simulationRunning) {
        mapSettingsViewModel.appColors.Red500
    } else {
        mapSettingsViewModel.appColors.Primary500
    }
    val fontSize = if (compact) 9.sp else 12.sp
    val buttonWidth = if (compact) 82.dp else 95.dp
    val buttonPadding = if (compact) 7.dp else 10.dp

    ElevatedButton(
        onClick = {
            mapViewModel.runtime.navigationUsage?.let { usage ->
                if (simulationRunning) usage.stopSimulation(mapViewModel)
                else usage.simulateRoute(mapViewModel)
            }
        },
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(buttonPadding),
        colors = ButtonDefaults.buttonColors(containerColor = backgroundColor),
        modifier = modifier.width(buttonWidth)
    ) {
        Text(
            text = if (simulationRunning) stringResource(R.string.txt_stop) else stringResource(R.string.txt_simulation),
            color = Color.White,
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun DeveloperMaxSnapSlider(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    modifier: Modifier = Modifier
) {
    if (mapSettingsViewModel.developerVideoMode) return
    val usage = mapViewModel.runtime.navigationUsage
    var maxSnapMeter by remember(usage) {
        mutableStateOf((usage?.getDeveloperMaxSnapDistanceMeter() ?: 20.0).toFloat())
    }

    Column(modifier = modifier.width(150.dp)) {
        Text(
            text = "Max snap: ${maxSnapMeter.toInt()} m",
            color = mapSettingsViewModel.appColors.AccentForeground,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
        Slider(
            value = maxSnapMeter,
            onValueChange = { value ->
                maxSnapMeter = (value / 5f).toInt().times(5).toFloat()
                usage?.setDeveloperMaxSnapDistanceMeter(maxSnapMeter.toDouble())
            },
            valueRange = 5f..100f,
            steps = 18,
            colors = SliderDefaults.colors(
                thumbColor = mapSettingsViewModel.appColors.Primary500,
                activeTrackColor = mapSettingsViewModel.appColors.Primary500,
                inactiveTrackColor = Color.LightGray
            )
        )
    }
}

@Composable
fun DeveloperSimulationPedals(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    modifier: Modifier = Modifier
) {
    if (mapSettingsViewModel.developerVideoMode) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ElevatedButton(
            onClick = {
                mapViewModel.runtime.navigationUsage?.let { usage ->
                    usage.accelerateSimulation()
                    mapSettingsViewModel.updateCurrentSpeed(usage.getCurrentSimulationSpeedKmh())
                }
            },
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = mapSettingsViewModel.appColors.Lime700)
        ) {
            Text(
                text = "GAZ",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }

        ElevatedButton(
            onClick = {
                mapViewModel.runtime.navigationUsage?.let { usage ->
                    usage.decelerateSimulation()
                    mapSettingsViewModel.updateCurrentSpeed(usage.getCurrentSimulationSpeedKmh())
                }
            },
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = mapSettingsViewModel.appColors.Red600)
        ) {
            Text(
                text = "FREN",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Moves the simulation to 1.1 km before the next radar ahead: tests the radar warnings without the drive. */
@Composable
fun DeveloperRadarJumpButton(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    modifier: Modifier = Modifier
) {
    if (!mapSettingsViewModel.developerMode || mapSettingsViewModel.developerVideoMode ||
        !mapViewModel.isSimulationRunning.value || !SpeedEnforcementUi.radarJumpAvailable.value) return
    ElevatedButton(
        onClick = {
            mapViewModel.runtime.navigationUsage?.jumpBeforeNextRadar(SpeedEnforcementController.RADAR_JUMP_BEFORE_M)
        },
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = mapSettingsViewModel.appColors.Red500),
        modifier = modifier
    ) {
        Text(
            text = "Radar 1,1 km",
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
