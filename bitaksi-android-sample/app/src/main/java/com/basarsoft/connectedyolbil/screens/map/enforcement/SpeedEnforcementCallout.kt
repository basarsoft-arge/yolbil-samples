package com.basarsoft.connectedyolbil.screens.map.enforcement

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import com.basarsoft.connectedyolbil.R
import com.basarsoft.yolbil.core.MapPos
import com.basarsoft.yolbil.datasources.LocalVectorDataSource
import com.basarsoft.yolbil.layers.VectorLayer
import com.basarsoft.yolbil.navigation.SpeedEnforcementMapClickInfo
import com.basarsoft.yolbil.navigation.SpeedEnforcementMarkerType
import com.basarsoft.yolbil.projections.EPSG4326
import com.basarsoft.yolbil.styles.PopupStyleBuilder
import com.basarsoft.yolbil.ui.MapView
import com.basarsoft.yolbil.ui.PopupClickInfo
import com.basarsoft.yolbil.ui.PopupDrawInfo
import com.basarsoft.yolbil.utils.BitmapUtils
import com.basarsoft.yolbil.vectorelements.CustomPopup
import com.basarsoft.yolbil.vectorelements.CustomPopupHandler
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Info card of a tapped radar or corridor marker, drawn by the app like the toll popups: a [CustomPopup]
 * whose bitmap is painted here. The SDK only reports the tap ([SpeedEnforcementMapClickInfo]); its own
 * callout is turned off.
 *
 * Placement is also ours: the card goes above, below, right or left of the marker and slides along that
 * side so it never covers the map view edges or the app UI registered in [MapCalloutAvoidAreas]. With no
 * free room it hides until there is some. Closes after [DURATION_MS], on a tap on it or on the empty map,
 * and when the route changes or navigation ends. Main thread only.
 */
object SpeedEnforcementCallout {
    private const val DURATION_MS = 5000L
    private const val PLACE_INTERVAL_MS = 50L

    // Geometry in dp (design 10).
    private const val PAD_LEFT = 20f
    private const val PAD_RIGHT = 12f
    private const val PAD_Y = 12f
    private const val LINE_GAP = 4f
    private const val MAX_TEXT = 182f
    private const val NARROW_TEXT = 112f               // Fit.NARROW: taller, without the sign.
    private const val PILL_PAD_X = 8f
    private const val PILL_PAD_Y = 1f
    private const val SIGN = 38f
    private const val SIGN_GAP = 12f
    private const val RADIUS = 14f
    private const val TAIL = 8f
    private const val TAIL_HALF = 7f
    private const val TAIL_INSET = RADIUS + TAIL_HALF // The tail stays on the straight edge.
    private const val EDGE = 8f                        // Kept free at the map view edges.
    private const val GAP = 4f                         // Kept free around app UI.

    private enum class Side { ABOVE, BELOW, RIGHT, LEFT }

    /** Card shapes tried in turn: the map buttons often leave less room than the full card needs. */
    private enum class Fit { FULL, SHORT, NARROW }

    /**
     * Values copied out of the SDK click info on the SDK thread. While navigating the distance is live:
     * [distanceAtTap] minus the route driven since the tap ([progressAtTap]); [texts] rebuilds the lines.
     */
    private data class Content(
        val longitude: Double, val latitude: Double, val accent: Int,
        val kicker: String, val title: String, val detail: String, val limit: String, val lift: Float,
        val distanceAtTap: Double?, val progressAtTap: Double, val live: Boolean,
        val texts: (Double?) -> Triple<String, String, String>
    )

    private class Line(val text: String, val size: Float, val bold: Boolean, val color: Int, val width: Float, val height: Float)

    /** Card measured once per content/theme; placement only moves it. */
    private class Layout(val lines: List<Line>, val hasKicker: Boolean, val width: Float, val height: Float, val textHeight: Float, val sign: Boolean)

    private class Placement(val side: Side, val shift: Float)

    private val main = Handler(Looper.getMainLooper())
    private var fit = Fit.FULL
    private var mapView: MapView? = null
    private var source: LocalVectorDataSource? = null
    private var layer: VectorLayer? = null
    private var popup: CustomPopup? = null
    // Read by the render thread in onDrawPopup.
    @Volatile private var content: Content? = null
    @Volatile private var layout: Layout? = null
    @Volatile private var dark = false
    private var closeAt = 0L
    @Volatile private var placement: Placement? = null

