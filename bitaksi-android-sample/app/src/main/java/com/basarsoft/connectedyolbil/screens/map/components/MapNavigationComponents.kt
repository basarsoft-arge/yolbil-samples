package com.basarsoft.connectedyolbil.screens.map.components

// Navigasyon sırasında kullanılan rota özeti, yön ve bilgi bileşenlerini toplar.

import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayPanel
import com.basarsoft.connectedyolbil.screens.map.enforcement.mapCalloutAvoidArea
import com.basarsoft.connectedyolbil.screens.map.navigation.showLaneStrip
import com.basarsoft.connectedyolbil.screens.map.navigation.selectPanel
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.BuildConfig
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.screens.map.logic.sharedPreferencesManager
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearData
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearPoiData
import com.basarsoft.connectedyolbil.screens.map.logic.lastPendingIntermediateStopIndex
import com.basarsoft.connectedyolbil.screens.map.logic.removeLastIntermediateStopDuringNavigation
import com.basarsoft.connectedyolbil.screens.map.navigation.applyVoiceGuidance
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceMode
import com.basarsoft.connectedyolbil.screens.map.navigation.NavigationTtsManager
import com.basarsoft.connectedyolbil.screens.map.navigation.VoiceGuidanceSource
import com.basarsoft.connectedyolbil.screens.map.navigation.carVoiceNarrator
import com.basarsoft.connectedyolbil.screens.map.navigation.phoneVoiceNarrator
import com.basarsoft.connectedyolbil.screens.map.navigation.getManeuverDisplayText
import com.basarsoft.connectedyolbil.screens.map.navigation.getIconForDirection
import com.basarsoft.connectedyolbil.screens.map.viewmodel.IntermediateStopStatusItem
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.screens.map.support.parseDistanceToMeters
import com.basarsoft.connectedyolbil.ui.theme.controlPalette
import kotlinx.coroutines.launch

