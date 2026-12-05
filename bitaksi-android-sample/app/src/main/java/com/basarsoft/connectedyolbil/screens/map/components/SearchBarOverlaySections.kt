package com.basarsoft.connectedyolbil.screens.map.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.DropdownMenu
import androidx.compose.material.TextButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.auto.support.etaKey
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.dto.displaySubtitle
import com.basarsoft.connectedyolbil.model.dto.displayTitle
import com.basarsoft.connectedyolbil.model.dto.searchSourceLabel
import com.basarsoft.connectedyolbil.model.dto.searchTypeLabel
import com.basarsoft.connectedyolbil.model.dto.hasValidCoordinates
import com.basarsoft.connectedyolbil.search.GatewayPoiSearchSession
import com.basarsoft.connectedyolbil.model.dto.isSearchCollection
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.search.POI_FILTER_PRESETS
import com.basarsoft.connectedyolbil.search.PoiFilterPreset
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.ScreenPos
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun SearchOverlaySection(
    shouldShowRecentSearches: Boolean,
    isListVisible: Boolean,
    showAllPoiResults: Boolean,
    showFavoritesPanel: Boolean,
    query: String,
    addressInfoArrayList: List<DTOAddressInfo>,
    historyList: SnapshotStateList<DTOAddressInfo>,
    homeList: List<DTOAddressInfo>,
    workList: List<DTOAddressInfo>,
    favoritesList: List<DTOAddressInfo>,
    favoriteEtaMinutes: Map<String, Int>,
    itemToDelete: DTOAddressInfo?,
    showDeleteDialog: Boolean,
    allLocationsBrandLabel: String,
    poiSearchResults: List<DTOAddressInfo>,
    shouldShowAllPoiAction: Boolean,
    allPoiResults: SnapshotStateList<DTOAddressInfo>,
    isAllPoiResultsLoading: Boolean,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    searchService: GatewaySearchService,
    sharedPreferencesManager: SharedPreferencesManager,
    onShowFavoritesPanelChange: (Boolean) -> Unit,
    onShowAllPoiResultsChange: (Boolean) -> Unit,
    onAllPoiLoadingChange: (Boolean) -> Unit,
    onDeleteDialogChange: (Boolean) -> Unit,
    onItemToDeleteChange: (DTOAddressInfo?) -> Unit,
    refreshFavoriteLists: () -> Unit,
    openFavoritePicker: (Int, String, DTOAddressInfo?) -> Unit,
    onAddressSelected: (DTOAddressInfo) -> Unit,
    onClearOverlayFocus: () -> Unit,
    coroutineScope: CoroutineScope
) {
    val session = remember(query) { mutableStateOf<GatewayPoiSearchSession?>(null) }
    val nextOffset = remember(query) { mutableStateOf<Int?>(null) }
    val collectionTitle = remember(query) { mutableStateOf("") }
    val pageError = remember(query) { mutableStateOf(false) }
    val pageJob = remember(query) { mutableStateOf<Job?>(null) }
    val setupJob = remember(query) { mutableStateOf<Job?>(null) }
    DisposableEffect(query) {
        onDispose { setupJob.value?.cancel(); pageJob.value?.cancel(); onAllPoiLoadingChange(false) }
    }
    fun loadPage(offset: Int) {
        if (pageJob.value?.isActive == true) return
        val active = session.value ?: return
        onAllPoiLoadingChange(true)
        pageError.value = false
        pageJob.value = coroutineScope.launch {
            try {
                val page = active.page(offset)
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (session.value !== active) return@launch
                val keys = allPoiResults.map { it.searchResultType to it.searchResultId }.toSet()
                allPoiResults.addAll(page.items.filter { (it.searchResultType to it.searchResultId) !in keys })
                nextOffset.value = page.nextOffset
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                pageError.value = true
                nextOffset.value = offset // Retry the failed page without dropping earlier results.
            } finally {
                if (session.value === active) onAllPoiLoadingChange(false)
            }
        }
    }
    val activeCollection = remember(query) { mutableStateOf<DTOAddressInfo?>(null) }
    val activePresets = remember(query) { mutableStateOf(emptySet<PoiFilterPreset>()) }
    // Starts the collection search from the first page with the currently selected attribute filters.
    fun startSession(item: DTOAddressInfo) {
        setupJob.value?.cancel()
        pageJob.value?.cancel()
        pageJob.value = null
        session.value = null
        nextOffset.value = null
        pageError.value = false
        allPoiResults.clear()
        val location = AppSession.getLastKnowLocation()
        val viewport = buildViewportSearchWkt(mapViewModel)
        val filters = activePresets.value.map { it.build() }
        setupJob.value = coroutineScope.launch {
            session.value = searchService.createPoiSearchSession(
                item, location?.y, location?.x, wkt = viewport, attributeFilters = filters
            )
            loadPage(0)
        }
    }
    val selectCollection: (DTOAddressInfo) -> Unit = { item ->
        activeCollection.value = item
        activePresets.value = emptySet()
        collectionTitle.value = item.displayTitle()
        onShowAllPoiResultsChange(true)
        startSession(item)
    }
    if (shouldShowRecentSearches) {
        Spacer(modifier = Modifier.height(8.dp))
        if (showFavoritesPanel) {
            FavoritePlacesSection(
                homeAddress = homeList.firstOrNull(),
                workAddress = workList.firstOrNull(),
                favorites = favoritesList,
                favoriteEtaMinutes = favoriteEtaMinutes,
                mapSettingsViewModel = mapSettingsViewModel,
                onBackClick = { onShowFavoritesPanelChange(false) },
                onAddressSelected = onAddressSelected,
                onHomeEditClick = { openFavoritePicker(0, "home_marker2.png", homeList.firstOrNull()) },
                onHomeDeleteClick = {
                    sharedPreferencesManager.remove("home")
                    refreshFavoriteLists()
                },
                onWorkEditClick = { openFavoritePicker(1, "business_marker2.png", workList.firstOrNull()) },
                onWorkDeleteClick = {
                    sharedPreferencesManager.remove("work")
                    refreshFavoriteLists()
                },
                onFavoriteAddClick = { openFavoritePicker(2, "favorite_marker.png", null) },
                onFavoriteEditClick = { favorite ->
                    openFavoritePicker(2, "favorite_marker.png", favorite)
                },
                onFavoriteDeleteClick = { favorite ->
                    sharedPreferencesManager.removeItem("favorites", favorite)
                    refreshFavoriteLists()
                }
            )
        } else {
            RecentSearchesSection(
                historyItems = historyList,
                homeAddress = homeList.firstOrNull(),
                workAddress = workList.firstOrNull(),
                favoritesCount = favoritesList.size,
                homeEtaMinutes = homeList.firstOrNull()?.let { favoriteEtaMinutes[it.etaKey()] },
                workEtaMinutes = workList.firstOrNull()?.let { favoriteEtaMinutes[it.etaKey()] },
                mapSettingsViewModel = mapSettingsViewModel,
                onItemSelected = onAddressSelected,
                onItemLongPressed = { addressInfo ->
                    onItemToDeleteChange(addressInfo)
                    onDeleteDialogChange(true)
                },
                onHomeClick = {
                    homeList.firstOrNull()?.let(onAddressSelected)
                        ?: openFavoritePicker(0, "home_marker2.png", null)
                },
                onWorkClick = {
                    workList.firstOrNull()?.let(onAddressSelected)
                        ?: openFavoritePicker(1, "business_marker2.png", null)
                },
                onFavoritesClick = { onShowFavoritesPanelChange(true) }
            )
        }

        if (showDeleteDialog) {
            AlertDialog(
                onDismissRequest = {
                    onDeleteDialogChange(false)
                    onItemToDeleteChange(null)
                },
                backgroundColor = mapSettingsViewModel.appColors.Neutral50,
                title = { Text(stringResource(R.string.txt_are_you_sure), color = MaterialTheme.colorScheme.onSurface) },
                text = { Text(stringResource(R.string.txt_confirm_delete_address), color = MaterialTheme.colorScheme.onSurface) },
                confirmButton = {
                    TextButton(onClick = {
                        onDeleteDialogChange(false)
                        onItemToDeleteChange(null)
                        if (itemToDelete != null) {
                            coroutineScope.launch {
                                // Local-only items have no server record, so local removal cannot wait for it.
                                sharedPreferencesManager.removeItem("search_history", itemToDelete)
                                historyList.remove(itemToDelete)
                                searchService.deleteHistoryItem(itemToDelete)
                            }
                        }
                    }) {
                        Text(stringResource(R.string.txt_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        onDeleteDialogChange(false)
                        onItemToDeleteChange(null)
                    }) {
                        Text(stringResource(R.string.txt_cancel), color = mapSettingsViewModel.appColors.NeutralTers50)
                    }
                }
            )
        }
    }

    if (isListVisible && showAllPoiResults) {
        SearchPoiResultsSection(
            title = collectionTitle.value.ifBlank { allLocationsBrandLabel },
            poiResults = allPoiResults,
            mapSettingsViewModel = mapSettingsViewModel,
            isLoading = isAllPoiResultsLoading,
            hasMore = nextOffset.value != null,
            pageError = pageError.value,
            activePresets = activePresets.value,
            onPresetToggle = { preset ->
                activePresets.value =
                    if (preset in activePresets.value) activePresets.value - preset else activePresets.value + preset
                activeCollection.value?.let(::startSession)
            },
            onLoadMore = { nextOffset.value?.let(::loadPage) },
            onBackClick = { setupJob.value?.cancel(); pageJob.value?.cancel(); onShowAllPoiResultsChange(false) },
            onPoiSelected = { poiItem ->
                clearSearchSelectionState(mapViewModel)
                onShowAllPoiResultsChange(false)
                onAddressSelected(poiItem)
                onClearOverlayFocus()
            }
        )
    } else if (isListVisible && addressInfoArrayList.isNotEmpty()) {
        SearchResultsSection(
            query = query,
            items = addressInfoArrayList,
            poiSearchResults = poiSearchResults,
            allLocationsLabel = allLocationsBrandLabel,
            shouldShowAllPoiAction = shouldShowAllPoiAction,
            mapSettingsViewModel = mapSettingsViewModel,
            onShowAllPoiClick = {
                addressInfoArrayList.firstOrNull { it.isSearchCollection() }?.let(selectCollection)
            },
            onItemSelected = { addressInfo ->
                clearSearchSelectionState(mapViewModel)
                onShowAllPoiResultsChange(false)
                onAddressSelected(addressInfo)
                onClearOverlayFocus()
            },
            onBrandSelected = selectCollection
        )
    }
}

internal fun clearSearchSelectionState(mapViewModel: MapViewModel) {
    val isIntermediateStopSelection =
        mapViewModel.pendingIntermediateStopIndex.value != null
    mapViewModel.updateSearchTextOrigin("")
    if (!isIntermediateStopSelection) {
        mapViewModel.updateSearchTextDestination("")
    }
}

private fun buildViewportSearchWkt(mapViewModel: MapViewModel): String? {
    val mapView = mapViewModel.runtime.mapView ?: return null
    val width = mapView.width
    val height = mapView.height
    if (width <= 0 || height <= 0) return null
    val projection = mapView.options?.baseProjection ?: return null

    val topLeft = projection.toWgs84(mapView.screenToMap(ScreenPos(0f, 0f)))
    val topRight = projection.toWgs84(mapView.screenToMap(ScreenPos(width.toFloat(), 0f)))
    val bottomRight = projection.toWgs84(mapView.screenToMap(ScreenPos(width.toFloat(), height.toFloat())))
    val bottomLeft = projection.toWgs84(mapView.screenToMap(ScreenPos(0f, height.toFloat())))

    return "POLYGON((${topLeft.x} ${topLeft.y}, ${topRight.x} ${topRight.y}, " +
        "${bottomRight.x} ${bottomRight.y}, ${bottomLeft.x} ${bottomLeft.y}, " +
        "${topLeft.x} ${topLeft.y}))"
}

@Composable
internal fun SearchResultsSection(
    query: String,
    items: List<DTOAddressInfo>,
    poiSearchResults: List<DTOAddressInfo>,
    allLocationsLabel: String,
    shouldShowAllPoiAction: Boolean,
    mapSettingsViewModel: MapSettingsViewModel,
    onShowAllPoiClick: () -> Unit,
    onItemSelected: (DTOAddressInfo) -> Unit,
    onBrandSelected: (DTOAddressInfo) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        SearchResultsSummaryCard(
            query = query,
            resultCount = items.size,
            poiCount = poiSearchResults.size,
            mapSettingsViewModel = mapSettingsViewModel
        )

        if (shouldShowAllPoiAction) {
            AllPoiResultsCard(
                query = allLocationsLabel,
                resultCount = poiSearchResults.size,
                mapSettingsViewModel = mapSettingsViewModel,
                onClick = onShowAllPoiClick
            )
        }

        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(
                items = items,
                key = { it.hashCode() }
            ) { addressInfo ->
                SearchResultRow(
                    addressInfo = addressInfo,
                    mapSettingsViewModel = mapSettingsViewModel,
                    onItemSelected = onItemSelected,
                    onBrandSelected = onBrandSelected
                )
            }
        }
    }
}

