package com.basarsoft.connectedyolbil.screens.map.navigation

import android.util.Log
import com.basarsoft.yolbil.navigation.NavigationCommand
import com.basarsoft.yolbil.navigation.YolbilNavigationBundle

private const val TAG = "RemainingInfo"
private const val SDK_FALLBACK_AFTER_PROGRESS_TIMEOUT_MS = 60_000L

internal enum class RemainingInfoSource {
    NAVIGATION_COMMAND,
    ROUTE_PROGRESS
}

internal data class RemainingRouteInfo(
    val distanceMeters: Double,
    val durationSeconds: Double,
    val source: RemainingInfoSource
)

private object RouteProgressRemainingInfoState {
    @Volatile
    var hasUsableRouteProgress: Boolean = false

    @Volatile
    var lastUsableRouteProgressElapsedMs: Long = 0L
}

internal fun resetRouteProgressRemainingInfoState() {
    RouteProgressRemainingInfoState.hasUsableRouteProgress = false
    RouteProgressRemainingInfoState.lastUsableRouteProgressElapsedMs = 0L
}

internal fun resolveRemainingRouteInfo(
    bundle: YolbilNavigationBundle?,
    command: NavigationCommand,
    preferRouteProgress: Boolean
): RemainingRouteInfo? {
    val localValues = RemainingRouteInfo(
        distanceMeters = command.totalDistanceToCommand,
        durationSeconds = command.remainingTimeInSec,
        source = RemainingInfoSource.NAVIGATION_COMMAND
    )

    if (!preferRouteProgress) return localValues
    fun sdkFallbackOrNull(reason: String, httpStatusCode: Int? = null): RemainingRouteInfo? {
        val elapsedSinceProgressMs =
            android.os.SystemClock.elapsedRealtime() -
                RouteProgressRemainingInfoState.lastUsableRouteProgressElapsedMs
        val canFallback =
            RouteProgressRemainingInfoState.hasUsableRouteProgress &&
                elapsedSinceProgressMs >= SDK_FALLBACK_AFTER_PROGRESS_TIMEOUT_MS

        return if (canFallback) {
            Log.d(TAG, "source=SDK_FALLBACK reason=$reason elapsedSinceProgressMs=$elapsedSinceProgressMs http=$httpStatusCode distance=${localValues.distanceMeters} duration=${localValues.durationSeconds}")
            localValues
        } else {
            Log.d(TAG, "source=SDK_FALLBACK reason=$reason elapsedSinceProgressMs=$elapsedSinceProgressMs http=$httpStatusCode distance=${localValues.distanceMeters} duration=${localValues.durationSeconds}")
            localValues
        }
    }

    return try {
        val progress = bundle?.latestRouteProgressResult
            ?: return sdkFallbackOrNull("no_progress")
        val distanceMeters = progress.routeProgressRemainingDistanceMeters
        val durationSeconds = progress.routeProgressRemainingDurationSeconds
        val isUsable =
            progress.httpStatusCode == 200 &&
                progress.isRouteProgressResponse &&
                distanceMeters.isFinite() &&
                distanceMeters >= 0.0 &&
                durationSeconds.isFinite() &&
                durationSeconds >= 0.0

        if (isUsable) {
            RouteProgressRemainingInfoState.hasUsableRouteProgress = true
            RouteProgressRemainingInfoState.lastUsableRouteProgressElapsedMs =
                android.os.SystemClock.elapsedRealtime()
            Log.d(TAG, "source=ROUTE_PROGRESS latest distance=$distanceMeters duration=$durationSeconds http=${progress.httpStatusCode}")
            RemainingRouteInfo(
                distanceMeters = distanceMeters,
                durationSeconds = durationSeconds,
                source = RemainingInfoSource.ROUTE_PROGRESS
            )
        } else if (RouteProgressRemainingInfoState.hasUsableRouteProgress) {
            sdkFallbackOrNull("invalid_progress", progress.httpStatusCode)
        } else {
            Log.d(TAG, "source=SDK_FALLBACK reason=invalid_progress_before_success http=${progress.httpStatusCode} distance=${localValues.distanceMeters} duration=${localValues.durationSeconds}")
            localValues
        }
    } catch (throwable: Throwable) {
        Log.d(TAG, "source=WAIT_PROGRESS reason=exception message=${throwable.message}")
        sdkFallbackOrNull("exception")
    }
}
