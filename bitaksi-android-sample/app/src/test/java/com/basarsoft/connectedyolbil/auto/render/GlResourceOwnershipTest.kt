package com.basarsoft.connectedyolbil.auto.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class GlResourceOwnershipTest {
    @Test fun reusedContextAndProgramIdsDoNotDeleteAnotherOwnersResources() {
        val ownership = GlResourceOwnership()
        val liveResources = mutableSetOf(7)
        ownership.reset("context", { false }, {}, {})
        // The native context handle and program ID were reused by the SDK.
        ownership.reset("context", { false }, { liveResources.remove(7) }, {})
        assertEquals(setOf(7), liveResources)
    }

    @Test fun sameContextRebuildDeletesOwnedResources() {
        val ownership = GlResourceOwnership()
        ownership.reset("context", { false }, {}, {})
        val programSampler = ownership.samplerName
        val liveResources = mutableSetOf(7)
        ownership.reset("context", { it == programSampler }, { liveResources.remove(7) }, {})
        assertEquals(emptySet<Int>(), liveResources)
        assertFalse(ownership.owns("context") { it == programSampler })
    }

    @Test fun differentContextDoesNotDeleteEvenWhenSamplerMatches() {
        val ownership = GlResourceOwnership()
        ownership.reset("old", { false }, {}, {})
        var deleted = false
        var forgotten = false
        ownership.reset("new", { true }, { deleted = true }, { forgotten = true })
        assertFalse(deleted)
        assertEquals(true, forgotten)
    }

    @Test fun separateBridgesCannotClaimEachOthersProgram() {
        val first = GlResourceOwnership()
        val second = GlResourceOwnership()
        first.reset("context", { false }, {}, {})
        second.reset("context", { false }, {}, {})
        assertFalse(first.owns("context") { it == second.samplerName })
    }
}
