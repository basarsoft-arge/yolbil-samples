package com.basarsoft.connectedyolbil.screens.map.navigation

import com.basarsoft.yolbil.core.IntVector
import com.basarsoft.yolbil.core.StringVector
import com.basarsoft.yolbil.navigation.*
import org.junit.Assert.*
import org.junit.Test

/** Fake typed SDK values exercise presentation without loading native Android libraries. */
class GatewayTypedGuidanceTest {
    @Test fun bmsNeverReadsGatewayFields() {
        val command = object : NavigationCommand(0, false) {
            override fun hasGuidance() = false
            override fun getGuidance(): GuidanceData = error("Legacy route must not read Gateway data")
        }
        assertNull(GatewayGuidance.fromCommand(command))
    }

    @Test fun typedSignKeepsRowsAndAirportPictogram() {
        val data = GatewayGuidance.fromCommand(command(signs = listOf(sign())))!!
        assertEquals("green", data.signs.single().colour)
        assertEquals("K3", data.signs.single().exit)
        assertEquals(listOf(GatewaySignPart("Havalimanı", false), GatewaySignPart("", false, "airport")), data.signs.single().lines[0])
        assertEquals(GatewaySignPart("O20", true), data.signs.single().lines[1].single())
        assertEquals("Current road", data.currentRoadName)
        assertEquals("Next road", data.nextRoadName)
        assertEquals("TURN_COMMAND_TURN_SLIGHT_RIGHT", data.maneuverCommand)
    }

    @Test fun nearerUpcomingSignDoesNotReplaceActiveSignOrItsLanes() {
        val data = GatewayGuidance.fromCommand(command(
            distance = 600.0, signs = listOf(sign()), lanes = listOf(lane(true)), passedDistance = 80.0
        ))!!
        assertFalse(data.passedSign)
        assertEquals(600.0, data.signDistance!!, 0.0)
        assertTrue(data.showLaneStrip(GatewayPanel.SIGN, data.distanceToManeuver))
    }

    @Test fun alertDistanceIsRemainingOnlyAndBelowOneKilometre() {
        val data = GatewayGuidance.fromCommand(command(alerts = listOf(
            alert(500.0), alert(0.0), alert(null), alert(1000.0), alert(-1.0), alert(Double.NaN)
        )))!!
        assertEquals(listOf(0.0, 500.0), data.alerts.map { it.distance })
        assertEquals("", gatewayAlertDistance(data.alerts.first().distance))
    }

    @Test fun everyManifestCategoryReachesPhoneAndAutoGuidance() {
        val data = GatewayGuidance.fromCommand(command(alerts = listOf(
            alert(10.0, category = 0), alert(20.0, category = 1),
            alert(30.0, category = 2), alert(40.0, code = 152, category = 4),
            alert(50.0, category = 9)
        )))!!
        assertEquals(listOf(0, 1, 2, 4, 9), data.alerts.map { it.category })
        assertEquals(152, data.alerts[3].code)
    }

    @Test fun unverifiedAlertCodesUseServerName() {
        for (code in listOf(152, 177, 20)) {
            assertEquals("Sunucudaki ad", GatewayRoadAlert(code, 0, "Sunucudaki ad", 25.0).displayTitle("Yol uyarısı"))
            assertEquals("Yol uyarısı", GatewayRoadAlert(code, 0, "", 25.0).displayTitle("Yol uyarısı"))
        }
    }

    @Test fun repeatedAlertCodeKeepsEveryEventAndNextSnapshotReplacesThem() {
        val first = GatewayGuidance.fromCommand(command(alerts = listOf(alert(20.0), alert(80.0))))!!
        assertEquals(listOf(20.0, 80.0), first.alerts.map { it.distance })
        val next = GatewayGuidance.fromCommand(command(alerts = listOf(alert(10.0))))!!
        assertEquals(listOf(10.0), next.alerts.map { it.distance })
        assertTrue(GatewayGuidance.fromCommand(command())!!.alerts.isEmpty())
    }

    @Test fun missingAlertFieldsAreNotTreatedAsZero() {
        val data = GatewayGuidance.fromCommand(command(alerts = listOf(
            alert(10.0, code = null), alert(20.0, category = null),
            alert(30.0, code = 0, category = 0, name = null)
        )))!!
        assertEquals(1, data.alerts.size)
        assertEquals(0, data.alerts.single().code)
        assertEquals(0, data.alerts.single().category)
        assertEquals("Yol uyarısı", data.alerts.single().displayTitle("Yol uyarısı"))
    }

