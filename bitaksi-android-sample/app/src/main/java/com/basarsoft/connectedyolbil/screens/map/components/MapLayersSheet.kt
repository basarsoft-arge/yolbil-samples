package com.basarsoft.connectedyolbil.screens.map.components

// Harita katmanları: tek düğme, altından açılan sayfa.
//
// Daha önce harita tipi ve canlı trafik ayarlar sayfasının içinde, 3B ise sağ üstteki
// "2D/3B" pilinde, Street View ise kendi yuvarlak düğmesindeydi. Dördü de haritanın ne
// göstereceğine karar verdiği için tek yerde toplandı; pil ve Street View düğmesi
// kaldırıldı.

import android.app.Activity
import android.content.res.Configuration
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.basarsoft.connectedyolbil.R
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.logic.reloadMapTypeLayers
import com.basarsoft.connectedyolbil.screens.map.logic.setElevatedBuildings
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.streetview.StreetViewSession
import com.basarsoft.connectedyolbil.ui.theme.AppColorSet
import com.basarsoft.yolbil.ui.MapView

/**
 * Haritanın üzerindeki katman düğmesi ve açtığı sayfa.
 *
 * Düğme açıkken dolu mavi: altındaki sayfanın açık olduğunu gösterir.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapLayersControl(
    activity: Activity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    streetViewSession: StreetViewSession,
    mapView: MapView?,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    val colors = mapSettingsViewModel.appColors
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    Surface(
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, colors.ControlBorder),
        shadowElevation = 3.dp,
        color = if (open) colors.Primary500 else colors.ControlSurface,
        modifier = modifier
            .size(46.dp)
            .clickable { open = true }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Filled.Layers,
                contentDescription = stringResource(R.string.txt_map_layers),
                tint = if (open) Color.White else colors.ControlForeground,
                modifier = Modifier.size(21.dp)
            )
        }
    }

    if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = sheetState,
            sheetMaxWidth = if (landscape) 840.dp else 640.dp,
            containerColor = colors.Neutral50,
            dragHandle = null
        ) {
            MapLayersSheetContent(
                activity = activity,
                mapViewModel = mapViewModel,
                mapSettingsViewModel = mapSettingsViewModel,
                streetViewSession = streetViewSession,
                mapView = mapView,
                colors = colors,
                onDismiss = { open = false }
            )
        }
    }
}

@Composable
private fun MapLayersSheetContent(
    activity: Activity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    streetViewSession: StreetViewSession,
    mapView: MapView?,
    colors: AppColorSet,
    onDismiss: () -> Unit
) {
    val selectedMapType = mapSettingsViewModel.selectedMapType.value
    val trafficOn = mapSettingsViewModel.liveTraffic.value
    val buildingsOn = mapSettingsViewModel.is3DMode
    val streetViewOn = streetViewSession.mode != StreetViewSession.Mode.OFF
    val dark = mapSettingsViewModel.isDarkMode

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth >= 600.dp
        val mapTypes: @Composable () -> Unit = {
            SectionTitle(stringResource(R.string.txt_map_type), colors)
            if (compact) {
                Text(stringResource(R.string.txt_map_type_hint), fontSize = 12.sp, color = colors.Neutral600,
                    modifier = Modifier.padding(top = 4.dp))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                LayerTile(
                    label = stringResource(R.string.txt_default),
                    selected = selectedMapType == Enums.MapType.DEFAULT,
                    colors = colors,
                    compact = compact,
                    modifier = Modifier.weight(1f),
                    thumbnail = { DefaultMapThumbnail(dark) },
                    onClick = {
                        val view = mapViewModel.runtime.mapView ?: return@LayerTile
                        reloadMapTypeLayers(
                            context = activity,
                            mapView = view,
                            mapViewModel = mapViewModel,
                            mapSettingsViewModel = mapSettingsViewModel,
                            selectedMapType = Enums.MapType.DEFAULT
                        )
                    }
                )
                LayerTile(
                    label = stringResource(R.string.txt_satellite),
                    selected = selectedMapType == Enums.MapType.SATELLITE,
                    colors = colors,
                    compact = compact,
                    modifier = Modifier.weight(1f),
                    thumbnail = { SatelliteThumbnail() },
                    onClick = {
                        val view = mapViewModel.runtime.mapView ?: return@LayerTile
                        reloadMapTypeLayers(
                            context = activity,
                            mapView = view,
                            mapViewModel = mapViewModel,
                            mapSettingsViewModel = mapSettingsViewModel,
                            selectedMapType = Enums.MapType.SATELLITE
                        )
                    }
                )
            }
        }
        val details: @Composable () -> Unit = {
            SectionTitle(stringResource(R.string.txt_map_details), colors)
            Text(
                text = stringResource(R.string.txt_map_details_hint),
                fontSize = 12.sp,
                color = colors.Neutral600,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LayerTile(
                    label = stringResource(R.string.txt_live_traffic),
                    selected = trafficOn,
                    colors = colors,
                    compact = compact,
                    modifier = Modifier.weight(1f),
                    thumbnail = { TrafficThumbnail(dark, trafficOn) },
                    onClick = {
                        mapSettingsViewModel.updateSetting("setLiveTraffic", !trafficOn)
                    }
                )
                LayerTile(
                    label = stringResource(R.string.txt_3d_buildings),
                    selected = buildingsOn,
                    colors = colors,
                    compact = compact,
                    modifier = Modifier.weight(1f),
                    thumbnail = { BuildingsThumbnail(dark, buildingsOn) },
                    onClick = {
                        setElevatedBuildings(!buildingsOn, mapSettingsViewModel, mapViewModel)
                    }
                )
                LayerTile(
                    label = stringResource(R.string.txt_street_view),
                    selected = streetViewOn,
                    colors = colors,
                    compact = compact,
                    modifier = Modifier.weight(1f),
                    thumbnail = { StreetViewThumbnail(dark, colors.Primary500, streetViewOn) },
                    onClick = {
                        mapView?.let { streetViewSession.toggle(it) }
                    }
                )
            }
        }
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = if (compact) 16.dp else 26.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Layers, contentDescription = null,
                    tint = colors.Primary500, modifier = Modifier.size(22.dp))
                Text(stringResource(R.string.txt_map_layers), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = colors.Neutral900,
                    modifier = Modifier.weight(1f).padding(start = 10.dp))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.txt_close), tint = colors.Neutral600)
                }
            }
            if (compact) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(2f)) { mapTypes() }
                    Box(Modifier.padding(top = 4.dp).width(1.dp).height(156.dp)
                        .background(colors.Neutral300))
                    Column(Modifier.weight(3f)) { details() }
                }
            } else {
                mapTypes()
                Box(Modifier.padding(vertical = 20.dp).fillMaxWidth().height(1.dp)
                    .background(colors.Neutral300))
                details()
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, colors: AppColorSet) {
    Text(
        text = text,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        color = colors.Neutral900
    )
}

/**
 * Tek katman kartı.
 *
 * Seçili: 2 dp mavi kenar, köşede onay rozeti, etiket mavi ve kalın.
 * Kapalı: 1 dp gri kenar, görsel soluk, etiket gri.
 */
