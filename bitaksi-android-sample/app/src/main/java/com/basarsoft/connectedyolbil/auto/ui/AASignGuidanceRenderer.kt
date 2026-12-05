package com.basarsoft.connectedyolbil.auto.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import androidx.car.app.model.CarIcon
import androidx.core.graphics.drawable.IconCompat
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayGuidance
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayPanel
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewaySign
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewaySignPart
import com.basarsoft.connectedyolbil.screens.map.navigation.selectPanel
import com.basarsoft.connectedyolbil.screens.map.navigation.visibleSignboards
import java.util.Locale
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication

private const val USE_AA_SIGNBOARD_TEST_DATA = false
private const val AA_SIGNBOARD_TEST_SCENARIO = 2

private val AA_SIGNBOARD_TEST_DATA = mapOf(
    1 to listOf(
        GatewaySign(
            colour = "white",
            exit = "",
            lines = listOf(
                listOf(GatewaySignPart("Ankara Şehir Merkezi", false)),
                listOf(GatewaySignPart("D200", true), GatewaySignPart("Samsun Bulvarı", false)),
                listOf(GatewaySignPart("", false, "airport"))
            )
        )
    ),
    2 to listOf(
        GatewaySign(
            colour = "blue",
            exit = "",
            lines = listOf(
                listOf(GatewaySignPart("Eskişehir", false)),
                listOf(GatewaySignPart("Polatlı", false)),
                listOf(GatewaySignPart("Dumlupınar Bulvarı", false)) ,
              //  listOf(GatewaySignPart("Eskişehir", false)),
                //listOf(GatewaySignPart("Polatlı", false)),
                //listOf(GatewaySignPart("Dumlupınar Bulvarı", false))
            )
        ),
        GatewaySign(
            colour = "blue",
            exit = "",
            lines = listOf(
               // listOf(GatewaySignPart("", false, "bus_station"), GatewaySignPart("AŞTİ Otogar", false)),
                listOf(GatewaySignPart("Kızılay", false))
            )
        )
    ),
    3 to listOf(
        GatewaySign(
            colour = "blue",
            exit = "7",
            lines = listOf(
                listOf(GatewaySignPart("Çankaya", false)),
                listOf(GatewaySignPart("Dikmen Vadisi", false))
            )
        ),
        GatewaySign(
            colour = "brown",
            exit = "",
            lines = listOf(
                listOf(GatewaySignPart("Anıtkabir", false)),
                listOf(GatewaySignPart("Müze Bölgesi", false)),

            )
        ),
        GatewaySign(
            colour = "blue",
            exit = "",
            lines = listOf(
                listOf(GatewaySignPart("O-20", true), GatewaySignPart("Çevre Yolu", false)),
                listOf(GatewaySignPart("Konya Yolu Çok Uzun Hedef", false)),
                listOf(GatewaySignPart("", false, "hospital"))
            )
        )
    ),
    4 to listOf(
        GatewaySign(
            colour = "green",
            exit = "",
            lines = listOf(
                listOf(GatewaySignPart("İstanbul", false)),
                listOf(GatewaySignPart("Bolu Dağı Tüneli", false)),
                listOf(GatewaySignPart("O-4", true))
            )
        ),
        GatewaySign(
            colour = "blue",
            exit = "3A",
            lines = listOf(
                listOf(GatewaySignPart("Üniversiteler Mahallesi", false)),
                listOf(GatewaySignPart("Bilkent", false))
            )
        ),
        GatewaySign(
            colour = "white",
            exit = "",
            lines = listOf(
                listOf(GatewaySignPart("", false, "airport"), GatewaySignPart("Esenboğa Havalimanı", false)),
                listOf(GatewaySignPart("D140", true), GatewaySignPart("Akyurt", false))
            )
        ),
        GatewaySign(
            colour = "blue",
            exit = "",
            lines = listOf(
                listOf(GatewaySignPart("Sanayi Bölgesi Kuzey Kapısı", false)),
                listOf(GatewaySignPart("", false, "industrial_area")),
                listOf(GatewaySignPart("Servis Yolu", false))
            )
        )
    )
)

internal fun autoSigns(guidance: GatewayGuidance?): List<GatewaySign> {
    if (USE_AA_SIGNBOARD_TEST_DATA) return AA_SIGNBOARD_TEST_DATA[AA_SIGNBOARD_TEST_SCENARIO].orEmpty().visibleSignboards()
    guidance ?: return emptyList()
    // A pass-through sign does not describe the upcoming maneuver.
    if (guidance.passedSign || guidance.selectPanel(guidance.distanceToManeuver) != GatewayPanel.SIGN) return emptyList()
    return guidance.signs.visibleSignboards()
}

