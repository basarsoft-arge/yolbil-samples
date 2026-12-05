package com.basarsoft.connectedyolbil.screens.map.navigation

import android.graphics.Bitmap
import com.basarsoft.yolbil.graphics.Color
import com.basarsoft.yolbil.navigation.NavigationAlertStyle
import com.basarsoft.yolbil.styles.BillboardOrientation
import com.basarsoft.yolbil.styles.BillboardScaling
import com.basarsoft.yolbil.utils.BitmapUtils

/** Değişmez stil ayarları; null alanlar üst stilden devralınır. */
data class DriverAlertAppearance(
    val icon: Artwork = Artwork.Inherit,
    val iconSize: Int? = null,
    val backgroundColor: Int? = null,
    val borderColor: Int? = null,
    val borderWidth: Int? = null,
    val textVisible: Boolean? = null,
    val textColor: Int? = null,
    val textSize: Int? = null,
    val textFontName: String? = null,
    val textMargins: Margins? = null,
    val orientationMode: BillboardOrientation? = null,
    val scalingMode: BillboardScaling? = null,
    val pinVisible: Boolean? = null,
    val pinWidth: Int? = null,
    val pinHeight: Int? = null,
    val pinColor: Int? = null,
    val pinBorderColor: Int? = null,
    val pinImage: Artwork = Artwork.Inherit,
    val badgeImage: Artwork = Artwork.Inherit,
    val badgeAnchor: Anchor? = null,
    val iconOutlineVisible: Boolean? = null,
    val cornerRadius: Int? = null,
    val iconMargins: Margins? = null
) {
    /** Inherit üst stili korur; None görseli kaldırır. Görselsiz uyarı çizilmez. */
    sealed interface Artwork {
        data object Inherit : Artwork
        data object None : Artwork
        /** Görsel kopyalanır; çağıran kaynak bitmap'i değiştirebilir veya bırakabilir. */
        class Image(bitmap: Bitmap) : Artwork {
            private val snapshot = requireNotNull(bitmap.copy(Bitmap.Config.ARGB_8888, false)) {
                "Artwork bitmap could not be copied"
            }
            internal val sdkBitmap: com.basarsoft.yolbil.graphics.Bitmap? by lazy {
                // SDK piksel verisini kopyalar; dönüşümden sonra ara bitmap bırakılır.
                try {
                    BitmapUtils.createBitmapFromAndroidBitmap(snapshot)
                } finally {
                    snapshot.recycle()
                }
            }
        }
    }

    data class Margins(val left: Int, val top: Int, val right: Int, val bottom: Int)
    /** Tam rozetin bağlantı noktası: sol üst (0,0), sağ alt (1,1). */
    data class Anchor(val x: Float = 0.5f, val y: Float = 1f)

    fun toStyle(): NavigationAlertStyle = NavigationAlertStyle().also(::applyTo)

    fun applyTo(style: NavigationAlertStyle) {
        applyArtwork(icon, style::setIcon)
        applyArtwork(pinImage, style::setPinImage)
        applyArtwork(badgeImage, style::setBadgeImage)
        iconSize?.let(style::setIconSize)
        backgroundColor?.let { style.setBackgroundColor(Color(it)) }
        borderColor?.let { style.setBorderColor(Color(it)) }
        borderWidth?.let(style::setBorderWidth)
        textVisible?.let(style::setTextVisible)
        textColor?.let { style.setTextColor(Color(it)) }
        textSize?.let(style::setTextSize)
        textFontName?.let(style::setTextFontName)
        orientationMode?.let(style::setOrientationMode)
        scalingMode?.let(style::setScalingMode)
        pinVisible?.let(style::setPinVisible)
        pinWidth?.let(style::setPinWidth)
        pinHeight?.let(style::setPinHeight)
        pinColor?.let { style.setPinColor(Color(it)) }
        pinBorderColor?.let { style.setPinBorderColor(Color(it)) }
        badgeAnchor?.let { style.setBadgeAnchorX(it.x); style.setBadgeAnchorY(it.y) }
        iconOutlineVisible?.let(style::setIconOutlineVisible)
        cornerRadius?.let(style::setCornerRadius)
        iconMargins?.let {
            style.setIconMarginLeft(it.left)
            style.setIconMarginTop(it.top)
            style.setIconMarginRight(it.right)
            style.setIconMarginBottom(it.bottom)
        }
        textMargins?.let {
            style.setTextMarginLeft(it.left)
            style.setTextMarginTop(it.top)
            style.setTextMarginRight(it.right)
            style.setTextMarginBottom(it.bottom)
        }
    }

    private fun applyArtwork(artwork: Artwork, setter: (com.basarsoft.yolbil.graphics.Bitmap?) -> Unit) {
        when (artwork) {
            Artwork.Inherit -> Unit
            Artwork.None -> setter(null)
            is Artwork.Image -> artwork.sdkBitmap?.let(setter)
        }
    }
}
