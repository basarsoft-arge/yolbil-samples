package com.basarsoft.connectedyolbil.search

import android.content.Context
import android.provider.Settings
import android.util.Log
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.crashlytics.CrashlyticsReporter
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.yolbil.core.Variant
import com.basarsoft.yolbil.core.VariantType
import com.basarsoft.yolbil.core.VariantArrayBuilder
import com.basarsoft.yolbil.core.VariantObjectBuilder
import com.basarsoft.yolbil.auth.GatewayTokenManager
import com.basarsoft.yolbil.search.YolbilDeleteHistoryRequest
import com.basarsoft.yolbil.search.YolbilGetRequest
import com.basarsoft.yolbil.search.YolbilReverseGeocodeItem
import com.basarsoft.yolbil.search.YolbilReverseGeocodeRequest
import com.basarsoft.yolbil.search.YolbilReverseGeocodeResponse
import com.basarsoft.yolbil.search.YolbilSearchItem
import com.basarsoft.yolbil.search.YolbilSearchRequest
import com.basarsoft.yolbil.search.YolbilSearchResponse
import com.basarsoft.yolbil.search.YolbilCategoryCatalogRequest
import com.basarsoft.yolbil.search.YolbilCategoryCatalogResponse
import com.basarsoft.yolbil.search.YolbilSearchService
import kotlinx.coroutines.CancellationException
import com.basarsoft.connectedyolbil.model.dto.hasValidCoordinates
import com.basarsoft.connectedyolbil.model.dto.isSearchCollection
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class MapPoiDetails(val poi: Poi, val mobilePhone: String?)

data class GatewayPoiPage(val items: List<DTOAddressInfo>, val nextOffset: Int?)

// A session owns one request: WKT, position, filters and tId stay fixed across pages.
class GatewayPoiSearchSession internal constructor(
    private val fetch: suspend (Int) -> GatewayPoiPage
) {
    suspend fun page(offset: Int = 0): GatewayPoiPage = fetch(offset)
}

data class GatewaySearchDetail(
    val item: DTOAddressInfo,
    val rawResponseJson: String?,
    val detailJson: String?
)

data class GatewayReverseGeocodeDetail(
    val item: DTOAddressInfo,
    val rawResponseJson: String?,
    val detailJson: String?
)

class GatewaySearchService(private val context: Context) {
    private val preferences by lazy { SharedPreferencesManager(context.applicationContext) }

    suspend fun getPoiCategories(): YolbilCategoryCatalogResponse = withContext(Dispatchers.IO) {
        createSearchService().getCategories()
    }

    suspend fun getPoiBrands(categoryId: Int = 0, brandId: Int = 0): YolbilCategoryCatalogResponse =
        withContext(Dispatchers.IO) {
            val request = YolbilCategoryCatalogRequest()
            request.setCategoryId(categoryId)
            request.setBrandId(brandId)
            createSearchService().getBrands(request)
        }

    suspend fun getPoiAttributes(categoryId: Int = 0): YolbilCategoryCatalogResponse =
        withContext(Dispatchers.IO) {
            val request = YolbilCategoryCatalogRequest()
            request.setCategoryId(categoryId)
            createSearchService().getAttributes(request)
        }

    suspend fun searchPoisByCategory(
        categoryId: String,
        latitude: Double?,
        longitude: Double?,
        viewportWkt: String? = null,
        routeWkt: String? = null,
        routeBufferMeters: Int = DEFAULT_ROUTE_POI_BUFFER_METERS,
        attributeFilters: List<PoiAttributeFilter> = emptyList()
    ): List<Poi> {
        if (categoryId.isBlank()) {
            Log.w("GatewaySearchService", "POI search skipped because category is missing")
            return emptyList()
        }

        val normalizedRouteWkt = routeWkt?.takeIf { it.isNotBlank() }
        val normalizedViewportWkt = viewportWkt?.takeIf { it.isNotBlank() }
        if (normalizedRouteWkt == null && normalizedViewportWkt == null) {
            Log.w("GatewaySearchService", "POI search skipped because spatial filter is missing")
            return emptyList()
        }
        val spatialWkt = requireNotNull(normalizedRouteWkt ?: normalizedViewportWkt)
        val wktBuffer = if (normalizedRouteWkt != null) routeBufferMeters else null
        val cacheKey = "$categoryId|$spatialWkt|$wktBuffer|$longitude|$latitude|$attributeFilters"
        getCachedPois(cacheKey)?.let { return it }

        return withContext(Dispatchers.IO) {
            runCatching {
                val request = createSearchRequest(
                    query = "",
                    searchType = "poi",
                    useAdvancedSearch = true,
                    detail = true,
                    latitude = latitude,
                    longitude = longitude,
                    maxSize = MAX_POI_RESULT_COUNT,
                    filter = buildPoiFilter("poiSubCatId", listOf(categoryId), attributeFilters),
                    wkt = spatialWkt,
                    wktBufferMeters = wktBuffer,
                    wktMode = "FILTER",
                    offset = 0,
                    transactionId = SearchTransactions.standalone()
                )
                val response = createSearchService().searchTyped(request)
                val responseItems = response.toItemList()
                requireAttributeFiltersApplied(responseItems, attributeFilters)
                val pois = responseItems.mapNotNull { it.toAppPoi() }
                poiCache[cacheKey] = PoiCacheEntry(System.currentTimeMillis(), pois)
                pois
            }.onFailure {
                if (it is CancellationException) throw it
                Log.e("GatewaySearchService", "POI category search failed", it)
                CrashlyticsReporter.reportSearchError(it, BaseSettings.SEARCH_ADVANCED_ENDPOINT)
            }.getOrElse { error ->
                if (attributeFilters.isNotEmpty()) throw error
                emptyList()
            }
        }
    }