@Composable
fun NavigationInfoCard(
    manifestText: String,
    direction: String,
    distance: String,
    mapSettingsViewModel: MapSettingsViewModel,
    mapViewModel: MapViewModel,
    reserveSpeedLimitSpace: Boolean = false
) {
    val guidance = mapViewModel.gatewayGuidance.value
    val displayDirection = guidance?.maneuverCommand ?: direction
    val displayIcon = getIconForDirection(displayDirection, guidance?.modifier.orEmpty())
    val displayDistance = if (guidance != null) guidance.distanceToManeuver?.toInt()?.toString().orEmpty() else distance
    val maneuverText = getManeuverDisplayText(displayDirection, displayDistance.toDoubleOrNull())
    val isLand = isLandscape()
    val configuration = LocalConfiguration.current
    val compactPhone = !isLand && configuration.screenHeightDp < 700
    val textMain = Color.White
    val containerBg = Color(0xFF122538)
    val landscapeCardWidth = (configuration.screenWidthDp * 0.40f).coerceIn(260f, 340f).dp
    val cardHeight = if (isLand) 86.dp else if (compactPhone) 74.dp else 80.dp
    val outerTopPadding = if (isLand) 0.dp else if (compactPhone) 10.dp else 22.dp
    val outerHorizontalPadding = if (compactPhone) 8.dp else 8.dp
    val endReserve = if (!isLand && reserveSpeedLimitSpace) 76.dp else 0.dp
    val cardWidthModifier = if (isLand) {
        Modifier.width(landscapeCardWidth)
    } else {
        Modifier.fillMaxWidth().padding(end = endReserve)
    }
    val topCardWidthModifier = if (isLand) Modifier.width(landscapeCardWidth) else Modifier.fillMaxWidth()
    val intermediateStatusText = mapViewModel.intermediateStopsStatusText.value
    val intermediateStopItems = mapViewModel.intermediateStopsStatusItems
    var selectedStopIndex by remember { mutableStateOf(0) }
    val totalStops = intermediateStopItems.size
    LaunchedEffect(totalStops) {
        if (totalStops == 0) {
            selectedStopIndex = 0
        } else {
            selectedStopIndex = selectedStopIndex.coerceIn(0, totalStops - 1)
        }
    }
    val currentItem = intermediateStopItems.getOrNull(selectedStopIndex)
    val intermediateHasContent = currentItem != null || intermediateStatusText.isNotBlank()

    val formattedDistance = displayDistance.toIntOrNull()?.let { d ->
        if (d > 0) {
            if (d >= 1000) {
                String.format("%.1f km", d / 1000.0)
            } else {
                val rounded = (d / 10) * 10
                if (rounded == 0) "" else "$rounded m"
            }
        } else ""
    } ?: "-"

    Column(
        modifier = Modifier
            .padding(
                top = outerTopPadding + if (isLand) 3.dp else 6.dp,
                start = outerHorizontalPadding,
                end = outerHorizontalPadding
            )
            .then(if (isLand) Modifier
                .heightIn(max = (configuration.screenHeightDp - 138).coerceAtLeast(140).dp)
                .verticalScroll(rememberScrollState()) else Modifier)
            .wrapContentSize()
    ) {
        // Each visible card is its own callout avoid area; the column also spans the free map beside the speed sign.
        val panel = guidance?.selectPanel(displayDistance.toDoubleOrNull()) ?: GatewayPanel.MANEUVER
        val showLanes = guidance?.showLaneStrip(panel, displayDistance.toDoubleOrNull()) == true
        val nextRoad = if (guidance == null) manifestText else guidance.nextRoadName
        val showingSigns = guidance != null && panel == GatewayPanel.SIGN
        // Ok ve mesafenin bantta gösterileceği taraf: "left" / "right".
        val maneuverOnRight = mapSettingsViewModel.maneuverInfoPosition.value == "right"
        if (showingSigns && guidance != null) {
            Box(topCardWidthModifier.mapCalloutAvoidArea("nav_top_signs")) {
                GatewaySignboards(guidance.signs, formattedDistance, displayIcon, guidance.modifier,
                    mapSettingsViewModel.isDarkMode, isLand || compactPhone, Modifier.fillMaxWidth(),
                    showManeuverArrow = true,
                    maneuverText = maneuverText, showDetails = true, maneuverOnRight = maneuverOnRight)
            }
        }
        if (!showingSigns) {
            Column(topCardWidthModifier.mapCalloutAvoidArea("nav_top_maneuver").clip(RoundedCornerShape(16.dp))) {
                Box(Modifier.fillMaxWidth()) {
                    GatewayManeuverCard(nextRoad, maneuverText, formattedDistance,
                        getIconForDirection(displayDirection), compact = isLand || compactPhone, minimal = showingSigns,
                        maneuverOnRight = maneuverOnRight)
                }
                if (showLanes && guidance != null && !showingSigns) {
                    GatewayLaneStrip(guidance, compact = isLand || compactPhone, minimal = true)
                }
            }
        }
        if (showLanes && guidance != null && showingSigns) {
            GatewayLaneStrip(guidance, compact = isLand || compactPhone,
                modifier = topCardWidthModifier.mapCalloutAvoidArea("nav_top_lanes").padding(top = 2.dp), rounded = true, minimal = true)
        }

        val showRoadAlert = mapSettingsViewModel.roadSignCardEnabled.value &&
            guidance?.alerts?.firstOrNull()?.distance?.let { it <= 70.0 } == true
        val intermediateCardOffset by animateDpAsState(
            targetValue = if (reserveSpeedLimitSpace && !showRoadAlert) -(if (compactPhone) 46.dp else 60.dp) else 0.dp,
            animationSpec = tween(durationMillis = 180),
            label = "intermediateCardOffset"
        )
        Row(
            modifier = topCardWidthModifier
                .animateContentSize(animationSpec = tween(durationMillis = 180))
                .then(if (reserveSpeedLimitSpace || showRoadAlert) Modifier.padding(top = 3.dp) else Modifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showRoadAlert && guidance != null) {
                GatewayRoadGuidance(
                    guidance,
                    mapSettingsViewModel.isDarkMode,
                    compact = compactPhone,
                    modifier = Modifier.mapCalloutAvoidArea("nav_top_road_alert")
                )
            }
            Spacer(Modifier.weight(1f))
            if (reserveSpeedLimitSpace) {
                com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedLimitWithCorridor(mapSettingsViewModel.topSpeedLimit.value, dark = mapSettingsViewModel.isDarkMode)
            }
        }

        if (intermediateStopItems.isNotEmpty()) {
            if (currentItem != null) {
                Spacer(modifier = Modifier.height(0.dp))
                IntermediateStopPagerCard(
                    item = currentItem,
                    index = selectedStopIndex,
                    total = totalStops,
                    isLandscape = isLand,
                    compactHeight = compactPhone,
                    mapSettingsViewModel = mapSettingsViewModel,
                    modifier = cardWidthModifier.absoluteOffset(y = intermediateCardOffset).mapCalloutAvoidArea("nav_top_stop"),
                    onPrev = {
                        if (selectedStopIndex > 0) selectedStopIndex -= 1
                    },
                    onNext = {
                        if (selectedStopIndex < totalStops - 1) selectedStopIndex += 1
                    }
                )
            }
        } else if (intermediateStatusText.isNotBlank()) {
            Spacer(modifier = Modifier.height(0.dp))
            Box(
                modifier = Modifier
                    .then(cardWidthModifier)
                    .absoluteOffset(y = intermediateCardOffset)
                    .mapCalloutAvoidArea("nav_top_stop_status")
                    .clip(RoundedCornerShape(14.dp))
                    .background(mapSettingsViewModel.appColors.Primary600.copy(alpha = 0.92f))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = intermediateStatusText,
                    fontSize = if (isLand) 12.sp else 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = textMain.copy(alpha = 0.95f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }


    }
}

@Composable
private fun IntermediateStopPagerCard(
    item: IntermediateStopStatusItem,
    index: Int,
    total: Int,
    isLandscape: Boolean,
    compactHeight: Boolean,
    mapSettingsViewModel: MapSettingsViewModel,
    modifier: Modifier = Modifier,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    val elevation by animateDpAsState(
        targetValue = if (item.isActive) 4.dp else 2.dp,
        animationSpec = tween(durationMillis = 180),
        label = "intermediateStopCardElevation"
    )
    val baseBlue = mapSettingsViewModel.appColors.Primary500
    val cardBackground = if (mapSettingsViewModel.isDarkMode) mapSettingsViewModel.appColors.NavCardBackground else Color.White
    val primaryText = if (mapSettingsViewModel.isDarkMode) mapSettingsViewModel.appColors.NavTextPrimary else mapSettingsViewModel.appColors.Neutral900
    val secondaryText = if (mapSettingsViewModel.isDarkMode) mapSettingsViewModel.appColors.NavTextSecondary else Color(0xFF7890A8)
    val borderColor = if (mapSettingsViewModel.isDarkMode) mapSettingsViewModel.appColors.NavDivider else baseBlue.copy(alpha = 0.08f)
    val contentAlpha = if (item.isCompleted) 0.7f else 1f

    val nameSize = if (isLandscape || compactHeight) 12.sp else 14.sp
    val infoSize = if (isLandscape || compactHeight) 10.sp else 11.sp
    val numberSize = if (isLandscape || compactHeight) 11.sp else 12.sp
    val indicatorSize = if (isLandscape || compactHeight) 26.dp else 30.dp
    val verticalPadding = if (isLandscape || compactHeight) 6.dp else 8.dp
    val arrowSize = if (isLandscape || compactHeight) 22.dp else 24.dp
    val arrowArea = if (isLandscape || compactHeight) 28.dp else 30.dp
    val sideReserve = arrowArea - 6.dp
    val canPrev = index > 0
    val canNext = index < total - 1
    val showArrows = total > 1
    val startPadding = if (showArrows) sideReserve else 10.dp
    val endPadding = if (!showArrows) {
        10.dp
    } else if (isLandscape) {
        (arrowArea - 4.dp).coerceAtLeast(0.dp)
    } else {
        8.dp + sideReserve
    }
    val dragThresholdPx = with(LocalDensity.current) { 28.dp.toPx() }
    val arrowTint = baseBlue
    val arrowDisabledTint = baseBlue.copy(alpha = 0.35f)

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cardBackground,
        shadowElevation = elevation,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(total, index) {
                if (total <= 1) return@pointerInput
                var dragAccum = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                    onDragEnd = {
                        if (dragAccum > dragThresholdPx && canPrev) onPrev()
                        if (dragAccum < -dragThresholdPx && canNext) onNext()
                    }
                )
            }
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = startPadding,
                            top = verticalPadding,
                            end = endPadding,
                            bottom = 4.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(indicatorSize)
                            .clip(CircleShape)
                            .background(baseBlue),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.order.toString(),
                            fontSize = numberSize,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            lineHeight = numberSize,
                            textAlign = TextAlign.Center,
                            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            fontSize = nameSize,
                            fontWeight = FontWeight.Bold,
                            color = primaryText.copy(alpha = contentAlpha),
                            maxLines = if (isLandscape) 1 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${item.distanceText} • ${item.timeText}",
                            fontSize = infoSize,
                            fontWeight = FontWeight.Normal,
                            color = secondaryText.copy(alpha = contentAlpha),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (total > 1) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${index + 1}/$total",
                            fontSize = infoSize,
                            fontWeight = FontWeight.Medium,
                            color = secondaryText.copy(alpha = contentAlpha),
                            maxLines = 1
                        )
                    }
                }

            }

            if (showArrows) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(arrowArea)
                        .padding(start = 2.dp)
                        .clickable(enabled = canPrev) { onPrev() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.txt_previous_stop),
                        tint = if (canPrev) arrowTint else arrowDisabledTint,
                        modifier = Modifier.size(arrowSize)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(arrowArea)
                        .padding(end = 2.dp)
                        .clickable(enabled = canNext) { onNext() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.txt_next_stop),
                        tint = if (canNext) arrowTint else arrowDisabledTint,
                        modifier = Modifier.size(arrowSize)
                    )
                }
            }
        }
    }
}

