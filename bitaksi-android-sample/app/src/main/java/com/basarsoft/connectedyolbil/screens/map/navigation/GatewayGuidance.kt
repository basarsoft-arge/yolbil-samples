package com.basarsoft.connectedyolbil.screens.map.navigation

import com.basarsoft.yolbil.navigation.GuidanceManeuver
import com.basarsoft.yolbil.navigation.GuidanceSignVector
import com.basarsoft.yolbil.navigation.NavigationCommand

/** Immutable display data from the SDK. No routing/alert semantics are inferred from road names. */
data class GatewayLane(val directions: List<String>, val valid: Boolean)
data class GatewaySignPart(val text: String, val route: Boolean, val pictogram: String = "")
data class GatewaySign(val colour: String, val exit: String, val lines: List<List<GatewaySignPart>>)

/**
 * Aynı anda gösterilecek maksimum yön tabelası sayısı (telefon ve Android Auto).
 *  Gelen sıralamaya göre ilk N tabela gösterilir.
 */
const val MAX_VISIBLE_SIGNBOARDS = 2

fun List<GatewaySign>.visibleSignboards(): List<GatewaySign> = take(MAX_VISIBLE_SIGNBOARDS)
data class GatewayRoadAlert(val code: Int, val category: Int, val title: String, val distance: Double) {
    /** The server name, or [fallback] (the app's localized "road alert") when it sent none. */
    fun displayTitle(fallback: String) = title.ifBlank { fallback }
}
data class GatewayGuidance(
    val instruction: String,
    val modifier: String,
    val signs: List<GatewaySign>,
    val lanes: List<GatewayLane>,
    val laneCount: Int?,
    val alerts: List<GatewayRoadAlert>,
    val currentRoadName: String = "",
    val signDistance: Double? = null,
    val passedSign: Boolean = false,
    val maneuverCommand: String = "",
    val distanceToManeuver: Double? = null,
    val laneArrow: Int? = null,
    val nextRoadName: String = ""
) {
    companion object {
        /** Read typed SDK data; legacy commands never enter the Gateway presentation path. */
        fun fromCommand(command: NavigationCommand): GatewayGuidance? {
            if (!command.hasGuidance()) return null
            val root = command.getGuidance()
            val maneuver = command.getManeuver()
            if (!root.isAvailable() || !maneuver.isAvailable()) return null
            val maneuverSigns = readSigns(command.getSigns())
            val maneuverDistance = root.getDistanceToManeuver()
                .takeIf { root.hasDistanceToManeuver() && it.isFinite() && it >= 0 }
            // Only the active maneuver may supply the navigation sign panel.
            // Upcoming passed-sign events must not replace intervening maneuver instructions.
            val signs = maneuverSigns
            val signDistance = maneuverDistance
            val laneInfo = command.getLanes()
            val laneArrow = laneInfo.getArrow().takeIf { laneInfo.hasArrow() }
            val laneArray = laneInfo.getLanes()
            val lanes = (0 until laneArray.size().toInt()).map { index ->
                val lane = laneArray.get(index)
                // Preserve even invalid entries so the lane renderer cannot shift positions.
                if (!lane.isAvailable()) GatewayLane(emptyList(), false) else {
                    val directions = lane.getDirections()
                    GatewayLane((0 until directions.size().toInt()).map { directions.get(it) },
                        lane.hasValid() && lane.getValid())
                }
            }
            val segment = root.getSegment()
            val laneCount = segment.getLaneCount().takeIf { segment.hasLaneCount() && it > 0 }
            val alertArray = command.getAlerts()
            val alerts = (0 until alertArray.size().toInt()).mapNotNull { index ->
                val item = alertArray.get(index)
                if (!item.isAvailable() || !item.hasRemainingDistance() || !item.hasCode()) return@mapNotNull null
                // Manifest categories: 0 information, 1 danger, 2 prohibition, 4 control.
                // Keep every category (including future ones); absence is not category 0.
                if (!item.hasCategory()) return@mapNotNull null
                val distance = item.getRemainingDistance()
                val code = item.getCode()
                if (!distance.isFinite() || distance < 0 || distance >= 1000 || code < 0) return@mapNotNull null
                GatewayRoadAlert(code, item.getCategory(), if (item.hasName()) item.getName() else "", distance)
            }.sortedBy { it.distance }
            return GatewayGuidance(root.getCommand(), maneuver.getModifier(), signs, lanes, laneCount, alerts,
                segment.getName(), signDistance, false, activeManeuverCommand(maneuver),
                maneuverDistance, laneArrow, ontoRoadName(maneuver))
        }

        private fun ontoRoadName(maneuver: GuidanceManeuver): String =
            maneuver.getOntoName().trim().ifBlank { maneuver.getOnto().getRef().trim() }

        // Read the active manifest step, not the transient announcement command vector.
        private fun activeManeuverCommand(maneuver: GuidanceManeuver): String {
            val modifier = maneuver.getModifier()
            val exit = maneuver.getExit()
            val ordinals = listOf("FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH", "SIXTH",
                "SEVENTH", "EIGHTH", "NINTH", "TENTH", "ELEVENTH", "TWELFTH")
            if (modifier == "roundabout" && exit in 1..12)
                return "TURN_COMMAND_TAKE_${ordinals[exit - 1]}_EXIT_ON_ROUNDABOUT"
            val codes = maneuver.getCommands()
            for (index in 0 until codes.size().toInt()) {
                val command = when (codes.get(index)) {
                68 -> "TURN_COMMAND_TURN_SLIGHT_RIGHT"
                69 -> "TURN_COMMAND_TURN_SLIGHT_LEFT"
                70 -> "TURN_COMMAND_WALK_DIRECTION"
                71 -> "TURN_COMMAND_CONTINUE_NAMED_ROAD"
                72 -> "TURN_COMMAND_CROSS_WALK"
                73 -> "TURN_COMMAND_TAKE_STAIRS"
                74 -> "TURN_COMMAND_TAKE_PEDESTRIAN_OVERPASS"
                75 -> "TURN_COMMAND_TAKE_PEDESTRIAN_UNDERPASS"
                76 -> "TURN_COMMAND_WALK_THROUGH_PARK"
                77 -> "TURN_COMMAND_BOARD_FERRY"
                78 -> "TURN_COMMAND_LEAVE_FERRY"
                79 -> "TURN_COMMAND_DESTINATION_RIGHT"
                80 -> "TURN_COMMAND_DESTINATION_LEFT"
                81 -> "TURN_COMMAND_CONTINUE_ONTO"
                63 -> "TURN_COMMAND_WAYPOINT_ARRIVAL"
                64 -> "TURN_COMMAND_ROUNDABOUT_EXIT"
                65 -> "TURN_COMMAND_ENTER_SERVICE_AREA"
                66 -> "TURN_COMMAND_ENTER_MOTORWAY"
                67 -> "TURN_COMMAND_LEAVE_MOTORWAY"
                1 -> "TURN_COMMAND_TURN_RIGHT_SHARP"
                2 -> "TURN_COMMAND_TURN_FAR_RIGHT"
                3 -> "TURN_COMMAND_TURN_RIGHT"
                4 -> "TURN_COMMAND_STAY_RIGHT"
                5 -> "TURN_COMMAND_CONTINUE_RIGHT"
                7 -> "TURN_COMMAND_TURN_SECOND_RIGHT"
                8 -> "TURN_COMMAND_TURN_THIRD_RIGHT"
                9 -> "TURN_COMMAND_TURN_RIGHT_AT_THE_END_OF_ROAD"
                10 -> "TURN_COMMAND_TURN_LEFT_SHARP"
                11 -> "TURN_COMMAND_TURN_FAR_LEFT"
                12 -> "TURN_COMMAND_TURN_LEFT"
                13 -> "TURN_COMMAND_STAY_LEFT"
                14 -> "TURN_COMMAND_CONTINUE_LEFT"
                16 -> "TURN_COMMAND_TURN_SECOND_LEFT"
                17 -> "TURN_COMMAND_TURN_THIRD_LEFT"
                18 -> "TURN_COMMAND_TURN_LEFT_AT_THE_END_OF_ROAD"
                19 -> "TURN_COMMAND_CONTINUE_MIDDLE"
                21 -> "TURN_COMMAND_WILL_REACH_YOUR_DESTINATION"
                22 -> "TURN_COMMAND_REACHED_YOUR_DESTINATION"
                24 -> "TURN_COMMAND_TAKE_FIRST_EXIT_ON_ROUNDABOUT"
                25 -> "TURN_COMMAND_TAKE_SECOND_EXIT_ON_ROUNDABOUT"
                26 -> "TURN_COMMAND_TAKE_THIRD_EXIT_ON_ROUNDABOUT"
                27 -> "TURN_COMMAND_TAKE_FOURTH_EXIT_ON_ROUNDABOUT"
                28 -> "TURN_COMMAND_TAKE_FIFTH_EXIT_ON_ROUNDABOUT"
                29 -> "TURN_COMMAND_TAKE_SIXTH_EXIT_ON_ROUNDABOUT"
                30 -> "TURN_COMMAND_TAKE_SEVENTH_EXIT_ON_ROUNDABOUT"
                31 -> "TURN_COMMAND_TAKE_EIGHTH_EXIT_ON_ROUNDABOUT"
                32 -> "TURN_COMMAND_TAKE_NINTH_EXIT_ON_ROUNDABOUT"
                33 -> "TURN_COMMAND_TAKE_TENTH_EXIT_ON_ROUNDABOUT"
                34 -> "TURN_COMMAND_TAKE_ELEVENTH_EXIT_ON_ROUNDABOUT"
                35 -> "TURN_COMMAND_TAKE_TWELFTH_EXIT_ON_ROUNDABOUT"
                36 -> "TURN_COMMAND_UTURN"
                39 -> "TURN_COMMAND_SERVICE_ROAD"
                40 -> "TURN_COMMAND_UNDERPASS"
                41 -> "TURN_COMMAND_OVERPASS"
                42 -> "TURN_COMMAND_TURN_RIGHT_ONTO_ACCOMODATION"
                43 -> "TURN_COMMAND_TURN_LEFT_ONTO_ACCOMODATION"
                44 -> "TURN_COMMAND_ABOUT_THE_ENTER_TUNNEL"
                45 -> "TURN_COMMAND_IN_TUNNEL"
                46 -> "TURN_COMMAND_AFTER_TUNNEL"
                48 -> "TURN_COMMAND_GO_STRAIGHT"
                50 -> "TURN_COMMAND_PEDESTRIAN_ROAD"
                51 -> "TURN_COMMAND_TURN_1_OCLOCK"
                52 -> "TURN_COMMAND_TURN_2_OCLOCK"
                53 -> "TURN_COMMAND_TURN_3_OCLOCK"
                54 -> "TURN_COMMAND_TURN_4_OCLOCK"
                55 -> "TURN_COMMAND_TURN_5_OCLOCK"
                56 -> "TURN_COMMAND_TURN_6_OCLOCK"
                57 -> "TURN_COMMAND_TURN_7_OCLOCK"
                58 -> "TURN_COMMAND_TURN_8_OCLOCK"
                59 -> "TURN_COMMAND_TURN_9_OCLOCK"
                60 -> "TURN_COMMAND_TURN_10_OCLOCK"
                61 -> "TURN_COMMAND_TURN_11_OCLOCK"
                62 -> "TURN_COMMAND_TURN_12_OCLOCK"
                    else -> ""
                }
                if (command.isNotEmpty() && command != "TURN_COMMAND_ROUNDABOUT_EXIT" &&
                    command != "TURN_COMMAND_WALK_DIRECTION") return command
            }
            return when (modifier) {
                "right" -> "TURN_COMMAND_TURN_RIGHT"
                "left" -> "TURN_COMMAND_TURN_LEFT"
                "slight_right" -> "TURN_COMMAND_TURN_SLIGHT_RIGHT"
                "slight_left" -> "TURN_COMMAND_TURN_SLIGHT_LEFT"
                "sharp_right" -> "TURN_COMMAND_TURN_RIGHT_SHARP"
                "sharp_left" -> "TURN_COMMAND_TURN_LEFT_SHARP"
                "uturn", "uturn_left", "uturn_right" -> "TURN_COMMAND_UTURN"
                "straight" -> "TURN_COMMAND_GO_STRAIGHT"
                "roundabout" -> "TURN_COMMAND_ROUNDABOUT_EXIT"
                "arrive" -> "TURN_COMMAND_WILL_REACH_YOUR_DESTINATION"
                else -> ""
            }
        }

        private fun readSigns(array: GuidanceSignVector): List<GatewaySign> =
            (0 until array.size().toInt()).mapNotNull { index ->
                val sign = array.get(index)
                if (!sign.isAvailable()) return@mapNotNull null
                // SDK flattens groups in source order; keep elements for icons and road badges.
                val rows = sign.getLines()
                val lines = (0 until rows.size().toInt()).mapNotNull { rowIndex ->
                    val elements = rows.get(rowIndex).getElements()
                    val parts = (0 until elements.size().toInt()).mapNotNull { partIndex ->
                        val part = elements.get(partIndex)
                        val type = part.getType()
                        val text = when (type) {
                            "route" -> part.getRef().ifBlank { part.getRaw() }
                            "destination" -> part.getText()
                            else -> ""
                        }
                        val pictogram = part.getName()
                        if (type == "pictogram" && pictogram in setOf("airport", "bus_station", "ferry", "hospital", "industrial_area"))
                            GatewaySignPart("", false, pictogram)
                        else text.takeIf { it.isNotBlank() }?.let { GatewaySignPart(it, type == "route") }
                    }
                    parts.takeIf { it.isNotEmpty() }
                }.ifEmpty {
                    sign.getRaw().takeIf { it.isNotBlank() }?.let { listOf(listOf(GatewaySignPart(it, false))) } ?: emptyList()
                }
                if (lines.isEmpty()) null else GatewaySign(
                    gatewaySignColour(sign.getColour(), sign.getColourCode().takeIf { sign.hasColourCode() }),
                    sign.getExit(), lines)
            }
    }
}

