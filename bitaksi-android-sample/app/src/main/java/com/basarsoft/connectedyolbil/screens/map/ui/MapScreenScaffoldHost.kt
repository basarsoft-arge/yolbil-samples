package com.basarsoft.connectedyolbil.screens.map.ui

// Bottom sheet scaffold yapısını ve geçici overlay'leri yöneten ana host composable'dır.

import android.Manifest
import com.basarsoft.connectedyolbil.screens.map.enforcement.mapCalloutAvoidArea
import androidx.annotation.RequiresPermission
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.screens.map.contracts.MapUiState
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.PhoneMapRenderGate
import com.basarsoft.connectedyolbil.screens.map.components.AndroidAutoPhoneCover
import com.basarsoft.connectedyolbil.screens.map.components.LoadingPoiScreen
import com.basarsoft.connectedyolbil.screens.map.components.LoadingScreen
import com.basarsoft.connectedyolbil.screens.map.components.NavigationInfoInPip
import com.basarsoft.connectedyolbil.screens.map.components.RouteSearchScreen
import com.basarsoft.connectedyolbil.screens.map.components.OfflineDownloadConfirmationDialog
import com.basarsoft.connectedyolbil.screens.map.components.OfflineDownloadOverlay
import com.basarsoft.connectedyolbil.screens.map.components.ZeroPaddingDragHandle
import com.basarsoft.connectedyolbil.screens.map.effects.MapScreenFocusEffects
import com.basarsoft.connectedyolbil.screens.map.effects.MapScreenForegroundEffect
import com.basarsoft.connectedyolbil.screens.map.effects.MapSheetEffects
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.screens.map.components.MapLayersControl
import com.basarsoft.connectedyolbil.streetview.StreetViewHost
import com.basarsoft.connectedyolbil.streetview.StreetViewSession
import com.basarsoft.connectedyolbil.screens.map.logic.fitLocationSelectionOnMap
import com.basarsoft.connectedyolbil.screens.map.logic.hasActiveOrPreviewRoute
import com.basarsoft.connectedyolbil.screens.map.logic.confirmOfflineRoutingDownload
import com.basarsoft.connectedyolbil.screens.map.logic.continueAndroidAutoNavigationOnPhone
import com.basarsoft.connectedyolbil.screens.map.logic.onAddressSelected
import com.basarsoft.connectedyolbil.screens.map.logic.setAddressData
import com.basarsoft.connectedyolbil.screens.map.logic.updateListVisibility
import com.basarsoft.connectedyolbil.screens.map.extensions.fitRouteOnMapSafeAdaptive
import com.basarsoft.connectedyolbil.screens.map.sheets.BottomSheetNavigationPreview
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.viewmodel.LocationAndInternetViewModel
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.material3.BottomSheetDefaults

