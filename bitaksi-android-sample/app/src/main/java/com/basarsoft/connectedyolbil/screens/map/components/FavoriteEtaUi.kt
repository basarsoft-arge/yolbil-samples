package com.basarsoft.connectedyolbil.screens.map.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.auto.support.FavoriteEtaStore
import com.basarsoft.connectedyolbil.auto.support.etaKey
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.support.formatDurationMinutes

@Composable
fun rememberFavoriteEtaMinutes(
    homeList: SnapshotStateList<DTOAddressInfo>,
    workList: SnapshotStateList<DTOAddressInfo>,
    favoritesList: SnapshotStateList<DTOAddressInfo>,
    shouldFetch: Boolean,
    mapSettingsViewModel: MapSettingsViewModel
): Map<String, Int> {
    val favoriteEtaTargets by remember(homeList, workList, favoritesList) {
        derivedStateOf {
            buildList {
                homeList.firstOrNull()?.let(::add)
                workList.firstOrNull()?.let(::add)
                addAll(favoritesList)
            }.filter { it.enlem != 0.0 || it.boylam != 0.0 }
        }
    }

    LaunchedEffect(
        shouldFetch,
        favoriteEtaTargets.map { Triple(it.etaKey(), it.boylam, it.enlem) },
        mapSettingsViewModel.routeTraffic.value,
        mapSettingsViewModel.vehicleType.value,
        mapSettingsViewModel.avoidPrivateRoad.value
    ) {
        if (!shouldFetch) return@LaunchedEffect
        refreshFavoriteEtas(favoriteEtaTargets, mapSettingsViewModel)
    }

    return FavoriteEtaStore.minutes
}

@Composable
fun rememberSavedPlaceEtaMinutes(
    address: DTOAddressInfo,
    mapSettingsViewModel: MapSettingsViewModel
): Int? {
    LaunchedEffect(
        address.etaKey(),
        mapSettingsViewModel.routeTraffic.value,
        mapSettingsViewModel.vehicleType.value,
        mapSettingsViewModel.avoidPrivateRoad.value
    ) {
        if (address.enlem == 0.0 && address.boylam == 0.0) return@LaunchedEffect
        refreshFavoriteEtas(listOf(address), mapSettingsViewModel)
    }

    return FavoriteEtaStore.minutes[address.etaKey()]
}

private fun refreshFavoriteEtas(targets: List<DTOAddressInfo>, mapSettingsViewModel: MapSettingsViewModel) {
    val currentLocation = AppSession.getLastKnowLocation()
        ?: AppSession.getLastKnowLocationBackground()
        ?: return

    FavoriteEtaStore.refresh(
        targets = targets,
        currentPosition = currentLocation,
        liveTraffic = mapSettingsViewModel.routeTraffic.value,
        profile = mapSettingsViewModel.vehicleType.value.toRouteProfile(),
        avoidPrivateRoads = mapSettingsViewModel.avoidPrivateRoad.value
    )
}

@Composable
fun FavoriteEtaLabel(
    etaMinutes: Int?,
    fontSize: TextUnit = TextUnit.Unspecified,
    modifier: Modifier = Modifier
) {
    if (etaMinutes == null) return

    Text(
        text = formatEtaMinutes(etaMinutes),
        color = colorResource(id = R.color.primaryBlue),
        fontWeight = FontWeight.Bold,
        fontSize = fontSize,
        maxLines = 1,
        modifier = modifier
    )
}

fun formatEtaMinutes(etaMinutes: Int): String = formatDurationMinutes(etaMinutes)

/** vehicleType sırası rota tarafıyla aynıdır: 0 car, 1 truck, 2 pedestrian. */
private fun Int?.toRouteProfile(): String =
    listOf("car", "truck", "pedestrian").getOrElse(this ?: 0) { "car" }
