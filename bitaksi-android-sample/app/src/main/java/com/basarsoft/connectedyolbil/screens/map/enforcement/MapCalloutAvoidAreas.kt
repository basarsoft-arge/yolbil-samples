package com.basarsoft.connectedyolbil.screens.map.enforcement

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import com.basarsoft.yolbil.core.ScreenBounds
import com.basarsoft.yolbil.core.ScreenPos
import com.basarsoft.yolbil.navigation.YolbilNavigationBundle

/**
 * UI drawn over the map that the SDK's radar/corridor callout must never cover. Each element reports
 * its window bounds; they are sent to the bundle in dp relative to the map view.
 */
object MapCalloutAvoidAreas {
    private val areas = HashMap<String, Rect>() // Window px.
    private var map = Rect.Zero
    private var density = 1f
    private var bundle: YolbilNavigationBundle? = null

    @Synchronized
    fun attach(target: YolbilNavigationBundle?) {
        bundle = target
        areas.keys.forEach(::push)
    }

    @Synchronized
    fun setMapBounds(boundsInWindow: Rect, densityValue: Float) {
        if (boundsInWindow == map && densityValue == density) return
        map = boundsInWindow
        density = densityValue
        areas.keys.forEach(::push)
    }

    @Synchronized
    fun update(key: String, boundsInWindow: Rect) {
        if (areas[key] == boundsInWindow) return
        areas[key] = boundsInWindow
        push(key)
    }

    @Synchronized
    fun remove(key: String) {
        if (areas.remove(key) == null) return
        runCatching { bundle?.removeSpeedEnforcementCalloutAvoidArea(key) }
    }

    /** Current areas in dp relative to the map view, for the app-drawn radar/corridor card. */
    @Synchronized
    fun areasDp(): List<android.graphics.RectF> {
        val d = density.coerceAtLeast(0.1f)
        return areas.values.map { rect ->
            android.graphics.RectF((rect.left - map.left) / d, (rect.top - map.top) / d, (rect.right - map.left) / d, (rect.bottom - map.top) / d)
        }
    }

    /** Map view size in dp; zero until the map reported its bounds. */
    @Synchronized
    fun mapSizeDp(): Pair<Float, Float> {
        val d = density.coerceAtLeast(0.1f)
        return Pair(map.width / d, map.height / d)
    }

    private fun push(key: String) {
        val target = bundle ?: return
        val rect = areas[key] ?: return
        val d = density.coerceAtLeast(0.1f)
        val bounds = ScreenBounds(
            ScreenPos((rect.left - map.left) / d, (rect.top - map.top) / d),
            ScreenPos((rect.right - map.left) / d, (rect.bottom - map.top) / d)
        )
        runCatching { target.setSpeedEnforcementCalloutAvoidArea(key, bounds) }
    }
}

/** Keeps the map callout off this element while it is on screen. Keys must be unique among visible elements. */
fun Modifier.mapCalloutAvoidArea(key: String): Modifier = composed {
    DisposableEffect(key) { onDispose { MapCalloutAvoidAreas.remove(key) } }
    onGloballyPositioned { MapCalloutAvoidAreas.update(key, it.boundsInWindow()) }
}

/** Reports the map view's own bounds so element bounds can be made relative to it. */
@Composable
fun Modifier.mapCalloutReference(): Modifier {
    val density = LocalDensity.current.density
    return onGloballyPositioned { MapCalloutAvoidAreas.setMapBounds(it.boundsInWindow(), density) }
}
