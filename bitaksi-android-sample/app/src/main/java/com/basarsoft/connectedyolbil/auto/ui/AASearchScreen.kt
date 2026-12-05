package com.basarsoft.connectedyolbil.auto.ui

// Android Auto arayuzunde kullanilan ekran composable ve ekran siniflarini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.search.GatewayPoiSearchSession
import com.basarsoft.connectedyolbil.model.dto.isSearchCollection
import com.basarsoft.connectedyolbil.model.dto.hasValidCoordinates
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.search.SearchTransactionScope
import com.basarsoft.connectedyolbil.search.clearActiveSearchTransaction
import com.basarsoft.connectedyolbil.core.prefs.appPreferences as sharedPreferencesManager
import com.basarsoft.connectedyolbil.screens.map.logic.startRoutingProcess
import com.basarsoft.yolbil.core.MapPos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException

class AASearchScreen(
    carContext: CarContext,
    private val initialQuery: String? = null
) : Screen(carContext), CoroutineScope {

    private val job = SupervisorJob()
    override val coroutineContext: CoroutineContext = Dispatchers.Main.immediate + job

    private var query = ""
    private var loading = false
    private var searchJob: Job? = null
    private var results: List<DTOAddressInfo> = emptyList()
    private var didAutoSearch = false

    init {
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                clearActiveSearchTransaction(SearchTransactionScope.ANDROID_AUTO)
                searchJob?.cancel()
                job.cancel()
            }
        })
    }

    override fun onGetTemplate(): Template {
        if (!didAutoSearch && !initialQuery.isNullOrBlank()) {
            didAutoSearch = true
            query = initialQuery
            startSearch(delayMs = 0)
        }

        val isOfflineModeEnabled = sharedPreferencesManager?.getMapState("auto_download_map") == true
        val blockSearchInput = isOfflineModeEnabled
        val cb = object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(text: String) {
                // Yazarken template'i yeniden cizmek (ozellikle loading=true) host'ta
                // arama alaninin focus'unu kaybettirip klavyeyi kapatiyor. Bu yuzden
                // burada sadece debounce ile arariz; spinner gostermeyiz.
                if (blockSearchInput) return
                if (text == query) return
                query = text
                startSearch(delayMs = 500, showLoading = false)
            }

            override fun onSearchSubmitted(text: String) {
                if (blockSearchInput) {
                    query = ""
                    invalidate()
                    return
                }
                query = text
                startSearch(0)
            }
        }

        val searchHint = if (isOfflineModeEnabled) {
            carContext.getString(R.string.txt_android_auto_offline_search_hint)
        } else {
            carContext.getString(R.string.txt_search_hint)
        }

        val builder = SearchTemplate.Builder(cb)
            .setHeaderAction(Action.BACK)
            .setActionStrip(
                ActionStrip.Builder()
                    .addAction(
                        Action.Builder()
                            .setTitle(carContext.getString(R.string.txt_history))
                            .setOnClickListener {
                                screenManager.push(AASearchHistoryScreen())
                            }
                            .build()
                    )
                    .build()
            )
            .setSearchHint(searchHint)
            .setInitialSearchText(if (blockSearchInput) "" else query)
            .setShowKeyboardByDefault(!blockSearchInput && initialQuery.isNullOrBlank())
            .setLoading(loading)

        if (!loading) {
            val itemList = ItemList.Builder().apply {
                if (blockSearchInput) {
                    addItem(
                        Row.Builder()
                            .setTitle(carContext.getString(R.string.txt_android_auto_offline_search_hint))
                            .build()
                    )
                } else if (results.isEmpty()) {
                    addItem(
                        Row.Builder()
                            .setTitle(
                                if (query.isBlank()) {
                                    carContext.getString(R.string.txt_search_to_start)
                                } else {
                                    carContext.getString(R.string.txt_no_results, query)
                                }
                            )
                            .addText(carContext.getString(R.string.txt_search_example))
                            .build()
                    )
                } else {
                    results.take(20).forEach { info ->
                        val isBrandResult = info.isSearchCollection()
                        val title = info.poiadi.orEmpty().ifBlank { info.adres.orEmpty() }
                            .ifBlank { listOf(info.mahalle, info.csb).map { it.orEmpty().trim() }.filter { it.isNotEmpty() }.joinToString(" ").ifBlank { carContext.getString(R.string.txt_address) } }
                        val sub = buildString {
                            info.mahalle.orEmpty().takeIf { it.isNotBlank() }?.let { append(it) }
                            info.ilce.orEmpty().takeIf { it.isNotBlank() }?.let { if (isNotEmpty()) append(", "); append(it) }
                            info.il.orEmpty().takeIf { it.isNotBlank() }?.let { if (isNotEmpty()) append(", "); append(it) }
                            info.tip.orEmpty().takeIf { it.isNotBlank() }?.let { if (isNotEmpty()) append(" • "); append(it) }
                        }
                        val hasCoord = info.hasValidCoordinates()
                        val sub2 = when {
                            isBrandResult -> carContext.getString(R.string.txt_show_all_locations)
                            hasCoord -> sub
                            sub.isNotBlank() -> "$sub • ${carContext.getString(R.string.txt_location_not_found)}"
                            else -> carContext.getString(R.string.txt_location_not_found)
                        }
                        addItem(Row.Builder().setTitle(title.ifBlank { carContext.getString(R.string.txt_address) }).addText(sub2.ifBlank { " " }).setOnClickListener {
                            if (isBrandResult) {
                                screenManager.push(AABrandLocationsScreen(carContext, info))
                            } else if (hasCoord) {
                                selectSearchResult(info)
                            }
                        }.build())
                    }
                }
            }.build()
            builder.setItemList(itemList)
        }
        return builder.build()
    }

    private fun startSearch(delayMs: Long, showLoading: Boolean = true) {
        searchJob?.cancel()
        if (query.isBlank()) {
            clearActiveSearchTransaction(SearchTransactionScope.ANDROID_AUTO)
            val needsRefresh = results.isNotEmpty() || loading
            results = emptyList(); loading = false
            if (needsRefresh) invalidate()
            return
        }

        if (sharedPreferencesManager?.getMapState("auto_download_map") == true) {
            results = emptyList()
            loading = false
            invalidate()
            return
        }

        searchJob = launch {
            if (delayMs > 0) delay(delayMs)
            if (showLoading) {
                loading = true
                invalidate()
            }

            val loc = withContext(Dispatchers.IO) { AppSession.getLastKnowLocation() }
            val y = loc?.y
            val x = loc?.x
            if (y == null || x == null) {
                loading = false
                CarToast.makeText(
                    carContext,
                    carContext.getString(R.string.txt_location_not_available),
                    CarToast.LENGTH_LONG
                ).show()
                invalidate()
                return@launch
            }

            try {
                val mapViewModel = MapVMProvider.get()

                val viewportWkt = mapViewModel?.let {
                    prepareAndroidAutoPoiViewport(it)
                }

                val list = GatewaySearchService(carContext).search(
                    query = query,
                    latitude = y,
                    longitude = x,
                    wkt = viewportWkt,
                    transactionScope = SearchTransactionScope.ANDROID_AUTO
                )
                results = list
            } catch (ce: CancellationException) {
                return@launch
            } catch (e: Exception) {
                results = emptyList()
                CarToast.makeText(
                    carContext,
                    carContext.getString(R.string.txt_no_internet),
                    CarToast.LENGTH_LONG
                ).show()
            } finally {
                loading = false
                invalidate()
            }
        }
    }

    private fun selectSearchResult(info: DTOAddressInfo, popToRoot: Boolean = false) {
        launch {
            val location = withContext(Dispatchers.IO) { AppSession.getLastKnowLocation() }
            val selected = GatewaySearchService(carContext).getDetail(
                item = info,
                latitude = location?.y,
                longitude = location?.x
            )?.item ?: info

            if (selected.enlem == 0.0 || selected.boylam == 0.0) {
                CarToast.makeText(
                    carContext,
                    carContext.getString(R.string.txt_location_not_found),
                    CarToast.LENGTH_SHORT
                ).show()
                return@launch
            }

            sharedPreferencesManager?.addItem(15, "search_history", selected)
            if (startRouteFromAutoSearch(selected)) {
                if (popToRoot) screenManager.popToRoot() else screenManager.pop()
            }
        }
    }

    private fun startRouteFromAutoSearch(info: DTOAddressInfo): Boolean {
        val mapViewModel = MapVMProvider.get() ?: return false
        val mapSettingsViewModel = MapVMProvider.getSettings() ?: return false

        val loc = AppSession.getLastKnowLocation() ?: return false
        val lat = info.enlem.takeIf { it != 0.0 } ?: return false
        val lng = info.boylam.takeIf { it != 0.0 } ?: return false

        val startPos = MapPos(loc.x, loc.y)
        val endPos = MapPos(lng, lat)

        mapViewModel.startAdressType = startPos.toAppCoordinate()
        mapViewModel.endAdressType = endPos.toAppCoordinate()
        mapViewModel.updateSearchTextOrigin("konumum")
        val title = info.poiadi?.takeIf { it.isNotBlank() } ?: info.adres?.takeIf { it.isNotBlank() } ?: info.mahalle?.takeIf { it.isNotBlank() } ?: "Hedef"
        mapViewModel.updateSearchTextDestination(title)

        startRoutingProcess(
            start = startPos,
            end = endPos,
            searchTextOrigin = mapViewModel.searchTextOrigin.value,
            searchTextDestination = mapViewModel.searchTextDestination.value,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel,
            checkAndroidAuto = true
        )
        return true
    }

    private inner class AASearchHistoryScreen : Screen(carContext) {

        override fun onGetTemplate(): Template {
            val history = sharedPreferencesManager
                ?.getItem("search_history", limit = 10)
                .orEmpty()

            val rows = ItemList.Builder().apply {
                if (history.isEmpty()) {
                    addItem(
                        Row.Builder()
                            .setTitle(carContext.getString(R.string.txt_no_search_history))
                            .build()
                    )
                } else {
                    history.forEach { info ->
                        addItem(historyRow(info))
                    }
                }
            }.build()

            return ListTemplate.Builder()
                .setHeaderAction(Action.BACK)
                .setTitle(carContext.getString(R.string.txt_history))
                .setSingleList(rows)
                .build()
        }

        private fun historyRow(info: DTOAddressInfo): Row {
            val title = info.poiadi.orEmpty()
                .ifBlank { info.adres.orEmpty() }
                .ifBlank { info.mahalle.orEmpty() }
                .ifBlank { carContext.getString(R.string.txt_address) }
            val subtitle = historySubtitle(info, title)

            return Row.Builder()
                .setTitle(title)
                .apply {
                    if (subtitle.isNotBlank()) {
                        addText(subtitle)
                    }
                }
                .setOnClickListener {
                    this@AASearchScreen.selectSearchResult(info, popToRoot = true)
                }
                .build()
        }

        private fun historySubtitle(info: DTOAddressInfo, title: String): String {
            val candidates = listOf(info.adres, info.mahalle, info.ilce, info.il)
            val parts = mutableListOf<String>()

            candidates.forEach { rawPart ->
                val part = rawPart?.trim().orEmpty()
                if (part.isBlank() || title.equals(part, ignoreCase = true)) return@forEach

                val visibleText = listOf(title, *parts.toTypedArray()).joinToString(", ")
                if (!visibleText.contains(part, ignoreCase = true)) {
                    parts.add(part)
                }
            }

            return parts.joinToString(", ")
        }
    }
}

