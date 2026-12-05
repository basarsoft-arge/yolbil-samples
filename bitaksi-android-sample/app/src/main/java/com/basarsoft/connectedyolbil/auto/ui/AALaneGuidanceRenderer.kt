package com.basarsoft.connectedyolbil.auto.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.car.app.model.CarIcon
import androidx.car.app.navigation.model.Lane
import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Step
import androidx.core.graphics.drawable.IconCompat
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayGuidance
import com.basarsoft.connectedyolbil.screens.map.navigation.highlightedLaneDirection
import kotlin.math.cos
import kotlin.math.sin

internal data class AALaneArrow(val direction: String, val recommended: Boolean)

/** Preserve lane positions. A partially understood lane array must never shift the arrows. */
internal fun autoLaneArrows(guidance: GatewayGuidance?): List<List<AALaneArrow>> {
    guidance ?: return emptyList()
    val distance = guidance.distanceToManeuver ?: return emptyList()
    // Keep lanes available while the matching maneuver sign is visible.
    if (!distance.isFinite() || distance < 0 || (distance > 1000 && autoSign(guidance) == null) || guidance.lanes.isEmpty()) return emptyList()
    val known = setOf("straight", "left", "right", "slight_left", "slight_right",
        "sharp_left", "sharp_right", "uturn_left", "uturn_right")
    if (guidance.lanes.any { it.directions.isEmpty() || it.directions.any { d -> d !in known } }) return emptyList()
    val arrows = guidance.lanes.map { lane ->
        val highlightedDirection = guidance.highlightedLaneDirection(lane)
        lane.directions.distinct().map { direction ->
            AALaneArrow(direction, direction == highlightedDirection)
        }
    }
    // Do not present an all-dim strip as actionable lane guidance.
    return arrows.takeIf { lanes -> lanes.any { lane -> lane.any { it.recommended } } }.orEmpty()
}

/** The host uses the image on the main screen and Lane metadata on supported clusters. */
internal class AALaneGuidanceRenderer {
    private var cachedArrows: List<List<AALaneArrow>> = emptyList()
    private var cachedDark = false
    private var cachedIcon: CarIcon? = null

    fun attach(step: Step.Builder, guidance: GatewayGuidance?, dark: Boolean) {
        val lanes = autoLaneArrows(guidance)
        if (lanes.isEmpty()) {
            cachedArrows = emptyList()
            cachedIcon = null
            return
        }
        lanes.forEach { arrows ->
            val lane = Lane.Builder()
            arrows.forEach { lane.addDirection(LaneDirection.create(shape(it.direction), it.recommended)) }
            step.addLane(lane.build())
        }
        if (cachedIcon == null || cachedArrows != lanes || cachedDark != dark) {
            cachedIcon = render(lanes, dark)
            cachedArrows = lanes
            cachedDark = dark
        }
        step.setLanesImage(checkNotNull(cachedIcon))
    }

    private fun shape(direction: String): Int = when (direction) {
        "straight" -> LaneDirection.SHAPE_STRAIGHT
        "left" -> LaneDirection.SHAPE_NORMAL_LEFT
        "right" -> LaneDirection.SHAPE_NORMAL_RIGHT
        "slight_left" -> LaneDirection.SHAPE_SLIGHT_LEFT
        "slight_right" -> LaneDirection.SHAPE_SLIGHT_RIGHT
        "sharp_left" -> LaneDirection.SHAPE_SHARP_LEFT
        "sharp_right" -> LaneDirection.SHAPE_SHARP_RIGHT
        "uturn_left" -> LaneDirection.SHAPE_U_TURN_LEFT
        "uturn_right" -> LaneDirection.SHAPE_U_TURN_RIGHT
        else -> LaneDirection.SHAPE_UNKNOWN
    }

    private fun render(lanes: List<List<AALaneArrow>>, dark: Boolean): CarIcon {
        // A wide transparent strip avoids the host shrinking a lone lane into a square badge.
        val width = (lanes.size * 100).coerceIn(320, 500)
        val bitmap = Bitmap.createBitmap(width * 2, 148, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(2f, 2f)
        val cell = (width.toFloat() / lanes.size).coerceAtMost(100f)
        val left = (width - cell * lanes.size) / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        lanes.forEachIndexed { index, arrows ->
            val save = canvas.save()
            canvas.translate(left + cell * (index + 0.5f), 0f)
            canvas.scale((cell / 88f).coerceAtMost(1f), 1f)
            // Fill the host's 74 dp lane-image height without clipping the arrow tips.
            canvas.scale(1.30f, 1f)
            // Draw the recommended branch last so shared stems retain its emphasis.
            arrows.sortedBy { it.recommended }.forEach { arrow ->
                paint.color = if (arrow.recommended) {
                    if (dark) Color.rgb(105, 195, 255) else Color.rgb(0, 122, 230)
                } else if (dark) Color.rgb(83, 91, 102) else Color.rgb(151, 158, 168)
                paint.strokeWidth = if (arrow.recommended) 11f else 6.5f
                drawArrow(canvas, paint, arrow.direction)
            }
            canvas.restoreToCount(save)
        }
        return CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
    }

    private fun drawArrow(canvas: Canvas, paint: Paint, direction: String) {
        val side = if (direction.endsWith("left") || direction == "left") -1f else 1f
        val path = Path().apply { moveTo(0f, 65f); lineTo(0f, 39f) }
        val x: Float
        val y: Float
        val angle: Double
        when {
            direction == "straight" -> { x = 0f; y = 8f; angle = -Math.PI / 2; path.lineTo(x, y) }
            direction.startsWith("uturn") -> {
                x = side * 20f; y = 39f; angle = Math.PI / 2
                path.lineTo(0f, 27f); path.cubicTo(0f, 9f, x, 9f, x, 27f); path.lineTo(x, y)
            }
            direction.startsWith("sharp") -> {
                x = side * 21f; y = 43f; angle = if (side > 0) Math.PI / 4 else Math.PI * 3 / 4
                path.lineTo(0f, 24f); path.lineTo(x, y)
            }
            direction.startsWith("slight") -> {
                x = side * 20f; y = 16f; angle = if (side > 0) -Math.PI / 4 else -Math.PI * 3 / 4
                path.lineTo(0f, 36f); path.lineTo(x, y)
            }
            else -> {
                x = side * 23f; y = 26f; angle = if (side > 0) 0.0 else Math.PI
                path.quadTo(0f, y, side * 12f, y); path.lineTo(x, y)
            }
        }
        canvas.drawPath(path, paint)
        val head = Path().apply {
            moveTo(x - 13f * cos(angle - 0.65).toFloat(), y - 13f * sin(angle - 0.65).toFloat())
            lineTo(x, y)
            lineTo(x - 13f * cos(angle + 0.65).toFloat(), y - 13f * sin(angle + 0.65).toFloat())
        }
        canvas.drawPath(head, paint)
    }
}
