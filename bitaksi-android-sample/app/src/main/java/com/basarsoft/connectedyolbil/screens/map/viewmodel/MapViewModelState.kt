package com.basarsoft.connectedyolbil.screens.map.viewmodel

// MapViewModel state alanları ve temel mutasyonları için ortak sözleşmeyi tanımlar.

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.basarsoft.yolbil.navigationui.modal.Poi
import androidx.compose.ui.unit.Dp
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.AppCoordinate
import com.basarsoft.connectedyolbil.model.TollRoadPopupInfo
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.screens.map.contracts.SearchSheetRequest

// MapViewModel'in tuttuğu compose state alanlarını ve bu alanlar üzerindeki temel mutasyonları tanımlar.
// Amaç büyük ViewModel'i parçalara ayırıp state store implementasyonunu değiştirilebilir tutmaktır.
interface MapViewModelState :
    SearchUiStateHolder,
    RouteUiStateHolder,
    OfflineUiStateHolder,
    IncidentUiStateHolder,
    MeasurementUiStateHolder {

    val selectedLocation: MutableState<com.basarsoft.connectedyolbil.model.LocationSelection?>
    val isRouteSearchVisible: MutableState<Boolean>
    val routePoiResults: SnapshotStateList<Poi>
    val pendingRouteStop: MutableState<PendingRouteStop?>

    fun addMultiSelectionPoint(pos: AppCoordinate)
    fun clearMultiSelectionPoints()
    fun addRouteCreatePoint(address: DTOAddressInfo)
    fun removeRouteCreatePoint(index: Int)
    fun clearRouteCreatePoints()
    fun clearNavigationPreviewData()
    fun resetFromToFlowState(clearSearchText: Boolean = true)
    fun saveCompletedIntermediateStops()
    fun loadCompletedIntermediateStops()
    fun updateAddressInfoList(addressInfoList: List<DTOAddressInfo>)
    fun updateSearchTextOrigin(searchTextOrigin: String)
    fun updateSearchTextDestination(searchTextDestination: String)
    fun updateCurrentSheetState(currentSheet: Enums.SheetType)
    fun updatePipMode(isInPipMode: Boolean)
    fun clearSearchTextOrigin()
    fun updateIsListVisibleState(isListVisible: Boolean)
    fun updateLoadingState(isLoading: Boolean)
    fun updateMapViewInitialized(mapViewInitialized: Boolean)
    fun updateTotalTime(totalTime: String)
    fun updateTotalDistance(totalDistance: String)
    fun updateArrivalTime(arrivalTime: String)
    fun updateTollRoadPopupInfos(items: List<TollRoadPopupInfo>)
    fun updateStartAddress(startAddress: DTOAddressInfo?)
    fun updateEndAddress(endAddress: DTOAddressInfo?)
    fun updateFavoriteLocationText(favoriteLocationText: String)
    fun updateButtonOffsetY(dp: Dp)
    fun updateFavoriteAddress(favoriteAddress: DTOAddressInfo?)
    fun updateSelectingFavoriteLocation(isSelecting: Boolean)
    fun updateFavoriteClickedButtonState(buttonState: Int)
    fun updateIsOnlyMapVisible(visible: Boolean)
    fun updateDynamicManifestDistance(dynamicManifestDistance: String)
    fun updateDynamicManifestCommand(dynamicManifestCommand: String)
    fun updateDynamicManifestText(dynamicManifestText: String)
    fun updateIntermediateStopsStatusText(text: String)
    fun updateIntermediateStopsDeveloperPayload(payload: String)
    fun updateIsRoutePoi(isRoutePoi: Boolean)
    fun updateLoadingPoiState(isLoading: Boolean)
    fun updateNextCommandIcon(icon: Int?)
    fun resetSearchSheetState(restoreCachedOrigin: Boolean = false)
    fun returnFromSearch(sheetType: Enums.SheetType)
    fun prepareIntermediateStopSearch(index: Int, request: SearchSheetRequest)
    fun preparePinnedDestinationSearch(request: SearchSheetRequest)
    fun applyRouteCreateSelection(address: DTOAddressInfo)
    fun consumePinnedDestinationSelection(address: DTOAddressInfo): Enums.SheetType
    fun consumeIntermediateStopSelection(address: DTOAddressInfo): Enums.SheetType
    fun openFavoriteSelectionSheet()
}