@Composable
fun SpeedLimitWarning(speedLimit: String, modifier: Modifier = Modifier) {
    val isLandscape = isLandscape()
    val configuration = LocalConfiguration.current
    val compactPhone = !isLandscape && configuration.screenHeightDp < 700
    val size = when {
        isLandscape -> 50.dp
        compactPhone -> 46.dp
        else -> 60.dp
    }
    val fontSize = when {
        isLandscape -> 20.sp
        compactPhone -> 19.sp
        else -> 25.sp
    }
    val padding = 4.dp

    Box(
        modifier = modifier.size(size).padding(padding),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val radius = this.size.minDimension / 2
            drawCircle(color = Color(0xFFE53935), radius = radius, center = center)
            drawCircle(color = Color.White, radius = radius * 0.8f, center = center)
        }

        Text(
            text = speedLimit,
            style = TextStyle(
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                color = Color.Black
            ),
            textAlign = TextAlign.Center
        )
    }
}

internal fun applyVoiceGuidanceSetting(
    mapSettingsViewModel: MapSettingsViewModel,
    mapViewModel: MapViewModel,
    mode: String
) {
    mapSettingsViewModel.updateVoiceGuidanceMode(mode)
    applyVoiceGuidanceModeToRuntime(mode, mapViewModel)
}