@Composable
internal fun SearchPoiResultsSection(
    title: String,
    poiResults: List<DTOAddressInfo>,
    mapSettingsViewModel: MapSettingsViewModel,
    isLoading: Boolean,
    hasMore: Boolean,
    pageError: Boolean,
    activePresets: Set<PoiFilterPreset>,
    onPresetToggle: (PoiFilterPreset) -> Unit,
    onLoadMore: () -> Unit,
    onBackClick: () -> Unit,
    onPoiSelected: (DTOAddressInfo) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.txt_back),
                style = MaterialTheme.typography.bodyMedium,
                color = mapSettingsViewModel.appColors.AccentForeground,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onBackClick() }
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.txt_all_locations_of, title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = mapSettingsViewModel.appColors.Neutral900
                )
                Text(
                    text = if (isLoading) stringResource(R.string.txt_loading) else stringResource(R.string.txt_locations_found, poiResults.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = mapSettingsViewModel.appColors.Neutral700
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            POI_FILTER_PRESETS.forEach { preset ->
                val selected = preset in activePresets
                Text(
                    text = stringResource(preset.labelRes),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) mapSettingsViewModel.appColors.AccentForeground
                    else mapSettingsViewModel.appColors.Neutral700,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (selected) mapSettingsViewModel.appColors.AccentForeground.copy(alpha = 0.15f)
                            else mapSettingsViewModel.appColors.Neutral100
                        )
                        .clickable { onPresetToggle(preset) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 12.dp),
            thickness = 1.dp,
            color = mapSettingsViewModel.appColors.Neutral100
        )

        if (isLoading && poiResults.isEmpty()) {
            Text(
                text = stringResource(R.string.txt_locations_loading),
                style = MaterialTheme.typography.bodyMedium,
                color = mapSettingsViewModel.appColors.Neutral700,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                items(
                    items = poiResults,
                    key = { it.hashCode() }
                ) { poi ->
                    SearchResultRow(
                        addressInfo = poi,
                        mapSettingsViewModel = mapSettingsViewModel,
                        onItemSelected = onPoiSelected,
                        onBrandSelected = { }
                    )
                }
                item {
                    if (pageError) Text(stringResource(R.string.txt_locations_failed_hint), modifier = Modifier.padding(12.dp))
                    if (hasMore) TextButton(onClick = onLoadMore, enabled = !isLoading) {
                        Text(if (isLoading) stringResource(R.string.txt_loading) else if (pageError) stringResource(R.string.txt_try_again) else stringResource(R.string.txt_show_more))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RecentSearchesSection(
    historyItems: List<DTOAddressInfo>,
    homeAddress: DTOAddressInfo?,
    workAddress: DTOAddressInfo?,
    favoritesCount: Int,
    homeEtaMinutes: Int?,
    workEtaMinutes: Int?,
    mapSettingsViewModel: MapSettingsViewModel,
    onItemSelected: (DTOAddressInfo) -> Unit,
    onItemLongPressed: (DTOAddressInfo) -> Unit,
    onHomeClick: () -> Unit,
    onWorkClick: () -> Unit,
    onFavoritesClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(mapSettingsViewModel.appColors.Neutral100.copy(alpha = 0.45f))
        ) {
            FavoriteShortcutCard(
                modifier = Modifier.weight(1.15f),
                title = stringResource(R.string.txt_home),
                subtitle = homeAddress?.adres?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.txt_add_home),
                iconRes = R.drawable.ic_home,
                iconTint = mapSettingsViewModel.appColors.Neutral900,
                etaMinutes = homeEtaMinutes,
                onClick = onHomeClick
            )
            VerticalShortcutDivider()
            FavoriteShortcutCard(
                modifier = Modifier.weight(1.15f),
                title = stringResource(R.string.txt_work),
                subtitle = workAddress?.adres?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.txt_add_work),
                iconRes = R.drawable.ic_work,
                iconTint = mapSettingsViewModel.appColors.Neutral900,
                etaMinutes = workEtaMinutes,
                onClick = onWorkClick
            )
            VerticalShortcutDivider()
            FavoriteShortcutCard(
                modifier = Modifier.weight(0.9f),
                title = stringResource(R.string.txt_favorites),
                subtitle = stringResource(R.string.txt_places_count, favoritesCount),
                iconRes = R.drawable.bookmark_white,
                iconTint = Color(0xFFFF4F86),
                onClick = onFavoritesClick
            )
        }

        Text(
            text = stringResource(R.string.txt_recent_searches_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = mapSettingsViewModel.appColors.Neutral900,
            modifier = Modifier.padding(bottom = 4.dp)
        )

        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            items(
                items = historyItems,
                key = { it.hashCode() }
            ) { addressInfo ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = { onItemSelected(addressInfo) },
                            onLongClick = { onItemLongPressed(addressInfo) }
                        )
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_last_search),
                        contentDescription = stringResource(id = R.string.txt_history),
                        tint = mapSettingsViewModel.appColors.Neutral700
                    )

                    Text(
                        text = addressInfo.adres.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = mapSettingsViewModel.appColors.Neutral900,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp)
                    )
                }

                HorizontalDivider(
                    thickness = 1.dp,
                    color = mapSettingsViewModel.appColors.Neutral100
                )
            }
        }
    }
}

