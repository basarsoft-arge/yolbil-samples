package com.basarsoft.connectedyolbil.screens.map.toll

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.basarsoft.yolbil.components.Layers
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.MapRange
import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.Marker
import kotlin.math.cos
import kotlin.math.pow

internal data class TollMarkerPosition(val longitude: Double, val latitude: Double)

internal data class TollMarker(val position: TollMarkerPosition, val isExit: Boolean)

/** App-owned route gate markers. No popup, tile requests or route-line changes. */
internal class RouteTollMarkerOverlay(private val layers: Layers) {
    private val source = LocalVectorDataSource(EPSG4326())
    private val layer = VectorLayer(source).apply {
        setVisibleZoomRange(MapRange(8f, Float.POSITIVE_INFINITY))
    }
    private var attached = false
    private var current = emptyList<TollMarker>()
    private val entryStyle = createStyle(Color.rgb(213, 132, 14))
    private val exitStyle = createStyle(Color.rgb(128, 128, 128))

    private fun createStyle(fillColor: Int) = MarkerStyleBuilder().apply {
        val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.WHITE
        canvas.drawCircle(32f, 32f, 30f, paint)
        paint.color = fillColor
        canvas.drawCircle(32f, 32f, 26f, paint)
        paint.color = Color.WHITE
        paint.textSize = 39f
        paint.typeface = android.graphics.Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        canvas.drawText("₺", 32f, 32f - (paint.ascent() + paint.descent()) / 2f, paint)
        setBitmap(BitmapUtils.createBitmapFromAndroidBitmap(image))
        setSize(20f)
        setScaleWithDPI(true)
        setHideIfOverlapped(true)
        setCausesOverlap(false)
        setPlacementPriority(20)
    }.buildStyle()

    fun show(positions: List<TollMarker>) {
        if (positions == current) return
        current = positions
        source.clear()
        if (positions.isEmpty()) { detach(); return }
        positions.forEach {
            source.add(Marker(MapPos(it.position.longitude, it.position.latitude),
                if (it.isExit) exitStyle else entryStyle))
        }
        if (!attached) { layers.add(layer); attached = true }
    }

    private fun detach() { if (attached) { layers.remove(layer); attached = false } }
    fun close() { source.clear(); current = emptyList(); detach() }
}

/** Snap only to a nearby toll span; isolated fixed crossings retain service coordinates. */
internal fun snapTollMarker(point: TollMarkerPosition, spans: List<List<TollMarkerPosition>>): TollMarkerPosition {
    val lonScale = cos(Math.toRadians(point.latitude)).coerceAtLeast(0.01)
    var best = point
    var bestDistance = (100.0 / 111320.0).pow(2)
    spans.forEach { line ->
        line.zipWithNext().forEach { (a, b) ->
            val dx = (b.longitude - a.longitude) * lonScale
            val dy = b.latitude - a.latitude
            val length = dx * dx + dy * dy
            if (length > 0) {
                val t = (((point.longitude - a.longitude) * lonScale * dx +
                    (point.latitude - a.latitude) * dy) / length).coerceIn(0.0, 1.0)
                val projected = TollMarkerPosition(a.longitude + (b.longitude - a.longitude) * t,
                    a.latitude + dy * t)
                val distance = ((projected.longitude - point.longitude) * lonScale).pow(2) +
                    (projected.latitude - point.latitude).pow(2)
                if (distance < bestDistance) { bestDistance = distance; best = projected }
            }
        }
    }
    return best
}