/** Yönlendirme türünü kaydeder ve devam eden navigasyonda telefon ile Android Auto oynatıcılarına hemen uygular. */
internal fun applyGuidanceSoundTypeSetting(
    mapSettingsViewModel: MapSettingsViewModel,
    mapViewModel: MapViewModel?,
    type: String
) {
    mapSettingsViewModel.updateGuidanceSoundType(type)
    // Önceki türde çalmakta olan radar, koridor ve trafik kayıtları durdurulur; TTS kuyrukları aşağıda temizlenir.
    runCatching { phoneVoiceNarrator?.cancelVoices() }
    runCatching { carVoiceNarrator?.cancelVoices() }
    mapViewModel?.let { applyVoiceGuidanceModeToRuntime(mapSettingsViewModel.voiceGuidanceMode.value, it) }
}

internal fun applyVoiceGuidanceModeToRuntime(mode: String, mapViewModel: MapViewModel) {
    val normalized = VoiceGuidanceMode.normalize(mode)
    // Mode changes invalidate any queued guidance generated under the previous mode.
    runCatching { NavigationTtsManager.resetQueue(VoiceGuidanceSource.PHONE) }
    runCatching { NavigationTtsManager.resetQueue(VoiceGuidanceSource.CAR) }
    val enabled = VoiceGuidanceMode.isEnabled(normalized)
    runCatching { mapViewModel.runtime.navigationUsage?.applyVoiceGuidance(enabled) }
    runCatching { mapViewModel.runtime.navigationUsageAA?.applyVoiceGuidance(enabled) }
}

internal fun toggleVoiceGuidanceSetting(
    mapSettingsViewModel: MapSettingsViewModel,
    mapViewModel: MapViewModel
) {
    val currentMode = mapSettingsViewModel.voiceGuidanceMode.value
    val newMode = if (VoiceGuidanceMode.isEnabled(currentMode)) {
        VoiceGuidanceMode.OFF
    } else {
        val lastActive = sharedPreferencesManager?.getString("last_active_voice_mode", VoiceGuidanceMode.ALL)
            ?: VoiceGuidanceMode.ALL
        VoiceGuidanceMode.normalize(lastActive)
    }
    applyVoiceGuidanceSetting(mapSettingsViewModel, mapViewModel, newMode)
}

