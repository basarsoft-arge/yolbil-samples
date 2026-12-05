package com.basarsoft.connectedyolbil.auto.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.car.app.CarContext
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.DrawableCompat
import androidx.core.graphics.drawable.IconCompat

internal fun createBadgeCarIcon(
    carContext: CarContext,
    @DrawableRes iconRes: Int,
    @ColorInt backgroundColor: Int
): CarIcon {
    val density = carContext.resources.displayMetrics.density.coerceAtLeast(1f)
    val size = (56f * density).toInt()
    val inset = (14f * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawCircle(
        size / 2f,
        size / 2f,
        size / 2f,
        Paint(Paint.ANTI_ALIAS_FLAG).apply { color = backgroundColor }
    )

    val drawable = requireNotNull(AppCompatResources.getDrawable(carContext, iconRes)).mutate()
    DrawableCompat.setTint(drawable, Color.WHITE)
    drawable.setBounds(inset, inset, size - inset, size - inset)
    drawable.draw(canvas)
    return CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
}

internal fun createActionCarIcon(carContext: CarContext, @DrawableRes iconRes: Int): CarIcon {
    return CarIcon.Builder(IconCompat.createWithResource(carContext, iconRes)).build()
}
