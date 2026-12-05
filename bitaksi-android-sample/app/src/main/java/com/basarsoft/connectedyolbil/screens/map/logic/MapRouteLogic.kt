package com.basarsoft.connectedyolbil.screens.map.logic

// Rota oluşturma, güncelleme ve navigasyon başlatma akışlarının ana iş mantığını taşır.

import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.MutableState
import androidx.lifecycle.viewModelScope
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.auto.nav.AANavigationUsage
import com.basarsoft.connectedyolbil.auto.sync.AAScreenUpdater
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.infrastructure.runtime.phone.PhoneMapRenderGate
import com.basarsoft.connectedyolbil.support.feedback.ToastUtils.show
import com.basarsoft.connectedyolbil.model.toAppCoordinate
import com.basarsoft.connectedyolbil.model.toMapPos
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.dto.displayTitle
import com.basarsoft.connectedyolbil.screens.map.support.ConverterUtils
import com.basarsoft.connectedyolbil.screens.map.support.MapStylesUtils
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.service.LocationTrackingService
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.MapPosVector
import com.basarsoft.yolbil.routing.NavigationResult
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.yolbil.vectorelements.BalloonPopup
import java.text.DecimalFormat
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.Marker
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [onNotStarted]: navigasyon başlatılamazsa çağrılır. */
fun startNavigation(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    onNotStarted: (() -> Unit)? = null
) {
    val runtime = mapRuntimeController
    val navRes = runtime.navigationResult ?: run {
        show(MyApplication.instance.applicationContext, MyApplication.instance.getString(R.string.txt_error_route), Toast.LENGTH_LONG)
        onNotStarted?.invoke()
        return
    }
    if (navRes.points.isEmpty) {
        show(MyApplication.instance.applicationContext, MyApplication.instance.getString(R.string.txt_error_service_route), Toast.LENGTH_LONG)
        onNotStarted?.invoke()
        return
    }

    mapViewModel.viewModelScope.launch {
            val usage = runtime.navigationUsage ?: run {
                onNotStarted?.invoke()
                return@launch
            }
            if (mapViewModel.isRoutingStarted.value) {
                onNotStarted?.invoke()
                return@launch
            }
            val started = try {
                usage.startNavigation(mapViewModel, mapSettingsViewModel)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("RouteDetails", "Navigation could not start", error)
                show(MyApplication.instance, MyApplication.instance.getString(R.string.txt_error_service_route), Toast.LENGTH_LONG)
                false
            }
            if (!started) {
                onNotStarted?.invoke()
                return@launch
            }
        withContext(Dispatchers.Main) {
            mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
            mapViewModel.updateIsRoutingStartedState(true)
            LocationTrackingService.start(MyApplication.instance)
            syncPoiClusterZoom(mapViewModel)
        }

        // Pedestrian guidance stays on the phone. Android Auto only supports the
        // vehicle navigation flow and shows an explanatory message for walking.
        if (mapViewModel.isCarMode.value && mapSettingsViewModel.vehicleType.value != 2) {
            val start = mapViewModel.startAdressType
            val end = mapViewModel.endAdressType
            if (start != null && end != null) {
                val isOffline = sharedPreferencesManager?.getMapState("auto_download_map") == true
                withContext(Dispatchers.Main) {
                    runCatching { com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.showPhoneRouteLoadingToast() }
                }
                val created = withContext(Dispatchers.Default) {
                    runCatching {
                        if (runtime.navigationUsageAA == null) {
                            runtime.navigationUsageAA = AANavigationUsage()
                        }
                        runtime.navigationUsageAA?.navigationCreateAA(
                            start.toMapPos(), end.toMapPos(), mapViewModel, mapSettingsViewModel, isOffline
                        )
                        true
                    }.getOrElse { false }
                }
                if (created) {
                    withContext(Dispatchers.Main) {
                        try {
                            runtime.navigationUsageAA?.startNavigationAA(mapViewModel, mapSettingsViewModel)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Log.w("RouteDetails", "AA navigation could not start", error)
                        }
                    }
                }
                withContext(Dispatchers.Main) {
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_MANIFEST_LIST)
                }
            } else {
                withContext(Dispatchers.Main) {
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_MANIFEST_LIST)
                }
            }
        }
    }
}

private var androidAutoHandoverInProgress = false

