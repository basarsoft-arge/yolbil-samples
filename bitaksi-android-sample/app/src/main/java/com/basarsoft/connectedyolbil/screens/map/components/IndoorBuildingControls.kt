package com.basarsoft.connectedyolbil.screens.map.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.ScreenPos
import com.basarsoft.yolbil.ui.MapView
import kotlinx.coroutines.delay

private const val INDOOR_MIN_LONGITUDE = 32.754168
private const val INDOOR_MAX_LONGITUDE = 32.760874
private const val INDOOR_MIN_LATITUDE = 39.897957
private const val INDOOR_MAX_LATITUDE = 39.904913
private const val INDOOR_DETAIL_MIN_ZOOM = 17f
private val FLOOR_SELECTOR_ITEM_HEIGHT = 44.dp
private const val FLOOR_SELECTOR_VISIBLE_ITEMS = 4

private data class IndoorFloor(
    val index: Int?,
    val label: String
)

private val indoorFloors = listOf(
    IndoorFloor(null, "Dis"),
    IndoorFloor(-2, "B2"),
    IndoorFloor(-1, "B1"),
    IndoorFloor(0, "Z"),
    IndoorFloor(1, "1"),
    IndoorFloor(2, "2"),
    IndoorFloor(3, "3"),
    IndoorFloor(4, "4"),
    IndoorFloor(5, "5"),
    IndoorFloor(6, "6"),
    IndoorFloor(7, "7"),
    IndoorFloor(8, "8"),
    IndoorFloor(9, "9"),
    IndoorFloor(10, "10")
)

@Composable
fun IndoorBuildingControls(
    mapView: MapView,
    mapViewModel: MapViewModel
) {
    val decoder = mapViewModel.runtime.indoorTileDecoder ?: return
    var selectedFloor by remember { mutableStateOf<Int?>(null) }
    var selectorVisible by remember { mutableStateOf(false) }

    LaunchedEffect(mapView, decoder) {
        selectedFloor = null
        decoder.setStyleParameter("floorIndex", "0")
        decoder.setStyleParameter("buildingDisplay", "outdoor")
        var wasNearBuilding = false
        while (true) {
            val isNearBuilding =
                mapView.zoom >= INDOOR_DETAIL_MIN_ZOOM &&
                    isIndoorBuildingVisible(mapView)

            if (!isNearBuilding && wasNearBuilding) {
                selectedFloor = null
                decoder.setStyleParameter("floorIndex", "0")
                decoder.setStyleParameter("buildingDisplay", "outdoor")
            }

            selectorVisible = isNearBuilding
            wasNearBuilding = isNearBuilding
            delay(250)
        }
    }

    if (!selectorVisible) return

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 96.dp, start = 16.dp),
        contentAlignment = Alignment.TopStart
    ) {
        IndoorFloorSelector(
            floors = indoorFloors,
            selectedFloor = selectedFloor,
            onFloorSelected = { floor ->
                selectedFloor = floor.index
                if (floor.index == null) {
                    decoder.setStyleParameter("floorIndex", "0")
                    decoder.setStyleParameter("buildingDisplay", "outdoor")
                } else {
                    decoder.setStyleParameter("floorIndex", floor.index.toString())
                    decoder.setStyleParameter("buildingDisplay", "indoor")
                }
            }
        )
    }
}

@Composable
private fun IndoorFloorSelector(
    floors: List<IndoorFloor>,
    selectedFloor: Int?,
    onFloorSelected: (IndoorFloor) -> Unit
) {
    val listState = rememberLazyListState()
    val selectedIndex = floors.indexOfFirst { it.index == selectedFloor }.coerceAtLeast(0)
    val visibleItemCount = minOf(FLOOR_SELECTOR_VISIBLE_ITEMS, floors.size)

    LaunchedEffect(selectedIndex) {
        if (
            selectedIndex < listState.firstVisibleItemIndex ||
            selectedIndex >= listState.firstVisibleItemIndex + FLOOR_SELECTOR_VISIBLE_ITEMS
        ) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    Surface(
        modifier = Modifier.width(54.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .height(FLOOR_SELECTOR_ITEM_HEIGHT * visibleItemCount.toFloat())
                .padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items(floors, key = { floor -> floor.index ?: Int.MIN_VALUE }) { floor ->
                FloorSelectorItem(
                    floor = floor,
                    selected = floor.index == selectedFloor,
                    onClick = { onFloorSelected(floor) }
                )
            }
        }
    }
}

@Composable
private fun FloorSelectorItem(
    floor: IndoorFloor,
    selected: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = if (selected) Color(0xFF4A4A4A) else Color.Transparent
    val textColor = if (selected) Color.White else MaterialTheme.colorScheme.onSurface

    Surface(
        modifier = Modifier
            .width(46.dp)
            .height(FLOOR_SELECTOR_ITEM_HEIGHT)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = backgroundColor
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = floorSelectorLabel(floor),
                color = textColor,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                textAlign = TextAlign.Center
            )
        }
    }
}

private fun floorSelectorLabel(floor: IndoorFloor): String = floor.label

private fun isIndoorBuildingVisible(mapView: MapView): Boolean {
    val width = mapView.width
    val height = mapView.height
    if (width <= 0 || height <= 0) return false

    return runCatching {
        val projection = mapView.options?.baseProjection ?: return false
        val corners = listOf(
            ScreenPos(0f, 0f),
            ScreenPos(width.toFloat(), 0f),
            ScreenPos(width.toFloat(), height.toFloat()),
            ScreenPos(0f, height.toFloat())
        ).map { screenPos ->
            projection.toWgs84(mapView.screenToMap(screenPos))
        }

        val viewportMinLongitude = corners.minOf { it.x }
        val viewportMaxLongitude = corners.maxOf { it.x }
        val viewportMinLatitude = corners.minOf { it.y }
        val viewportMaxLatitude = corners.maxOf { it.y }

        viewportMaxLongitude >= INDOOR_MIN_LONGITUDE &&
            viewportMinLongitude <= INDOOR_MAX_LONGITUDE &&
            viewportMaxLatitude >= INDOOR_MIN_LATITUDE &&
            viewportMinLatitude <= INDOOR_MAX_LATITUDE
    }.getOrDefault(false)
}
