package com.basarsoft.connectedyolbil.screens.map.components

// POI arama, listeleme ve seçim akışında kullanılan composable'ları toplar.

import com.basarsoft.connectedyolbil.screens.map.logic.*


import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.LaunchedEffect
import com.basarsoft.connectedyolbil.search.POI_FILTER_PRESETS
import com.basarsoft.connectedyolbil.search.PoiFilterPreset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.model.CategoryItem
import com.basarsoft.connectedyolbil.model.toMapPos
import com.basarsoft.connectedyolbil.screens.map.ui.SheetWrapper
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.navigationui.modal.Poi
import kotlin.math.max


@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun PoiCategoryGrid(
    isExpanded: MutableState<Boolean>,
    categoryList: List<CategoryItem>,
    mapSettingsViewModel: MapSettingsViewModel,
    onCategoryClick: (CategoryItem) -> Unit,
    onSearchBarFocused: () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val buttonWidth = 52.dp
        val spacing = 12.dp
        val totalItemWidth = buttonWidth + spacing

        val maxWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val totalItemWidthPx = with(LocalDensity.current) { totalItemWidth.toPx() }

        val columns = max(1, (maxWidthPx / totalItemWidthPx).toInt())

        val visibleCategories = if (isExpanded.value) {
            categoryList
        } else {
            categoryList.take(columns - 1) // en sağa "Daha Fazla" butonu için 1 yer bırak
        }

        val moreOrLessButton = if (isExpanded.value) {
            CategoryItem(
                iconResId = R.drawable.close_two,
                label = stringResource(R.string.txt_less),
                catId = "less",
                onClick = { isExpanded.value = false },
                backgroundColor = mapSettingsViewModel.appColors.Red600
            )
        } else {
            CategoryItem(
                iconResId = R.drawable.ic_more_grid,
                label = MyApplication.instance.getString(R.string.txt_load_more),
                catId = "more",
                onClick = {
                    isExpanded.value = true
                    onSearchBarFocused?.invoke()
                },
                backgroundColor = Color(0xFFF2F5FC)
            )
        }

        val fullList = visibleCategories + moreOrLessButton
        val rows = fullList.chunked(columns)

        Column(
            verticalArrangement = Arrangement.spacedBy(spacing),
            modifier = Modifier.fillMaxWidth()
        ) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                )
                {
                    rowItems.forEach { category ->
                        CategoryCircleButton(
                            category = category,
                            mapSettingsViewModel,
                            modifier = Modifier.width(buttonWidth)
                        ) {
                            if (category.catId != "more" && category.catId != "less") {
                                onCategoryClick(category)
                            } else {
                                category.onClick()
                            }
                        }
                    }

                    // Satır eksikse boşlukla hizalamayı koru
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.width(buttonWidth))
                    }
                }
            }
        }
    }
}
@Composable
fun CategoryCircleButton(
    category: CategoryItem,
    mapSettingsViewModel: MapSettingsViewModel,
    modifier: Modifier = Modifier,
    buttonWidth: Dp = 60.dp,
    onClick: () -> Unit
) {

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(buttonWidth)
            .clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(category.backgroundColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = category.iconResId),
                contentDescription = category.label,
                tint = if (category.catId == "more") Color(0xFF7489AD) else Color.White,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = category.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(buttonWidth), // ✅ Butonla hizalı
            color = mapSettingsViewModel.appColors.Neutral950
        )
    }
}