fun continueAndroidAutoNavigationOnPhone(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    releaseAndroidAuto: Boolean = AAMapControls.bridge == null
) {
    if (PhoneMapRenderGate.isAndroidAutoActive || androidAutoHandoverInProgress) return
    val runtime = mapRuntimeController
    val usageAA = runtime.navigationUsageAA ?: return
    val handover = usageAA.activeNavigationForPhoneHandover(mapViewModel) ?: return
    val usage = runtime.navigationUsage ?: return
    if (usage.isNavigatingWith(handover.result)) {
        if (releaseAndroidAuto) usageAA.releaseAfterPhoneHandover(mapViewModel)
        return
    }
    val mapView = runtime.mapView ?: return
    val locationSource = runtime.gpsLocationSource ?: return

    androidAutoHandoverInProgress = true
    mapViewModel.viewModelScope.launch {
        try {
            val started = try {
                usage.startExistingNavigation(
                    result = handover.result,
                    end = handover.end,
                    isOffline = handover.isOffline,
                    mapView = mapView,
                    locationSource = locationSource,
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel = mapSettingsViewModel
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("RouteDetails", "Android Auto navigation could not continue on phone", error)
                false
            }
            if (!started) return@launch
            if (releaseAndroidAuto) usageAA.releaseAfterPhoneHandover(mapViewModel)
            // Hedef markeri AA'daki guncel hedefe tasinir; telefonun onceki hedefinde kalmasin.
            runtime.favoriteMarker?.let { runtime.vectorDataSourceMarker?.remove(it) }
            runtime.favoriteMarker = Marker(handover.end, destinationMarkerStyle())
            runtime.vectorDataSourceMarker?.add(runtime.favoriteMarker)
            runtime.vectorLayerMarker?.let { layer ->
                val layerExists = (0 until mapView.layers.count()).any { mapView.layers.get(it) == layer }
                if (!layerExists) mapView.layers.add(layer)
            }
            LocationTrackingService.start(MyApplication.instance)
            syncPoiClusterZoom(mapViewModel)
        } finally {
            androidAutoHandoverInProgress = false
        }
    }
}

fun updateListVisibility(newText: String, isListVisible: MutableState<Boolean>): Boolean {
    isListVisible.value = newText.length > 1
    return isListVisible.value
}

fun onAddressSelected(
    address: DTOAddressInfo,
    isStartPoint: Boolean,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    if (isStartPoint) {
        updateStartPoint(address, mapViewModel)
    } else {
        updateEndPoint(address, mapViewModel)
        updateIntermediateStopMarkers(mapViewModel)
    }
    if (mapViewModel.startAddress.value != null && mapViewModel.endAddress.value != null) {
        val start = MapPos(mapViewModel.startAddress.value!!.boylam, mapViewModel.startAddress.value!!.enlem)
        val end = MapPos(mapViewModel.endAddress.value!!.boylam, mapViewModel.endAddress.value!!.enlem)
        mapViewModel.searchTextOrigin.value = mapViewModel.startAddress.value!!.adres.toString()
        startRoutingProcess(
            start = start,
            end = end,
            searchTextOrigin = mapViewModel.startAddress.value!!.adres.toString(),
            searchTextDestination = mapViewModel.endAddress.value!!.adres.toString(),
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel
        )
    }
}

fun addMarkerForSelectedAddress(address: DTOAddressInfo, mapViewModel: MapViewModel) {
    val runtime = mapRuntimeController
    val markerStyle = MarkerStyleBuilder().apply {
        color = com.basarsoft.yolbil.graphics.Color(0xffff5031.toInt())
        size = 30f
    }.buildStyle()
    val addressPos = MapPos(address.boylam, address.enlem)
    runtime.favoriteMarker?.let { runtime.vectorDataSourceMarker?.remove(it) }
    runtime.favoriteMarker = Marker(addressPos, markerStyle)
    runtime.vectorDataSourceMarker?.add(runtime.favoriteMarker)
    runtime.mapView?.layers?.add(runtime.vectorLayerMarker)
    mapViewModel.destinationPopupText.value = address.displayTitle(fallbackAddressLabel = MyApplication.instance.getString(R.string.txt_address))
    mapViewModel.endAdressType = addressPos.toAppCoordinate()
    updateIntermediateStopMarkers(mapViewModel)
    val focusPosWithOffset = MapPos(addressPos.x, addressPos.y - 0.001)
    runtime.mapView?.setFocusPos(focusPosWithOffset, 0.3f)
    runtime.mapView?.setZoom(18f, 0.3f)
}

fun updateStartPoint(address: DTOAddressInfo, mapViewModel: MapViewModel) {
    mapViewModel.updateStartAddress(address)
    mapViewModel.updateSearchTextOrigin("${address.adres ?: address.il}  ${address.ilce ?: ""}")
    if (address.boylam != null && address.enlem != null) {
        mapViewModel.startAdressType = MapPos(address.boylam, address.enlem).toAppCoordinate()
    }
}

fun updateEndPoint(address: DTOAddressInfo, mapViewModel: MapViewModel) {
    mapViewModel.updateEndAddress(address)
    mapViewModel.updateSearchTextDestination("${address.adres ?: address.il!!}/${address.ilce}")
    if (address.boylam != null && address.enlem != null) {
        mapViewModel.endAdressType = MapPos(address.boylam, address.enlem).toAppCoordinate()
    }
    sharedPreferencesManager?.addItem(15, "search_history", address)
}

// Haritadan hedef seçme ön koşulu (uzun basma ve marker tıklaması ortak).
internal fun canSelectDestinationFromMap(mapViewModel: MapViewModel): Boolean =
    !mapViewModel.isSelectingFavoriteLocation.value &&
        !hasActiveOrPreviewRoute(mapViewModel) &&
        mapViewModel.activeMeasureMode.value == Enums.MeasureMode.NONE

// Hedef ve ara durak ikonlarının ortak stili.
internal fun destinationMarkerStyle() = MarkerStyleBuilder().apply {
    bitmap = BitmapUtils.createBitmapFromAndroidBitmap(
        createDestinationMarkerBitmap(MyApplication.instance)
    )
    size = 35f
    placementPriority = 11
}.buildStyle()

// Çoklu seçim modunda seçilen noktayı ara durak olarak ekler (uzun basma ile ortak).
fun addMultiSelectionPointOnMap(endPos: MapPos, mapViewModel: MapViewModel) {
    val runtime = mapRuntimeController
    mapViewModel.addMultiSelectionPoint(endPos.toAppCoordinate())

    runtime.vectorDataSourceMarker?.add(Marker(endPos, destinationMarkerStyle()))
    runtime.mapView?.layers?.add(runtime.vectorLayerMarker)

    val labelPos = MapPos(endPos.x, endPos.y + 0.00008)
    val index = mapViewModel.pendingMultiSelectionPoints.size
    val initialLabel = BalloonPopup(
        labelPos,
        MapStylesUtils.NavigationStyles.getBalloonPopupLocationEndStyle(18f),
        "",
        MyApplication.instance.getString(R.string.txt_selected_point_n, index)
    )
    runtime.balloonPopupDataSource?.add(initialLabel)
}

// Araç ekranında kayıtlı adrese rota başlatır (sheet yok, favoriler listesiyle ortak).
fun startRoutingToSavedAddressOnAA(
    address: DTOAddressInfo,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
): Boolean {
    val start = AppSession.getLastKnowLocation() ?: return false
    val end = MapPos(address.boylam, address.enlem)

    startRoutingProcess(
        start = start,
        end = end,
        // AAMyPlacesScreen'in orijinal davranışı korunur; diğer akışların aksine
        // burada sabit metin kullanılıyordu.
        searchTextOrigin = "konumum",
        searchTextDestination = address.poiadi.orEmpty()
            .ifBlank { address.adres.orEmpty() }
            .ifBlank { address.mahalle.orEmpty() }
            .ifBlank { MyApplication.instance.getString(R.string.txt_address) },
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        checkAndroidAuto = true
    )
    return true
}

// Haritada seçilen noktayı hedef alıp rota başlatır (uzun basma ile ortak).
fun startRoutingToSelectedPoint(
    endPos: MapPos,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    onRouteReady: (() -> Unit)? = null,
    destinationName: String? = null
) {
    val runtime = mapRuntimeController
    mapViewModel.selectedPoiName.value = destinationName.orEmpty()
    mapViewModel.clearNavigationPreviewData()
    stopNavigationAndClearPoiData(mapViewModel, clearSearchText = false)

    val start = AppSession.getLastKnowLocation() ?: return
    mapViewModel.startAdressType = start.toAppCoordinate()
    mapViewModel.endAdressType = endPos.toAppCoordinate()

    runtime.favoriteMarker?.let { runtime.vectorDataSourceMarker?.remove(it) }
    runtime.favoriteMarker = Marker(endPos, destinationMarkerStyle())
    runtime.vectorDataSourceMarker?.add(runtime.favoriteMarker)
    runtime.mapView?.layers?.add(runtime.vectorLayerMarker)
    runtime.balloonPopupDataSource?.clear()

    val pinnedLocationLabel = destinationName?.takeIf { it.isNotBlank() }
        ?: MyApplication.instance.getString(R.string.txt_pinned_location)
    if (!destinationName.isNullOrBlank()) {
        mapViewModel.destinationPopupText.value = destinationName
        updateIntermediateStopMarkers(mapViewModel)
    }
    if (destinationName.isNullOrBlank()) mapViewModel.viewModelScope.launch {
        val result = GatewaySearchService(MyApplication.instance)
            .reverseGeocode(
                longitude = endPos.x,
                latitude = endPos.y,
                withGeometry = true,
                bufferMeters = 200.0
            )
            ?.item
        if (result == null) {
            Log.w("RouteDetails", "Reverse geocoding sonuç bulunamadı")
            return@launch
        }

        val name = result.poiadi?.trim().takeUnless { it.isNullOrEmpty() }
            ?: result.adres?.trim().takeUnless { it.isNullOrEmpty() }
        val streetLine = listOfNotNull(result.Yol_Adi, result.buildingNO).joinToString(" ").trim().takeIf { it.isNotBlank() }
        val composed = listOfNotNull(streetLine, result.Mahalle_Adi, result.Ilce_Adi, result.Il_Adi, result.Ulke_Adi)
            .joinToString(" • ")
            .trim()
        val addressText = when {
            !name.isNullOrBlank() -> name
            composed.isNotBlank() -> composed
            else -> {
                val lat = DecimalFormat("#.#####").format(endPos.y)
                val lon = DecimalFormat("#.#####").format(endPos.x)
                MyApplication.instance.getString(R.string.txt_selected_point_coords, lat, lon)
            }
        }

        mapViewModel.destinationPopupText.value = addressText
        updateIntermediateStopMarkers(mapViewModel)
    }

    startRoutingProcess(
        start = start,
        end = endPos,
        searchTextOrigin = MyApplication.instance.getString(R.string.txt_my_location),
        searchTextDestination = pinnedLocationLabel,
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        onRouteReady = onRouteReady
    )
}

fun startRoutingProcess(
    start: MapPos,
    end: MapPos,
    searchTextOrigin: String,
    searchTextDestination: String,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    checkAndroidAuto: Boolean = false,
    onRouteReady: (() -> Unit)? = null
) {
    // Mesafe ve alan ölçüm araçları aktifse kapatılıp harita temizlenir. ..
    mapViewModel.deactivateMeasure(resetSheet = onRouteReady == null)

    mapViewModel.favoriteAlternativeState.value = 0

    val runtime = mapRuntimeController
    resetCompletedIntermediateStops(mapViewModel)
    mapViewModel.updateLoadingState(true)
    mapViewModel.updateSearchTextOrigin(searchTextOrigin)
    mapViewModel.updateSearchTextDestination(searchTextDestination)
    mapViewModel.startAdressType = start.toAppCoordinate()
    mapViewModel.endAdressType = end.toAppCoordinate()
    mapViewModel.updateStartAddress(null)
    mapViewModel.updateEndAddress(null)
    // endAdressType sıradan bir var, Compose state değil; kalıcı ev/iş markerının
    // hedefle çakışıp çakışmadığı burada, hedef her değiştiğinde elle yenilenir.
    refreshSavedPlaceMarkers(mapViewModel)

    val phoneMap = runtime.mapView
    val preferAA = checkAndroidAuto && mapSettingsViewModel.vehicleType.value != 2

    if (preferAA && runtime.mapViewAA != null) {
        mapViewModel.updateSearchTextOrigin(searchTextOrigin)
        mapViewModel.updateSearchTextDestination(searchTextDestination)
        if (runtime.navigationUsageAA == null) {
            runtime.navigationUsageAA = AANavigationUsage()
        }
        val isOffline = sharedPreferencesManager?.getMapState("auto_download_map") == true
        val now = System.currentTimeMillis()
        if (runtime.aaRouteCreateInProgress || (now - runtime.aaLastRouteRequestMs) < 750L) return
        runtime.aaRouteCreateInProgress = true
        runtime.aaLastRouteRequestMs = now
        CoroutineScope(Dispatchers.IO).launch {
            val result = runCatching {
                runtime.navigationUsageAA?.navigationCreateAA(start, end, mapViewModel, mapSettingsViewModel, isOffline)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                result?.let {
                    mapViewModel.updateIsRoutingStartedState(false)
                    val info = ConverterUtils.navigationConverter(it, mapSettingsViewModel)
                    info.time?.let(mapViewModel::updateTotalTime)
                    info.distance?.let(mapViewModel::updateTotalDistance)
                    info.arrivalTime?.let(mapViewModel::updateArrivalTime)
                    val sdkFuelUsed = it.getFuelUsed()
                    if (sdkFuelUsed > 0.0) {
                        mapViewModel.totalFuelConsumption.value = String.format("%.1f L", sdkFuelUsed)
                        mapViewModel.fuelTypeStr.value = when (mapSettingsViewModel.fuelType.value) {
                            0 -> "Dizel"
                            1 -> "Benzin"
                            2 -> "LPG"
                            else -> ""
                        }
                    } else {
                        mapViewModel.totalFuelConsumption.value = ""
                        mapViewModel.fuelTypeStr.value = ""
                    }
                    mapViewModel.updateRoutingState(true)
                    runtime.navigationResult = it
                    mapViewModel.isRouteDisplayed.value = true
                    runCatching { com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.invalidate() }
                }
                mapViewModel.updateLoadingState(false)
                runtime.aaRouteCreateInProgress = false
            }
        }
    } else if (preferAA && runtime.mapViewAA == null) {
        runtime.pendingAARouteStart = start
        runtime.pendingAARouteEnd = end
        runtime.pendingAAOriginText = searchTextOrigin
        runtime.pendingAADestinationText = searchTextDestination
        mapViewModel.updateLoadingState(false)
    } else if (phoneMap != null) {
        mapViewModel.updateSearchTextOrigin(searchTextOrigin)
        mapViewModel.updateSearchTextDestination(searchTextDestination)
        startRoute(start, end, phoneMap, mapViewModel, mapSettingsViewModel, openPreviewSheet = onRouteReady == null) { result ->
            result?.let {
                AAScreenUpdater(mapViewModel).start(vehicleTypeText = MyApplication.instance.getString(R.string.txt_vehicle))
                mapViewModel.updateSearchTextOrigin(searchTextOrigin)
                mapViewModel.updateSearchTextDestination(searchTextDestination)
                val navigationInfo = ConverterUtils.navigationConverter(result, mapSettingsViewModel)
                navigationInfo.time?.let(mapViewModel::updateTotalTime)
                navigationInfo.distance?.let(mapViewModel::updateTotalDistance)
                navigationInfo.arrivalTime?.let(mapViewModel::updateArrivalTime)
                val sdkFuelUsed = result.getFuelUsed()
                if (sdkFuelUsed > 0.0) {
                    mapViewModel.totalFuelConsumption.value = String.format("%.1f L", sdkFuelUsed)
                    mapViewModel.fuelTypeStr.value = when (mapSettingsViewModel.fuelType.value) {
                        0 -> "Dizel"
                        1 -> "Benzin"
                        2 -> "LPG"
                        else -> ""
                    }
                } else {
                    mapViewModel.totalFuelConsumption.value = ""
                    mapViewModel.fuelTypeStr.value = ""
                }
                onRouteReady?.invoke()
            }
        }
    } else if (checkAndroidAuto && runtime.mapViewAA != null) {
        if (runtime.navigationUsageAA == null) {
            runtime.navigationUsageAA = AANavigationUsage()
        }
        val isOffline = sharedPreferencesManager?.getMapState("auto_download_map") == true
        val now = System.currentTimeMillis()
        if (runtime.aaRouteCreateInProgress || (now - runtime.aaLastRouteRequestMs) < 750L) return
        runtime.aaRouteCreateInProgress = true
        runtime.aaLastRouteRequestMs = now
        CoroutineScope(Dispatchers.IO).launch {
            val result = runCatching {
                runtime.navigationUsageAA?.navigationCreateAA(start, end, mapViewModel, mapSettingsViewModel, isOffline)
            }.getOrNull()
            withContext(Dispatchers.Main) {
                result?.let {
                    mapViewModel.updateIsRoutingStartedState(false)
                    val info = ConverterUtils.navigationConverter(it, mapSettingsViewModel)
                    info.time?.let(mapViewModel::updateTotalTime)
                    info.distance?.let(mapViewModel::updateTotalDistance)
                    info.arrivalTime?.let(mapViewModel::updateArrivalTime)
                    val sdkFuelUsed = it.getFuelUsed()
                    if (sdkFuelUsed > 0.0) {
                        mapViewModel.totalFuelConsumption.value = String.format("%.1f L", sdkFuelUsed)
                        mapViewModel.fuelTypeStr.value = when (mapSettingsViewModel.fuelType.value) {
                            0 -> "Dizel"
                            1 -> "Benzin"
                            2 -> "LPG"
                            else -> ""
                        }
                    } else {
                        mapViewModel.totalFuelConsumption.value = ""
                        mapViewModel.fuelTypeStr.value = ""
                    }
                    mapViewModel.updateRoutingState(true)
                    runtime.navigationResult = it
                    mapViewModel.isRouteDisplayed.value = true
                    runCatching { com.basarsoft.connectedyolbil.auto.service.AACarAppService.currentScreen?.invalidate() }
                }
                mapViewModel.updateLoadingState(false)
                runtime.aaRouteCreateInProgress = false
            }
        }
    } else {
        runtime.pendingPhoneRouteStart = start
        runtime.pendingPhoneRouteEnd = end
        runtime.pendingPhoneOriginText = searchTextOrigin
        runtime.pendingPhoneDestinationText = searchTextDestination
        mapViewModel.updateLoadingState(false)
    }
}

fun startRoute(
    start: MapPos,
    end: MapPos,
    mapView: MapView,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    openPreviewSheet: Boolean = true,
    callback: ((NavigationResult?) -> Unit)? = null
) {
    val runtime = mapRuntimeController
    val destinationLabel = mapViewModel.searchTextDestination.value
    stopNavigationAndClearData(mapViewModel, clearSearchText = false)
    if (destinationLabel.isNotBlank()) {
        mapViewModel.destinationPopupText.value = destinationLabel
    }
    runtime.favoriteMarker = Marker(end, destinationMarkerStyle())
    runtime.vectorDataSourceMarker?.add(runtime.favoriteMarker)
    if (runtime.vectorLayerMarker != null) {
        var layerExists = false
        for (i in 0 until mapView.layers.count()) {
            if (mapView.layers.get(i) == runtime.vectorLayerMarker) {
                layerExists = true
                break
            }
        }
        if (!layerExists) {
            mapView.layers.add(runtime.vectorLayerMarker)
        }
    }
    CoroutineScope(Dispatchers.IO).launch {
        val useOfflineRouting = sharedPreferencesManager?.getMapState("auto_download_map") == true
        val result: NavigationResult? = runtime.gpsLocationSource?.let {
            runtime.navigationUsage?.navigationCreate(
                mapView, start, end, useOfflineRouting, it, mapViewModel, mapSettingsViewModel,
                showAlternativeRoutes = openPreviewSheet,
                applyPreviewCamera = openPreviewSheet
            )
        }
        withContext(Dispatchers.Main) {
            result?.let {
                runtime.navigationUsage?.snapIntermediateStopsToRoute(mapViewModel, result.points)
                updateIntermediateStopMarkers(mapViewModel)
                mapViewModel.updateLoadingState(false)
                mapViewModel.updateRoutingState(true)
                mapViewModel.isRouteDisplayed.value = true
                if (openPreviewSheet) {
                    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_NAVIGATION_INFO)
                }
                runtime.navigationResult = result
                // Önizleme kamerası yalnız önizleme açılacaksa; doğrudan Başlat'ta kamera
                // navigasyonun takip kamerasına bırakılır (önizleme Başla'sıyla aynı geçiş).
                if (openPreviewSheet) {
                    mapView.isDeviceOrientationFocused = false
                    mapView.setMapRotation(0f, 0.3f)
                    mapView.setTilt(90f, 0.3f)
                }
            }
            callback?.invoke(result)
        }
    }
}

