package com.basarsoft.connectedyolbil.screens.map.logic

// Kayıtlı ev ve iş adreslerinin haritada kalıcı marker olarak gösterilmesini ve
// markera tıklanınca konum aksiyon sheet'inin açılmasını yönetir.

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.basarsoft.connectedyolbil.auto.controls.AAMapControls
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.AppCoordinate
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.Variant
import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import com.basarsoft.yolbil.layers.VectorElementEventListener
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.styles.MarkerStyle
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import com.basarsoft.yolbil.ui.VectorElementClickInfo
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.Marker

private const val SAVED_PLACE_TAG = "SavedPlaceMarkers"
private const val SAVED_PLACE_KEY_META = "savedPlaceKey"

// Seçim pini ile birebir aynı ikon ve boyut.
private const val SAVED_PLACE_MARKER_SIZE = 50f
private const val HOME_MARKER_ASSET = "home_marker2.png"
private const val WORK_MARKER_ASSET = "business_marker2.png"

// favoriteClickedButtonState: 0 = ev, 1 = iş, 2 = favoriler.
private const val BUTTON_STATE_HOME = 0
private const val BUTTON_STATE_WORK = 1

// Arama sonucu GatewaySearchService.getDetail'dan geçince koordinat birkaç metre
// kayabilir (bkz. mergeSearchItem); bu yüzden projedeki "aynı koordinat" kontrollerinin
// 1e-6'sı yerine, aynı yer sayılacak kadar geniş bir tolerans kullanılır.
private const val SAME_PLACE_THRESHOLD_DEGREES = 0.0005

private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

// Asset'ten üretilen stiller bir kez hazırlanıp saklanır.
private val savedPlaceStyles = mutableMapOf<String, MarkerStyle>()

// Markerlar ortak vectorDataSourceMarker'da tutulmaz; orada birçok yerde clear() çağrılıyor.
// Katman diğer overlay katmanlarından önce eklenir ki ikonlar POI ve hedef markerlarının altında kalsın.
fun attachSavedPlaceLayer(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    forAA: Boolean = false
) {
    val runtime = mapViewModel.runtime
    val isMapReady = if (forAA) runtime.mapViewAA != null else runtime.mapView != null
    if (!isMapReady) {
        Log.w(SAVED_PLACE_TAG, "Harita henüz hazır değil (forAA=$forAA); katman eklenmedi.")
        return
    }

    if (forAA) {
        if (runtime.savedPlaceDataSourceAA == null) {
            runtime.savedPlaceDataSourceAA = LocalVectorDataSource(EPSG4326())
        }
        runtime.savedPlaceLayerAA?.let { runCatching { runtime.mapViewAA?.layers?.remove(it) } }
        runtime.savedPlaceLayerAA = VectorLayer(runtime.savedPlaceDataSourceAA).also { layer ->
            layer.vectorElementEventListener =
                SavedPlaceClickListener(mapViewModel, mapSettingsViewModel, forAA = true)
            runCatching { runtime.mapViewAA?.layers?.add(layer) }
        }
    } else {
        if (runtime.savedPlaceDataSource == null) {
            runtime.savedPlaceDataSource = LocalVectorDataSource(EPSG4326())
        }
        runtime.savedPlaceLayer?.let { runCatching { runtime.mapView?.layers?.remove(it) } }
        runtime.savedPlaceLayer = VectorLayer(runtime.savedPlaceDataSource).also { layer ->
            layer.vectorElementEventListener =
                SavedPlaceClickListener(mapViewModel, mapSettingsViewModel, forAA = false)
            runCatching { runtime.mapView?.layers?.add(layer) }
        }
    }

    refreshSavedPlaceMarkers(mapViewModel)
}