@Composable
internal fun FavoriteShortcutCard(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    iconRes: Int,
    iconTint: Color,
    etaMinutes: Int? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(16.dp)
            )

            Spacer(modifier = Modifier.width(4.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    FavoriteEtaLabel(
                        etaMinutes = etaMinutes,
                        fontSize = 14.sp
                    )
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun VerticalShortcutDivider() {
    androidx.compose.material.Divider(
        modifier = Modifier
            .height(56.dp)
            .width(1.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    )
}

@Composable
internal fun FavoritePlacesSection(
    homeAddress: DTOAddressInfo?,
    workAddress: DTOAddressInfo?,
    favorites: List<DTOAddressInfo>,
    favoriteEtaMinutes: Map<String, Int>,
    mapSettingsViewModel: MapSettingsViewModel,
    onBackClick: () -> Unit,
    onAddressSelected: (DTOAddressInfo) -> Unit,
    onHomeEditClick: () -> Unit,
    onHomeDeleteClick: () -> Unit,
    onWorkEditClick: () -> Unit,
    onWorkDeleteClick: () -> Unit,
    onFavoriteAddClick: () -> Unit,
    onFavoriteEditClick: (DTOAddressInfo) -> Unit,
    onFavoriteDeleteClick: (DTOAddressInfo) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.txt_favorites),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = mapSettingsViewModel.appColors.Neutral900
            )
        }

        FavoritePlaceRow(
            title = stringResource(R.string.txt_home),
            subtitle = homeAddress?.adres?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.txt_add_home),
            iconRes = R.drawable.ic_home,
            mapSettingsViewModel = mapSettingsViewModel,
            onClick = { homeAddress?.let(onAddressSelected) },
            actionText = if (homeAddress != null) stringResource(R.string.txt_edit) else stringResource(R.string.txt_add),
            onActionClick = onHomeEditClick,
            onDeleteClick = homeAddress?.let { { onHomeDeleteClick() } },
            etaMinutes = homeAddress?.let { favoriteEtaMinutes[it.etaKey()] }
        )
        FavoritePlaceRow(
            title = stringResource(R.string.txt_work),
            subtitle = workAddress?.adres?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.txt_add_work),
            iconRes = R.drawable.ic_work,
            mapSettingsViewModel = mapSettingsViewModel,
            onClick = { workAddress?.let(onAddressSelected) },
            actionText = if (workAddress != null) stringResource(R.string.txt_edit) else stringResource(R.string.txt_add),
            onActionClick = onWorkEditClick,
            onDeleteClick = workAddress?.let { { onWorkDeleteClick() } },
            etaMinutes = workAddress?.let { favoriteEtaMinutes[it.etaKey()] }
        )
        favorites.forEach { favorite ->
            FavoritePlaceRow(
                title = favorite.AdresBasligi?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.txt_favorites),
                subtitle = favorite.adres.orEmpty(),
                iconRes = R.drawable.bookmark_white,
                iconTint = Color(0xFFFF4F86),
                mapSettingsViewModel = mapSettingsViewModel,
                onClick = { onAddressSelected(favorite) },
                actionText = stringResource(R.string.txt_edit),
                onActionClick = { onFavoriteEditClick(favorite) },
                onDeleteClick = { onFavoriteDeleteClick(favorite) },
                etaMinutes = favoriteEtaMinutes[favorite.etaKey()]
            )
        }
        TextButton(onClick = onFavoriteAddClick) {
            Text(
                text = stringResource(R.string.txt_add_favorites),
                color = mapSettingsViewModel.appColors.AccentForeground
            )
        }
    }
}