// Map ekranının scaffold, bottom sheet ve geçici overlay organizasyonunu toplar.
@OptIn(ExperimentalMaterial3Api::class)
@RequiresPermission(allOf = [Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION])
@Composable
fun MapScreenScaffoldHost(
    mapViewModel: MapViewModel,
    activity: MainActivity,
    locationViewModel: LocationAndInternetViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    mapUiState: MapUiState,
    onRequestStopRoute: () -> Unit
) {
    if (mapUiState.isInPipMode) {
        NavigationInfoInPip(mapViewModel)
        return
    }

    val settingsUiState by mapSettingsViewModel.uiState.collectAsState()
    // Street View oturumu ekran boyunca yasar; SDK istemcisi, kapsama katmani ve
    // goruntuleyici burada tutulur. Servis uygulamanin kendi ag gecidinde.
    val streetViewSession = remember {
        StreetViewSession(BaseSettings.NAVIGATION_GATEWAY_BASE_URL) {
            mapViewModel.isRoutingStarted.value
        }
    }
    // Panorama acikken uygulamanin alt paneli (adres arama + POI kisayollari) gizlenir;
    // onun yerini Street View'un kendi "bulundugum yer" cubugu alir.
    //
    // Panel tipini NONE yapmak ise yaramiyor: MapScreenEffects panel tipini
    // SHEET_SELECT_SEARCHBAR'a geri cekiyor. Bu yuzden uygulamanin durum makinesiyle
    // ugrasmak yerine yalniz gorunur yukseklik sifirlaniyor.
    // Rota bu oturum acikken olusursa harita tiklama sahipligini rotaya birak.
    // Zaten var olan rota sirasinda Street View acilmasini engellemez; anahtar
    // yalniz rota durumudur, Street View kipinin degismesi bu efekti tekrarlamaz.
    val routeDisplayed = mapViewModel.isRouteDisplayed.value
    val routePresent = routeDisplayed || hasActiveOrPreviewRoute(mapViewModel)
    LaunchedEffect(routePresent) {
        if (routePresent && streetViewSession.mode != StreetViewSession.Mode.OFF) {
            streetViewSession.stop()
        }
    }
    val navigationStarted = mapViewModel.isRoutingStarted.value
    val androidAutoActive = PhoneMapRenderGate.isAndroidAutoActive
    val currentSheet = mapViewModel.currentSheet.value
    LaunchedEffect(androidAutoActive, navigationStarted, currentSheet) {
        if (
            androidAutoActive &&
            navigationStarted &&
            currentSheet == Enums.SheetType.NONE &&
            mapRuntimeController.navigationResult != null
        ) {
            mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_MANIFEST_LIST)
        }
    }
    val phoneMapReady = mapViewModel.isMapViewInitialized.value
    LaunchedEffect(androidAutoActive, phoneMapReady) {
        if (!androidAutoActive && phoneMapReady) {
            continueAndroidAutoNavigationOnPhone(mapViewModel, mapSettingsViewModel)
        }
    }
    LaunchedEffect(navigationStarted) {
        if (navigationStarted) streetViewSession.onNavigationStarted()
    }
    val streetViewOpen = streetViewSession.mode == StreetViewSession.Mode.OPEN
    // WebView, goruntuleyici ve kapsama katmani onden hazirlanir.
    // mapRuntimeController.mapView duz bir alan, Compose state degil; ona bagli bir
    // efekt harita olusmadan bir kez calisip bir daha tetiklenmiyordu. Bu yuzden
    // haritanin hazir olma durumuna baglandi.
    val mapReadyForStreetView = mapViewModel.isMapViewInitialized.value
    LaunchedEffect(mapReadyForStreetView) {
        if (mapReadyForStreetView) {
            streetViewSession.prewarm(mapRuntimeController.mapView)
        }
    }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val landscape = isLandscape()
    val isTablet = configuration.smallestScreenWidthDp >= 600
    val useSmallLandscapeSearchSheet =
        landscape &&
                !isTablet &&
                configuration.screenWidthDp <= 700 &&
                configuration.screenHeightDp <= 400 &&
                mapUiState.currentSheet == Enums.SheetType.SHEET_SELECT_SEARCHBAR
    val smallLandscapeSheetWidth = 370.dp
    val sheetSwipeEnabled = remember { mutableStateOf(false) }
    val currentSheetForSheetConfirm by rememberUpdatedState(mapUiState.currentSheet)
    val coroutineScope = rememberCoroutineScope()
    val bottomSheetStateForConfirm = remember { mutableStateOf<SheetState?>(null) }
    val routePreviewTopBottomPx = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(
        mapUiState.currentSheet,
        landscape,
        mapViewModel.isRouteDisplayed.value,
        mapViewModel.sheetHeight.value,
        routePreviewTopBottomPx.floatValue
    ) {
        if (
            landscape ||
            mapUiState.currentSheet != Enums.SheetType.SHEET_NAVIGATION_INFO ||
            !mapViewModel.isRouteDisplayed.value ||
            routePreviewTopBottomPx.floatValue <= 0f
        ) return@LaunchedEffect

        // Sheet animasyonu ve üst kart ölçümü sakinleşince yalnızca telefon preview kadrajını yenile.
        delay(120)
        val mapView = mapViewModel.runtime.mapView ?: return@LaunchedEffect
        val routePoints = mapViewModel.runtime.navigationResult?.points ?: return@LaunchedEffect
        if (routePoints.isEmpty) return@LaunchedEffect

        val edgePaddingPx = with(density) { 40.dp.toPx() }.roundToInt()
        val panelGapPx = with(density) { 12.dp.toPx() }.roundToInt()
        val topPaddingPx = (
            routePreviewTopBottomPx.floatValue.roundToInt() + panelGapPx - edgePaddingPx
        ).coerceAtLeast(0)
        val bottomObstructionPx = with(density) {
            mapViewModel.sheetHeight.value.toPx()
        }.roundToInt()

        mapView.isDeviceOrientationFocused = false
        mapView.fitRouteOnMapSafeAdaptive(
            positions = routePoints,
            edgePaddingPx = edgePaddingPx,
            topPaddingPx = topPaddingPx,
            bottomPaddingPx = panelGapPx,
            bottomObstructionPx = bottomObstructionPx,
            durationSeconds = 0.35f
        )
    }

    // Konum aksiyon sheet'i açıkken kullanıcı konumu ve seçilen konum birlikte kadrajlanır.
    // Farklı bir konum seçildiğinde ya da sheet yüksekliği değiştiğinde kadraj yenilenir.
    val locationSelection = mapViewModel.selectedLocation.value
    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    LaunchedEffect(
        mapUiState.currentSheet,
        locationSelection?.address?.boylam,
        locationSelection?.address?.enlem,
        mapViewModel.sheetHeight.value,
        statusBarTopPx
    ) {
        if (mapUiState.currentSheet != Enums.SheetType.SHEET_LOCATION_ACTIONS || locationSelection == null) {
            return@LaunchedEffect
        }
        // Sheet açılış animasyonu sakinleşince son ölçülen yüksekliğe göre kadrajla.
        delay(120)
        fitLocationSelectionOnMap(
            mapViewModel = mapViewModel,
            edgePaddingPx = with(density) { 56.dp.toPx() }.roundToInt(),
            topPaddingPx = statusBarTopPx,
            bottomPaddingPx = with(density) { 12.dp.toPx() }.roundToInt(),
            bottomObstructionPx = with(density) { mapViewModel.sheetHeight.value.toPx() }.roundToInt()
        )
    }
    val dragHandleVisible = when (mapUiState.currentSheet) {
        Enums.SheetType.SHEET_SETTINGS,
        Enums.SheetType.SHEET_SELECT_ADDRESS -> false
        else -> true
    }

    val dragHandle: (@Composable () -> Unit)? = when {
        !dragHandleVisible -> null
        else -> ({ ZeroPaddingDragHandle(mapSettingsViewModel) })
    }
    val bottomSheetScaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = rememberStandardBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
            skipHiddenState = false,
            confirmValueChange = { targetValue ->
                if (
                    (currentSheetForSheetConfirm == Enums.SheetType.SHEET_SELECT_SEARCHBAR ||
                        currentSheetForSheetConfirm == Enums.SheetType.SHEET_ROUTE_POI_RESULTS) &&
                    targetValue == SheetValue.Hidden
                ) {
                    bottomSheetStateForConfirm.value?.let { sheetState ->
                        if (sheetState.currentValue == SheetValue.Expanded) {
                            coroutineScope.launch {
                                sheetState.partialExpand()
                            }
                        }
                    }
                    false
                } else {
                    true
                }
            }
        ).also { bottomSheetStateForConfirm.value = it }
    )
    val sheetPeekHeight by remember(mapUiState.currentSheet, landscape, isTablet) {
        derivedStateOf {
            when (mapUiState.currentSheet) {
                Enums.SheetType.SHEET_SELECT_SEARCHBAR -> when {
                    landscape && isTablet -> 220.dp
                    landscape -> 175.dp
                    else -> 220.dp
                }

                Enums.SheetType.SHEET_ROUTE_POI_RESULTS -> if (landscape) 160.dp else 260.dp

                else -> 0.dp
            }
        }
    }
    val sheetMaxWidth = when {
        useSmallLandscapeSearchSheet -> smallLandscapeSheetWidth

        landscape -> 500.dp

        else -> Dp.Unspecified
    }

    BottomSheetScaffold(
        scaffoldState = bottomSheetScaffoldState,
        sheetPeekHeight = if (streetViewOpen) 0.dp else sheetPeekHeight,
        sheetContainerColor = if (mapUiState.currentSheet == Enums.SheetType.SHEET_MANIFEST_LIST) {
            mapSettingsViewModel.appColors.NavSheetBackground
        } else {
            mapSettingsViewModel.appColors.Neutral50
        },
        sheetShape = BottomSheetDefaults.ExpandedShape,
        sheetShadowElevation = BottomSheetDefaults.Elevation,
        sheetTonalElevation = BottomSheetDefaults.Elevation,
        sheetDragHandle = dragHandle,
        sheetMaxWidth = sheetMaxWidth,
        sheetSwipeEnabled = sheetSwipeEnabled.value && !streetViewOpen,
        sheetContent = {
            // The sheet slides over the map; the map callout keeps off it.
            Column(Modifier.mapCalloutAvoidArea("bottom_sheet")) {
            MapBottomSheetContent(
                activity = activity,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                sheetSwipeEnabled = sheetSwipeEnabled,
                onHideKeyboard = {
                    keyboardController?.hide()
                },
                onSearchBarFocused = {
                    coroutineScope.launch {
                        bottomSheetScaffoldState
                            .bottomSheetState
                            .expand()
                    }
                },
                onRequestStopRoute = onRequestStopRoute
            )
            }
        }
    ) {
        // Street View: kapaliyken yalniz bir dugme ekler, harita yerlesimi degismez.
        // Panorama acildiginda ekrani ikiye boler.
        StreetViewHost(
            session = streetViewSession
        ) {
        Box(modifier = Modifier.fillMaxSize()) {
            MapScreenFocusEffects(mapViewModel, focusManager, keyboardController)
            MapViewportContent(
                activity = activity,
                mapViewModel = mapViewModel,
                locationViewModel = locationViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                developerMode = settingsUiState.developerMode,
                activeMeasureMode = mapUiState.activeMeasureMode,
                hideMapControls = streetViewOpen
            )

            // Katman dugmesi: eski "2D/3B" pilinin yerinde. Panorama acikken diger
            // harita kontrolleriyle birlikte gizleniyor.
            if (!streetViewOpen && !mapViewModel.isRouting.value) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 42.dp, end = 15.dp)
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.TopEnd
                ) {
                    MapLayersControl(
                        activity = activity,
                        mapViewModel = mapViewModel,
                        mapSettingsViewModel = mapSettingsViewModel,
                        streetViewSession = streetViewSession,
                        mapView = mapRuntimeController.mapView
                    )
                }
            }

            if (!landscape && mapUiState.currentSheet == Enums.SheetType.SHEET_NAVIGATION_INFO) {
                RouteLocationsTopCard(
                    activity = activity,
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel = mapSettingsViewModel,
                    onBottomPositioned = { bottomPx ->
                        if (routePreviewTopBottomPx.floatValue != bottomPx) {
                            routePreviewTopBottomPx.floatValue = bottomPx
                        }
                    }
                )
            }

            AndroidAutoPhoneCover(
                visible = androidAutoActive && navigationStarted,
                mapSettingsViewModel = mapSettingsViewModel
            )
        }
        }
    }

    if (mapViewModel.isRouteSearchVisible.value) {
        RouteSearchScreen(
            activity = activity,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel
        )
    }

    AndroidAutoPhoneCover(
        visible = androidAutoActive && !navigationStarted,
        mapSettingsViewModel = mapSettingsViewModel
    )

    MapScreenForegroundEffect(activity, mapViewModel)
    MapScreenTransientOverlays(mapViewModel)
    MapSheetEffects(
        activity = activity,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        bottomSheetState = bottomSheetScaffoldState.bottomSheetState,
        keyboardController = keyboardController,
        landscape = landscape,
        isTablet = isTablet
    )
}