    suspend fun search(
        query: String,
        latitude: Double?,
        longitude: Double?,
        wkt: String? = null,
        transactionScope: SearchTransactionScope = SearchTransactionScope.PHONE
    ): List<DTOAddressInfo> {
        parseCoordinateSearch(query)?.let {
            SearchTransactions.manager(transactionScope).reset()
            return listOf(it)
        }
        if (query.isBlank()) {
            SearchTransactions.manager(transactionScope).reset()
            Log.d("GatewaySearchService", "search skipped because query is blank")
            return emptyList()
        }
        return withContext(Dispatchers.IO) {
            runCatching { searchViaSdk(query, latitude, longitude, wkt, transactionScope) }
                .onFailure {
                if (it is CancellationException) throw it
                    Log.e("GatewaySearchService", "Search failed", it)
                    CrashlyticsReporter.reportSearchError(it, BaseSettings.SEARCH_ADVANCED_ENDPOINT)
                }
                .getOrDefault(emptyList())
        }
    }

    /** Fetch a map POI by its Basarsoft id, never by a renderer-generated feature id. */
    suspend fun getMapPoiDetail(id: Long): MapPoiDetails? = withContext(Dispatchers.IO) {
        require(id > 0)
        val request = createGetRequest(id, "poi", null, null, SearchTransactions.standalone())
        val item = createSearchService().getDetailTyped(request).firstItemOrNull()
        // Do not display a different result if the backend cannot resolve this POI.
        val poi = item?.toAppPoi()?.takeIf { it.basarId == id } ?: return@withContext null
        val payload = runCatching {
            org.json.JSONObject(item.getDetail().getPoi().getRawPayload().toString())
        }.getOrNull()
        val mobilePhone = sequenceOf("mobilePhone", "cellPhone", "gsm", "cepTelefonu", "mobile")
            .mapNotNull { payload?.opt(it) as? String }.map(String::trim).firstOrNull(String::isNotEmpty)
        val photos = run {
            val array = payload?.optJSONArray("photos")
            (0 until (array?.length() ?: 0)).mapNotNull { index ->
                array?.optJSONObject(index)?.optString("photoUrl")?.trim()?.takeIf { url ->
                    val uri = android.net.Uri.parse(url)
                    uri.scheme in listOf("https", "http") && !uri.host.isNullOrBlank()
                }
            }.distinct()
        }
        MapPoiDetails(poi.copy(photoUrls = photos), mobilePhone)
    }

    suspend fun getDetail(item: DTOAddressInfo, latitude: Double?, longitude: Double?): GatewaySearchDetail? {
        if (item.isSearchCollection()) return null
        val transactionId = item.searchTransactionId ?: SearchTransactions.standalone()
        val resultId = item.searchResultId ?: return GatewaySearchDetail(item, item.searchRawPayload, item.searchDetailPayload)
            .also { completeSearchTransaction(item.searchTransactionId) }
        val resultType = item.searchResultType?.takeIf { it.isNotBlank() }
            ?: return GatewaySearchDetail(item, item.searchRawPayload, item.searchDetailPayload)
                .also { completeSearchTransaction(item.searchTransactionId) }

        if (resultType !in setOf("country", "state", "province", "district", "neighbourhood", "suburb", "street", "buildingNumber", "houseNumber", "poi")) {
            completeSearchTransaction(item.searchTransactionId)
            return GatewaySearchDetail(item, item.searchRawPayload, item.searchDetailPayload)
        }
        return withContext(Dispatchers.IO) {
            try {
                runCatching {
                    val service = createSearchService()
                    val request = createGetRequest(
                        id = resultId,
                        type = resultType,
                        latitude = latitude,
                        longitude = longitude,
                        transactionId = transactionId
                    )
                     val response = service.getDetailTyped(request)
                    val responseItem = response.firstItemOrNull()
                    val merged = mergeSearchItem(item, responseItem)
                    GatewaySearchDetail(
                        item = merged,
                        rawResponseJson = response.getRawPayload().toString(),
                        detailJson = responseItem?.getDetail()?.getRawPayload()?.toString()
                    )
                }.onFailure {
                if (it is CancellationException) throw it
                    Log.e("GatewaySearchService", "Detail request failed", it)
                    CrashlyticsReporter.reportSearchError(it, BaseSettings.SEARCH_GET_ENDPOINT)
                }.getOrNull()
            } finally {
                completeSearchTransaction(item.searchTransactionId)
            }
        }
    }