    private val ticker = object : Runnable {
        override fun run() {
            if (popup == null) return
            if (System.currentTimeMillis() >= closeAt) { close(); return }
            if (!refreshDistance()) { close(); return }
            place()
            main.postDelayed(this, PLACE_INTERVAL_MS)
        }
    }

    /** Copies the tapped marker's data; call on the SDK thread, inside onMarkerClicked. */
    fun onMarkerClicked(context: Context, info: SpeedEnforcementMapClickInfo, markerSizes: MarkerSizes) {
        val value = runCatching { contentOf(context, info, markerSizes) }.getOrNull() ?: return
        main.post { show(value) }
    }

    /** Marker sizes of the SDK style, dp: the tail tip stops just short of the tapped pin. */
    data class MarkerSizes(val radar: Float, val approaching: Float, val dot: Float, val corridor: Float)

    /** The phone map view the card is drawn on; a new map view gets a new card layer. */
    fun attach(target: MapView?) {
        if (target === mapView) return
        close()
        layer?.let { old -> runCatching { mapView?.layers?.remove(old) } }
        mapView = target
        source = null
        layer = null
    }

    fun setDarkTheme(value: Boolean) {
        if (dark == value) return
        dark = value
        val current = content ?: return
        layout = measure(current)
        redraw()
    }

    fun close() {
        main.removeCallbacks(ticker)
        popup?.let { old -> runCatching { source?.remove(old) } }
        popup = null
        content = null
        layout = null
        placement = null
    }

    private fun ensureLayer(): LocalVectorDataSource? {
        source?.let { return it }
        val map = mapView ?: return null
        val data = LocalVectorDataSource(EPSG4326())
        val vectorLayer = VectorLayer(data)
        map.layers.add(vectorLayer) // Last added: above the SDK's markers.
        source = data
        layer = vectorLayer
        return data
    }

    private fun show(value: Content) {
        close()
        val data = ensureLayer() ?: return
        content = value
        fit = Fit.FULL
        layout = measure(value)
        placement = null
        val style = PopupStyleBuilder().apply {
            setPlacementPriority(1000)
            setHideIfOverlapped(false)
            setCausesOverlap(false)
        }.buildStyle()
        val element = CustomPopup(MapPos(value.longitude, value.latitude), style, CardHandler())
        element.isVisible = false // Shown by the first placement.
        data.add(element)
        popup = element
        closeAt = System.currentTimeMillis() + DURATION_MS
        place()
        main.postDelayed(ticker, PLACE_INTERVAL_MS)
    }

    /** Live distance while navigating; false once the vehicle has passed the camera. */
    private fun refreshDistance(): Boolean {
        val value = content ?: return true
        val start = value.distanceAtTap ?: return true
        if (!value.live) return true
        val progress = SpeedEnforcementUi.routeProgressM
        if (progress < 0) return true
        val distance = start - (progress - value.progressAtTap)
        if (distance <= 0) return false
        val (kicker, title, detail) = value.texts(distance)
        if (kicker == value.kicker && title == value.title && detail == value.detail) return true
        val next = value.copy(kicker = kicker, title = title, detail = detail)
        content = next
        layout = measure(next)
        redraw()
        return true
    }

    private fun redraw() {
        val element = popup ?: return
        element.style = element.style // Rebuilds the bitmap and anchor through the handler.
    }

    private fun place() {
        val element = popup ?: return
        val value = content ?: return
        var card = layout ?: return
        var next = placementOf(value, card)
        while (next == null && fit != Fit.NARROW) {
            fit = if (fit == Fit.FULL) Fit.SHORT else Fit.NARROW
            card = measure(value)
            layout = card
            placement = null
            next = placementOf(value, card)
        }
        val current = placement
        if (next == null) {
            if (element.isVisible) element.isVisible = false
            placement = null
            return
        }
        // Half-dp steps: no redraw for sub-pixel camera motion.
        val shift = (next.shift * 2).roundToInt() / 2f
        if (current == null || current.side != next.side || abs(current.shift - shift) >= 0.5f) {
            placement = Placement(next.side, shift)
            redraw()
        }
        if (!element.isVisible) element.isVisible = true
    }