@Composable
private fun BoxScope.RouteLocationsTopCard(
    activity: MainActivity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    onBottomPositioned: (Float) -> Unit
) {
    val compactPhone = LocalConfiguration.current.screenHeightDp < 700
    Surface(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = if (compactPhone) 3.dp else 6.dp)
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .mapCalloutAvoidArea("route_preview_top_card")
            .onGloballyPositioned { coordinates ->
                onBottomPositioned(
                    coordinates.positionInWindow().y + coordinates.size.height
                )
            },
        shape = RoundedCornerShape(if (compactPhone) 14.dp else 16.dp),
        color = mapSettingsViewModel.appColors.Neutral50.copy(alpha = 0.98f),
        shadowElevation = 10.dp,
        tonalElevation = 2.dp
    ) {
        Box(
            modifier = Modifier.padding(
                horizontal = if (compactPhone) 6.dp else 8.dp,
                vertical = if (compactPhone) 3.dp else 6.dp
            )
        ) {
            BottomSheetNavigationPreview(
                searchTextOrigin = mapViewModel.searchTextOrigin,
                searchTextDestination = mapViewModel.searchTextDestination,
                onTextChange = { newText ->
                    mapViewModel.isListVisible.value =
                        updateListVisibility(newText, mapViewModel.isListVisible)
                },
                isListVisible = mapViewModel.isListVisible,
                setAddressData = ::setAddressData,
                onAddressSelected = { address, isStartPoint ->
                    onAddressSelected(address, isStartPoint, mapViewModel, mapSettingsViewModel)
                },
                addressInfoArrayList = mapViewModel.addressInfoArrayList,
                mainActivity = activity,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                onClose = {},
                showRouteLocationsInSheet = false
            ).RouteLocationsContent()
        }
    }
}

