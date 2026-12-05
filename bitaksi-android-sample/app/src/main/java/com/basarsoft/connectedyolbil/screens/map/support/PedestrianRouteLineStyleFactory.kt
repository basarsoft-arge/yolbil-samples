package com.basarsoft.connectedyolbil.screens.map.support

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import com.basarsoft.yolbil.graphics.Color
import com.basarsoft.yolbil.navigation.RouteType
import com.basarsoft.yolbil.navigation.YolbilNavigationBundleBuilder
import com.basarsoft.yolbil.styles.LineEndType
import com.basarsoft.yolbil.styles.LineJoinType
import com.basarsoft.yolbil.styles.LineStyle
import com.basarsoft.yolbil.styles.LineStyleBuilder
import com.basarsoft.yolbil.utils.BitmapUtils

object PedestrianRouteLineStyleFactory {
    private const val LINE_WIDTH = 7.0f
    private const val CLICK_WIDTH = 14.0f
    private const val PATTERN_WIDTH = 12
    private const val PATTERN_HEIGHT = 28
    private const val DOT_DIAMETER = 9.0f
    private const val DOT_Y = 2.5f
    private val activeColor = Color(0, 122, 255, 255)
    private val completedColor = Color(91, 141, 196, 140)

    fun apply(builder: YolbilNavigationBundleBuilder?, routeType: RouteType) {
        if (routeType != RouteType.Pedestrian) return

        val activeStyle = makeStyle(activeColor)
        if (activeStyle != null) {
            callLineStyleSetter(builder, "setPedestrianRouteLineStyle", activeStyle)
        }

        val completedStyle = makeStyle(completedColor)
        if (completedStyle != null) {
            callLineStyleSetter(builder, "setCompletedPedestrianRouteLineStyle", completedStyle)
        }
    }

    fun previewStyle(): LineStyle? = makeStyle(activeColor)

    private fun makeStyle(color: Color?): LineStyle? {
        if (color == null) return null

        val builder = LineStyleBuilder()
        builder.width = LINE_WIDTH
        builder.color = color
        try {
            val method = builder.javaClass.getMethod("setClickWidth", Float::class.java)
            method.invoke(builder, CLICK_WIDTH)
        } catch (e: Exception) {}

        builder.lineJoinType = LineJoinType.LINE_JOIN_TYPE_ROUND
        builder.lineEndType = LineEndType.LINE_END_TYPE_ROUND

        val bitmap = Bitmap.createBitmap(PATTERN_WIDTH, PATTERN_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply {
            this.color = android.graphics.Color.WHITE
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        val dotX = (PATTERN_WIDTH - DOT_DIAMETER) / 2f
        canvas.drawOval(dotX, DOT_Y, dotX + DOT_DIAMETER, DOT_Y + DOT_DIAMETER, paint)

        val ybBitmap = BitmapUtils.createBitmapFromAndroidBitmap(bitmap)
        if (ybBitmap != null) {
            builder.bitmap = ybBitmap
            builder.stretchFactor = 1.0f
        }

        return builder.buildStyle()
    }

    private fun callLineStyleSetter(target: Any?, methodName: String, style: LineStyle) {
        if (target == null) return
        try {
            val method = target.javaClass.getMethod(methodName, LineStyle::class.java)
            method.invoke(target, style)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