    private fun placementOf(value: Content, card: Layout): Placement? {
        val map = mapView ?: return null
        val (vw, vh) = MapCalloutAvoidAreas.mapSizeDp()
        if (vw <= 0f || vh <= 0f) return null
        val screen = runCatching { map.mapToScreen(map.options.baseProjection.fromWgs84(MapPos(value.longitude, value.latitude))) }.getOrNull() ?: return null
        val dp = map.resources.displayMetrics.density.coerceAtLeast(0.1f)
        val mx = screen.x / dp
        val my = screen.y / dp
        val areas = MapCalloutAvoidAreas.areasDp()
        fun blocked(x0: Float, y0: Float, x1: Float, y1: Float) = areas.any { b ->
            x0 < b.right + GAP && x1 > b.left - GAP && y0 < b.bottom + GAP && y1 > b.top - GAP
        }
        // The marker itself is off screen or under the app UI: nothing to point at.
        if (!mx.isFinite() || !my.isFinite() || mx < 0 || mx > vw || my < 0 || my > vh || blocked(mx, my, mx, my)) return null
        val lift = value.lift
        val w = card.width
        val h = card.height
        // The current side first, so the card does not jump around; then above, below, right, left.
        val sides = buildList {
            placement?.let { add(it.side) }
            addAll(listOf(Side.ABOVE, Side.BELOW, Side.RIGHT, Side.LEFT))
        }
        for (side in sides) {
            val far = lift + TAIL + 1
            val tail = when (side) {
                Side.ABOVE -> RectF(-TAIL_HALF, -far, TAIL_HALF, -lift)
                Side.BELOW -> RectF(-TAIL_HALF, lift, TAIL_HALF, far)
                Side.RIGHT -> RectF(lift, -TAIL_HALF, far, TAIL_HALF)
                Side.LEFT -> RectF(-far, -TAIL_HALF, -lift, TAIL_HALF)
            }
            if (blocked(mx + tail.left, my + tail.top, mx + tail.right, my + tail.bottom)) continue
            // The card slides along one axis; the tail must stay on its straight edge.
            val vertical = side == Side.ABOVE || side == Side.BELOW
            val fixed = when (side) {
                Side.ABOVE -> my - lift - TAIL - h
                Side.BELOW -> my + lift + TAIL
                Side.RIGHT -> mx + lift + TAIL
                Side.LEFT -> mx - lift - TAIL - w
            }
            val fixedSize = if (vertical) h else w
            val slideSize = if (vertical) w else h
            val view = if (vertical) vh else vw
            val slideView = if (vertical) vw else vh
            val anchor = if (vertical) mx else my
            if (fixed < EDGE || fixed + fixedSize > view - EDGE) continue
            val lo = max(EDGE, anchor - slideSize + TAIL_INSET)
            val hi = min(slideView - EDGE - slideSize, anchor - TAIL_INSET)
            if (lo > hi) continue
            val ideal = max(lo, min(hi, anchor - slideSize / 2))
            // Centred if possible, otherwise pushed just past an app UI area; the closest free spot wins.
            val starts = mutableListOf(ideal)
            for (b in areas) {
                starts += (if (vertical) b.left else b.top) - GAP - slideSize - 0.5f
                starts += (if (vertical) b.right else b.bottom) + GAP + 0.5f
            }
            var best = 0f
            var bestDistance = Float.MAX_VALUE
            for (start in starts) {
                if (start < lo || start > hi) continue
                val hit = if (vertical) blocked(start, fixed, start + w, fixed + h) else blocked(fixed, start, fixed + w, start + h)
                if (hit) continue
                val distance = abs(start - ideal)
                if (distance < bestDistance) { best = start; bestDistance = distance }
            }
            if (bestDistance == Float.MAX_VALUE) continue
            return Placement(side, best + slideSize / 2 - anchor)
        }
        return null // No free room right now; shows again when there is.
    }

    // ---- Content ----

