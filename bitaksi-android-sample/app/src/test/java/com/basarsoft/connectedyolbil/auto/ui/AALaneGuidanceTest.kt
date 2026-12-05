package com.basarsoft.connectedyolbil.auto.ui

import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayGuidance
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayLane
import org.junit.Assert.*
import org.junit.Test

class AALaneGuidanceTest {
    private fun guidance(distance: Double? = 600.0) = GatewayGuidance(
        instruction = "", modifier = "slight_right", signs = emptyList(),
        lanes = listOf(GatewayLane(listOf("straight"), false),
            GatewayLane(listOf("straight", "slight_right"), true)),
        laneCount = 2, alerts = emptyList(), distanceToManeuver = distance)

    @Test fun preservesLaneOrderAndHighlightsOnlyTheRouteBranch() {
        val lanes = autoLaneArrows(guidance())
        assertEquals(listOf(AALaneArrow("straight", false)), lanes[0])
        assertEquals(listOf(AALaneArrow("straight", false), AALaneArrow("slight_right", true)), lanes[1])
    }
    @Test fun respectsDistanceBoundaryAndRejectsMissingDistance() {
        listOf(null, Double.NaN, Double.POSITIVE_INFINITY, -1.0, 1000.1).forEach {
            assertTrue(autoLaneArrows(guidance(it)).isEmpty())
        }
        assertFalse(autoLaneArrows(guidance(1000.0)).isEmpty())
        assertFalse(autoLaneArrows(guidance(0.0)).isEmpty())
    }
    @Test fun unknownLaneDoesNotShiftOtherLanes() {
        val bad = guidance().copy(lanes = listOf(GatewayLane(listOf("unknown"), false)) + guidance().lanes)
        assertTrue(autoLaneArrows(bad).isEmpty())
        assertTrue(autoLaneArrows(bad.copy(lanes = listOf(GatewayLane(emptyList(), false)))).isEmpty())
    }
    @Test fun missingSnapshotClearsLanes() { assertTrue(autoLaneArrows(null).isEmpty()) }
    @Test fun doesNotGuessBranchWhenModifierDoesNotMatch() {
        assertTrue(autoLaneArrows(guidance().copy(modifier = "roundabout")).isEmpty())
    }
    @Test fun invalidLaneIsNeverRecommended() {
        val data = guidance().copy(lanes = listOf(GatewayLane(listOf("slight_right"), false)))
        assertTrue(autoLaneArrows(data).isEmpty())
    }
    @Test fun supportsExplicitUTurnAndSharpDirections() {
        for (direction in listOf("uturn_left", "uturn_right", "sharp_left", "sharp_right")) {
            val data = guidance().copy(modifier = direction, lanes = listOf(GatewayLane(listOf(direction), true)))
            assertEquals(AALaneArrow(direction, true), autoLaneArrows(data).single().single())
        }
    }
    @Test fun uniqueSameSideBranchUsesSharedPhoneSelection() {
        val data = guidance().copy(lanes = listOf(GatewayLane(listOf("straight", "right"), true)))
        assertEquals(listOf(AALaneArrow("straight", false), AALaneArrow("right", true)), autoLaneArrows(data).single())
    }
    @Test fun ambiguousSameSideBranchesHideLanePanel() {
        val data = guidance().copy(lanes = listOf(GatewayLane(listOf("right", "sharp_right"), true)))
        assertTrue(autoLaneArrows(data).isEmpty())
    }
    @Test fun exactBranchWinsOverOtherSameSideBranches() {
        val data = guidance().copy(lanes = listOf(GatewayLane(listOf("right", "slight_right"), true)))
        assertEquals(listOf(AALaneArrow("right", false), AALaneArrow("slight_right", true)), autoLaneArrows(data).single())
    }
    @Test fun oppositeSideAndUTurnNeverSubstituteForTurn() {
        for (direction in listOf("left", "uturn_right", "straight")) {
            val data = guidance().copy(lanes = listOf(GatewayLane(listOf(direction), true)))
            assertTrue(autoLaneArrows(data).isEmpty())
        }
    }
    @Test fun roundaboutUsesServiceLaneArrow() {
        val data = guidance().copy(modifier = "roundabout", laneArrow = 2)
        assertEquals(listOf(AALaneArrow("straight", false), AALaneArrow("slight_right", true)), autoLaneArrows(data)[1])
    }
    @Test fun laneArrowTakesPriorityOverManeuverModifier() {
        val data = guidance().copy(laneArrow = 1)
        assertEquals(listOf(AALaneArrow("straight", true), AALaneArrow("slight_right", false)), autoLaneArrows(data)[1])
        assertFalse(autoLaneArrows(data)[0].single().recommended)
    }
    @Test fun unknownOrConflictingExplicitLaneArrowDoesNotGuess() {
        for (arrow in listOf(0, 3, 4096, 64)) {
            assertTrue(autoLaneArrows(guidance().copy(laneArrow = arrow)).isEmpty())
        }
    }
}
