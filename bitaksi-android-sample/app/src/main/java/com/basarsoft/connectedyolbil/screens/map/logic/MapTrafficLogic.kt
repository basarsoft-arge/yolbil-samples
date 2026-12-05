package com.basarsoft.connectedyolbil.screens.map.logic

// Canlı trafik katmanı ve trafik görünüm tercihlerini yöneten yardımcıları içerir.

import android.content.Context
import android.util.Log
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.StringMap
import com.basarsoft.yolbil.datasources.HTTPTileDataSource
import com.basarsoft.yolbil.layers.VectorTileLayer
import com.basarsoft.yolbil.layers.VectorTileRenderOrder
import com.basarsoft.yolbil.styles.CompiledStyleSet
import com.basarsoft.yolbil.utils.AssetUtils
import com.basarsoft.yolbil.utils.ZippedAssetPackage
import com.basarsoft.yolbil.vectortiles.MBVectorTileDecoder

private fun ensureTrafficStyleSet(
    context: Context,
    mapViewModel: MapViewModel
): CompiledStyleSet? {
    val runtime = mapRuntimeController
    runtime.trafficStyleSet?.let { return it }
    return try {
        val styleAsset = AssetUtils.loadAsset("traffic_style.zip")
        if (styleAsset == null) {
            Log.e("TrafficLayer", "Trafik stili bulunamadı.")
            null
        } else {
            val assetPackage = ZippedAssetPackage(styleAsset)
            CompiledStyleSet(assetPackage, "traffic_style").also { compiled ->
                runtime.trafficStyleSet = compiled
            }
        }
    } catch (e: Exception) {
        Log.e("TrafficLayer", "Trafik stili yüklenemedi: ${e.message}")
        null
    }
}

fun attachTrafficLayer(
    context: Context,
    mapViewModel: MapViewModel,
    forAA: Boolean = false
) {
    val runtime = mapRuntimeController
    val alreadyAttached = if (forAA) {
        runtime.isTrafficLayerAttachedAA.value
    } else {
        runtime.isTrafficLayerAttached.value
    }
    if (alreadyAttached) return

    val mapView = (if (forAA) runtime.mapViewAA else runtime.mapView) ?: run {
        Log.w("TrafficLayer", "Harita henüz hazır değil (forAA=$forAA); katman eklenmedi.")
        return
    }
    val compiledStyle = ensureTrafficStyleSet(context, mapViewModel) ?: return
    val dataSource = HTTPTileDataSource(0, 18, BaseSettings.LIVE_TRAFFIC_TILE_URL).apply {
        // Her tile yüklemesinde güncel trafik verisini sunucudan iste.
        setHTTPHeaders(StringMap().apply {
            set("Cache-Control", "no-cache, no-store, max-age=0")
            set("Pragma", "no-cache")
        })
    }
    val decoder = MBVectorTileDecoder(compiledStyle).apply {
        val isRoutingStarted = if (mapViewModel.isRoutingStarted.value) "true" else "false"
        setStyleParameter("routeStarted", isRoutingStarted)
    }
    val vectorLayer = VectorTileLayer(dataSource, decoder).apply {
        // Görünümden çıkan tile'ları tekrar kullanım için bellekte saklama.
        // Görünür tile'ların çizim verisi SDK tarafından tutulmaya devam eder.
        setTileCacheCapacity(0)
        labelRenderOrder = VectorTileRenderOrder.VECTOR_TILE_RENDER_ORDER_LAST
        buildingRenderOrder = VectorTileRenderOrder.VECTOR_TILE_RENDER_ORDER_LAYER
    }
    val previousLayer = if (forAA) runtime.trafficVectorLayerAA else runtime.trafficVectorLayer
    if (forAA) {
        previousLayer?.let { runCatching { runtime.mapViewAA?.layers?.remove(it) } }
        runtime.mapViewAA?.layers?.add(vectorLayer)
    } else {
        previousLayer?.let { runCatching { runtime.mapView?.layers?.remove(it) } }
        runtime.mapView?.layers?.add(vectorLayer)
    }

    if (forAA) {
        runtime.trafficTileDataSourceAA = dataSource
        runtime.trafficVectorLayerAA = vectorLayer
        runtime.trafficTileDecoderAA = decoder
        runtime.isTrafficLayerAttachedAA.value = true
    } else {
        runtime.trafficTileDataSource = dataSource
        runtime.trafficVectorLayer = vectorLayer
        runtime.trafficTileDecoder = decoder
        runtime.isTrafficLayerAttached.value = true
    }

    mapViewModel.refreshTrafficStyleRouteState()
    placeTrafficLayerAboveBase(mapViewModel, forAA)
}

fun detachTrafficLayer(
    mapViewModel: MapViewModel,
    forAA: Boolean = false
) {
    val runtime = mapRuntimeController
    if (forAA) {
        runtime.trafficVectorLayerAA?.let { layer ->
            runtime.mapViewAA?.layers?.remove(layer)
        }
        runtime.trafficVectorLayerAA = null
        runtime.trafficTileDataSourceAA = null
        runtime.trafficTileDecoderAA = null
        runtime.isTrafficLayerAttachedAA.value = false
    } else {
        runtime.trafficVectorLayer?.let { layer ->
            runtime.mapView?.layers?.remove(layer)
        }
        runtime.trafficVectorLayer = null
        runtime.trafficTileDataSource = null
        runtime.trafficTileDecoder = null
        runtime.isTrafficLayerAttached.value = false
    }
}

fun placeTrafficLayerAboveBase(
    mapViewModel: MapViewModel,
    forAA: Boolean = false
) {
    val runtime = mapRuntimeController
    val layers = if (forAA) runtime.mapViewAA?.layers else runtime.mapView?.layers
    val trafficLayer = if (forAA) runtime.trafficVectorLayerAA else runtime.trafficVectorLayer
    val baseLayer = if (forAA) runtime.vectorLayerAA else runtime.vectorLayer
    if (layers == null || trafficLayer == null) return

    runCatching {
        layers.remove(trafficLayer)
        val baseIndex = (0 until layers.count()).firstOrNull { index ->
            layers.get(index) == baseLayer
        }
        layers.insert(if (baseIndex == null) 0 else baseIndex + 1, trafficLayer)
    }.onFailure {
        Log.w("TrafficLayer", "Katman sırası düzenlenirken hata: ${it.message}")
    }
}