fun getDefaultCategories(
    mapSettingsViewModel: MapSettingsViewModel,
): List<CategoryItem> {
    return  listOf(
        CategoryItem(
            iconResId = R.drawable.ic_car_charger,
            label = MyApplication.instance.getString(R.string.charging_station),
            catId = "611012",
            onClick = { /* Şarj istasyonu */ },
            backgroundColor = mapSettingsViewModel.appColors.Primary400  // Yeşil
        ),
        CategoryItem(
            iconResId = R.drawable.hospital,
            label = MyApplication.instance.getString(R.string.hospital),
            catId = "417106",
            onClick = { /* Hastane işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Indigo500 // Mor
        ),
        CategoryItem(
            iconResId = R.drawable.atm,
            label = MyApplication.instance.getString(R.string.atm),
            catId = "209027",
            onClick = { /* ATM işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Red500  // Koyu kırmızı
        ),
        CategoryItem(
            iconResId = R.drawable.food,
            label = MyApplication.instance.getString(R.string.food),
            catId = "227079",
            onClick = { /* Yemek işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Green500  // Yeşil
        ),

        CategoryItem(
            iconResId = R.drawable.bank,
            label = MyApplication.instance.getString(R.string.bank),
            catId = "209028",
            onClick = { /* Banka İşlemleri */ },
            backgroundColor = mapSettingsViewModel.appColors.Yellow500  // Yeşil
        ),
        CategoryItem(
            iconResId = R.drawable.pharmacy,
            label = MyApplication.instance.getString(R.string.pharmacy),
            catId = "417069",
            onClick = { /* Eczane işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Red500  // Kırmızı
        ),
        CategoryItem(
            iconResId = R.drawable.pharmacy,
            label = MyApplication.instance.getString(R.string.pharmacy_on_duty),
            catId = NIGHT_PHARMACY_CATEGORY_ID,
            onClick = {  },
            backgroundColor = mapSettingsViewModel.appColors.Green500
        ),

        CategoryItem(
            iconResId = R.drawable.camii,
            label = MyApplication.instance.getString(R.string.mosque),
            catId = "405042",
            onClick = { /* Camii işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Green500  // Cami yeşili
        ),

        CategoryItem(
            iconResId = R.drawable.airplane,
            label = MyApplication.instance.getString(R.string.airplane),
            catId = "610107",
            onClick = { /* havaalanı  */ },
            backgroundColor = mapSettingsViewModel.appColors.Primary400  // havaalanı
        ),


        CategoryItem(
            iconResId = R.drawable.bus,
            label = MyApplication.instance.getString(R.string.bus),
            catId = "611063",
            onClick = { /* Durak işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Orange500  // Turuncu
        ),


        CategoryItem(
            iconResId = R.drawable.park,
            label = MyApplication.instance.getString(R.string.park),
            catId = "611214",
            onClick = { /* Otopark işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Blue500  // Turuncu
        ),


        CategoryItem(
            iconResId = R.drawable.avm,
            label = MyApplication.instance.getString(R.string.avm),
            catId = "201005",
            onClick = { /* Alışveriş Merkezi işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Lime500  // yeşil
        ),


        CategoryItem(
            iconResId = R.drawable.mail_cargo,
            label = MyApplication.instance.getString(R.string.mail_cargo),
            catId = "226123",
            onClick = { /* Posta- Kargo */ },
            backgroundColor = mapSettingsViewModel.appColors.Blue400  // yeşil
        ),

        CategoryItem(
            iconResId = R.drawable.hotel,
            label = MyApplication.instance.getString(R.string.hotel),
            catId = "422201",
            onClick = { /* Otel işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Fuchsia500  // Pembe
        ),

        CategoryItem(
            iconResId = R.drawable.police,
            label = MyApplication.instance.getString(R.string.police),
            catId = "715227",
            onClick = { /* polis işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Blue500  // polis
        ),


        CategoryItem(
            iconResId = R.drawable.metro,
            label = MyApplication.instance.getString(R.string.metro),
            catId = "603178",
            onClick = { /* Metro işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Orange500  // Metro
        ),

        CategoryItem(
            iconResId = R.drawable.cafe,
            label = MyApplication.instance.getString(R.string.cafe),
            catId = "227117",
            onClick = { /* Cafe işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Blue400  // Cafe
        ),

        CategoryItem(
            iconResId = R.drawable.ic_gas,
            label = MyApplication.instance.getString(R.string.gas_station),
            catId = "611004",
            onClick = { /* Benzin işlemi */ },
            backgroundColor = mapSettingsViewModel.appColors.Green500  // Benzinlik yeşili
        ),
    )
}



@Composable
fun PoiItemStyled(
    poi: Poi,
    mainActivity: MainActivity,
    onClose: () -> Unit,
    iconResId: Int,
    backgroundColor: Color,
    mapSettingsViewModel: MapSettingsViewModel,
    mapViewModel: MapViewModel

) {
    val unknown = stringResource(id = R.string.txt_unknown)
    val nightPharmacyCategory = stringResource(id = R.string.pharmacy_on_duty)
    val webUrlForDialog = if (poi.kategori == nightPharmacyCategory) {
        poi.web.orEmpty()
    } else {
        poi.web ?: "https://www.example.com"
    }

    val isWebViewVisible = remember { mutableStateOf(false) }
    if (isWebViewVisible.value) {
        WebViewScreen(
            url = webUrlForDialog,
            onDismiss = { isWebViewVisible.value = false })
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.weight(1f) // Bu kısım esnek alanı alır
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(backgroundColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = iconResId),
                        contentDescription = poi.adi ?: "",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column {
                    Text(
                        text = poi.adi ?: unknown,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = mapSettingsViewModel.appColors.Neutral900,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = poi.mahalle ?: unknown,
                        fontSize = 12.sp,
                        color = mapSettingsViewModel.appColors.Neutral900
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconWithLabel(
                iconRes = R.drawable.location,
                label = stringResource(R.string.txt_place_location),
                onClick = {
                    onClose()
                    openPoiLocationSheet(poi.lon, poi.lat, poi.adi ?: unknown, mapViewModel, poi, fromPoiList = true)
                },
                mapSettingsViewModel = mapSettingsViewModel
            )

            IconWithLabel(
                iconRes = R.drawable.call,
                label = stringResource(R.string.txt_call),
                onClick = {
                    callPhoneNumber(mainActivity, poi.telefon ?: "")
                },
                mapSettingsViewModel = mapSettingsViewModel
            )

            IconWithLabel(
                iconRes = R.drawable.global,
                label = stringResource(R.string.txt_website),
                onClick = {
                    isWebViewVisible.value = true
                },
                mapSettingsViewModel = mapSettingsViewModel
            )

        }

        Spacer(modifier = Modifier.height(12.dp))

        Divider(
            color = mapSettingsViewModel.appColors.Neutral300,
            thickness = 0.5.dp
        )
    }
}





@Composable
fun IconWithLabel(iconRes: Int, label: String, onClick: () -> Unit, mapSettingsViewModel: MapSettingsViewModel) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable { onClick() }) {

        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = mapSettingsViewModel.appColors.AccentForeground,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = label, color = mapSettingsViewModel.appColors.AccentForeground, fontSize = 13.sp)
    }
}


