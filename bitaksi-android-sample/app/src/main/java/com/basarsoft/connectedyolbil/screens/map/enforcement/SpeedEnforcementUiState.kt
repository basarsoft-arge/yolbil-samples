package com.basarsoft.connectedyolbil.screens.map.enforcement

import androidx.compose.runtime.mutableStateOf
import com.basarsoft.yolbil.navigation.CorridorProgress
import com.basarsoft.yolbil.navigation.CorridorState
import com.basarsoft.yolbil.navigation.RouteMatchState
import com.basarsoft.yolbil.navigation.SpeedEnforcementItemKind
import com.basarsoft.yolbil.navigation.SpeedEnforcementSnapshot
import kotlin.math.ceil

/** Route preview card line: the selected alternative's corridor and radars. */
data class RouteEnforcementSummary(
    val corridorName: String?,
    val corridorLengthM: Double,
    val corridorMinTransitSec: Double,
    val corridorLimitKmh: Int,
    val corridorMeasured: Boolean,
    val extraCorridors: Int,
    val radarCount: Int,
    val nearestRadarM: Double
)

/** Gauge under the speed-limit sign while approaching or driving an average-speed corridor. */
data class CorridorHud(
    val limitKmh: Int,
    val approaching: Boolean,
    val distanceToEntryM: Double,
    val averageKmh: Int?,
    val aboveLimit: Boolean,
    val remainingM: Double,
    val recommendedKmh: Int?
)

enum class CarTripTone { RADAR, APPROACH, NORMAL, ABOVE }
data class CarTripLine(val tone: CarTripTone, val text: String)

/** Compose state fed by the SDK speed-enforcement listeners (always updated on the main thread). */
/** A radar ahead on the route: distance along the route from the vehicle and its position. */
data class UpcomingRadar(val distanceM: Double, val longitude: Double, val latitude: Double)

object SpeedEnforcementUi {
    val routeSummary = mutableStateOf<RouteEnforcementSummary?>(null)
    val corridorHud = mutableStateOf<CorridorHud?>(null)
    /** Remaining metres to the radar being warned about, -1 without one. Read by the Android Auto gauge. */
    @Volatile var radarApproachM = -1.0
    /** Route preview details opened under the arrival time. Closed for every new route search;
     * kept while the user switches between alternatives of the same search. */
    val summaryExpanded = mutableStateOf(false)
    /** Route distance to the nearest radar or corridor camera ahead while navigating, metres; -1 when none.
     * Read by the navigation camera on every location update, so it is a plain volatile, not Compose state. */
    @Volatile var nextEnforcementAheadM = -1.0
    /** Route progress of the active navigation, metres; -1 when not navigating. Keeps tapped card distances live. */
    @Volatile var routeProgressM = -1.0
    /** Radars ahead on the active route, nearest first. Read by the developer "jump to radar" button. */
    @Volatile var upcomingRadars: List<UpcomingRadar> = emptyList()
    /** A radar is far enough ahead for the developer jump. Compose state for the button. */
    val radarJumpAvailable = mutableStateOf(false)

    fun clear() {
        routeSummary.value = null
        summaryExpanded.value = false
        nextEnforcementAheadM = -1.0
        routeProgressM = -1.0
        corridorHud.value = null
        upcomingRadars = emptyList()
        radarJumpAvailable.value = false
    }

    internal fun upcomingRadarsOf(snapshot: SpeedEnforcementSnapshot): List<UpcomingRadar> {
        if (!snapshot.isNavigating) return emptyList()
        return (0 until snapshot.upcomingCount).map { snapshot.getUpcoming(it) }
            .filter { it.kind == SpeedEnforcementItemKind.ENFORCEMENT_ITEM_RADAR && it.radar != null }
            .map { UpcomingRadar(it.distanceM, it.radar.longitude, it.radar.latitude) }
    }

    /** Values are copied out of the SDK objects: the snapshot may be replaced at any time. */
    internal fun summaryOf(snapshot: SpeedEnforcementSnapshot): RouteEnforcementSummary? {
        if (snapshot.isNavigating || snapshot.routeCount == 0) return null
        val index = snapshot.selectedRouteIndex
        if (index < 0 || index >= snapshot.routeCount) return null
        val summary = snapshot.getRouteSummary(index)
        if (summary.state != RouteMatchState.ROUTE_MATCH_READY) return null
        // A kind turned off in the settings is left out of the preview too.
        val settings = snapshot.settings
        val radarCount = if (settings.isFixedRadarEnabled) summary.radarCount else 0
        val corridorCount = if (settings.isAverageSpeedCorridorEnabled) summary.corridorCount else 0
        if (radarCount == 0 && corridorCount == 0) return null
        val corridor = if (corridorCount > 0) summary.getCorridor(0) else null
        return RouteEnforcementSummary(
            corridorName = corridor?.let { if (it.hasName()) it.name else "" },
            corridorLengthM = corridor?.lengthM ?: 0.0,
            corridorMinTransitSec = corridor?.minTransitSec ?: 0.0,
            corridorLimitKmh = corridor?.speedLimitKmh?.toInt() ?: 0,
            corridorMeasured = corridor != null && summary.isCorridorMeasured(0),
            extraCorridors = maxOf(0, corridorCount - 1),
            radarCount = radarCount,
            nearestRadarM = summary.nearestRadarDistanceM
        )
    }

