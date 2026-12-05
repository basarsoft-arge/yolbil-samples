package com.basarsoft.connectedyolbil.screens.map.logic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.styles.PopupStyleBuilder
import com.basarsoft.yolbil.ui.PopupClickInfo
import com.basarsoft.yolbil.ui.PopupDrawInfo
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.CustomPopup
import com.basarsoft.yolbil.vectorelements.CustomPopupHandler
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val SELECTED_ROUTE_POPUP_COLOR = 0xFF0078FF.toInt()
private const val SELECTED_ROUTE_POPUP_TEXT_COLOR = 0xFFFFFFFF.toInt()
private const val ALTERNATIVE_ROUTE_POPUP_COLOR = 0xFFFFFFFF.toInt()
private const val ALTERNATIVE_ROUTE_POPUP_TEXT_COLOR = 0xFF111827.toInt()
private const val ALTERNATIVE_ROUTE_POPUP_STROKE_COLOR = 0xFFD1D5DB.toInt()

fun createRouteTimePopup(
    position: MapPos,
    timeText: String,
    selected: Boolean,
    routeIndex: Int,
    onRouteSelected: (Int) -> Unit
): CustomPopup {
    val style = PopupStyleBuilder().apply {
        setVerticalOffset(0f)
        setHorizontalOffset(0f)
        setPlacementPriority(if (selected) 24 else 16)
        setHideIfOverlapped(false)
        setCausesOverlap(true)
    }.buildStyle()

    return CustomPopup(
        position,
        style,
        RouteTimePopupHandler(
            timeText = timeText,
            selected = selected,
            routeIndex = routeIndex,
            onRouteSelected = onRouteSelected
        )
    )
}

private class RouteTimePopupHandler(
    private val timeText: String,
    private val selected: Boolean,
    private val routeIndex: Int,
    private val onRouteSelected: (Int) -> Unit
) : CustomPopupHandler() {

    override fun onDrawPopup(popupDrawInfo: PopupDrawInfo): com.basarsoft.yolbil.graphics.Bitmap {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (selected) SELECTED_ROUTE_POPUP_TEXT_COLOR else ALTERNATIVE_ROUTE_POPUP_TEXT_COLOR
            textSize = dpToPx(14f, popupDrawInfo)
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT,
                android.graphics.Typeface.NORMAL
            )
        }
        val horizontalPadding = dpToPx(10f, popupDrawInfo)
        val bodyHeight = dpToPx(32f, popupDrawInfo)
        val tailHeight = dpToPx(7f, popupDrawInfo)
        val minWidth = dpToPx(58f, popupDrawInfo)
        val bodyWidth = maxOf(
            minWidth,
            textPaint.measureText(timeText) + horizontalPadding * 2f
        )
        val width = ceil(bodyWidth).toInt()
        val height = ceil(bodyHeight + tailHeight).toInt()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bodyRect = RectF(1f, 1f, width - 1f, bodyHeight)
        val radius = dpToPx(9f, popupDrawInfo)
        val fillColor = if (selected) SELECTED_ROUTE_POPUP_COLOR else ALTERNATIVE_ROUTE_POPUP_COLOR

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpToPx(if (selected) 1.5f else 1f, popupDrawInfo)
            color = if (selected) SELECTED_ROUTE_POPUP_COLOR else ALTERNATIVE_ROUTE_POPUP_STROKE_COLOR
        }
        canvas.drawRoundRect(bodyRect, radius, radius, fillPaint)
        canvas.drawRoundRect(bodyRect, radius, radius, strokePaint)

        val tailHalfWidth = dpToPx(6f, popupDrawInfo)
        val tailCenterX = width * 0.50f
        val tailPath = Path().apply {
            moveTo(tailCenterX - tailHalfWidth, bodyHeight - 1f)
            lineTo(tailCenterX + tailHalfWidth, bodyHeight - 1f)
            lineTo(tailCenterX, height.toFloat())
            close()
        }
        canvas.drawPath(tailPath, fillPaint)

        val textBaseline = bodyRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(timeText, bodyRect.centerX(), textBaseline, textPaint)
        return BitmapUtils.createBitmapFromAndroidBitmap(bitmap)
    }

    override fun onPopupClicked(popupClickInfo: PopupClickInfo?): Boolean {
        onRouteSelected(routeIndex)
        return true
    }

    private fun dpToPx(dp: Float, popupDrawInfo: PopupDrawInfo): Float = dp * popupDrawInfo.dpToPX

}