    @Test fun invalidLaneKeepsItsPositionAndIsNotRecommended() {
        val data = GatewayGuidance.fromCommand(command(lanes = listOf(lane(false), lane(false, false), lane(true))))!!
        assertEquals(3, data.lanes.size)
        assertTrue(data.lanes[1].directions.isEmpty())
        assertFalse(data.lanes[1].valid)
        assertNull(data.highlightedLaneDirection(data.lanes[0]))
        assertEquals("slight_right", data.highlightedLaneDirection(data.lanes[2]))
    }

    @Test fun zeroDistanceIsPresentButMissingDistanceIsNotZero() {
        assertEquals(0.0, GatewayGuidance.fromCommand(command(distance = 0.0))!!.distanceToManeuver!!, 0.0)
        assertNull(GatewayGuidance.fromCommand(command(distance = null))!!.distanceToManeuver)
    }

    @Test fun nextCommandDoesNotReuseOldPanels() {
        assertFalse(GatewayGuidance.fromCommand(command(signs = listOf(sign())))!!.signs.isEmpty())
        val next = GatewayGuidance.fromCommand(command())!!
        assertTrue(next.signs.isEmpty())
        assertTrue(next.alerts.isEmpty())
        assertTrue(next.lanes.isEmpty())
    }

    @Test fun maneuverDistanceRetainsSignAndLaneThresholds() {
        val visible = GatewayGuidance.fromCommand(command(distance = 1500.0, signs = listOf(sign()), lanes = listOf(lane(true))))!!
        assertEquals(GatewayPanel.SIGN, visible.selectPanel(visible.distanceToManeuver))
        assertTrue(visible.showLaneStrip(GatewayPanel.SIGN, visible.distanceToManeuver))
        val far = visible.copy(distanceToManeuver = 1500.1, signDistance = 1500.1)
        assertEquals(GatewayPanel.MANEUVER, far.selectPanel(far.distanceToManeuver))
        assertFalse(far.showLaneStrip(GatewayPanel.MANEUVER, far.distanceToManeuver))
    }

    @Test fun activeTurnChangesWithCommandWithoutRetainingPreviousDirection() {
        val right = GatewayGuidance.fromCommand(command(modifier = "right", code = 3, laneArrow = 4))!!
        val left = GatewayGuidance.fromCommand(command(modifier = "left", code = 12, laneArrow = 64))!!
        assertEquals("right", right.modifier)
        assertEquals("TURN_COMMAND_TURN_RIGHT", right.maneuverCommand)
        assertEquals(4, right.laneArrow)
        assertEquals("left", left.modifier)
        assertEquals("TURN_COMMAND_TURN_LEFT", left.maneuverCommand)
        assertEquals(64, left.laneArrow)
    }

    @Test fun multipleActiveSignsKeepTheirOrder() {
        val data = GatewayGuidance.fromCommand(command(signs = listOf(sign(), sign(), sign())))!!
        assertEquals(3, data.signs.size)
        assertTrue(data.signs.all { it.exit == "K3" && it.lines.size == 2 })
    }

    @Test fun fartherPassedSignCannotReplaceInterveningTurn() {
        val data = GatewayGuidance.fromCommand(command(distance = 100.0, passedDistance = 1000.0))!!
        assertTrue(data.signs.isEmpty())
        assertEquals(GatewayPanel.MANEUVER, data.selectPanel(data.distanceToManeuver))
    }

    @Test fun passedOnlySignIsCurrentlyOmittedEvenBeforeNextTurn() {
        val data = GatewayGuidance.fromCommand(command(distance = 600.0, passedDistance = 80.0))!!
        assertTrue(data.signs.isEmpty())
        assertEquals(GatewayPanel.MANEUVER, data.selectPanel(data.distanceToManeuver))
    }

