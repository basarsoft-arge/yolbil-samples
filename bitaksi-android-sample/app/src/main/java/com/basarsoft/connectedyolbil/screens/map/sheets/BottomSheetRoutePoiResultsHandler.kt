package com.basarsoft.connectedyolbil.screens.map.sheets

// Navigasyon sırasında seçilen POI kategorisinin sonuçlarını listeleyen sheet içeriğini yönetir.

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddLocationAlt
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.components.callPhoneNumber
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.logic.openRouteStopConfirmation
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearPoiData
import com.basarsoft.connectedyolbil.screens.map.ui.SheetWrapper
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.navigationui.modal.Poi
import java.util.Locale

class BottomSheetRoutePoiResultsHandler(
    private val mapViewModel: MapViewModel,
    private val mapSettingsViewModel: MapSettingsViewModel,
    private val mainActivity: MainActivity
) {

    @Composable
    fun BottomSheetContent() {
        val colors = mapSettingsViewModel.appColors
        val screenHeight = LocalConfiguration.current.screenHeightDp.dp
        val userLocation = AppSession.getLastKnowLocation()

        LifecycleAwareBackHandler(enabled = true, onBack = { close(returnToNavigationView = true) })

        SheetWrapper(
            title = mapViewModel.selectedCategoryLabel.value.orEmpty(),
            mapSettingsViewModel = mapSettingsViewModel,
            onClose = { close(returnToNavigationView = true) },
            compactHeader = true,
            action = {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.Neutral100)
                        .clickable { mapViewModel.isRouteSearchVisible.value = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.search1),
                        contentDescription = stringResource(R.string.txt_search_along_route),
                        tint = colors.Neutral800,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = screenHeight * 0.6f)
            ) {
                items(mapViewModel.routePoiResults) { poi ->
                    val distanceText = userLocation?.let { formatDistance(it, poi) }
                    val details = poiDetails(poi, distanceText)
                    RoutePoiItem(
                        poi = poi,
                        details = details,
                        addStopEnabled = !mapViewModel.isCarMode.value,
                        onFocus = { focusOnPoi(poi) },
                        onAddStop = {
                            openRouteStopConfirmation(
                                mapViewModel = mapViewModel,
                                name = poi.adi?.takeIf { it.isNotBlank() }
                                    ?: mainActivity.getString(R.string.txt_unknown),
                                subtitle = details.takeIf { it.isNotEmpty() },
                                lon = poi.lon,
                                lat = poi.lat
                            )
                        },
                        onCall = { callPhoneNumber(mainActivity, poi.telefon.orEmpty()) }
                    )
                    HorizontalDivider(color = colors.Neutral200, thickness = 0.5.dp)
                }
            }
        }
    }

    @Composable
    private fun RoutePoiItem(
        poi: Poi,
        details: String,
        addStopEnabled: Boolean,
        onFocus: () -> Unit,
        onAddStop: () -> Unit,
        onCall: () -> Unit
    ) {
        val colors = mapSettingsViewModel.appColors
        val hasPhone = !poi.telefon.isNullOrBlank()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onFocus() }
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(mapViewModel.selectedCategoryColor.value),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = mapViewModel.clusterIconResId.value),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = poi.adi?.takeIf { it.isNotBlank() } ?: stringResource(R.string.txt_unknown),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.Neutral900,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (details.isNotEmpty()) {
                        Text(
                            text = details,
                            fontSize = 13.sp,
                            color = colors.Neutral600,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAddStop,
                    enabled = addStopEnabled,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.Primary500)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddLocationAlt,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.txt_add_stop), color = Color.White, fontSize = 14.sp)
                }

                Button(
                    onClick = onCall,
                    enabled = hasPhone,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.Primary100,
                        contentColor = colors.AccentForeground
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Call,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.txt_call), fontSize = 14.sp)
                }
            }
        }
    }

    private fun focusOnPoi(poi: Poi) {
        val mapView = mapViewModel.runtime.mapView ?: return
        mapView.isDeviceOrientationFocused = false
        mapViewModel.isDeviceOrientationFocused.value = false
        val pos = MapPos(poi.lon, poi.lat)
        mapView.setFocusPos(pos, 0.5f)
        mapView.setZoom(16f, 0.5f)
    }

    private fun close(returnToNavigationView: Boolean) {
        stopNavigationAndClearPoiData(mapViewModel, clearSearchText = false)
        mapViewModel.routePoiResults.clear()
        mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
        if (returnToNavigationView && mapViewModel.isRoutingStarted.value) {
            mapViewModel.runtime.navigationUsage?.focusUserAgain(mapViewModel)
        }
    }

    private fun poiDetails(poi: Poi, distanceText: String?): String =
        listOfNotNull(
            distanceText,
            listOf(poi.mahalle, poi.ilce, poi.il)
                .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
                .joinToString(", ")
                .takeIf { it.isNotEmpty() }
        ).joinToString(" · ")

    private fun formatDistance(userLocation: MapPos, poi: Poi): String? {
        if (poi.lat == 0.0 && poi.lon == 0.0) return null
        val results = FloatArray(1)
        android.location.Location.distanceBetween(userLocation.y, userLocation.x, poi.lat, poi.lon, results)
        val meters = results[0].toDouble()
        return if (meters < 1000.0) {
            String.format(Locale.US, "%.0f m", meters)
        } else {
            String.format(Locale.US, "%.1f km", meters / 1000.0)
        }
    }
}
