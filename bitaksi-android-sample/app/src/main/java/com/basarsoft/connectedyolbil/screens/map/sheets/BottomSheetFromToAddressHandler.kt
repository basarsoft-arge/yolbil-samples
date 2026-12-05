package com.basarsoft.connectedyolbil.screens.map.sheets

// Başlangıç ve hedef adres seçimine ait bottom sheet içeriğini yönetir.

import com.basarsoft.connectedyolbil.screens.map.logic.*


import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.support.feedback.ToastUtils.show
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.components.PoiCategoryGrid
import com.basarsoft.connectedyolbil.screens.map.components.PoiListScreen
import com.basarsoft.connectedyolbil.screens.map.components.getDefaultCategories
import com.basarsoft.connectedyolbil.screens.map.components.getPainterForTip
import com.basarsoft.connectedyolbil.screens.map.logic.handleAddressSelection
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.navigationui.modal.Poi
import kotlin.reflect.KFunction3
import com.basarsoft.connectedyolbil.screens.map.components.swapFromToAddresses


class BottomSheetFromToAddressHandler(
    private val fetchPoiResults: (String, Int, (List<Poi>) -> Unit) -> Unit,
    private val onPoiFetched: (List<Poi>) -> Unit,
    private val onClose: () -> Unit,
    private val mapViewModel: MapViewModel,
    private val mapSettingsViewModel: MapSettingsViewModel,
    private val mainActivity: MainActivity,
    private val onSearchBarFocused: (() -> Unit)? = null,
    val searchTextOrigin: MutableState<String>,

    val searchTextDestination: MutableState<String>,
    private val onTextChange: (String) -> Unit,
    private val isListVisible: MutableState<Boolean>,
    private val setAddressData: KFunction3<String, MapViewModel, MainActivity, Unit>,
    private val onAddressSelected: (DTOAddressInfo, Boolean) -> Unit,
    private val addressInfoArrayList: List<DTOAddressInfo>,

    ) {

    val selectedLabel = mapViewModel.selectedCategoryLabel.value


    private val selectedColor = mutableStateOf(Color(0xFFDA1E28)) // varsayılan

    @Composable
    fun BottomSheetContent() {
        val poiListState = remember { mutableStateOf<List<Poi>>(emptyList()) }
        val isExpanded = remember { mutableStateOf(false) }
        val isPoiListVisible = remember { mutableStateOf(false) }

        LifecycleAwareBackHandler(
            enabled = true, onBack = {
                if (isPoiListVisible.value) {
                    // Liste açıksa kategoriye dön
                    isPoiListVisible.value = false
                    poiListState.value = emptyList()
                } else {
                    if (!mapViewModel.isRoutingStarted.value) {
                        mapViewModel.resetFromToFlowState()
                        mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                    }
                }
            })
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
                    // POI listesi açıkken alt boşluk listeyi erken kesip beyaz şerit bırakıyor.
                    bottom = if (isPoiListVisible.value) 0.dp else 16.dp
                )
        )
        {
            if (!mapViewModel.isRoutingStarted.value && !isPoiListVisible.value) {
                BottomSheetNavigationContent(
                    searchTextOrigin = searchTextOrigin,
                    searchTextDestination = searchTextDestination,
                    onTextChange = onTextChange,
                    isListVisible = isListVisible,
                    setAddressData = setAddressData,
                    onAddressSelected = onAddressSelected,
                    addressInfoArrayList = addressInfoArrayList,
                    mainActivity = mainActivity,
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel
                )
            }


            //  mapViewModel.updateIsListVisibleState(isPoiListVisible.value)
            if (!isPoiListVisible.value) {
                Text(
                    text = stringResource(R.string.txt_bookmarks),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = mapSettingsViewModel.appColors.Neutral800,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
                )
                PoiCategoryGrid(
                    isExpanded = isExpanded,
                    categoryList = getDefaultCategories(mapSettingsViewModel),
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
                    })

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
    }



    @Composable
    fun BottomSheetNavigationContent(
        searchTextOrigin: MutableState<String>,
        searchTextDestination: MutableState<String>,
        onTextChange: (String) -> Unit,
        isListVisible: MutableState<Boolean>,
        setAddressData: (String, MapViewModel, MainActivity) -> Unit,
        onAddressSelected: (DTOAddressInfo, Boolean) -> Unit,
        addressInfoArrayList: List<DTOAddressInfo>,
        mainActivity: MainActivity,
        mapViewModel: MapViewModel,
        mapSettingsViewModel: MapSettingsViewModel
    ) {
        val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
        val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        var checkIndexTextArea by remember { mutableStateOf(false) }
        val isLandscape = isLandscape()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isLandscape) 12.dp else 16.dp, vertical = 8.dp)
                .widthIn(max = if (isLandscape) 250.dp else 500.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Top
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.dot),
                        contentDescription = null,
                        tint = mapSettingsViewModel.appColors.Neutral500,
                        modifier = Modifier.size(16.dp)
                    )
                    Canvas(
                        modifier = Modifier
                            .width(1.dp)
                            .height(24.dp)
                    ) {
                        drawLine(
                            color = Color.Gray,
                            start = Offset(x = size.width / 2, y = 0f),
                            end = Offset(x = size.width / 2, y = size.height),
                            strokeWidth = 2f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = searchTextOrigin.value,
                        onValueChange = {
                            searchTextOrigin.value = it
                            mapViewModel.updateSearchTextOrigin(it)
                            onTextChange(it)
                            isListVisible.value = it.length > 1
                            if (it.isNotEmpty()) setAddressData(it, mapViewModel, mainActivity)
                            checkIndexTextArea = true
                        },
                        placeholder = {
                            Text(
                                stringResource(R.string.txt_to),
                                color = mapSettingsViewModel.appColors.Neutral900
                            )
                        },
                        shape = RoundedCornerShape(50),
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            cursorColor = Color.Black,
                            focusedIndicatorColor = mapSettingsViewModel.appColors.Primary500,    // odaklı mavi border
                            unfocusedIndicatorColor = mapSettingsViewModel.appColors.Primary500,
                        ),
                        textStyle = TextStyle(fontSize = 16.sp),
                        trailingIcon = {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_delete),
                                contentDescription = stringResource(R.string.txt_exit_route_preview),
                                tint = Color.Gray,
                                modifier = Modifier.clickable {
                                    searchTextOrigin.value = ""
                                    mapViewModel.startAddress.value = null
                                    isListVisible.value = false
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 🏁 Giriş – Varış adresi
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(id = R.drawable.finish),
                    contentDescription = null,
                    tint = Color(0xFF007AFF),
                    modifier = Modifier.size(20.dp)
                )

                Spacer(modifier = Modifier.width(8.dp))

                Box(modifier = Modifier.weight(1f)) {
                    OutlinedTextField(
                        value = searchTextDestination.value,
                        onValueChange = {
                            searchTextDestination.value = it
                            mapViewModel.updateSearchTextDestination(it)
                            onTextChange(it)
                            isListVisible.value = it.length > 1
                            if (it.isNotEmpty()) setAddressData(it, mapViewModel, mainActivity)
                            checkIndexTextArea = false
                        },
                        placeholder = { Text(stringResource(R.string.txt_from)) },
                        shape = RoundedCornerShape(50),
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            cursorColor = Color.Black,
                            focusedIndicatorColor = Color(0xFF00BCD4),    // odaklı mavi border
                            unfocusedIndicatorColor = Color(0xFF00BCD4),
                        ),
                        textStyle = TextStyle(fontSize = 16.sp, color = Color(0xFF007AFF)),
                        trailingIcon = {
                            Icon(
                                painter = painterResource(id = R.drawable.vector),
                                contentDescription = stringResource(R.string.txt_direction_change),
                                tint = Color(0xFF007AFF),
                                modifier = Modifier
                                    .clickable {
                                        swapFromToAddresses(mapViewModel, mapSettingsViewModel)
                                    }
                                    .size(25.dp)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            TextButton(
                onClick = {
                    val lastKnownLocation = AppSession.getLastKnowLocation()
                    if (lastKnownLocation != null) {
                        searchTextOrigin.value =
                            MyApplication.instance.getString(R.string.txt_my_location)
                        onAddressSelected(
                            DTOAddressInfo(
                                enlem = lastKnownLocation.y,
                                boylam = lastKnownLocation.x,
                                poiadi = MyApplication.instance.getString(R.string.txt_my_location),
                                adres = MyApplication.instance.getString(R.string.txt_my_location)
                            ),
                            true
                        )
                        isListVisible.value = false
                    }
                },
                modifier = Modifier
                    .padding(start = 2.dp, top = 4.dp)
                    .align(Alignment.Start)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.location),
                    contentDescription = stringResource(R.string.txt_my_location),
                    modifier = Modifier
                        .size(18.dp)
                        .padding(end = 4.dp),
                    tint = mapSettingsViewModel.appColors.AccentForeground
                )
                Text(
                    text = stringResource(id = R.string.txt_my_location),
                    fontSize = 13.sp,
                    color = mapSettingsViewModel.appColors.AccentForeground
                )
            }

            // 🔽 Öneri listesi
            if (isListVisible.value && addressInfoArrayList.isNotEmpty()) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isLandscape()) {
                                Modifier
                                    .heightIn(max = 250.dp)
                            } else {
                                Modifier
                                    .wrapContentHeight()
                            }
                        )
                        .padding(top = 8.dp)
                ) {
                    items(
                        items = addressInfoArrayList,
                        key = { it.hashCode() }
                    ) { addressInfo ->

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checkIndexTextArea) {
                                        searchTextOrigin.value = addressInfo.adres.orEmpty()
                                        onAddressSelected(addressInfo, true)
                                    } else {
                                        searchTextDestination.value = addressInfo.adres.orEmpty()
                                        onAddressSelected(addressInfo, false)
                                    }
                                    isListVisible.value = false
                                    // Klavyeyi ve odağı kapat
                                    keyboardController?.hide()
                                    focusManager.clearFocus()
                                }
                                .padding(vertical = 12.dp, horizontal = 16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    painter = getPainterForTip(addressInfo.tip.orEmpty()),
                                    contentDescription = null,
                                    tint = Color.Unspecified,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .padding(end = 8.dp)
                                )

                                Column {
                                    Text(
                                        text = addressInfo.adres ?: "",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 14.sp,
                                            color = Color.Gray
                                        )
                                    )

                                    Text(
                                        text = "${addressInfo.il}/${
                                            addressInfo.ilce?.takeIf { it.isNotBlank() }
                                                ?: stringResource(R.string.txt_center_bms)
                                        }",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        ),
                                        color = colorResource(R.color.primaryBlue)
                                    )
                                }
                            }

                            HorizontalDivider(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                                thickness = 0.5.dp,
                                color = Color.LightGray
                            )
                        }
                    }
                }
            }


            DisposableEffect(Unit) {
                onDispose { isListVisible.value = false }
            }
        }
    }
}



