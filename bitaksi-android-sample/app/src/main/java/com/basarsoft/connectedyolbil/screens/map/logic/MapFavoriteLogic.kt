package com.basarsoft.connectedyolbil.screens.map.logic

// Favori konum ekleme, düzenleme ve seçim akışına ait işlevleri toplar.

import android.util.Log
import com.basarsoft.connectedyolbil.infrastructure.map.events
import com.basarsoft.connectedyolbil.infrastructure.map.MapEventDispatcher
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.yolbil.graphics.Bitmap
import com.basarsoft.yolbil.ui.MapClickInfo
import com.basarsoft.yolbil.ui.MapEventListener
import com.basarsoft.yolbil.ui.MapInteractionInfo
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.Marker
import kotlinx.coroutines.launch

private var editingFavoriteSnapshot: DTOAddressInfo? = null

/** Favori secimi kipinin harita dinleyicisi; kip kapandiginda cikarilir. */
private var favoriteMapEventHandler: MapEventDispatcher.Handler? = null

fun addMarkerForFavorites(
    path: String,
    buttonState: Int,
    mapViewModel: MapViewModel,
    initialLat: Double? = null,
    initialLon: Double? = null
) {
    editingFavoriteSnapshot = null
    val markerBitmap: Bitmap = BitmapUtils.loadBitmapFromAssets(path)
    val markerStyleBuilder = com.basarsoft.yolbil.styles.MarkerStyleBuilder()
    markerStyleBuilder.bitmap = markerBitmap
    markerStyleBuilder.size = 50f
    val markerStyle = markerStyleBuilder.buildStyle()
    val initialPosition = if (initialLat != null && initialLon != null) {
        MapPos(initialLon, initialLat)
    } else {
        AppSession.getLastKnowLocation()
    }

    if (mapViewModel.runtime.favoriteMarker != null) {
        mapViewModel.runtime.vectorDataSourceMarker?.remove(mapViewModel.runtime.favoriteMarker)
    }
    mapViewModel.runtime.favoriteMarker = Marker(initialPosition, markerStyle)
    mapViewModel.runtime.vectorDataSourceMarker?.add(mapViewModel.runtime.favoriteMarker)
    mapViewModel.runtime.mapView?.layers?.add(mapViewModel.runtime.vectorLayerMarker)
    mapViewModel.updateSelectingFavoriteLocation(true)
    mapViewModel.updateFavoriteClickedButtonState(buttonState)
    mapViewModel.updateButtonOffsetY((-200).dp)
    mapViewModel.updateFavoriteLocationText(MyApplication.instance.getString(R.string.txt_my_location))
    // Favori secimi kipi: acikken dokunmalari tuketir, kapandiginda dagiticidan
    // cikarilir (bkz. stopFavoriteLocationPicking). Eskiden mapEventListener'a
    // dogrudan atandigi icin kip kapandiktan sonra da dokunmalari yakalamaya devam
    // ediyor, ustelik harita kurulumundaki yon takibi davranisini dusuruyordu.
    favoriteMapEventHandler?.let { mapViewModel.runtime.mapView?.events()?.remove(it) }
    favoriteMapEventHandler = object : MapEventDispatcher.Handler() {
        override fun onMapInteraction(mapInteractionInfo: MapInteractionInfo) {
            if (mapInteractionInfo.isPanAction || mapInteractionInfo.isZoomAction) {
                mapViewModel.runtime.mapView?.isDeviceOrientationFocused = false
                mapViewModel.isDeviceOrientationFocused.value = false
            }
        }

        override fun onMapClicked(mapClickInfo: MapClickInfo): Boolean {
            mapViewModel.runtime.favoriteMarker?.setPos(mapClickInfo.clickPos)
            mapViewModel.viewModelScope.launch {
                val addressInfo = GatewaySearchService(MyApplication.instance)
                    .reverseGeocode(
                        longitude = mapClickInfo.clickPos.x,
                        latitude = mapClickInfo.clickPos.y,
                        withGeometry = true,
                        bufferMeters = 200.0
                    )
                    ?.item
                    ?.copy()
                    ?: DTOAddressInfo()

                when (mapViewModel.favoriteClickedButtonState.value) {
                    0 -> addressInfo.AdresBasligi = "Ev"
                    1 -> addressInfo.AdresBasligi = "İş"
                    else -> addressInfo.AdresBasligi = "Favoriler"
                }
                val selectedPos = mapViewModel.runtime.favoriteMarker?.geometry?.centerPos
                    ?: mapClickInfo.clickPos

                addressInfo.boylam = selectedPos.x
                addressInfo.enlem = selectedPos.y
                addressInfo.il = addressInfo.Il_Adi ?: addressInfo.il
                addressInfo.ilce = addressInfo.Ilce_Adi ?: addressInfo.ilce
                addressInfo.mahalle = addressInfo.Mahalle_Adi ?: addressInfo.mahalle
                if (addressInfo.adres.isNullOrBlank()) {
                    addressInfo.adres = listOfNotNull(addressInfo.Yol_Adi, addressInfo.Mahalle_Adi, addressInfo.Ilce_Adi)
                        .joinToString(" ")
                        .trim()
                        .ifBlank { null }
                }
                if (addressInfo.adres.isNullOrBlank()) {
                    Log.e("MapFavoriteLogic", "Reverse geocode returned empty address")
                }
                mapViewModel.updateFavoriteAddress(addressInfo)
                mapViewModel.updateFavoriteLocationText(addressInfo.adres.orEmpty())
            }
            return true
        }
    }
    mapViewModel.runtime.mapView?.events()?.add(favoriteMapEventHandler!!)
}

