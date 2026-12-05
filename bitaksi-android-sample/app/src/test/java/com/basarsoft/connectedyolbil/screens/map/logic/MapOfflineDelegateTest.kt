package com.basarsoft.connectedyolbil.screens.map.logic

// Bu test dosyasi ilgili sinifin temel davranislarini korumak icin yazilmistir.

import com.basarsoft.connectedyolbil.screens.map.state.MapOfflineState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Offline prompt gösterme kurallarının bozulmaması için temel davranışı doğrular.
class MapOfflineDelegateTest {
    private val delegate = MapOfflineDelegate(onOfflineModeChanged = {})

    @Test
    fun requestDownloadConfirmation_skipsWhenOfflineDataExists() {
        val state = MapOfflineState()

        delegate.requestDownloadConfirmation(
            state = state,
            hasOfflineData = true,
            mandatory = true
        )

        assertFalse(state.isPromptVisible.value)
    }

    @Test
    fun requestDownloadConfirmation_showsPromptWhenEligible() {
        val state = MapOfflineState()

        delegate.requestDownloadConfirmation(
            state = state,
            hasOfflineData = false,
            mandatory = true
        )

        assertTrue(state.isPromptVisible.value)
        assertTrue(state.isPromptMandatory.value)
    }
}
