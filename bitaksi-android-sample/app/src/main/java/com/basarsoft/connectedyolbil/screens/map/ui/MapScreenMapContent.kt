package com.basarsoft.connectedyolbil.screens.map.ui

// Harita view içeriğini ve üstüne binen temel kontrol katmanlarını üretir.

import android.util.Log
import com.basarsoft.connectedyolbil.screens.map.enforcement.mapCalloutReference
import android.widget.Toast
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.auth.GatewayAuthConfigurator
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.PhoneMapRenderGate
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.screens.arnavigation.ARNavigationScreen
import com.basarsoft.connectedyolbil.screens.map.snapLocationSourceProxy
import com.basarsoft.connectedyolbil.screens.map.components.ButtonLayout
import com.basarsoft.connectedyolbil.screens.map.components.IndoorBuildingControls
import com.basarsoft.connectedyolbil.screens.map.components.IsRouteFromPoi
import com.basarsoft.connectedyolbil.screens.map.components.IsRoutingStarted
import com.basarsoft.connectedyolbil.screens.map.components.NavigationInfoBar
import com.basarsoft.connectedyolbil.screens.map.components.NavigationProgressLine
import com.basarsoft.connectedyolbil.screens.map.components.OfflineDownloadScreen
import com.basarsoft.connectedyolbil.screens.map.components.SetLocation
import com.basarsoft.connectedyolbil.screens.map.logic.attachTrafficLayer
import com.basarsoft.connectedyolbil.screens.map.logic.confirmMultiSelection
import com.basarsoft.connectedyolbil.screens.map.logic.detachTrafficLayer
import com.basarsoft.connectedyolbil.screens.map.logic.initMap
import com.basarsoft.connectedyolbil.screens.map.logic.startRoutingProcess
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.basarsoft.yolbil.layers.Layer
import com.basarsoft.connectedyolbil.viewmodel.LocationAndInternetViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.ScreenPos
import com.basarsoft.yolbil.ui.MapView
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MapViewportContent(
    activity: MainActivity,
    mapViewModel: MapViewModel,
    locationViewModel: LocationAndInternetViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    developerMode: Boolean,
    activeMeasureMode: Enums.MeasureMode,
    /** Street View panoraması açıkken harita üstündeki kontroller gizlenir. */
    hideMapControls: Boolean = false
) {
    val runtime = mapRuntimeController
    val mapBottomInWindowPx = remember { mutableFloatStateOf(0f) }
    if (mapViewModel.isRoutingStarted.value && mapViewModel.changeArNavigation.value && developerMode && !mapSettingsViewModel.developerVideoMode) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
        ) {
            ARNavigationScreen(mapViewModel = mapViewModel, mapSettingsViewModel)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val mapView = rememberMapView(activity, context, mapViewModel, mapSettingsViewModel)

        LaunchedEffect(
            mapViewModel.isMapViewInitialized.value,
            mapViewModel.pendingMeasureMode.value,
            activeMeasureMode
        ) {
            if (!mapViewModel.isMapViewInitialized.value) return@LaunchedEffect

            val pending = mapViewModel.pendingMeasureMode.value
            if (pending != Enums.MeasureMode.NONE) {
                mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                mapViewModel.activateMeasure(pending)
                return@LaunchedEffect
            }

            if (activeMeasureMode != Enums.MeasureMode.NONE && runtime.measureTool == null) {
                mapViewModel.activateMeasure(activeMeasureMode)
            }
        }

        // Radar/corridor info cards are drawn by the SDK: keep them in the app theme.
        val darkTheme = mapSettingsViewModel.isDarkMode
        LaunchedEffect(darkTheme) {
            com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementController.applyTheme(darkTheme)
        }
        LaunchedEffect(mapViewModel.isMapViewInitialized.value, mapSettingsViewModel.liveTraffic.value) {
            if (!mapViewModel.isMapViewInitialized.value) return@LaunchedEffect
            if (mapSettingsViewModel.liveTraffic.value) {
                attachTrafficLayer(context, mapViewModel)
            } else {
                detachTrafficLayer(mapViewModel)
            }
        }

        LaunchedEffect(mapViewModel.isMapViewInitialized.value) {
            if (!mapViewModel.isMapViewInitialized.value) return@LaunchedEffect
            processPendingDeepLink(context, mapViewModel, mapSettingsViewModel)
        }

        LaunchedEffect(mapViewModel.isMapViewInitialized.value, mapViewModel.isMultiSelectionMode.value) {
            if (!mapViewModel.isMapViewInitialized.value) return@LaunchedEffect
            val phoneMapView = runtime.mapView ?: return@LaunchedEffect

            if (mapViewModel.isMultiSelectionMode.value) {
                if (mapViewModel.currentSheet.value != Enums.SheetType.NONE) {
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                }
                runtime.poiVectorLayerMarker?.let { phoneMapView.layers.remove(it) }
                runtime.poiBalloonPopupVectorLayerMarker?.let { phoneMapView.layers.remove(it) }
            } else {
                runtime.poiVectorLayerMarker?.let { layer ->
                    if (!phoneMapView.hasLayer(layer)) {
                        phoneMapView.layers.add(layer)
                    }
                }
                runtime.poiBalloonPopupVectorLayerMarker?.let { layer ->
                    if (!phoneMapView.hasLayer(layer)) {
                        phoneMapView.layers.add(layer)
                    }
                }
            }
        }

        AndroidView(
            factory = { mapView },
            modifier = Modifier
                .fillMaxSize()
                .mapCalloutReference()
                .onGloballyPositioned { coordinates ->
                    val bottom =
                        coordinates.positionInWindow().y + coordinates.size.height
                    if (mapBottomInWindowPx.floatValue != bottom) {
                        mapBottomInWindowPx.floatValue = bottom
                    }
                }
        )

        IndoorBuildingControls(
            mapView = mapView,
            mapViewModel = mapViewModel
        )

        MeasureOverlay(
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel
        )

        OfflineModeBadge(
            isOfflineEnabled = mapViewModel.isOfflineModeActive.value,
            mapSettingsViewModel = mapSettingsViewModel
        )

        if (mapViewModel.isSelectingFavoriteLocation.value) {
            mapViewModel.openFavoriteSelectionSheet()
        }

        if (mapViewModel.isMapViewInitialized.value && !mapViewModel.isRoutingStarted.value) {
            if (!mapViewModel.isOnlyMapVisible.value) {
                mapView.options?.setRotatable(true)
                if (mapViewModel.isMultiSelectionMode.value) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 56.dp)
                            .navigationBarsPadding(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Surface(
                            color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(percent = 50),
                            shadowElevation = 8.dp,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                androidx.compose.material3.Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = mapSettingsViewModel.appColors.AccentForeground,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(id = R.string.travel_plan_long_press_hint),
                                    fontSize = 13.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                } else if (!hideMapControls
                    && !mapViewModel.isTspCalculating.value
                    && !mapViewModel.isLoading.value
                ) {
                    SetLocation(locationViewModel, mapViewModel)
                    ButtonLayout(mapViewModel.buttonOffsetY.value, mapViewModel, mapSettingsViewModel)
                    IsRouteFromPoi(runtime.mapView!!, mapViewModel, mapSettingsViewModel)
                }
                MultiSelectionControls(mapViewModel, mapSettingsViewModel)
            } else {
                OfflineDownloadScreen(mapViewModel, activity)
                runtime.mapView?.apply {
                    options.isRotatable = false
                    setRotation(0.0f)
                }
            }
        }

        if (mapViewModel.isRoutingStarted.value) {
            RoutingOverlay(
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                mapView = mapView,
                mapBottomInWindowPx = mapBottomInWindowPx.floatValue
            )
        }
    }
}