/** Favori secimi kipini kapatir; dokunmalar yeniden alttaki kiplere gider. */
fun stopFavoriteLocationPicking(mapViewModel: MapViewModel) {
    favoriteMapEventHandler?.let { mapViewModel.runtime.mapView?.events()?.remove(it) }
    favoriteMapEventHandler = null
}

fun saveFavorite(mapViewModel: MapViewModel) {
    val favoriteAddress = mapViewModel.favoriteAddress.value ?: return

    when (mapViewModel.favoriteClickedButtonState.value) {
        0 -> {
            sharedPreferencesManager?.addItem(1, "home", favoriteAddress)
        }
        1 -> {
            sharedPreferencesManager?.addItem(1, "work", favoriteAddress)
        }
        2 -> {
            editingFavoriteSnapshot?.let { oldFavorite ->
                sharedPreferencesManager?.removeItem("favorites", oldFavorite)
            }
            sharedPreferencesManager?.addItem(15, "favorites", favoriteAddress)
        }
    }
    editingFavoriteSnapshot = null
    stopFavoriteLocationPicking(mapViewModel)
    mapViewModel.updateSelectingFavoriteLocation(false)
    mapViewModel.updateButtonOffsetY(0.dp)
    mapViewModel.runtime.favoriteMarker?.let { marker ->
        mapViewModel.runtime.vectorDataSourceMarker?.remove(marker)
    }
    mapViewModel.runtime.favoriteMarker = null
    mapViewModel.updateCurrentSheetState(com.basarsoft.connectedyolbil.constants.Enums.SheetType.NONE)
}

fun handleAddressSelection(
    address: DTOAddressInfo,
    mapView: MapView,
    favoriteMarker: Marker?,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    onAddressSelectedCallback: (DTOAddressInfo) -> Unit
) {
    val enlem = address.enlem ?: return
    val boylam = address.boylam ?: return

    if (mapViewModel.isSelectingFavoriteLocation.value) {
        when (mapViewModel.favoriteClickedButtonState.value) {
            0 -> address.AdresBasligi = "Ev"
            1 -> address.AdresBasligi = "İş"
            else -> address.AdresBasligi = "Favoriler"
        }
        mapViewModel.updateFavoriteLocationText(address.adres.toString())
        mapViewModel.updateFavoriteAddress(address)
        val mapPos = MapPos(address.boylam, address.enlem)
        favoriteMarker?.setPos(mapPos)
        mapView.setFocusPos(mapPos, 1f)
    } else {
        mapViewModel.isFromToFlowActive.value = false
        mapViewModel.runtime.favoriteMarker?.let {
            mapViewModel.runtime.vectorDataSourceMarker?.remove(it)
            mapViewModel.runtime.vectorDataSourceMarkerAA?.remove(it)
        }
        mapViewModel.runtime.favoriteMarker = null
        sharedPreferencesManager?.addItem(15, "search_history", address)
        // Önce konum aksiyon sheet'i açılır; rota önizlemesi (Yol Tarifi) ya da doğrudan
        // navigasyon (Başlat) oradan başlatılır.
        openLocationSheet(address, mapViewModel)
    }
    onAddressSelectedCallback(address)
}

fun addMarkerForFavoritesFromExisting(
    path: String,
    buttonState: Int,
    mapViewModel: MapViewModel,
    existing: DTOAddressInfo,
    mapSettingsViewModel: MapSettingsViewModel
) {
    val lat = existing.enlem
    val lon = existing.boylam
    if (lat == null || lon == null) {
        addMarkerForFavorites(path, buttonState, mapViewModel)
        return
    }
    mapSettingsViewModel.isEditFavoriteMode.value = true
    addMarkerForFavorites(path, buttonState, mapViewModel, initialLat = lat, initialLon = lon)
    editingFavoriteSnapshot = if (buttonState == 2) existing.copy() else null
    val pos = MapPos(lon, lat)
    mapViewModel.runtime.mapView?.apply {
        isDeviceOrientationFocused = false
        setFocusPos(pos, 0.3f)
        setZoom(15f, 0.3f)
        setTilt(90f, 0.3f)
    }
    mapViewModel.runtime.mapView?.post {
        mapViewModel.runtime.favoriteMarker?.setPos(pos)
    }
    mapViewModel.updateFavoriteLocationText(existing.adres ?: " ")
    mapViewModel.updateFavoriteAddress(existing)
}