    suspend fun reverseGeocode(
        longitude: Double,
        latitude: Double,
        withGeometry: Boolean = true,
        bufferMeters: Double? = null,
        forceToFocusEntrance: Boolean = false
    ): GatewayReverseGeocodeDetail? {
        return withContext(Dispatchers.IO) {
            runCatching {
                val service = createSearchService()
                val request = YolbilReverseGeocodeRequest()
                request.setLongitude(longitude)
                request.setLatitude(latitude)
                request.setWithGeometry(withGeometry)
                request.setForceToFocusEntrance(forceToFocusEntrance)
                request.setLanguage("tr")
                request.setUserId(resolveUserId())
                request.setTransactionId(SearchTransactions.standalone())
                request.setDeviceId(resolveDeviceId())
                if (bufferMeters != null) {
                    request.setBuffer(bufferMeters)
                }

                val response = service.reverseGeocodeTyped(request)
                val responseItem = response.firstItemOrNull()
                val dto = responseItem?.toDtoAddressInfo() ?: DTOAddressInfo(
                    boylam = longitude,
                    enlem = latitude
                )
                GatewayReverseGeocodeDetail(
                    item = dto,
                    rawResponseJson = response.getRawPayload().toString(),
                    detailJson = responseItem?.getDetail()?.toString()
                )
            }.onFailure {
                if (it is CancellationException) throw it
                Log.e("GatewaySearchService", "Reverse geocode request failed", it)
                CrashlyticsReporter.reportSearchError(it, BaseSettings.SEARCH_REVERSE_GEOCODE_ENDPOINT)
            }.getOrNull()
        }
    }

    suspend fun getHistory(latitude: Double?, longitude: Double?, maxSize: Int = 10): List<DTOAddressInfo> {
        return withContext(Dispatchers.IO) {
            runCatching {
                val service = createSearchService()
                val transactionId = SearchTransactions.standalone()
                val request = createSearchRequest(
                    query = "",
                    searchType = "suggest",
                    useAdvancedSearch = true,
                    detail = true,
                    latitude = latitude,
                    longitude = longitude,
                    maxSize = maxSize,
                    transactionId = transactionId
                )
                val response = service.searchTyped(request)
                Log.d("GatewaySearchService", "historyResponse itemCount=${response.getItemCount()}")
                // Sunucu geçmişi en yeniden eskiye sıralı döndürür; sıra değiştirilmez.
                parseSearchResponse(response, transactionId)
            }.onFailure {
                if (it is CancellationException) throw it
                Log.e("GatewaySearchService", "History request failed", it)
                CrashlyticsReporter.reportSearchError(it, BaseSettings.SEARCH_ADVANCED_ENDPOINT)
            }.getOrDefault(emptyList())
        }
    }

    suspend fun deleteHistoryItem(item: DTOAddressInfo): Boolean {
        val resultId = item.searchResultId ?: return false
        val resultType = item.searchResultType?.takeIf { it.isNotBlank() } ?: return false

        return withContext(Dispatchers.IO) {
            runCatching {
                val service = createSearchService()
                val request = YolbilDeleteHistoryRequest()
                request.setUserId(resolveUserId())
                request.setType(resultType)
                request.setId(resultId.toString())
                requireSuccessfulResponse(service.deleteHistory(request))
                true
            }.onFailure {
                if (it is CancellationException) throw it
                Log.e("GatewaySearchService", "Delete history request failed", it)
                CrashlyticsReporter.reportSearchError(it, BaseSettings.SEARCH_DELETE_HISTORY_ENDPOINT.ifBlank { "delete-history" })
            }.getOrDefault(false)
        }
    }

    suspend fun searchBrandLocations(
        brandItem: DTOAddressInfo,
        latitude: Double?,
        longitude: Double?,
        maxSize: Int = 50,
        wkt: String? = null
    ): List<DTOAddressInfo> = createPoiSearchSession(brandItem, latitude, longitude, maxSize, wkt)
        ?.page()?.items.orEmpty()