fun resetCompletedIntermediateStops(mapViewModel: MapViewModel) {
    mapViewModel.completedIntermediateStops.clear()
    mapViewModel.snappedIntermediateStopPositions.clear()
    mapViewModel.saveCompletedIntermediateStops()
    updateIntermediateStopMarkers(mapViewModel)
}

fun stopNavigationAndClearData(mapViewModel: MapViewModel, clearSearchText: Boolean = true) {
    val runtime = mapRuntimeController
    if (clearSearchText) {
        mapViewModel.updateSearchTextOrigin("")
        mapViewModel.updateSearchTextDestination("")
        mapViewModel.clearNavigationPreviewData()

        AppSession.getSharedPreferencesManager()?.let { prefs ->
            MapVMProvider.getSettings()?.let { settings ->
                val saved = prefs.getVehicleSelection()
                if (settings.vehicleType.value != saved) settings.updateTranslation(saved)
            }
        }
    }
    mapViewModel.updateRoutingState(false)
    mapViewModel.updateIsRoutingStartedState(false)
    if (!mapViewModel.isCarMode.value) {
        LocationTrackingService.stop(MyApplication.instance)
    }
    runtime.navigationUsage?.stopNavigation(mapViewModel)
    runCatching { runtime.navigationUsageAA?.stopNavigationAA(mapViewModel) }
    runCatching { runtime.navigationUsage?.snapLocationSourceProxy?.routingPoints = MapPosVector() }
    runCatching { runtime.navigationUsageAA?.snapLocationSourceProxyAA?.routingPoints?.clear() }
    runtime.locationUtils?.stopLocationUpdates()
    // AA sonradan bağlandığında temizlenen POI sonuçları yeniden çizilmesin.
    runtime.pendingAAPois = null
    runtime.vectorDataSourceMarker?.clear()
    runtime.poiDataSourceMarker?.clear()
    runtime.balloonPopupDataSource?.clear()
    runCatching { runtime.vectorDataSourceMarkerAA?.clear() }
    runCatching { runtime.poiDataSourceMarkerAA?.clear() }
    runCatching { runtime.balloonPopupDataSourceAA?.clear() }
    runtime.favoriteMarker = null
    mapViewModel.destinationPopupText.value = null
    mapViewModel.hasPoisOnMap.value = false
    syncPoiClusterZoom(mapViewModel)
    MapVMProvider.getSettings()?.updateTopSpeed("")
    mapViewModel.isRouteCreateMode.value = false
    mapViewModel.clearRouteCreatePoints()
    // clearSearchText true ise endAdressType az önce null'landı (clearNavigationPreviewData
    // içinde); kalıcı ev/iş markerı artık bir hedefle çakışmıyorsa burada geri gelir.
    refreshSavedPlaceMarkers(mapViewModel)
}

