package com.basarsoft.connectedyolbil.screens.map.components

// Navigasyon sırasında haritanın üzerini kaplayan tam ekran "Rota boyunca ara" arayüzünü içerir.

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.CategoryItem
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.dto.displaySubtitle
import com.basarsoft.connectedyolbil.model.dto.displayTitle
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.logic.fetchPoiResults
import com.basarsoft.connectedyolbil.screens.map.logic.handleAddressSelection
import com.basarsoft.connectedyolbil.screens.map.logic.openRouteStopConfirmation
import com.basarsoft.connectedyolbil.screens.map.logic.setAddressData
import com.basarsoft.connectedyolbil.screens.map.logic.updateListVisibility
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.support.feedback.ToastUtils.show
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun RouteSearchScreen(
    activity: MainActivity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    val colors = mapSettingsViewModel.appColors
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val searchService = remember { GatewaySearchService(activity) }
    val historyList = remember { mutableStateListOf<DTOAddressInfo>() }
    val categories = getDefaultCategories(mapSettingsViewModel)
    val addressSelected = remember { mutableStateOf(false) }
    val searchTextBeforeOpen = remember { mapViewModel.searchTextOrigin.value }

    val closeScreen: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
        mapViewModel.isRouteSearchVisible.value = false
    }

    DisposableEffect(Unit) {
        mapViewModel.clearSearchTextOrigin()
        mapViewModel.updateIsListVisibleState(false)
        mapViewModel.shouldAutoFocusSearchBar.value = true
        onDispose {
            mapViewModel.shouldAutoFocusSearchBar.value = false
            mapViewModel.updateIsListVisibleState(false)
            if (!addressSelected.value) {
                mapViewModel.updateSearchTextOrigin(searchTextBeforeOpen)
            }
        }
    }

    LaunchedEffect(mapViewModel.isRoutingStarted.value) {
        if (!mapViewModel.isRoutingStarted.value) closeScreen()
    }

    LaunchedEffect(Unit) {
        val localHistory = SharedPreferencesManager(activity).getItem("search_history", limit = 10)
        historyList.clear()
        historyList.addAll(localHistory)
        val location = AppSession.getLastKnowLocation()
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

    LifecycleAwareBackHandler(enabled = true, onBack = closeScreen)

    val selectAddress: (DTOAddressInfo) -> Unit = selectAddress@{ address ->
        if (mapViewModel.isRoutingStarted.value && (address.enlem != 0.0 || address.boylam != 0.0)) {
            closeScreen()
            openRouteStopConfirmation(
                mapViewModel = mapViewModel,
                name = address.displayTitle(),
                subtitle = address.cleanSubtitle(),
                lon = address.boylam,
                lat = address.enlem
            )
            return@selectAddress
        }
        addressSelected.value = true
        mapViewModel.isRouteCreateMode.value = false
        mapViewModel.runtime.mapView?.let { mapView ->
            handleAddressSelection(
                address = address,
                mapView = mapView,
                favoriteMarker = mapViewModel.runtime.favoriteMarker,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                onAddressSelectedCallback = {}
            )
        }
        closeScreen()
    }

    val onCategoryClick: (CategoryItem) -> Unit = { category ->
        focusManager.clearFocus()
        keyboardController?.hide()
        mapViewModel.clusterIconResId.value = category.iconResId
        mapViewModel.selectedCategoryLabel.value = category.label
        mapViewModel.selectedCategoryColor.value = category.backgroundColor
        mapViewModel.selectedPoiCategoryId.value = category.catId
        activity.lifecycleScope.launch {
            fetchPoiResults(
                category.catId,
                category.iconResId,
                { poiList ->
                    if (poiList.isEmpty()) {
                        if (mapViewModel.currentSheet.value == Enums.SheetType.SHEET_ROUTE_POI_RESULTS) {
                            mapViewModel.routePoiResults.clear()
                            mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                        }
                        show(
                            MyApplication.instance.applicationContext,
                            MyApplication.instance.getString(R.string.txt_start_poi_list, category.label),
                            Toast.LENGTH_LONG
                        )
                    } else {
                        mapViewModel.routePoiResults.clear()
                        mapViewModel.routePoiResults.addAll(poiList)
                        mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_ROUTE_POI_RESULTS)
                        mapViewModel.isRouteSearchVisible.value = false
                    }
                },
                mapViewModel,
                mapSettingsViewModel
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.Neutral50)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() }
            ) { }
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            SearchBar(
                modifier = Modifier.wrapContentHeight(),
                onTextChange = { newText ->
                    mapViewModel.updateIsListVisibleState(
                        updateListVisibility(newText, mapViewModel.isListVisible)
                    )
                },
                onAddressSelected = selectAddress,
                isListVisible = mapViewModel.isListVisible,
                addressInfoArrayList = mapViewModel.addressInfoArrayList,
                setAddressData = ::setAddressData,
                mainActivity = activity,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                onSearchBarFocused = null,
                showSettingsButton = false,
                placeholderText = stringResource(R.string.txt_search_along_route),
                onExitClick = closeScreen,
                showRecentSearchesOnFocus = false,
                inlineContent = {
                  if (mapViewModel.searchTextOrigin.value.isBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        contentPadding = PaddingValues(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(categories) { category ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(colors.Neutral100)
                                    .clickable { onCategoryClick(category) }
                                    .padding(horizontal = 6.dp, vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CategoryCircleButton(
                                    category = category,
                                    mapSettingsViewModel = mapSettingsViewModel,
                                    buttonWidth = 84.dp
                                ) { onCategoryClick(category) }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .background(colors.Neutral100)
                    )

                    if (historyList.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.txt_recent_searches),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.Neutral900,
                            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
                        )
                    }
                    historyList.forEach { addressInfo ->
                        RecentSearchRow(
                            addressInfo = addressInfo,
                            mapSettingsViewModel = mapSettingsViewModel,
                            onClick = {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                coroutineScope.launch {
                                    val location = AppSession.getLastKnowLocation()
                                    val detail = searchService.getDetail(
                                        item = addressInfo,
                                        latitude = location?.y,
                                        longitude = location?.x
                                    )?.item ?: addressInfo
                                    selectAddress(detail)
                                }
                            }
                        )
                    }
                  }
                }
            )
        }
    }
}

@Composable
private fun RecentSearchRow(
    addressInfo: DTOAddressInfo,
    mapSettingsViewModel: MapSettingsViewModel,
    onClick: () -> Unit
) {
    val colors = mapSettingsViewModel.appColors
    val title = addressInfo.displayTitle()
    val subtitle = addressInfo.cleanSubtitle()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(colors.Neutral100),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_last_search),
                contentDescription = stringResource(R.string.txt_search_history),
                tint = colors.Neutral700,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                color = colors.Neutral900,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = colors.Neutral600,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun DTOAddressInfo.cleanSubtitle(): String? {
    val title = displayTitle()
    return displaySubtitle(noLocationLabel = "")
        .trim()
        .removeSuffix("•")
        .trim()
        .takeIf { it.isNotEmpty() && it != title }
}