    suspend fun createPoiSearchSession(
        collection: DTOAddressInfo,
        latitude: Double?,
        longitude: Double?,
        maxSize: Int = 50,
        wkt: String? = null,
        attributeFilters: List<PoiAttributeFilter> = emptyList()
    ): GatewayPoiSearchSession? {
        // Category and brand pseudo-items launch separate filtered POI searches.
        val (filterKey, filterIds) = when {
            collection.searchSource.equals("category", true) || collection.searchResultType.equals("category", true) ->
                "poiSubCatId" to collection.searchPoiSubCategoryIds
            else -> "poiBrandId" to collection.searchBrandIds
        }
        if (filterIds.isEmpty()) return null
        val filter = buildPoiFilter(filterKey, filterIds.map(Long::toString), attributeFilters)
        val service = createSearchService()
        val transactionId = collection.searchTransactionId ?: SearchTransactions.standalone()
        val request = createSearchRequest(
            query = "", searchType = "poi", useAdvancedSearch = true, detail = true,
            latitude = latitude, longitude = longitude, maxSize = maxSize,
            filter = filter, wkt = wkt?.takeIf(String::isNotBlank),
            wktBufferMeters = null,
            wktMode = if (wkt.isNullOrBlank()) null else "FILTER",
            transactionId = transactionId
        )
        return GatewayPoiSearchSession { offset ->
            withContext(Dispatchers.IO) {
                require(offset in 0 until 10000)
                request.setOffset(offset)
                // The final page must fit inside the 10000-result window.
                request.setMaxSize(minOf(maxSize, 10000 - offset))
                val response = service.searchTyped(request)
                requireAttributeFiltersApplied(response.toItemList(), attributeFilters)
                val items = parseSearchResponse(response, transactionId).filter {
                    it.searchResultType.equals("poi", true) && it.hasValidCoordinates()
                }
                val more = response.getHasMore()
                val next = response.getNextOffset().nullableDouble()?.toInt()
                Log.d("GatewaySearchService", "poiPage offset=$offset count=${items.size} next=$next")
                GatewayPoiPage(items, next.takeIf {
                    more.getType() == VariantType.VARIANT_TYPE_BOOL && more.getBool() &&
                        it != null && it > offset && it < 10000
                })
            }
        }
    }

    private suspend fun searchViaSdk(
        query: String,
        latitude: Double?,
        longitude: Double?,
        wkt: String? = null,
        transactionScope: SearchTransactionScope
    ): List<DTOAddressInfo> {
        val service = createSearchService()
        Log.d(
            "GatewaySearchService",
            "searchViaSdk query=$query baseUrl=${BaseSettings.SEARCH_GATEWAY_BASE_URL} search=${BaseSettings.SEARCH_ENDPOINT} advanced=${BaseSettings.SEARCH_ADVANCED_ENDPOINT}"
        )

        val transactionId = requireNotNull(
            SearchTransactions.manager(transactionScope).forSearch(query)
        )
        val suggestRequest = createSearchRequest(
            query = query,
            searchType = "suggest",
            useAdvancedSearch = true,
            detail = true,
            latitude = latitude,
            longitude = longitude,
            maxSize = if (query.isBlank()) 8 else 12,
            wkt = wkt,
            transactionId = transactionId
        )
        val suggestResponse = service.searchTyped(suggestRequest)
        Log.d("GatewaySearchService", "suggestResponse itemCount=${suggestResponse.getItemCount()}")
        return parseSearchResponse(suggestResponse, transactionId)
    }

    private suspend fun createSearchService(): YolbilSearchService {
        val service = YolbilSearchService(BaseSettings.SEARCH_GATEWAY_BASE_URL)
        service.setTokenManager(GatewayTokenManager.getSharedInstance())
        service.setSearchEndpoint(BaseSettings.SEARCH_ENDPOINT)
        service.setAdvancedSearchEndpoint(BaseSettings.SEARCH_ADVANCED_ENDPOINT)
        service.setGetEndpoint(BaseSettings.SEARCH_GET_ENDPOINT)
        service.setCategoriesEndpoint(BaseSettings.SEARCH_CATEGORIES_ENDPOINT)
        service.setBrandsEndpoint(BaseSettings.SEARCH_BRANDS_ENDPOINT)
        service.setAttributesEndpoint(BaseSettings.SEARCH_ATTRIBUTES_ENDPOINT)
        service.setReverseGeocodeEndpoint(BaseSettings.SEARCH_REVERSE_GEOCODE_ENDPOINT)
        if (BaseSettings.SEARCH_DELETE_HISTORY_ENDPOINT.isNotBlank()) {
            service.setDeleteHistoryEndpoint(BaseSettings.SEARCH_DELETE_HISTORY_ENDPOINT)
            // The gateway exposes history removal as POST remove-history (member login required), not DELETE.
            service.setDeleteHistoryMethod("POST")
        }
        return service
    }

