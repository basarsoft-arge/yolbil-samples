package com.basarsoft.connectedyolbil.screens.map.style

import android.content.Context
import com.basarsoft.yolbil.auth.GatewayTokenManager
import com.basarsoft.yolbil.core.BinaryData
import com.basarsoft.yolbil.core.IntVector
import com.basarsoft.yolbil.core.StringVector
import com.basarsoft.yolbil.datasources.HTTPTileDataSource
import com.basarsoft.yolbil.datasources.MergedMBVTTileDataSource
import com.basarsoft.yolbil.datasources.YBOfflineStoredDataSource
import com.basarsoft.yolbil.layers.MapPreset
import com.basarsoft.yolbil.layers.VectorTileLayer
import com.basarsoft.yolbil.layers.VectorTileRenderOrder
import com.basarsoft.yolbil.styles.CompiledStyleSet
import com.basarsoft.yolbil.utils.ZippedAssetPackage
import com.basarsoft.yolbil.vectortiles.MBVectorTileDecoder
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

/**
 * Telefon ve Android Auto stil gecislerinde pahali ZIP acma/CartoCSS derleme islemini tekrar etmez.
 *
 * Sinif uygulamadan bagimsiz tutulmustur: URL'ler, cache yolu ve token yonetimi Config ile verilir.
 * MapView katman degisikligi bu sinifin disinda, ana thread'de yapilir. Boylece ayni yapi farkli
 * uygulamalarda yalnizca Config degistirilerek kullanilabilir.
 */
