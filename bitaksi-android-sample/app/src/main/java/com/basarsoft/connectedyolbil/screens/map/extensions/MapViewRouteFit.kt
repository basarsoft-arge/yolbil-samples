package com.basarsoft.connectedyolbil.screens.map.extensions

// Rota geometrisini ekranda güvenli ve dengeli biçimde kadraja sığdıran yardımcıları içerir.

import com.basarsoft.yolbil.core.MapBounds
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.MapPosVector
import com.basarsoft.yolbil.core.ScreenBounds
import com.basarsoft.yolbil.core.ScreenPos
import com.basarsoft.yolbil.ui.MapView
import kotlin.math.roundToInt

fun MapView.fitRouteOnMapSafe(
    positions: MapPosVector,
    bottomViewportFraction: Float = 0.5f,
    horizontalPaddingPx: Int = 40,
    topPaddingPx: Int = 0,
    durationSeconds: Float = 0.3f,
    resetRotation: Boolean = false,
    resetTilt: Boolean = false,
    integerZoom: Boolean = false,
) {
    fitRouteOnMapSafeInternal(
        positions = positions,
        bottomViewportFraction = bottomViewportFraction,
        horizontalPaddingPx = horizontalPaddingPx,
        topPaddingPx = topPaddingPx,
        bottomPaddingPx = 0,
        bottomObstructionPx = 0,
        durationSeconds = durationSeconds,
        resetRotation = resetRotation,
        resetTilt = resetTilt,
        integerZoom = integerZoom,
        attempt = 0
    )
}

/**
 * Same as [fitRouteOnMapSafe] but chooses a reasonable viewport fraction based on route extent.
 *
 * Goal: long routes shouldn't look "too zoomed in", short routes shouldn't look "too zoomed out".
 */
fun MapView.fitRouteOnMapSafeAdaptive(
    positions: MapPosVector,
    edgePaddingPx: Int = 40,
    topPaddingPx: Int = 0,
    bottomPaddingPx: Int = 0,
    bottomObstructionPx: Int = 0,
    durationSeconds: Float = 0.3f,
    resetRotation: Boolean = false,
    resetTilt: Boolean = false,
    integerZoom: Boolean = false,
) {
    fitRouteOnMapSafeInternal(
        positions = positions,
        bottomViewportFraction = Float.NaN,
        horizontalPaddingPx = edgePaddingPx,
        topPaddingPx = topPaddingPx,
        bottomPaddingPx = bottomPaddingPx,
        bottomObstructionPx = bottomObstructionPx,
        durationSeconds = durationSeconds,
        resetRotation = resetRotation,
        resetTilt = resetTilt,
        integerZoom = integerZoom,
        attempt = 0
    )
}

private fun MapView.fitRouteOnMapSafeInternal(
    positions: MapPosVector,
    bottomViewportFraction: Float,
    horizontalPaddingPx: Int,
    topPaddingPx: Int,
    bottomPaddingPx: Int,
    bottomObstructionPx: Int,
    durationSeconds: Float,
    resetRotation: Boolean,
    resetTilt: Boolean,
    integerZoom: Boolean,
    attempt: Int,
) {
    if (positions.isEmpty) return

    val viewWidth = width
    val viewHeight = height

    if ((viewWidth <= 0 || viewHeight <= 0) && attempt < 1) {
        post {
            fitRouteOnMapSafeInternal(
                positions = positions,
                bottomViewportFraction = bottomViewportFraction,
                horizontalPaddingPx = horizontalPaddingPx,
                topPaddingPx = topPaddingPx,
                bottomPaddingPx = bottomPaddingPx,
                bottomObstructionPx = bottomObstructionPx,
                durationSeconds = durationSeconds,
                resetRotation = resetRotation,
                resetTilt = resetTilt,
                integerZoom = integerZoom,
                attempt = attempt + 1
            )
        }
        return
    }

    var minLat = Double.POSITIVE_INFINITY
    var maxLat = Double.NEGATIVE_INFINITY
    var minLon = Double.POSITIVE_INFINITY
    var maxLon = Double.NEGATIVE_INFINITY

    for (i in 0 until positions.size().toInt()) {
        val pos = positions.get(i)
        val lat = pos.y
        val lon = pos.x

        if (!lat.isFinite() || !lon.isFinite()) continue

        if (lat < minLat) minLat = lat
        if (lat > maxLat) maxLat = lat
        if (lon < minLon) minLon = lon
        if (lon > maxLon) maxLon = lon
    }

    if (!minLat.isFinite() || !maxLat.isFinite() || !minLon.isFinite() || !maxLon.isFinite()) return

    if (minLat == maxLat && minLon == maxLon) {
        setFocusPos(MapPos(minLon, minLat), durationSeconds)
        return
    }

    val adaptiveBottomViewportFraction = run {
        if (bottomViewportFraction.isFinite()) {
            bottomViewportFraction
        } else {
            val lonSpan = (maxLon - minLon).let { if (it.isFinite()) it else 0.0 }
            val latSpan = (maxLat - minLat).let { if (it.isFinite()) it else 0.0 }
            val span = maxOf(lonSpan, latSpan)

            // Heuristic thresholds in degrees (EPSG:4326-like). Works well for Turkey-scale routes.
            when {
                span >= 1.0 -> 0.45f   // very long: zoom out more
                span >= 0.25 -> 0.60f  // medium
                else -> 0.80f          // short: zoom in more
            }
        }
    }

    val topPx = (topPaddingPx + horizontalPaddingPx).coerceAtLeast(0)
    val bottomReservedPx = (bottomObstructionPx + bottomPaddingPx + horizontalPaddingPx).coerceAtLeast(0)

    val bottomPx = run {
        if (bottomReservedPx > 0 || topPx > 0) {
            (viewHeight - bottomReservedPx).coerceAtLeast(topPx + 1)
        } else {
            val clampedBottom = adaptiveBottomViewportFraction.coerceIn(0.1f, 1.0f)
            (viewHeight * clampedBottom).roundToInt().coerceAtLeast(1)
        }
    }

    val minScreen = ScreenPos(horizontalPaddingPx.toFloat(), topPx.toFloat())
    val maxScreen = ScreenPos((viewWidth - horizontalPaddingPx).toFloat(), bottomPx.toFloat())

    moveToFitBounds(
        MapBounds(MapPos(minLon, minLat), MapPos(maxLon, maxLat)),
        ScreenBounds(minScreen, maxScreen),
        integerZoom,
        resetRotation,
        resetTilt,
        durationSeconds
    )
}
