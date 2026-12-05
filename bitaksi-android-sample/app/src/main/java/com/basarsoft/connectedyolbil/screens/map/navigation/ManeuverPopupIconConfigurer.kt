package com.basarsoft.connectedyolbil.screens.map.navigation

import android.content.Context
import android.graphics.Bitmap as AndroidBitmap
import android.graphics.Canvas
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.basarsoft.yolbil.navigation.TurnCommandEnum
import com.basarsoft.yolbil.navigation.YolbilNavigationBundleBuilder
import com.basarsoft.yolbil.utils.BitmapUtils
import kotlin.math.roundToInt

private fun createManeuverPopupIcon(
    context: Context,
    @DrawableRes drawableRes: Int,
    sizePx: Int
): com.basarsoft.yolbil.graphics.Bitmap? {
    val drawable = ContextCompat.getDrawable(context, drawableRes)?.mutate() ?: return null
    DrawableCompat.setTint(drawable, android.graphics.Color.WHITE)
    val safeSizePx = sizePx.coerceAtLeast(1)
    val androidBitmap = AndroidBitmap.createBitmap(
        safeSizePx,
        safeSizePx,
        AndroidBitmap.Config.ARGB_8888
    )
    drawable.setBounds(0, 0, safeSizePx, safeSizePx)
    drawable.draw(Canvas(androidBitmap))
    return BitmapUtils.createBitmapFromAndroidBitmap(androidBitmap)
}

internal fun configurePhoneManeuverPopupIcons(
    builder: YolbilNavigationBundleBuilder,
    context: Context
) {
    val sizePx = (PHONE_MANEUVER_ICON_SIZE_DP * context.resources.displayMetrics.density)
        .roundToInt()
    configureManeuverPopupIcons(builder, context, sizePx)
}

internal fun configureAndroidAutoManeuverPopupIcons(
    builder: YolbilNavigationBundleBuilder,
    context: Context
) {
    configureManeuverPopupIcons(builder, context, ANDROID_AUTO_MANEUVER_ICON_SIZE_PX)
}

private fun configureManeuverPopupIcons(
    builder: YolbilNavigationBundleBuilder,
    context: Context,
    sizePx: Int
) {
    val iconCache = mutableMapOf<Int, com.basarsoft.yolbil.graphics.Bitmap>()
    TurnCommandEnum.values().forEach { command ->
        val drawableRes = getIconForDirection(command.name)
        val icon = iconCache[drawableRes]
            ?: createManeuverPopupIcon(context, drawableRes, sizePx)?.also {
                iconCache[drawableRes] = it
            }
            ?: return@forEach
        builder.setManeuverPopupIcon(command, icon)
    }
}

private const val PHONE_MANEUVER_ICON_SIZE_DP = 14
private const val ANDROID_AUTO_MANEUVER_ICON_SIZE_PX = 12