private fun com.basarsoft.yolbil.ui.MapView.hasLayer(layer: Layer): Boolean {
    for (index in 0 until layers.count()) {
        if (layers.get(index) == layer) {
            return true
        }
    }
    return false
}

@Composable
private fun rememberMapView(
    activity: MainActivity,
    context: android.content.Context,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
): MapView {
    return remember {
        if (mapRuntimeController.mapView == null) {
            MapView(context).also {
                GatewayAuthConfigurator.configure()
                mapRuntimeController.mapView = it
                mapRuntimeController.initialize(activity, it, mapViewModel)
                mapViewModel.initialize(activity)
                mapViewModel.updateMapViewInitialized(true)
                initMap(it, activity, mapViewModel, mapSettingsViewModel)
            }
        } else {
            ensureDetachedFromParent(mapRuntimeController.mapView!!)
        }
        PhoneMapRenderGate.bind(mapRuntimeController.mapView!!)
        mapRuntimeController.mapView!!
    }
}

private suspend fun processPendingDeepLink(
    context: android.content.Context,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    var ready = false
    repeat(30) {
        try {
            MapPos(0.0, 0.0)
            ready = true
            return@repeat
        } catch (_: UnsatisfiedLinkError) {
            delay(100)
        }
    }
    if (!ready) return

    AppSession.consumePendingDeepLink()?.let { (lat, lon, title) ->
        val end = MapPos(lon, lat)
        var start = AppSession.getLastKnowLocation() ?: snapLocationSourceProxy?.lastLocation?.coordinate

        if (start == null) {
            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
            fusedClient.getCurrentLocation(
                com.google.android.gms.location.Priority.PRIORITY_HIGH_ACCURACY,
                null
            ).addOnSuccessListener { loc ->
                if (loc != null) {
                    val resolvedStart = MapPos(loc.longitude, loc.latitude)
                    AppSession.setLastKnowLocation(resolvedStart)
                    val yolbilLoc = com.basarsoft.yolbil.location.Location().apply {
                        coordinate = resolvedStart
                    }
                    snapLocationSourceProxy?.updateLocation(yolbilLoc)
                    startRouteFromDeepLink(
                        context = context,
                        start = resolvedStart,
                        end = end,
                        title = title,
                        mapViewModel = mapViewModel,
                        mapSettingsViewModel = mapSettingsViewModel
                    )
                } else {
                    Log.e("Routing", "Konum servisi boş döndü")
                    Toast.makeText(context, context.getString(R.string.txt_location_not_available), Toast.LENGTH_SHORT).show()
                }
            }
            return@let
        }

        if (start!!.x == end.x && start!!.y == end.y) {
            Log.e("Routing", "Başlangıç ve hedef aynı -> rota çizilemedi")
            Toast.makeText(context, context.getString(R.string.error_routing_same_points), Toast.LENGTH_SHORT).show()
            return@let
        }

        startRouteFromDeepLink(
            context = context,
            start = start!!,
            end = end,
            title = title,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel
        )
    }
}

