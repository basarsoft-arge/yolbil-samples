package com.basarsoft.connectedyolbil.screens.map.toll

import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.yolbil.components.Layers
import com.basarsoft.yolbil.navigation.NavigationTollSnapshot
import java.util.IdentityHashMap
import androidx.compose.runtime.mutableStateOf
import com.basarsoft.yolbil.navigation.NavigationTollListener
import com.basarsoft.yolbil.navigation.YolbilNavigationBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Presentation only. The navigation bundle owns requests, batching, retries and route lifetime. */
class RouteTollController(
    private val scope: CoroutineScope,
    private val maps: () -> List<Pair<Any, Layers>>,
    private val onChanged: () -> Unit
) {
    val state = mutableStateOf(RouteTollState())
    private val markerOverlays = IdentityHashMap<Any, RouteTollMarkerOverlay>()
    private var boundBundle: YolbilNavigationBundle? = null
    private var listener: NavigationTollListener? = null

    fun bind(bundle: YolbilNavigationBundle) = onMain {
        if (boundBundle !== bundle) {
            boundBundle?.setTollListener(null)
            boundBundle?.setRouteTimePopupStyleProvider(null)
            boundBundle = bundle
            listener = object : NavigationTollListener() {
                override fun onTollResultsChanged() {
                    onMain { if (boundBundle === bundle) publish(bundle) }
                }
            }
            bundle.setTollListener(listener)
        }
        publish(bundle)
    }

    fun unbind(bundle: YolbilNavigationBundle?) = onMain {
        if (bundle == null || boundBundle !== bundle) return@onMain
        bundle.setTollListener(null)
        bundle.setRouteTimePopupStyleProvider(null)
        listener = null
        boundBundle = null
        state.value = RouteTollState()
        clearMarkers()
        onChanged()
    }

    /** Forward vehicle configuration; pricing and invalidation stay inside the bundle. */
    fun setVehicleMode(mode: Int) = onMain {
        boundBundle?.apply {
            if (mode != 2) {
                setTollVehicleClass(if (mode == 1) 3 else 1)
                setTollPriceEstimated(mode == 1)
            }
            setTollMatchingEnabled(mode != 2 && BaseSettings.GATEWAY_TOKEN_FEATURES_ENABLED)
        }
    }

    /** Synchronous cleanup: ViewModel scope may already be cancelled in onCleared. */
    fun close() {
        boundBundle?.setTollListener(null)
        boundBundle?.setRouteTimePopupStyleProvider(null)
        boundBundle = null
        listener = null
        clearMarkers()
    }

    private fun publish(bundle: YolbilNavigationBundle) {
        // Read the latest immutable snapshot after dispatching to main, never an old queued result.
        val snapshot = bundle.tollSnapshot
        val alternatives = List(snapshot.routeCount) { index ->
            val status = when (snapshot.getRouteState(index)) {
                "loading" -> RouteTollStatus.LOADING
                "free" -> RouteTollStatus.FREE
                "priced" -> RouteTollStatus.PRICED
                "incomplete" -> RouteTollStatus.INCOMPLETE
                "unavailable" -> RouteTollStatus.UNAVAILABLE
                else -> return@List null
            }
            val raw = snapshot.getTollPropertiesJSON(index)
            val toll = raw.takeIf { it.isNotBlank() }?.let(::JSONObject)
            RouteTollAlternative(status,
                totalPrice = toll?.nullableDouble("total_price"),
                estimated = snapshot.isPriceEstimated())
        }
        // not_requested occurs only while disabled: hide toll UI without changing index mapping.
        state.value = if (alternatives.all { it == null }) RouteTollState() else RouteTollState(
            alternatives.map { it ?: RouteTollAlternative(RouteTollStatus.UNAVAILABLE) }, snapshot.selectedIndex)
        bundle.setRouteTimePopupStyleProvider(TollRoutePopupStyleProvider(state.value.alternatives))
        renderMarkers(snapshot)
        onChanged()
    }

    private fun renderMarkers(snapshot: NavigationTollSnapshot) {
        val index = snapshot.selectedIndex
        val result = if (index in 0 until snapshot.routeCount) snapshot.getResult(index) else null
        val spans = runCatching {
            val raw = snapshot.getSegmentsGeoJSON(index)
            if (raw.isBlank()) emptyList() else {
                val features = JSONObject(raw).getJSONArray("features")
                List(features.length()) { i ->
                    val coords = features.getJSONObject(i).getJSONObject("geometry").getJSONArray("coordinates")
                    List(coords.length()) { j ->
                        val p = coords.getJSONArray(j)
                        TollMarkerPosition(p.getDouble(0), p.getDouble(1))
                    }
                }
            }
        }.getOrDefault(emptyList())
        val positions = if (result == null) emptyList() else List(result.gateCount) { i ->
            val gate = result.getGate(i)
            TollMarker(
                snapTollMarker(TollMarkerPosition(gate.longitude, gate.latitude), spans),
                isExit = gate.seqnr == 1
            )
        }.distinct()
        val activeMaps = maps()
        markerOverlays.keys.toList().filter { old -> activeMaps.none { it.first === old } }
            .forEach { markerOverlays.remove(it)?.close() }
        activeMaps.forEach { (map, layers) ->
            markerOverlays.getOrPut(map) { RouteTollMarkerOverlay(layers) }.show(positions)
        }
        runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame() }
    }

    private fun clearMarkers() {
        markerOverlays.values.forEach { it.close() }
        markerOverlays.clear()
        runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame() }
    }

    private fun onMain(block: () -> Unit) { scope.launch(Dispatchers.Main.immediate) { block() } }
    private fun JSONObject.nullableDouble(key: String): Double? = if (!has(key) || isNull(key)) null else getDouble(key)
}