@Composable
fun IsRoutingStarted(mapViewModel: MapViewModel, mapSettingsViewModel: MapSettingsViewModel) {
    val isLandscape = isLandscape()
    val configuration = LocalConfiguration.current
    val compactPhone = !isLandscape && configuration.screenHeightDp < 700
    val portraitSpeedLimitTop = if (compactPhone) 25.dp else 37.dp
    val portraitHorizontalPadding = 10.dp
    val isOfflineEnabled = mapViewModel.isOfflineModeActive.value

    Box(modifier = Modifier.fillMaxSize()) {
        val recalculating = mapViewModel.navigationGuidancePending.value
        val distance = mapViewModel.dynamicManifestDistance.value.toDoubleOrNull()
        val waitingForFirstGuidance = !isOfflineEnabled && mapViewModel.gatewayGuidance.value == null &&
            (mapViewModel.dynamicManifestCommand.value.isBlank() ||
                distance == null || !distance.isFinite() || distance < 0.0)
        val guidancePending = recalculating || waitingForFirstGuidance
        // The corridor gauge hangs under the sign, so a corridor also shows the sign.
        val corridorHud = com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedEnforcementUi.corridorHud.value
        val showSpeedLimit = !guidancePending && mapSettingsViewModel.vehicleType.value != 2 &&
            ((mapSettingsViewModel.isTopSpeedMode.value && mapSettingsViewModel.topSpeedLimit.value != "") || corridorHud != null)
        if (guidancePending) {
            Row(
                modifier = Modifier.padding(top = if (isLandscape) 11.dp else if (compactPhone) 21.dp else 33.dp, start = 8.dp, end = 8.dp)
                    .then(if (isLandscape) Modifier.width((configuration.screenWidthDp * 0.40f).coerceIn(260f, 340f).dp) else Modifier.fillMaxWidth())
                    .mapCalloutAvoidArea("nav_guidance_pending")
                    .clip(RoundedCornerShape(20.dp)).background(mapSettingsViewModel.appColors.Primary700)
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.CircularProgressIndicator(
                    modifier = Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text(if (recalculating) stringResource(R.string.voice_guidance_route_recalculating) else stringResource(R.string.txt_preparing_guidance), color = Color.White,
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        } else if (!isOfflineEnabled) {
            NavigationInfoCard(
                manifestText = mapViewModel.dynamicManifestText.value,
                direction = run {
                    val dynamic = mapViewModel.dynamicManifestCommand.value
                    if (dynamic.isNotEmpty()) dynamic else {
                        val instructions = mapViewModel.runtime.navigationResult?.instructions
                        if (instructions != null && instructions.size() > 0) {
                            instructions.get(0).streetName
                        } else ""
                    }
                },
                distance = mapViewModel.dynamicManifestDistance.value,
                mapSettingsViewModel = mapSettingsViewModel,
                mapViewModel = mapViewModel,
                reserveSpeedLimitSpace = showSpeedLimit && !isLandscape
            )
        }

        if (isLandscape && showSpeedLimit) {
            com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedLimitWithCorridor(
                speedLimit = mapSettingsViewModel.topSpeedLimit.value,
                dark = mapSettingsViewModel.isDarkMode,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 8.dp)
            )
        } else if (showSpeedLimit && isOfflineEnabled) {
            com.basarsoft.connectedyolbil.screens.map.enforcement.SpeedLimitWithCorridor(
                speedLimit = mapSettingsViewModel.topSpeedLimit.value,
                dark = mapSettingsViewModel.isDarkMode,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = portraitSpeedLimitTop)
                    .padding(horizontal = portraitHorizontalPadding)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavigationInfoBar(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    modifier: Modifier = Modifier,
    onBottomBarTopInWindowChanged: (Float) -> Unit = {}
) {
    var isBottomSheetVisible by remember { mutableStateOf(false) }
    val bottomSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val coroutineScope = rememberCoroutineScope()
    val isLandscape = isLandscape()
    val configuration = LocalConfiguration.current
    val isCompact = isLandscape ||
        configuration.screenHeightDp <= 720 ||
        configuration.screenWidthDp <= 360
    val voiceEnabled = VoiceGuidanceMode.isEnabled(mapSettingsViewModel.voiceGuidanceMode.value)
    val controls = controlPalette(mapSettingsViewModel.isDarkMode)
    val barBg = controls.bar
    val textColor = Color.White
    val iconColor = Color.White
    val groupSpacing = when {
        isLandscape -> 4.dp
        isCompact -> 6.dp
        else -> 12.dp
    }
    val outerHorizontalPadding = if (isCompact) 10.dp else 16.dp
    val outerVerticalPadding = when {
        isLandscape -> 4.dp
        isCompact -> 8.dp
        else -> 16.dp
    }
    val actionShape = RoundedCornerShape(if (isCompact) 12.dp else 14.dp)
    val actionPadding = PaddingValues(if (isCompact) 7.dp else 10.dp)
    val actionIconSize = if (isCompact) 18.dp else 22.dp
    val utilityButtonSize = if (isCompact) 42.dp else 48.dp
    val isOfflineEnabled = mapViewModel.isOfflineModeActive.value

    if (isLandscape) {
        LandscapeNavigationBar(mapViewModel, mapSettingsViewModel, modifier.mapCalloutAvoidArea("nav_landscape_bar"),
            onBarTopChanged = onBottomBarTopInWindowChanged,
            onStop = {
                coroutineScope.launch {
                    isBottomSheetVisible = true
                    bottomSheetState.show()
                }
            })
    } else Column(
        modifier = modifier.padding(
            horizontal = outerHorizontalPadding,
            vertical = outerVerticalPadding
        ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                // Each control is its own callout avoid area: the gaps between them stay free map.
                modifier = Modifier.weight(1f).wrapContentWidth(Alignment.Start),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(groupSpacing)
            ) {
                if (mapSettingsViewModel.developerMode && !mapSettingsViewModel.developerVideoMode) {
                    ElevatedButton(
                        modifier = Modifier.mapCalloutAvoidArea("nav_left_ar"),
                        onClick = { mapViewModel.changeArNavigation.value = true },
                        shape = actionShape,
                        contentPadding = actionPadding,
                        border = BorderStroke(1.dp, controls.border),
                        colors = ButtonDefaults.buttonColors(containerColor = controls.surface, contentColor = controls.foreground)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_arcamera),
                            contentDescription = "AR",
                            tint = controls.foreground,
                            modifier = Modifier.size(actionIconSize)
                        )
                    }
                }

                if (mapSettingsViewModel.developerMode && mapViewModel.isRoutingStarted.value &&
                    (!mapSettingsViewModel.developerVideoMode || !mapViewModel.isSimulationRunning.value)) {
                    Column(
                        modifier = Modifier.mapCalloutAvoidArea("nav_left_developer"),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(if (isCompact) 4.dp else 8.dp)
                    ) {
                        DeveloperSimulationButton(
                            mapViewModel = mapViewModel,
                            mapSettingsViewModel = mapSettingsViewModel,
                            modifier = Modifier.align(Alignment.Start),
                            compact = true
                        )
                        DeveloperMaxSnapSlider(
                            mapViewModel = mapViewModel,
                            mapSettingsViewModel = mapSettingsViewModel,
                            modifier = Modifier.align(Alignment.Start)
                        )
                        if (mapViewModel.isSimulationRunning.value) {
                            DeveloperSimulationPedals(
                                mapViewModel = mapViewModel,
                                mapSettingsViewModel = mapSettingsViewModel,
                                modifier = Modifier.align(Alignment.Start)
                            )
                            DeveloperRadarJumpButton(
                                mapViewModel = mapViewModel,
                                mapSettingsViewModel = mapSettingsViewModel,
                                modifier = Modifier.align(Alignment.Start)
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .mapCalloutAvoidArea("nav_left_incident")
                        .size(utilityButtonSize)
                        .clickable { mapViewModel.openIncidentReportSheet() },
                    shape = actionShape,
                    color = controls.surface,
                    shadowElevation = 3.dp,
                    border = BorderStroke(1.dp, controls.border)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_danger),
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(if (isCompact) 25.dp else 30.dp)
                        )
                    }
                }

                Surface(
                    modifier = Modifier.mapCalloutAvoidArea("nav_left_overview").size(utilityButtonSize).clickable {
                        mapViewModel.isRouteOverview.value = !mapViewModel.isRouteOverview.value
                        if (mapViewModel.isRouteOverview.value) {
                            mapViewModel.runtime.navigationUsage?.showRouteOverview(mapViewModel)
                        } else {
                            mapViewModel.runtime.navigationUsage?.focusUserAgain(mapViewModel)
                        }
                    },
                    shape = actionShape,
                    color = if (mapViewModel.isRouteOverview.value) controls.active else controls.surface,
                    shadowElevation = 3.dp,
                    border = BorderStroke(1.dp, controls.border)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.full),
                            contentDescription = stringResource(R.string.txt_route_overview),
                            tint = if (mapViewModel.isRouteOverview.value) Color.White else controls.foreground,
                            modifier = Modifier.size(if (isCompact) 20.dp else 24.dp)
                        )
                    }
                }

                val currentSpeed = mapSettingsViewModel.currentSpeed.value
                val speedLimit = mapSettingsViewModel.topSpeedLimit.value.toIntOrNull() ?: 0
                val isSpeeding = currentSpeed > speedLimit
                val textIconColor = if (isSpeeding) {
                    if (mapSettingsViewModel.isDarkMode) Color(0xFFFFB4BD) else Color(0xFFB3263C)
                } else {
                    controls.foreground
                }
                val vehicleType = mapSettingsViewModel.vehicleType.value
                val vehicleIcon = when (vehicleType) {
                    0 -> R.drawable.ic_car
                    1 -> R.drawable.ic_truck
                    2 -> R.drawable.person
                    else -> R.drawable.ic_car
                }

                if (mapViewModel.isDeviceOrientationFocused.value) {
                    Row(
                        modifier = Modifier
                            .mapCalloutAvoidArea("nav_left_speed")
                            .background(controls.surface, RoundedCornerShape(14.dp))
                            .border(1.dp, if (isSpeeding) textIconColor else controls.border, RoundedCornerShape(14.dp))
                            .padding(
                                horizontal = if (isCompact) 10.dp else 14.dp,
                                vertical = if (isCompact) 7.dp else 10.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            painter = painterResource(id = vehicleIcon),
                            contentDescription = stringResource(R.string.txt_vehicle_icon),
                            tint = textIconColor,
                            modifier = Modifier.size(if (isCompact) 18.dp else 22.dp)
                        )
                        Spacer(modifier = Modifier.width(if (isCompact) 5.dp else 8.dp))
                        Text(
                            text = "$currentSpeed km",
                            color = textIconColor,
                            fontSize = if (isCompact) 13.sp else 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                } else {
                    Box(Modifier.mapCalloutAvoidArea("nav_left_recenter")) {
                        NavigationRecenterButton(
                            mapViewModel = mapViewModel,
                            mapSettingsViewModel = mapSettingsViewModel
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f).wrapContentWidth(Alignment.End).mapCalloutAvoidArea("nav_right_controls"),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(groupSpacing)
            ) {
                VoiceToggleButton(
                    voiceEnabled = voiceEnabled,
                    mapSettingsViewModel = mapSettingsViewModel,
                    mapViewModel = mapViewModel,
                    compact = isCompact
                )

                ElevatedButton(
                    onClick = {
                        mapViewModel.isRouteSearchVisible.value = true
                    },
                    shape = actionShape,
                    contentPadding = actionPadding,
                    border = BorderStroke(1.dp, controls.border),
                    colors = ButtonDefaults.buttonColors(containerColor = controls.surface, contentColor = controls.foreground)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.search1),
                        contentDescription = stringResource(id = R.string.txt_search_along_route),
                        tint = controls.foreground,
                        modifier = Modifier.size(actionIconSize)
                    )
                }

                PoiSearchClearChip(
                    mapViewModel = mapViewModel,
                    mapSettingsViewModel = mapSettingsViewModel,
                    compact = isCompact
                )

            }
        }

        Spacer(modifier = Modifier.height(if (isCompact) 6.dp else 12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coordinates ->
                    onBottomBarTopInWindowChanged(coordinates.positionInWindow().y)
                }
                .mapCalloutAvoidArea("nav_bottom_bar")
                .clip(RoundedCornerShape(if (isCompact) 18.dp else 24.dp))
                .background(barBg)
                .padding(
                    vertical = if (isCompact) 9.dp else 14.dp,
                    horizontal = if (isCompact) 14.dp else 20.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_expand),
                contentDescription = stringResource(id = R.string.txt_expand),
                tint = iconColor,
                modifier = Modifier.size(if (isCompact) 28.dp else 32.dp).clickable {
                    mapViewModel.updateCurrentSheetState(com.basarsoft.connectedyolbil.constants.Enums.SheetType.SHEET_MANIFEST_LIST)
                }
            )
            if (!isOfflineEnabled) {
                Text(
                    text = mapViewModel.totalTime.value,
                    color = textColor,
                    fontSize = if (isCompact) 16.sp else 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    text = "${mapViewModel.totalDistance.value} - ${mapViewModel.arrivalTime.value}",
                    color = textColor,
                    fontSize = if (isCompact) 16.sp else 20.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(id = R.string.txt_close),
                tint = controls.closeForeground,
                modifier = Modifier
                    .size(if (isCompact) 28.dp else 32.dp)
                    .background(controls.closeBackground, RoundedCornerShape(50))
                    .clickable {
                        coroutineScope.launch {
                            isBottomSheetVisible = true
                            bottomSheetState.show()
                        }
                    }
                    .padding(if (isCompact) 5.dp else 6.dp)
            )
        }
    }

    if (isBottomSheetVisible) {
        RouteStopConfirmationSheet(
            isVisible = isBottomSheetVisible,
            onDismiss = { isBottomSheetVisible = false },
            sheetState = bottomSheetState,
            mapViewModel = mapViewModel,
            mapSettingsViewModel = mapSettingsViewModel
        )
    }
}

@Composable
internal fun PoiSearchClearChip(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    compact: Boolean = false
) {

    val sheet = mapViewModel.currentSheet.value
    if (
        mapViewModel.hasPoisOnMap.value &&
        sheet != com.basarsoft.connectedyolbil.constants.Enums.SheetType.SHEET_ROUTE_POI_RESULTS &&
        sheet != com.basarsoft.connectedyolbil.constants.Enums.SheetType.SHEET_ROUTE_STOP_CONFIRM
    ) {
        val controls = controlPalette(mapSettingsViewModel.isDarkMode)
        val label = mapViewModel.selectedCategoryLabel.value
        ElevatedButton(
            onClick = { stopNavigationAndClearPoiData(mapViewModel, clearSearchText = false) },
            shape = RoundedCornerShape(if (compact) 12.dp else 14.dp),
            contentPadding = PaddingValues(
                horizontal = if (compact) 10.dp else 12.dp,
                vertical = if (compact) 6.dp else 8.dp
            ),
            border = BorderStroke(1.dp, controls.border),
            colors = ButtonDefaults.buttonColors(containerColor = controls.surface, contentColor = controls.foreground)
        ) {
            if (!label.isNullOrBlank()) {
                Text(
                    text = label,
                    fontSize = if (compact) 13.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 120.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.txt_clear_pois),
                tint = controls.foreground,
                modifier = Modifier.size(if (compact) 18.dp else 20.dp)
            )
        }
    }
}

@Composable
fun NavigationRecenterButton(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    modifier: Modifier = Modifier
) {
    val controls = controlPalette(mapSettingsViewModel.isDarkMode)
    ElevatedButton(
        onClick = {
            mapViewModel.runtime.navigationUsage?.focusUserAgain(mapViewModel)
        },
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, controls.border),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        colors = ButtonDefaults.elevatedButtonColors(
            containerColor = controls.surface,
            contentColor = controls.foreground
        )
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_direction),
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(id = R.string.txt_recenter),
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun VoiceToggleButton(
    voiceEnabled: Boolean,
    mapSettingsViewModel: MapSettingsViewModel,
    mapViewModel: MapViewModel,
    compact: Boolean = false
) {
    val controls = controlPalette(mapSettingsViewModel.isDarkMode)
    ElevatedButton(
        onClick = { toggleVoiceGuidanceSetting(mapSettingsViewModel, mapViewModel) },
        shape = RoundedCornerShape(if (compact) 12.dp else 14.dp),
        contentPadding = PaddingValues(if (compact) 7.dp else 10.dp),
        border = BorderStroke(1.dp, if (voiceEnabled) controls.active else controls.border),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (voiceEnabled) controls.active else controls.surface,
            contentColor = if (voiceEnabled) Color.White else controls.foreground)
    ) {
        Icon(
            painter = painterResource(id = if (voiceEnabled) R.drawable.ic_speaker else R.drawable.ic_speaker_off),
            contentDescription = stringResource(
                id = if (voiceEnabled) R.string.txt_voice_guidance_on else R.string.txt_voice_guidance_off
            ),
            tint = if (voiceEnabled) Color.White else controls.foreground,
            modifier = Modifier.size(if (compact) 18.dp else 22.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RouteStopConfirmationSheet(
    isVisible: Boolean,
    onDismiss: () -> Unit,
    sheetState: SheetState,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    if (!isVisible) return

    val lastStopIndex = if (mapViewModel.isRoutingStarted.value && !mapViewModel.isCarMode.value) {
        lastPendingIntermediateStopIndex(mapViewModel)
    } else {
        -1
    }
    val canRemoveStop = lastStopIndex >= 0

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        if (canRemoveStop) R.string.txt_exit_navigation_question else R.string.txt_exit_confirmation
                    ),
                    color = mapSettingsViewModel.appColors.Neutral950,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                thickness = 1.dp,
                color = Color.LightGray,
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                OutlinedButton(
                    onClick = {
                        if (canRemoveStop) {
                            removeLastIntermediateStopDuringNavigation(mapViewModel)
                        }
                        onDismiss()
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = mapSettingsViewModel.appColors.Primary500
                    )
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.close_two),
                        contentDescription = stringResource(
                            if (canRemoveStop) R.string.txt_remove_stop else R.string.txt_exit_route
                        )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            id = if (canRemoveStop) R.string.txt_remove_stop else R.string.txt_cancel
                        ),
                        color = mapSettingsViewModel.appColors.AccentForeground
                    )
                }

                Button(
                    onClick = {
                        mapViewModel.updateCurrentSheetState(com.basarsoft.connectedyolbil.constants.Enums.SheetType.SHEET_SELECT_SEARCHBAR)
                        mapViewModel.updateRoutingState(false)
                        mapViewModel.updateIsRoutingStartedState(false)
                        stopNavigationAndClearData(mapViewModel)
                        mapSettingsViewModel.isNavigationInfoVisible.value = false
                        onDismiss()
                    },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = mapSettingsViewModel.appColors.Primary500)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.out),
                        tint = mapSettingsViewModel.appColors.Neutral50,
                        contentDescription = stringResource(R.string.txt_end_route),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            id = if (canRemoveStop) R.string.txt_exit_navigation else R.string.text_route_stop
                        ),
                        color = mapSettingsViewModel.appColors.Neutral50,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