    private fun contentOf(context: Context, info: SpeedEnforcementMapClickInfo, sizes: MarkerSizes): Content {
        val type = info.type
        val entry = type == SpeedEnforcementMarkerType.SPEED_ENFORCEMENT_MARKER_CORRIDOR_ENTRY
        val exit = type == SpeedEnforcementMarkerType.SPEED_ENFORCEMENT_MARKER_CORRIDOR_EXIT
        val corridor = info.corridor
        // Plain values only: the SDK objects are not kept past this callback.
        val corridorName = corridor?.name.orEmpty()
        val lengthM = corridor?.lengthM ?: 0.0
        val minTransitSec = corridor?.minTransitSec ?: 0.0
        val count = info.radarCount
        val roadName = info.roadName
        val texts: (Double?) -> Triple<String, String, String> = { distanceM ->
            val after = distanceM?.let { context.getString(R.string.enf_callout_after, formatDistance(it)) }
            val kicker: String
            val title: String
            val detail: String
            if (entry || exit) {
                kicker = context.getString(if (entry) R.string.enf_callout_entry else R.string.enf_callout_exit)
                title = corridorName
                detail = (if (entry) listOfNotNull(
                    lengthM.takeIf { it > 0 }?.let { context.getString(R.string.enf_callout_length, formatKilometres(it)) },
                    minTransitSec.takeIf { it > 0 }?.let {
                        if (it < 60) context.getString(R.string.enf_callout_min_seconds, it.roundToLong())
                        else context.getString(R.string.enf_callout_min, (it / 60).roundToLong())
                    },
                    after
                ) else listOfNotNull(after, context.getString(R.string.enf_callout_exit_note))).joinToString(" · ")
            } else {
                kicker = if (count > 1) context.getString(R.string.enf_callout_radars, count) else context.getString(R.string.enf_callout_radar)
                title = after.orEmpty()
                detail = roadName.ifBlank { context.getString(R.string.enf_callout_radar_fallback) }
            }
            // An empty title takes the kicker's place.
            if (title.isBlank()) Triple("", kicker, detail) else Triple(kicker, title, detail)
        }
        val distanceAtTap = if (info.hasDistance()) info.distanceM else null
        val (kicker, title, detail) = texts(distanceAtTap)
        val accent = when {
            entry -> 0xFF15803D.toInt()
            exit -> 0xFF16263D.toInt()
            else -> 0xFFB3261E.toInt()
        }
        val limit = if (info.hasSpeedLimit()) info.speedLimitKmh.roundToInt().toString() else ""
        val pin = when {
            entry || exit -> sizes.corridor
            type == SpeedEnforcementMarkerType.SPEED_ENFORCEMENT_MARKER_RADAR_APPROACHING -> sizes.approaching
            type == SpeedEnforcementMarkerType.SPEED_ENFORCEMENT_MARKER_RADAR_DOT -> sizes.dot
            else -> sizes.radar
        }
        // Preview distances are from the route start and do not change.
        val live = !info.isPreview && distanceAtTap != null
        return Content(info.longitude, info.latitude, accent, kicker, title, detail, limit, pin / 2 + 2,
            distanceAtTap, SpeedEnforcementUi.routeProgressM, live, texts)
    }

    /** "450 m" below one kilometre, otherwise "1,2 km" (as the SDK). */
    private fun formatDistance(meters: Double): String =
        if (meters < 995) "${(max(0.0, meters) / 10).roundToLong() * 10} m"
        else { val tenths = (meters / 100).roundToLong(); "${tenths / 10},${tenths % 10} km" }

    /** One decimal below 10 km, whole kilometres above. */
    private fun formatKilometres(meters: Double): String {
        if (meters >= 9950) return (meters / 1000).roundToLong().toString()
        val tenths = (meters / 100).roundToLong()
        return if (tenths % 10 == 0L) (tenths / 10).toString() else "${tenths / 10},${tenths % 10}"
    }

    // ---- Drawing ----

    private class Colors(dark: Boolean, accent: Int) {
        val card = if (dark) 0xFF26394B.toInt() else 0xFFFFFFFF.toInt()
        val title = if (dark) 0xFFEDF4FB.toInt() else 0xFF16263D.toInt()
        val detail = if (dark) 0xFF9BAFC1.toInt() else 0xFF5B6B80.toInt()
        val shadow = if (dark) 0x66000000 else 0x2816263D
        // Kicker: a tint of the marker colour towards the card; the text darker on light, lighter on dark.
        val kickerFill = mix(if (dark && accent == 0xFF16263D.toInt()) 0xFF9BAFC1.toInt() else accent, card, if (dark) 0.78f else 0.88f)
        val kickerText = if (dark) mix(if (accent == 0xFF16263D.toInt()) 0xFF9BAFC1.toInt() else accent, 0xFFFFFFFF.toInt(), 0.45f)
            else mix(accent, 0xFF000000.toInt(), 0.12f)
    }

