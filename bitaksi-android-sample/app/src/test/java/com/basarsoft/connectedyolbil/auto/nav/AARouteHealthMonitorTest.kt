package com.basarsoft.connectedyolbil.auto.nav

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AARouteHealthMonitorTest {
    @Test fun reportsOnlyPersistentAbnormalityAfterTransitionGrace() {
        val monitor = AARouteHealthMonitor()
        monitor.reset(0)
        assertFalse(monitor.observe(1, "layer_detached"))
        assertFalse(monitor.observe(10_000, "layer_detached"))
        assertFalse(monitor.observe(20_000, "layer_detached"))
        assertTrue(monitor.observe(30_000, "layer_detached"))
        assertFalse(monitor.observe(40_000, "layer_detached"))
    }

    @Test fun unreadableOrHealthyObservationBreaksConsecutiveFailures() {
        val monitor = AARouteHealthMonitor()
        monitor.reset(0)
        monitor.observe(10_000, "route_geometry_empty")
        monitor.observe(20_000, "route_geometry_empty")
        assertFalse(monitor.observe(30_000, null))
        assertFalse(monitor.observe(40_000, "route_geometry_empty"))
        assertFalse(monitor.observe(50_000, "healthy"))
        assertFalse(monitor.observe(60_000, "route_geometry_empty"))
    }

    @Test fun differentFailureIsNotPermanentlySuppressed() {
        val monitor = AARouteHealthMonitor()
        monitor.reset(0)
        monitor.observe(10_000, "data_source_empty")
        monitor.observe(20_000, "data_source_empty")
        assertTrue(monitor.observe(30_000, "data_source_empty"))
        assertFalse(monitor.observe(40_000, "layer_detached"))
        assertFalse(monitor.observe(50_000, "layer_detached"))
        assertTrue(monitor.observe(60_000, "layer_detached"))
    }

    @Test fun transitionResetsPendingFailure() {
        val monitor = AARouteHealthMonitor()
        monitor.reset(0)
        monitor.observe(10_000, "layer_detached")
        monitor.observe(20_000, "layer_detached")
        monitor.reset(25_000)
        assertFalse(monitor.observe(30_000, "layer_detached"))
        assertFalse(monitor.observe(40_000, "layer_detached"))
    }
}
