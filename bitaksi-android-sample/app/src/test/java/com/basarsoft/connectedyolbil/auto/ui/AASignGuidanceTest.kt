package com.basarsoft.connectedyolbil.auto.ui

import com.basarsoft.connectedyolbil.screens.map.navigation.*
import org.junit.Assert.*
import org.junit.Test

class AASignGuidanceTest {
    private val sign = GatewaySign("green", "12", listOf(listOf(GatewaySignPart("İstanbul", false))))
    private fun guidance() = GatewayGuidance("", "right", listOf(sign),
        listOf(GatewayLane(listOf("right"), true)), 1, emptyList(),
        distanceToManeuver = 1500.0, laneArrow = 4)
    @Test fun signAndLanesAppearTogetherAtBoundary() {
        assertEquals(sign, autoSign(guidance()))
        assertTrue(autoLaneArrows(guidance()).flatten().any { it.recommended })
    }
    @Test fun outsideBoundaryDoesNotShowSignOrLanes() {
        val data = guidance().copy(distanceToManeuver = 1500.1)
        assertNull(autoSign(data))
        assertTrue(autoLaneArrows(data).isEmpty())
    }
    @Test fun unrelatedPassedSignIsNotAttachedToTurn() {
        assertNull(autoSign(guidance().copy(passedSign = true)))
        assertTrue(autoLaneArrows(guidance().copy(passedSign = true)).isEmpty())
    }
    @Test fun missingOrInvalidSnapshotClearsSign() {
        assertNull(autoSign(null))
        assertNull(autoSign(guidance().copy(signs = emptyList())))
        for (distance in listOf(null, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertNull(autoSign(guidance().copy(distanceToManeuver = distance)))
        }
    }
    @Test fun signDoesNotInventLanesWhenNoneAreRecommended() {
        val data = guidance().copy(lanes = listOf(GatewayLane(listOf("right"), false)))
        assertEquals(sign, autoSign(data))
        assertTrue(autoLaneArrows(data).isEmpty())
    }
}