    private fun mix(from: Int, to: Int, t: Float): Int {
        fun c(shift: Int) = (((from shr shift) and 0xFF) + ((((to shr shift) and 0xFF) - ((from shr shift) and 0xFF)) * t)).roundToInt()
        return (0xFF shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    private fun paint(size: Float, bold: Boolean, color: Int = 0) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        this.color = color
    }

    /** Word wrap to [maxWidth] dp, at most [maxLines]; the last line is ellipsized. */
    private fun wrap(text: String, p: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val words = text.split(' ').filter { it.isNotEmpty() }
        val lines = mutableListOf<String>()
        var current = ""
        for ((i, word) in words.withIndex()) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (p.measureText(candidate) <= maxWidth || current.isEmpty() || maxLines == 1) { current = candidate; continue }
            lines += current
            current = word
            if (lines.size == maxLines - 1) { current = words.drop(i).joinToString(" "); break }
        }
        if (current.isNotEmpty()) lines += current
        return lines.take(maxLines).map { line ->
            if (p.measureText(line) <= maxWidth) line
            else {
                var cut = line
                while (cut.isNotEmpty() && p.measureText("$cut…") > maxWidth) cut = cut.dropLast(1)
                "${cut.trimEnd()}…"
            }
        }
    }

    private fun measure(value: Content): Layout {
        val colors = Colors(dark, value.accent)
        val maxText = if (fit == Fit.NARROW) NARROW_TEXT else MAX_TEXT
        val textLines = when (fit) { Fit.FULL -> 2; Fit.SHORT -> 1; Fit.NARROW -> 3 }
        val lines = mutableListOf<Line>()
        fun add(text: String, size: Float, bold: Boolean, color: Int, maxLines: Int) {
            if (text.isBlank()) return
            val p = paint(size, bold)
            val fm = p.fontMetrics
            for (part in wrap(text, p, maxText, maxLines)) lines += Line(part, size, bold, color, p.measureText(part), fm.descent - fm.ascent)
        }
        val hasKicker = value.kicker.isNotBlank()
        add(value.kicker, 11f, true, colors.kickerText, 1)
        add(value.title, 15f, true, colors.title, textLines)
        add(value.detail, 12f, false, colors.detail, textLines)
        var textW = 0f
        var textH = 0f
        lines.forEachIndexed { i, line ->
            val pill = hasKicker && i == 0
            textW = max(textW, line.width + if (pill) PILL_PAD_X else 0f)
            textH += line.height + if (pill) 2 * PILL_PAD_Y else 0f
        }
        textH += LINE_GAP * max(0, lines.size - 1)
        val hasSign = value.limit.isNotEmpty() && fit != Fit.NARROW
        val sign = if (hasSign) SIGN else 0f
        val signGap = if (hasSign) SIGN_GAP else 0f
        return Layout(lines, hasKicker, PAD_LEFT + textW + signGap + sign + PAD_RIGHT, max(textH, sign) + 2 * PAD_Y, textH, hasSign)
    }

    private class CardHandler : CustomPopupHandler() {
        override fun onPopupClicked(popupClickInfo: PopupClickInfo?): Boolean {
            main.post { close() } // A tap on the card closes it.
            return true
        }

