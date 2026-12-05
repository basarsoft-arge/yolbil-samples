package com.basarsoft.connectedyolbil.screens.map.logic

// Seçilen bir konum (arama sonucu, POI, ev/iş markerı, haritada uzun basma) için ortak
// konum aksiyon sheet'ini (Yol Tarifi / Başlat / Kaydet) açar ve aksiyonlarını yürütür.

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.LocationSelection
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.screens.map.extensions.fitRouteOnMapSafeAdaptive
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.MapPosVector
import com.basarsoft.yolbil.vectorelements.Marker
import kotlinx.coroutines.launch

private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

// Sheet açıkken seçilen noktayı gösteren geçici pin. runtime.favoriteMarker kullanılmaz;
// o, açık bir rota önizlemesinin hedef markerı olabilir.
private var selectionPin: Marker? = null

// Seçim için Yol Tarifi / Başlat istendiyse kamera artık rota/navigasyon akışınındır.
private var locationRouteRequested = false

// Başlat ile istenen ve rotası henüz hazır olmayan navigasyonun kimliği (0 = bekleyen istek yok).
// Kullanıcı sheet'i kapatır ya da başka konum seçerse sıfırlanır; rota sonradan hazır olsa bile
// yalnızca kimliği hâlâ geçerli olan istek navigasyonu başlatabilir.
private var pendingStartRequestId = 0L
private var lastStartRequestId = 0L

// Başlat'ın rotası hazır olup navigasyon başlayana kadar true; buton bu sürede yükleniyor kalır.
val isStartingNavigationFromLocation = mutableStateOf(false)

// Kullanıcı seçilen konumun çok yakınındaysa kadrajın aşırı yakınlaşmaması için sınır kutusunun
// her eksende kapsayacağı en küçük yarı genişlik (~150 m). Zoom sabitlenmez; moveToFitBounds hesaplar.
private const val MIN_FIT_HALF_SPAN_DEGREES = 0.0015
private const val LOCATION_FIT_DURATION_SECONDS = 0.5f

/**
 * Konum aksiyon sheet'ini açar. Kayıtlı ev/iş adresine denk gelen seçimler o kayıt
 * olarak gösterilir. Kamera, sheet açıldıktan sonra kullanıcı konumu ile seçilen konumu
 * birlikte gösterecek şekilde ayarlanır (bkz. fitLocationSelectionOnMap).
 */
fun openLocationSheet(
    address: DTOAddressInfo,
    mapViewModel: MapViewModel,
    savedPlaceKey: String? = savedPlaceKeyAt(address),
    poiSource: LocationSelection.PoiSource? = null
) {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        mainHandler.post { openLocationSheet(address, mapViewModel, savedPlaceKey, poiSource) }
        return
    }
    if (address.boylam == 0.0 && address.enlem == 0.0) return

    val currentSheet = mapViewModel.currentSheet.value
    val returnSheet = when (currentSheet) {
        // Sheet açıkken yeni bir konum seçilirse ilk seçimin dönüş hedefi korunur.
        Enums.SheetType.SHEET_LOCATION_ACTIONS ->
            mapViewModel.selectedLocation.value?.returnSheet ?: Enums.SheetType.NONE
        // Rota önizlemesi açıkken (örn. haritadaki POI markerı) kapatınca önizlemeye dönülür.
        Enums.SheetType.SHEET_NAVIGATION_INFO -> currentSheet
        else -> Enums.SheetType.NONE
    }
    // Yeni konum seçildi: önceki seçim için bekleyen Başlat isteği geçersiz.
    cancelStartInProgress(mapViewModel)
    pendingStartRequestId = 0L
    isStartingNavigationFromLocation.value = false
    mapViewModel.selectedLocation.value = LocationSelection(address, savedPlaceKey, returnSheet, poiSource)
    locationRouteRequested = false

    val position = MapPos(address.boylam, address.enlem)
    if (savedPlaceKey == null) showSelectionPin(position, mapViewModel) else removeSelectionPin(mapViewModel)
    mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_LOCATION_ACTIONS)
}

/** Haritada uzun basılan nokta için sheet'i açar; adı ters geokodlama ile sonradan doldurur. */
fun openLocationSheetForMapPoint(position: MapPos, mapViewModel: MapViewModel) {
    val address = DTOAddressInfo(boylam = position.x, enlem = position.y)
    openLocationSheet(address, mapViewModel)
    mapViewModel.viewModelScope.launch {
        val result = runCatching {
            GatewaySearchService(MyApplication.instance)
                .reverseGeocode(
                    longitude = position.x,
                    latitude = position.y,
                    withGeometry = true,
                    bufferMeters = 200.0
                )
                ?.item
        }.getOrNull() ?: return@launch
        val current = mapViewModel.selectedLocation.value ?: return@launch
        // Bu arada başka bir konum seçildiyse sonuç atılır.
        if (current.address !== address) return@launch
        // Koordinat uzun basılan noktada kalır; ad ve bölge bilgisi geokodlamadan gelir.
        mapViewModel.selectedLocation.value = current.copy(
            address = result.copy(boylam = position.x, enlem = position.y)
        )
    }
}