internal fun autoSign(guidance: GatewayGuidance?): GatewaySign? = autoSigns(guidance).firstOrNull()

/** Compact junction sign; maneuver distance and arrows remain native host navigation UI. */
internal class AASignGuidanceRenderer {
    private var cachedSigns: List<GatewaySign> = emptyList()
    private var cachedIcon: CarIcon? = null

    fun image(guidance: GatewayGuidance?): CarIcon? {
        val signs = autoSigns(guidance)
        if (signs.isEmpty()) {
            cachedSigns = emptyList()
            cachedIcon = null
            return null
        }
        if (signs == cachedSigns) return cachedIcon
        cachedIcon = drawSigns(signs)
        cachedSigns = signs.toList()
        return cachedIcon
    }

    /** Mirrors the phone signboard structure in a single Android Auto junction image. */
    private fun drawSigns(signs: List<GatewaySign>): CarIcon {
        val width = 500f
        val height = 280f
        val bitmap = Bitmap.createBitmap(1000, 560, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { scale(2f, 2f) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

        paint.shader = LinearGradient(0f, 0f, 0f, height,
            Color.rgb(23, 47, 70), Color.rgb(16, 34, 53), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(0f, 0f, width, height, 16f, 16f, paint)
        paint.shader = null

        val pattern = rowPattern(signs.size)
        val gap = if (signs.size == 1) 0f else 2f
        val content = RectF(4f, 4f, width - 4f, height - 4f)
        val rowHeight = (content.height() - gap * (pattern.size - 1)) / pattern.size
        var signIndex = 0
        pattern.forEachIndexed { rowIndex, columns ->
            val top = content.top + rowIndex * (rowHeight + gap)
            val cellWidth = (content.width() - gap * (columns - 1)) / columns
            repeat(columns) { column ->
                val sign = signs.getOrNull(signIndex++) ?: return@repeat
                val left = content.left + column * (cellWidth + gap)
                drawSignPanel(canvas, RectF(left, top, left + cellWidth, top + rowHeight),
                    sign, paint, text, signs.size >= 5, signs.size == 2)
            }
        }
        return CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
    }

    private fun rowPattern(count: Int): List<Int> = when (count.coerceIn(1, 7)) {
        1 -> listOf(1)
        2 -> listOf(2)
        3 -> listOf(2, 1)
        4 -> listOf(2, 2)
        5 -> listOf(2, 2, 1)
        6 -> listOf(2, 2, 2)
        else -> listOf(2, 2, 3)
    }

    private fun drawSignPanel(canvas: Canvas, rect: RectF, sign: GatewaySign, paint: Paint,
        text: TextPaint, crowded: Boolean, twoPanel: Boolean) {
        val style = signStyle(sign.colour)
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, rect.top, 0f, rect.bottom,
            style.background, darken(style.background), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, 7f, 7f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = style.ink
        val borderInset = paint.strokeWidth / 2f
        canvas.drawRoundRect(RectF(rect.left + borderInset, rect.top + borderInset,
            rect.right - borderInset, rect.bottom - borderInset), 7f, 7f, paint)

        val gridCell = rect.width() < 250f
        val insetX = when {
            gridCell -> 10f
            crowded -> 8f
            else -> 9f
        }
        val insetY = when {
            gridCell -> 7f
            crowded -> 7f
            else -> 8f
        }
        val content = RectF(rect.left + insetX, rect.top + insetY, rect.right - insetX, rect.bottom - insetY)
        var top = content.top
        if (sign.exit.isNotBlank()) {
            top = drawExit(canvas, content, sign.exit, style.ink, paint, text, crowded)
        }

        val rows = sign.lines.map { line -> line.mapNotNull { it.toRenderablePart() } }.filter { it.isNotEmpty() }
        if (rows.isEmpty()) return

        val textSize = if (twoPanel) {
            fittedTwoPanelTextSize(rows, content.width(), (content.bottom - top).coerceAtLeast(1f), text)
        } else {
            fittedTextSize(rows, content.width(), (content.bottom - top).coerceAtLeast(1f),
                preferredTextSize(rect, rows.size, crowded), text)
        }
        text.textSize = textSize
        text.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        val lineHeight = textSize * 1.16f
        val totalHeight = rows.size * lineHeight
        var y = top + ((content.bottom - top - totalHeight).coerceAtLeast(0f) / 2f)
        rows.forEach { row ->
            drawLineParts(canvas, row, content.left, content.right, y, lineHeight,
                style.background, style.ink, paint, text)
            y += lineHeight
        }
    }

    private fun drawExit(canvas: Canvas, content: RectF, exit: String, ink: Int, paint: Paint,
        text: TextPaint, crowded: Boolean): Float {
        text.color = ink
        text.textSize = if (crowded) 10f else 12f
        text.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        val label = MyApplication.instance.getString(R.string.txt_sign_exit, exit)
        val padX = 6f
        val padY = 3f
        val width = text.measureText(label) + padX * 2f
        val height = text.textSize + padY * 2f
        val left = content.left + (content.width() - width) / 2f
        val rect = RectF(left, content.top, left + width, content.top + height)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = ink
        canvas.drawRoundRect(rect, 3f, 3f, paint)
        canvas.drawText(label, rect.left + padX,
            rect.top + (height - text.fontMetrics.ascent - text.fontMetrics.descent) / 2f, text)
        return rect.bottom + if (crowded) 2f else 4f
    }

    private fun fittedTextSize(rows: List<List<RenderPart>>, maxWidth: Float, maxHeight: Float,
        preferred: Float, text: TextPaint): Float {
        var low = 9f
        var high = minOf(preferred, maxHeight / rows.size.coerceAtLeast(1) / 1.16f)
        repeat(14) {
            val candidate = (low + high) / 2f
            text.textSize = candidate
            val lineHeight = candidate * 1.16f
            val fitsHeight = rows.size * lineHeight <= maxHeight
            val fitsWidth = rows.all { rowWidth(it, text, candidate) <= maxWidth }
            if (fitsHeight && fitsWidth) low = candidate else high = candidate
        }
        return low.coerceAtLeast(9f)
    }

    private fun fittedTwoPanelTextSize(rows: List<List<RenderPart>>, maxWidth: Float,
        maxHeight: Float, text: TextPaint): Float {
        val rowCount = rows.size.coerceAtLeast(1)
        val preferred = when {
            rowCount <= 1 -> 34f
            rowCount == 2 -> 32f
            rowCount <= 4 -> 28f
            else -> 23f
        }
        var low = 10f
        var high = minOf(preferred, maxHeight / rowCount / 1.16f)
        if (high < low) high = low
        repeat(16) {
            val candidate = (low + high) / 2f
            text.textSize = candidate
            val fitsHeight = rowCount * candidate * 1.16f <= maxHeight
            val fitsWidth = rows.all { rowWidth(it, text, candidate) <= maxWidth }
            if (fitsHeight && fitsWidth) low = candidate else high = candidate
        }
        return low.coerceAtLeast(10f)
    }

    private fun preferredTextSize(rect: RectF, rowCount: Int, crowded: Boolean): Float {
        val widthSize = when {
            rect.width() >= 450f -> 36f
            rect.width() >= 230f -> 25f
            rect.width() >= 155f -> 19f
            else -> 16f
        }
        val rowScale = when {
            rowCount >= 6 -> .74f
            rowCount >= 4 -> .84f
            rowCount >= 3 -> .92f
            else -> 1f
        }
        return widthSize * rowScale * if (crowded) .94f else 1f
    }

    private fun drawLineParts(canvas: Canvas, row: List<RenderPart>, left: Float, right: Float,
        top: Float, lineHeight: Float, background: Int, ink: Int, paint: Paint, text: TextPaint) {
        val gap = (text.textSize * .22f).coerceIn(3f, 7f)
        val naturalWidth = rowWidth(row, text, text.textSize, gap)
        var x = left + ((right - left - naturalWidth).coerceAtLeast(0f) / 2f)
        val baseline = top + (lineHeight - text.fontMetrics.ascent - text.fontMetrics.descent) / 2f
        row.forEach { part ->
            val itemWidth = partWidth(part, text, text.textSize)
            if (part.pictogram == "airport") {
                val iconSize = (text.textSize * 1.18f).coerceIn(14f, 32f)
                val save = canvas.save()
                canvas.translate(x, top + (lineHeight - iconSize) / 2f)
                canvas.scale(iconSize / 44f, iconSize / 44f)
                drawAirport(canvas, 0f, 0f, ink)
                canvas.restoreToCount(save)
            } else if (part.route) {
                drawRouteShield(canvas, part.text, x, top + (lineHeight - text.textSize * 1.35f) / 2f,
                    itemWidth, text.textSize * 1.35f, background, ink, paint, text)
            } else {
                text.color = ink
                canvas.drawText(part.text, x, baseline, text)
            }
            x += itemWidth + gap
        }
    }

    private fun drawRouteShield(canvas: Canvas, value: String, x: Float, y: Float, width: Float,
        height: Float, background: Int, ink: Int, paint: Paint, text: TextPaint) {
        val ref = value.uppercase(Locale.ROOT)
        val shield = when {
            ref.startsWith("O") -> Color.rgb(243, 201, 78)
            ref.startsWith("E") -> Color.rgb(9, 102, 68)
            ref.startsWith("D") -> Color.rgb(24, 90, 180)
            else -> background
        }
        val shieldInk = when {
            ref.startsWith("O") -> Color.rgb(24, 37, 45)
            ref.startsWith("E") || ref.startsWith("D") -> Color.WHITE
            else -> ink
        }
        val rect = RectF(x, y, x + width, y + height)
        paint.style = Paint.Style.FILL
        paint.color = shield
        canvas.drawRoundRect(rect, 4f, 4f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = if (shield == background) ink else Color.WHITE
        canvas.drawRoundRect(rect, 4f, 4f, paint)
        text.color = shieldInk
        canvas.drawText(value, x + routePad(text.textSize),
            y + (height - text.fontMetrics.ascent - text.fontMetrics.descent) / 2f, text)
    }

    private fun rowWidth(row: List<RenderPart>, text: TextPaint, textSize: Float,
        gap: Float = (textSize * .22f).coerceIn(3f, 7f)): Float =
        row.sumOf { partWidth(it, text, textSize).toDouble() }.toFloat() +
            gap * (row.size - 1).coerceAtLeast(0)

    private fun partWidth(part: RenderPart, text: TextPaint, textSize: Float): Float = when {
        part.pictogram == "airport" -> (textSize * 1.18f).coerceIn(14f, 32f)
        part.route -> text.measureText(part.text) + routePad(textSize) * 2f
        else -> text.measureText(part.text)
    }

    private fun routePad(textSize: Float): Float = (textSize * .32f).coerceIn(4f, 7f)

    private fun GatewaySignPart.toRenderablePart(): RenderPart? {
        if (pictogram == "airport") return RenderPart("", route, "airport")
        val value = text.ifBlank {
            when (pictogram) {
                "bus_station" -> "Otogar"
                "ferry" -> "Feribot"
                "hospital" -> "Hastane"
                "industrial_area" -> "Sanayi"
                else -> ""
            }
        }
        return value.takeIf { it.isNotBlank() }?.let { RenderPart(it, route, "") }
    }

    private fun signStyle(colour: String): SignStyle {
        val normalized = colour.trim().lowercase(Locale.ROOT)
        val background = when (normalized) {
            "green", "yeşil", "#008000" -> Color.rgb(8, 101, 72)
            "blue", "mavi", "#0000ff" -> Color.rgb(21, 86, 160)
            "brown" -> Color.rgb(120, 75, 50)
            "red" -> Color.rgb(179, 38, 30)
            "grey", "gray" -> Color.rgb(107, 107, 107)
            "orange", "turuncu", "#ffa500" -> Color.rgb(240, 161, 40)
            "yellow", "sarı", "#ffff00" -> Color.rgb(240, 208, 73)
            "white", "beyaz", "#ffffff", "#fff" -> Color.rgb(247, 250, 252)
            "black" -> Color.rgb(34, 43, 54)
            else -> Color.rgb(52, 72, 89)
        }
        val light = normalized in setOf("white", "beyaz", "#ffffff", "#fff",
            "yellow", "sarı", "#ffff00", "orange", "turuncu", "#ffa500")
        return SignStyle(background, if (light) Color.rgb(20, 33, 45) else Color.WHITE)
    }

    private fun darken(color: Int): Int =
        Color.rgb((Color.red(color) * .92f).toInt(), (Color.green(color) * .92f).toInt(),
            (Color.blue(color) * .92f).toInt())

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private data class RenderPart(val text: String, val route: Boolean, val pictogram: String)

    private data class SignStyle(val background: Int, val ink: Int)

    /** Vector silhouette: no emoji font or platform-dependent glyph rendering. */
    private fun drawAirport(canvas: Canvas, x: Float, y: Float, color: Int) {
        val save = canvas.save()
        canvas.translate(x, y)
        canvas.scale(44f / 24f, 44f / 24f)
        val path = Path().apply {
            moveTo(21f, 16f); lineTo(21f, 14f); lineTo(13f, 9f); lineTo(13f, 3.5f)
            cubicTo(13f, 2.67f, 12.33f, 2f, 11.5f, 2f)
            cubicTo(10.67f, 2f, 10f, 2.67f, 10f, 3.5f)
            lineTo(10f, 9f); lineTo(2f, 14f); lineTo(2f, 16f); lineTo(10f, 13.5f)
            lineTo(10f, 19f); lineTo(8f, 20.5f); lineTo(8f, 22f)
            lineTo(11.5f, 21f); lineTo(15f, 22f); lineTo(15f, 20.5f)
            lineTo(13f, 19f); lineTo(13f, 13.5f); close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        canvas.restoreToCount(save)
    }
}
