package com.basarsoft.connectedyolbil.screens.map.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.logic.buildRouteFromAddressList
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel

@Composable
internal fun SearchBarInputRow(
    searchBarWidth: Dp,
    searchText: String,
    placeholderText: String,
    isOfflineModeEnabled: Boolean,
    shouldShowBackIcon: Boolean,
    showSettingsButton: Boolean,
    mapSettingsViewModel: MapSettingsViewModel,
    focusRequester: FocusRequester,
    onFocusEvent: (Boolean) -> Unit,
    onValueChange: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    onBackClick: () -> Unit,
    onMicClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .width(searchBarWidth)
            .clip(RoundedCornerShape(25.dp))
            .background(mapSettingsViewModel.appColors.Neutral50)
            .border(1.dp, Color(0xFFBDBDBD), RoundedCornerShape(25.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextField(
            value = searchText,
            onValueChange = {
                if (!isOfflineModeEnabled) {
                    onValueChange(it)
                }
            },
            placeholder = {
                Text(
                    text = placeholderText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 16.sp,
                        textAlign = TextAlign.Start
                    ),
                    color = Color.Gray,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .focusRequester(focusRequester)
                .onFocusEvent { onFocusEvent(it.isFocused) }
                .onFocusChanged { onFocusChanged(it.isFocused) },
            textStyle = MaterialTheme.typography.bodySmall.copy(
                fontSize = 16.sp,
                color = mapSettingsViewModel.appColors.Neutral900,
            ),
            enabled = true,
            readOnly = isOfflineModeEnabled,
            leadingIcon = {
                if (shouldShowBackIcon) {
                    Box(modifier = Modifier.clickable { onBackClick() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(id = R.string.txt_back),
                            tint = Color.Gray,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = stringResource(id = R.string.txt_search),
                        tint = Color.Gray,
                        modifier = Modifier.size(20.dp)
                    )
                }
            },
            singleLine = true,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = Color.Gray
            )
        )

        Spacer(modifier = Modifier.width(4.dp))

        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .alpha(if (isOfflineModeEnabled) 0.4f else 1f)
                .clickable(enabled = !isOfflineModeEnabled) { onMicClick() }
                .padding(6.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_mic),
                contentDescription = stringResource(id = R.string.txt_voice_search),
                tint = mapSettingsViewModel.appColors.AccentForeground,
                modifier = Modifier.size(20.dp)
            )
        }

        if (showSettingsButton) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(mapSettingsViewModel.appColors.Primary100)
                    .clickable { onSettingsClick() }
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_settings),
                    contentDescription = stringResource(id = R.string.txt_settings),
                    tint = mapSettingsViewModel.appColors.AccentForeground,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun RouteCreatePointsSection(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    if (!mapViewModel.isRouteCreateMode.value || mapViewModel.isMultiSelectionMode.value) {
        return
    }

    val hasPlannableRoutePoints by remember {
        derivedStateOf {
            mapViewModel.routeCreatePoints.any { point ->
                point.enlem != 0.0 && point.boylam != 0.0
            }
        }
    }

    Spacer(Modifier.height(12.dp))

    Text(
        text = stringResource(R.string.txt_selected_points, mapViewModel.routeCreatePoints.size),
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = mapSettingsViewModel.appColors.Neutral800,
        modifier = Modifier.padding(start = 4.dp)
    )

    Spacer(Modifier.height(8.dp))

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        mapViewModel.routeCreatePoints.forEachIndexed { index, item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = buildString {
                        append(item.adres ?: "")
                        if (!item.Il_Adi.isNullOrEmpty()) append(" • ${item.Il_Adi}")
                        if (!item.Ilce_Adi.isNullOrEmpty()) append("/${item.Ilce_Adi}")
                    },
                    fontSize = 13.sp,
                    color = mapSettingsViewModel.appColors.Neutral900,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = stringResource(R.string.txt_delete),
                    color = mapSettingsViewModel.appColors.AccentForeground,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clickable { mapViewModel.removeRouteCreatePoint(index) }
                        .padding(start = 8.dp)
                )
            }
        }
    }

    if (hasPlannableRoutePoints) {
        Spacer(Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            Button(
                onClick = { mapViewModel.clearRouteCreatePoints() },
                modifier = Modifier.weight(1f),
                enabled = !mapViewModel.isTspCalculating.value,
                colors = ButtonDefaults.buttonColors(containerColor = Color.LightGray)
            ) {
                Text(stringResource(R.string.txt_clear), color = Color.Black)
            }

            Spacer(Modifier.width(8.dp))

            Button(
                onClick = {
                    buildRouteFromAddressList(mapViewModel, mapSettingsViewModel)
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                },
                modifier = Modifier.weight(1f),
                enabled = !mapViewModel.isTspCalculating.value,
                colors = ButtonDefaults.buttonColors(containerColor = mapSettingsViewModel.appColors.Primary500)
            ) {
                if (mapViewModel.isTspCalculating.value) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    if (mapViewModel.isTspCalculating.value) stringResource(R.string.txt_calculating) else stringResource(R.string.txt_calculate_route),
                    color = Color.White
                )
            }
        }
    }

    Spacer(Modifier.height(12.dp))
}
