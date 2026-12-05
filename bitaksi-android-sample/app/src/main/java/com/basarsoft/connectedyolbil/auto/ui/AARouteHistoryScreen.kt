package com.basarsoft.connectedyolbil.auto.ui

import android.graphics.Color
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.Header
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MapController
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.core.graphics.drawable.IconCompat
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import com.basarsoft.connectedyolbil.screens.map.logic.startRoutingProcess
import com.basarsoft.yolbil.core.MapPos

class AARouteHistoryScreen(
    carContext: CarContext,
    private val sharedPreferencesManager: SharedPreferencesManager?
) : Screen(carContext) {
    private val routeIcon by lazy {
        createBadgeCarIcon(carContext, R.drawable.ic_last_search_white, Color.rgb(239, 108, 0))
    }

    override fun onGetTemplate(): Template {
        val routes = sharedPreferencesManager?.getItem("search_history", limit = 10).orEmpty()
        val header = Header.Builder()
            .setStartHeaderAction(Action.BACK)
            .setTitle(carContext.getString(R.string.txt_aa_route_history))
            .build()

        if (routes.isEmpty()) {
            return buildEmptyHistoryTemplate(header)
        }

        val routeRows = ItemList.Builder().apply {
            routes.forEach { route ->
                addItem(routeRow(route))
            }
        }.build()

        return ListTemplate.Builder()
            .setHeader(header)
            .setSingleList(routeRows)
            .build()
    }

    private fun buildEmptyHistoryTemplate(header: Header): Template {
        val emptyContent = MessageTemplate.Builder(
            carContext.getString(R.string.txt_aa_route_history_empty)
        )
            .setHeader(header)
            .build()

        if (carContext.carAppApiLevel < 7) {
            return emptyContent
        }

        val mapActionStrip = ActionStrip.Builder()
            .addAction(mapAction(R.drawable.ic_plus) { AAMapControls.zoomIn(1f) })
            .addAction(mapAction(R.drawable.ic_minus) { AAMapControls.zoomOut(1f) })
            .addAction(
                mapAction(R.drawable.ic_app_icon) {
                    MapVMProvider.get()?.runtime?.aaFollowMyLocation = true
                    AAMapControls.recenter()
                }
            )
            .addAction(Action.PAN)
            .build()

        val mapController = MapController.Builder()
            .setMapActionStrip(mapActionStrip)
            .setPanModeListener { isInPanMode ->
                if (isInPanMode) {
                    MapVMProvider.get()?.runtime?.mapViewAA?.isDeviceOrientationFocused = false
                    MapVMProvider.get()?.runtime?.aaFollowMyLocation = false
                }
            }
            .build()

        return MapWithContentTemplate.Builder()
            .setContentTemplate(emptyContent)
            .setMapController(mapController)
            .build()
    }

    private fun routeRow(route: DTOAddressInfo): Row {
        val title = route.poiadi.orEmpty()
            .ifBlank { route.adres.orEmpty() }
            .ifBlank { route.AdresBasligi.orEmpty() }
            .ifBlank { route.mahalle.orEmpty() }
            .ifBlank { carContext.getString(R.string.txt_address) }

        val subtitle = buildSubtitle(route, title)
        return Row.Builder()
            .setTitle(title)
            .setImage(routeIcon)
            .apply {
                if (subtitle.isNotBlank()) {
                    addText(subtitle)
                }
            }
            .setOnClickListener { startRoute(route, title) }
            .build()
    }

    private fun buildSubtitle(route: DTOAddressInfo, title: String): String {
        val candidates = listOf(
            route.adres,
            route.mahalle,
            route.ilce?.takeIf(String::isNotBlank) ?: route.Ilce_Adi,
            route.il?.takeIf(String::isNotBlank) ?: route.Il_Adi
        )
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

    private fun startRoute(route: DTOAddressInfo, title: String) {
        val vm = MapVMProvider.get() ?: return
        val settings = MapVMProvider.getSettings() ?: return
        val start = AppSession.getLastKnowLocation() ?: return
        val end = MapPos(route.boylam, route.enlem)

        vm.startAdressType = start.toAppCoordinate()
        vm.endAdressType = end.toAppCoordinate()
        vm.updateSearchTextOrigin("konumum")
        vm.updateSearchTextDestination(title)

        startRoutingProcess(
            start = start,
            end = end,
            searchTextOrigin = vm.searchTextOrigin.value,
            searchTextDestination = vm.searchTextDestination.value,
            mapViewModel = vm,
            mapSettingsViewModel = settings,
            checkAndroidAuto = true
        )
        screenManager.popToRoot()
    }

    private fun mapAction(iconRes: Int, onClick: () -> Unit): Action {
        return Action.Builder()
            .setIcon(
                createActionCarIcon(carContext, iconRes)
            )
            .setOnClickListener { onClick() }
            .build()
    }
}
