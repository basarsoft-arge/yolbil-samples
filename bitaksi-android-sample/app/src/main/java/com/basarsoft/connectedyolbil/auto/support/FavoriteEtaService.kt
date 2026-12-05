package com.basarsoft.connectedyolbil.auto.support

import android.util.Log
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.route.RouteMatrixRequest
import com.basarsoft.yolbil.route.RouteService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.ceil

/**
 * Favori adreslerin varış sürelerini gateway Route Service matris ucundan alır.
 * Kimlik doğrulama, arama ve navigasyonla aynı paylaşılan GatewayTokenManager oturumundan gelir;
 * ayrı accId/appCode veya API key verilmez.
 */
object FavoriteEtaService {
    private const val TAG = "FavoriteEtaService"
    private const val CURRENT_LOCATION_ID = "current-location"
    private const val REQUEST_TIMEOUT_MS = 15000

    /** Route Service'in kabul ettiği profiller; bunun dışındaki değer HTTP 400 ile reddedilir. */
    private val SUPPORTED_PROFILES = setOf("car", "truck", "pedestrian")

    /**
     * @param profile Rota profili; MapSettingsViewModel.vehicleType karşılığı
     *                ("car", "truck", "pedestrian").
     * @param avoidPrivateRoads Kullanıcının rota ayarı özel yolları dışlıyor mu.
     * @param onSuccess Ulaşılamayan favoriler haritada yer almaz; sıfır dakika olarak raporlanmaz.
     */
    fun fetchFavoriteEtas(
        favorites: List<DTOAddressInfo>,
        currentPosition: MapPos,
        liveTraffic: Boolean,
        profile: String,
        avoidPrivateRoads: Boolean,
        onSuccess: (Map<String, Int>) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        if (favorites.isEmpty()) {
            onSuccess(emptyMap())
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val routeService = RouteService(BaseSettings.NAVIGATION_GATEWAY_BASE_URL)
                routeService.setTimeoutMilliseconds(REQUEST_TIMEOUT_MS)

                val request = RouteMatrixRequest()
                request.setProfile(if (profile in SUPPORTED_PROFILES) profile else "car")
                // 1 en kısa süre, 2 canlı trafik dahil en kısa süre.
                request.setMode(if (liveTraffic) 2 else 1)
                request.setPrivateRoads(if (avoidPrivateRoads) "avoid" else "use")

                // Id'ler servis tarafında zorunludur ve yanıtta her favoriyi tanımlar.
                val keyById = linkedMapOf<String, String>()
                favorites.forEachIndexed { index, favorite ->
                    val id = "favorite-$index"
                    keyById[id] = favorite.etaKey()
                    request.addToNode(id, favorite.boylam, favorite.enlem)
                }
                request.addFromNode(CURRENT_LOCATION_ID, currentPosition.x, currentPosition.y)

                val matrix = routeService.calculateMatrix(request).matrixResult

                val etaMap = mutableMapOf<String, Int>()
                for (i in 0 until matrix.elementCount) {
                    val element = matrix.getElement(i) ?: continue
                    val favoriteKey = keyById[element.toId] ?: continue
                    // Ulaşılamayan çiftlerde status "no_route" veya "snap_failed_*" gelir ve süre
                    // boştur; atlamak favoriyi süresiz bırakır, 0 dk göstermez.
                    if (!element.hasDuration()) continue
                    val minutes = ceil(element.duration / 60.0).toInt().coerceAtLeast(0)
                    etaMap[favoriteKey] = minutes
                }

                withContext(Dispatchers.Main) {
                    onSuccess(etaMap)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Matrix request failed: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    onError(e.message ?: "Matrix error")
                }
            }
        }
    }
}

fun DTOAddressInfo.etaKey(): String {
    return String.format(Locale.US, "%.6f_%.6f", boylam, enlem)
}
