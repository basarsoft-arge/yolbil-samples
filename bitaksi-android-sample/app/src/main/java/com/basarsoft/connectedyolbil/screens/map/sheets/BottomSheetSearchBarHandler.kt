package com.basarsoft.connectedyolbil.screens.map.sheets

// Arama barı odaklı ana giriş sheet'inin davranışını ve içeriğini yönetir.

import com.basarsoft.connectedyolbil.screens.map.logic.*


import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.basarsoft.connectedyolbil.support.feedback.ToastUtils.show
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.components.PoiCategoryGrid
import com.basarsoft.connectedyolbil.screens.map.components.PoiListScreen
import com.basarsoft.connectedyolbil.screens.map.components.SearchBar
import com.basarsoft.connectedyolbil.screens.map.components.getDefaultCategories
import com.basarsoft.connectedyolbil.screens.map.logic.handleAddressSelection
import com.basarsoft.connectedyolbil.screens.map.logic.setAddressData
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearPoiData
import com.basarsoft.connectedyolbil.screens.map.logic.updateListVisibility
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.navigationui.modal.Poi
import com.basarsoft.connectedyolbil.screens.map.logic.buildRouteFromAddressList
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo


class BottomSheetSearchBarHandler(
    private val fetchPoiResults: (String, Int, (List<Poi>) -> Unit) -> Unit,
    private val onPoiFetched: (List<Poi>) -> Unit,
    private val onClose: () -> Unit,
    private val mapViewModel: MapViewModel,
    private val mapSettingsViewModel: MapSettingsViewModel,
    private val mainActivity: MainActivity,
    private val onSearchBarFocused: (() -> Unit)? = null

) {

    val selectedLabel = mapViewModel.selectedCategoryLabel.value


    private val selectedColor = mutableStateOf(Color(0xFFDA1E28)) // varsayılan

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun BottomSheetContent() {
        // POI işaretçisinden açılan detay kapatıldıysa önceki sonuç listesiyle açılır.
        val restoredPoiList = remember { consumePoiListRestore(mapViewModel) }
        val poiListState = remember { mutableStateOf(restoredPoiList) }
        val isExpanded = remember { mutableStateOf(false) }
        val isPoiListVisible = remember { mutableStateOf(restoredPoiList.isNotEmpty()) }
        val keyboardController = LocalSoftwareKeyboardController.current


        LifecycleAwareBackHandler(
            enabled = true, onBack = {
                    if (isPoiListVisible.value) {
                        // Liste açıksa kategoriye dön
                        isPoiListVisible.value = false
                        poiListState.value = emptyList()
                        stopNavigationAndClearPoiData(mapViewModel)

                    } else {
                        // Navigation preview'dan geldiyse oraya geri dön
                        val returnSheet = mapViewModel.returnSheetAfterSearch.value
                        val pendingStopIndex = mapViewModel.pendingIntermediateStopIndex.value
                        val resolvedReturnSheet = returnSheet
                            ?: if (pendingStopIndex != null || mapViewModel.isEditingPinnedDestination.value) {
                                Enums.SheetType.SHEET_NAVIGATION_INFO
                            } else {
                                null
                            }
                        if (resolvedReturnSheet != null) {
                            mapViewModel.returnFromSearch(resolvedReturnSheet)
                        } else {
                            stopNavigationAndClearPoiData(mapViewModel) // POI katmanlarını temizle

                            if (!mapViewModel.isRoutingStarted.value) {
                                val wasRouteCreateMode = mapViewModel.isRouteCreateMode.value
                                mapViewModel.clearSearchTextOrigin()
                                mapViewModel.isRouteCreateMode.value = false
                                mapViewModel.clearRouteCreatePoints()
                                if (wasRouteCreateMode) {
                                    onClose()
                                } else {
                                    mainActivity.finish()
                                }
                            } else {
                                mapViewModel.isRouteCreateMode.value = false
                                mapViewModel.clearRouteCreatePoints()
                                mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                            }
                        }
                    }
                isExpanded.value = false
                keyboardController?.hide()
            })
        Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isLandscape()) {
                        Modifier
                            .verticalScroll(rememberScrollState())
                    } else {
                        Modifier.wrapContentHeight()
                    }
                )
                .wrapContentHeight()
                .background(mapSettingsViewModel.appColors.Neutral50)
                .padding(
                    start = 16.dp,
                    top = 16.dp,
                    end = 16.dp,
                    bottom = if (isPoiListVisible.value || WindowInsets.isImeVisible) 0.dp else 16.dp
                )
         )
        {
            if (!mapViewModel.isRoutingStarted.value && !isPoiListVisible.value) {
                val showSettingsButton =
                    mapViewModel.pendingIntermediateStopIndex.value == null &&
                        mapViewModel.returnSheetAfterSearch.value != Enums.SheetType.SHEET_NAVIGATION_INFO &&
                        !mapViewModel.isEditingPinnedDestination.value
                val showBackButton = true
                SearchBar(

                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(),
                    onTextChange = { newText ->
                        mapViewModel.updateIsListVisibleState(
                            updateListVisibility(newText, mapViewModel.isListVisible)
                        )
                    },
                    onAddressSelected = { address ->
                        // Başlangıç noktası düzenleniyorsa seçimi preview ekranına geri taşı.
                        if (mapViewModel.pendingAddressType.value == "start") {
                            mapViewModel.pendingAddress.value = address
                            val returnSheet = mapViewModel.returnSheetAfterSearch.value
                                ?: Enums.SheetType.NONE
                            mapViewModel.returnSheetAfterSearch.value = null
                            mapViewModel.shouldAutoFocusSearchBar.value = false
                            mapViewModel.selectSearchBarText.value = false
                            mapViewModel.updateCurrentSheetState(returnSheet)
                            return@SearchBar
                        }

                        // Route Create Mode: seçimi listeye ekle, sheet kapanmasın
                        if (mapViewModel.isRouteCreateMode.value) {
                            mapViewModel.applyRouteCreateSelection(address)
                            return@SearchBar
                        }

                        // Destination düzenleniyorsa
                        if (mapViewModel.isEditingPinnedDestination.value) {
                            val returnSheet = mapViewModel.consumePinnedDestinationSelection(address)
                            mapViewModel.updateCurrentSheetState(returnSheet)
                            return@SearchBar
                        }

                        // Ara durak düzenleniyorsa
                        val pendingIndex = mapViewModel.pendingIntermediateStopIndex.value
                        if (pendingIndex != null) {
                            // NOT: pendingIntermediateStopIndex'i burada temizleme!
                            // LaunchedEffect işledikten sonra temizleyecek
                            val returnSheet = mapViewModel.consumeIntermediateStopSelection(address)
                            mapViewModel.updateCurrentSheetState(returnSheet)
                            return@SearchBar
                        }

                        // Normal adres seçimi (POI vs.)
                        mapViewModel.runtime.mapView?.let {
                            handleAddressSelection(
                                address = address,
                                mapView = it,
                                favoriteMarker = mapViewModel.runtime.favoriteMarker,
                                mapViewModel,
                                mapSettingsViewModel,
                                onAddressSelectedCallback = {})
                        }
                    },
                    isListVisible = mapViewModel.isListVisible,
                    addressInfoArrayList = mapViewModel.addressInfoArrayList,
                    setAddressData = ::setAddressData,
                    mainActivity = mainActivity,
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel = mapSettingsViewModel,
                    onSearchBarFocused = onSearchBarFocused,
                    showSettingsButton = showSettingsButton,
                    showBackButton = showBackButton
                )
                Spacer(modifier = Modifier.height(16.dp))

            }

          //  mapViewModel.updateIsListVisibleState(isPoiListVisible.value)
            if (!isPoiListVisible.value) {
                PoiCategoryGrid(
                    isExpanded = isExpanded,
                    categoryList =  getDefaultCategories(mapSettingsViewModel),
                    mapSettingsViewModel,
                    onCategoryClick = { category ->
                        mapViewModel.clusterIconResId.value = category.iconResId
                        mapViewModel.selectedCategoryLabel.value = category.label
                        selectedColor.value = category.backgroundColor
                        mapViewModel.selectedCategoryColor.value = category.backgroundColor
                        mapViewModel.selectedPoiCategoryId.value=category.catId

                        fetchPoiResults(category.catId, category.iconResId) { poiList ->
                            poiListState.value = poiList
                            isPoiListVisible.value = true
                            onPoiFetched(poiList)
                        }
                    },
                    onSearchBarFocused = {
                                 onSearchBarFocused?.invoke()
                    }
                )

                // Geçmiş Aramalar
                val sharedPreferencesManager = SharedPreferencesManager(mainActivity)
                val history = sharedPreferencesManager.getItem("search_history", 3)
                if (history.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(5.dp))

                    Text(
                        text = stringResource(R.string.txt_search_history),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = mapSettingsViewModel.appColors.Neutral800,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(mapSettingsViewModel.appColors.Neutral500)
                    )


                    Column {
                        history.forEach { addressInfo ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp, horizontal = 8.dp)
                                    .clickable {
                                        mapViewModel.runtime.mapView?.let { mapView ->
                                            handleAddressSelection(
                                                address = addressInfo,
                                                mapView = mapView,
                                                favoriteMarker = mapViewModel.runtime.favoriteMarker,
                                                mapViewModel = mapViewModel,
                                                mapSettingsViewModel = mapSettingsViewModel,
                                                onAddressSelectedCallback = {}
                                            )
                                        }
                                        mapViewModel.isRouteCreateMode.value = false
                                        onClose()
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_last_search),
                                    contentDescription = stringResource(R.string.txt_search_history),
                                    modifier = Modifier.size(20.dp),
                                    tint = mapSettingsViewModel.appColors.AccentForeground
                                )

                                Spacer(modifier = Modifier.width(8.dp))

                                // Adres + Şehir satırını birleştiriyoruz
                                Text(
                                    text = buildString {
                                        append(addressInfo.adres ?: "")
                                        if (!addressInfo.il.isNullOrEmpty()) {
                                            append(" • ${addressInfo.il}")
                                            if (!addressInfo.ilce.isNullOrEmpty()) {
                                                append("/${addressInfo.ilce}")
                                            }
                                        }
                                    },
                                    fontSize = 13.sp,
                                    color = mapSettingsViewModel.appColors.Neutral900
                                )
                            }
                        }
                    }
                }



            } else {
                // Liste gösterimi (eczanedeki gibi)
                if (!mapViewModel.isRoutingStarted.value) {
                    if (poiListState.value.size < 1) {
                        show(
                            MyApplication.instance.applicationContext,
                            MyApplication.instance.getString(
                                R.string.txt_start_poi_list, selectedLabel
                            ),
                            Toast.LENGTH_LONG
                        )
                        isPoiListVisible.value = false
                        poiListState.value = emptyList()
                        return
                    }
                    isExpanded.value = true
                    onSearchBarFocused!!.invoke()
                    PoiListScreen(
                        poiList = poiListState.value, mainActivity = mainActivity, onClose = {
                            onClose()
                            isPoiListVisible.value = false
                        },
                        mapSettingsViewModel,
                        mapViewModel,
                        selectedIcon = mapViewModel.clusterIconResId.value // veya category.iconResId
                    )
                } else {
                    if (poiListState.value.size < 1) {
                        show(
                            MyApplication.instance.applicationContext,
                            MyApplication.instance.getString(
                                R.string.txt_start_poi_list, selectedLabel
                            ),
                            Toast.LENGTH_LONG
                        )
                        // Liste gösterilmesin ama kategori görünmeye devam etsin
                        isPoiListVisible.value = false
                        poiListState.value = emptyList()
                        return
                    }

                    mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                }

            }
        }
            if (mapViewModel.isRouteCreateMode.value && !mapViewModel.isMultiSelectionMode.value) {
                Button(
                    onClick = {
                        mapViewModel.isMultiSelectionMode.value = true
                        mapViewModel.clearMultiSelectionPoints()
                        mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .navigationBarsPadding(),
                    colors = ButtonDefaults.buttonColors(containerColor = mapSettingsViewModel.appColors.Primary500)
                ) {
                    Text(text = stringResource(R.string.txt_select_from_map), color = Color.White)
                }
            }
        }
    }




}
