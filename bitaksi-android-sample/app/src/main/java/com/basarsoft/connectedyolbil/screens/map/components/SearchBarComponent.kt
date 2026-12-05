package com.basarsoft.connectedyolbil.screens.map.components

// Harita ekranının arama çubuğu ve ilişkili etkileşim bileşenlerini içerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*


import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.AlertDialog
import androidx.compose.material.DropdownMenu
import androidx.compose.material.IconButton
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.auto.support.etaKey
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.dto.displaySubtitle
import com.basarsoft.connectedyolbil.model.dto.displayTitle
import com.basarsoft.connectedyolbil.model.dto.isSearchCollection
import com.basarsoft.connectedyolbil.model.dto.searchSourceLabel
import com.basarsoft.connectedyolbil.model.dto.searchTypeLabel
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.search.clearActiveSearchTransaction
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.reflect.KFunction3
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SearchBar(
    modifier: Modifier,
    onTextChange: (String) -> Unit,
    onAddressSelected: (DTOAddressInfo) -> Unit,
    isListVisible: MutableState<Boolean> ,
    addressInfoArrayList: SnapshotStateList<DTOAddressInfo>, // Listeyi SnapshotStateList olarak tanımladık
    setAddressData: KFunction3<String, MapViewModel, MainActivity, Unit>,
    mainActivity: MainActivity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    onSearchBarFocused: (() -> Unit)?,
    showSettingsButton: Boolean,
    showBackButton: Boolean = true,
    placeholderText: String? = null,
    onExitClick: (() -> Unit)? = null,
    showRecentSearchesOnFocus: Boolean = true,
    inlineContent: (@Composable () -> Unit)? = null

) {
    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val matches = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull().orEmpty()
            mapViewModel.updateSearchTextOrigin(spoken)
            onTextChange(spoken)
            setAddressData(spoken, mapViewModel, mainActivity)
            if (spoken.isNotEmpty()) {
                updateListVisibility(spoken, isListVisible)
                onSearchBarFocused?.invoke()
            }
        }
    }

    fun startVoiceRecognition() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PROMPT, mainActivity.getString(R.string.txt_search_hint))
        }
        speechLauncher.launch(intent)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceRecognition()
    }
    val historyList = remember { mutableStateListOf<DTOAddressInfo>() }

    val homeList = remember { mutableStateListOf<DTOAddressInfo>() }
    val favoritesList = remember { mutableStateListOf<DTOAddressInfo>() }
    val workList = remember { mutableStateListOf<DTOAddressInfo>() }
    val showDeleteDialog = remember { mutableStateOf(false) }
    val itemToDelete = remember { mutableStateOf<DTOAddressInfo?>(null) }

    val sharedPreferencesManager = SharedPreferencesManager(mainActivity)
    val coroutineScope = rememberCoroutineScope()
    val searchService = remember { GatewaySearchService(mainActivity) }
    DisposableEffect(Unit) {
        onDispose {
            clearActiveSearchTransaction()
        }
    }
    LaunchedEffect(Unit) {
        workList.clear()
        workList.addAll(sharedPreferencesManager.getItem("work"))
        favoritesList.clear()
        favoritesList.addAll(sharedPreferencesManager.getItem("favorites"))
        homeList.clear()
        homeList.addAll(sharedPreferencesManager.getItem("home"))
    }

    val isRowVisible = remember { mutableStateOf(false) } // Row görünürlüğünü kontrol etmek için
    val isOfflineModeEnabled = sharedPreferencesManager.getMapState("auto_download_map")
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val shouldRequestFocus = remember { mutableStateOf(false) } // **Yeni state**
    val isTextFieldFocused = remember { mutableStateOf(false) }
    val showFavoritesPanel = remember { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val showAllPoiResults = remember { mutableStateOf(false) }
    val allPoiResults = remember { mutableStateListOf<DTOAddressInfo>() }
    val isAllPoiResultsLoading = remember { mutableStateOf(false) }
    val screenWidth = configuration.screenWidthDp.dp
    val isPortrait = configuration.orientation == Configuration.ORIENTATION_PORTRAIT
    val focusManager = LocalFocusManager.current
    val searchBarWidth = if (isPortrait) {
        screenWidth - 32.dp // %100 - kenar boşluğu
    } else {
        screenWidth * 0.7f // yatayda %70 genişlik
    }
    val screenHeight = configuration.screenHeightDp.dp
    val poiSearchResults = addressInfoArrayList.filter {
        it.searchResultType.equals("poi", ignoreCase = true) &&
            !it.poiadi.isNullOrBlank() &&
            it.enlem != 0.0 &&
            it.boylam != 0.0
    }
    val brandSearchResults = addressInfoArrayList.filter {
        it.isSearchCollection()
    }
    val selectedBrandResult = brandSearchResults.firstOrNull()
    val allLocationsBrandLabel = selectedBrandResult
        ?.displayTitle()
        ?.takeIf { it.isNotBlank() }
        ?: mapViewModel.searchTextOrigin.value
    val shouldShowAllPoiAction =
        mapViewModel.searchTextOrigin.value.isNotBlank() &&
            selectedBrandResult?.let { it.searchBrandIds.isNotEmpty() || it.searchPoiSubCategoryIds.isNotEmpty() } == true
    val shouldShowRecentSearches =
        showRecentSearchesOnFocus && isRowVisible.value && mapViewModel.searchTextOrigin.value.isBlank()
    val refreshFavoriteLists: () -> Unit = {
        homeList.clear()
        homeList.addAll(sharedPreferencesManager.getItem("home"))
        workList.clear()
        workList.addAll(sharedPreferencesManager.getItem("work"))
        favoritesList.clear()
        favoritesList.addAll(sharedPreferencesManager.getItem("favorites"))
    }
    val shouldShowBackIcon =
        isRowVisible.value || isListVisible.value || showAllPoiResults.value || showFavoritesPanel.value
    val effectiveShowBackIcon = (shouldShowBackIcon && showBackButton) || onExitClick != null
    val favoriteEtaMinutes = rememberFavoriteEtaMinutes(
        homeList = homeList,
        workList = workList,
        favoritesList = favoritesList,
        shouldFetch = shouldShowRecentSearches,
        mapSettingsViewModel = mapSettingsViewModel
    )
    val closeSearchOverlay: () -> Unit = {
        showAllPoiResults.value = false
        showFavoritesPanel.value = false
        isListVisible.value = false
        isRowVisible.value = false
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    val handleSearchBack: () -> Unit = {
        if (showAllPoiResults.value) {
            showAllPoiResults.value = false
        } else {
            val returnSheet = mapViewModel.returnSheetAfterSearch.value
            val pendingStopIndex = mapViewModel.pendingIntermediateStopIndex.value
            val resolvedReturnSheet = returnSheet
                ?: if (pendingStopIndex != null || mapViewModel.isEditingPinnedDestination.value) {
                    Enums.SheetType.SHEET_NAVIGATION_INFO
                } else {
                    null
                }

            if (resolvedReturnSheet != null) {
                mapViewModel.returnFromSearch(resolvedReturnSheet)
            } else {
                mapViewModel.clearSearchTextOrigin()
            }
        }

        isListVisible.value = false
        isRowVisible.value = false
        showFavoritesPanel.value = false
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    val openFavoritePicker: (Int, String, DTOAddressInfo?) -> Unit = { buttonState, assetPath, existing ->
        isListVisible.value = false
        isRowVisible.value = false
        showAllPoiResults.value = false
        showFavoritesPanel.value = false
        focusManager.clearFocus()
        keyboardController?.hide()
        mapViewModel.shouldDrawRouteOnSheetOpen.value = false
        mapViewModel.clearNavigationPreviewData()
        mapViewModel.isRouteCreateMode.value = false
        if (existing != null) {
            addMarkerForFavoritesFromExisting(
                path = assetPath,
                buttonState = buttonState,
                mapViewModel = mapViewModel,
                existing = existing,
                mapSettingsViewModel = mapSettingsViewModel
            )
        } else {
            addMarkerForFavorites(
                path = assetPath,
                buttonState = buttonState,
                mapViewModel = mapViewModel
            )
        }
        mapViewModel.openFavoriteSelectionSheet()
    }
    Box(modifier = Modifier.fillMaxWidth()
        .heightIn(max = screenHeight * 1f)
    ) {

        if (inlineContent == null &&
            ((isListVisible.value && addressInfoArrayList.isNotEmpty()) || isRowVisible.value)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        mapSettingsViewModel.appColors.Neutral50

                    )

                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }) {
                        if (!shouldShowRecentSearches) {
                            closeSearchOverlay()
                        }
                    })
        }

        Column(
            modifier = modifier // dışarıdan gelen modifier (örneğin .statusBarsPadding(), .wrapContentHeight() vs.)
                .zIndex(1f)
                .fillMaxWidth() // ← Bu önemli

        ) {
            Column(
                modifier = modifier
                    .zIndex(1f)
                    .fillMaxWidth()
            ) {
                SearchBarInputRow(
                    searchBarWidth = searchBarWidth,
                    searchText = mapViewModel.searchTextOrigin.value,
                    placeholderText = placeholderText ?: stringResource(id = R.string.txt_search_address),
                    isOfflineModeEnabled = isOfflineModeEnabled,
                    shouldShowBackIcon = effectiveShowBackIcon,
                    showSettingsButton = showSettingsButton,
                    mapSettingsViewModel = mapSettingsViewModel,
                    focusRequester = focusRequester,
                    onFocusEvent = { isTextFieldFocused.value = it },
                    onValueChange = { newValue ->
                        mapViewModel.updateSearchTextOrigin(newValue)
                        onTextChange(newValue)
                        showAllPoiResults.value = false
                        setAddressData(newValue, mapViewModel, mainActivity)
                        isListVisible.value = newValue.isNotEmpty()
                        isRowVisible.value = isTextFieldFocused.value
                        if (isTextFieldFocused.value && !mapViewModel.isLoading.value && !mapViewModel.isLoadingPoi.value) {
                            onSearchBarFocused?.invoke()
                        }
                    },
                    onFocusChanged = { isFocused ->
                        isTextFieldFocused.value = isFocused
                        isRowVisible.value = isFocused
                        if (isFocused && !mapViewModel.isLoading.value && !mapViewModel.isLoadingPoi.value) {
                            onSearchBarFocused?.invoke()
                        }
                    },
                    onBackClick = {
                        if (onExitClick != null && !showAllPoiResults.value) {
                            closeSearchOverlay()
                            onExitClick()
                        } else {
                            handleSearchBack()
                        }
                    },
                    onMicClick = {
                        val hasPermission = ContextCompat.checkSelfPermission(
                            mainActivity,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPermission) {
                            startVoiceRecognition()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    onSettingsClick = {
                        isRowVisible.value = false
                        focusManager.clearFocus()
                        mapSettingsViewModel.checkSheetSetting.value = true
                        mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SETTINGS)
                    }
                )

                if (isAddressSearchInProgress.value) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .width(searchBarWidth)
                            .offset(y = (-2).dp)
                            .padding(horizontal = 16.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(50)),
                        color = mapSettingsViewModel.appColors.Primary500,
                        trackColor = Color.Transparent
                    )
                }

                SearchBarBody(scrollable = inlineContent != null) { maxResultsHeight ->
                RouteCreatePointsSection(
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel = mapSettingsViewModel
                )




                LaunchedEffect(shouldRequestFocus.value) {
                    if (shouldRequestFocus.value) {
                        if (!mapViewModel.isLoading.value && !mapViewModel.isLoadingPoi.value) {
                            delay(100)
                            focusRequester.requestFocus()
                            onSearchBarFocused?.invoke()
                            keyboardController?.show()
                        }
                        shouldRequestFocus.value = false
                    }
                }

                // ViewModel'dan gelen auto-focus isteği (navigation preview'dan gelirken)
                LaunchedEffect(mapViewModel.shouldAutoFocusSearchBar.value) {
                    if (mapViewModel.shouldAutoFocusSearchBar.value) {
                        delay(150)
                        focusRequester.requestFocus()
                        onSearchBarFocused?.invoke()
                        keyboardController?.show()
                        mapViewModel.shouldAutoFocusSearchBar.value = false
                    }
                }

                LaunchedEffect(shouldShowRecentSearches) {
                    if (!shouldShowRecentSearches) {
                        return@LaunchedEffect
                    }
                    refreshFavoriteLists()
                    val location = AppSession.getLastKnowLocation()
                    val localHistory = sharedPreferencesManager.getItem("search_history", limit = 10)
                    val serviceHistory = searchService.getHistory(
                        latitude = location?.y,
                        longitude = location?.x
                    )
                    historyList.clear()
                    historyList.addAll(
                        (localHistory + serviceHistory)
                            .distinctBy { (it.poiadi ?: it.adres ?: "${it.boylam}_${it.enlem}").trim().lowercase(Locale.getDefault()) }
                            .take(10)
                    )
                }

                inlineContent?.invoke()

                Column(
                    modifier = if (maxResultsHeight != Dp.Unspecified) {
                        Modifier.heightIn(max = maxResultsHeight)
                    } else {
                        Modifier
                    }
                ) {
                SearchOverlaySection(
                    shouldShowRecentSearches = shouldShowRecentSearches,
                    isListVisible = isListVisible.value,
                    showAllPoiResults = showAllPoiResults.value,
                    showFavoritesPanel = showFavoritesPanel.value,
                    query = mapViewModel.searchTextOrigin.value,
                    addressInfoArrayList = addressInfoArrayList,
                    historyList = historyList,
                    homeList = homeList,
                    workList = workList,
                    favoritesList = favoritesList,
                    favoriteEtaMinutes = favoriteEtaMinutes,
                    itemToDelete = itemToDelete.value,
                    showDeleteDialog = showDeleteDialog.value,
                    allLocationsBrandLabel = allLocationsBrandLabel,
                    poiSearchResults = poiSearchResults,
                    shouldShowAllPoiAction = shouldShowAllPoiAction,
                    allPoiResults = allPoiResults,
                    isAllPoiResultsLoading = isAllPoiResultsLoading.value,
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel = mapSettingsViewModel,
                    searchService = searchService,
                    sharedPreferencesManager = sharedPreferencesManager,
                    onShowFavoritesPanelChange = { showFavoritesPanel.value = it },
                    onShowAllPoiResultsChange = { showAllPoiResults.value = it },
                    onAllPoiLoadingChange = { isAllPoiResultsLoading.value = it },
                    onDeleteDialogChange = { showDeleteDialog.value = it },
                    onItemToDeleteChange = { itemToDelete.value = it },
                    refreshFavoriteLists = refreshFavoriteLists,
                    openFavoritePicker = openFavoritePicker,
                    onAddressSelected = { addressInfo ->
                        val isSavedPlace = addressInfo === homeList.firstOrNull() ||
                            addressInfo === workList.firstOrNull()
                        coroutineScope.launch {
                            val location = AppSession.getLastKnowLocation()
                            val detail = searchService.getDetail(
                                item = addressInfo,
                                latitude = location?.y,
                                longitude = location?.x
                            )?.item ?: addressInfo
                            val selectedAddress = if (isSavedPlace) {
                                detail.copy(boylam = addressInfo.boylam, enlem = addressInfo.enlem)
                            } else {
                                detail
                            }
                            onAddressSelected(selectedAddress)
                        }
                        isListVisible.value = false
                        isRowVisible.value = false
                        showFavoritesPanel.value = false
                        showAllPoiResults.value = false
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                    onClearOverlayFocus = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    },
                    coroutineScope = coroutineScope
                )
                }
                if (isOfflineModeEnabled) {
                    Text(
                        text = stringResource(id = R.string.txt_offline_search_disabled),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(start = 4.dp, top = 6.dp)
                            .fillMaxWidth(),
                        textAlign = TextAlign.Start
                    )
                }
                }
            }

        }
    }
    LifecycleAwareBackHandler(
        enabled = isListVisible.value || isRowVisible.value, onBack = {
            handleSearchBack()
        })
}

@Composable
private fun ColumnScope.SearchBarBody(
    scrollable: Boolean,
    content: @Composable ColumnScope.(maxResultsHeight: Dp) -> Unit
) {
    if (!scrollable) {
        content(Dp.Unspecified)
        return
    }
    BoxWithConstraints(
        modifier = Modifier
            .weight(1f, fill = false)
            .fillMaxWidth()
    ) {
        val viewportHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            content(viewportHeight)
        }
    }
}
