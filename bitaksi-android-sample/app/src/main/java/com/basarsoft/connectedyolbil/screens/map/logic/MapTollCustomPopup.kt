package com.basarsoft.connectedyolbil.screens.map.logic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.model.TollRoadPopupInfo
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.styles.PopupStyleBuilder
import com.basarsoft.yolbil.ui.PopupClickInfo
import com.basarsoft.yolbil.ui.PopupDrawInfo
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.CustomPopup
import com.basarsoft.yolbil.vectorelements.CustomPopupHandler
import java.util.Locale
import kotlin.math.roundToInt

private const val TOLL_CARD_COLOR = "#0D6B6B"
private const val TOLL_TEXT_SOFT = "#D7F4EE"
private const val TOLL_TEXT_STRONG = "#FFFFFF"

fun clearTollCustomPopups(dataSource: com.basarsoft.yolbil.datasources.LocalVectorDataSource?) {
    dataSource?.clear()
}

fun addTollCustomPopups(
    context: Context,
    dataSource: com.basarsoft.yolbil.datasources.LocalVectorDataSource?,
    items: List<TollRoadPopupInfo>,
    zoom: Float
) {
    dataSource?.clear()
    if (dataSource == null || items.isEmpty()) return

    items.forEach { item ->
        val lon = item.popupLongitude()
        val lat = item.popupLatitude()
        dataSource.add(
            CustomPopup(
                MapPos(lon, lat),
                buildTollPopupStyle(),
                TollRoadCustomPopupHandler(context, item, zoom)
            )
        )
    }
}

private fun buildTollPopupStyle() = PopupStyleBuilder().apply {
    setVerticalOffset(8f)
    setPlacementPriority(100)
    setHideIfOverlapped(false)
    setCausesOverlap(true)
}.buildStyle()

private abstract class BasePopupHandler(
    private val context: Context
) : CustomPopupHandler() {

    protected val appContext: Context = context.applicationContext

    override fun onPopupClicked(popupClickInfo: PopupClickInfo?): Boolean = true

    protected fun px(dp: Float, popupDrawInfo: PopupDrawInfo): Float = dp * popupDrawInfo.dpToPX

    protected fun sdkBitmap(bitmap: Bitmap): com.basarsoft.yolbil.graphics.Bitmap {
        return BitmapUtils.createBitmapFromAndroidBitmap(bitmap)
    }
}

