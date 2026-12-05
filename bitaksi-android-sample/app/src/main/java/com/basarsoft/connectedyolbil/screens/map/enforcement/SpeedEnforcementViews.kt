package com.basarsoft.connectedyolbil.screens.map.enforcement

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.components.SpeedLimitWarning
import com.basarsoft.connectedyolbil.ui.theme.AppColorSet
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.roundToInt

private val CorridorStripe = Color(0xFFF2B544)
private val LimitRed = Color(0xFFD93025)
private val SignText = Color(0xFF16263D)

/** Enforcement colours for the light and dark app theme. The speed-limit sign stays white in both. */
private class EnforcementPalette(dark: Boolean) {
    val corridor = if (dark) Color(0xFFF2B544) else Color(0xFFB45309)
    val corridorSoft = if (dark) Color(0xFF3A2A12) else Color(0xFFFFF4E2)
    val corridorText = if (dark) Color(0xFFF2B544) else Color(0xFF7A3E06)
    val radar = if (dark) Color(0xFFF28B82) else Color(0xFFB3261E)
    val radarSoft = if (dark) Color(0xFF3B1F1E) else Color(0xFFFDECEA)
    val radarText = if (dark) Color(0xFFF28B82) else Color(0xFFA3201A)
    val hudSurface = if (dark) Color(0xFF26394B) else Color.White
    val hudText = if (dark) Color(0xFFEDF4FB) else Color(0xFF16263D)
    val hudLabel = if (dark) Color(0xFF9BAFC1) else Color(0xFF5B6B80)
    val hudDivider = if (dark) Color(0xFF344B60) else Color(0xFFE4E7EC)
    val hudOverDivider = if (dark) Color(0xFF5A2E2C) else Color(0xFFF3C9C5)
    val averageMissing = if (dark) Color(0xFF6B7F92) else Color(0xFF9BA3AF)
    val averageOver = if (dark) Color(0xFFFF6B60) else Color(0xFFC5221F)
    val averageOk = if (dark) Color(0xFF4ADE80) else Color(0xFF15803D)
}

/** "450 m" below one kilometre, otherwise "1,2 km" / "97 km". */
private fun formatDistance(meters: Double): String = when {
    meters < 995 -> "${((meters / 10).roundToInt() * 10).coerceAtLeast(0)} m"
    meters < 9950 -> String.format(Locale.getDefault(), "%.1f km", meters / 1000)
    else -> "${(meters / 1000).roundToInt()} km"
}

@Composable
private fun formatMinutes(seconds: Double): String =
    if (seconds < 60) stringResource(R.string.enf_seconds, seconds.roundToInt()) // Short corridors: never "0 dk".
    else stringResource(R.string.enf_minutes, (seconds / 60).roundToInt())

@Composable
private fun CameraGlyph(color: Color, background: Color, size: Dp = 24.dp, ring: Color? = null) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(background)
            .then(if (ring != null) Modifier.border(2.dp, ring, CircleShape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.5f)) {
            val w = this.size.width
            val h = this.size.height
            drawRoundRect(color, topLeft = Offset(0f, h * 0.2f), size = Size(w, h * 0.7f), cornerRadius = CornerRadius(w * 0.15f))
            drawCircle(background, radius = w * 0.18f, center = Offset(w / 2, h * 0.56f))
        }
    }
}

@Composable
private fun LimitRing(limit: Int, size: Dp, stroke: Dp, appColors: AppColorSet) {
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(Color.White).border(stroke, LimitRed, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(limit.toString(), fontSize = (size.value * 0.36f).sp, fontWeight = FontWeight.Bold, color = SignText)
    }
}

/**
 * Route preview: a small toggle under the arrival time. Only icons of the enforcement kinds on the
 * selected alternative; the counts are in the card it opens and in the spoken description.
 */