@Composable
internal fun FavoritePlaceRow(
    title: String,
    subtitle: String,
    iconRes: Int,
    mapSettingsViewModel: MapSettingsViewModel,
    onClick: () -> Unit,
    actionText: String,
    onActionClick: () -> Unit,
    onDeleteClick: (() -> Unit)? = null,
    etaMinutes: Int? = null,
    iconTint: Color = mapSettingsViewModel.appColors.Neutral900
) {
    val isMenuExpanded = remember { mutableStateOf(false) }
    val dropdownTextColor = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = title,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = mapSettingsViewModel.appColors.Neutral900
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        FavoriteEtaLabel(
            etaMinutes = etaMinutes,
            modifier = Modifier.padding(end = 8.dp)
        )
        TextButton(
            onClick = {
                if (onDeleteClick != null) {
                    isMenuExpanded.value = true
                } else {
                    onActionClick()
                }
            }
        ) {
            Text(
                text = actionText,
                color = mapSettingsViewModel.appColors.AccentForeground
            )
        }
        DropdownMenu(
            expanded = isMenuExpanded.value,
            onDismissRequest = { isMenuExpanded.value = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.txt_update), color = dropdownTextColor) },
                onClick = {
                    isMenuExpanded.value = false
                    onActionClick()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.txt_delete), color = dropdownTextColor) },
                onClick = {
                    isMenuExpanded.value = false
                    onDeleteClick?.invoke()
                }
            )
        }
    }
    HorizontalDivider(color = mapSettingsViewModel.appColors.Neutral100)
}