private class TollRoadCustomPopupHandler(
    context: Context,
    private val item: TollRoadPopupInfo,
    private val zoom: Float
) : BasePopupHandler(context) {

    override fun onDrawPopup(popupDrawInfo: PopupDrawInfo): com.basarsoft.yolbil.graphics.Bitmap {
        val scale = zoomScale()
        val width = px(112f * scale, popupDrawInfo).roundToInt()
        val height = px(62f * scale, popupDrawInfo).roundToInt()
        val tailHeight = px(7f * scale, popupDrawInfo)
        val radius = px(10f * scale, popupDrawInfo)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cardRect = RectF(0f, 0f, width.toFloat(), height - tailHeight)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(52, 4, 32, 30)
        }
        canvas.drawRoundRect(
            RectF(
                cardRect.left,
                cardRect.top + px(4f * scale, popupDrawInfo),
                cardRect.right,
                cardRect.bottom + px(4f * scale, popupDrawInfo)
            ),
            radius,
            radius,
            shadowPaint
        )

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor(TOLL_CARD_COLOR)
        }
        canvas.drawRoundRect(cardRect, radius, radius, cardPaint)

        val tailPath = Path().apply {
            moveTo(width * 0.46f, height - tailHeight)
            lineTo(width * 0.54f, height - tailHeight)
            lineTo(width * 0.50f, height.toFloat())
            close()
        }
        canvas.drawPath(tailPath, cardPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor(TOLL_TEXT_STRONG)
            textSize = px(12.5f * scale, popupDrawInfo)
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
        val titleY = px(15f * scale, popupDrawInfo)
        canvas.drawText(formatPrice(item.price), px(8f * scale, popupDrawInfo), titleY, titlePaint)

        val rowLabel: String
        val rowValue: String
        when (item.pointType) {
            TollRoadPopupInfo.PointType.ENTRY -> {
                rowLabel = "Giris"
                rowValue = item.entry.orEmpty().ifBlank { "-" }
            }

            TollRoadPopupInfo.PointType.EXIT -> {
                rowLabel = "Cikis"
                rowValue = item.exit.orEmpty().ifBlank { "-" }
            }
        }

        drawInfoRow(
            canvas = canvas,
            popupDrawInfo = popupDrawInfo,
            top = px(31f * scale, popupDrawInfo),
            iconRes = R.drawable.ic_toll,
            label = rowLabel,
            value = rowValue,
            scale = scale
        )

        return sdkBitmap(bitmap)
    }

    private fun drawInfoRow(
        canvas: Canvas,
        popupDrawInfo: PopupDrawInfo,
        top: Float,
        iconRes: Int,
        label: String,
        value: String,
        scale: Float
    ) {
        val badgeSize = px(9f * scale, popupDrawInfo)
        val badgeRect = RectF(
            px(8f * scale, popupDrawInfo),
            top - px(7f * scale, popupDrawInfo),
            px(8f * scale, popupDrawInfo) + badgeSize,
            top - px(7f * scale, popupDrawInfo) + badgeSize
        )
        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(28, 255, 255, 255)
        }
        canvas.drawRoundRect(badgeRect, px(4f * scale, popupDrawInfo), px(4f * scale, popupDrawInfo), badgePaint)

        drawIcon(
            canvas = canvas,
            left = (badgeRect.left + px(0.25f * scale, popupDrawInfo)).roundToInt(),
            top = (badgeRect.top + px(0.25f * scale, popupDrawInfo)).roundToInt(),
            size = px(9.5f * scale, popupDrawInfo).roundToInt(),
            iconRes = iconRes
        )

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor(TOLL_TEXT_SOFT)
            textSize = px(7.2f * scale, popupDrawInfo)
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor(TOLL_TEXT_STRONG)
            textSize = px(7.2f * scale, popupDrawInfo)
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.NORMAL)
        }

        labelPaint.textAlign = Paint.Align.LEFT
        valuePaint.textAlign = Paint.Align.LEFT

        val baselineY = top - ((labelPaint.descent() + labelPaint.ascent()) / 2f)
        val textStart = px(22f * scale, popupDrawInfo)
        val labelWidth = labelPaint.measureText(label.uppercase(Locale.forLanguageTag("tr-TR")))
        val gap = px(6f * scale, popupDrawInfo)
        canvas.drawText(label.uppercase(Locale.forLanguageTag("tr-TR")), textStart, baselineY, labelPaint)
        canvas.drawText(
            ellipsize(value, maxCharsForScale(scale)),
            textStart + labelWidth + gap,
            baselineY,
            valuePaint
        )
    }

    private fun zoomScale(): Float = when {
        zoom <= 13f -> 0.9f
        zoom <= 15f -> 1.0f
        zoom <= 17f -> 1.12f
        zoom <= 18.5f -> 1.22f
        else -> 1.35f
    }

    private fun maxCharsForScale(scale: Float): Int = when {
        scale >= 1.3f -> 14
        scale >= 1.1f -> 12
        else -> 10
    }

    private fun drawIcon(canvas: Canvas, left: Int, top: Int, size: Int, iconRes: Int) {
        val drawable = ContextCompat.getDrawable(appContext, iconRes)?.mutate() ?: return
        DrawableCompat.setTint(drawable, android.graphics.Color.WHITE)
        drawable.setBounds(left, top, left + size, top + size)
        drawable.draw(canvas)
    }

    private fun ellipsize(value: String, maxChars: Int): String {
        if (value.length <= maxChars) return value
        return value.take(maxChars - 1).trimEnd() + "…"
    }

    private fun formatPrice(price: Double): String {
        return if (price % 1.0 == 0.0) {
            "${price.toInt()} TL"
        } else {
            "${String.format(Locale.US, "%.2f", price).trimEnd('0').trimEnd('.')} TL"
        }
    }
}