    /** "1 hız koridoru · 7 radar" for one route of the preview, empty while unknown or nothing to show. */
    fun routeSummaryLine(context: android.content.Context, snapshot: SpeedEnforcementSnapshot?, index: Int): String {
        if (snapshot == null || index < 0 || index >= snapshot.routeCount) return ""
        val summary = snapshot.getRouteSummary(index)
        if (summary.state != RouteMatchState.ROUTE_MATCH_READY) return ""
        val settings = snapshot.settings
        return listOfNotNull(
            summary.corridorCount.takeIf { it > 0 && settings.isAverageSpeedCorridorEnabled }
                ?.let { context.getString(com.basarsoft.connectedyolbil.R.string.enf_count_corridor, it) },
            summary.radarCount.takeIf { it > 0 && settings.isFixedRadarEnabled }
                ?.let { context.getString(com.basarsoft.connectedyolbil.R.string.enf_count_radar, it) }
        ).joinToString(" · ")
    }

    /** What the car's trip card says now; null without anything to tell. */
    fun carTripLine(context: android.content.Context): CarTripLine? {
        val radar = radarApproachM
        if (radar >= 0) return CarTripLine(CarTripTone.RADAR, context.getString(com.basarsoft.connectedyolbil.R.string.enf_aa_trip_radar, carDistance(radar)))
        val hud = corridorHud.value ?: return null
        if (hud.approaching) return CarTripLine(CarTripTone.APPROACH, context.getString(com.basarsoft.connectedyolbil.R.string.enf_aa_trip_corridor, carDistance(hud.distanceToEntryM)))
        val average = hud.averageKmh?.toString()
            ?: return CarTripLine(CarTripTone.NORMAL, context.getString(com.basarsoft.connectedyolbil.R.string.enf_aa_trip_partial, carDistance(hud.remainingM)))
        val keep = hud.recommendedKmh
        if (hud.aboveLimit && keep != null) return CarTripLine(CarTripTone.ABOVE, context.getString(com.basarsoft.connectedyolbil.R.string.enf_aa_trip_above, average, keep))
        return CarTripLine(if (hud.aboveLimit) CarTripTone.ABOVE else CarTripTone.NORMAL,
            context.getString(com.basarsoft.connectedyolbil.R.string.enf_aa_trip_average, average, carDistance(hud.remainingM)))
    }

    private fun carDistance(metres: Double): String =
        if (metres < 950) "${(Math.round(metres / 50) * 50).coerceAtLeast(50)}\u00A0m"
        else String.format(java.util.Locale("tr"), "%.1f\u00A0km", metres / 1000.0)

    internal fun radarApproachOf(snapshot: SpeedEnforcementSnapshot): Double {
        if (!snapshot.isNavigating) return -1.0
        return (0 until snapshot.radarCount).map { snapshot.getRadar(it) }
            .filter { it.isVisual && !it.isOppositeCarriagewayPossible }
            .minOfOrNull { it.distanceToRadarM } ?: -1.0
    }

    internal fun hudOf(snapshot: SpeedEnforcementSnapshot): CorridorHud? {
        if (!snapshot.isNavigating) return null
        // Corridor warnings or visual alerts turned off in the settings: no gauge either.
        val settings = snapshot.settings
        if (!settings.isAverageSpeedCorridorEnabled || !settings.isVisualAlertEnabled) return null
        var approaching: CorridorProgress? = null
        for (i in 0 until snapshot.corridorCount) {
            val progress = snapshot.getCorridor(i)
            val state = progress.state
            // Inside the corridor. Without a confirmed entry (route started inside, GPS lost at the entry
            // camera) there is no average, but the driver is still told it is a corridor and how much is left.
            val inside = (progress.hasEntryTime() && (state == CorridorState.CORRIDOR_STATE_ACTIVE || state == CorridorState.CORRIDOR_STATE_UNCERTAIN)) ||
                state == CorridorState.CORRIDOR_STATE_PARTIAL
            if (inside) {
                return CorridorHud(
                    limitKmh = progress.corridor.speedLimitKmh.toInt(),
                    approaching = false,
                    distanceToEntryM = 0.0,
                    // Rounded up: the driver never sees less than the camera measures, and 110.3 shows as
                    // 111 in red rather than 110 in red. The epsilon keeps an exact 80.0 at 80.
                    averageKmh = if (progress.hasAverageSpeed()) ceil(progress.averageSpeedKmh - 1e-6).toInt() else null,
                    aboveLimit = progress.hasAverageSpeed() && progress.isAverageAboveLimit,
                    remainingM = progress.remainingDistanceM,
                    recommendedKmh = if (progress.hasRecommendedMaxSpeed() && progress.isAverageAboveLimit)
                        progress.recommendedMaxSpeedKmh.toInt() else null
                )
            }
            if (state == CorridorState.CORRIDOR_STATE_APPROACHING && approaching == null) approaching = progress
        }
        val next = approaching ?: return null
        return CorridorHud(
            limitKmh = next.corridor.speedLimitKmh.toInt(),
            approaching = true,
            distanceToEntryM = next.distanceToEntryM,
            averageKmh = null,
            aboveLimit = false,
            remainingM = next.corridor.lengthM,
            recommendedKmh = null
        )
    }
}