    private fun command(
        distance: Double? = 600.0, signs: List<GuidanceSign> = emptyList(),
        lanes: List<GuidanceLane> = emptyList(), alerts: List<GuidanceAlert> = emptyList(),
        passedDistance: Double? = null, modifier: String = "slight_right",
        code: Int = 68, laneArrow: Int = 2
    ): NavigationCommand {
        val road = object : GuidanceRoad(0, false) {
            override fun getName() = "Current road"
            override fun getLaneCount() = lanes.size
            override fun hasLaneCount() = lanes.isNotEmpty()
        }
        val maneuver = object : GuidanceManeuver(0, false) {
            override fun isAvailable() = true
            override fun getModifier() = modifier
            override fun getExit() = 0
            override fun getOntoName() = "Next road"
            override fun getCommands() = object : IntVector(0, false) {
                override fun size() = 1L
                override fun get(index: Int) = code
            }
        }
        return object : NavigationCommand(0, false) {
            override fun hasGuidance() = true
            override fun getGuidance() = object : GuidanceData(0, false) {
                override fun isAvailable() = true
                override fun getDistanceToManeuver() = distance ?: 0.0
                override fun hasDistanceToManeuver() = distance != null
                override fun getSegment() = road
                override fun getCommand() = "Hafif sağa dönün"
            }
            override fun getManeuver() = maneuver
            override fun getSigns() = signVector(signs)
            override fun getLanes() = object : GuidanceLanes(0, false) {
                override fun getArrow() = laneArrow
                override fun hasArrow() = true
                override fun getLanes() = object : GuidanceLaneVector(0, false) {
                    override fun size() = lanes.size.toLong()
                    override fun get(index: Int) = lanes[index]
                }
            }
            override fun getAlerts() = object : GuidanceAlertVector(0, false) {
                override fun size() = alerts.size.toLong()
                override fun get(index: Int) = alerts[index]
            }
            override fun getPassedSigns() = object : GuidancePassedSignVector(0, false) {
                override fun size() = if (passedDistance == null) 0L else 1L
                override fun get(index: Int) = object : GuidancePassedSign(0, false) {
                    override fun isAvailable() = true
                    override fun hasRemainingDistance() = true
                    override fun getRemainingDistance() = passedDistance!!
                    override fun getSigns() = signVector(listOf(sign()))
                }
            }
        }
    }

    private fun lane(valid: Boolean, available: Boolean = true) = object : GuidanceLane(0, false) {
        override fun isAvailable() = available
        override fun hasValid() = true
        override fun getValid() = valid
        override fun getDirections() = object : StringVector(0, false) {
            override fun size() = 2L
            override fun get(index: Int) = listOf("straight", "slight_right")[index]
        }
    }

    private fun alert(distance: Double?, code: Int? = 152, category: Int? = 0, name: String? = "Bilgi") = object : GuidanceAlert(0, false) {
        override fun isAvailable() = true
        override fun hasRemainingDistance() = distance != null
        override fun getRemainingDistance() = distance ?: 0.0
        override fun hasCode() = code != null
        override fun getCode() = code ?: error("Missing code must not be read")
        override fun hasCategory() = category != null
        override fun getCategory() = category ?: error("Missing category must not be read")
        override fun hasName() = name != null
        override fun getName() = name ?: error("Missing name must not be read")
        override fun getDistance(): Double = error("Never use segment offset as remaining distance")
    }

    private fun signVector(signs: List<GuidanceSign>) = object : GuidanceSignVector(0, false) {
        override fun size() = signs.size.toLong()
        override fun get(index: Int) = signs[index]
    }

    private fun sign(): GuidanceSign {
        fun part(type: String, text: String = "", ref: String = "", name: String = "") = object : GuidanceSignElement(0, false) {
            override fun getType() = type
            override fun getText() = text
            override fun getRef() = ref
            override fun getName() = name
            override fun getRaw() = ""
        }
        val rows = listOf(listOf(part("destination", text = "Havalimanı"), part("pictogram", name = "airport")), listOf(part("route", ref = "O20")))
        return object : GuidanceSign(0, false) {
            override fun isAvailable() = true
            override fun getColour() = "green"
            override fun hasColourCode() = false
            override fun getColourCode() = 0
            override fun getExit() = "K3"
            override fun getRaw() = "unused fallback"
            override fun getLines() = getGroups().get(0).getLines()
            override fun getGroups() = object : GuidanceSignGroupVector(0, false) {
                override fun size() = 1L
                override fun get(index: Int) = object : GuidanceSignGroup(0, false) {
                    override fun getLines() = object : GuidanceSignLineVector(0, false) {
                        override fun size() = rows.size.toLong()
                        override fun get(index: Int) = object : GuidanceSignLine(0, false) {
                            override fun getElements() = object : GuidanceSignElementVector(0, false) {
                                override fun size() = rows[index].size.toLong()
                                override fun get(i: Int) = rows[index][i]
                            }
                        }
                    }
                }
            }
        }
    }
}