        override fun onDrawPopup(popupDrawInfo: PopupDrawInfo): com.basarsoft.yolbil.graphics.Bitmap {
            val value = content
            val card = layout
            val place = placement ?: Placement(Side.ABOVE, 0f)
            val d = popupDrawInfo.dpToPX
            if (value == null || card == null) {
                return BitmapUtils.createBitmapFromAndroidBitmap(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
            }
            val reach = value.lift + TAIL // From the marker centre to the card edge.
            val vertical = place.side == Side.ABOVE || place.side == Side.BELOW
            val bw = if (vertical) card.width else card.width + reach
            val bh = if (vertical) card.height + reach else card.height
            // Card origin inside the bitmap, and the tail tip (pointing at the marker) on the card edge.
            val cx = if (place.side == Side.RIGHT) reach else 0f
            val cy = if (place.side == Side.BELOW) reach else 0f
            val bitmap = Bitmap.createBitmap((bw * d).roundToInt().coerceAtLeast(1), (bh * d).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(d, d)
            val colors = Colors(dark, value.accent)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG)

            val rect = RectF(cx, cy, cx + card.width, cy + card.height)
            fill.color = colors.shadow
            canvas.drawRoundRect(RectF(rect.left - 1, rect.top + 1, rect.right + 1, rect.bottom + 3), RADIUS + 1, RADIUS + 1, fill)
            fill.color = colors.card
            canvas.drawRoundRect(rect, RADIUS, RADIUS, fill)

            // Tail: the marker is at the card centre minus the shift along the slide axis.
            val tail = Path()
            when (place.side) {
                Side.ABOVE -> { val x = card.width / 2 - place.shift; tail.moveTo(x - TAIL_HALF, rect.bottom - 1); tail.lineTo(x + TAIL_HALF, rect.bottom - 1); tail.lineTo(x, rect.bottom + TAIL) }
                Side.BELOW -> { val x = card.width / 2 - place.shift; tail.moveTo(x - TAIL_HALF, rect.top + 1); tail.lineTo(x + TAIL_HALF, rect.top + 1); tail.lineTo(x, rect.top - TAIL) }
                Side.RIGHT -> { val y = card.height / 2 - place.shift; tail.moveTo(rect.left + 1, y - TAIL_HALF); tail.lineTo(rect.left + 1, y + TAIL_HALF); tail.lineTo(rect.left - TAIL, y) }
                Side.LEFT -> { val y = card.height / 2 - place.shift; tail.moveTo(rect.right - 1, y - TAIL_HALF); tail.lineTo(rect.right - 1, y + TAIL_HALF); tail.lineTo(rect.right + TAIL, y) }
            }
            tail.close()
            canvas.drawPath(tail, fill)

            // Text column: all lines share one left edge; the kicker tint reaches 8 dp left of its text.
            var y = cy + card.height / 2 - card.textHeight / 2
            card.lines.forEachIndexed { i, line ->
                val p = paint(line.size, line.bold, line.color)
                val baseline = -p.fontMetrics.ascent
                if (card.hasKicker && i == 0) {
                    val pillH = line.height + 2 * PILL_PAD_Y
                    fill.color = colors.kickerFill
                    canvas.drawRoundRect(RectF(cx + PAD_LEFT - PILL_PAD_X, y, cx + PAD_LEFT + line.width + PILL_PAD_X, y + pillH), 6f, 6f, fill)
                    p.color = colors.kickerText
                    canvas.drawText(line.text, cx + PAD_LEFT, y + PILL_PAD_Y + baseline, p)
                    y += pillH + LINE_GAP
                } else {
                    canvas.drawText(line.text, cx + PAD_LEFT, y + baseline, p)
                    y += line.height + LINE_GAP
                }
            }
            if (card.sign) {
                // Speed-limit sign, as on the road: white face in every theme.
                val sx = rect.right - PAD_RIGHT - SIGN / 2
                val sy = rect.centerY()
                fill.color = 0xFFD93025.toInt()
                canvas.drawCircle(sx, sy, SIGN / 2, fill)
                fill.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(sx, sy, SIGN / 2 - 4, fill)
                val p = paint(if (value.limit.length > 2) 13f else 15f, true, 0xFF16263D.toInt())
                val fm = p.fontMetrics
                canvas.drawText(value.limit, sx - p.measureText(value.limit) / 2, sy - (fm.ascent + fm.descent) / 2, p)
            }

            // Attach the tail tip (plus the lift) to the marker: anchor -1..1 over the bitmap.
            val ax: Float
            val ay: Float
            when (place.side) {
                Side.ABOVE -> { ax = (card.width / 2 - place.shift) / bw * 2 - 1; ay = -1f }
                Side.BELOW -> { ax = (card.width / 2 - place.shift) / bw * 2 - 1; ay = 1f }
                Side.RIGHT -> { ax = -1f; ay = 1 - (card.height / 2 - place.shift) / bh * 2 }
                Side.LEFT -> { ax = 1f; ay = 1 - (card.height / 2 - place.shift) / bh * 2 }
            }
            popupDrawInfo.popup?.setAnchorPoint(ax, ay)
            return BitmapUtils.createBitmapFromAndroidBitmap(bitmap)
        }
    }
}
