package com.basarsoft.connectedyolbil.auto.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.car.app.model.CarIcon
import androidx.car.app.navigation.model.Lane
import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Step
import androidx.core.graphics.drawable.IconCompat
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.enforcement.CorridorHud
import java.util.Locale

/**
 * Android Auto hız koridoru şeridi
 */
internal object AACorridorCardRenderer {
    /** Şerit şu an manevra kartında mı; trip satırı ve harita şeridi aynı bilgiyi tekrar göstermesin diye okunur. */
    @Volatile var visible: Boolean = false

    // Host'un şerit görseli için ayırdığı alan: en çok 500 dp genişlik, 74 dp yükseklik. Çizim bu dp
    // ölçülerinde yapılır; piksel çözünürlüğü araç ekranının yoğunluğundan gelir (bkz. [scaleOf]).
    private const val W = 500f
    private const val H = 74f
    // 160 dpi (1x) ekranlarda bitmap 500x74 px; yüksek yoğunluklu ekranlarda en çok 2x (eski sabit değer).
    private const val MIN_SCALE = 1f
    private const val MAX_SCALE = 2f

    /** Araç ekranının yoğunluğu: host görseli 500x74 dp'ye yerleştirir, piksel karşılığı bu kadar yeter. */
    private fun scaleOf(context: Context): Float =
        context.resources.displayMetrics.density.takeIf { it.isFinite() && it > 0f }
            ?.coerceIn(MIN_SCALE, MAX_SCALE) ?: MAX_SCALE

    private enum class Tone { OK, ABOVE, APPROACH, UNKNOWN }

    /** Görünen değerler; görsel yalnız bunlar değişince yeniden çizilir. */
    private data class Content(
        val tone: Tone,
        val primaryLabel: String,
        val primaryValue: String,
        val limitLabel: String,
        val limitValue: String,
        val limit: Int,
        val lastLabel: String,
        val lastValue: String,
        val lastAccent: Boolean
    )

    private var cachedContent: Content? = null
    private var cachedScale = 0f
    private var cachedIcon: CarIcon? = null


    fun attach(context: Context, step: Step.Builder, hud: CorridorHud?, hasLanes: Boolean): Boolean {
        val icon = hud?.let { image(context, it) } ?: return false
        return runCatching {
            if (!hasLanes) step.addLane(Lane.Builder().addDirection(LaneDirection.create(LaneDirection.SHAPE_UNKNOWN, false)).build())
            step.setLanesImage(icon)
            true
        }.getOrDefault(false)
    }

    private fun image(context: Context, hud: CorridorHud): CarIcon? {
        val content = contentOf(context, hud)
        val density = scaleOf(context)
        // Ekran yoğunluğu değişirse (farklı araç ekranı) aynı içerik de yeniden çizilir.
        if (content == cachedContent && density == cachedScale) return cachedIcon
        cachedIcon = runCatching { draw(content, density) }.getOrNull()
        cachedContent = content
        cachedScale = density
        return cachedIcon
    }

    private fun contentOf(context: Context, hud: CorridorHud): Content {
        val limitLabel = context.getString(R.string.enf_aa_card_limit)
        val limitValue = if (hud.limitKmh > 0) context.getString(R.string.enf_speed_value, hud.limitKmh) else "—"
        if (hud.approaching) {
            return Content(
                tone = Tone.APPROACH,
                primaryLabel = context.getString(R.string.enf_aa_card_to_entry),
                primaryValue = distance(hud.distanceToEntryM),
                limitLabel = limitLabel, limitValue = limitValue, limit = hud.limitKmh,
                lastLabel = context.getString(R.string.enf_aa_card_length),
                lastValue = distance(hud.remainingM),
                lastAccent = false
            )
        }
        val average = hud.averageKmh
        val tone = when {
            average == null -> Tone.UNKNOWN
            hud.aboveLimit -> Tone.ABOVE
            else -> Tone.OK
        }
        val keep = hud.recommendedKmh?.takeIf { hud.aboveLimit }
        val remaining = distance(hud.remainingM)
        return Content(
            tone = tone,
            primaryLabel = context.getString(R.string.enf_aa_card_average),
            primaryValue = average?.let { context.getString(R.string.enf_speed_value, it) } ?: "—",
            limitLabel = limitLabel, limitValue = limitValue, limit = hud.limitKmh,
            // Sınır aşıldıysa son alan önerilen hızı gösterir; kalan mesafe etiketine geçer.
            lastLabel = if (keep != null) context.getString(R.string.enf_aa_card_remaining_short, remaining)
                else context.getString(R.string.enf_aa_card_remaining),
            lastValue = if (keep != null) "≤ " + context.getString(R.string.enf_speed_value, keep) else remaining,
            lastAccent = keep != null
        )
    }

    /** 950 m altı 50 m adımla, üstü 100 m adımla: görsel her metrede yeniden gönderilmesin. */
    private fun distance(metres: Double): String {
        if (metres < 950) return "${(Math.round(metres / 50) * 50).coerceAtLeast(50)} m"
        return String.format(Locale.getDefault(), "%.1f km", metres / 1000.0)
    }