fun stopNavigationAndClearPoiData(mapViewModel: MapViewModel, clearSearchText: Boolean = true) {
    val runtime = mapRuntimeController
    // Haritadaki işaretçilerle birlikte AA için bekleyen sonuçları da temizle.
    runtime.pendingAAPois = null
    if (clearSearchText) {
        mapViewModel.updateSearchTextOrigin("")
        mapViewModel.updateSearchTextDestination("")
    }
    runtime.poiDataSourceMarker?.clear()
    runtime.balloonPopupDataSource?.clear()
    runCatching { runtime.poiDataSourceMarkerAA?.clear() }
    runCatching { runtime.balloonPopupDataSourceAA?.clear() }
    mapViewModel.hasPoisOnMap.value = false
}

fun clearRouteAndUpdateMarkers(mapViewModel: MapViewModel) {
    val runtime = mapRuntimeController
    mapViewModel.isRouteDisplayed.value = false
    mapViewModel.updateRoutingState(false)
    runtime.navigationUsage?.stopNavigation(mapViewModel)
    runCatching { runtime.navigationUsageAA?.stopNavigationAA(mapViewModel) }
    runtime.balloonPopupDataSource?.clear()
    runCatching { runtime.balloonPopupDataSourceAA?.clear() }
    mapViewModel.snappedIntermediateStopPositions.clear()
    mapViewModel.updateTotalTime("")
    mapViewModel.updateTotalDistance("")
    mapViewModel.updateArrivalTime("")
    updateIntermediateStopMarkers(mapViewModel)
}