class VectorTileStyleRepository(
    private val config: Config,
    private val tokenManagerProvider: () -> GatewayTokenManager,
    cacheEntryCount: Int = 4
) {
    enum class Target {
        PHONE,
        ANDROID_AUTO
    }

    data class Config(
        val vectorMinZoom: Int,
        val vectorMaxZoom: Int,
        val vectorTileUrl: String,
        val worldMinZoom: Int,
        val worldMaxZoom: Int,
        val worldTileUrl: String,
        val cacheDatabasePath: (Context) -> String
    )

    data class Request(
        val target: Target,
        val styleAssetName: String,
        val selectedTheme: String,
        val mapDimension: String,
        val poiLayerNames: List<String>,
        val hiddenPoiCategoryTypes: List<Int>,
        val hiddenPoiCategories: List<String>,
        val satelliteOverlay: Boolean
    )

    data class PreparedLayer(
        val layer: VectorTileLayer,
        val decoder: MBVectorTileDecoder,
        val httpDataSource: HTTPTileDataSource,
        val offlineDataSource: YBOfflineStoredDataSource
    )

    private data class DataSourceBundle(
        val httpDataSource: HTTPTileDataSource,
        val offlineDataSource: YBOfflineStoredDataSource
    )

    private val maxCacheEntries = cacheEntryCount.coerceAtLeast(1)
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VectorStylePrepare").apply {
            priority = Thread.NORM_PRIORITY
            isDaemon = true
        }
    }
    private val styleDispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + styleDispatcher)
    private val latestRequestIds = ConcurrentHashMap<Target, AtomicLong>().apply {
        Target.values().forEach { put(it, AtomicLong(0L)) }
    }

    // Erişim sıralı LRU: yalnızca derlenmiş stil tutulur. Render katmanı MapView'ler arasında
    // paylaşılmaz; böylece eski telefon/AA surface'ine bağlı native layer tekrar kullanılmaz.
    private val compiledStyles = object : LinkedHashMap<String, CompiledStyleSet>(8, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, CompiledStyleSet>?
        ): Boolean = size > maxCacheEntries
    }
    private val dataSources = mutableMapOf<Target, DataSourceBundle>()

    /** Ilk harita kurulumu gibi senkron uyumluluk gereken yerler icin kullanilir. */
    fun prepareBlocking(context: Context, request: Request): PreparedLayer? =
        runBlocking { prepare(context.applicationContext, request) }

    /**
     * Stil hazirligini tek bir arka plan kuyrugunda yapar. Ayni hedef icin hizli secimlerde yalnizca
     * en son istegin sonucu ana thread'e teslim edilir.
     */
    fun request(
        context: Context,
        request: Request,
        onReady: (PreparedLayer) -> Unit,
        onError: (Throwable) -> Unit = {}
    ) {
        val requestId = latestRequestIds.getValue(request.target).incrementAndGet()
        val appContext = context.applicationContext
        scope.launch {
            val result = runCatching { prepareOnStyleThread(appContext, request) }
            withContext(Dispatchers.Main.immediate) {
                if (latestRequestIds.getValue(request.target).get() != requestId) {
                    return@withContext
                }
                result.onSuccess { prepared ->
                    if (prepared != null) onReady(prepared)
                }.onFailure(onError)
            }
        }
    }

    /** Uygulama bosta iken olasi sonraki stili yalnizca derleme cache'ine alir. */
    fun prewarm(context: Context, styleAssetName: String) {
        val appContext = context.applicationContext
        scope.launch {
            runCatching { getOrCompileStyle(appContext, styleAssetName) }
        }
    }

    private suspend fun prepare(context: Context, request: Request): PreparedLayer? =
        withContext(styleDispatcher) { prepareOnStyleThread(context, request) }

    private fun prepareOnStyleThread(context: Context, request: Request): PreparedLayer? {
        val compiledStyleSet = getOrCompileStyle(context, request.styleAssetName) ?: return null
        val dataSourceBundle = dataSources.getOrPut(request.target) {
            createDataSources(context)
        }
        val decoder = MBVectorTileDecoder(compiledStyleSet).apply {
            setStyleParameter("selectedTheme", request.selectedTheme)
            setStyleParameter("mapDimension", request.mapDimension)
            setStyleParameter("isHybrid", request.satelliteOverlay.toString())
            poiLayerNames = StringVector().apply {
                request.poiLayerNames.forEach { add(it) }
            }
            hiddenPOICategoryTypes = IntVector().apply {
                request.hiddenPoiCategoryTypes.forEach { add(it) }
            }
            poiCategoryFilterKeys = StringVector().apply { add("sembol") }
            hiddenPOICategories = StringVector().apply {
                request.hiddenPoiCategories.forEach { add(it) }
            }
        }
        val layer = VectorTileLayer(dataSourceBundle.offlineDataSource, decoder).apply {
            labelRenderOrder = VectorTileRenderOrder.VECTOR_TILE_RENDER_ORDER_LAST
            buildingRenderOrder = VectorTileRenderOrder.VECTOR_TILE_RENDER_ORDER_LAYER
            if (request.satelliteOverlay) {
                applyMapPreset(MapPreset.MAP_PRESET_SATELLITE_OVERLAY)
            }
        }
        return PreparedLayer(
            layer = layer,
            decoder = decoder,
            httpDataSource = dataSourceBundle.httpDataSource,
            offlineDataSource = dataSourceBundle.offlineDataSource
        )
    }

    private fun getOrCompileStyle(context: Context, styleAssetName: String): CompiledStyleSet? {
        compiledStyles[styleAssetName]?.let { return it }
        val styleBytes = context.assets.open(styleAssetName).use { it.readBytes() }
        if (styleBytes.isEmpty()) return null
        val assetPackage = ZippedAssetPackage(BinaryData(styleBytes))
        return CompiledStyleSet(assetPackage, "transport_style").also {
            compiledStyles[styleAssetName] = it
        }
    }

    private fun createDataSources(context: Context): DataSourceBundle {
        val tokenManager = tokenManagerProvider()
        val httpDataSource = HTTPTileDataSource(
            config.vectorMinZoom,
            config.vectorMaxZoom,
            config.vectorTileUrl
        ).apply {
            setTokenManager(tokenManager)
            subdomains = StringVector().apply {
                add("1")
                add("2")
                add("3")
            }
        }
        val worldTileDataSource = HTTPTileDataSource(
            config.worldMinZoom,
            config.worldMaxZoom,
            config.worldTileUrl
        ).apply { setTokenManager(tokenManager) }
        val mergedDataSource = MergedMBVTTileDataSource(worldTileDataSource, httpDataSource)
        val offlineDataSource = YBOfflineStoredDataSource(
            mergedDataSource,
            config.cacheDatabasePath(context)
        )
        return DataSourceBundle(httpDataSource, offlineDataSource)
    }
}