// Rota katmanları (önizleme dahil) üstte kalır; marker altında kalmasın diye öne taşınır.
fun bringSavedPlaceLayerToFront(mapViewModel: MapViewModel, forAA: Boolean = false) {
    val runtime = mapViewModel.runtime
    val layer = if (forAA) runtime.savedPlaceLayerAA else runtime.savedPlaceLayer
    val isMapReady = if (forAA) runtime.mapViewAA != null else runtime.mapView != null
    if (layer == null || !isMapReady) return

    runCatching {
        if (forAA) {
            runtime.mapViewAA?.layers?.remove(layer)
            runtime.mapViewAA?.layers?.add(layer)
        } else {
            runtime.mapView?.layers?.remove(layer)
            runtime.mapView?.layers?.add(layer)
        }
    }.onFailure {
        Log.w(SAVED_PLACE_TAG, "Katmanı üste taşırken hata: ${it.message}")
    }
}

// Ev/iş markerına tıklanınca telefonda ortak konum aksiyon sheet'i açılır; araç ekranında
// ise favoriler listesinden Ev/İş'e dokunmakla aynı akış çalışır.
private class SavedPlaceClickListener(
    private val mapViewModel: MapViewModel,
    private val mapSettingsViewModel: MapSettingsViewModel,
    private val forAA: Boolean
) : VectorElementEventListener() {

    override fun onVectorElementClicked(vectorElementClickInfo: VectorElementClickInfo): Boolean {
        // Rota her zaman kayıtlı adresin tam koordinatına göre alınır; tıklanan markerın
        // ekrandaki (render edilmiş) geometrisi değil, SharedPreferences'taki güncel kayıt kullanılır.
        val preferenceKey = clickedSavedPlaceKey(vectorElementClickInfo) ?: return false
        val address = savedPlaceAddress(preferenceKey) ?: return false

        if (forAA) {
            return startRoutingToSavedAddressOnAA(address, mapViewModel, mapSettingsViewModel)
        }

        // Telefonda uzun basmayla aynı ön koşul; izin verilmeyen durumlarda dokunma haritaya bırakılır.
        if (!canSelectDestinationFromMap(mapViewModel)) return false

        if (mapViewModel.isMultiSelectionMode.value) {
            // Uzun basmanın bu moddaki davranışı: noktayı ara durak olarak ekle.
            addMultiSelectionPointOnMap(MapPos(address.boylam, address.enlem), mapViewModel)
            return true
        }

        openLocationSheet(address, mapViewModel, savedPlaceKey = preferenceKey)
        return true
    }
}

fun savedPlaceAddress(preferenceKey: String): DTOAddressInfo? =
    sharedPreferencesManager?.getItem(preferenceKey)?.firstOrNull()?.takeIf { it.hasCoordinate() }

// Seçilen konum kayıtlı ev/iş adresine denk geliyorsa o kaydın anahtarını döndürür.
internal fun savedPlaceKeyAt(address: DTOAddressInfo): String? {
    if (!address.hasCoordinate()) return null
    val coordinate = AppCoordinate(address.boylam, address.enlem)
    return listOf(SharedPreferencesManager.KEY_HOME, SharedPreferencesManager.KEY_WORK)
        .firstOrNull { key -> savedPlaceAddress(key)?.isAt(coordinate) == true }
}

// Kalıcı markerları telefon ve araç ekranı için yeniden çizer.
// Düzenlenen ev/iş kaydı atlanır ki seçim pini ile üst üste binmesin.
fun refreshSavedPlaceMarkers(mapViewModel: MapViewModel) {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        mainHandler.post { refreshSavedPlaceMarkers(mapViewModel) }
        return
    }

    val runtime = mapViewModel.runtime
    val phoneDataSource = runtime.savedPlaceDataSource
    val autoDataSource = runtime.savedPlaceDataSourceAA
    if (phoneDataSource == null && autoDataSource == null) return

    runCatching { phoneDataSource?.clear() }
    runCatching { autoDataSource?.clear() }

    savedPlacesToDraw(mapViewModel).forEach { (preferenceKey, asset, address) ->
        val markerStyle = savedPlaceStyle(asset) ?: return@forEach
        // Data source EPSG4326 tabanlı; WGS84 lon/lat doğrudan verilir.
        val position = MapPos(address.boylam, address.enlem)
        runCatching { phoneDataSource?.add(savedPlaceMarker(position, markerStyle, preferenceKey)) }
        runCatching { autoDataSource?.add(savedPlaceMarker(position, markerStyle, preferenceKey)) }
    }

    if (runtime.mapViewAA != null) {
        // Araç ekranı kendi kendine çizmediği için tek kare tetiklenir.
        AAMapControls.requestSingleFrame()
    }
}