/** Exactly one panel; nearby turns stay visible even when a camera is on the same junction. */
enum class GatewayPanel { MANEUVER, SIGN }
fun GatewayGuidance.selectPanel(distanceToManeuver: Double?): GatewayPanel {
    if (distanceToManeuver == null || !distanceToManeuver.isFinite() || distanceToManeuver < 0) return GatewayPanel.MANEUVER
    if ((signDistance ?: distanceToManeuver) <= 1500 && signs.isNotEmpty()) return GatewayPanel.SIGN
    return GatewayPanel.MANEUVER
}

/** Lanes are an attached footer, never an independent panel or an alert overlay. */
fun GatewayGuidance.showLaneStrip(panel: GatewayPanel, distanceToManeuver: Double?): Boolean {
    val distance = distanceToManeuver?.takeIf { it.isFinite() && it >= 0 } ?: return false
    // Maneuver lanes must not be attached to an unrelated straight-through sign farther along this step.
    return !(panel == GatewayPanel.SIGN && passedSign) &&
        lanes.isNotEmpty() && (panel == GatewayPanel.SIGN || distance <= 1000)
}

/** Ten-metre display steps; no distance label at zero. */
fun gatewayAlertDistance(metres: Double): String {
    if (!metres.isFinite() || metres <= 0) return ""
    val rounded = (metres / 10).toLong() * 10
    return if (rounded == 0L) "" else "$rounded m"
}

