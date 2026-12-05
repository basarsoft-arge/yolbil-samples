package com.basarsoft.connectedyolbil.screens.map.navigation

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.basarsoft.yolbil.navigation.NavigationAlertStyle
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DriverAlertAppearanceTest {
    @Before fun loadSdk() { com.basarsoft.yolbil.utils.NativeLibrary.load() }

    @Test fun appearanceReachesRealNativeStyleAndInherits() {
        val base = DriverAlertAppearance(
            pinColor = Color.RED, pinBorderColor = Color.BLUE,
            pinWidth = 9, pinHeight = 21, cornerRadius = 4,
            iconMargins = DriverAlertAppearance.Margins(2, 1, 4, 3),
            textMargins = DriverAlertAppearance.Margins(6, 5, 8, 7),
            textFontName = "sans-serif-medium",
            badgeAnchor = DriverAlertAppearance.Anchor(0.25f, 0.75f)
        ).toStyle()
        val merged = DriverAlertAppearance(cornerRadius = 0).toStyle().mergedOver(base)
        assertEquals(0, merged.cornerRadius)
        assertEquals(9, merged.pinWidth)
        assertEquals(21, merged.pinHeight)
        assertEquals(255, merged.pinColor.r.toInt())
        assertEquals(255, merged.pinBorderColor.b.toInt())
        assertEquals(2, merged.iconMarginLeft)
        assertEquals(1, merged.iconMarginTop)
        assertEquals(4, merged.iconMarginRight)
        assertEquals(3, merged.iconMarginBottom)
        assertEquals(6, merged.textMarginLeft)
        assertEquals(5, merged.textMarginTop)
        assertEquals(8, merged.textMarginRight)
        assertEquals(7, merged.textMarginBottom)
        assertEquals("sans-serif-medium", merged.textFontName)
        assertEquals(0.25f, merged.badgeAnchorX, 0f)
        assertEquals(0.75f, merged.badgeAnchorY, 0f)
        merged.clear()
        assertFalse(merged.hasCornerRadius())
        assertFalse(merged.hasBadgeAnchorX())
    }

    @Test fun explicitNullArtworkDisablesAndClearRestoresInheritance() {
        val image = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.GREEN)
        val base = DriverAlertAppearance(
            badgeImage = DriverAlertAppearance.Artwork.Image(image),
            pinImage = DriverAlertAppearance.Artwork.Image(image)
        ).toStyle()
        assertNotNull(base.badgeImage)
        assertNotNull(base.pinImage)
        val override = DriverAlertAppearance(
            badgeImage = DriverAlertAppearance.Artwork.None,
            pinImage = DriverAlertAppearance.Artwork.None
        ).toStyle()
        assertNull(override.mergedOver(base).badgeImage)
        assertNull(override.mergedOver(base).pinImage)
        override.clearBadgeImage()
        override.clearPinImage()
        assertNotNull(override.mergedOver(base).badgeImage)
        assertNotNull(override.mergedOver(base).pinImage)
        image.recycle()
    }
    @Test fun artworkOwnsItsPixelsAcrossRefreshes() {
        val original = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        original.eraseColor(Color.GREEN)
        val appearance = DriverAlertAppearance(
            badgeImage = DriverAlertAppearance.Artwork.Image(original)
        )
        original.eraseColor(Color.BLUE)
        val first = com.basarsoft.yolbil.utils.BitmapUtils.createAndroidBitmapFromBitmap(appearance.toStyle().badgeImage)
        assertEquals(Color.GREEN, first.getPixel(10, 5))
        first.recycle()
        original.recycle()
        val refreshed = com.basarsoft.yolbil.utils.BitmapUtils.createAndroidBitmapFromBitmap(appearance.toStyle().badgeImage)
        assertEquals(Color.GREEN, refreshed.getPixel(10, 5))
        refreshed.recycle()
    }

}
