package com.basarsoft.connectedyolbil.model.dto

// Ag ve servis katmaninda kullanilan DTO model tanimlarini icerir.

import com.google.gson.annotations.SerializedName

/**
 * TSP Node representing a waypoint with time windows
 */
data class TspNode(
    @SerializedName("guid")
    val guid: String,
    
    @SerializedName("longitude")
    val longitude: Double,
    
    @SerializedName("latitude")
    val latitude: Double,
    
    @SerializedName("serviceDuration")
    val serviceDuration: String = "00:03:00", // Default 3 minutes service time
    
    @SerializedName("readyTime")
    val readyTime: String = "00:00:00", // Earliest time to visit
    
    @SerializedName("dueTime")
    val dueTime: String = "23:59:59" // Latest time to visit
)

/**
 * TSP Origin/Depot representing the starting point
 */
data class TspOrigin(
    @SerializedName("guid")
    val guid: String,
    
    @SerializedName("longitude")
    val longitude: Double,
    
    @SerializedName("latitude")
    val latitude: Double,
    
    @SerializedName("serviceDuration")
    val serviceDuration: String = "00:03:00",
    
    @SerializedName("readyTime")
    val readyTime: String,
    
    @SerializedName("dueTime")
    val dueTime: String = "23:59:59"
)

/**
 * TSP Request for route optimization
 */
data class TspRequest(
    @SerializedName("origin")
    val origin: TspOrigin,
    
    @SerializedName("nodes")
    val nodes: List<TspNode>,
    
    @SerializedName("destination")
    val destination: TspNode? = null,
    
    @SerializedName("drawRoute")
    val drawRoute: Boolean = true,
    
    @SerializedName("liveTraffic")
    val liveTraffic: Boolean = false,
    
    @SerializedName("returnStart")
    val returnStart: Boolean = false,
    
    @SerializedName("costType")
    val costType: Int = 1, // 0: Shortest path, 1: Fastest path
    
    @SerializedName("isPedestrian")
    val isPedestrian: Boolean = false,
    
    @SerializedName("multiplyTime")
    val multiplyTime: Float = 1f,
    
    @SerializedName("consolidateType")
    val consolidateType: Int = 2, // 1: Bird's eye, 2: isPedestrian distance, 3: Walking distance
    
    @SerializedName("consolidateDistance")
    val consolidateDistance: Int = 100, // Distance in meters for grouping nodes
    
    @SerializedName("forceaccess")
    val forceaccess: Int = 0,
    
    @SerializedName("Lang")
    val lang: String = "tr"
)

/**
 * Individual ordered point in TSP response
 */
data class TspOrder(
    @SerializedName("guid")
    val guid: String,
    
    @SerializedName("index")
    val index: Int,
    
    @SerializedName("time")
    val time: Double,
    
    @SerializedName("distance")
    val distance: Double,
    
    @SerializedName("reachTime")
    val reachTime: Long,
    
    @SerializedName("outTime")
    val outTime: Long,
    
    @SerializedName("longitude")
    val longitude: Double,
    
    @SerializedName("latitude")
    val latitude: Double,
    
    @SerializedName("order")
    val order: Int
)

/**
 * TSP Response containing optimized route
 */
data class TspResponse(
    @SerializedName("code")
    val code: Int, // 1: Succeeded, other values indicate errors
    
    @SerializedName("distance")
    val distance: Double?, // Distance in meters
    
    @SerializedName("duration")
    val duration: Double?, // Duration in seconds
    
    @SerializedName("message")
    val message: String,
    
    @SerializedName("orders")
    val orders: List<TspOrder>?,
    
    @SerializedName("wkt")
    val wkt: String? // Route in Well-Known Text format
)

/**
 * TSP Async Response for async endpoints
 */
data class TspAsyncResponse(
    @SerializedName("Code")
    val code: Int, // 0: Error, 1: Success, 2: Warning, 3: Unauthorized
    
    @SerializedName("Message")
    val message: String,
    
    @SerializedName("Data")
    val data: String? // Calculation ID for async operations
)
