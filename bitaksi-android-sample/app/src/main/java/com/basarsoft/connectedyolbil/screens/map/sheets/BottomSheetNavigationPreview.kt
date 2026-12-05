package com.basarsoft.connectedyolbil.screens.map.sheets

// Rota önizleme ve navigasyon özetinin gösterildiği sheet içeriğini taşır.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.widget.Toast
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material.Divider
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.support.feedback.ToastUtils.show
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.model.AppCoordinate
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import com.basarsoft.connectedyolbil.model.toMapPos
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.dto.displayTitle
import com.basarsoft.connectedyolbil.core.prefs.appPreferences as sharedPreferencesManager
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.components.getPainterForTip
import com.basarsoft.connectedyolbil.screens.map.logic.startNavigation
import com.basarsoft.connectedyolbil.screens.map.logic.startRoutingProcess
import com.basarsoft.connectedyolbil.screens.map.logic.clearRouteAndUpdateMarkers
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearData
import com.basarsoft.connectedyolbil.screens.map.logic.updateStartPoint
import com.basarsoft.connectedyolbil.screens.map.components.swapFromToAddresses
import com.basarsoft.connectedyolbil.screens.map.logic.updateIntermediateStopMarkers
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.screens.map.contracts.SearchSheetRequest
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.routing.RouteTrafficLevel
import kotlin.reflect.KFunction3
import android.util.Log
import kotlinx.coroutines.launch