@Composable
private fun MapScreenTransientOverlays(mapViewModel: MapViewModel) {
    // Global loading ve offline download katmanları burada ekrana bindirilir.
    if (mapViewModel.isLoading.value && !PhoneMapRenderGate.isAndroidAutoActive) {
        LoadingScreen(mapViewModel)
    }

    if (mapViewModel.isLoadingPoi.value && !PhoneMapRenderGate.isAndroidAutoActive) {
        LoadingPoiScreen(mapViewModel)
    }

    if (mapViewModel.isOfflineDownloadPromptVisible.value) {
        val mandatory = mapViewModel.isOfflineDownloadMandatory.value
        OfflineDownloadConfirmationDialog(
            isMandatory = mandatory,
            promptType = mapViewModel.offlineDownloadPromptType.value,
            currentVersion = mapViewModel.offlineInstalledVersion.value,
            availableVersion = mapViewModel.offlineAvailableVersion.value,
            onConfirm = {
                val forceDownload = mapViewModel.consumeOfflineForceDownloadFlag()
                mapViewModel.updateOfflineDownloadPromptVisible(false)
                confirmOfflineRoutingDownload(mapViewModel, forceDownload)
            },
            onDismiss = {
                mapViewModel.consumeOfflineForceDownloadFlag()
                if (!mandatory) {
                    mapViewModel.updateOfflineDownloadPromptVisible(false)
                }
            }
        )
    }

    if (mapViewModel.isOfflineDownloadRunning.value) {
        OfflineDownloadOverlay(mapViewModel)
    }
}