    private fun createSearchRequest(
        query: String,
        searchType: String,
        useAdvancedSearch: Boolean,
        detail: Boolean,
        latitude: Double?,
        longitude: Double?,
        maxSize: Int,
        filter: Variant? = null,
        wkt: String? = null,
        wktBufferMeters: Int? = null,
        wktMode: String? = null,
        offset: Int? = null,
        transactionId: String = SearchTransactions.standalone()
    ): YolbilSearchRequest {
        val request = YolbilSearchRequest()
        request.setQuery(query)
        request.setSearchType(searchType)
        request.setMaxSize(maxSize)
        request.setLanguage(resolveLanguage())
        request.setDetail(detail)
        request.setUseAdvancedSearch(useAdvancedSearch)
        offset?.let(request::setOffset)
        filter?.let { request.setFilter(it) }
        wkt?.takeIf { it.isNotBlank() }?.let {
            request.setWKT(it)
            wktMode?.let(request::setWKTMode)
            wktBufferMeters?.takeIf { buffer -> buffer > 0 }?.let(request::setWKTBuffer)
        }
        request.setUserId(resolveUserId())
        request.setTransactionId(transactionId)
        request.setDeviceId(resolveDeviceId())
        if (longitude != null && latitude != null && longitude.isFinite() && latitude.isFinite() &&
            longitude in -180.0..180.0 && latitude in -90.0..90.0) {
            request.setUserLongitude(longitude)
            request.setUserLatitude(latitude)
        }
        return request
    }

    private fun getCachedPois(key: String): List<Poi>? {
        val entry = poiCache[key] ?: return null
        if (System.currentTimeMillis() - entry.createdAtMillis <= POI_CACHE_TTL_MILLIS) {
            return entry.pois
        }
        poiCache.remove(key, entry)
        return null
    }

    private fun createGetRequest(
        id: Long,
        type: String,
        latitude: Double?,
        longitude: Double?,
        transactionId: String
    ): YolbilGetRequest {
        val request = YolbilGetRequest()
        request.setId(id)
        request.setType(type)
        request.setLanguage(resolveLanguage())
        request.setWithGeometry(true)
        request.setUserId(resolveUserId())
        request.setTransactionId(transactionId)
        request.setDeviceId(resolveDeviceId())
        if (longitude != null && latitude != null && longitude.isFinite() && latitude.isFinite() &&
            longitude in -180.0..180.0 && latitude in -90.0..90.0) {
            request.setUserLongitude(longitude)
            request.setUserLatitude(latitude)
        }
        return request
    }

    private fun parseSearchResponse(
        response: YolbilSearchResponse,
        transactionId: String? = null
    ): List<DTOAddressInfo> {
        return response.toItemList().map {
            it.toDtoAddressInfo().apply { searchTransactionId = transactionId }
        }
    }

    private fun completeSearchTransaction(transactionId: String?) {
        SearchTransactionScope.entries.forEach { scope ->
            SearchTransactions.manager(scope).complete(transactionId)
        }
    }

    private fun mergeSearchItem(base: DTOAddressInfo, data: YolbilSearchItem?): DTOAddressInfo {
        if (data == null) return base
        val updated = data.toDtoAddressInfo()
        return base.copy(
            adres = updated.adres ?: base.adres,
            tip = updated.tip ?: base.tip,
            poiadi = updated.poiadi ?: base.poiadi,
            csb = updated.csb ?: base.csb,
            mahalle = updated.mahalle ?: base.mahalle,
            ilce = updated.ilce ?: base.ilce,
            il = updated.il ?: base.il,
            POSTAKODU = updated.POSTAKODU.takeIf { it != 0 } ?: base.POSTAKODU,
            boylam = updated.boylam.takeIf { it != 0.0 } ?: base.boylam,
            enlem = updated.enlem.takeIf { it != 0.0 } ?: base.enlem,
            poiid = updated.poiid.takeIf { it != 0 } ?: base.poiid,
            searchBrandIds = updated.searchBrandIds.takeIf { it.isNotEmpty() } ?: base.searchBrandIds,
            searchHasCoordinates = updated.searchHasCoordinates ?: base.searchHasCoordinates,
            searchWkt = updated.searchWkt ?: base.searchWkt,
            searchRawPayload = updated.searchRawPayload ?: base.searchRawPayload,
            searchDetailPayload = updated.searchDetailPayload ?: base.searchDetailPayload
        )
    }

    private fun resolveLanguage(): String {
        val language = preferences.getUserLanguage()?.lowercase(Locale.ROOT)?.substringBefore('-')
            ?: BaseSettings.SEARCH_DEFAULT_LANGUAGE
        return language.takeIf { it in setOf("tr", "en") } ?: "tr"
    }

