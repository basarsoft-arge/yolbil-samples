package com.basarsoft.connectedyolbil.screens.map.navigation

import kotlin.math.ceil
import com.basarsoft.connectedyolbil.screens.map.support.formatDurationMinutes

internal const val BETTER_ROUTE_OFFER_TIMEOUT_MILLIS = 15_000L

internal fun formatBetterRouteSavings(seconds: Double): String {
    val minutes = ceil(seconds / 60.0).toInt().coerceAtLeast(1)
    return formatDurationMinutes(minutes)
}
