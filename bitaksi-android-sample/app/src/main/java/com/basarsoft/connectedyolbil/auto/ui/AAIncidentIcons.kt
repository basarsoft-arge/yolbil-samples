package com.basarsoft.connectedyolbil.auto.ui

// Telefonla aynı renkli vektör kaynaklarını Android Auto CarIcon için bitmap'e çizer.

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.car.app.CarContext
import androidx.car.app.model.CarIcon
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.screens.map.components.incidentIconFor
import kotlin.math.roundToInt

private const val BADGE_SIZE_DP = 48f

internal fun createIncidentCarIcon(carContext: CarContext, type: IncidentType): CarIcon? {
    val resource = incidentIconFor(type) ?: return null
    val drawable = ContextCompat.getDrawable(carContext, resource)?.mutate() ?: return null
    val density = carContext.resources.displayMetrics.density.coerceAtLeast(1f)
    val size = (BADGE_SIZE_DP * density).roundToInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    drawable.setBounds(0, 0, size, size)
    drawable.draw(Canvas(bitmap))
    return CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
}
