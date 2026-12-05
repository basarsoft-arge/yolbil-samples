package com.basarsoft.connectedyolbil.auto.ui

// Android Auto arayuzunde kullanilan ekran composable ve ekran siniflarini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.os.Handler
import android.os.Looper
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.*
import androidx.core.graphics.drawable.IconCompat
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.auto.support.FavoriteEtaService
import com.basarsoft.connectedyolbil.auto.support.etaKey
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.connectedyolbil.screens.map.support.formatDurationMinutes

class AAMenuScreen(
    carContext: CarContext,
    private val sharedPreferencesManager: SharedPreferencesManager?
) : Screen(carContext) {
    private var etaMinutesByFavoriteKey: Map<String, Int> = emptyMap()
    private var etaLoadedSignature: String? = null
    private var etaLoadingSignature: String? = null

    override fun onGetTemplate(): Template {
        val vm = MapVMProvider.get()
        val settings = MapVMProvider.getSettings()

        val home = sharedPreferencesManager?.getItem("home") ?: emptyList()
        val work = sharedPreferencesManager?.getItem("work") ?: emptyList()
        val favorites = sharedPreferencesManager?.getItem("favorites") ?: emptyList()
        val recents = sharedPreferencesManager?.getItem("search_history", 10) ?: emptyList()
        scheduleEtaRefresh(home, work, favorites, settings)

        val sections = mutableListOf<SectionedItemList>()

        // Favoriler listesi
        val favListBuilder = ItemList.Builder().apply {
            home.firstOrNull()?.let { info ->
                addItem(rowFor(info, R.drawable.ic_home_white, true) { startRoute(info, vm, settings) })
            }
            work.firstOrNull()?.let { info ->
                addItem(rowFor(info, R.drawable.ic_work_white, true) { startRoute(info, vm, settings) })
            }
            favorites.forEach { info ->
                addItem(rowFor(info, R.drawable.bookmark_white, true) { startRoute(info, vm, settings) })
            }
        }

        if (favListBuilder.build().items.isEmpty()) {
            favListBuilder.addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.txt_add_favorite_address_phone))
                    .addText(carContext.getString(R.string.txt_no_favorite_address))
                    .build()
            )
        }
        sections.add(
            SectionedItemList.create(
                favListBuilder.build(),
                carContext.getString(R.string.txt_favorite_location)
            )
        )

        // Geçmiş listesi
        val recentListBuilder = ItemList.Builder().apply {
            home.firstOrNull()?.let { info ->
                addItem(rowFor(info, R.drawable.ic_home_white) { startRoute(info, vm, settings) })
            }
            work.firstOrNull()?.let { info ->
                addItem(rowFor(info, R.drawable.ic_work_white) { startRoute(info, vm, settings) })
            }
            recents.forEach { info ->
                addItem(rowFor(info, R.drawable.ic_last_search_white) { startRoute(info, vm, settings) })
            }
        }

        if (recentListBuilder.build().items.isEmpty()) {
            recentListBuilder.addItem(
                Row.Builder()
                    .setTitle(carContext.getString(R.string.txt_no_history_address))
                    .addText(carContext.getString(R.string.txt_no_search_history))
                    .build()
            )
        }

        sections.add(
            SectionedItemList.create(
                recentListBuilder.build(),
                carContext.getString(R.string.txt_search_history)
            )
        )

        // Template oluştur
        val builder = ListTemplate.Builder()
            .setHeaderAction(Action.BACK)
            .setTitle(carContext.getString(R.string.app_name))

        sections.forEach { builder.addSectionedList(it) }

        return builder.build()
    }

    private fun rowFor(
        info: DTOAddressInfo,
        iconRes: Int,
        showEta: Boolean = false,
        onClick: () -> Unit
    ): Row {
        val rawTitle = info.poiadi?.takeIf { !it.isNullOrBlank() }
            ?: info.adres?.takeIf { !it.isNullOrBlank() }
            ?: listOfNotNull(info.mahalle, info.ilce, info.il).joinToString(" ").ifBlank { carContext.getString(R.string.txt_place_location) }
        val etaSuffix = if (showEta) {
            etaMinutesByFavoriteKey[info.etaKey()]?.let { formatDurationMinutes(it) }
        } else {
            null
        }
        val title = if (etaSuffix.isNullOrBlank()) rawTitle else "$rawTitle • $etaSuffix"

        val sub = buildString {
            info.mahalle?.takeIf { it.isNotBlank() }?.let { append(it) }
            info.ilce?.takeIf { it.isNotBlank() }?.let { if (isNotEmpty()) append(", "); append(it) }
            info.il?.takeIf { it.isNotBlank() }?.let { if (isNotEmpty()) append(", "); append(it) }
        }

        return Row.Builder()
            .setTitle(title)
            .addText(sub.ifBlank { " " })
            .setImage(CarIcon.Builder(IconCompat.createWithResource(carContext, iconRes)).build())
            .setOnClickListener { onClick() }
            .build()
    }

    private fun startRoute(info: DTOAddressInfo, vm: MapViewModel?, settings: MapSettingsViewModel?) {
        if (vm == null || settings == null) return
        val lat = info.enlem ?: return
        val lng = info.boylam ?: return
        val start = AppSession.getLastKnowLocation() ?: return
        val end = MapPos(lng, lat)
        vm.startAdressType = start.toAppCoordinate()
        vm.endAdressType = end.toAppCoordinate()
        vm.updateSearchTextOrigin("konumum")
        val title = info.poiadi?.takeIf { it.isNotBlank() }
            ?: info.adres?.takeIf { it.isNotBlank() }
            ?: info.mahalle?.takeIf { it.isNotBlank() }
            ?: "Hedef"
        vm.updateSearchTextDestination(title)

        com.basarsoft.connectedyolbil.screens.map.logic.startRoutingProcess(
            start = start,
            end = end,
            searchTextOrigin = vm.searchTextOrigin.value,
            searchTextDestination = vm.searchTextDestination.value,
            mapViewModel = vm,
            mapSettingsViewModel = settings,
            checkAndroidAuto = true
        )
        runCatching { screenManager.pop() }
    }

    private fun scheduleEtaRefresh(
        home: List<DTOAddressInfo>,
        work: List<DTOAddressInfo>,
        favorites: List<DTOAddressInfo>,
        settings: MapSettingsViewModel?
    ) {
        val currentLocation = AppSession.getLastKnowLocation()
            ?: AppSession.getLastKnowLocationBackground()
            ?: return
        val favoriteItems = buildList {
            home.firstOrNull()?.let(::add)
            work.firstOrNull()?.let(::add)
            addAll(favorites)
        }.filter { it.enlem != 0.0 || it.boylam != 0.0 }

        if (favoriteItems.isEmpty()) {
            etaMinutesByFavoriteKey = emptyMap()
            etaLoadedSignature = null
            etaLoadingSignature = null
            return
        }

        val liveTraffic = settings?.routeTraffic?.value ?: true
        val profile = listOf("car", "truck", "pedestrian")
            .getOrElse(settings?.vehicleType?.value ?: 0) { "car" }
        val avoidPrivateRoads = settings?.avoidPrivateRoad?.value ?: false
        val signature = buildEtaSignature(currentLocation, favoriteItems, liveTraffic, profile, avoidPrivateRoads)
        if (etaLoadedSignature == signature || etaLoadingSignature == signature) return

        etaLoadingSignature = signature
        FavoriteEtaService.fetchFavoriteEtas(
            favorites = favoriteItems,
            currentPosition = currentLocation,
            liveTraffic = liveTraffic,
            profile = profile,
            avoidPrivateRoads = avoidPrivateRoads,
            onSuccess = { etaMap ->
                etaMinutesByFavoriteKey = etaMap
                etaLoadedSignature = signature
                etaLoadingSignature = null
                Handler(Looper.getMainLooper()).post { invalidate() }
            },
            onError = {
                etaMinutesByFavoriteKey = emptyMap()
                etaLoadingSignature = null
                Handler(Looper.getMainLooper()).post { invalidate() }
            }
        )
    }

    private fun buildEtaSignature(
        currentLocation: MapPos,
        favorites: List<DTOAddressInfo>,
        liveTraffic: Boolean,
        profile: String,
        avoidPrivateRoads: Boolean
    ): String {
        val locationKey = "%.5f,%.5f".format(currentLocation.x, currentLocation.y)
        val favoriteKey = favorites.joinToString("|") { "${it.etaKey()}:${it.boylam},${it.enlem}" }
        return "$locationKey|$favoriteKey|traffic=$liveTraffic|profile=$profile|privateRoads=$avoidPrivateRoads"
    }
}