/** Sheet'i kapatır ve açılmadan önceki sheet'e (yoksa haritaya) döner. */
fun closeLocationSheet(mapViewModel: MapViewModel) {
    // Rota istendiyse önceki önizleme zaten temizlenmiştir; ona dönülmez.
    var returnSheet = if (locationRouteRequested) {
        Enums.SheetType.NONE
    } else {
        mapViewModel.selectedLocation.value?.returnSheet ?: Enums.SheetType.NONE
    }
    // Haritaya dönerek kapanan POI seçimlerinde davranış kaynağa göre ayrılır.
    val poiSource = mapViewModel.selectedLocation.value?.poiSource
        ?.takeIf { returnSheet == Enums.SheetType.NONE }
    clearLocationSelection(mapViewModel)
    when (poiSource) {
        // Liste kapalı olduğundan aramanın POI işaretçileri temizlenir.
        LocationSelection.PoiSource.LIST ->
            stopNavigationAndClearPoiData(mapViewModel, clearSearchText = false)
        // İşaretçiler kalır, mevcut sonuçlar arama sheet'inde yeniden listelenir.
        LocationSelection.PoiSource.MAP_MARKER ->
            if (requestPoiListRestore(mapViewModel)) returnSheet = Enums.SheetType.SHEET_SELECT_SEARCHBAR
        null -> Unit
    }
    mapViewModel.updateCurrentSheetState(returnSheet)
}

/** Sheet başka bir sheet'e geçerek kapandığında seçim ve pin temizlenir. */
fun clearLocationSelection(mapViewModel: MapViewModel) {
    // Sheet kapandı (geri, kapat ya da başka sheet'e geçiş): bekleyen Başlat isteği geçersiz.
    cancelStartInProgress(mapViewModel)
    pendingStartRequestId = 0L
    isStartingNavigationFromLocation.value = false
    removeSelectionPin(mapViewModel)
    mapViewModel.selectedLocation.value = null
}

/**
 * Yol Tarifi ([startNavigationWhenReady] = false): rota önizleme ekranını açar.
 * Başlat ([startNavigationWhenReady] = true): rota hazır olunca navigasyonu doğrudan başlatır.
 */
fun startRoutingToLocation(
    selection: LocationSelection,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    startNavigationWhenReady: Boolean
) {
    locationRouteRequested = true
    removeSelectionPin(mapViewModel)
    val startRequestId = if (startNavigationWhenReady) ++lastStartRequestId else 0L
    pendingStartRequestId = startRequestId
    isStartingNavigationFromLocation.value = false
    startRoutingToSelectedPoint(
        endPos = MapPos(selection.address.boylam, selection.address.enlem),
        mapViewModel = mapViewModel,
        mapSettingsViewModel = mapSettingsViewModel,
        onRouteReady = if (startNavigationWhenReady) {
            { onStartRouteReady(startRequestId, mapViewModel, mapSettingsViewModel) }
        } else {
            null
        },
        // Ev/iş için önceki davranış korunur: hedef adı ters geokodlamadan gelir.
        destinationName = if (selection.savedPlaceKey != null) null else selection.address.routeLabel()
    )
}

/**
 * Kamerayı, kullanıcının mevcut konumu ile seçilen konumu birlikte gösterecek şekilde animasyonlu
 * olarak ayarlar. Zoom ve merkez SDK'nın moveToFitBounds'u ile hesaplanır; üst ve alt engeller
 * (status bar, bottom sheet) kadrajın dışında tutulur. Konum alınamamışsa yalnız seçilen nokta kadrajlanır.
 */