@Composable
fun RouteEnforcementToggle(appColors: AppColorSet, dark: Boolean, modifier: Modifier = Modifier) {
    val summary = SpeedEnforcementUi.routeSummary.value ?: return
    val hasCorridor = summary.corridorName != null
    val hasRadar = summary.radarCount > 0
    if (!hasCorridor && !hasRadar) return
    val p = EnforcementPalette(dark)
    val expanded = SpeedEnforcementUi.summaryExpanded.value
    val surface = if (expanded) appColors.Primary500 else appColors.Neutral50
    val parts = listOfNotNull(
        if (hasCorridor) stringResource(R.string.enf_count_corridor, 1 + summary.extraCorridors) else null,
        if (hasRadar) stringResource(R.string.enf_count_radar, summary.radarCount) else null
    ).joinToString(", ")
    val description = stringResource(if (expanded) R.string.enf_toggle_hide else R.string.enf_toggle_show, parts)
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button) { SpeedEnforcementUi.summaryExpanded.value = !expanded }
            .semantics { contentDescription = description }
    ) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .shadow(if (expanded) 3.dp else 1.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(surface)
                .border(1.5.dp, if (expanded) appColors.Primary500 else appColors.Neutral300, RoundedCornerShape(16.dp))
                .padding(start = 4.dp, end = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Overlapping icons of the kinds on the route.
            Row(horizontalArrangement = Arrangement.spacedBy((-7).dp)) {
                if (hasCorridor) CameraGlyph(p.corridor, p.corridorSoft, 22.dp, surface)
                if (hasRadar) CameraGlyph(p.radar, p.radarSoft, 22.dp, surface)
            }
            Spacer(Modifier.width(6.dp))
            val chevron = when { expanded -> Color.White; dark -> appColors.Primary800; else -> appColors.Primary500 }
            Canvas(Modifier.size(12.dp)) {
                val w = size.width
                val path = androidx.compose.ui.graphics.Path().apply {
                    if (expanded) { moveTo(w * 0.25f, w * 0.62f); lineTo(w * 0.5f, w * 0.37f); lineTo(w * 0.75f, w * 0.62f) }
                    else { moveTo(w * 0.25f, w * 0.37f); lineTo(w * 0.5f, w * 0.62f); lineTo(w * 0.75f, w * 0.37f) }
                }
                drawPath(path, chevron, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

/** Route preview: corridor and radar details of the selected alternative, opened by [RouteEnforcementToggle]. */
@Composable
fun RouteEnforcementSummaryCard(appColors: AppColorSet, dark: Boolean, modifier: Modifier = Modifier) {
    val summary = SpeedEnforcementUi.routeSummary.value
    AnimatedVisibility(
        visible = summary != null && SpeedEnforcementUi.summaryExpanded.value,
        enter = expandVertically(tween(180)) + fadeIn(tween(180)),
        exit = shrinkVertically(tween(180)) + fadeOut(tween(120))
    ) {
        if (summary == null) return@AnimatedVisibility
        val p = EnforcementPalette(dark)
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(appColors.Neutral50)
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            if (summary.corridorName != null) {
                Row(modifier = Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    CameraGlyph(p.corridor, p.corridorSoft, 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.enf_corridor_label), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.corridor, letterSpacing = 0.2.sp)
                        Text(
                            text = summary.corridorName.ifBlank { stringResource(R.string.enf_corridor_title) } +
                                if (summary.extraCorridors > 0) "  " + stringResource(R.string.enf_corridor_more, summary.extraCorridors) else "",
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = appColors.Neutral900,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.enf_corridor_meta, formatDistance(summary.corridorLengthM), formatMinutes(summary.corridorMinTransitSec)) +
                                " · " + stringResource(if (summary.corridorMeasured) R.string.enf_average_measured else R.string.enf_corridor_partial),
                            fontSize = 12.sp, color = appColors.Neutral500, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (summary.corridorLimitKmh > 0) LimitRing(summary.corridorLimitKmh, 34.dp, 3.dp, appColors)
                }
            }
            if (summary.corridorName != null && summary.radarCount > 0) {
                HorizontalDivider(modifier = Modifier.padding(start = 38.dp), color = appColors.Neutral200)
            }
            if (summary.radarCount > 0) {
                Row(modifier = Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    CameraGlyph(p.radar, p.radarSoft, 28.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.enf_radar_label), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.radar, letterSpacing = 0.2.sp)
                        Text(stringResource(R.string.enf_count_radar, summary.radarCount), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = appColors.Neutral900)
                    }
                    if (summary.nearestRadarM >= 0) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(stringResource(R.string.enf_nearest_label), fontSize = 12.sp, color = appColors.Neutral500)
                            Text(stringResource(R.string.enf_ahead, formatDistance(summary.nearestRadarM)), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = appColors.Neutral900)
                        }
                    }
                }
            }
        }
    }
}