/** Lane order is retained; incomplete lane arrays cannot establish left/right position. */
fun GatewayGuidance.laneInstruction(): String {
    val active = lanes.indices.filter { lanes[it].valid }
    if (active.isEmpty()) return "Şerit yönleri"
    val generic = if (active.size == 1) "Mavi işaretli şeridi kullan" else "Mavi işaretli şeritleri kullan"
    if (laneCount != null && laneCount != lanes.size) return generic
    if (active.size == lanes.size) return if (lanes.size == 1) "Bu şeridi takip et" else "Bu şeritlerin hepsini kullanabilirsin"
    val contiguous = active.last() - active.first() + 1 == active.size
    if (!contiguous) return generic
    return when {
        active.first() == 0 -> if (active.size == 1) "Sol şeridi kullan" else "Soldaki ${active.size} şeridi kullan"
        active.last() == lanes.lastIndex -> if (active.size == 1) "Sağ şeridi kullan" else "Sağdaki ${active.size} şeridi kullan"
        else -> if (active.size == 1) "Ortadaki şeridi kullan" else "Ortadaki ${active.size} şeridi kullan"
    }
}

/** Use a supplied branch only. Ambiguous same-side branches remain unselected. */
fun GatewayGuidance.highlightedLaneDirection(lane: GatewayLane): String? {
    if (!lane.valid) return null
    // The lane-specific movement is authoritative, including at roundabouts where
    // the maneuver modifier describes the junction rather than an arrow direction.
    if (laneArrow != null) {
        val directions = when (laneArrow) {
            1 -> setOf("straight")
            2 -> setOf("slight_right")
            4 -> setOf("right")
            8 -> setOf("sharp_right")
            16 -> setOf("uturn_left")
            32 -> setOf("sharp_left")
            64 -> setOf("left")
            128 -> setOf("slight_left")
            else -> emptySet()
        }
        return lane.directions.distinct().filter { it in directions }.singleOrNull()
    }
    if (modifier in lane.directions) return modifier
    // A valid lane with one same-side branch can use a different turn-angle label.
    // U-turns, straight and unknown modifiers must never be inferred from a side.
    val sameSide = when (modifier) {
        "left", "slight_left", "sharp_left" -> setOf("left", "slight_left", "sharp_left")
        "right", "slight_right", "sharp_right" -> setOf("right", "slight_right", "sharp_right")
        else -> return null
    }
    return lane.directions.distinct().filter { it in sameSide }.singleOrNull()
}

/** Service palette codes are categorical, never Android ARGB values. */
internal fun gatewaySignColour(name: String, code: Int?): String = when (code) {
    1 -> "green"
    2 -> "blue"
    3 -> "red"
    4 -> "brown"
    6 -> "white"
    8 -> "orange"
    else -> name.trim().lowercase(java.util.Locale.ROOT)
}