@Composable
private fun LayerTile(
    label: String,
    selected: Boolean,
    colors: AppColorSet,
    thumbnail: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (compact) 1.8f else 1.42f)
                .clip(RoundedCornerShape(16.dp))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) colors.Primary500 else colors.Neutral300,
                    shape = RoundedCornerShape(16.dp)
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (compact) 1.8f else 1.42f)
                    .alpha(if (selected) 1f else 0.62f)
            ) {
                thumbnail()
            }
            if (selected) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                        .size(20.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.Primary500)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
        Text(
            text = label,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            color = if (selected) colors.Primary500 else colors.Neutral600,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 7.dp)
        )
    }
}

// --- kucuk onizlemeler -------------------------------------------------------
//
// Her kart kucuk bir harita parcasi: park, su, kavsak, bina. Hazir png yerine
// cizim, cunku tema degisince renkler de donmeli ve her yogunluk icin ayri gorsel
// tutmak gerekmiyor.

/** Onizlemelerde kullanilan harita renkleri; gece/gunduz ayri. */
private class MiniMapColors(dark: Boolean) {
    val land = if (dark) Color(0xFF1F3042) else Color(0xFFF1F4F8)
    val park = if (dark) Color(0xFF26402C) else Color(0xFFD8E9D4)
    val water = if (dark) Color(0xFF1B3850) else Color(0xFFBFD9EF)
    val block = if (dark) Color(0xFF28394B) else Color(0xFFE4EAF1)
    val road = if (dark) Color(0xFF3B5064) else Color(0xFFFFFFFF)
    val roadEdge = if (dark) Color(0xFF2A3B4D) else Color(0xFFDFE6EE)
    val building = if (dark) Color(0xFF3E556C) else Color(0xFFD5DEE8)
    val buildingTop = if (dark) Color(0xFF52697F) else Color(0xFFEDF2F7)
}

