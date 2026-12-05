package com.basarsoft.connectedyolbil.screens.map.sheets

// Rota tercihlerini hızlıca açıp kapatmak için kullanılan dialog içeriğini barındırır.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import com.basarsoft.connectedyolbil.model.SettingItem
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel

@Composable
fun RouteSettingsDialog(
    mapSettingsViewModel: MapSettingsViewModel,
    sharedPreferencesManager: SharedPreferencesManager?,
    onDismiss: () -> Unit,
    onSave: (Map<String, Boolean>) -> Unit
) {
    // Local state to hold changes before saving
    val initialSettings = remember {
        mutableMapOf<String, Boolean>().apply {
            put("setAvoidJuly15MartyrsBridge", mapSettingsViewModel.avoidJuly15MartyrsBridge.value)
            put("setAvoidFatihSultanMehmetBridge", mapSettingsViewModel.avoidFatihSultanMehmetBridge.value)
            put("setAvoidYavuzSultanSelimBridge", mapSettingsViewModel.avoidYavuzSultanSelimBridge.value)
            put("setAvoidOsmangaziBridge", mapSettingsViewModel.avoidOsmangaziBridge.value)
            put("setAvoidEurasiaTunnel", mapSettingsViewModel.avoidEurasiaTunnel.value)
            put("setAvoidHighway", sharedPreferencesManager?.getSetting("setAvoidHighway") ?: false)
            put("setAvoidTollRoad", sharedPreferencesManager?.getSetting("setAvoidTollRoad") ?: false)
            put("setAvoidPrivateRoad", sharedPreferencesManager?.getSetting("setAvoidPrivateRoad") ?: false)
            put("setUseFerry", sharedPreferencesManager?.getSetting("setUseFerry") ?: false)
        }
    }
    
    // We use a snapshot state map to trigger recomposition on changes
    val currentSettings = remember { mutableStateMapOf<String, Boolean>().apply { putAll(initialSettings) } }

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
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.9f)
                .wrapContentHeight()
                .padding(16.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.txt_settings_route),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(weight = 1f, fill = false)
                        .verticalScroll(rememberScrollState())
                ) {
                    toggleItems.forEachIndexed { index, item ->
                        val isChecked = currentSettings[item.key] ?: false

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
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            RouteSettingsSwitch(
                                checked = isChecked,
                                onCheckedChange = { newValue ->
                                    currentSettings[item.key] = newValue
                                },
                                activeColor = mapSettingsViewModel.appColors.Primary500,
                                inactiveColor = mapSettingsViewModel.appColors.Primary100
                            )
                        }

                        if (index != toggleItems.lastIndex) {
                            HorizontalDivider(
                                color = Color.LightGray.copy(alpha = 0.5f),
                                thickness = 0.5.dp
                            )
                        }
                    }
                    IstanbulCrossingsAccordion(
                        labelStyle = LocalTextStyle.current.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
                        activeColor = mapSettingsViewModel.appColors.Primary500,
                        inactiveColor = mapSettingsViewModel.appColors.Primary100,
                        truckMode = mapSettingsViewModel.vehicleType.value == 1,
                        avoidJuly15MartyrsBridge = currentSettings.getValue("setAvoidJuly15MartyrsBridge"),
                        avoidFatihSultanMehmetBridge = currentSettings.getValue("setAvoidFatihSultanMehmetBridge"),
                        avoidYavuzSultanSelimBridge = currentSettings.getValue("setAvoidYavuzSultanSelimBridge"),
                        avoidOsmangaziBridge = currentSettings.getValue("setAvoidOsmangaziBridge"),
                        avoidEurasiaTunnel = currentSettings.getValue("setAvoidEurasiaTunnel"),
                        onChange = { key, enabled -> currentSettings[key] = enabled }
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.txt_cancel),
                            color = Color.Gray
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(currentSettings.toMap()) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = mapSettingsViewModel.appColors.Primary500
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.txt_ok),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun IstanbulCrossingsAccordion(
    labelStyle: TextStyle,
    activeColor: Color,
    inactiveColor: Color,
    truckMode: Boolean,
    avoidJuly15MartyrsBridge: Boolean,
    avoidFatihSultanMehmetBridge: Boolean,
    avoidYavuzSultanSelimBridge: Boolean,
    avoidOsmangaziBridge: Boolean,
    avoidEurasiaTunnel: Boolean,
    onChange: (String, Boolean) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable(role = Role.Button) { expanded = !expanded }
            .padding(start = 24.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.txt_istanbul_crossings),
            modifier = Modifier.weight(1f),
            style = labelStyle,
            color = MaterialTheme.colorScheme.onSurface
        )
        Icon(
            imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
    }
    if (expanded) {
        if (truckMode) {
            Text(
                text = stringResource(R.string.txt_standard_truck_crossings),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 4.dp)
            )
        }
        CrossingSwitchRow(stringResource(R.string.txt_avoid_july_15_martyrs_bridge), truckMode || avoidJuly15MartyrsBridge, labelStyle, activeColor, inactiveColor, enabled = !truckMode) {
            onChange("setAvoidJuly15MartyrsBridge", it)
        }
        CrossingSwitchRow(stringResource(R.string.txt_avoid_fatih_sultan_mehmet_bridge), truckMode || avoidFatihSultanMehmetBridge, labelStyle, activeColor, inactiveColor, enabled = !truckMode) {
            onChange("setAvoidFatihSultanMehmetBridge", it)
        }
        CrossingSwitchRow(stringResource(R.string.txt_avoid_yavuz_sultan_selim_bridge), !truckMode && avoidYavuzSultanSelimBridge, labelStyle, activeColor, inactiveColor, enabled = !truckMode) {
            onChange("setAvoidYavuzSultanSelimBridge", it)
        }
        CrossingSwitchRow(stringResource(R.string.txt_avoid_osmangazi_bridge), avoidOsmangaziBridge, labelStyle, activeColor, inactiveColor) {
            onChange("setAvoidOsmangaziBridge", it)
        }
        CrossingSwitchRow(stringResource(R.string.txt_avoid_eurasia_tunnel), truckMode || avoidEurasiaTunnel, labelStyle, activeColor, inactiveColor, enabled = !truckMode) {
            onChange("setAvoidEurasiaTunnel", it)
        }
    }
}

@Composable
private fun CrossingSwitchRow(
    label: String,
    checked: Boolean,
    labelStyle: TextStyle,
    activeColor: Color,
    inactiveColor: Color,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(start = 24.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), style = labelStyle, color = MaterialTheme.colorScheme.onSurface)
        RouteSettingsSwitch(checked, null, activeColor, inactiveColor)
    }
}

@Composable
fun RouteSettingsSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    activeColor: Color,
    inactiveColor: Color
) {
    val toggleColor = if (checked) activeColor else inactiveColor
    val thumbIcon = if (checked) R.drawable.check else R.drawable.close
    val thumbOffset by animateDpAsState(targetValue = if (checked) 24.dp else 6.dp, label = "thumbOffset")

    Box(
        modifier = Modifier
            .width(52.dp)
            .height(28.dp)
            .clip(RoundedCornerShape(50))
            .background(toggleColor)
            .then(if (onCheckedChange == null) Modifier else Modifier.clickable { onCheckedChange(!checked) }),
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
                contentDescription = null,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}
