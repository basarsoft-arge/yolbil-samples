package com.basarsoft.connectedyolbil.screens.map.components

// Harita ekranında tekrar kullanılan temel map kontrol composable'larını toplar.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.LocalPolice
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import com.basarsoft.connectedyolbil.screens.map.support.parseDistanceToMeters
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import java.util.Locale
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.screens.map.offline.OfflineRoutingDownloadService
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.toMapPos
import com.basarsoft.connectedyolbil.screens.map.navigation.getIconForDirection
import com.basarsoft.connectedyolbil.screens.map.navigation.getDirectionText
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.screens.map.support.ConverterUtils
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.viewmodel.LocationAndInternetViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.IntermediateStopStatusItem
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.ui.MapView
import kotlinx.coroutines.launch
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow


@SuppressLint("UseOfNonLambdaOffsetOverload")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ButtonLayout(
    buttonOffsetY: Dp,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    if (!mapViewModel.isRouting.value) {
        val colors = mapSettingsViewModel.appColors
        val context = LocalContext.current
        val iconSize = 20.dp
        val configuration = LocalConfiguration.current
        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val bottomPadding = if (isLandscape) 10.dp else 225.dp


        // Sag ustteki "2D/3B" pili kaldirildi: ayni isi katman sayfasindaki
        // "Yukseltilmis bina" anahtari yapiyor (MapLayersSheet.kt). Ayni ayarin iki
        // yerden acilip kapanmasi tutarsizlik uretiyordu.

        // SAĞ ALTA HİZALI + / - / GPS BUTONLARI
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 15.dp, bottom = bottomPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.BottomEnd
        ) {
            Column(
                modifier = if (isLandscape) Modifier.width(300.dp) else Modifier, // sadece yatayda sabit genişlik
                verticalArrangement = Arrangement.spacedBy(11.dp),
                horizontalAlignment = Alignment.End
            ) {



                CustomMapButton(
                    onClick = { mapViewModel.runtime.mapView?.zoom(+1f, 0.3f) }) {
                    Icon(
                        painter = painterResource(id = R.drawable.add),
                        contentDescription = stringResource(R.string.txt_zoom_in),
                        tint = colors.ControlForeground,
                        modifier = Modifier.size(iconSize)
                    )
                }
                CustomMapButton(
                    onClick = { mapViewModel.runtime.mapView?.zoom(-1f, 0.3f) }) {
                    Icon(
                        painter = painterResource(id = R.drawable.minus),
                        contentDescription = stringResource(R.string.txt_zoom_out),
                        tint = colors.ControlForeground,
                        modifier = Modifier.size(iconSize)
                    )
                }
                CustomMapButton(
                    onClick = { goToLocation(mapViewModel) },
                    backgroundColor = colors.ControlSurface
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.location),
                        contentDescription = stringResource(R.string.txt_go_to_location),
                        tint = colors.ControlForeground,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }

        // SOL ALTTAKİ TEK BUTON (YATAYDA SABİT KALIR)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 15.dp, bottom = bottomPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.BottomStart
        ) {
            CustomMapButton(
                onClick = { mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_ADDRESS) },
                backgroundColor = colors.ControlSurface
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.route),
                    contentDescription = stringResource(R.string.txt_search_address),
                    tint = colors.ControlForeground,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

@Composable
fun CustomMapButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = 3.dp,
        color = backgroundColor,
        modifier = Modifier
            .size(46.dp)
            .clickable { onClick() }) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}


//@Composable
//@Preview(showBackground = true)
//fun PreviewNavigationInfoCard() {
//    MaterialTheme {
//        NavigationInfoCard(
//            manifestText = "D100 Karayolu", direction = "Kuzeye Git", distance = "12 km"
//        )
//    }
//}



