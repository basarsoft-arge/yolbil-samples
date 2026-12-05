package com.basarsoft.connectedyolbil.screens.map.support

// TSP ve coklu durak optimizasyonuna ait servis yardimcilarini icerir.

import android.util.Log
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.routing.TSPNode
import com.basarsoft.yolbil.routing.TSPRequestOption
import com.basarsoft.yolbil.routing.TSPResult
import com.basarsoft.yolbil.routing.TSPService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Service class for TSP (Traveling Salesman Problem) API integration using Basarsoft SDK
 */
object TspService {
    private const val TAG = "TspService"

    /**
     * Calculate optimized route using TSP SDK
     *
     * @param points List of address points to optimize
     * @param currentPosition Current user position (used as origin)
     * @param liveTraffic Whether to use live traffic data
     * @param costType 0 for shortest path, 1 for fastest path
     * @param onSuccess Callback when TSP calculation succeeds
     * @param onError Callback when TSP calculation fails
     */
    fun calculateOptimizedRoute(
        points: List<DTOAddressInfo>,
        currentPosition: MapPos,
        liveTraffic: Boolean = false,
        costType: Int = 1,
        onSuccess: (TSPResult, List<DTOAddressInfo>) -> Unit,
        onError: (String) -> Unit
    ) {
        if (points.isEmpty()) {
            onError("No points to optimize")
            return
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // Initialize TSP Service with credentials from BaseSettings or fallback
                val baseUrl = BaseSettings.BASE_URL
                val apiKey = BaseSettings.API_KEY

                val tspService = TSPService(baseUrl, apiKey)
                val options = TSPRequestOption()

                // Set Origin from current position
                // Note: Origin logic might vary. If current position is the start point, set it.
                // The provided example uses user's current location as origin if available.
                val originGuid = UUID.randomUUID().toString()
                val tspOrigin = TSPNode()
                tspOrigin.setLongitude(currentPosition.x)
                tspOrigin.setLatitude(currentPosition.y)
                tspOrigin.setGuid(originGuid)
                tspOrigin.setServiceDuration("00:03:00") // Default service duration
                tspOrigin.setReadyTime("00:00:00")
                tspOrigin.setDueTime("23:59:59")
                
                options.setOrigin(tspOrigin)
                Log.d(TAG, "Origin set: ${currentPosition.x}, ${currentPosition.y}")

                // Map points to TSPNodes and keep track of them for reordering
                val pointMap = mutableMapOf<String, DTOAddressInfo>()
                
                points.forEach { point ->
                    val guid = UUID.randomUUID().toString()
                    pointMap[guid] = point
                    
                    val node = TSPNode()
                    node.setLongitude(point.boylam)
                    node.setLatitude(point.enlem)
                    node.setGuid(guid)
                    node.setServiceDuration("00:03:00")
                    node.setReadyTime("00:00:00")
                    node.setDueTime("23:59:59")
                    
                    options.addNode(node)
                }

                // Set options
                options.setCostType(costType)
                options.setDrawRoute(true)
                options.setLiveTraffic(liveTraffic)
                options.setReturnStart(false) // Assuming false based on normal routing behavior

                Log.d(TAG, "Starting TSP calculation...")
                val result = tspService.calculateTSP(options)

                withContext(Dispatchers.Main) {
                    if (result != null && result.getCode() == 1) {
                        Log.d(TAG, "TSP Success! Distance: ${result.getDistance()}, Duration: ${result.getDuration()}")
                        
                        // Reorder points based on result
                        val optimizedPoints = reorderPoints(pointMap, result, originGuid)
                        
                        onSuccess(result, optimizedPoints)
                    } else {
                        val msg = result?.getMessage() ?: "Unknown error (null result)"
                        Log.e(TAG, "TSP Failed: $msg")
                        onError(msg)
                    }
                }

            } catch (e: Exception) {
                Log.e(TAG, "TSP Exception: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    onError("TSP Error: ${e.message}")
                }
            }
        }
    }

    private fun reorderPoints(
        pointMap: Map<String, DTOAddressInfo>,
        result: TSPResult,
        originGuid: String
    ): List<DTOAddressInfo> {
        val optimizedPoints = mutableListOf<DTOAddressInfo>()
        val orders = result.getOrders()

        if (orders != null) {
            for (i in 0 until orders.size().toInt()) {
                val order = orders.get(i)
                val guid = order.getGuid()
                
                // Skip origin if it appears in valid orders (it shouldn't be a destination usually unless returnStart is true)
                if (guid == originGuid) continue

                val point = pointMap[guid]
                if (point != null) {
                    optimizedPoints.add(point)
                } else {
                     Log.w(TAG, "Unknown GUID in result: $guid")
                }
            }
        }
        
        // Fallback if empty (shouldn't happen on success)
        if (optimizedPoints.isEmpty() && pointMap.isNotEmpty()) {
            Log.w(TAG, "Warning: Optimized points list is empty, falling back to original.")
            return pointMap.values.toList()
        }

        return optimizedPoints
    }
}
