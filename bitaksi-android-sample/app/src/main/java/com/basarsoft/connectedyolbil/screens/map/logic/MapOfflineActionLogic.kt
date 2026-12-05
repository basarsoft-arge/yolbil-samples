package com.basarsoft.connectedyolbil.screens.map.logic

// Offline alan çizimi ve offline indirme tetikleme akışlarını başlatır.

import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.offline.OfflineRoutingDownloadService
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel

fun drawOfflineArea(mapViewModel: MapViewModel, mainActivity: MainActivity) {
    stopNavigationAndClearData(mapViewModel)
    mapViewModel.updateIsOnlyMapVisible(true)
    mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
    mapViewModel.runtime.mapView?.setZoom(10f, 0f)

    val mapView = mapViewModel.runtime.mapView
    val offlineSource = mapViewModel.runtime.ybOfflineStoredDataSource
    if (mapView != null && offlineSource != null) {
        MapOfflineDraw(mapView, offlineSource)
    }
}

fun confirmOfflineRoutingDownload(mapViewModel: MapViewModel, forceDownload: Boolean = false) {
    OfflineRoutingDownloadService.confirmDownload(mapViewModel, forceDownload)
}