private fun startRouteFromDeepLink(
    context: android.content.Context,
    start: MapPos,
    end: MapPos,
    title: String?,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    mapViewModel.updateSearchTextOrigin(context.getString(R.string.txt_my_location))
    mapViewModel.updateSearchTextDestination(title ?: context.getString(R.string.txt_destination))
    startRoutingProcess(
        start = start,
        end = end,
        searchTextOrigin = mapViewModel.searchTextOrigin.value,
        searchTextDestination = mapViewModel.searchTextDestination.value,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel
    )
}

@Composable
private fun BoxScope.OfflineModeBadge(
    isOfflineEnabled: Boolean,
    mapSettingsViewModel: MapSettingsViewModel
) {
    if (!isOfflineEnabled) return

    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 22.dp, top = 42.dp)
            .navigationBarsPadding()
    ) {
        Surface(
            shape = androidx.compose.foundation.shape.CircleShape,
            color = mapSettingsViewModel.appColors.Primary500,
            shadowElevation = 0.dp,
            modifier = Modifier.size(34.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Icon(
                    painter = painterResource(id = R.drawable.wifi_off_),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun BoxScope.MultiSelectionControls(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val gatewaySearchService = remember(context) { GatewaySearchService(context) }
    if (mapViewModel.isMultiSelectionMode.value) {
        val hasPoints = mapViewModel.pendingMultiSelectionPoints.isNotEmpty()

        Button(
            onClick = {
                val points = mapViewModel.pendingMultiSelectionPoints.toList()
                if (points.isEmpty()) return@Button

                coroutineScope.launch {
                    points.forEachIndexed { index, mapPos ->
                        val reverse = gatewaySearchService.reverseGeocode(
                            longitude = mapPos.x,
                            latitude = mapPos.y,
                            withGeometry = true,
                            bufferMeters = 200.0
                        )?.item?.copy()

                        val fallbackLabel = context.getString(
                            R.string.travel_plan_picked_point_numbered,
                            mapViewModel.routeCreatePoints.size + 1
                        )
                        val addressInfo = (reverse ?: com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo()).apply {
                            adres = adres
                                ?.takeIf { it.isNotBlank() }
                                ?: listOfNotNull(poiadi, Yol_Adi, Mahalle_Adi, Ilce_Adi, Il_Adi)
                                    .joinToString(" ")
                                    .trim()
                                    .ifBlank { fallbackLabel }
                            enlem = mapPos.y
                            boylam = mapPos.x
                            il = Il_Adi ?: il
                            ilce = Ilce_Adi ?: ilce
                            mahalle = Mahalle_Adi ?: mahalle
                        }
                        mapViewModel.addRouteCreatePoint(addressInfo)
                    }

                    mapViewModel.isMultiSelectionMode.value = false
                    mapViewModel.clearMultiSelectionPoints()
                    mapRuntimeController.vectorDataSourceMarker?.clear()
                    mapRuntimeController.balloonPopupDataSource?.clear()

                    mapViewModel.isRouteCreateMode.value = true
                    mapViewModel.shouldAutoFocusSearchBar.value = true
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                }
            },
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 24.dp)
                .size(48.dp),
            shape = RoundedCornerShape(percent = 50), // Tam yuvarlak
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(containerColor = mapSettingsViewModel.appColors.Neutral800)
        ) {
            androidx.compose.material3.Icon(
                imageVector = Icons.Default.Search,
                contentDescription = stringResource(id = R.string.travel_plan_search_by_address),
                modifier = Modifier.size(24.dp),
                tint = Color.White
            )
        }

        //Alt Kısım
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!hasPoints) {
                //Nokta Seçilmemişse: Sadece Geniş İptal Butonu
                Button(
                    onClick = {
                        mapViewModel.isMultiSelectionMode.value = false
                        mapViewModel.clearMultiSelectionPoints()
                        mapRuntimeController.vectorDataSourceMarker?.clear()
                        mapRuntimeController.balloonPopupDataSource?.clear()
                        if (mapViewModel.isRouteCreateMode.value) {
                            mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                        } else {
                            mapViewModel.clearRouteCreatePoints()
                            mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Gray)
                ) {
                    Text(
                        text = stringResource(id = R.string.txt_cancel),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                // Nokta Seçilmişse: 3'lü Yan Yana Akış
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // İptal Butonu
                    Button(
                        onClick = {
                            mapViewModel.isMultiSelectionMode.value = false
                            mapViewModel.clearMultiSelectionPoints()
                            mapRuntimeController.vectorDataSourceMarker?.clear()
                            mapRuntimeController.balloonPopupDataSource?.clear()
                            if (mapViewModel.isRouteCreateMode.value) {
                                mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                            } else {
                                mapViewModel.clearRouteCreatePoints()
                                mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                            }
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp), 
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Gray)
                    ) {
                        Text(
                            text = stringResource(id = R.string.txt_cancel),
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }

                    // Temizle Butonu
                    Button(
                        onClick = {
                            mapViewModel.clearMultiSelectionPoints()
                            mapRuntimeController.vectorDataSourceMarker?.clear()
                            mapRuntimeController.balloonPopupDataSource?.clear()
                        },
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Red.copy(alpha = 0.8f))
                    ) {
                        Text(
                            text = stringResource(id = R.string.travel_plan_clear),
                            color = Color.White,
                            fontSize = 13.sp
                        )
                    }

                    // Onayla Butonu
                    Button(
                        onClick = { com.basarsoft.connectedyolbil.screens.map.logic.confirmMultiSelection(mapViewModel, mapSettingsViewModel) },
                        enabled = true,
                        modifier = Modifier.weight(1f).height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = mapSettingsViewModel.appColors.Primary500)
                    ) {
                        Text(
                            text = stringResource(id = R.string.travel_plan_confirm_count, mapViewModel.pendingMultiSelectionPoints.size),
                            color = Color.White,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RoutingOverlay(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    mapView: MapView,
    mapBottomInWindowPx: Float
) {
    val bottomBarTopInWindowPx = remember { mutableFloatStateOf(0f) }
    val landscapeNavigation = isLandscape()
    val headingdistance: Double = if (landscapeNavigation) 25.0 else 40.0
    val snap = mapRuntimeController.navigationUsage?.snapLocationSourceProxy
    val w = mapView.width
    val h = mapView.height
    if (snap != null && w > 0 && h > 0) {
        snap.setmoveToHeadingDistance(headingdistance, w, h)
    }

    LaunchedEffect(Unit) {
        mapViewModel.resetInitialDistance()
    }

    LaunchedEffect(mapViewModel.totalDistance.value) {
        mapViewModel.setInitialDistanceIfNeeded(mapViewModel.totalDistance.value, false)
    }

    LaunchedEffect(mapBottomInWindowPx, bottomBarTopInWindowPx.floatValue, mapView.height, mapView.width, landscapeNavigation) {
        val barTop = bottomBarTopInWindowPx.floatValue
        if (mapBottomInWindowPx <= 0f || barTop <= 0f || mapView.height <= 0) {
            return@LaunchedEffect
        }

        val bottomInsetPx = (mapBottomInWindowPx - barTop)
            .coerceIn(0f, mapView.height.toFloat())

        mapView.options.setLocationFollowViewportInsets(
            0f,
            0f,
            0f,
            bottomInsetPx
        )
        mapView.options.setLocationFollowAnchorRatio(ScreenPos(if (landscapeNavigation) 0.67f else 0.5f, 0.82f))
    }

    DisposableEffect(mapView) {
        onDispose {
            mapView.options.setLocationFollowViewportInsets(0f, 0f, 0f, 0f)
            mapView.options.setLocationFollowAnchorRatio(ScreenPos(0.5f, 0.60f))
        }
    }

    Box(modifier = Modifier.fillMaxSize().then(
        if (androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
            Modifier.safeDrawingPadding() else Modifier
    )) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(1.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NavigationInfoBar(
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                modifier = Modifier.fillMaxWidth(),
                onBottomBarTopInWindowChanged = { top ->
                    if (bottomBarTopInWindowPx.floatValue != top) {
                        bottomBarTopInWindowPx.floatValue = top
                    }
                }
            )

            if (!mapViewModel.isOfflineModeActive.value) {
                key(mapViewModel.progressEpoch.value) {
                    NavigationProgressLine(
                        currentDistanceText = mapViewModel.totalDistance.value,
                        initialDistanceInMeters = mapViewModel.initialDistanceInMeters.value,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 1.dp)
                    )
                }
            }
        }
        IsRoutingStarted(mapViewModel, mapSettingsViewModel)
    }
}