    private fun resolveUserId(): String {
        val current = preferences.getString("search_gateway_user_id").ifBlank { resolveDeviceId() }
        if (current.matches(Regex("[0-9a-fA-F-]{8,36}"))) return current
        val normalized = UUID.nameUUIDFromBytes(current.toByteArray(Charsets.UTF_8)).toString()
        preferences.saveString("search_gateway_user_id", normalized)
        return normalized
    }

    private fun resolveDeviceId(): String {
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.ifBlank { "android-${Locale.getDefault().language}" }
            ?: "android-${Locale.getDefault().language}"
    }

    private data class PoiCacheEntry(
        val createdAtMillis: Long,
        val pois: List<Poi>
    )

    companion object {
        private const val DEFAULT_ROUTE_POI_BUFFER_METERS = 1_000
        private const val MAX_POI_RESULT_COUNT = 100
        private const val POI_CACHE_TTL_MILLIS = 5 * 60 * 1000L
        private val poiCache = ConcurrentHashMap<String, PoiCacheEntry>()
    }

}

private fun DTOAddressInfo.searchUniqueKey(): String {
    return "${searchResultType.orEmpty()}_${searchResultId ?: 0L}_${displayKey()}"
}

private fun DTOAddressInfo.displayKey(): String {
    return "${poiadi.orEmpty()}_${adres.orEmpty()}_${boylam}_${enlem}"
}

private fun YolbilSearchResponse.firstItemOrNull(): YolbilSearchItem? {
    requireSuccessfulResponse(getRawPayload())
    val itemsVector = getItems()
    return if (itemsVector != null && itemsVector.size() > 0) itemsVector.get(0) else null
}

private fun YolbilReverseGeocodeResponse.firstItemOrNull(): YolbilReverseGeocodeItem? {
    requireSuccessfulResponse(getRawPayload())
    val itemsVector = getItems()
    return if (itemsVector != null && itemsVector.size() > 0) itemsVector.get(0) else null
}

private fun YolbilSearchResponse.toItemList(): List<YolbilSearchItem> {
    requireSuccessfulResponse(getRawPayload())
    val itemsVector = getItems() ?: return emptyList()
    val result = ArrayList<YolbilSearchItem>(itemsVector.size().toInt())
    for (index in 0 until itemsVector.size()) {
        result.add(itemsVector.get(index.toInt()))
    }
    return result
}

private fun YolbilSearchItem.toDtoAddressInfo(): DTOAddressInfo {
    val detailValue = getDetail()
    val street = detailValue?.getStreet()
    val suburb = detailValue?.getSuburb()
    val neighbourhood = detailValue?.getNeighbourhood()
    val district = detailValue?.getDistrict()
    val province = detailValue?.getProvince()
    val poiDetail = detailValue?.getPoi()

    val detailAddress = listOfNotNull(
        street?.getName()?.takeIf { it.isNotBlank() },
        suburb?.getName()?.takeIf { it.isNotBlank() },
        district?.getName()?.takeIf { it.isNotBlank() },
        province?.getName()?.takeIf { it.isNotBlank() }
    ).joinToString(" ")

    val resultType = getType().takeIf { it.isNotBlank() }
    val resultName = getName().takeIf { it.isNotBlank() }
    val resultAddress = getAddress().takeIf { it.isNotBlank() }
    val resultSource = getSource().takeIf { it.isNotBlank() }

    return DTOAddressInfo(
        adres = resultAddress ?: resultName,
        tip = resultType?.legacyTip(),
        poiadi = if (resultType.equals("poi", true) || resultSource.equals("brand", true) || resultSource.equals("category", true)) resultName else null,
        csb = street?.getName(),
        mahalle = suburb?.getName() ?: neighbourhood?.getName(),
        ilce = district?.getName(),
        il = province?.getName(),
        POSTAKODU = suburb?.getPostalCode()?.toIntOrNull() ?: 0,
        boylam = getLongitude(),
        enlem = getLatitude(),
        mesafe = if (isDistanceDefined()) getDistance().toInt() else 0,
        poiid = poiDetail?.getId()?.toInt() ?: 0,
        searchResultId = getId().takeIf { isIdDefined() },
            searchResultType = resultType,
            searchSource = resultSource,
            searchIsUserData = isUserData(),
            searchHistoryDate = getSearchHistoryDate().takeIf { it.isNotBlank() },
            searchPoiBrandId = poiDetail?.getBrandId()?.takeIf { it > 0 },
            searchBrandIds = getBrandIds().toLongList(),
            searchPoiSubCategoryId = poiDetail?.getSubCategoryId()?.takeIf { it > 0 },
            searchPoiSubCategoryIds = getPoiSubCatId().toLongList(),
            searchHasCoordinates = isLocationDefined(),
            searchWkt = getWkt().takeIf { it.isNotBlank() },
            searchRawPayload = getRawPayload().toString(),
            searchDetailPayload = detailValue?.getRawPayload()?.toString(),
        Yol_Adi = detailAddress.takeIf { it.isNotBlank() }
    )
}

