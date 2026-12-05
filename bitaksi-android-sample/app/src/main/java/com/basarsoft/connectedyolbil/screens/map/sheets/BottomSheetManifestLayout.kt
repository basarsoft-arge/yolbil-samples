package com.basarsoft.connectedyolbil.screens.map.sheets

// Navigasyon manifest listesinin bottom sheet yerleşimini üretir.

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import com.basarsoft.connectedyolbil.support.device.isLandscape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.components.GatewayRoadWarningCards
import com.basarsoft.connectedyolbil.screens.map.navigation.getDirectionText
import com.basarsoft.connectedyolbil.screens.map.navigation.getIconForDirection
import com.basarsoft.connectedyolbil.screens.map.navigation.getIconForTurkishDirection
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.ui.theme.AppColorSet
import com.basarsoft.yolbil.navigation.TurnCommandEnum
import com.basarsoft.yolbil.routing.NavigationResult
import java.text.DecimalFormat

class BottomSheetManifestLayout(
    private val navigationResult: NavigationResult,
    private val mapSettingsViewModel: MapSettingsViewModel,
    private val mapViewModel: MapViewModel,
    private val onRequestClose: () -> Unit
) {
    private data class ManifestRow(
        val text: String,
        val distanceMeters: Double,
        // Adımın manevra kodu (ikon için); metin sunucudan gelir ve dile göre değişebilir.
        val command: String? = null,
        // Gateway manevrasının yönü (otoyol giriş/çıkış ikonunun tarafı), canlı manevra panelindeki gibi.
        val modifier: String = ""
    )

    /** Adımın Gateway manevra yönü ("left", "slight_right" vb.), yoksa boş. */
    private fun stepModifier(item: com.basarsoft.yolbil.routing.RoutingInstruction): String = runCatching {
        val tag = item.geometryTag
        if (!tag.containsObjectKey("gateway")) "" else tag.getObjectElement("gateway").getObjectElement("maneuver").getObjectElement("modifier").string.orEmpty()
    }.getOrDefault("")

    /** Adımın ilk manevra kodu (bağlaçlar hariç), yoksa null. */
    private fun stepCommand(item: com.basarsoft.yolbil.routing.RoutingInstruction): String? {
        val tag = item.geometryTag
        if (!tag.containsObjectKey("commands")) return null
        val codes = tag.getObjectElement("commands")
        for (index in 0 until codes.arraySize) {
            val command = runCatching { TurnCommandEnum.swigToEnum(codes.getArrayElement(index).long.toInt()) }.getOrNull() ?: continue
            when (command) {
                TurnCommandEnum.TURN_COMMAND_NO_COMMAND, TurnCommandEnum.TURN_COMMAND_THEN,
                TurnCommandEnum.TURN_COMMAND_AFTERWARDS, TurnCommandEnum.TURN_COMMAND_ALONG -> continue
                else -> return command.name
            }
        }
        return null
    }

    @Composable
    fun BottomSheetContent() {
        val colors = mapSettingsViewModel.appColors

        if (isLandscape()) {
            Column(Modifier.fillMaxSize().background(colors.NavSheetBackground)
                .statusBarsPadding().navigationBarsPadding()) {
                ManifestHeader(colors)
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.width(190.dp).fillMaxHeight().verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!mapViewModel.isOfflineModeActive.value) CurrentManeuverCard(colors)
                        SpeedBadge(colors)
                    }
                    VerticalDivider(color = colors.NavDivider)
                    NavigationDirectionsList(colors, Modifier.weight(1f).fillMaxHeight())
                }
                RouteSummaryBar(colors)
            }
            return
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.NavSheetBackground)
        ) {
            ManifestHeader(colors)

            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                if (!mapViewModel.isOfflineModeActive.value) {
                    CurrentManeuverCard(colors)
                    Spacer(modifier = Modifier.height(12.dp))
                }
                SpeedBadge(colors)
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(thickness = 0.5.dp, color = colors.NavDivider)

            NavigationDirectionsList(
                colors = colors,
                modifier = Modifier.weight(1f)
            )

            RouteSummaryBar(colors)
        }
    }

    @Composable
    private fun ManifestHeader(colors: AppColorSet) {
        val compact = isLandscape()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 44.dp else 56.dp)
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.txt_manifest_title),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.NavTextPrimary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = if (compact) 0.dp else 6.dp)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(y = if (compact) 0.dp else 6.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(colors.NavCloseBackground)
                    .clickable(onClick = onRequestClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.txt_close),
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    @Composable
    private fun CurrentManeuverCard(colors: AppColorSet) {
        val compact = isLandscape()
        val direction = mapViewModel.dynamicManifestCommand.value.ifEmpty {
            val instructions = navigationResult.instructions
            if (instructions.size() > 0) instructions.get(0).streetName else ""
        }
        val distanceText = mapViewModel.dynamicManifestDistance.value.toIntOrNull()
            ?.let { formatManeuverDistance(it) }
            ?: "-"
        val directionUpper = direction.uppercase()
        val isFinalCommand = directionUpper.contains("DESTINATION")
        val activeIndex = mapViewModel.staticManifestCurrentIndex.value
        val totalInstructions = navigationResult.instructions.size().toInt()
        val isAtEnd = activeIndex != null && totalInstructions > 0 && activeIndex >= totalInstructions - 1
        val nextIcon = mapViewModel.nextCommandIcon.value
        val showNext = !compact && direction.isNotEmpty() && !isFinalCommand && !isAtEnd && nextIcon != null

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.NavCardBackground)
                .padding(horizontal = if (compact) 10.dp else 18.dp, vertical = if (compact) 12.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 40.dp else 64.dp)
                    .clip(CircleShape)
                    .background(colors.NavAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = getIconForDirection(direction)),
                    contentDescription = direction,
                    tint = colors.NavOnAccent,
                    modifier = Modifier.size(if (compact) 26.dp else 36.dp)
                )
            }

            Spacer(modifier = Modifier.width(if (compact) 8.dp else 16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = distanceText,
                    fontSize = if (compact) 20.sp else 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.NavTextPrimary,
                    maxLines = 1
                )
                Text(
                    text = mapViewModel.dynamicManifestText.value,
                    fontSize = if (compact) 13.sp else 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.NavTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = getDirectionText(direction),
                    fontSize = if (compact) 11.sp else 13.sp,
                    color = colors.NavTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (showNext) {
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.txt_then),
                        fontSize = 12.sp,
                        color = colors.NavTextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Icon(
                        painter = painterResource(id = nextIcon!!),
                        contentDescription = stringResource(R.string.txt_then),
                        tint = colors.NavTextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun SpeedBadge(colors: AppColorSet) {
        val compact = isLandscape()
        val currentSpeed = mapSettingsViewModel.currentSpeed.value
        val speedLimit = mapSettingsViewModel.topSpeedLimit.value.toIntOrNull()?.takeIf { it > 0 }
        val guidance = mapViewModel.gatewayGuidance.value
        val showSpeedLimit = speedLimit != null &&
            mapSettingsViewModel.isTopSpeedMode.value &&
            mapSettingsViewModel.vehicleType.value != 2
        val isSpeeding = showSpeedLimit && currentSpeed > speedLimit!!
        val badgeShape = RoundedCornerShape(14.dp)

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .height(if (compact) 48.dp else 60.dp)
                    .widthIn(min = if (compact) 80.dp else 92.dp)
                    .clip(badgeShape)
                    .background(colors.NavSpeedBackground)
                    .border(
                        width = if (isSpeeding) 2.dp else 0.5.dp,
                        color = if (isSpeeding) colors.NavSpeeding else colors.NavDivider,
                        shape = badgeShape
                    )
                    .padding(horizontal = if (compact) 8.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = currentSpeed.toString(),
                    fontSize = if (compact) 24.sp else 32.sp,
                    lineHeight = if (compact) 26.sp else 32.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isSpeeding) colors.NavSpeeding else colors.NavSpeedText
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "km/h",
                    fontSize = 13.sp,
                    color = colors.NavTextSecondary,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }

            if (showSpeedLimit) {
                Spacer(modifier = Modifier.width(10.dp))
                SpeedLimitSign(speedLimit!!, colors)
                if (guidance?.alerts?.isNotEmpty() == true && mapSettingsViewModel.roadSignCardEnabled.value) {
                    Spacer(modifier = Modifier.width(8.dp))
                    GatewayRoadWarningCards(
                        data = guidance,
                        compact = compact,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    @Composable
    private fun SpeedLimitSign(speedLimit: Int, colors: AppColorSet) {
        val compact = isLandscape()
        Box(
            modifier = Modifier
                .size(if (compact) 48.dp else 60.dp)
                .shadow(3.dp, CircleShape)
                .background(colors.NavSpeedLimitFill, CircleShape)
                .border(6.dp, colors.NavSpeedLimitRing, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = speedLimit.toString(),
                fontSize = if (speedLimit >= 100) 20.sp else 24.sp,
                fontWeight = FontWeight.ExtraBold,
                color = colors.NavSpeedLimitText
            )
        }
    }

    @Composable
    fun NavigationDirectionsList(colors: AppColorSet, modifier: Modifier = Modifier) {
        val instructions = navigationResult.instructions
        val rows = List(instructions.size().toInt()) { index ->
            val item = instructions.get(index)
            ManifestRow(
                text = item.instruction,
                distanceMeters = item.distance,
                command = stepCommand(item),
                modifier = stepModifier(item)
            )
        }
        val activeIndex = mapViewModel.staticManifestCurrentIndex.value ?: -1
        val listState = rememberLazyListState()

        LaunchedEffect(activeIndex) {
            if (activeIndex in rows.indices) listState.animateScrollToItem(activeIndex)
        }

        LazyColumn(
            state = listState,
            modifier = modifier.fillMaxWidth()
        ) {
            itemsIndexed(rows) { index, row ->
                DirectionListItem(
                    row = row,
                    order = index + 1,
                    isActive = activeIndex == index,
                    isCompleted = activeIndex > 0 && index < activeIndex,
                    colors = colors
                )
                if (index != rows.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colors.NavDivider,
                        modifier = Modifier.padding(start = 76.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun DirectionListItem(
        row: ManifestRow,
        order: Int,
        isActive: Boolean,
        isCompleted: Boolean,
        colors: AppColorSet
    ) {
        val compact = isLandscape()
        val contentAlpha = if (isCompleted) 0.55f else 1f
        val primaryText = colors.NavTextPrimary.copy(alpha = contentAlpha)
        val secondaryText = colors.NavTextSecondary.copy(alpha = contentAlpha)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = if (compact) 68.dp else 88.dp)
                .background(if (isActive) colors.NavActiveRowBackground else Color.Transparent)
                .padding(horizontal = if (compact) 10.dp else 16.dp, vertical = if (compact) 8.dp else 12.dp)
        ) {
            val circleModifier = Modifier
                .size(if (compact) 34.dp else 44.dp)
                .clip(CircleShape)
                .then(
                    when {
                        isActive -> Modifier.background(colors.NavAccent)
                        isCompleted -> Modifier.background(colors.NavSuccess)
                        else -> Modifier.border(1.5.dp, colors.NavIconOutline, CircleShape)
                    }
                )
            Box(modifier = circleModifier, contentAlignment = Alignment.Center) {
                if (isCompleted) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = colors.NavOnAccent,
                        modifier = Modifier.size(22.dp)
                    )
                } else if (!mapViewModel.isOfflineModeActive.value) {
                    Icon(
                        painter = painterResource(id = row.command?.let { getIconForDirection(it, row.modifier) }?.takeIf { it != 0 && it != R.drawable.ic_no_maneuver }
                            ?: getIconForTurkishDirection(row.text)),
                        contentDescription = row.text,
                        tint = if (isActive) colors.NavOnAccent else primaryText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(if (compact) 10.dp else 16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.text,
                    fontSize = if (compact) 14.sp else 16.sp,
                    lineHeight = if (compact) 18.sp else 21.sp,
                    fontWeight = FontWeight.Medium,
                    color = primaryText,
                    softWrap = true
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MetaItem(
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        text = formatStepDistance(row.distanceMeters),
                        color = secondaryText
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = order.toString(),
                fontSize = 13.sp,
                color = secondaryText
            )
        }
    }

    @Composable
    private fun MetaItem(icon: ImageVector, text: String, color: Color) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = text, fontSize = 13.sp, color = color, maxLines = 1)
        }
    }

    @Composable
    private fun RouteSummaryBar(colors: AppColorSet) {
        val compact = isLandscape()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.NavBottomBarBackground)
        ) {
            HorizontalDivider(thickness = 0.5.dp, color = colors.NavDivider)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(if (compact) 52.dp else 72.dp)
                    .padding(vertical = if (compact) 4.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SummaryColumn(
                    icon = Icons.Outlined.Directions,
                    value = mapViewModel.totalDistance.value,
                    label = stringResource(R.string.txt_manifest_remaining),
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    thickness = 0.5.dp,
                    color = colors.NavDivider,
                    modifier = Modifier.fillMaxHeight()
                )
                SummaryColumn(
                    icon = Icons.Outlined.Schedule,
                    value = mapViewModel.totalTime.value,
                    label = stringResource(R.string.txt_manifest_duration),
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
                VerticalDivider(
                    thickness = 0.5.dp,
                    color = colors.NavDivider,
                    modifier = Modifier.fillMaxHeight()
                )
                SummaryColumn(
                    icon = Icons.Outlined.Flag,
                    value = mapViewModel.arrivalTime.value,
                    label = stringResource(R.string.txt_manifest_arrival),
                    colors = colors,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    @Composable
    private fun SummaryColumn(
        icon: ImageVector,
        value: String,
        label: String,
        colors: AppColorSet,
        modifier: Modifier = Modifier
    ) {
        val compact = isLandscape()
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = colors.NavAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = value.ifBlank { "-" },
                    fontSize = if (compact) 16.sp else 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.NavTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = if (compact) 10.sp else 12.sp,
                color = colors.NavTextSecondary
            )
        }
    }

    private fun formatManeuverDistance(meters: Int): String = when {
        meters <= 0 -> ""
        meters >= 1000 -> String.format("%.1f km", meters / 1000.0)
        else -> "${(meters / 10) * 10} m"
    }

    private fun formatStepDistance(meters: Double): String = when {
        meters < 1000 -> "${meters.toInt()} m"
        else -> "${DecimalFormat("#.#").format(meters / 1000)} km"
    }

}
