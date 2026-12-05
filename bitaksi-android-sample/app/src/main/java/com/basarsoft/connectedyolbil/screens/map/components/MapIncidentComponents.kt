package com.basarsoft.connectedyolbil.screens.map.components

// Olay bildirimi akışına ait sheet ve kontrol bileşenlerini içerir.

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncidentSelectionSheet(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // İkonu olan tipler kart, olmayanlar altta yazı olarak listelenir.
    val iconOptions = remember { IncidentType.values().filter { incidentIconFor(it) != null } }
    val textOptions = remember { IncidentType.values().filter { incidentIconFor(it) == null } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = mapSettingsViewModel.appColors.Neutral50
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = stringResource(id = R.string.txt_incident_sheet_title),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = mapSettingsViewModel.appColors.Neutral900
                    )
                    Text(
                        text = stringResource(id = R.string.txt_incident_sheet_subtitle),
                        fontSize = 14.sp,
                        color = mapSettingsViewModel.appColors.Neutral600
                    )
                }

                IconButton(onClick = onDismiss) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_close),
                        contentDescription = stringResource(id = R.string.txt_close),
                        tint = Color.Unspecified,
                    )
                }
            }

            iconOptions.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    rowItems.forEach { option ->
                        IncidentOptionCard(
                            type = option,
                            mapSettingsViewModel = mapSettingsViewModel,
                            onClick = { mapViewModel.selectIncidentReportType(option) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            if (textOptions.isNotEmpty()) {
                // "Diğer durumlar" başlangıçta kapalı; başlığa dokununca açılır/kapanır.
                var moreTypesExpanded by remember { mutableStateOf(false) }
                val arrowRotation by animateFloatAsState(
                    targetValue = if (moreTypesExpanded) 180f else 0f,
                    label = "moreTypesArrow"
                )
                val colors = mapSettingsViewModel.appColors
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.Neutral200,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { moreTypesExpanded = !moreTypesExpanded }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(id = R.string.txt_incident_more_types),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.Neutral900,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = textOptions.size.toString(),
                                fontSize = 13.sp,
                                color = colors.Neutral600,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                tint = colors.Neutral600,
                                modifier = Modifier.rotate(arrowRotation)
                            )
                        }
                        AnimatedVisibility(
                            visible = moreTypesExpanded,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column {
                                textOptions.forEach { option ->
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = colors.Neutral600.copy(alpha = 0.12f)
                                    )
                                    IncidentTextOption(
                                        type = option,
                                        mapSettingsViewModel = mapSettingsViewModel,
                                        onClick = { mapViewModel.selectIncidentReportType(option) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IncidentConfirmSheet(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    onDismiss: () -> Unit
) {
    val selectedType = mapViewModel.incidentReportSelectedType.value ?: return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isSending = mapViewModel.incidentReportSending.value
    val typeName = stringResource(id = selectedType.titleRes)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = mapSettingsViewModel.appColors.Neutral50
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            incidentIconFor(selectedType)?.let { icon ->
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(40.dp)
                )
            }
            Text(
                text = stringResource(id = R.string.txt_incident_confirm_title, typeName),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = mapSettingsViewModel.appColors.Neutral900,
                textAlign = TextAlign.Center
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        mapViewModel.closeIncidentReportSheet(resetSelection = true)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.txt_incident_confirm_negative),
                        color = mapSettingsViewModel.appColors.NeutralTers50
                    )
                }
                Button(
                    onClick = {
                        mapViewModel.submitIncidentReport()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    enabled = !isSending,
                    colors = ButtonDefaults.buttonColors(containerColor = mapSettingsViewModel.appColors.Primary500)
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Text(text = stringResource(id = R.string.txt_incident_confirm_positive))
                    }
                }
            }
        }
    }
}

@Composable
private fun IncidentOptionCard(
    type: IncidentType,
    mapSettingsViewModel: MapSettingsViewModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(110.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        color = mapSettingsViewModel.appColors.Neutral200,
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                painter = painterResource(incidentIconFor(type) ?: R.drawable.ic_incident_road_work),
                contentDescription = stringResource(id = type.titleRes),
                tint = Color.Unspecified,
                modifier = Modifier.size(48.dp)
            )
            Text(
                text = stringResource(id = type.titleRes),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = mapSettingsViewModel.appColors.Neutral900,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun IncidentTextOption(
    type: IncidentType,
    mapSettingsViewModel: MapSettingsViewModel,
    onClick: () -> Unit
) {
    // "Diğer durumlar" kartının içinde satır; arka planı ve köşeleri kart verir.
    Text(
        text = stringResource(id = type.titleRes),
        fontSize = 15.sp,
        color = mapSettingsViewModel.appColors.Neutral900,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    )
}

// İkonu olan tipler kart olarak gösterilir; null dönenler "Diğer durumlar" listesine düşer.
// Android Auto Durum Bildir paneli de bu eşlemeyi kullanır.
@DrawableRes
internal fun incidentIconFor(type: IncidentType): Int? = when (type) {
    IncidentType.ACCIDENT -> R.drawable.ic_incident_accident
    IncidentType.ROAD_WORK -> R.drawable.ic_incident_road_work
    IncidentType.POLICE -> R.drawable.ic_incident_police
    IncidentType.LANE_CLOSED -> R.drawable.ic_incident_lane_closed
    IncidentType.OBJECT_ON_ROAD -> R.drawable.ic_incident_object_on_road
    IncidentType.BREAKDOWN -> R.drawable.ic_incident_breakdown
    else -> null
}