private fun YolbilSearchItem.toAppPoi(): Poi? {
    if (!getType().equals("poi", ignoreCase = true)) return null
    if (!isLocationDefined()) return null

    val detailValue = getDetail()
    val poiDetail = detailValue?.getPoi()
    val province = detailValue?.getProvince()
    val district = detailValue?.getDistrict()
    val neighbourhood = detailValue?.getNeighbourhood()
    val suburb = detailValue?.getSuburb()
    val street = detailValue?.getStreet()

    return Poi(
        basarId = (poiDetail?.getId()?.takeIf { it > 0 } ?: getId()).coerceAtLeast(0),
        adi = getName().takeIf { it.isNotBlank() },
        kategori = poiDetail?.getSubCategoryName()?.takeIf { it.isNotBlank() },
        ustKategori = poiDetail?.getParentCategoryName()?.takeIf { it.isNotBlank() },
        lon = getLongitude(),
        lat = getLatitude(),
        ilId = province?.getId()?.coerceAtLeast(0) ?: 0,
        ilceId = district?.getId()?.coerceAtLeast(0) ?: 0,
        mahId = (suburb?.getId() ?: neighbourhood?.getId())?.coerceAtLeast(0) ?: 0,
        il = province?.getName()?.takeIf { it.isNotBlank() },
        ilce = district?.getName()?.takeIf { it.isNotBlank() },
        mesafe = getDistance(),
        telefon = poiDetail?.getPhone()?.takeIf { it.isNotBlank() },
        web = poiDetail?.getWeb()?.takeIf { it.isNotBlank() },
        email = poiDetail?.getMail()?.takeIf { it.isNotBlank() },
        csbm = street?.getName()?.takeIf { it.isNotBlank() },
        csbmId = street?.getId()?.takeIf { it > 0 }?.toInt(),
        mahalle = suburb?.getName()?.takeIf { it.isNotBlank() }
            ?: neighbourhood?.getName()?.takeIf { it.isNotBlank() }
    )
}

private fun YolbilReverseGeocodeItem.toDtoAddressInfo(): DTOAddressInfo {
    val detailValue = getDetail().takeIf { it.getType() == VariantType.VARIANT_TYPE_OBJECT }

    val countryName = detailValue.readChildName("country")
    val provinceName = detailValue.readChildName("province") ?: detailValue.readChildName("state")
    val districtName = detailValue.readChildName("district")
    val neighbourhoodName = detailValue.readChildName("neighbourhood")
    val suburbName = detailValue.readChildName("suburb")
    val streetName = detailValue.readChildName("street")
    val buildingName = detailValue.readChildName("buildingNumber")
    val houseNumberName = detailValue.readChildName("houseNumber")
    val landUseName = detailValue.readNestedString("landUse", "name")
    val poiId = detailValue.readNestedLong("poi", "id")?.toInt() ?: 0
    val suburbPostalCode = detailValue.readNestedString("suburb", "postalCode")?.toIntOrNull()
    val neighbourhoodPostalCode = detailValue.readNestedString("neighbourhood", "postalCode")?.toIntOrNull()

    val resultType = getType().takeIf { it.isNotBlank() }
    val resultName = getName().takeIf { it.isNotBlank() }
    val resultAddress = getAddress().takeIf { it.isNotBlank() }
    val resultSource = getSource().takeIf { it.isNotBlank() }
    val roadLine = listOfNotNull(streetName, buildingName ?: houseNumberName).joinToString(" ").trim().takeIf { it.isNotBlank() }
    val addressText = resultAddress
        ?: listOfNotNull(roadLine, neighbourhoodName ?: suburbName, districtName, provinceName).joinToString(" ").trim().takeIf { it.isNotBlank() }
        ?: resultName

    return DTOAddressInfo(
        adres = addressText,
        tip = resultType?.legacyTip(),
        poiadi = if (resultType.equals("poi", true)) resultName else landUseName?.takeIf { resultType.equals("landUse", true) },
        csb = streetName,
        mahalle = suburbName ?: neighbourhoodName,
        ilce = districtName,
        il = provinceName,
        boylam = getLongitude(),
        enlem = getLatitude(),
        mesafe = 0,
        poiid = poiId,
        buildingNO = houseNumberName ?: buildingName,
        Il_Adi = provinceName,
        Ilce_Adi = districtName,
        Mahalle_Adi = suburbName ?: neighbourhoodName,
        POSTAKODU = suburbPostalCode ?: neighbourhoodPostalCode ?: 0,
        Ulke_Adi = countryName,
        Yol_Adi = roadLine ?: streetName,
        searchResultId = getId(),
        searchResultType = resultType,
        searchSource = resultSource,
        searchIsUserData = isUserData(),
        searchWkt = getWkt().takeIf { it.isNotBlank() },
        searchRawPayload = getRawPayload().toString(),
        searchDetailPayload = detailValue?.toString()
    )
}