/** Butun onizlemelerin ortak zemini: park, su, yapi adalari ve iki yol. */
private fun DrawScope.miniMapBase(map: MiniMapColors, roadWidth: Float = 0.16f) {
    drawRect(map.land)

    drawPath(
        path = Path().apply {
            moveTo(size.width * 0.58f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height * 0.42f)
            lineTo(size.width * 0.72f, size.height * 0.3f)
            close()
        },
        color = map.park
    )
    drawPath(
        path = Path().apply {
            moveTo(0f, size.height)
            lineTo(0f, size.height * 0.64f)
            cubicTo(
                size.width * 0.22f, size.height * 0.72f,
                size.width * 0.3f, size.height * 0.95f,
                size.width * 0.46f, size.height
            )
            close()
        },
        color = map.water
    )

    val blocks = listOf(
        Triple(0.06f, 0.1f, 0.2f),
        Triple(0.3f, 0.08f, 0.16f),
        Triple(0.62f, 0.62f, 0.24f),
        Triple(0.12f, 0.36f, 0.18f)
    )
    blocks.forEach { (x, y, w) ->
        drawRoundRect(
            color = map.block,
            topLeft = Offset(size.width * x, size.height * y),
            size = Size(size.width * w, size.height * 0.2f),
            cornerRadius = CornerRadius(size.height * 0.04f)
        )
    }

    val h = size.height * roadWidth
    drawLine(map.roadEdge, Offset(0f, size.height * 0.58f), Offset(size.width, size.height * 0.58f), strokeWidth = h * 1.3f)
    drawLine(map.road, Offset(0f, size.height * 0.58f), Offset(size.width, size.height * 0.58f), strokeWidth = h)
    drawLine(map.roadEdge, Offset(size.width * 0.52f, 0f), Offset(size.width * 0.52f, size.height), strokeWidth = h * 1.15f)
    drawLine(map.road, Offset(size.width * 0.52f, 0f), Offset(size.width * 0.52f, size.height), strokeWidth = h * 0.85f)
}

@Composable
private fun DefaultMapThumbnail(dark: Boolean) {
    val map = remember(dark) { MiniMapColors(dark) }
    Canvas(modifier = Modifier.fillMaxSize()) {
        miniMapBase(map)
    }
}

@Composable
private fun SatelliteThumbnail() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        // Uydu karesi: duzensiz tarla ve agaclik lekeleri, aralarindan gecen yol.
        drawRect(Color(0xFF53613F))
        drawPath(
            path = Path().apply {
                moveTo(0f, 0f); lineTo(size.width * 0.62f, 0f)
                lineTo(size.width * 0.44f, size.height * 0.52f); lineTo(0f, size.height * 0.38f); close()
            },
            color = Color(0xFF6B7A4A)
        )
        drawPath(
            path = Path().apply {
                moveTo(size.width, size.height * 0.18f); lineTo(size.width, size.height)
                lineTo(size.width * 0.5f, size.height); lineTo(size.width * 0.66f, size.height * 0.4f); close()
            },
            color = Color(0xFF3E4C33)
        )
        drawCircle(Color(0xFF47583A), radius = size.height * 0.15f, center = Offset(size.width * 0.2f, size.height * 0.78f))
        drawCircle(Color(0xFF47583A), radius = size.height * 0.1f, center = Offset(size.width * 0.36f, size.height * 0.88f))
        drawRoundRect(
            color = Color(0xFF8E8475),
            topLeft = Offset(size.width * 0.52f, size.height * 0.08f),
            size = Size(size.width * 0.16f, size.height * 0.2f),
            cornerRadius = CornerRadius(size.height * 0.03f)
        )
        drawLine(
            Color(0xFFB9B4A4),
            Offset(0f, size.height * 0.62f), Offset(size.width, size.height * 0.46f),
            strokeWidth = size.height * 0.1f
        )
    }
}