// Tıklandığında hangi kaydın olduğunu bulabilmek için anahtar markera yazılır.
private fun savedPlaceMarker(position: MapPos, markerStyle: MarkerStyle, preferenceKey: String) =
    Marker(position, markerStyle).apply {
        setMetaDataElement(SAVED_PLACE_KEY_META, Variant(preferenceKey))
    }

private fun savedPlacesToDraw(mapViewModel: MapViewModel): List<Triple<String, String, DTOAddressInfo>> {
    // Aktif navigasyonda markerlar gizlenir; yerlerini hedef ikonu alır.
    if (mapViewModel.isRoutingStarted.value) return emptyList()

    val preferences = sharedPreferencesManager ?: return emptyList()
    val editingButtonState = if (mapViewModel.isSelectingFavoriteLocation.value) {
        mapViewModel.favoriteClickedButtonState.value
    } else {
        null
    }
    // Marker o an rotanın hedefiyse gizlenir; hedef ikonuyla üst üste binmesin.
    val currentDestination = mapViewModel.endAdressType

    val savedPlaces = listOf(
        Triple(SharedPreferencesManager.KEY_HOME, HOME_MARKER_ASSET, BUTTON_STATE_HOME),
        Triple(SharedPreferencesManager.KEY_WORK, WORK_MARKER_ASSET, BUTTON_STATE_WORK)
    )
    return savedPlaces.mapNotNull { (preferenceKey, asset, buttonState) ->
        if (editingButtonState == buttonState) return@mapNotNull null
        preferences.getItem(preferenceKey)
            .firstOrNull()
            ?.takeIf { it.hasCoordinate() }
            ?.takeUnless { currentDestination != null && it.isAt(currentDestination) }
            ?.let { Triple(preferenceKey, asset, it) }
    }
}

private fun DTOAddressInfo.isAt(coordinate: AppCoordinate): Boolean =
    kotlin.math.abs(boylam - coordinate.x) < SAME_PLACE_THRESHOLD_DEGREES &&
        kotlin.math.abs(enlem - coordinate.y) < SAME_PLACE_THRESHOLD_DEGREES

private fun savedPlaceStyle(asset: String): MarkerStyle? {
    savedPlaceStyles[asset]?.let { return it }
    val markerBitmap = runCatching { BitmapUtils.loadBitmapFromAssets(asset) }.getOrNull()
    if (markerBitmap == null) {
        Log.w(SAVED_PLACE_TAG, "Marker asset yüklenemedi: $asset")
        return null
    }
    val markerStyle = MarkerStyleBuilder().apply {
        bitmap = markerBitmap
        size = SAVED_PLACE_MARKER_SIZE
        setAnchorPoint(0f, 0f)
    }.buildStyle()
    savedPlaceStyles[asset] = markerStyle
    return markerStyle
}

// Tıklanan markerın hangi kayda ait olduğunu metadata'daki anahtardan bulur.
private fun clickedSavedPlaceKey(clickInfo: VectorElementClickInfo): String? =
    clickInfo.vectorElement
        ?.getMetaDataElement(SAVED_PLACE_KEY_META)
        ?.getString()

private fun DTOAddressInfo.hasCoordinate(): Boolean = boylam != 0.0 && enlem != 0.0
