package com.basarsoft.connectedyolbil.screens.map.support

// Harita stil ayarları, ikon üretimi ve rota görselleştirme yardımcılarını içerir.

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.BitmapFactory
import com.basarsoft.yolbil.routing.NavigationResult
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.NavigationInfo
import com.basarsoft.yolbil.graphics.Bitmap
import com.basarsoft.yolbil.graphics.Color
import com.basarsoft.yolbil.styles.BalloonPopupMargins
import com.basarsoft.yolbil.styles.BalloonPopupStyleBuilder
import com.basarsoft.yolbil.styles.LineEndType
import com.basarsoft.yolbil.styles.LineJoinType
import com.basarsoft.yolbil.styles.LineStyleBuilder
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.styles.MarkerStyleBuilder
import com.basarsoft.yolbil.styles.MarkerStyle
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class MapStylesUtils {

    object NavigationIcons {
        val incompleteIcon: android.graphics.Bitmap? = BitmapFactory.decodeResource(MyApplication.instance.resources, R.drawable.blue_dot)
        val completeIcon: android.graphics.Bitmap? = BitmapFactory.decodeResource(MyApplication.instance.resources, R.drawable.ic_gray_dot)
        val incompleteBitmap = BitmapUtils.createBitmapFromAndroidBitmap(incompleteIcon)
        val completeBitmap = BitmapUtils.createBitmapFromAndroidBitmap(completeIcon)
    }



    object NavigationStyles {
        private fun isDarkMode(): Boolean {
            val themeMode = runCatching { AppSession.getSharedPreferencesManager()?.getThemeMode() }.getOrNull()
            return when (themeMode) {
                Enums.ThemeMode.DARK -> true
                Enums.ThemeMode.LIGHT -> false
                Enums.ThemeMode.SYSTEM, null -> runCatching {
                    val uiMode = MyApplication.instance.resources.configuration.uiMode
                    (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                }.getOrDefault(false)
            }
        }

        private fun BalloonPopupStyleBuilder.trySetByReflection(possibleNames: List<String>, value: Any) {
            val cls = this.javaClass

            fun coerceValueFor(paramType: Class<*>, v: Any): Any? = when (v) {
                is Int -> when (paramType) {
                    Int::class.javaPrimitiveType, Int::class.javaObjectType -> v
                    Float::class.javaPrimitiveType, Float::class.javaObjectType -> v.toFloat()
                    Double::class.javaPrimitiveType, Double::class.javaObjectType -> v.toDouble()
                    Long::class.javaPrimitiveType, Long::class.javaObjectType -> v.toLong()
                    else -> null
                }
                is Float -> when (paramType) {
                    Float::class.javaPrimitiveType, Float::class.javaObjectType -> v
                    Double::class.javaPrimitiveType, Double::class.javaObjectType -> v.toDouble()
                    else -> null
                }
                is Double -> when (paramType) {
                    Double::class.javaPrimitiveType, Double::class.javaObjectType -> v
                    Float::class.javaPrimitiveType, Float::class.javaObjectType -> v.toFloat()
                    else -> null
                }
                else -> if (paramType.isAssignableFrom(v.javaClass)) v else null
            }


            for (name in possibleNames) {
                val m = cls.methods.firstOrNull { it.name.equals(name, ignoreCase = true) && it.parameterTypes.size == 1 } ?: continue
                val coerced = coerceValueFor(m.parameterTypes[0], value) ?: continue
                if (runCatching { m.invoke(this, coerced); true }.getOrDefault(false)) return
            }


            for (name in possibleNames) {
                runCatching {
                    val f = cls.getField(name)
                    val coerced = coerceValueFor(f.type, value) ?: return@runCatching
                    f.isAccessible = true
                    f.set(this, coerced)
                    return
                }
            }

            for (name in possibleNames) {
                runCatching {
                    val f = cls.getDeclaredField(name)
                    val coerced = coerceValueFor(f.type, value) ?: return@runCatching
                    f.isAccessible = true
                    f.set(this, coerced)
                    return
                }
            }
        }

        fun getPedestrianIncompleteStyle() = LineStyleBuilder().apply {
            bitmap = NavigationIcons.incompleteBitmap
            stretchFactor = 1.0f
            color = Color(64, 224, 208, 255)
            width = 15f
            lineJoinType = LineJoinType.LINE_JOIN_TYPE_ROUND
            lineEndType = LineEndType.LINE_END_TYPE_ROUND
        }.buildStyle()

        fun getPedestrianCompleteStyle() = LineStyleBuilder().apply {
            bitmap = NavigationIcons.completeBitmap
            stretchFactor = 1.0f
            color = Color(100, 140, 180, 128)
            width = 15f
            lineJoinType = LineJoinType.LINE_JOIN_TYPE_ROUND
            lineEndType = LineEndType.LINE_END_TYPE_ROUND
        }.buildStyle()

        fun getCarIncompleteStyle(widthValue: Float = 16f) = LineStyleBuilder().apply {
            color = Color(0, 120, 255, 220)
            width = widthValue
            lineJoinType = LineJoinType.LINE_JOIN_TYPE_ROUND
            lineEndType = LineEndType.LINE_END_TYPE_ROUND
        }.buildStyle()

        fun getCarCompleteStyle(widthValue: Float = 16f) = LineStyleBuilder().apply {
            color = Color(145, 150, 156, 230)
            lineJoinType = LineJoinType.LINE_JOIN_TYPE_ROUND
            lineEndType = LineEndType.LINE_END_TYPE_ROUND
            width = widthValue
        }.buildStyle()

        fun getAlternativeRouteStyle(widthValue: Float = 10f) = LineStyleBuilder().apply {
            color = Color(165, 180, 252, 255) // R,G,B,A
            lineJoinType = LineJoinType.LINE_JOIN_TYPE_ROUND
            lineEndType = LineEndType.LINE_END_TYPE_ROUND
            width = widthValue
        }.buildStyle()

        fun getHiddenAlternativeRouteStyle(widthValue: Float = 10f) = LineStyleBuilder().apply {
            color = Color(0, 0, 0, 0)
            width = widthValue
        }.buildStyle()

        fun getAndroidAutoSelectedRouteStyle() = LineStyleBuilder().apply {
            color = Color(93, 255, 36, 255)
            lineJoinType = LineJoinType.LINE_JOIN_TYPE_ROUND
            lineEndType = LineEndType.LINE_END_TYPE_ROUND
            width = 16f
        }.buildStyle()

        fun getAndroidAutoAlternativeRouteStyle() = LineStyleBuilder().apply {
            color = Color(70, 125, 255, 145)
            lineJoinType = LineJoinType.LINE_JOIN_TYPE_ROUND
            lineEndType = LineEndType.LINE_END_TYPE_ROUND
            width = 10f
        }.buildStyle()

        val pedestrianIncomplete = getPedestrianIncompleteStyle()
        val pedestrianComplete = getPedestrianCompleteStyle()
        val carIncomplete = getCarIncompleteStyle()
        val carComplete = getCarCompleteStyle()
        val alternativeRoute = getAlternativeRouteStyle()

        fun getBalloonPopupStyle(zoom: Float = 18f) = BalloonPopupStyleBuilder().apply {
            cornerRadius = when {
                zoom <= 12f -> 11
                zoom <= 14f -> 12
                zoom <= 16f -> 14
                else -> 16
            }
            titleFontSize = when {
                zoom <= 12f -> 11
                zoom <= 14f -> 11
                zoom <= 16f -> 12
                else -> 12
            }
            descriptionFontSize = when {
                zoom <= 12f -> 9
                zoom <= 14f -> 10
                zoom <= 16f -> 10
                else -> 11
            }
            titleMargins = when {
                zoom <= 12f -> BalloonPopupMargins(7, 5, 7, 5)
                zoom <= 14f -> BalloonPopupMargins(8, 6, 8, 6)
                zoom <= 16f -> BalloonPopupMargins(9, 7, 9, 7)
                else -> BalloonPopupMargins(10, 8, 10, 8)
            }
            placementPriority = 20
            verticalOffset = when {
                zoom <= 12f -> 17f
                zoom <= 14f -> 18f
                zoom <= 16f -> 21f
                else -> 24f
            }
            strokeWidth = 2
            strokeColor = Color(0xFF60A5FA.toInt())
            leftColor = Color(0xFFEFF6FF.toInt())
            rightColor = Color(0xFFDBEAFE.toInt())
        }.buildStyle()

        fun getRouteAlternativePopupStyle(zoom: Float = 18f, isSelected: Boolean) = BalloonPopupStyleBuilder().apply {
            val darkMode = isDarkMode()
            val selectedRouteColor = Color(0, 120, 255, 255)
            val unselectedPopupColor = Color(0xFFFFFFFF.toInt())
            val popupTextColor = if (isSelected) {
                Color(0xFFFFFFFF.toInt())
            } else {
                Color(0xFF111827.toInt())
            }
            cornerRadius = 16
            titleFontSize = when {
                zoom <= 12f -> if (isSelected) 13 else 11
                zoom <= 14f -> if (isSelected) 13 else 11
                zoom <= 16f -> if (isSelected) 14 else 12
                else -> if (isSelected) 14 else 12
            }
            descriptionFontSize = when {
                zoom <= 12f -> if (isSelected) 10 else 9
                zoom <= 14f -> if (isSelected) 11 else 10
                zoom <= 16f -> if (isSelected) 11 else 10
                else -> if (isSelected) 12 else 11
            }
            titleMargins = when {
                zoom <= 12f -> if (isSelected) BalloonPopupMargins(10, 7, 10, 7) else BalloonPopupMargins(7, 5, 7, 5)
                zoom <= 14f -> if (isSelected) BalloonPopupMargins(11, 8, 11, 8) else BalloonPopupMargins(8, 6, 8, 6)
                zoom <= 16f -> if (isSelected) BalloonPopupMargins(12, 9, 12, 9) else BalloonPopupMargins(9, 7, 9, 7)
                else -> if (isSelected) BalloonPopupMargins(13, 10, 13, 10) else BalloonPopupMargins(10, 8, 10, 8)
            }
            // Seçili popup'ı öne çıkar, diğerlerini geri planda tut.
            placementPriority = if (isSelected) 24 else 16
            verticalOffset = when {
                zoom <= 12f -> 17f
                zoom <= 14f -> 18f
                zoom <= 16f -> 21f
                else -> 24f
            }
            strokeWidth = if (isSelected) {
                if (darkMode) 5 else 4
            } else 1
            strokeColor = if (isSelected) selectedRouteColor else Color(0xFFCBD5E1.toInt())
            leftColor = if (isSelected) selectedRouteColor else unselectedPopupColor
            rightColor = if (isSelected) selectedRouteColor else unselectedPopupColor
            titleColor = popupTextColor
            descriptionColor = popupTextColor

            if (isSelected) {
                trySetByReflection(
                    listOf("elevation", "shadowElevation", "shadowSize", "shadowRadius", "shadowBlur", "shadowBlurRadius"),
                    if (darkMode) 18f else 14f
                )
                trySetByReflection(
                    listOf("shadowColor", "dropShadowColor"),
                    if (darkMode) Color(0xE6000000.toInt()) else Color(0xCC000000.toInt())
                )

                trySetByReflection(listOf("scale", "scaleFactor", "popupScale", "balloonScale"), 1.05f)
            }
        }.buildStyle()

        val balloonPopupStyle = getBalloonPopupStyle()

        fun getBalloonPopupLocationEndStyle(zoom: Float = 18f) = BalloonPopupStyleBuilder().apply {
            cornerRadius = when {
                zoom <= 12f -> 11
                zoom <= 14f -> 12
                zoom <= 16f -> 14
                else -> 16
            }
            titleFontSize = when {
                zoom <= 12f -> 11
                zoom <= 14f -> 11
                zoom <= 16f -> 12
                else -> 12
            }
            descriptionFontSize = when {
                zoom <= 12f -> 9
                zoom <= 14f -> 10
                zoom <= 16f -> 10
                else -> 11
            }
            titleMargins = when {
                zoom <= 12f -> BalloonPopupMargins(7, 5, 7, 5)
                zoom <= 14f -> BalloonPopupMargins(8, 6, 8, 6)
                zoom <= 16f -> BalloonPopupMargins(9, 7, 9, 7)
                else -> BalloonPopupMargins(10, 8, 10, 8)
            }
            placementPriority = 20
            verticalOffset = when {
                zoom <= 12f -> 17f
                zoom <= 14f -> 18f
                zoom <= 16f -> 21f
                else -> 24f
            }

            strokeWidth = 2
            strokeColor = Color(0xFF60A5FA.toInt())

            leftColor = Color(0xFFEFF6FF.toInt())
            rightColor = Color(0xFFDBEAFE.toInt())
        }.buildStyle()

        val balloonPopupLocationEnd = getBalloonPopupLocationEndStyle()
    }

}