@Composable
private fun TrafficThumbnail(dark: Boolean, on: Boolean) {
    val map = remember(dark) { MiniMapColors(dark) }
    Canvas(modifier = Modifier.fillMaxSize()) {
        miniMapBase(map)
        if (!on) return@Canvas
        // Kavsaktan gecen akis: yesilden kirmiziya.
        val y = size.height * 0.58f
        val x = size.width * 0.52f
        val w = size.height * 0.09f
        drawLine(Color(0xFF2E9E5B), Offset(0f, y), Offset(size.width * 0.34f, y), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(Color(0xFFE0A226), Offset(size.width * 0.34f, y), Offset(size.width * 0.58f, y), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(Color(0xFFC8382F), Offset(size.width * 0.58f, y), Offset(size.width, y), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(Color(0xFF2E9E5B), Offset(x, 0f), Offset(x, size.height * 0.42f), strokeWidth = w * 0.8f, cap = StrokeCap.Round)
        drawLine(Color(0xFFC8382F), Offset(x, size.height * 0.72f), Offset(x, size.height), strokeWidth = w * 0.8f, cap = StrokeCap.Round)
    }
}

@Composable
private fun BuildingsThumbnail(dark: Boolean, on: Boolean) {
    val map = remember(dark) { MiniMapColors(dark) }
    Canvas(modifier = Modifier.fillMaxSize()) {
        miniMapBase(map)
        if (!on) return@Canvas
        // Izometrik bloklar: on yuz koyu, ust yuz acik.
        fun block(x: Float, y: Float, w: Float, hgt: Float) {
            val px = size.width * x
            val py = size.height * y
            val pw = size.width * w
            val ph = size.height * hgt
            val lift = size.height * 0.16f
            drawRect(map.building, topLeft = Offset(px, py), size = Size(pw, ph))
            drawPath(
                path = Path().apply {
                    moveTo(px, py); lineTo(px + pw * 0.3f, py - lift)
                    lineTo(px + pw * 1.3f, py - lift); lineTo(px + pw, py); close()
                },
                color = map.buildingTop
            )
            drawPath(
                path = Path().apply {
                    moveTo(px + pw, py); lineTo(px + pw * 1.3f, py - lift)
                    lineTo(px + pw * 1.3f, py - lift + ph); lineTo(px + pw, py + ph); close()
                },
                color = map.building.copy(alpha = 0.72f)
            )
        }
        block(0.1f, 0.42f, 0.18f, 0.2f)
        block(0.6f, 0.34f, 0.14f, 0.28f)
        block(0.3f, 0.66f, 0.15f, 0.16f)
    }
}

@Composable
private fun StreetViewThumbnail(dark: Boolean, accent: Color, on: Boolean) {
    val map = remember(dark) { MiniMapColors(dark) }
    Canvas(modifier = Modifier.fillMaxSize()) {
        miniMapBase(map)
        if (!on) return@Canvas
        // Kapsamasi olan sokaklar ve uzerinde duran figur.
        val w = size.height * 0.1f
        drawLine(accent, Offset(0f, size.height * 0.58f), Offset(size.width, size.height * 0.58f), strokeWidth = w, cap = StrokeCap.Round)
        drawLine(accent, Offset(size.width * 0.52f, 0f), Offset(size.width * 0.52f, size.height), strokeWidth = w * 0.85f, cap = StrokeCap.Round)

        val cx = size.width * 0.52f
        val cy = size.height * 0.58f
        drawCircle(Color.White, radius = size.height * 0.2f, center = Offset(cx, cy))
        drawCircle(accent, radius = size.height * 0.2f, center = Offset(cx, cy), style = Stroke(width = size.height * 0.05f))
        drawCircle(accent, radius = size.height * 0.055f, center = Offset(cx, cy - size.height * 0.085f))
        drawRoundRect(
            color = accent,
            topLeft = Offset(cx - size.height * 0.05f, cy - size.height * 0.015f),
            size = Size(size.height * 0.1f, size.height * 0.13f),
            cornerRadius = CornerRadius(size.height * 0.04f)
        )
    }
}