@Composable
internal fun SearchResultsSummaryCard(
    query: String,
    resultCount: Int,
    poiCount: Int,
    mapSettingsViewModel: MapSettingsViewModel
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = stringResource(R.string.txt_results_for, query),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = mapSettingsViewModel.appColors.Neutral900
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchInfoPill(
                text = stringResource(R.string.txt_results_count, resultCount),
                background = mapSettingsViewModel.appColors.Primary100,
                textColor = mapSettingsViewModel.appColors.AccentForeground
            )
            if (poiCount > 0) {
                SearchInfoPill(
                    text = "$poiCount POI",
                    background = mapSettingsViewModel.appColors.Neutral100,
                    textColor = mapSettingsViewModel.appColors.Neutral800
                )
            }
        }
    }
}

@Composable
internal fun AllPoiResultsCard(
    query: String,
    resultCount: Int,
    mapSettingsViewModel: MapSettingsViewModel,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.txt_see_all_locations_of, query),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = mapSettingsViewModel.appColors.AccentForeground
            )
            Text(
                text = stringResource(R.string.txt_poi_locations_listed, resultCount),
                style = MaterialTheme.typography.bodySmall,
                color = mapSettingsViewModel.appColors.Neutral700
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
            tint = mapSettingsViewModel.appColors.AccentForeground,
            modifier = Modifier.size(18.dp)
        )
    }
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 12.dp),
        thickness = 1.dp,
        color = mapSettingsViewModel.appColors.Neutral100
    )
}

