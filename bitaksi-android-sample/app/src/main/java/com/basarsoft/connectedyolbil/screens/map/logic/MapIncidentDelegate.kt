package com.basarsoft.connectedyolbil.screens.map.logic

// Olay bildirimi sürecinin ViewModel dışındaki iş kuralı katmanını oluşturur.

import com.basarsoft.connectedyolbil.model.IncidentType
import com.basarsoft.connectedyolbil.screens.map.state.MapIncidentReportState
import com.basarsoft.connectedyolbil.traffic.TrafficEventsController
import com.basarsoft.yolbil.traffic.TrafficEventType

// Durum bildirimi akışının iş kurallarını ViewModel dışına taşır.
// Bildirim SDK'nın trafik olayı servisine (route-tool-api /reports) gider.
class MapIncidentDelegate(
    private val sendReport: suspend (TrafficEventType) -> TrafficEventsController.ReportResult
) {
    fun openSheet(state: MapIncidentReportState) {
        state.openSheet()
    }

    fun selectType(state: MapIncidentReportState, type: IncidentType) {
        state.selectType(type)
    }

    fun closeSheet(state: MapIncidentReportState, resetSelection: Boolean = false) {
        state.closeSheet(resetSelection)
    }

    suspend fun submit(state: MapIncidentReportState, type: IncidentType) {
        if (state.isSending.value) return
        state.markSending()
        when (sendReport(type.sdkType)) {
            TrafficEventsController.ReportResult.ACCEPTED -> state.markSuccess(type)
            TrafficEventsController.ReportResult.NO_LOCATION ->
                state.handleFailure(MapIncidentReportState.IncidentReportError.MISSING_LOCATION)
            TrafficEventsController.ReportResult.NO_ROAD ->
                state.handleFailure(MapIncidentReportState.IncidentReportError.ROAD_NOT_MATCHED)
            TrafficEventsController.ReportResult.RATE_LIMITED ->
                state.handleFailure(MapIncidentReportState.IncidentReportError.RATE_LIMITED)
            TrafficEventsController.ReportResult.FAILED ->
                state.handleFailure(MapIncidentReportState.IncidentReportError.SERVICE_ERROR)
        }
    }
}