private fun Variant?.readChildName(key: String): String? {
    return readNestedString(key, "name")
}

private fun Variant?.readNestedString(objectKey: String, fieldKey: String): String? {
    val nested = readNestedVariant(objectKey) ?: return null
    return nested.getObjectElement(fieldKey).takeIf { it.getType() == VariantType.VARIANT_TYPE_STRING }?.getString()?.takeIf { it.isNotBlank() }
}

private fun Variant?.readNestedLong(objectKey: String, fieldKey: String): Long? {
    val nested = readNestedVariant(objectKey) ?: return null
    val value = nested.getObjectElement(fieldKey)
    return when (value.getType()) {
        VariantType.VARIANT_TYPE_INTEGER -> value.getLong()
        VariantType.VARIANT_TYPE_DOUBLE -> value.getDouble().toLong()
        else -> null
    }
}

private fun Variant?.readNestedVariant(objectKey: String): Variant? {
    val detail = this ?: return null
    if (detail.getType() != VariantType.VARIANT_TYPE_OBJECT || !detail.containsObjectKey(objectKey)) {
        return null
    }
    val nested = detail.getObjectElement(objectKey)
    return nested.takeIf { it.getType() == VariantType.VARIANT_TYPE_OBJECT }
}

// Farklı anahtarlar VE, aynı anahtardaki değerler VEYA ile birleşir.
private fun buildPoiFilter(key: String, values: List<String>, attributeFilters: List<PoiAttributeFilter>): Variant {
    val entries = linkedMapOf(key to values)
    attributeFilters.forEach { filter ->
        entries[filter.filterKey] = (entries[filter.filterKey].orEmpty() + filter.values).distinct()
    }
    return VariantObjectBuilder().apply {
        entries.forEach { (entryKey, entryValues) ->
            val valueArrayBuilder = VariantArrayBuilder()
            entryValues.forEach(valueArrayBuilder::addString)
            setVariant(entryKey, valueArrayBuilder.buildVariant())
        }
    }.buildVariant()
}

// Tanınmayan attribute/operatör sunucuda sessizce yok sayılır ve sonuçlar filtresiz döner.
// Filtreye uyan her POI o attribute'u taşımak zorunda olduğundan eksikse filtre uygulanmamıştır.
private fun requireAttributeFiltersApplied(items: List<YolbilSearchItem>, filters: List<PoiAttributeFilter>) {
    if (filters.isEmpty()) return
    val wanted = filters.map { it.attribute.key }.distinct()
    items.forEach { item ->
        val attributes = item.getDetail()?.getPoi()?.getAttributes()
            ?.takeIf { it.getType() == VariantType.VARIANT_TYPE_OBJECT }
        val keys = attributes?.getObjectKeys()
        val present = buildSet {
            if (keys != null) for (index in 0 until keys.size().toInt()) add(keys.get(index).lowercase(Locale.ROOT))
        }
        check(wanted.all { it in present }) { "POI attribute filter was ignored by the server" }
    }
}

private fun Variant.toLongList(): List<Long> {
    if (getType() != VariantType.VARIANT_TYPE_ARRAY) return emptyList()
    return buildList {
        repeat(getArraySize()) { index ->
            val value = getArrayElement(index)
            val id = when (value.getType()) {
                VariantType.VARIANT_TYPE_INTEGER -> value.getLong()
                VariantType.VARIANT_TYPE_DOUBLE -> value.getDouble().toLong()
                VariantType.VARIANT_TYPE_STRING -> value.getString().toLongOrNull()
                else -> null
            }
            if (id != null && id > 0) add(id)
        }
    }.distinct()
}

private fun String.legacyTip(): String {
    return when (lowercase(Locale.getDefault())) {
        "province" -> "Province"
        "district" -> "District"
        "suburb", "neighbourhood", "neighbor" -> "Neighbor"
        "street" -> "Y"
        "poi" -> "P"
        "town" -> "Town"
        else -> this
    }
}

private fun Variant.nullableDouble(): Double? = when (getType()) {
    VariantType.VARIANT_TYPE_INTEGER -> getLong().toDouble()
    VariantType.VARIANT_TYPE_DOUBLE -> getDouble().takeIf(Double::isFinite)
    else -> null
}

private fun requireSuccessfulResponse(payload: Variant) {
    val status = payload.getObjectElement("status")
    check(status.getType() == VariantType.VARIANT_TYPE_BOOL && status.getBool()) {
        payload.getObjectElement("message").let {
            if (it.getType() == VariantType.VARIANT_TYPE_STRING) it.getString() else "Search response failed"
        }
    }
}