fun NavigationProgressLine(
    currentDistanceText: String,
    initialDistanceInMeters: Int,
    modifier: Modifier = Modifier
) {
    val parsedCurrentMeters = parseDistanceToMeters(currentDistanceText)
    val currentMeters = parsedCurrentMeters.coerceIn(0, initialDistanceInMeters)
    val progress = if (initialDistanceInMeters > 0 && parsedCurrentMeters > 0) {
        1f - (currentMeters / initialDistanceInMeters.toFloat())
    } else {
        0f
    }
    val animatedOffset by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 500),
        label = "progress"
    )
    val lineHeight = 4.dp
    val dotSize = 6.dp
    val dotOffsetY = -(dotSize / 2 - lineHeight / 2) + 1.dp
    var lineWidthPx by remember { mutableStateOf(0f) }

    Box(
        modifier = modifier
            .height(dotSize * 2)
            .fillMaxWidth()
            .onGloballyPositioned { lineWidthPx = it.size.width.toFloat() },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(lineHeight)
                .align(Alignment.CenterStart)
                .background(Color(0xFFFFA500), RoundedCornerShape(2.dp))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction = animatedOffset)
                .height(lineHeight)
                .align(Alignment.CenterStart)
                .background(Color(0xFF4CAF50), RoundedCornerShape(2.dp))
        )
        Box(
            modifier = Modifier
                .size(dotSize)
                .absoluteOffset(
                    x = with(LocalDensity.current) {
                        (animatedOffset * lineWidthPx).toDp() - (dotSize / 2)
                    },
                    y = dotOffsetY
                )
                .background(Color.Red, shape = CircleShape)
                .border(1.dp, Color.White, shape = CircleShape)
        )
    }
}

@Composable
fun NavigationInfoInPip(mapViewModel: MapViewModel) {
    val rememberedMapView = remember(mapViewModel.runtime.mapView) {
        (mapViewModel.runtime.mapView?.parent as? ViewGroup)?.removeView(mapViewModel.runtime.mapView)
        mapViewModel.runtime.mapView
    }

    Box(modifier = Modifier.fillMaxSize()) {
        rememberedMapView?.let { mapView ->
            AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 6.dp, top = 6.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.75f))
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .zIndex(1f)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    painter = painterResource(id = getIconForDirection(mapViewModel.dynamicManifestCommand.value)),
                    contentDescription = mapViewModel.dynamicManifestCommand.value,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Column {
                    Text(
                        text = mapViewModel.dynamicManifestText.value,
                        color = Color.White,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                    Text(
                        text = mapViewModel.arrivalTime.value,
                        color = Color.LightGray,
                        fontSize = 10.sp
                    )
                }
            }
        }
    }
}