/** The speed-limit sign, with the corridor gauge attached under it while approaching or inside a corridor. */
@Composable
fun SpeedLimitWithCorridor(speedLimit: String, modifier: Modifier = Modifier, dark: Boolean = false) {
    val hud = SpeedEnforcementUi.corridorHud.value
    val sign = speedLimit.ifBlank { hud?.limitKmh?.toString().orEmpty() }
    if (hud == null) {
        if (sign.isNotBlank()) SpeedLimitWarning(sign, modifier.mapCalloutAvoidArea("speed_limit"))
        return
    }
    // Design: the sign sits on top of the card; the card starts behind the sign's lower half.
    Box(modifier = modifier.mapCalloutAvoidArea("speed_limit").width(84.dp), contentAlignment = Alignment.TopCenter) {
        val over = hud.aboveLimit
        val p = EnforcementPalette(dark)
        if (hud.approaching) {
            Column(
                modifier = Modifier
                    .padding(top = 50.dp)
                    .shadow(4.dp, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.corridorSoft)
                    .border(1.5.dp, CorridorStripe, RoundedCornerShape(12.dp))
                    .padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.enf_hud_corridor), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = p.corridorText)
                Text(formatDistance(hud.distanceToEntryM), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.corridorText)
            }
        } else {
            Column(
                modifier = Modifier
                    .padding(top = 46.dp)
                    .width(84.dp)
                    .shadow(6.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (over) p.radarSoft else p.hudSurface),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.fillMaxWidth().height(4.dp).background(if (over) LimitRed else CorridorStripe))
                Spacer(Modifier.height(18.dp))
                val labelColor = if (over) p.radarText else p.hudLabel
                Text(stringResource(R.string.enf_hud_average), fontSize = 10.sp, fontWeight = FontWeight.Bold, color = labelColor, letterSpacing = 0.5.sp)
                Text(
                    text = hud.averageKmh?.toString() ?: "—",
                    fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp,
                    color = when { hud.averageKmh == null -> p.averageMissing; over -> p.averageOver; else -> p.averageOk }
                )
                HorizontalDivider(modifier = Modifier.width(52.dp).padding(top = 5.dp, bottom = 3.dp), color = if (over) p.hudOverDivider else p.hudDivider)
                if (over && hud.recommendedKmh != null) {
                    Text(stringResource(R.string.enf_hud_go_max, hud.recommendedKmh), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.radarText)
                    Text(stringResource(R.string.enf_hud_remaining_km, formatDistance(hud.remainingM)), fontSize = 10.sp, color = p.radarText)
                } else {
                    Text(formatDistance(hud.remainingM), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.hudText)
                    Text(stringResource(R.string.enf_hud_remaining), fontSize = 10.sp, color = p.hudLabel)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        // Drawn last, so it stays above the card.
        CorridorLimitSign(sign)
    }
}

/** Speed-limit sign of the corridor gauge: 64 dp, white face, thick red ring (as in the design). */
@Composable
private fun CorridorLimitSign(limit: String) {
    Box(
        modifier = Modifier
            .size(64.dp)
            .shadow(5.dp, CircleShape)
            .clip(CircleShape)
            .background(Color.White)
            .border(6.dp, LimitRed, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(limit, fontSize = if (limit.length > 2) 22.sp else 25.sp, fontWeight = FontWeight.Black, color = SignText)
    }
}

@Composable
private fun InfoRow(label: String, value: String, appColors: AppColorSet) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 13.sp, color = appColors.Neutral500)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = appColors.Neutral900)
    }
}
