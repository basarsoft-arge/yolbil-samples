package com.basarsoft.connectedyolbil.screens.map.poi

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.search.GatewaySearchService
import com.basarsoft.connectedyolbil.screens.map.logic.canSelectDestinationFromMap
import com.basarsoft.connectedyolbil.screens.map.logic.openRouteStopConfirmation
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.infrastructure.map.events
import com.basarsoft.yolbil.layers.VectorTileLayer
import com.basarsoft.yolbil.layers.VectorTileEventListener
import com.basarsoft.yolbil.ui.VectorTileClickInfo
import com.basarsoft.yolbil.ui.ClickType
import com.basarsoft.yolbil.navigationui.modal.Poi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

data class MapPoiSelection(val id: Long, val name: String, val longitude: Double?, val latitude: Double?)
data class MapPoiDetailState(
    val selection: MapPoiSelection,
    val loading: Boolean = true,
    val poi: Poi? = null,
    val mobilePhone: String? = null,
    val error: Boolean = false
)

class MapPoiDetailController(context: Context, private val scope: CoroutineScope) {
    private val service = GatewaySearchService(context)
    private var request: Job? = null
    private var generation = 0L
    private var clearMapSelection: (() -> Unit)? = null
    var state by mutableStateOf<MapPoiDetailState?>(null)
        private set

    fun show(selection: MapPoiSelection) {
        scope.launch(Dispatchers.Main.immediate) { load(selection) }
    }

    internal fun selectOnMap(selection: MapPoiSelection, model: MapViewModel, decoder: com.basarsoft.yolbil.vectortiles.MBVectorTileDecoder) {
        scope.launch(Dispatchers.Main.immediate) {
            // The click may have been queued just before a style/map replacement.
            val map = model.runtime.mapView ?: return@launch
            if (model.runtime.vectorTileDecoder !== decoder || model.isRoutingStarted.value ||
                !canSelectDestinationFromMap(model) || model.isInPipMode.value ||
                model.isMultiSelectionMode.value || map.events().isLongPressBlocked()) return@launch
            val sameSelection = state?.selection?.id == selection.id && clearMapSelection != null
            if (!sameSelection) dismiss()
            val previousOffset = map.options.focusPointOffset
            if (selection.longitude != null && selection.latitude != null) {
                val point = com.basarsoft.yolbil.core.MapPos(selection.longitude, selection.latitude)
                map.setFollowBlueDot(false)
                map.isDeviceOrientationFocused = false
                model.isDeviceOrientationFocused.value = false
                map.options.focusPointOffset = com.basarsoft.yolbil.core.ScreenPos(0f, map.height * 0.25f)
                map.setFocusPos(map.options.baseProjection.fromWgs84(point), 0.3f)
            }
            if (sameSelection) return@launch
            val dispatcher = map.events()
            val handler = object : com.basarsoft.connectedyolbil.infrastructure.map.MapEventDispatcher.Handler() {
                override fun onMapClicked(info: com.basarsoft.yolbil.ui.MapClickInfo): Boolean {
                    if (info.clickType != ClickType.CLICK_TYPE_SINGLE) return false
                    scope.launch(Dispatchers.Main.immediate) { dismiss() }
                    return true
                }
            }
            val highlighted = decoder.setStyleParameter("selectedPoiId", selection.id.toString())
            val layoutListener = android.view.View.OnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                if (bottom - top != oldBottom - oldTop) {
                    map.options.focusPointOffset = com.basarsoft.yolbil.core.ScreenPos(0f, (bottom - top) * 0.25f)
                }
            }
            map.addOnLayoutChangeListener(layoutListener)
            dispatcher.add(handler)
            clearMapSelection = {
                dispatcher.remove(handler)
                map.removeOnLayoutChangeListener(layoutListener)
                map.options.focusPointOffset = previousOffset
                if (highlighted) decoder.setStyleParameter("selectedPoiId", "0")
            }
            load(selection)
        }
    }

    private fun load(selection: MapPoiSelection) {
        request?.cancel()
        val current = ++generation
        state = MapPoiDetailState(selection)
        request = scope.launch {
            val details = try {
                service.getMapPoiDetail(selection.id)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (current == generation) {
                state = MapPoiDetailState(selection, loading = false, poi = details?.poi, mobilePhone = details?.mobilePhone, error = details == null)
            }
        }
    }

    fun retry() { state?.selection?.let(::load) }
    fun dismiss() {
        val clear = clearMapSelection
        clearMapSelection = null
        clear?.invoke()
        ++generation
        request?.cancel()
        state = null
    }
}

internal fun attachMapPoiClickListener(layer: VectorTileLayer, model: MapViewModel, decoder: com.basarsoft.yolbil.vectortiles.MBVectorTileDecoder) {
    layer.setVectorTileEventListener(object : VectorTileEventListener() {
        override fun onVectorTileClicked(info: VectorTileClickInfo): Boolean {
            if (info.clickType != ClickType.CLICK_TYPE_SINGLE || info.featureLayerName != "icn") return false
            if (model.isRoutingStarted.value) {
                if (model.isInPipMode.value || model.runtime.mapView?.events()?.isLongPressBlocked() == true) return false
                val stop = runCatching {
                    val properties = JSONObject(info.feature.properties.toString())
                    val point = info.feature.geometry as? com.basarsoft.yolbil.geometry.PointGeometry ?: return false
                    val position = layer.dataSource.projection.toWgs84(point.pos)
                    Triple(properties.optString("ad"), position.x, position.y)
                }.getOrNull() ?: return false
                Handler(Looper.getMainLooper()).post {
                    openRouteStopConfirmation(
                        mapViewModel = model,
                        name = stop.first.takeIf { it.isNotBlank() }
                            ?: MyApplication.instance.getString(R.string.txt_unknown),
                        subtitle = null,
                        lon = stop.second,
                        lat = stop.third
                    )
                }
                return true
            }
            if (!canSelectDestinationFromMap(model) || model.isMultiSelectionMode.value ||
                model.isInPipMode.value || model.runtime.mapView?.events()?.isLongPressBlocked() == true) return false
            // Read the payload here; do not retain native click objects across coroutine boundaries.
            val selection = runCatching {
                val properties = JSONObject(info.feature.properties.toString())
                val id = properties.optString("id").toLongOrNull()?.takeIf { it > 0 } ?: return false
                val position = layer.dataSource.projection.toWgs84(info.featureClickPos)
                MapPoiSelection(id, properties.optString("ad"), position.x, position.y)
            }.getOrNull() ?: return false
            model.mapPoiDetails.selectOnMap(selection, model, decoder)
            return true
        }
    })
}