@Composable
fun SegmentedControl(
    selectedIndex: Int, onSelect: (Int) -> Unit, mapSettingsViewModel: MapSettingsViewModel
) {
    Box(
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center) // Row'u dikey ve yatayda ortalar
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(mapSettingsViewModel.appColors.Neutral50)

        ) {
            listOf(
                stringResource(R.string.txt_favorites), stringResource(R.string.txt_history)
            ).forEachIndexed { index, label ->
                Button(
                    onClick = { onSelect(index) },
                    modifier = Modifier
                        .weight(1f)
                        .padding(4.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedIndex == index) mapSettingsViewModel.appColors.Primary500 else Color.Transparent
                    ),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(
                        text = label, color = if (selectedIndex == index) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@SuppressLint("UnrememberedMutableState")
@Composable
fun IsRouting(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    mainActivity: MainActivity
) {
    Box(modifier = Modifier.fillMaxWidth()) {
        if (!mapViewModel.isRouting.value && mapViewModel.currentSheet.value != Enums.SheetType.SHEET_SELECT_ADDRESS) {
            SearchBar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .wrapContentHeight()
                    .padding(10.dp),
                onTextChange = { newText ->
                    mapViewModel.updateIsListVisibleState(
                        updateListVisibility(newText, mapViewModel.isListVisible)
                    )
                },
                onAddressSelected = { address ->
                    mapViewModel.runtime.mapView?.let {
                        handleAddressSelection(
                            address = address,
                            mapView = it,
                            favoriteMarker = mapViewModel.runtime.favoriteMarker,
                            mapViewModel,
                            mapSettingsViewModel,
                            onAddressSelectedCallback = {})
                    }
                },
                isListVisible = mapViewModel.isListVisible,
                addressInfoArrayList = mapViewModel.addressInfoArrayList,
                setAddressData = ::setAddressData,
                mainActivity = mainActivity,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                onSearchBarFocused = null,
                showSettingsButton = true
            )
        }
    }
}

@Composable
fun IsRouteFromPoi(
    mapView: MapView, mapViewModel: MapViewModel, mapSettingsViewModel: MapSettingsViewModel
) {
    if (mapViewModel.isRoutePoi.value) {//Poiden adres çizilmesi için
        mapViewModel.updateRoutingState(true)
        mapViewModel.updateLoadingState(true)

        startRoute(
            mapViewModel.startPoi!!.toMapPos(),
            mapViewModel.endPoi!!.toMapPos(),
            mapView,
            mapViewModel,
            mapSettingsViewModel
        ) { result ->
            result?.let {
                mapViewModel.updateSearchTextOrigin(MyApplication.instance.getString(R.string.txt_my_location))
                mapViewModel.updateSearchTextDestination(mapViewModel.selectedPoiName.value)
                mapViewModel.startAdressType = mapViewModel.startPoi
                mapViewModel.endAdressType = mapViewModel.endPoi
                mapViewModel.updateStartAddress(null)
                mapViewModel.updateEndAddress(null)
                mapViewModel.runtime.navigationResult = result
                val navigationInfo = ConverterUtils.navigationConverter(result, mapSettingsViewModel)

                navigationInfo.time?.let { time -> mapViewModel.updateTotalTime(time) }
                navigationInfo.distance?.let { distance -> mapViewModel.updateTotalDistance(distance) }
                navigationInfo.arrivalTime?.let { arrivalTime ->
                    mapViewModel.updateArrivalTime(
                        arrivalTime
                    )
                }
                val sdkFuelUsed = result.getFuelUsed()
                if (sdkFuelUsed > 0.0) {
                    mapViewModel.totalFuelConsumption.value = String.format("%.1f L", sdkFuelUsed)
                    mapViewModel.fuelTypeStr.value = when(mapSettingsViewModel.fuelType.value) { 0 -> "Dizel"; 1 -> "Benzin"; 2 -> "LPG"; else -> "" }
                } else {
                    mapViewModel.totalFuelConsumption.value = ""
                    mapViewModel.fuelTypeStr.value = ""
                }
            }
        }
        mapViewModel.updateIsRoutePoi(false)
    }

}


@Composable
fun ZeroPaddingDragHandle(mapSettingsViewModel: MapSettingsViewModel) {
    Box(
        modifier = Modifier
            .height(4.dp)
            .width(32.dp)
            .background(
                color = mapSettingsViewModel.appColors.Neutral950,
                shape = RoundedCornerShape(2.dp)
            )
    )
}