@Composable
fun WebViewScreen(url: String, onDismiss: () -> Unit) {
    val formattedUrl = formatUrl(url) // URL'yi otomatik olarak düzenle
    val loadErrorState = remember { mutableStateOf(false) }
    var loadError = loadErrorState.value
    androidx.compose.material.AlertDialog(
        onDismissRequest = { onDismiss() },
        buttons = {},
        text = {
            if (url == "") loadError = true
            if (loadError) {
                // Eğer yükleme sırasında hata olduysa mesaj göster
                Text(
                    text = stringResource(R.string.msg_failed_web_site),
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Black
                )
            } else {
                // WebView'i göster
                AndroidView(factory = { context ->
                    WebView(context).apply {
                        webViewClient = object : WebViewClient() {
                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                super.onReceivedError(view, request, error)
                                // Hata durumunda state'i güncelle
                                loadError = true
                            }
                        }
                        settings.javaScriptEnabled = true
                        loadUrl(formattedUrl)
                    }
                }, modifier = Modifier.fillMaxSize())
            }
        })
}

// URL'yi düzenleyen yardımcı fonksiyon
fun formatUrl(url: String): String {
    return when {
        url.startsWith("https://") -> url // Zaten https:// ile başlıyorsa olduğu gibi bırak
        url.startsWith("http://") -> url.replace(
            "http://", "https://"
        ) // http:// ise https:// ile değiştir
        else -> "https://$url" // Protokol yoksa https:// ekle
    }
}

fun callPhoneNumber(context: Context, phoneNumber: String) {
    val intent = Intent(Intent.ACTION_DIAL).apply {
        data = Uri.parse("tel:$phoneNumber")
    }
    context.startActivity(intent)
}


fun swapFromToAddresses(mapViewModel: MapViewModel, mapSettingsViewModel: MapSettingsViewModel) {
    val oldStart = mapViewModel.startAdressType
    val oldEnd = mapViewModel.endAdressType
    val oldOriginText = mapViewModel.searchTextOrigin.value
    val oldDestinationText = mapViewModel.searchTextDestination.value

    // Eğer set fonksiyonların varsa onları kullan:
    mapViewModel.startAdressType = oldEnd
    mapViewModel.endAdressType = oldStart
    mapViewModel.searchTextOrigin.value = oldDestinationText
    mapViewModel.searchTextDestination.value = oldOriginText

    drawRouteTranslation(mapViewModel, mapSettingsViewModel)
}

fun drawRouteTranslation(mapViewModel: MapViewModel, mapSettingsViewModel: MapSettingsViewModel) {
    stopNavigationAndClearData(mapViewModel, false)
    if (mapViewModel.startAdressType != null && mapViewModel.endAdressType != null) {
        mapViewModel.favoriteAlternativeState.value = 0
        startRoutingProcess(
            start = mapViewModel.startAdressType!!.toMapPos(),
            end = mapViewModel.endAdressType!!.toMapPos(),
            searchTextOrigin = mapViewModel.searchTextOrigin.value,
            searchTextDestination = mapViewModel.searchTextDestination.value,
            mapViewModel = mapViewModel,
            mapSettingsViewModel
        )
    }
}


@Composable
fun getPainterForTip(tip: String): Painter {
    val resId = when (tip) {
        "Province" -> R.drawable.ic_district
        "District" -> R.drawable.ic_district
        "P"        -> R.drawable.ic_poi_2
        "Y"        -> R.drawable.ic_way
        "Neighbor" -> R.drawable.ic_district
        "Town"     -> R.drawable.ic_district
        "province" -> R.drawable.ic_district
        "district" -> R.drawable.ic_district
        "poi" -> R.drawable.ic_poi_2
        "street" -> R.drawable.ic_way
        "suburb", "neighbourhood", "neighbor" -> R.drawable.ic_district
        "brand" -> R.drawable.ic_poi_2
        else       -> R.drawable.ic_alternative_route
    }
    return painterResource(id = resId)
}