private class AABrandLocationsScreen(
    carContext: CarContext,
    private val brandInfo: DTOAddressInfo
) : Screen(carContext), CoroutineScope {

    private val job = SupervisorJob()
    override val coroutineContext: CoroutineContext = Dispatchers.Main.immediate + job

    private var loading = true
    private var results: List<DTOAddressInfo> = emptyList()
    private var errorText: String? = null
    private var session: GatewayPoiSearchSession? = null
    private var nextOffset: Int? = null
    private var currentOffset: Int = 0

    init {
        loadBrandLocations()
    }

    override fun onGetTemplate(): Template {
        val title = brandInfo.poiadi.orEmpty()
            .ifBlank { brandInfo.adres.orEmpty() }
            .ifBlank { carContext.getString(R.string.app_name) }

        val builder = ListTemplate.Builder()
            .setTitle(title)
            .setHeaderAction(Action.BACK)
            .setLoading(loading)

        if (!loading) {
            val itemList = ItemList.Builder().apply {
                val message = errorText ?: if (results.isEmpty()) {
                    carContext.getString(R.string.txt_no_results, title)
                } else {
                    null
                }

                if (message != null) {
                    addItem(Row.Builder().setTitle(message).build())
                } else {
                    results.take(19).forEach { info ->
                        val rowTitle = info.poiadi.orEmpty()
                            .ifBlank { info.adres.orEmpty() }
                            .ifBlank { carContext.getString(R.string.txt_address) }
                        val subtitle = listOf(info.mahalle, info.ilce, info.il)
                            .mapNotNull { it?.takeIf(String::isNotBlank) }
                            .joinToString(", ")

                        addItem(
                            Row.Builder()
                                .setTitle(rowTitle)
                                .addText(subtitle.ifBlank { " " })
                                .setOnClickListener {
                                    selectSearchResult(info)
                                }
                                .build()
                        )
                    }
                    nextOffset?.let { offset ->
                        addItem(Row.Builder().setTitle(carContext.getString(R.string.txt_show_more)).setOnClickListener {
                            loadBrandLocations(offset)
                        }.build())
                    }
                }
                if (errorText != null) {
                    addItem(Row.Builder().setTitle(carContext.getString(R.string.txt_try_again)).setOnClickListener {
                        loadBrandLocations(currentOffset)
                    }.build())
                }
            }.build()
            builder.setSingleList(itemList)
        }

        return builder.build()
    }

    private fun loadBrandLocations(offset: Int = 0) {
        loading = true
        errorText = null
        currentOffset = offset
        invalidate()
        launch {
            try {
                if (session == null) {
                    val location = withContext(Dispatchers.IO) { AppSession.getLastKnowLocation() }
                    session = GatewaySearchService(carContext).createPoiSearchSession(
                        brandInfo, location?.y, location?.x, maxSize = 19
                    )
                }
                val page = session?.page(offset)
                results = page?.items.orEmpty()
                nextOffset = page?.nextOffset
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorText = carContext.getString(R.string.txt_no_internet)
            } finally {
                loading = false
                invalidate()
            }
        }
    }

    private fun selectSearchResult(info: DTOAddressInfo) {
        launch {
            val location = withContext(Dispatchers.IO) { AppSession.getLastKnowLocation() }
            val selected = GatewaySearchService(carContext).getDetail(
                item = info,
                latitude = location?.y,
                longitude = location?.x
            )?.item ?: info

            if (selected.enlem == 0.0 || selected.boylam == 0.0) {
                CarToast.makeText(
                    carContext,
                    carContext.getString(R.string.txt_location_not_found),
                    CarToast.LENGTH_SHORT
                ).show()
                return@launch
            }

            sharedPreferencesManager?.addItem(15, "search_history", selected)
            if (startRouteFromAutoSearch(selected)) {
                screenManager.popToRoot()
            }
        }
    }

    private fun startRouteFromAutoSearch(info: DTOAddressInfo): Boolean {
        val mapViewModel = MapVMProvider.get() ?: return false
        val mapSettingsViewModel = MapVMProvider.getSettings() ?: return false
        val location = AppSession.getLastKnowLocation() ?: return false
        val latitude = info.enlem.takeIf { it != 0.0 } ?: return false
        val longitude = info.boylam.takeIf { it != 0.0 } ?: return false

        val startPos = MapPos(location.x, location.y)
        val endPos = MapPos(longitude, latitude)
        val destinationTitle = info.poiadi?.takeIf { it.isNotBlank() }
            ?: info.adres?.takeIf { it.isNotBlank() }
            ?: carContext.getString(R.string.txt_address)

        mapViewModel.startAdressType = startPos.toAppCoordinate()
        mapViewModel.endAdressType = endPos.toAppCoordinate()
        mapViewModel.updateSearchTextOrigin("konumum")
        mapViewModel.updateSearchTextDestination(destinationTitle)

        startRoutingProcess(
            start = startPos,
            end = endPos,
            searchTextOrigin = mapViewModel.searchTextOrigin.value,
            searchTextDestination = mapViewModel.searchTextDestination.value,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel,
            checkAndroidAuto = true
        )
        return true
    }
}
