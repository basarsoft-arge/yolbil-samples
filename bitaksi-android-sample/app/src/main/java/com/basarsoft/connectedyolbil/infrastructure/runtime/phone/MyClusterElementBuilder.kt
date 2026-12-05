package com.basarsoft.connectedyolbil.infrastructure.runtime.phone

// Telefon tarafindaki harita runtime bilesenlerini ve event listenerlarini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.core.Variant
import com.basarsoft.yolbil.layers.ClusterElementBuilder
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.Marker
import com.basarsoft.yolbil.vectorelements.VectorElement
import com.basarsoft.yolbil.vectorelements.VectorElementVector

class MyClusterElementBuilder(
    private val context: Context,
    private val mapViewModel: MapViewModel
) : ClusterElementBuilder() {

    override fun buildClusterElement(pos: MapPos, elements: VectorElementVector): VectorElement {
        val clusterSize = elements.size() / 2
        val displayedSize = (clusterSize / 4).coerceAtLeast(2)
        val resId = mapViewModel.clusterIconResId.value
        val iconColor = mapViewModel.selectedCategoryColor.value.toArgb()

        val originalBitmap = BitmapFactory.decodeResource(context.resources, resId)
        val coloredBitmap = Bitmap.createBitmap(
            originalBitmap.width,
            originalBitmap.height,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(coloredBitmap)

        val paint = Paint().apply {
            isAntiAlias = true
            colorFilter = PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(originalBitmap, 0f, 0f, paint)

        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = 30f
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT
        }

        val centerX = canvas.width / 2f
        val bottomY = canvas.height - 8f

        if(clusterSize.toInt() != 0) {
            canvas.drawText(clusterSize.toString(), centerX, bottomY, textPaint)
        }

        val style = MarkerStyleBuilder().apply {
            bitmap = BitmapUtils.createBitmapFromAndroidBitmap(coloredBitmap)
            size = 22f
            placementPriority = -displayedSize.toInt()
        }.buildStyle()

        val clusterMarker = Marker(pos, style)

        // Metadata ekle
        clusterMarker.setMetaDataElement("type", Variant("cluster"))
        clusterMarker.setMetaDataElement("lon", Variant(pos.x.toString()))
        clusterMarker.setMetaDataElement("lat", Variant(pos.y.toString()))
        clusterMarker.setMetaDataElement("count", Variant(clusterSize.toString()))

        return clusterMarker
    }

}
