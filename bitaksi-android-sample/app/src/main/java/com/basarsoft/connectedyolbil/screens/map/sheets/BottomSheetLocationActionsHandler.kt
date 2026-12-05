package com.basarsoft.connectedyolbil.screens.map.sheets

// Seçilen konum (ev/iş markerı, arama sonucu, POI, haritada uzun basma) için açılan;
// konum bilgisini ve Yol Tarifi / Başlat / Kaydet aksiyonlarını gösteren sheet içeriğini taşır.

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.core.prefs.appPreferences as sharedPreferencesManager
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.model.LocationSelection
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.model.dto.displayTitle
import com.basarsoft.connectedyolbil.screens.map.components.formatEtaMinutes
import com.basarsoft.connectedyolbil.screens.map.components.rememberSavedPlaceEtaMinutes
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.logic.isStartingNavigationFromLocation
import com.basarsoft.connectedyolbil.screens.map.logic.savedPlaceAddress
import com.basarsoft.connectedyolbil.screens.map.logic.startRoutingToLocation
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel

class BottomSheetLocationActionsHandler(
    private val selection: LocationSelection,
    private val mapViewModel: MapViewModel,
    private val mapSettingsViewModel: MapSettingsViewModel,
    private val onClose: () -> Unit
) {
    @Composable
    fun BottomSheetContent() {
        val colors = mapSettingsViewModel.appColors
        val preferenceKey = selection.savedPlaceKey
        // Ev/iş için güncel kayıt SharedPreferences'tan okunur.
        val address = preferenceKey?.let(::savedPlaceAddress) ?: selection.address
        val currentSelection = selection.copy(address = address)
        val etaMinutes = rememberSavedPlaceEtaMinutes(address, mapSettingsViewModel)

        LifecycleAwareBackHandler(enabled = true, onBack = onClose)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(colors.Primary500.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(
                            when (preferenceKey) {
                                SharedPreferencesManager.KEY_WORK -> R.drawable.ic_work
                                SharedPreferencesManager.KEY_HOME -> R.drawable.ic_home
                                else -> R.drawable.location
                            }
                        ),
                        contentDescription = null,
                        tint = colors.Primary500,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = address.displayTitle(
                            stringResource(
                                if (preferenceKey != null) R.string.txt_address else R.string.txt_pinned_location
                            )
                        ),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.Neutral900,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val region = listOf(address.ilce ?: address.Ilce_Adi, address.il ?: address.Il_Adi)
                        .mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
                        .joinToString(" / ")
                    if (region.isNotEmpty() || etaMinutes != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (region.isNotEmpty()) {
                                Text(
                                    text = region,
                                    fontSize = 13.sp,
                                    color = colors.Neutral500,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                            if (etaMinutes != null) {
                                if (region.isNotEmpty()) {
                                    Text(text = " · ", fontSize = 13.sp, color = colors.Neutral500)
                                }
                                Icon(
                                    painter = painterResource(
                                        when (mapSettingsViewModel.vehicleType.value) {
                                            1 -> R.drawable.ic_truck
                                            2 -> R.drawable.ic_walk
                                            else -> R.drawable.ic_car
                                        }
                                    ),
                                    contentDescription = null,
                                    tint = colors.Neutral500,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = formatEtaMinutes(etaMinutes),
                                    fontSize = 13.sp,
                                    color = colors.Neutral500,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            LocationActionButtons(
                address = address,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                onDirections = {
                    startRoutingToLocation(currentSelection, mapViewModel, mapSettingsViewModel, startNavigationWhenReady = false)
                },
                onStart = {
                    startRoutingToLocation(currentSelection, mapViewModel, mapSettingsViewModel, startNavigationWhenReady = true)
                }
            )
        }
    }
}

/**
 * Konum aksiyon sheet'inin buton satırı: Yol Tarifi, Başlat, Kaydet (bu sırayla).
 */
@Composable
private fun LocationActionButtons(
    address: DTOAddressInfo,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    onDirections: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = mapSettingsViewModel.appColors
    val coordinateKey = address.boylam to address.enlem
    var isSaved by remember(coordinateKey) { mutableStateOf(isInFavorites(address)) }
    var isStartPressed by remember(coordinateKey) { mutableStateOf(false) }
    // Rota hazır olup navigasyon başlayana kadarki aralık da meşgul sayılır.
    val isStartingNavigation = isStartingNavigationFromLocation.value
    val isBusy = mapViewModel.isLoading.value || isStartingNavigation ||
        mapViewModel.runtime.navigationUsage?.isPreparingRoute?.value == true
    val isStartLoading = isStartingNavigation || (isStartPressed && isBusy)

    // Butonlar sığıyorsa satırı doldurur, sığmıyorsa yatay kaydırılır.
    AdaptiveActionRow(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        LocationAction(
            text = stringResource(R.string.txt_get_directions),
            icon = R.drawable.route,
            background = colors.Primary500.copy(alpha = 0.12f),
            content = colors.Primary500,
            enabled = !isBusy,
            onClick = onDirections
        )
        LocationAction(
            text = stringResource(if (isStartLoading) R.string.txt_route_loading else R.string.txt_start),
            icon = R.drawable.subtract,
            background = colors.Primary500,
            content = Color.White,
            enabled = !isBusy,
            onClick = {
                isStartPressed = true
                onStart()
            }
        )
        LocationAction(
            text = stringResource(if (isSaved) R.string.txt_saved else R.string.txt_save),
            icon = if (isSaved) R.drawable.bookmark_filled else R.drawable.bookmark,
            background = if (isSaved) colors.Primary500.copy(alpha = 0.15f) else colors.Neutral200,
            content = if (isSaved) colors.Primary500 else colors.Neutral700,
            enabled = !isBusy,
            onClick = {
                // Mevcut favorilere ekleme/çıkarma akışı.
                if (isSaved) {
                    sharedPreferencesManager?.removeByCoordinate(FAVORITES_KEY, address.boylam, address.enlem)
                } else {
                    sharedPreferencesManager?.addItem(15, FAVORITES_KEY, address.copy(AdresBasligi = "Favoriler"))
                }
                isSaved = isInFavorites(address)
            }
        )
    }
}

/** Butonlar içerik genişliğinin altına inmez; alan yetiyorsa satırı doldurur, yetmiyorsa yatay kaydırılır. */
@Composable
private fun AdaptiveActionRow(
    modifier: Modifier = Modifier,
    spacing: Dp = 8.dp,
    content: @Composable () -> Unit
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        if (measurables.isEmpty()) return@Layout layout(constraints.minWidth, constraints.minHeight) {}

        val count = measurables.size
        val spacingPx = spacing.roundToPx()
        val totalSpacing = spacingPx * (count - 1)
        // horizontalScroll altında görünür genişlik minWidth ile gelir.
        val available = constraints.minWidth
        val natural = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
        val free = available - totalSpacing - natural.sum()

        val widths = if (free <= 0) {
            natural
        } else {
            val equalShare = (available - totalSpacing) / count
            val base = if (natural.max() <= equalShare) List(count) { equalShare } else natural.map { it + free / count }
            // Bölmeden artan pikseller son butona eklenir.
            val remainder = available - totalSpacing - base.sum()
            base.mapIndexed { index, width -> if (index == count - 1) width + remainder else width }
        }

        val placeables = measurables.mapIndexed { index, measurable ->
            measurable.measure(Constraints(minWidth = widths[index], maxWidth = widths[index], maxHeight = constraints.maxHeight))
        }
        val rowWidth = maxOf(available, widths.sum() + totalSpacing)
        val rowHeight = placeables.maxOf { it.height }.coerceIn(constraints.minHeight, constraints.maxHeight)

        layout(rowWidth, rowHeight) {
            var x = 0
            placeables.forEach { placeable ->
                placeable.placeRelative(x, (rowHeight - placeable.height) / 2)
                x += placeable.width + spacingPx
            }
        }
    }
}

@Composable
private fun LocationAction(
    text: String,
    icon: Int,
    background: Color,
    content: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = content,
            maxLines = 1,
            softWrap = false
        )
    }
}

private const val FAVORITES_KEY = "favorites"

private fun isInFavorites(address: DTOAddressInfo): Boolean =
    sharedPreferencesManager?.getItem(FAVORITES_KEY).orEmpty().any {
        kotlin.math.abs(it.boylam - address.boylam) < 1e-6 && kotlin.math.abs(it.enlem - address.enlem) < 1e-6
    }