@Composable
fun PoiListScreen(
    poiList: List<Poi>,
    mainActivity: MainActivity,
    onClose: () -> Unit,
    mapSettingsViewModel: MapSettingsViewModel,
    mapViewModel: MapViewModel,
    selectedIcon: Int
) {
    val categoryId = mapViewModel.selectedPoiCategoryId.value.orEmpty()
    val activePresets = remember(categoryId) { mutableStateOf(emptySet<PoiFilterPreset>()) }
    val filteredResults = remember(categoryId, poiList) { mutableStateOf(poiList) }
    val loading = remember(categoryId) { mutableStateOf(false) }
    val hasFiltered = remember(categoryId) { mutableStateOf(false) }
    val failed = remember(categoryId) { mutableStateOf(false) }
    val retry = remember(categoryId) { mutableStateOf(0) }
    val currentPage = remember(categoryId, activePresets.value, poiList) { mutableStateOf(1) }
    val pageSize = 10
    LaunchedEffect(categoryId, activePresets.value, poiList, retry.value) {
        failed.value = false
        if (activePresets.value.isEmpty()) {
            filteredResults.value = poiList
            if (hasFiltered.value) {
                mapViewModel.runtime.poiDataSourceMarker?.clear()
                drawPoiDatas(poiList, mapViewModel)
                mapViewModel.runtime.pendingAAPois = poiList
                com.basarsoft.connectedyolbil.auto.map.drawPoiDatasAA(poiList, mapViewModel)
                mapViewModel.hasPoisOnMap.value = poiList.isNotEmpty()
                hasFiltered.value = false
            }
            return@LaunchedEffect
        }
        loading.value = true
        try {
            fetchPoiResults(
                catId = categoryId,
                drawableResId = selectedIcon,
                callback = { filteredResults.value = it; hasFiltered.value = true },
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                attributeFilters = activePresets.value.map { it.build() }
            )
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failed.value = true
        } finally {
            loading.value = false
            mapViewModel.updateLoadingPoiState(false)
        }
    }
    val iconBackgroundColor = mapViewModel.selectedCategoryColor.value
    val selectedLabel = mapViewModel.selectedCategoryLabel.value

    val displayedList = remember(filteredResults.value, currentPage.value) {
        filteredResults.value.take(currentPage.value * pageSize)
    }
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp

    val canLoadMore = displayedList.size < filteredResults.value.size

    // 🔹 Header + Close buton için SheetWrapper kullanıyoruz
    SheetWrapper(
        title = selectedLabel ?: "",
        mapSettingsViewModel = mapSettingsViewModel,
        onClose = {
            onClose()
            stopNavigationAndClearPoiData(mapViewModel, clearSearchText = false)

            mapViewModel.updateCurrentSheetState(Enums.SheetType.NONE)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isLandscape()) Modifier.heightIn(max = screenHeight * 0.85f)
                    else Modifier
                )
        ) {
            if (categoryId != NIGHT_PHARMACY_CATEGORY_ID) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    POI_FILTER_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = preset in activePresets.value,
                            enabled = !loading.value,
                            onClick = {
                                activePresets.value = if (preset in activePresets.value)
                                    activePresets.value - preset else activePresets.value + preset
                            },
                            label = { Text(stringResource(preset.labelRes)) }
                        )
                    }
                }
            }
            if (loading.value) {
                Text(stringResource(R.string.txt_locations_loading), modifier = Modifier.padding(12.dp))
            } else if (failed.value) {
                androidx.compose.material3.TextButton(onClick = { retry.value++ }) {
                    Text(stringResource(R.string.txt_locations_failed_retry))
                }
            } else if (filteredResults.value.isEmpty()) {
                Text(stringResource(R.string.txt_no_locations_for_filters), modifier = Modifier.padding(12.dp))
            }
            // Liste
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(if (loading.value || failed.value) emptyList() else displayedList) { poi ->
                    PoiItemStyled(
                        poi = poi,
                        mainActivity = mainActivity,
                        onClose = onClose,
                        iconResId = selectedIcon,
                        backgroundColor = iconBackgroundColor,
                        mapSettingsViewModel,
                        mapViewModel
                    )
                }

                if (canLoadMore && !loading.value && !failed.value) {
                    item {
                        Text(
                            text = stringResource(R.string.txt_show_more),
                            color = Color(0xFF0080C9),
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { currentPage.value++ }
                                .padding(12.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
