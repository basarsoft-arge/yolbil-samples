package com.basarsoft.connectedyolbil.screens.map.logic

// Bu test dosyasi ilgili sinifin temel davranislarini korumak icin yazilmistir.

import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.traffic.TrafficEventsController.ReportResult
import com.basarsoft.connectedyolbil.screens.map.state.MapIncidentReportState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Olay bildirimi akışında hata ve başarı state'lerinin doğru üretildiğini korur.
class MapIncidentDelegateTest {
    @Test
    fun submit_marksMissingLocationError() = runBlocking {
        val state = MapIncidentReportState().apply {
            selectType(IncidentType.ACCIDENT)
        }
        val delegate = MapIncidentDelegate(
            sendReport = { ReportResult.NO_LOCATION }
        )

        delegate.submit(state, IncidentType.ACCIDENT)

        assertEquals(
            MapIncidentReportState.IncidentReportError.MISSING_LOCATION,
            state.lastError.value
        )
        assertEquals(1, state.errorCounter.value)
    }

    @Test
    fun submit_marksSuccessWhenServiceReturnsBody() = runBlocking {
        val state = MapIncidentReportState().apply {
            selectType(IncidentType.ACCIDENT)
        }
        val delegate = MapIncidentDelegate(
            sendReport = { type ->
                assertEquals(IncidentType.ACCIDENT.sdkType, type)
                ReportResult.ACCEPTED
            }
        )

        delegate.submit(state, IncidentType.ACCIDENT)

        assertFalse(state.isConfirmationVisible.value)
        assertFalse(state.isSheetVisible.value)
        assertTrue(state.submissionCounter.value > 0)
        assertEquals(IncidentType.ACCIDENT, state.lastSubmittedType.value)
    }
}
