package com.basarsoft.connectedyolbil.crashlytics

import org.junit.Assert.*
import org.junit.Test

class AARenderDiagnosticsTest {
    @Test fun reportsRespectIntervalAndTotalLimit() {
        val budget = AARenderReportBudget(3, 60_000)
        assertTrue(budget.take(0))
        assertFalse(budget.take(59_999))
        assertTrue(budget.take(60_000))
        assertTrue(budget.take(120_000))
        assertFalse(budget.take(180_000))
    }

    @Test fun exhaustedSamplesDoNotConsumeErrorAllowance() {
        val samples = AARenderReportBudget(3, 60_000)
        val errors = AARenderReportBudget(3, 60_000)
        assertTrue(samples.take(0))
        assertTrue(samples.take(60_000))
        assertTrue(samples.take(120_000))
        assertFalse(samples.take(120_001))
        assertTrue(errors.take(120_001))
    }

    @Test fun windowedBudgetRecoversSoLongDrivesDoNotGoPermanentlySilent() {
        val budget = AARenderReportBudget(2, 60_000, 600_000)
        assertTrue(budget.take(0))
        assertTrue(budget.take(60_000))
        assertFalse(budget.take(120_000))
        // Still inside the window that opened with the first report.
        assertFalse(budget.take(599_999))
        assertTrue(budget.take(600_000))
        assertTrue(budget.take(660_000))
        assertFalse(budget.take(720_000))
    }

    @Test fun windowedBudgetStillEnforcesMinimumSpacing() {
        val budget = AARenderReportBudget(2, 60_000, 600_000)
        assertTrue(budget.take(0))
        assertFalse(budget.take(59_999))
        assertTrue(budget.take(60_000))
    }

    @Test fun sanitizedErrorPreservesCodeLocationButNotSensitiveMessageOrCause() {
        val original = IllegalStateException("private route address", RuntimeException("private cause"))
        original.stackTrace = arrayOf(StackTraceElement("Hud", "compile", "Hud.kt", 42))
        val sanitized = sanitizeCrashlyticsThrowable("AA_RENDER_ERROR", original)
        assertEquals("AA_RENDER_ERROR (IllegalStateException)", sanitized.message)
        assertArrayEquals(original.stackTrace, sanitized.stackTrace)
        assertNull(sanitized.cause)
    }
}