@Composable
internal fun SearchResultRow(
    addressInfo: DTOAddressInfo,
    mapSettingsViewModel: MapSettingsViewModel,
    onItemSelected: (DTOAddressInfo) -> Unit,
    onBrandSelected: (DTOAddressInfo) -> Unit
) {
    val isBrandResult = addressInfo.isSearchCollection()
    val hasCoord = addressInfo.hasValidCoordinates()
    val isClickable = hasCoord || isBrandResult
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = isClickable) {
                if (isBrandResult) {
                    onBrandSelected(addressInfo)
                } else {
                    onItemSelected(addressInfo)
                }
            }
            .alpha(if (isClickable) 1f else 0.55f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(mapSettingsViewModel.appColors.Neutral100),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = getPainterForTip(addressInfo.tip.toString()),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    addressInfo.searchSourceLabel()?.let { sourceLabel ->
                        SearchInfoPill(
                            text = sourceLabel,
                            background = mapSettingsViewModel.appColors.Primary100,
                            textColor = mapSettingsViewModel.appColors.AccentForeground
                        )
                    }
                    addressInfo.searchTypeLabel().takeIf { it.isNotBlank() }?.let { typeLabel ->
                        SearchInfoPill(
                            text = typeLabel,
                            background = mapSettingsViewModel.appColors.Neutral100,
                            textColor = mapSettingsViewModel.appColors.Neutral800
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = addressInfo.displayTitle(
                        fallbackAddressLabel = stringResource(R.string.txt_address)
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = mapSettingsViewModel.appColors.Neutral900,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (!isBrandResult) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = addressInfo.displaySubtitle(
                            noLocationLabel = stringResource(R.string.txt_location_not_found)
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = mapSettingsViewModel.appColors.Neutral700,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 12.dp),
            thickness = 1.dp,
            color = mapSettingsViewModel.appColors.Neutral100
        )
    }
}

@Composable
internal fun SearchInfoPill(
    text: String,
    background: Color,
    textColor: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = textColor
        )
    }
}
