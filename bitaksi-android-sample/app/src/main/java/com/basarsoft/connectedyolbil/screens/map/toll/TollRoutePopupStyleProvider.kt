package com.basarsoft.connectedyolbil.screens.map.toll

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.basarsoft.yolbil.navigation.RouteTimePopupStyleProvider
import com.basarsoft.yolbil.styles.MarkerStyle
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import com.basarsoft.yolbil.utils.BitmapUtils
import java.text.NumberFormat
import kotlin.math.ceil
import kotlin.math.roundToInt
import com.basarsoft.connectedyolbil.screens.map.support.formatDurationMinutes

/** Immutable UI data: SDK callbacks may render on a worker thread. */
internal class TollRoutePopupStyleProvider(
    private val alternatives: List<RouteTollAlternative>
) : RouteTimePopupStyleProvider() {
    override fun onCreateStyle(
        routeIndex: Int, durationSeconds: Double, distanceMeters: Double,
        selected: Boolean, recommended: Boolean, savingsSeconds: Double, dpToPX: Float
    ): MarkerStyle? {
        // Route popup visibility does not depend on toll data being available.
        val toll = alternatives.getOrNull(routeIndex)
        val format = NumberFormat.getNumberInstance().apply { maximumFractionDigits = 2 }
        val minutes = (durationSeconds / 60).roundToInt().coerceAtLeast(1)
        val time = formatDurationMinutes(minutes)
        val priceText = when {
            toll?.status == RouteTollStatus.PRICED && toll.totalPrice != null ->
                "${if (toll.estimated) "≈ " else ""}${format.format(toll.totalPrice)} TL"
            else -> null
        }
        val lines = listOfNotNull(time, priceText)
        val density = dpToPX.coerceAtLeast(0.1f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10f * density
            color = if (selected) Color.WHITE else Color.rgb(30, 40, 55)
            textAlign = Paint.Align.CENTER
        }
        val width = ceil(lines.maxOf { paint.measureText(it) } + 12f * density).toInt().coerceAtLeast(1)
        val bodyHeight = (if (lines.size > 1) 32f else 19f) * density
        val height = ceil(bodyHeight + 4f * density).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (selected) Color.rgb(7, 82, 217) else Color.WHITE
        }
        val body = RectF(0f, 0f, width.toFloat(), bodyHeight)
        canvas.drawRoundRect(body, 5f * density, 5f * density, fill)
        val center = width / 2f
        canvas.drawPath(Path().apply {
            moveTo(center - 3f * density, bodyHeight - density)
            lineTo(center + 3f * density, bodyHeight - density)
            lineTo(center, height.toFloat())
            close()
        }, fill)
        lines.forEachIndexed { index, text ->
            val y = (9.5f + index * 13f) * density - (paint.ascent() + paint.descent()) / 2f
            canvas.drawText(text, center, y, paint)
        }
        return MarkerStyleBuilder().apply {
            setBitmap(BitmapUtils.createBitmapFromAndroidBitmap(bitmap))
            setSize(width.toFloat())
            setScaleWithDPI(false)
            setAnchorPoint(0f, -1f)
        }.buildStyle()
    }
}