fun confirmMultiSelection(mapViewModel: MapViewModel, mapSettingsViewModel: MapSettingsViewModel) {
    val points = mapViewModel.pendingMultiSelectionPoints.toList()
    if (points.isEmpty()) return
    mapViewModel.clearRouteCreatePoints()
    points.forEachIndexed { index, mapPos ->
        val addressInfo = DTOAddressInfo(
            adres = MyApplication.instance.getString(R.string.txt_map_point_n, index + 1),
            KapiNo = "",
            Mahalle_Adi = "",
            Ilce_Adi = "",
            Il_Adi = "",
            enlem = mapPos.y,
            boylam = mapPos.x,
            Yol_Adi = ""
        )
        mapViewModel.addRouteCreatePoint(addressInfo)
    }
    mapViewModel.isMultiSelectionMode.value = false
    mapViewModel.clearMultiSelectionPoints()
    buildRouteFromAddressList(mapViewModel, mapSettingsViewModel)
}

fun buildRouteFromAddressList(mapViewModel: MapViewModel, mapSettingsViewModel: MapSettingsViewModel) {
    val points = mapViewModel.routeCreatePoints.toList()
    if (points.isEmpty()) return
    val start = AppSession.getLastKnowLocation() ?: return
    if (points.size == 1) {
        val end = MapPos(points[0].boylam, points[0].enlem)
        mapViewModel.intermediateStopPositions.clear()
        mapViewModel.isRouteCreateMode.value = false
        mapViewModel.clearRouteCreatePoints()
        startRoutingProcess(
            start = start,
            end = end,
            searchTextOrigin = MyApplication.instance.getString(R.string.txt_my_location),
            searchTextDestination = points[0].adres ?: MyApplication.instance.getString(R.string.txt_selected_destination),
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel
        )
        return
    }
    mapViewModel.isTspCalculating.value = true
    val liveTraffic = true
    com.basarsoft.connectedyolbil.screens.map.support.TspService.calculateOptimizedRoute(
        points = points,
        currentPosition = start,
        liveTraffic = liveTraffic,
        costType = 1,
        onSuccess = { tspResult, optimizedPoints ->
            mapViewModel.isTspCalculating.value = false
            mapViewModel.tspOptimizationDistance.value = tspResult.getDistance()
            mapViewModel.tspOptimizationDuration.value = tspResult.getDuration()
            Log.d("TSP", "Route optimized: ${optimizedPoints.size} points, Distance: ${tspResult.getDistance()}m, Duration: ${tspResult.getDuration()}s")
            val end = MapPos(optimizedPoints.last().boylam, optimizedPoints.last().enlem)
            mapViewModel.intermediateStopPositions.clear()
            if (optimizedPoints.size > 1) {
                for (i in 0 until optimizedPoints.size - 1) {
                    val p = optimizedPoints[i]
                    mapViewModel.intermediateStopPositions.add(MapPos(p.boylam, p.enlem).toAppCoordinate())
                }
            }
            mapViewModel.isRouteCreateMode.value = false
            mapViewModel.clearRouteCreatePoints()
            startRoutingProcess(
                start = start,
                end = end,
                searchTextOrigin = MyApplication.instance.getString(R.string.txt_my_location),
                searchTextDestination = optimizedPoints.last().adres ?: MyApplication.instance.getString(R.string.txt_selected_destination),
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel
            )
        },
        onError = { errorMessage ->
            mapViewModel.isTspCalculating.value = false
            Log.e("TSP", "Optimization failed: $errorMessage. Using original order.")
            Toast.makeText(MyApplication.instance, MyApplication.instance.getString(R.string.txt_route_optimization_failed), Toast.LENGTH_SHORT).show()
            val end = MapPos(points.last().boylam, points.last().enlem)
            mapViewModel.intermediateStopPositions.clear()
            if (points.size > 1) {
                for (i in 0 until points.size - 1) {
                    val p = points[i]
                    mapViewModel.intermediateStopPositions.add(MapPos(p.boylam, p.enlem).toAppCoordinate())
                }
            }
            mapViewModel.isRouteCreateMode.value = false
            mapViewModel.clearRouteCreatePoints()
            startRoutingProcess(
                start = start,
                end = end,
                searchTextOrigin = MyApplication.instance.getString(R.string.txt_my_location),
                searchTextDestination = points.last().adres ?: MyApplication.instance.getString(R.string.txt_selected_destination),
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel
            )
        }
    )
}