fun fitLocationSelectionOnMap(
    mapViewModel: MapViewModel,
    edgePaddingPx: Int,
    topPaddingPx: Int,
    bottomPaddingPx: Int,
    bottomObstructionPx: Int
) {
    val selection = mapViewModel.selectedLocation.value ?: return
    val mapView = mapViewModel.runtime.mapView ?: return
    // Rota hazırlanırken ya da navigasyonda mevcut kamera davranışları korunur.
    if (locationRouteRequested || mapViewModel.isLoading.value || mapViewModel.isRoutingStarted.value) return

    val target = MapPos(selection.address.boylam, selection.address.enlem)
    val points = listOfNotNull(target, AppSession.getLastKnowLocation())
    val minX = points.minOf { it.x }
    val maxX = points.maxOf { it.x }
    val minY = points.minOf { it.y }
    val maxY = points.maxOf { it.y }
    val centerX = (minX + maxX) / 2
    val centerY = (minY + maxY) / 2
    val halfX = maxOf((maxX - minX) / 2, MIN_FIT_HALF_SPAN_DEGREES)
    val halfY = maxOf((maxY - minY) / 2, MIN_FIT_HALF_SPAN_DEGREES)
    val positions = MapPosVector().apply {
        points.forEach(::add)
        add(MapPos(centerX - halfX, centerY - halfY))
        add(MapPos(centerX + halfX, centerY + halfY))
    }

    // Takip kipi açıksa kamerayı kullanıcıya geri çekmesin.
    mapView.isDeviceOrientationFocused = false
    mapViewModel.isDeviceOrientationFocused.value = false
    mapView.fitRouteOnMapSafeAdaptive(
        positions = positions,
        edgePaddingPx = edgePaddingPx,
        topPaddingPx = topPaddingPx,
        bottomPaddingPx = bottomPaddingPx,
        bottomObstructionPx = bottomObstructionPx,
        durationSeconds = LOCATION_FIT_DURATION_SECONDS,
        // Eğik (3B) görünümde kutu ekrana doğru oturmaz; kuşbakışına animasyonla geçilir.
        resetTilt = true
    )
}

// Başlat isteğinin rotası hazır (ana thread). İstek hâlâ geçerliyse navigasyon başlar.
private fun onStartRouteReady(
    requestId: Long,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    if (requestId != 0L && requestId == pendingStartRequestId) {
        pendingStartRequestId = 0L
        isStartingNavigationFromLocation.value = true
        startNavigation(mapViewModel, mapSettingsViewModel) {
            // Başlatılamadıysa buton yeniden "Başlat" olur. İptal edilmiş eski bir isteğin geç gelen
            // sonucu, bu arada verilmiş yeni bir Başlat isteğinin durumunu bozmamalı.
            if (requestId == lastStartRequestId) isStartingNavigationFromLocation.value = false
        }
        return
    }
    discardCancelledStartRoute(mapViewModel)
}

/**
 * Başlat'ın rotası hazır olup rota detayı yüklenirken vazgeçildiyse (sheet kapandı ya da başka
 * konum seçildi) hazırlığı geçersiz kılar ve çizilmiş rotayı temizler. Bu aşamada istek kimliği
 * zaten sıfırlandığından, iptal edilmezse detay gelince navigasyon kendiliğinden başlar.
 */
private fun cancelStartInProgress(mapViewModel: MapViewModel) {
    if (isStartingNavigationFromLocation.value && !mapViewModel.isRoutingStarted.value) {
        stopNavigationAndClearData(mapViewModel)
    }
}

/**
 * Kullanıcı vazgeçtikten sonra tamamlanan Başlat rotası, haritaya çizilmiş ve rota durumunu
 * (isRouting, isRouteDisplayed, navigationResult, arama metinleri) güncellemiş olur. Sheet'i
 * olmayan bu "sahipsiz" rota, önizleme sheet'i kapatılırken yapılan temizlikle kaldırılır.
 */
private fun discardCancelledStartRoute(mapViewModel: MapViewModel) {
    // Bu arada başka bir navigasyon başladıysa ona dokunulmaz.
    if (mapViewModel.isRoutingStarted.value) return
    stopNavigationAndClearData(mapViewModel)
    // Temizlik ortak marker katmanını da boşaltır; yeni seçilmiş bir konumun pini geri konur.
    mapViewModel.selectedLocation.value
        ?.takeIf { it.savedPlaceKey == null }
        ?.let { showSelectionPin(MapPos(it.address.boylam, it.address.enlem), mapViewModel) }
}

private fun DTOAddressInfo.routeLabel(): String? =
    poiadi?.trim()?.takeIf(String::isNotEmpty) ?: adres?.trim()?.takeIf(String::isNotEmpty)

private fun showSelectionPin(position: MapPos, mapViewModel: MapViewModel) {
    val runtime = mapViewModel.runtime
    removeSelectionPin(mapViewModel)
    val pin = Marker(position, destinationMarkerStyle())
    selectionPin = pin
    runtime.vectorDataSourceMarker?.add(pin)
    // startRoutingToSelectedPoint ile aynı kalıp.
    runtime.mapView?.layers?.add(runtime.vectorLayerMarker)
}

private fun removeSelectionPin(mapViewModel: MapViewModel) {
    selectionPin?.let { pin -> runCatching { mapViewModel.runtime.vectorDataSourceMarker?.remove(pin) } }
    selectionPin = null
}