    private fun accentOf(tone: Tone): Int = when (tone) {
        Tone.OK -> Color.rgb(52, 211, 120)
        Tone.ABOVE -> Color.rgb(248, 92, 80)
        Tone.APPROACH -> Color.rgb(242, 181, 68)
        Tone.UNKNOWN -> Color.rgb(150, 164, 178)
    }

    private fun backgroundOf(tone: Tone): Int = when (tone) {
        Tone.OK -> Color.rgb(13, 38, 32)
        Tone.ABOVE -> Color.rgb(48, 20, 22)
        Tone.APPROACH -> Color.rgb(46, 34, 14)
        Tone.UNKNOWN -> Color.rgb(24, 32, 40)
    }

    private fun draw(content: Content, density: Float): CarIcon {
        // Boyut yuvarlanır, çizim ölçeği bitmap'e tam oturacak şekilde ondan hesaplanır: oran ve kenarlar korunur.
        val widthPx = Math.round(W * density).coerceAtLeast(1)
        val heightPx = Math.round(H * density).coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { scale(widthPx / W, heightPx / H) }
        val accent = accentOf(content.tone)
        val background = backgroundOf(content.tone)
        val label = Color.rgb(170, 184, 196)
        val divider = Color.argb(60, 255, 255, 255)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
        val regular = Typeface.create("sans-serif", Typeface.NORMAL)
        val bold = Typeface.create("sans-serif", Typeface.BOLD)

        // Şerit: koyu zemin, durum renginde çerçeve.
        val card = RectF(2f, 3f, W - 2f, H - 3f)
        fill.color = background
        canvas.drawRoundRect(card, 16f, 16f, fill)
        stroke.color = accent
        stroke.strokeWidth = 3f
        canvas.drawRoundRect(card, 16f, 16f, stroke)

        val labelY = 31f
        val valueY = 58f
        fun labelText(value: String, x: Float, width: Float) {
            text.typeface = regular; text.textSize = 15f; text.color = label
            canvas.drawText(fit(value, text, width), x, labelY, text)
        }
        fun valueText(value: String, x: Float, width: Float, color: Int, size: Float) {
            text.typeface = bold; text.textSize = size; text.color = color
            canvas.drawText(fit(value, text, width), x, valueY, text)
        }

        // 1) Kamera + ortalama hız (ya da girişe mesafe), durum renginde.
        drawCamera(canvas, 13f, 24f, accent, background, fill)
        labelText(content.primaryLabel, 56f, 126f)
        valueText(content.primaryValue, 56f, 126f, if (content.tone == Tone.UNKNOWN) label else accent, 26f)

        fill.color = divider
        canvas.drawRect(186f, 16f, 187.5f, H - 16f, fill)

        // 2) Sınır tabelası + sınır.
        drawLimitSign(canvas, 216f, H / 2f, 21f, content.limit, fill, stroke, text, bold)
        labelText(content.limitLabel, 244f, 104f)
        valueText(content.limitValue, 244f, 104f, Color.WHITE, 22f)

        fill.color = divider
        canvas.drawRect(354f, 16f, 355.5f, H - 16f, fill)

        // 3) Kalan mesafe (sınır aşıldıysa önerilen hız).
        labelText(content.lastLabel, 364f, W - 364f - 10f)
        valueText(content.lastValue, 364f, W - 364f - 10f, if (content.lastAccent) accent else Color.WHITE, 22f)

        return CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
    }

    private fun fit(value: String, paint: TextPaint, width: Float): String =
        TextUtils.ellipsize(value, paint, width, TextUtils.TruncateAt.END).toString()

    /** Yuvarlak köşeli gövde ve mercek: telefondaki kamera simgesinin karşılığı. */
    private fun drawCamera(canvas: Canvas, left: Float, top: Float, color: Int, background: Int, paint: Paint) {
        paint.color = color
        canvas.drawRoundRect(RectF(left + 10f, top, left + 23f, top + 7f), 2.5f, 2.5f, paint)
        canvas.drawRoundRect(RectF(left, top + 4f, left + 34f, top + 29f), 6f, 6f, paint)
        paint.color = background
        canvas.drawCircle(left + 17f, top + 16.5f, 7.5f, paint)
        paint.color = color
        canvas.drawCircle(left + 17f, top + 16.5f, 4f, paint)
    }

    private fun drawLimitSign(canvas: Canvas, cx: Float, cy: Float, r: Float, limit: Int,
        fill: Paint, stroke: Paint, text: TextPaint, bold: Typeface) {
        fill.color = Color.WHITE
        canvas.drawCircle(cx, cy, r, fill)
        stroke.color = Color.rgb(217, 48, 37)
        stroke.strokeWidth = 4.5f
        canvas.drawCircle(cx, cy, r - 2.25f, stroke)
        if (limit <= 0) return
        val value = limit.toString()
        text.typeface = bold
        text.textSize = if (value.length > 2) 15f else 18f
        text.color = Color.rgb(22, 38, 61)
        text.textAlign = Paint.Align.CENTER
        canvas.drawText(value, cx, cy - (text.descent() + text.ascent()) / 2f, text)
        text.textAlign = Paint.Align.LEFT
    }
}