class BottomSheetNavigationPreview(
    private val searchTextOrigin: MutableState<String>,
    private val searchTextDestination: MutableState<String>,
    private val onTextChange: (String) -> Unit,
    private val isListVisible: MutableState<Boolean>,
    private val setAddressData: KFunction3<String, MapViewModel, MainActivity, Unit>,
    private val onAddressSelected: (DTOAddressInfo, Boolean) -> Unit,
    private val addressInfoArrayList: List<DTOAddressInfo>,
    private val mainActivity: MainActivity,
    private val mapViewModel: MapViewModel,
    private val mapSettingsViewModel: MapSettingsViewModel,
    private var onClose: () -> Unit,
    private val showRouteLocationsInSheet: Boolean = true,

    ) {
    var recalculateIndex = 0
    @OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
    @Composable
    fun BottomSheetContent() {
        val isLandscape = isLandscape()
        val compactPhone = !isLandscape && LocalConfiguration.current.screenHeightDp < 700
        val trafficColor = previewTrafficColor()
        val isMyLocationDestination = searchTextDestination.value.trim().equals(
            stringResource(R.string.txt_my_location),
            ignoreCase = true
        )
        val initialVehicleType = mapSettingsViewModel.vehicleType.value
        var selectedIndex by remember(initialVehicleType) { mutableStateOf(initialVehicleType) }
        val coroutineScope = rememberCoroutineScope()
        val gatewaySearchService = remember(mainActivity) { GatewaySearchService(mainActivity) }
        recalculateIndex = selectedIndex

        // Geçerli hedef favorilerde mi? İkonu buna göre değiştir
        var isFavorited by remember { mutableStateOf(false) }
        LaunchedEffect(mapViewModel.endAddress.value, mapViewModel.endAdressType, mapViewModel.searchTextDestination.value) {
            val dest = mapViewModel.endAddress.value ?: run {
                val pos = mapViewModel.endAdressType
                if (pos != null) DTOAddressInfo(boylam = pos.x, enlem = pos.y) else null
            }
            dest?.let { d ->
                val list = sharedPreferencesManager?.getItem("favorites") ?: emptyList()
                isFavorited = list.any { kotlin.math.abs(it.boylam - d.boylam) < 1e-6 && kotlin.math.abs(it.enlem - d.enlem) < 1e-6 }
            } ?: run { isFavorited = false }
        }
        LifecycleAwareBackHandler(
            enabled = true, onBack = {
                mapViewModel.searchTextOrigin.value = ""
                mapViewModel.clearNavigationPreviewData()
                stopNavigationAndClearData(mapViewModel)
                mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
            })
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isLandscape()) {
                        Modifier.verticalScroll(rememberScrollState())
                    } else {
                        Modifier.wrapContentHeight()
                    }
                )
                .padding(
                    horizontal = if (showRouteLocationsInSheet) 16.dp else 0.dp,
                    vertical = if (isLandscape) 8.dp else if (compactPhone) 4.dp else 12.dp
                )
                .then(
                    if (showRouteLocationsInSheet) {
                        Modifier.navigationBarsPadding()
                    } else {
                        Modifier
                    }
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            // ViewModel'daki state'leri kullan (search'e gidince kaybolmasın)
            val intermediateStopsRef = mapViewModel.intermediateStopTexts
            val intermediateStopIndicesRef = mapViewModel.intermediateStopIndices

            if (showRouteLocationsInSheet) {
                RouteLocationsContent()
                Spacer(modifier = Modifier.height(16.dp))
            }

            if (!showRouteLocationsInSheet) {
                CompactNavigationSummary(
                    selectedIndex = selectedIndex,
                    isFavorited = isFavorited,
                    compactHeight = compactPhone,
                    canStartNavigation = !isMyLocationDestination,
                    onSelectIndex = {
                        selectedIndex = it
                        mapSettingsViewModel.updateTranslation(it)
                        if (mapViewModel.isRouteDisplayed.value) drawRouteTranslation(it)
                    },
                    onFavoriteClick = {
                        val direct = mapViewModel.endAddress.value
                        val pos = mapViewModel.endAdressType
                        if (isFavorited) {
                            val target = direct?.let { it.boylam to it.enlem }
                                ?: pos?.let { it.x to it.y }
                            target?.let {
                                sharedPreferencesManager?.removeByCoordinate("favorites", it.first, it.second)
                                isFavorited = false
                            }
                        } else {
                            val favorite = direct ?: pos?.let {
                                DTOAddressInfo(
                                    adres = mapViewModel.searchTextDestination.value.ifBlank { null },
                                    boylam = it.x,
                                    enlem = it.y,
                                    AdresBasligi = "Favoriler"
                                )
                            }
                            favorite?.let {
                                sharedPreferencesManager?.addItem(15, "favorites", it)
                                isFavorited = true
                            }
                        }
                    }
                )
                return@Column
            }

            // Araç Tipi Seçimi
            ActionButtonRow(
                selectedIndex = selectedIndex,
                intermediateStops = intermediateStopsRef,
                intermediateStopIndices = intermediateStopIndicesRef,
                onSelectIndex = {
                    selectedIndex = it
                    mapSettingsViewModel.updateTranslation(it)
                    if (mapViewModel.isRouteDisplayed.value) {
                        drawRouteTranslation(it)
                    }
                }
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Süre ve Mesafe - Modern kart tasarımı
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = mapSettingsViewModel.appColors.Neutral300,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .background(
                        color = mapSettingsViewModel.appColors.Primary500.copy(alpha = 0.05f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = mapViewModel.totalDistance.value,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = previewDistanceColor()
                    )
                    Text(
                        text = mapViewModel.totalTime.value,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = trafficColor ?: mapSettingsViewModel.appColors.AccentForeground
                    )
                    val toll = mapViewModel.routeTolls.state.value.selected
                    val priceText = com.basarsoft.connectedyolbil.screens.map.toll.routeTollSummaryText(toll)
                    if (priceText.isNotBlank()) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            horizontalArrangement = Arrangement.Start,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_toll),
                                contentDescription = stringResource(R.string.txt_route_price_label),
                                tint = Color(0xFFD5840E),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = priceText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFD5840E)
                            )
                        }
                    }
                    val isVehicleMode = mapSettingsViewModel.vehicleType.value != 2
                    if (isVehicleMode && mapViewModel.totalFuelConsumption.value.isNotEmpty()) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_gas_station),
                                contentDescription = stringResource(R.string.txt_poi_fuel),
                                tint = mapSettingsViewModel.appColors.AccentForeground,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${mapViewModel.totalFuelConsumption.value} (${mapViewModel.fuelTypeStr.value})",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = mapSettingsViewModel.appColors.AccentForeground
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(id = R.string.txt_selected_vehicle_title),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        color = mapSettingsViewModel.appColors.Neutral500
                    )
                    Text(
                        text = mapViewModel.arrivalTime.value,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = mapSettingsViewModel.appColors.Neutral800
                    )

                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Favori + Başla butonları
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Favoriye Ekle butonu
                val iconRes = if (isFavorited) R.drawable.bookmark_filled else R.drawable.bookmark
                val favText = if (isFavorited) R.string.txt_added_favorites else R.string.txt_add_favorites
                val favBgColor = if (isFavorited) {
                    mapSettingsViewModel.appColors.Primary500.copy(alpha = 0.15f)
                } else {
                    mapSettingsViewModel.appColors.Neutral200
                }
                val favContentColor = if (isFavorited) {
                    mapSettingsViewModel.appColors.Primary500
                } else {
                    mapSettingsViewModel.appColors.Neutral700
                }

                Box(
                    modifier = Modifier
                        .weight(0.45f)
                        .height(52.dp)
                        .background(
                            color = favBgColor,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            val direct = mapViewModel.endAddress.value
                            val pos = mapViewModel.endAdressType
                            if (isFavorited) {
                                val target = when {
                                    direct != null -> direct.boylam to direct.enlem
                                    pos != null -> pos.x to pos.y
                                    else -> null
                                }
                                if (target != null) {
                                    sharedPreferencesManager?.removeByCoordinate("favorites", target.first, target.second)
                                    isFavorited = false
                                }
                            } else {
                                when {
                                    direct != null -> {
                                        sharedPreferencesManager?.addItem(15, "favorites", direct)
                                        isFavorited = true
                                    }
                                    pos != null -> {
                                        coroutineScope.launch {
                                            try {
                                                val info = gatewaySearchService.reverseGeocode(
                                                    longitude = pos.x,
                                                    latitude = pos.y,
                                                    withGeometry = true,
                                                    bufferMeters = 1.0
                                                )?.item?.copy()
                                                    ?: DTOAddressInfo()
                                                info.boylam = pos.x
                                                info.enlem = pos.y
                                                info.il = info.Il_Adi ?: info.il
                                                info.ilce = info.Ilce_Adi ?: info.ilce
                                                info.mahalle = info.Mahalle_Adi ?: info.mahalle
                                                if (info.adres.isNullOrBlank()) {
                                                    info.adres = listOfNotNull(info.Yol_Adi, info.Mahalle_Adi, info.Ilce_Adi)
                                                        .joinToString(" ")
                                                        .trim()
                                                        .ifBlank { mapViewModel.searchTextDestination.value.ifBlank { null } }
                                                }
                                                info.AdresBasligi = "Favoriler"
                                                sharedPreferencesManager?.addItem(15, "favorites", info)
                                                isFavorited = true
                                            } catch (t: Throwable) {
                                                Log.e("BottomSheetNavigationPreview", "Reverse geocode failed for favorites", t)
                                                sharedPreferencesManager?.addItem(
                                                    15, "favorites",
                                                    DTOAddressInfo(
                                                        adres = mapViewModel.searchTextDestination.value.ifBlank { null },
                                                        boylam = pos.x,
                                                        enlem = pos.y,
                                                        AdresBasligi = "Favoriler"
                                                    )
                                                )
                                                isFavorited = true
                                            }
                                        }
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            painter = painterResource(id = iconRes),
                            contentDescription = stringResource(R.string.txt_add_route_to_favorites),
                            tint = favContentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(id = favText),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = favContentColor,
                            maxLines = 1
                        )
                    }
                }

                // Yol Tarifi / Başla Butonu - başlangıç noktası varsa her zaman göster
                if (mapViewModel.startAdressType != null) {
                    if (mapViewModel.isRouteDisplayed.value) {
                        // Başla Butonu
                        Box(
                            modifier = Modifier
                                .weight(0.55f)
                                .height(52.dp)
                                .background(
                                    color = mapSettingsViewModel.appColors.Primary500.copy(
                                        alpha = if (isMyLocationDestination) 0.45f else 1f
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = !isMyLocationDestination && mapViewModel.runtime.navigationUsage?.isPreparingRoute?.value != true) {
                                    startNavigation(mapViewModel, mapSettingsViewModel)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.subtract),
                                    contentDescription = stringResource(R.string.txt_start_route),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(if (mapViewModel.runtime.navigationUsage?.isPreparingRoute?.value == true) R.string.txt_route_loading else R.string.txt_start),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    } else {
                        // Yol Tarifi Butonu
                        Box(
                            modifier = Modifier
                                .weight(0.55f)
                                .height(52.dp)
                                .background(
                                    color = mapSettingsViewModel.appColors.Primary500,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable {
                                    drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                                    mapViewModel.isRouteDisplayed.value = true
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.route),
                                    contentDescription = stringResource(R.string.txt_get_directions),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.txt_get_directions),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
        }
    }

    private fun previewDistanceColor(): Color =
        if (mapSettingsViewModel.isDarkMode) mapSettingsViewModel.appColors.Neutral900 else Color.Black

    @Composable
    private fun previewTrafficColor(): Color? {
        if (mapViewModel.isLoading.value || mapViewModel.isRoutingStarted.value) return null
        val result = mapViewModel.runtime.navigationUsage?.previewTrafficResult?.value
        val level = result?.trafficLevel
        val dark = mapSettingsViewModel.isDarkMode
        return when (level) {
            RouteTrafficLevel.FREE_FLOW, RouteTrafficLevel.LIGHT -> if (dark) Color(0xFF69F0AE) else Color(0xFF167A3E)
            RouteTrafficLevel.MODERATE -> if (dark) Color(0xFFFFB300) else Color(0xFFB85C00)
            RouteTrafficLevel.HEAVY -> if (dark) Color(0xFFFF6262) else Color(0xFFD00000)
            RouteTrafficLevel.SEVERE -> if (dark) Color(0xFFFF4444) else Color(0xFFA60000)
            else -> null // UNKNOWN/no result: preserve the existing neutral color.
        }
    }

    @Composable
    private fun CompactNavigationSummary(
        selectedIndex: Int,
        isFavorited: Boolean,
        compactHeight: Boolean,
        canStartNavigation: Boolean,
        onSelectIndex: (Int) -> Unit,
        onFavoriteClick: () -> Unit
    ) {
        val trafficColor = previewTrafficColor()
        val icons = listOf(R.drawable.ic_car, R.drawable.ic_truck, R.drawable.ic_walk)
        val labels = listOf(
            stringResource(R.string.txt_car),
            stringResource(R.string.txt_truck),
            stringResource(R.string.txt_pedestrian)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            icons.forEachIndexed { index, icon ->
                val selected = selectedIndex == index
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onSelectIndex(index) }
                        .padding(top = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.height(if (compactHeight) 32.dp else 38.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            painter = painterResource(icon),
                            contentDescription = labels[index],
                            tint = if (selected) mapSettingsViewModel.appColors.Primary500
                            else mapSettingsViewModel.appColors.Neutral600,
                            modifier = Modifier.size(19.dp)
                        )
                        if (selected) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = mapViewModel.totalTime.value,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = trafficColor ?: mapSettingsViewModel.appColors.AccentForeground,
                                maxLines = 1
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (selected) 3.dp else 1.dp)
                            .background(
                                if (selected) mapSettingsViewModel.appColors.Primary500
                                else mapSettingsViewModel.appColors.Neutral300
                            )
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = if (compactHeight) 4.dp else 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = trafficColor ?: mapSettingsViewModel.appColors.Neutral900)) {
                            append(mapViewModel.totalTime.value)
                        }
                        withStyle(SpanStyle(color = previewDistanceColor())) {
                            append(" (${mapViewModel.totalDistance.value})")
                        }
                    },
                    fontSize = if (compactHeight) 18.sp else 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = trafficColor ?: mapSettingsViewModel.appColors.Neutral900
                )

                val tollText = com.basarsoft.connectedyolbil.screens.map.toll.routeTollSummaryText(
                    mapViewModel.routeTolls.state.value.selected
                )
                if (tollText.isNotBlank()) {
                    Text(
                        text = tollText,
                        modifier = Modifier.padding(top = 4.dp),
                        fontSize = 13.sp,
                        color = Color(0xFFD5840E)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = stringResource(R.string.txt_selected_vehicle_title),
                    fontSize = 10.sp,
                    color = mapSettingsViewModel.appColors.Neutral500,
                    maxLines = 1
                )
                Text(
                    text = mapViewModel.arrivalTime.value,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = mapSettingsViewModel.appColors.Neutral800,
                    maxLines = 1
                )
                // Opens the corridor/radar details below; absent when the route has none.
                com.basarsoft.connectedyolbil.screens.map.enforcement.RouteEnforcementToggle(
                    appColors = mapSettingsViewModel.appColors,
                    dark = mapSettingsViewModel.isDarkMode
                )
            }
        }

        // Corridor and radars of the selected alternative, opened by the toggle above.
        com.basarsoft.connectedyolbil.screens.map.enforcement.RouteEnforcementSummaryCard(
            appColors = mapSettingsViewModel.appColors,
            dark = mapSettingsViewModel.isDarkMode,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = if (compactHeight) 4.dp else 8.dp)
        )
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = mapSettingsViewModel.appColors.Neutral300
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(top = if (compactHeight) 4.dp else 10.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Spacer(modifier = Modifier.width(8.dp))
            if (mapViewModel.startAdressType != null) {
                CompactRouteAction(
                    text = if (mapViewModel.isRouteDisplayed.value) {
                        stringResource(if (mapViewModel.runtime.navigationUsage?.isPreparingRoute?.value == true) R.string.txt_route_loading else R.string.txt_start)
                    } else {
                        stringResource(R.string.txt_get_directions)
                    },
                    icon = if (mapViewModel.isRouteDisplayed.value) R.drawable.subtract else R.drawable.route,
                    primary = true,
                    compactHeight = compactHeight,
                    enabled = (!mapViewModel.isRouteDisplayed.value || canStartNavigation) && mapViewModel.runtime.navigationUsage?.isPreparingRoute?.value != true,
                    onClick = {
                        if (mapViewModel.isRouteDisplayed.value) {
                            startNavigation(mapViewModel, mapSettingsViewModel)
                        } else {
                            drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                            mapViewModel.isRouteDisplayed.value = true
                        }
                    }
                )
            }
            CompactRouteAction(
                text = stringResource(R.string.txt_add_stop),
                icon = R.drawable.ic_plus,
                compactHeight = compactHeight,
                enabled = mapViewModel.intermediateStopTexts.size < 3,
                onClick = {
                    val newIndex = mapViewModel.intermediateStopTexts.size
                    mapViewModel.pendingIntermediateStopIndex.value = newIndex
                    mapViewModel.returnSheetAfterSearch.value = Enums.SheetType.SHEET_NAVIGATION_INFO
                    mapViewModel.shouldAutoFocusSearchBar.value = true
                    mapViewModel.selectSearchBarText.value = false
                    mapViewModel.cachedSearchBarText.value = mapViewModel.searchTextOrigin.value
                    mapViewModel.searchTextOrigin.value = ""
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                }
            )
            CompactRouteAction(
                text = if (isFavorited) stringResource(R.string.txt_added_favorites)
                else stringResource(R.string.txt_add_favorites),
                icon = if (isFavorited) R.drawable.bookmark_filled else R.drawable.bookmark,
                compactHeight = compactHeight,
                onClick = onFavoriteClick
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
    }

    @Composable
    private fun CompactRouteAction(
        text: String,
        icon: Int,
        primary: Boolean = false,
        compactHeight: Boolean = false,
        enabled: Boolean = true,
        onClick: () -> Unit
    ) {
        val background = if (primary) mapSettingsViewModel.appColors.Primary500
        else mapSettingsViewModel.appColors.Primary500.copy(alpha = 0.12f)
        val content = if (primary) Color.White else mapSettingsViewModel.appColors.Primary500
        Row(
            modifier = Modifier
                .height(if (compactHeight) 38.dp else 42.dp)
                .background(background.copy(alpha = if (enabled) background.alpha else 0.45f), RoundedCornerShape(22.dp))
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = text,
                tint = content.copy(alpha = if (enabled) 1f else 0.45f),
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = content.copy(alpha = if (enabled) 1f else 0.45f),
                maxLines = 1
            )
        }
    }

    @Composable
    fun RouteLocationsContent() {
        BottomSheetNavigationContent(
            searchTextOrigin = searchTextOrigin,
            searchTextDestination = searchTextDestination,
            onTextChange = onTextChange,
            isListVisible = isListVisible,
            setAddressData = setAddressData,
            onAddressSelected = onAddressSelected,
            addressInfoArrayList = addressInfoArrayList,
            mainActivity = mainActivity,
            mapViewModel = mapViewModel,
            intermediateStops = mapViewModel.intermediateStopTexts,
            intermediateStopIndices = mapViewModel.intermediateStopIndices
        )
    }


    @Composable
    fun BottomSheetNavigationContent(
        searchTextOrigin: MutableState<String>,
        searchTextDestination: MutableState<String>,
        onTextChange: (String) -> Unit,
        isListVisible: MutableState<Boolean>,
        setAddressData: (String, MapViewModel, MainActivity) -> Unit,
        onAddressSelected: (DTOAddressInfo, Boolean) -> Unit,
        addressInfoArrayList: List<DTOAddressInfo>,
        mainActivity: MainActivity,
        mapViewModel: MapViewModel,
        intermediateStops: SnapshotStateList<MutableState<String>>,
        intermediateStopIndices: SnapshotStateList<Int>
    ) {
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        var checkIndexTextArea by remember { mutableStateOf(false) }
        var activeStopIndex by remember { mutableStateOf<Int?>(null) }
        val isLandscape = isLandscape()
        val density = LocalDensity.current
        var draggedIndex by remember { mutableStateOf<Int?>(null) }
        var dragOffset by remember { mutableStateOf(0.dp) }
        var targetSwapIndex by remember { mutableStateOf<Int?>(null) }

        // Ara durak için pending adres işleme
        LaunchedEffect(mapViewModel.pendingIntermediateStopAddress.value) {
            val pendingIndex = mapViewModel.pendingIntermediateStopIndex.value
            val pendingAddress = mapViewModel.pendingIntermediateStopAddress.value
            if (pendingIndex != null && pendingAddress != null) {
                // intermediateStops listesine ekle veya güncelle
                val pendingTitle = pendingAddress.displayTitle()
                if (pendingIndex < intermediateStops.size) {
                    intermediateStops[pendingIndex].value = pendingAddress.adres.orEmpty()
                } else {
                    // Yeni ara durak ekle
                    while (intermediateStops.size <= pendingIndex) {
                        intermediateStops.add(mutableStateOf(""))
                        intermediateStopIndices.add(intermediateStops.size - 1)
                    }
                    intermediateStops[pendingIndex].value = pendingAddress.adres.orEmpty()
                }
                while (mapViewModel.intermediateStopTitles.size <= pendingIndex) {
                    mapViewModel.intermediateStopTitles.add("")
                }
                mapViewModel.intermediateStopTitles[pendingIndex] = pendingTitle

                // MapPos'u güncelle
                val newPos = MapPos(pendingAddress.boylam, pendingAddress.enlem).toAppCoordinate()
                if (pendingIndex < mapViewModel.intermediateStopPositions.size) {
                    mapViewModel.intermediateStopPositions[pendingIndex] = newPos
                } else {
                    while (mapViewModel.intermediateStopPositions.size <= pendingIndex) {
                        mapViewModel.intermediateStopPositions.add(MapPos(0.0, 0.0).toAppCoordinate())
                    }
                    mapViewModel.intermediateStopPositions[pendingIndex] = newPos
                }

                mapViewModel.cachedSearchBarText.value?.let { mapViewModel.searchTextOrigin.value = it }
                mapViewModel.cachedSearchBarText.value = null

                // Rota çiz ve göster
                if (mapViewModel.startAdressType != null) {
                    drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                    mapViewModel.isRouteDisplayed.value = true
                }

                // Temizle
                mapViewModel.pendingIntermediateStopAddress.value = null
                mapViewModel.pendingIntermediateStopIndex.value = null
            }
        }

        // Başlangıç noktası arama ekranından seçildiğinde preview rotasını güncelle.
        LaunchedEffect(mapViewModel.pendingAddress.value, mapViewModel.pendingAddressType.value) {
            if (mapViewModel.pendingAddressType.value != "start") return@LaunchedEffect
            val pendingStart = mapViewModel.pendingAddress.value ?: return@LaunchedEffect
            mapViewModel.cachedSearchBarText.value = null
            updateStartPoint(pendingStart, mapViewModel)
            if (mapViewModel.endAdressType != null) {
                drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                mapViewModel.isRouteDisplayed.value = true
            }
            mapViewModel.pendingAddress.value = null
            mapViewModel.pendingAddressType.value = null
        }

        // Destination için pending adres işleme
        LaunchedEffect(mapViewModel.pendingDestinationAddress.value) {
            val pendingDestination = mapViewModel.pendingDestinationAddress.value ?: return@LaunchedEffect
            stopNavigationAndClearData(mapViewModel, clearSearchText = false)
            mapViewModel.runtime.favoriteMarker?.let {
                mapViewModel.runtime.vectorDataSourceMarker?.remove(it)
                mapViewModel.runtime.vectorDataSourceMarkerAA?.remove(it)
            }
            mapViewModel.runtime.favoriteMarker = null
            val newPos = MapPos(pendingDestination.boylam, pendingDestination.enlem)

            searchTextDestination.value = pendingDestination.adres.orEmpty()
            mapViewModel.endAdressType = newPos.toAppCoordinate()
            mapViewModel.endAddress.value = pendingDestination

            mapViewModel.cachedSearchBarText.value?.let { mapViewModel.searchTextOrigin.value = it }
            mapViewModel.cachedSearchBarText.value = null

            // Rota çiz ve göster
            if (mapViewModel.startAdressType != null) {
                drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                mapViewModel.isRouteDisplayed.value = true
            }

            // Temizle ve geri dön
            mapViewModel.pendingDestinationAddress.value = null
            mapViewModel.isEditingPinnedDestination.value = false
        }

        // Sheet açıldığında otomatik rota çizimi (search bar'dan adres seçildiğinde)
        LaunchedEffect(mapViewModel.shouldDrawRouteOnSheetOpen.value) {
            if (mapViewModel.shouldDrawRouteOnSheetOpen.value) {
                mapViewModel.shouldDrawRouteOnSheetOpen.value = false
                // Rota çiz
                if (mapViewModel.startAdressType != null && mapViewModel.endAdressType != null) {
                    drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                    mapViewModel.isRouteDisplayed.value = true
                }
            }
        }

        fun performSwap(fromIndex: Int, toIndex: Int) {
            if (fromIndex == toIndex) return
            val allowStartSwap = mapViewModel.isFromToFlowActive.value
            if (!allowStartSwap && (fromIndex == -1 || toIndex == -1)) return

            // Tüm öğeleri bir listeye al: [start, stop0, stop1, ..., stopN, destination]
            // Text listesi
            val allTexts = mutableListOf<String>()
            allTexts.add(
                searchTextOrigin.value.ifBlank {
                    MyApplication.instance.getString(R.string.txt_my_location)
                }
            )
            for (i in 0 until intermediateStops.size) {
                allTexts.add(intermediateStops[i].value)
            }
            allTexts.add(searchTextDestination.value) // Son eleman destination

            val allTitles = mutableListOf<String>()
            allTitles.add(allTexts[0])
            for (i in 0 until intermediateStops.size) {
                val title = mapViewModel.intermediateStopTitles.getOrNull(i).orEmpty()
                allTitles.add(title.ifBlank { intermediateStops[i].value })
            }
            allTitles.add(allTexts.last())

            // Position listesi
            val allPositions = mutableListOf<AppCoordinate?>()
            allPositions.add(mapViewModel.startAdressType)
            for (i in 0 until intermediateStops.size) {
                allPositions.add(mapViewModel.intermediateStopPositions.getOrNull(i))
            }
            allPositions.add(mapViewModel.endAdressType) // Son eleman destination

            // fromIndex ve toIndex'i liste indeksine çevir
            val fromListIndex = when (fromIndex) {
                -1 -> 0
                -2 -> allTexts.size - 1
                else -> fromIndex + 1
            }
            val toListIndex = when (toIndex) {
                -1 -> 0
                -2 -> allTexts.size - 1
                else -> toIndex + 1
            }

            if (fromListIndex < 0 || fromListIndex >= allTexts.size) return
            if (toListIndex < 0 || toListIndex >= allTexts.size) return

            // Kaydırma işlemi: öğeyi çıkar ve yeni pozisyona ekle
            val movedText = allTexts.removeAt(fromListIndex)
            val movedPos = allPositions.removeAt(fromListIndex)
            val movedTitle = allTitles.removeAt(fromListIndex)
            allTexts.add(toListIndex, movedText)
            allPositions.add(toListIndex, movedPos)
            allTitles.add(toListIndex, movedTitle)

            // Sonuçları geri yaz
            val destIndex = allTexts.size - 1
            searchTextOrigin.value = allTexts[0]
            mapViewModel.startAdressType = allPositions[0]
            for (i in 0 until intermediateStops.size) {
                intermediateStops[i].value = allTexts[i + 1]
                if (i < mapViewModel.intermediateStopPositions.size) {
                    allPositions[i + 1]?.let { mapViewModel.intermediateStopPositions[i] = it }
                }
                val titleValue = allTitles[i + 1]
                if (i < mapViewModel.intermediateStopTitles.size) {
                    mapViewModel.intermediateStopTitles[i] = titleValue
                } else {
                    mapViewModel.intermediateStopTitles.add(titleValue)
                }
            }
            // Destination güncelle
            searchTextDestination.value = allTexts[destIndex]
            mapViewModel.endAdressType = allPositions[destIndex]

            if (mapViewModel.startAdressType != null && mapViewModel.endAdressType != null) {
                drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                mapViewModel.isRouteDisplayed.value = true
            } else {
                clearRouteAndUpdateMarkers(mapViewModel)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = if (isLandscape) 250.dp else 500.dp)
        ) {
            val isCompactPreview = !showRouteLocationsInSheet
            val compactPhone = isCompactPreview && LocalConfiguration.current.screenHeightDp < 700
            val locationRowHeight = if (compactPhone) 32.dp else if (isCompactPreview) 38.dp else 48.dp
            val locationRowSpacing = if (isCompactPreview) 0.dp else 8.dp
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (isCompactPreview) 4.dp else 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                // Sol taraf: Modern tasarım - çizgi ve ikonlar
                Box(
                    modifier = Modifier.width(if (compactPhone) 24.dp else if (isCompactPreview) 28.dp else 36.dp)
                ) {
                    // Arka planda kesikli çizgi
                    val totalItems = 2 + intermediateStops.size
                    val totalHeight =
                        locationRowHeight * totalItems + locationRowSpacing * (totalItems - 1)
                    val lineColor = if (mapSettingsViewModel.isDarkMode) Color(0xFF525252) else Color(0xFFD4D4D4)

                    Canvas(
                        modifier = Modifier
                            .width(2.dp)
                            .height(totalHeight)
                            .align(Alignment.TopCenter)
                    ) {
                        val halfRowHeight = locationRowHeight.toPx() / 2f
                        drawLine(
                            color = lineColor,
                            start = Offset(x = size.width / 2, y = halfRowHeight),
                            end = Offset(x = size.width / 2, y = size.height - halfRowHeight),
                            strokeWidth = 1.5.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                        )
                    }

                    // Noktalar ve ikonlar
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(locationRowSpacing)
                    ) {
                        // Başlangıç noktası - Yeşil konum ikonu
                        Box(
                            modifier = Modifier
                                .height(locationRowHeight)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (compactPhone) 16.dp else if (isCompactPreview) 18.dp else 22.dp)
                                    .background(
                                        color = mapSettingsViewModel.appColors.Green500,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.location),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(if (compactPhone) 10.dp else if (isCompactPreview) 11.dp else 14.dp)
                                )
                            }
                        }

                        // Ara durak noktaları - Primary renkli numaralı
                        repeat(intermediateStops.size) { index ->
                            Box(
                                modifier = Modifier
                                    .height(locationRowHeight)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(if (compactPhone) 15.dp else if (isCompactPreview) 17.dp else 20.dp)
                                        .background(
                                            color = mapSettingsViewModel.appColors.Primary500,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        fontSize = if (compactPhone) 8.sp else if (isCompactPreview) 9.sp else 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        style = TextStyle(
                                            lineHeight = 11.sp,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                                        )
                                    )
                                }
                            }
                        }

                        // Hedef - Mavi bayrak ikonu
                        Box(
                            modifier = Modifier
                                .height(locationRowHeight)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (compactPhone) 16.dp else if (isCompactPreview) 18.dp else 22.dp)
                                    .background(
                                        color = mapSettingsViewModel.appColors.Blue500,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.finish),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(if (compactPhone) 10.dp else if (isCompactPreview) 11.dp else 14.dp)
                                )
                            }
                        }
                    }
                }
                
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(locationRowSpacing)
                ) {
                    val hasDestination = searchTextDestination.value.isNotBlank() || mapViewModel.endAdressType != null
                    val totalLocations = 1 + intermediateStops.size + if (hasDestination) 1 else 0
                    val isTwoLocations = totalLocations == 2
                    val pinnedLocationLabel = stringResource(R.string.txt_pinned_location)
                    val destinationDisplayText = if (
                        searchTextDestination.value == pinnedLocationLabel &&
                        !mapViewModel.destinationPopupText.value.isNullOrBlank()
                    ) {
                        mapViewModel.destinationPopupText.value.orEmpty()
                    } else {
                        searchTextDestination.value
                    }

                    val isFromToFlow = mapViewModel.isFromToFlowActive.value

                    val myLocationLabel = stringResource(R.string.txt_my_location)
                    val startValue = searchTextOrigin.value.ifBlank { myLocationLabel }
                    val openStartPointSearch: (String, Boolean) -> Unit = { query, selectText ->
                        mapViewModel.cachedSearchBarText.value = searchTextOrigin.value
                        mapViewModel.searchTextOrigin.value = query
                        mapViewModel.pendingAddressType.value = "start"
                        mapViewModel.returnSheetAfterSearch.value = Enums.SheetType.SHEET_NAVIGATION_INFO
                        mapViewModel.shouldAutoFocusSearchBar.value = true
                        mapViewModel.selectSearchBarText.value = selectText
                        mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                    }
                    DraggableTextField(
                        index = -1,
                        value = startValue,
                        isCompleted = false,
                        onValueChange = onStartValueChange@{ newValue ->
                            if (!isFromToFlow) return@onStartValueChange
                            searchTextOrigin.value = newValue
                            mapViewModel.updateSearchTextOrigin(newValue)
                            onTextChange(newValue)

                            activeStopIndex = null

                            if (newValue.isEmpty()) {
                                isListVisible.value = false
                                mapViewModel.addressInfoArrayList.clear()
                            } else if (newValue.lowercase().contains("konumum") || newValue.lowercase().contains("konum") ||
                                newValue.equals(MyApplication.instance.getString(R.string.txt_my_location), ignoreCase = true)) {
                                val currentLocation = com.basarsoft.connectedyolbil.application.AppSession.getLastKnowLocation()
                                if (currentLocation != null) {
                                    mapViewModel.addressInfoArrayList.clear()
                                    val locationAddress = com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo(
                                        adres = "Konumum",
                                        tip = "Location",
                                        boylam = currentLocation.x,
                                        enlem = currentLocation.y,
                                        il = null,
                                        ilce = null
                                    )
                                    mapViewModel.addressInfoArrayList.add(locationAddress)
                                    isListVisible.value = true
                                } else {
                                    isListVisible.value = newValue.length > 1
                                    if (newValue.isNotEmpty()) setAddressData(newValue, mapViewModel, mainActivity)
                                }
                            } else {
                                isListVisible.value = newValue.length > 1
                                if (newValue.isNotEmpty()) setAddressData(newValue, mapViewModel, mainActivity)
                            }
                            checkIndexTextArea = true
                        },
                        placeholder = stringResource(R.string.txt_my_location),
                        textColor = mapSettingsViewModel.appColors.Green500,
                        trailingIcon = {
                            // Konum ikonu göster
                            Icon(
                                painter = painterResource(id = R.drawable.location),
                                contentDescription = null,
                                tint = mapSettingsViewModel.appColors.Green500,
                                modifier = Modifier.size(if (compactPhone) 15.dp else 18.dp)
                            )
                        },
                        draggedIndex = draggedIndex,
                        dragOffset = dragOffset,
                        targetSwapIndex = targetSwapIndex,
                        onDragStart = { idx ->
                            draggedIndex = idx
                            dragOffset = 0.dp
                            targetSwapIndex = null
                        },
                        onDrag = { offset ->
                            dragOffset = with(density) { offset.toDp() }
                        },
                        onDragEnd = {
                            if (draggedIndex != null && targetSwapIndex != null) {
                                performSwap(draggedIndex!!, targetSwapIndex!!)
                            }
                            draggedIndex = null
                            dragOffset = 0.dp
                            targetSwapIndex = null
                        },
                        onSwap = { from, to ->
                            performSwap(from, to)
                        },
                        intermediateStopsCount = intermediateStops.size,
                        onTargetIndexChange = { idx ->
                            targetSwapIndex = idx
                        },
                        density = density,
                        onFocusEmpty = {
                            openStartPointSearch("", false)
                        },
                        onFocusNonEmpty = {
                            val query = startValue.takeUnless { it == myLocationLabel }.orEmpty()
                            openStartPointSearch(query, query.isNotBlank())
                        },
                        showDragHandle = isFromToFlow && totalLocations >= 2,
                        reserveTrailingSpace = !isTwoLocations,
                        compactPreview = isCompactPreview,
                        compactItemHeight = locationRowHeight
                    )

                    if (isCompactPreview) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            color = mapSettingsViewModel.appColors.Neutral300
                        )
                    }
                    
                    repeat(intermediateStops.size) { index ->
                        val stopText = intermediateStops[index]
                        val isCompleted = mapViewModel.completedIntermediateStops.contains(mapViewModel.intermediateStopPositions.getOrNull(index))
                        DraggableTextField(
                            index = index,
                            value = stopText.value,
                            isCompleted = isCompleted,
                            onValueChange = {
                            stopText.value = it
                            onTextChange(it)

                            // Aktif ara durak indeksini güncelle
                            activeStopIndex = index

                            if (it.isEmpty()) {
                                isListVisible.value = false
                                mapViewModel.addressInfoArrayList.clear()
                            } else if (it.lowercase().contains("konumum") || it.lowercase().contains("konum") ||
                                it.equals(MyApplication.instance.getString(R.string.txt_my_location), ignoreCase = true)) {
                                val currentLocation = com.basarsoft.connectedyolbil.application.AppSession.getLastKnowLocation()
                                if (currentLocation != null) {
                                    mapViewModel.addressInfoArrayList.clear()
                                    val locationAddress = com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo(
                                        adres = "Konumum",
                                        tip = "Location",
                                        boylam = currentLocation.x,
                                        enlem = currentLocation.y,
                                        il = null,
                                        ilce = null
                                    )
                                    mapViewModel.addressInfoArrayList.add(locationAddress)
                                    isListVisible.value = true
                                } else {
                                    isListVisible.value = it.length > 1
                                    if (it.isNotEmpty()) setAddressData(it, mapViewModel, mainActivity)
                                }
                            } else {
                                isListVisible.value = it.length > 1
                                if (it.isNotEmpty()) setAddressData(it, mapViewModel, mainActivity)
                            }
                            checkIndexTextArea = true
                        },
                            placeholder = stringResource(R.string.txt_add_stop),
                            textColor = mapSettingsViewModel.appColors.Neutral900,
                            trailingIcon = {
                                if (totalLocations > 2) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_delete),
                                        contentDescription = stringResource(R.string.txt_delete),
                                        tint = mapSettingsViewModel.appColors.Red500,
                                        modifier = Modifier
                                            .size(if (compactPhone) 15.dp else if (isCompactPreview) 17.dp else 22.dp)
                                            .clickable {
                                                // Durağı sil
                                                val removedPos = mapViewModel.intermediateStopPositions.getOrNull(index)
                                                intermediateStops.removeAt(index)
                                                intermediateStopIndices.removeAt(index)
                                                if (index < mapViewModel.intermediateStopTitles.size) {
                                                    mapViewModel.intermediateStopTitles.removeAt(index)
                                                }
                                                if (index < mapViewModel.intermediateStopPositions.size) {
                                                    mapViewModel.intermediateStopPositions.removeAt(index)
                                                }
                                                if (index < mapViewModel.snappedIntermediateStopPositions.size) {
                                                    mapViewModel.snappedIntermediateStopPositions.removeAt(index)
                                                }
                                                removedPos?.let { pos ->
                                                    mapViewModel.completedIntermediateStops.remove(pos)
                                                }

                                                isListVisible.value = false
                                                keyboardController?.hide()
                                                focusManager.clearFocus()
                                                // Rota ve marker'ları güncelle
                                                if (mapViewModel.startAdressType != null && mapViewModel.endAdressType != null) {
                                                    drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                                                } else {
                                                    clearRouteAndUpdateMarkers(mapViewModel)
                                                }
                                            }
                                    )
                                }
                            },
                            draggedIndex = draggedIndex,
                            dragOffset = dragOffset,
                            targetSwapIndex = targetSwapIndex,
                            onDragStart = { idx ->
                                draggedIndex = idx
                                dragOffset = 0.dp
                                targetSwapIndex = null
                            },
                            onDrag = { offset ->
                                dragOffset = with(density) { offset.toDp() }
                            },
                            onDragEnd = {
                                if (draggedIndex != null && targetSwapIndex != null) {
                                    performSwap(draggedIndex!!, targetSwapIndex!!)
                                }
                                draggedIndex = null
                                dragOffset = 0.dp
                                targetSwapIndex = null
                            },
                            onSwap = { from, to ->
                                performSwap(from, to)
                            },
                            intermediateStopsCount = intermediateStops.size,
                            onTargetIndexChange = { idx ->
                                targetSwapIndex = idx
                            },
                            density = density,
                            compactPreview = isCompactPreview,
                            compactItemHeight = locationRowHeight,
                            showDragHandle = totalLocations >= 3,
                            onFocusEmpty = {
                                mapViewModel.prepareIntermediateStopSearch(
                                    index = index,
                                    request = SearchSheetRequest(
                                        returnSheet = Enums.SheetType.SHEET_NAVIGATION_INFO
                                    )
                                )
                            },
                            onFocusNonEmpty = {
                                mapViewModel.prepareIntermediateStopSearch(
                                    index = index,
                                    request = SearchSheetRequest(
                                        returnSheet = Enums.SheetType.SHEET_NAVIGATION_INFO,
                                        query = stopText.value,
                                        selectText = true
                                    )
                                )
                            }
                        )

                        if (isCompactPreview) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 8.dp),
                                color = mapSettingsViewModel.appColors.Neutral300
                            )
                        }
                    }

                    DraggableTextField(
                        index = -2,
                        value = destinationDisplayText,
                        isCompleted = false,
                        onValueChange = {
                            searchTextDestination.value = it
                            mapViewModel.updateSearchTextDestination(it)
                            onTextChange(it)
                            
                            if (it.isEmpty()) {
                                isListVisible.value = false
                                mapViewModel.addressInfoArrayList.clear()
                            } else if (it.lowercase().contains("konumum") || it.lowercase().contains("konum") ||
                                it.equals(MyApplication.instance.getString(R.string.txt_my_location), ignoreCase = true)) {
                                val currentLocation = com.basarsoft.connectedyolbil.application.AppSession.getLastKnowLocation()
                                if (currentLocation != null) {
                                    mapViewModel.addressInfoArrayList.clear()
                                    val locationAddress = com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo(
                                        adres = "Konumum",
                                        tip = "Location",
                                        boylam = currentLocation.x,
                                        enlem = currentLocation.y,
                                        il = null,
                                        ilce = null
                                    )
                                    mapViewModel.addressInfoArrayList.add(locationAddress)
                                    isListVisible.value = true
                                } else {
                                    isListVisible.value = it.length > 1
                                    if (it.isNotEmpty()) setAddressData(it, mapViewModel, mainActivity)
                                }
                            } else {
                                isListVisible.value = it.length > 1
                                if (it.isNotEmpty()) setAddressData(it, mapViewModel, mainActivity)
                            }
                            checkIndexTextArea = false
                        },
                        placeholder = stringResource(R.string.txt_from),
                        textColor = mapSettingsViewModel.appColors.Blue500,
                        trailingIcon = {
                            if (isTwoLocations && hasDestination) {
                                Icon(
                                    painter = painterResource(id = R.drawable.vector),
                                    contentDescription = stringResource(R.string.txt_direction_change),
                                    tint = mapSettingsViewModel.appColors.Blue500,
                                    modifier = Modifier
                                        .size(if (compactPhone) 16.dp else if (isCompactPreview) 18.dp else 25.dp)
                                        .clickable {
                                            mapViewModel.searchTextOrigin.value = startValue
                                            mapViewModel.searchTextDestination.value = destinationDisplayText
                                            swapFromToAddresses(mapViewModel, mapSettingsViewModel)
                                        }
                                )
                            } else if (totalLocations > 2 && hasDestination) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_delete),
                                    contentDescription = stringResource(R.string.txt_delete),
                                    tint = mapSettingsViewModel.appColors.Red500,
                                    modifier = Modifier
                                        .size(if (compactPhone) 15.dp else if (isCompactPreview) 17.dp else 22.dp)
                                        .clickable {
                                            if (intermediateStops.isNotEmpty()) {
                                                val lastIndex = intermediateStops.lastIndex
                                                val newDestinationText = intermediateStops.removeAt(lastIndex).value
                                                intermediateStopIndices.removeAt(lastIndex)
                                                if (lastIndex < mapViewModel.intermediateStopTitles.size) {
                                                    mapViewModel.intermediateStopTitles.removeAt(lastIndex)
                                                }
                                                val newDestinationPos =
                                                    mapViewModel.intermediateStopPositions.getOrNull(lastIndex)
                                                if (lastIndex < mapViewModel.intermediateStopPositions.size) {
                                                    mapViewModel.intermediateStopPositions.removeAt(lastIndex)
                                                }
                                                if (lastIndex < mapViewModel.snappedIntermediateStopPositions.size) {
                                                    mapViewModel.snappedIntermediateStopPositions.removeAt(lastIndex)
                                                }
                                                newDestinationPos?.let { pos ->
                                                    mapViewModel.completedIntermediateStops.remove(pos)
                                                }
                                                searchTextDestination.value = newDestinationText
                                                mapViewModel.endAdressType = newDestinationPos
                                                mapViewModel.endAddress.value = null
                                            } else {
                                                searchTextDestination.value = ""
                                                mapViewModel.endAdressType = null
                                                mapViewModel.endAddress.value = null
                                            }
                                            isListVisible.value = false
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                            // Rota ve marker'ları güncelle
                                            if (mapViewModel.startAdressType != null && mapViewModel.endAdressType != null) {
                                                drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                                                mapViewModel.isRouteDisplayed.value = true
                                            } else {
                                                clearRouteAndUpdateMarkers(mapViewModel)
                                            }
                                        }
                                )
                            }
                        },
                        draggedIndex = draggedIndex,
                        dragOffset = dragOffset,
                        targetSwapIndex = targetSwapIndex,
                        onDragStart = { idx ->
                            draggedIndex = idx
                            dragOffset = 0.dp
                            targetSwapIndex = null
                        },
                        onDrag = { offset ->
                            dragOffset = with(density) { offset.toDp() }
                        },
                        onDragEnd = {
                            if (draggedIndex != null && targetSwapIndex != null) {
                                performSwap(draggedIndex!!, targetSwapIndex!!)
                            }
                            draggedIndex = null
                            dragOffset = 0.dp
                            targetSwapIndex = null
                        },
                        onSwap = { from, to ->
                            performSwap(from, to)
                        },
                        intermediateStopsCount = intermediateStops.size,
                        onTargetIndexChange = { idx ->
                            targetSwapIndex = idx
                        },
                        density = density,
                        compactPreview = isCompactPreview,
                        compactItemHeight = locationRowHeight,
                        showDragHandle = (isFromToFlow && totalLocations >= 2 && hasDestination) ||
                            (!isFromToFlow && totalLocations >= 3 && hasDestination),
                        reserveTrailingSpace = !isTwoLocations,
                        onFocusEmpty = {
                            mapViewModel.preparePinnedDestinationSearch(
                                request = SearchSheetRequest(
                                    returnSheet = Enums.SheetType.SHEET_NAVIGATION_INFO
                                )
                            )
                        },
                        onFocusNonEmpty = {
                            val pinnedDestinationQuery = if (
                                destinationDisplayText.trim().equals(myLocationLabel, ignoreCase = true)
                            ) {
                                ""
                            } else {
                                mapViewModel.destinationPopupText.value
                                    ?.takeIf { it.isNotBlank() }
                                    ?: destinationDisplayText
                            }
                            mapViewModel.preparePinnedDestinationSearch(
                                request = SearchSheetRequest(
                                    returnSheet = Enums.SheetType.SHEET_NAVIGATION_INFO,
                                    query = pinnedDestinationQuery,
                                    selectText = pinnedDestinationQuery.isNotBlank()
                                )
                            )
                        }
                    )
                }
            }

            if (isListVisible.value && addressInfoArrayList.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isLandscape()) {
                                Modifier.heightIn(max = 250.dp)
                            } else {
                                Modifier.heightIn(max = 400.dp)
                            }
                        )
                ) {
                    items(
                        items = addressInfoArrayList,
                        key = { it.hashCode() }
                    ) { addressInfo ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            val selectedMapPos = MapPos(addressInfo.boylam, addressInfo.enlem)
                                            if (checkIndexTextArea) {
                                                // Ara durak veya başlangıç için
                                                if (activeStopIndex == null) {
                                                    // Başlangıç noktası için
                                                    searchTextOrigin.value = addressInfo.adres.orEmpty()
                                                    onAddressSelected(addressInfo, true)
                                                    mapViewModel.startAdressType = selectedMapPos.toAppCoordinate()
                                                } else {
                                                    // Aktif ara durak için
                                                    val stopIndex = activeStopIndex!!
                                                    intermediateStops[stopIndex].value = addressInfo.adres.orEmpty()
                                                    while (mapViewModel.intermediateStopTitles.size <= stopIndex) {
                                                        mapViewModel.intermediateStopTitles.add("")
                                                    }
                                                    mapViewModel.intermediateStopTitles[stopIndex] = addressInfo.displayTitle()
                                                    // Ara durağın MapPos'unu sakla
                                                    if (stopIndex < mapViewModel.intermediateStopPositions.size) {
                                                        mapViewModel.intermediateStopPositions[stopIndex] = selectedMapPos.toAppCoordinate()
                                                    } else {
                                                        while (mapViewModel.intermediateStopPositions.size <= stopIndex) {
                                                            mapViewModel.intermediateStopPositions.add(MapPos(0.0, 0.0).toAppCoordinate())
                                                        }
                                                        mapViewModel.intermediateStopPositions[stopIndex] = selectedMapPos.toAppCoordinate()
                                                    }
                                                }
                                            } else {
                                                // Hedef için
                                                searchTextDestination.value = addressInfo.adres.orEmpty()
                                                onAddressSelected(addressInfo, false)
                                                mapViewModel.endAdressType = selectedMapPos.toAppCoordinate()

                                                // Hedef seçildikten sonra, mevcut hedefi ara durağa çevir ve yeni hedef alanı aç
                                                if (intermediateStops.size < 3) {
                                                    // Mevcut hedefi ara durak olarak ekle
                                                    val newStopIndex = intermediateStops.size
                                                    intermediateStops.add(mutableStateOf(addressInfo.adres.orEmpty()))
                                                    intermediateStopIndices.add(newStopIndex)
                                                    mapViewModel.intermediateStopPositions.add(selectedMapPos.toAppCoordinate())
                                                    mapViewModel.intermediateStopTitles.add(addressInfo.displayTitle())

                                                    // Hedefi temizle (yeni hedef için)
                                                    searchTextDestination.value = ""
                                                    mapViewModel.endAdressType = null
                                                    mapViewModel.endAddress.value = null
                                                }
                                            }
                                            // Başlangıç noktası varsa otomatik rota çiz
                                            if (mapViewModel.startAdressType != null) {
                                                drawRouteTranslation(mapSettingsViewModel.vehicleType.value)
                                                mapViewModel.isRouteDisplayed.value = true
                                            } else {
                                                // Başlangıç yoksa sadece marker'ları güncelle
                                                clearRouteAndUpdateMarkers(mapViewModel)
                                            }
                                            isListVisible.value = false
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                        }
                                .padding(vertical = 12.dp, horizontal = 16.dp)
                        ) {
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(
                                    painter = if (addressInfo.tip == "Location") {
                                        painterResource(id = R.drawable.location)
                                    } else {
                                        getPainterForTip(addressInfo.tip.orEmpty())
                                    },
                                    contentDescription = null,
                                    tint = if (addressInfo.tip == "Location") {
                                        mapSettingsViewModel.appColors.Primary500
                                    } else {
                                        Color.Unspecified
                                    },
                                    modifier = Modifier
                                        .size(20.dp)
                                        .padding(end = 8.dp)
                                )

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = addressInfo.adres ?: "",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 14.sp,
                                            color = if (addressInfo.tip == "Location") {
                                                mapSettingsViewModel.appColors.Primary500
                                            } else {
                                                Color.Gray
                                            },
                                            fontWeight = if (addressInfo.tip == "Location") {
                                                FontWeight.Bold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        )
                                    )

                                    if (addressInfo.tip != "Location" && (!addressInfo.il.isNullOrBlank() || !addressInfo.ilce.isNullOrBlank())) {
                                        Text(
                                            text = "${addressInfo.il}/${addressInfo.ilce?.takeIf { it.isNotBlank() } ?: stringResource(R.string.txt_center_bms)}",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            ),
                                            color = colorResource(R.color.primaryBlue)
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                                thickness = 0.5.dp,
                                color = Color.LightGray
                            )
                        }
                    }
                }
            }

            DisposableEffect(Unit) {
                onDispose { isListVisible.value = false }
            }
        }
    }


    @Composable
    fun ActionButtonRow(
        selectedIndex: Int,
        intermediateStops: SnapshotStateList<MutableState<String>>,
        intermediateStopIndices: SnapshotStateList<Int>,
        onSelectIndex: (Int) -> Unit
    ) {
        val timeLabels = listOf(
            mapViewModel.totalTime.value, // araç süresi
        )

        val icons = listOf(
            R.drawable.ic_car,
            R.drawable.ic_truck,
            R.drawable.ic_walk
        )
        val iconDescriptions = listOf(
            stringResource(R.string.txt_car),
            stringResource(R.string.txt_truck),
            stringResource(R.string.txt_pedestrian)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Araç tipi butonları
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                icons.forEachIndexed { index, icon ->
                    val isSelected = selectedIndex == index
                    recalculateIndex = selectedIndex

                    val bgColor = if (isSelected) {
                        mapSettingsViewModel.appColors.Primary500
                    } else {
                        mapSettingsViewModel.appColors.Neutral100
                    }

                    val contentColor = if (isSelected) {
                        Color.White
                    } else {
                        mapSettingsViewModel.appColors.Neutral600
                    }

                    Box(
                        modifier = Modifier
                            .clickable { onSelectIndex(index) }
                            .background(
                                color = bgColor,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(id = icon),
                                contentDescription = iconDescriptions[index],
                                tint = contentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            if (isSelected) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = mapViewModel.totalTime.value,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = contentColor
                                )
                            }
                        }
                    }
                }
            }

            val canAddMoreStops = intermediateStops.size < 3
            Box(
                modifier = Modifier
                    .clickable(enabled = canAddMoreStops) {
                        val newIndex = intermediateStops.size
                        mapViewModel.pendingIntermediateStopIndex.value = newIndex
                        mapViewModel.returnSheetAfterSearch.value = Enums.SheetType.SHEET_NAVIGATION_INFO
                        mapViewModel.shouldAutoFocusSearchBar.value = true
                        mapViewModel.selectSearchBarText.value = false
                        mapViewModel.cachedSearchBarText.value = mapViewModel.searchTextOrigin.value
                        mapViewModel.searchTextOrigin.value = ""
                        mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                    }
                    .background(
                        color = mapSettingsViewModel.appColors.Primary500.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_plus),
                        contentDescription = stringResource(R.string.txt_add_stop),
                        tint = if (canAddMoreStops) mapSettingsViewModel.appColors.Primary500 else mapSettingsViewModel.appColors.Neutral400,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.txt_add_stop),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (canAddMoreStops) mapSettingsViewModel.appColors.AccentForeground else mapSettingsViewModel.appColors.Neutral400
                    )
                }
            }
        }
    }


    private fun drawRouteTranslation(selectedIndexedValue: Int) {
        stopNavigationAndClearData(mapViewModel, false)
        mapSettingsViewModel.updateTranslation(selectedIndexedValue)

        val start = mapViewModel.startAdressType ?: return

        // Varış noktası belirleme: endAdressType varsa onu kullan, yoksa en son geçerli ara durağı kullan
        val end: MapPos
        val destinationText: String

        if (mapViewModel.endAdressType != null) {
            end = mapViewModel.endAdressType!!.toMapPos()
            destinationText = mapViewModel.searchTextDestination.value
        } else {
            // En son geçerli ara durağı bul
            val lastValidStopIndex = mapViewModel.intermediateStopPositions.indexOfLast { it.x != 0.0 || it.y != 0.0 }
            if (lastValidStopIndex == -1) return // Geçerli bir hedef yok

            end = mapViewModel.intermediateStopPositions[lastValidStopIndex].toMapPos()
            destinationText = "" // Ara durak text'i ayrı tutulduğu için boş bırakıyoruz

            // NOT: intermediateStopPositions'tan silme YAPMA!
            // getNavigationBundle içindeki filtreleme bitiş noktasıyla aynı koordinatı otomatik hariç tutuyor.
            // Silmek intermediateStops ile senkronizasyonu bozuyor.

            // Bitiş noktasını güncelle (marker gösterimi için)
            mapViewModel.endAdressType = end.toAppCoordinate()
        }

        mapViewModel.favoriteAlternativeState.value = 0
        startRoutingProcess(
            start = start.toMapPos(),
            end = end,
            searchTextOrigin = mapViewModel.searchTextOrigin.value,
            searchTextDestination = destinationText,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel
        )
        // Ara durak marker'larını güncelle
        updateIntermediateStopMarkers(mapViewModel)
    }

    @Composable
    private fun DraggableTextField(
        index: Int,
        value: String,
        isCompleted: Boolean = false,
        onValueChange: (String) -> Unit,
        placeholder: String,
        textColor: Color,
        trailingIcon: @Composable () -> Unit,
        draggedIndex: Int?,
        dragOffset: androidx.compose.ui.unit.Dp,
        targetSwapIndex: Int?,
        onDragStart: (Int) -> Unit,
        onDrag: (Float) -> Unit,
        onDragEnd: () -> Unit,
        onSwap: (Int, Int) -> Unit,
        intermediateStopsCount: Int,
        onTargetIndexChange: (Int?) -> Unit,
        density: androidx.compose.ui.unit.Density,
        onFocusEmpty: (() -> Unit)? = null,
        onFocusNonEmpty: (() -> Unit)? = null,
        readOnly: Boolean = false,
        showDragHandle: Boolean,
        reserveTrailingSpace: Boolean = true,
        compactPreview: Boolean = false,
        compactItemHeight: androidx.compose.ui.unit.Dp = 38.dp
    ) {
        val isDragging = draggedIndex == index
        val itemHeight = if (compactPreview) compactItemHeight else 48.dp
        val itemSpacing = if (compactPreview) 1.dp else 8.dp
        val totalItemHeight = with(density) { itemHeight.toPx() + itemSpacing.toPx() }
        var dragStartY by remember { mutableStateOf(0f) }
        var accumulatedDragY by remember { mutableStateOf(0f) }
        val context = LocalContext.current
        var lastTargetIndex by remember { mutableStateOf<Int?>(null) }
        val colorScheme = MaterialTheme.colorScheme
        val isDark = mapSettingsViewModel.isDarkMode
        
        // Görsel pozisyon hesaplama: sürükleme sırasında öğelerin kayması
        val calculatedVisualOffset = remember(draggedIndex, targetSwapIndex, index, intermediateStopsCount, itemHeight, itemSpacing) {
            if (draggedIndex == null || targetSwapIndex == null) {
                0.dp
            } else {
                val allIndices = listOf(-1) + (0 until intermediateStopsCount).toList() + listOf(-2)
                val draggedPos = allIndices.indexOf(draggedIndex)
                val targetPos = allIndices.indexOf(targetSwapIndex)
                val currentPos = allIndices.indexOf(index)
                
                if (currentPos == -1 || draggedPos == -1 || targetPos == -1) {
                    0.dp
                } else if (isDragging) {
                    0.dp
                } else if (draggedPos == targetPos) {
                    // Sürüklenen öğe kendi pozisyonuna geri dönüyorsa, tüm offset'leri sıfırla
                    0.dp
                } else {
                    when {
                        draggedPos < targetPos -> {
                            // Aşağı doğru sürükleniyor: draggedPos ile targetPos arasındaki item'lar (targetPos DAHİL) yukarı kaymalı
                            if (currentPos > draggedPos && currentPos <= targetPos) {
                                -(itemHeight + itemSpacing)
                            } else {
                                0.dp
                            }
                        }
                        draggedPos > targetPos -> {
                            // Yukarı doğru sürükleniyor: targetPos ile draggedPos arasındaki item'lar (targetPos DAHİL) aşağı kaymalı
                            if (currentPos >= targetPos && currentPos < draggedPos) {
                                itemHeight + itemSpacing
                            } else {
                                0.dp
                            }
                        }
                        else -> 0.dp
                    }
                }
            }
        }
        
        val visualOffset by animateDpAsState(
            targetValue = calculatedVisualOffset,
            animationSpec = tween(durationMillis = 300, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            label = "visualOffset"
        )
        
        fun performHapticFeedback() {
            try {
                val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vibratorManager?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                
                if (vibrator != null) {
                    val hasVibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        vibrator.hasVibrator()
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.hasVibrator()
                    }
                    
                    if (hasVibrator) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            vibrator.vibrate(VibrationEffect.createOneShot(15, VibrationEffect.DEFAULT_AMPLITUDE))
                        } else {
                            @Suppress("DEPRECATION")
                            vibrator.vibrate(15)
                        }
                    }
                }
            } catch (e: Exception) {
                // Haptic feedback desteklenmiyorsa sessizce geç
            }
        }
        
        val finalOffset = if (isDragging) {
            dragOffset
        } else {
            visualOffset
        }
        
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .offset(y = finalOffset)
                .then(
                    if (isDragging) {
                        Modifier
                            .background(
                                if (isDark) colorScheme.primaryContainer.copy(alpha = 0.3f) else Color(0xFFE3F2FD).copy(alpha = 0.3f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(vertical = 2.dp)
                    } else if (visualOffset != 0.dp) {
                        Modifier
                            .background(
                                if (isDark) colorScheme.surfaceContainer.copy(alpha = 0.5f) else Color(0xFFF5F5F5).copy(alpha = 0.5f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(vertical = 2.dp)
                    } else if (isCompleted) {
                        Modifier
                            .background(
                                Color(0xFFE8F5E8), // Açık yeşil arka plan
                                RoundedCornerShape(12.dp)
                            )
                            .padding(vertical = 2.dp)
                    } else {
                        Modifier
                    }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Tamamlanmış ara durak için check icon'u
            if (isCompleted) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = stringResource(R.string.txt_completed),
                    tint = Color(0xFF4CAF50), // Yeşil renk
                    modifier = Modifier
                        .size(20.dp)
                        .padding(start = 8.dp)
                )
            }

            val focusModifier = Modifier.onFocusChanged { focusState ->
                if (focusState.isFocused && !readOnly) {
                    if (value.isBlank()) {
                        onFocusEmpty?.invoke()
                    } else {
                        onFocusNonEmpty?.invoke()
                    }
                }
            }

            if (compactPreview) {
                val compactTextStyle = TextStyle(
                    fontSize = if (itemHeight <= 32.dp) 12.sp else 13.sp,
                    lineHeight = if (itemHeight <= 32.dp) 15.sp else 16.sp,
                    fontWeight = if (readOnly) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (readOnly) mapSettingsViewModel.appColors.Green500 else textColor,
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                )
                BasicTextField(
                    value = value,
                    onValueChange = if (readOnly) { _ -> } else onValueChange,
                    singleLine = true,
                    readOnly = readOnly,
                    enabled = !readOnly,
                    textStyle = compactTextStyle,
                    cursorBrush = SolidColor(if (isDark) colorScheme.onSurface else Color.Black),
                    modifier = Modifier
                        .weight(1f)
                        .height(itemHeight)
                        .then(focusModifier),
                    decorationBox = { innerTextField ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(itemHeight)
                                .padding(start = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (value.isBlank()) {
                                    Text(
                                        text = placeholder,
                                        fontSize = if (itemHeight <= 32.dp) 12.sp else 13.sp,
                                        lineHeight = if (itemHeight <= 32.dp) 15.sp else 16.sp,
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        style = TextStyle(
                                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                                        )
                                    )
                                }
                                innerTextField()
                            }
                            Box(
                                modifier = Modifier.size(if (itemHeight <= 32.dp) 24.dp else 28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                trailingIcon()
                            }
                        }
                    }
                )
            } else {
                OutlinedTextField(
                    value = value,
                    onValueChange = if (readOnly) { _ -> } else onValueChange,
                    placeholder = {
                        Text(
                            text = placeholder,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    },
                    shape = RoundedCornerShape(96.dp),
                    singleLine = true,
                    readOnly = readOnly,
                    enabled = !readOnly,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        cursorColor = if (isDark) colorScheme.onSurface else Color.Black,
                        focusedIndicatorColor = if (isDragging) colorScheme.primary else mapSettingsViewModel.appColors.Primary500,
                        unfocusedTextColor = if (isCompleted) Color(0xFF4CAF50) else textColor,
                        disabledTextColor = mapSettingsViewModel.appColors.Green500,
                        unfocusedIndicatorColor = if (isDragging) colorScheme.primary else mapSettingsViewModel.appColors.Primary500,
                        disabledIndicatorColor = mapSettingsViewModel.appColors.Green500,
                        focusedPlaceholderColor = colorScheme.onSurfaceVariant,
                        unfocusedPlaceholderColor = colorScheme.onSurfaceVariant,
                        disabledPlaceholderColor = colorScheme.onSurfaceVariant,
                    ),
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = if (readOnly) FontWeight.SemiBold else if (isDragging) FontWeight.Bold else FontWeight.Medium,
                        color = if (readOnly) mapSettingsViewModel.appColors.Green500 else textColor,
                        letterSpacing = 0.5.sp
                    ),
                    trailingIcon = trailingIcon,
                    modifier = Modifier
                        .weight(1f)
                        .height(itemHeight)
                        .then(focusModifier)
                )
            }

            val showTrailingArea = showDragHandle || reserveTrailingSpace
            if (showTrailingArea) {
                Spacer(modifier = Modifier.width(8.dp))
            }

            if (showDragHandle) {

                Box(
                    modifier = Modifier
                        .width(40.dp)
                        .height(itemHeight)
                        .pointerInput(index, intermediateStopsCount) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { offset ->
                                    dragStartY = offset.y
                                    accumulatedDragY = 0f
                                    lastTargetIndex = null
                                    performHapticFeedback()
                                    onDragStart(index)
                                },
                                onDrag = { change, dragAmount ->
                                    accumulatedDragY += dragAmount.y
                                    val relativeY = accumulatedDragY
                                    val targetIndex = this@BottomSheetNavigationPreview.findTargetIndex(
                                        relativeY = relativeY,
                                        draggedIndex = index,
                                        intermediateStopsCount = intermediateStopsCount,
                                        totalItemHeight = totalItemHeight
                                    )
                                    onDrag(relativeY)

                                    if (targetIndex != null && targetIndex != lastTargetIndex) {
                                        performHapticFeedback()
                                        lastTargetIndex = targetIndex
                                    }

                                    onTargetIndexChange(targetIndex)
                                },
                                onDragEnd = {
                                    accumulatedDragY = 0f
                                    lastTargetIndex = null
                                    performHapticFeedback()
                                    onDragEnd()
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .background(
                                if (isDragging) colorScheme.primaryContainer.copy(alpha = 0.15f) else Color.Transparent,
                                RoundedCornerShape(8.dp)
                            )
                            .border(
                                width = if (isDragging) 1.5.dp else 0.dp,
                                color = if (isDragging) colorScheme.primary else Color.Transparent,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .width(20.dp)
                                    .height(3.dp)
                                    .background(
                                        if (isDragging) colorScheme.primary else (if (isDark) colorScheme.onSurfaceVariant else Color(0xFF737373)),
                                        RoundedCornerShape(1.5.dp)
                                    )
                            )
                        }
                    }
                }
            } else if (reserveTrailingSpace) {
                // Başlangıç noktası için aynı genişlikte boş alan (hizalama için)
                Spacer(modifier = Modifier.width(40.dp))
            }
        }
    }

    fun findTargetIndex(
        relativeY: Float,
        draggedIndex: Int,
        intermediateStopsCount: Int,
        totalItemHeight: Float
    ): Int? {
        val indices = listOf(-1) + (0 until intermediateStopsCount).toList() + listOf(-2)
        
        val draggedPos = indices.indexOf(draggedIndex)
        if (draggedPos == -1) return null
        
        // relativeY pozitifse aşağı, negatifse yukarı sürükleniyor
        // Kendi pozisyonuna çok yakınsa null döndür (swap yapma)
        if (kotlin.math.abs(relativeY) < totalItemHeight / 4) {
            return null
        }
        
        // Kaç item yukarı veya aşağı gittiğini hesapla
        // relativeY'yi totalItemHeight'e bölerek item sayısını bul
        // Bir item'ın yarısından fazla gidildiyse o item'ın pozisyonuna geç
        val itemOffsetFloat = relativeY / totalItemHeight
        val itemOffset = when {
            itemOffsetFloat > 0 -> {
                // Aşağı doğru: pozitif değerleri yukarı yuvarla (0.5'ten fazla ise bir sonraki item'a geç)
                (itemOffsetFloat + 0.5f).toInt()
            }
            itemOffsetFloat < 0 -> {
                // Yukarı doğru: negatif değerleri aşağı yuvarla (-0.5'ten az ise bir önceki item'a geç)
                (itemOffsetFloat - 0.5f).toInt()
            }
            else -> 0
        }
        
        // Hedef pozisyonu hesapla
        val targetPos = (draggedPos + itemOffset).coerceIn(0, indices.size - 1)
        
        if (targetPos >= 0 && targetPos < indices.size) {
            val targetIdx = indices[targetPos]
            if (targetIdx == -1 && !mapViewModel.isFromToFlowActive.value) return null

            // Kendi pozisyonuna geri dönüyorsa null döndür (swap yapma)
            return if (targetIdx != draggedIndex) targetIdx else null
        }

        return null
    }

}
