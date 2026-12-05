package com.basarsoft.connectedyolbil.screens.map.components

import android.content.Context
import com.basarsoft.connectedyolbil.R
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Factory
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.screens.map.navigation.highlightedLaneDirection
import com.basarsoft.connectedyolbil.screens.map.navigation.CroppedWarningImage
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayGuidance
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayWarningAssetCache
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayLane
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewayRoadAlert
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewaySign
import com.basarsoft.connectedyolbil.screens.map.navigation.GatewaySignPart
import com.basarsoft.connectedyolbil.screens.map.navigation.MAX_VISIBLE_SIGNBOARDS
import com.basarsoft.connectedyolbil.screens.map.navigation.visibleSignboards
import com.basarsoft.connectedyolbil.screens.map.navigation.gatewayAlertDistance
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.basarsoft.connectedyolbil.application.MyApplication
import androidx.compose.ui.res.stringResource

// TEMP: Set to false after the on-device dense signboard test.
private const val USE_GATEWAY_SIGNBOARD_TEST_DATA = false

private val GATEWAY_SIGNBOARD_TEST_DATA = listOf(
    GatewaySign(
        colour = "green",
        exit = "",
        lines = listOf(
            listOf(GatewaySignPart("Polatlı", false)),
           listOf(GatewaySignPart("Eskişehir", false)),
            //listOf(GatewaySignPart("İzmir", false)),
            //listOf(GatewaySignPart("aydın", false)),

        )
    ),
    GatewaySign(
        colour = "white",
        exit = "",
        lines = listOf(
            listOf(GatewaySignPart("Otogar", false), GatewaySignPart("", false, "bus_station")),
            listOf(GatewaySignPart("Kızılay", false)) ,
            //listOf(GatewaySignPart("Eskişehir", false)),
          // listOf(GatewaySignPart("İzmir", false)),
        )
    ),
    GatewaySign(
        colour = "blue",
        exit = "",
        lines = listOf(
            listOf(GatewaySignPart("Konya", false)),
            listOf(GatewaySignPart("Niğde", false)),

        )
    ),


    GatewaySign(
        colour = "white",
        exit = "",
        lines = listOf(
            listOf(GatewaySignPart("Otogar", false), GatewaySignPart("", false, "bus_station")),
            listOf(GatewaySignPart("Kızılay", false)) ,
            listOf(GatewaySignPart("Eskişehir", false)),
           // listOf(GatewaySignPart("İzmir", false)),
            //listOf(GatewaySignPart("ankara", false)),
        )
    )


)

private const val DENSE_SIGN_ROWS = 5
private const val DENSE_SIGN_TEXT_SCALE = .82f
private const val MULTI_LINE_SIGN_TEXT_SCALE = .65f

private const val DENSE_EXIT_LINE_HEIGHT = 12f


private const val SIGN_TEXT_SIZE = 16f
private const val MIN_SIGN_TEXT_SIZE = 10f
private const val MIN_SIGN_TEXT_SCALE = MIN_SIGN_TEXT_SIZE / SIGN_TEXT_SIZE
private val GatewaySignPart.isPlainText get() = !route && pictogram.isBlank()
private const val SINGLE_SIGN_TEXT_BOOST = 1.2f
private const val SIGNBOARD_PORTRAIT_HEIGHT_FRACTION = .30f
private const val SIGNBOARD_LANDSCAPE_HEIGHT_FRACTION = .50f
private const val SIGN_VERTICAL_CHROME = 14f
private const val SIGN_HORIZONTAL_CHROME = 4f


private fun preferredSignTextScale(rows: Int): Float {
    val step = (1f - DENSE_SIGN_TEXT_SCALE) / (DENSE_SIGN_ROWS - 2)
    return (1f - (rows - 2).coerceAtLeast(0) * step).coerceAtLeast(DENSE_SIGN_TEXT_SCALE)
}

private const val EXIT_HORIZONTAL_CHROME = 8f

private fun exitFontSize(textScale: Float) = (11f * textScale).coerceAtLeast(10f)
private fun exitLineHeightFor(fontSize: Float) = fontSize * DENSE_EXIT_LINE_HEIGHT / 10f
private fun exitLineHeight(textScale: Float) = exitLineHeightFor(exitFontSize(textScale))
private val GatewaySign.exitLabel get() = MyApplication.instance.getString(R.string.txt_sign_exit, exit)


private fun minimumSignHeight(sign: GatewaySign, compact: Boolean): Float {
    val hasExit = sign.exit.isNotBlank()
    return when (sign.lines.size + if (hasExit) 1 else 0) {
        0, 1 -> if (hasExit) { if (compact) 66f else 70f } else { if (compact) 58f else 62f }
        2 -> if (hasExit) { if (compact) 68f else 72f } else { if (compact) 50f else 54f }
        else -> 0f
    }
}


private data class SignPanelLayout(
    val sign: GatewaySign,
    val textScale: Float,
    val lineScales: List<Float>,
    val exitFontSize: Float
)
private fun List<GatewaySignPart>.ellipsized() = map { if (it.isPlainText) it.copy(text = "…") else it }

private class SignboardLayout(val rows: List<List<SignPanelLayout>>, val rowHeights: List<Dp>, val gap: Dp) {
    val height = rowHeights.fold(0.dp) { total, row -> total + row } + gap * (rowHeights.size - 1)
}

private class SignTextMetrics(
    private val measurer: TextMeasurer,
    private val density: Density,
    private val base: TextStyle
) {
    fun partStyle(route: Boolean, scale: Float) = base.copy(
        fontSize = (if (route) 12.sp else SIGN_TEXT_SIZE.sp) * scale,
        lineHeight = (if (route) 15.sp else 19.sp) * scale,
        letterSpacing = if (base.letterSpacing == TextUnit.Unspecified) 0.sp else base.letterSpacing * scale,
        fontWeight = FontWeight.SemiBold)

    fun lineWidth(parts: List<GatewaySignPart>, scale: Float): Int = with(density) {
        parts.sumOf { part ->
            if (part.pictogram.isNotBlank()) (19.dp * scale).roundToPx()
            else measurer.measure(part.text, style = partStyle(part.route, scale),
                softWrap = false, maxLines = 1).size.width +
                if (part.route) (4.dp * scale).roundToPx() * 2 else 0
        } + (3.dp * scale).roundToPx() * (parts.size - 1).coerceAtLeast(0)
    }


    fun signHeight(lineCount: Int, hasExit: Boolean, scale: Float): Float =
        signHeight(List(lineCount) { scale }, hasExit, scale)

    fun exitWidth(sign: GatewaySign, fontSize: Float): Int = measurer.measure(sign.exitLabel,
        style = base.copy(fontSize = fontSize.sp, lineHeight = exitLineHeightFor(fontSize).sp, fontWeight = FontWeight.Bold),
        softWrap = false, maxLines = 1).size.width

    fun signHeight(lineScales: List<Float>, hasExit: Boolean, scale: Float,
        exitFont: Float = exitFontSize(scale)): Float = with(density) {
        fun line(lineScale: Float) = maxOf((19.sp * lineScale).toPx(), (19.dp * lineScale).toPx())
        val gap = (3.dp * scale).toPx()
        val exit = if (hasExit) maxOf(line(scale), exitLineHeightFor(exitFont).sp.toPx() + 4.dp.toPx()) + gap else 0f
        lineScales.sumOf { line(it).toDouble() }.toFloat() +
            (lineScales.size - 1).coerceAtLeast(0) * gap + exit + SIGN_VERTICAL_CHROME.dp.toPx()
    }

    private fun largestScale(cap: Float, floor: Float = MIN_SIGN_TEXT_SCALE, fits: (Float) -> Boolean): Float {
        if (fits(cap)) return cap
        var low = floor
        var high = cap
        repeat(12) {
            val candidate = (low + high) / 2f
            if (fits(candidate)) low = candidate else high = candidate
        }
        return low
    }

    fun fitSign(sign: GatewaySign, widthPx: Float, heightPx: Float, cap: Float): SignPanelLayout {
        val signScale = largestScale(cap) { signHeight(sign.lines.size, sign.exit.isNotBlank(), it) <= heightPx }

        val lineScales = sign.lines.map { line ->
            val fitted = largestScale(signScale) { lineWidth(line, it) <= widthPx }
            when {
                lineWidth(line, fitted) <= widthPx -> fitted
                lineWidth(line.ellipsized(), MIN_SIGN_TEXT_SCALE) <= widthPx -> MIN_SIGN_TEXT_SCALE
                else -> largestScale(MIN_SIGN_TEXT_SCALE, floor = .01f) { lineWidth(line.ellipsized(), it) <= widthPx }
            }
        }
        val exitFont = if (sign.exit.isBlank()) exitFontSize(signScale) else {
            val available = widthPx - with(density) { EXIT_HORIZONTAL_CHROME.dp.toPx() }
            largestScale(exitFontSize(signScale) / SIGN_TEXT_SIZE) {
                exitWidth(sign, it * SIGN_TEXT_SIZE) <= available
            } * SIGN_TEXT_SIZE
        }
        return SignPanelLayout(sign, signScale, lineScales, exitFont)
    }

    fun layoutSignboard(signs: List<GatewaySign>, columns: Int, sectionWidthPx: Float,
        budgetPx: Float, compact: Boolean): SignboardLayout = with(density) {
        val rows = signs.chunked(columns)
        val gap = (5.dp - 1.dp * rows.size).coerceIn(3.dp, 4.dp)
        val gapPx = gap.toPx()
        fun cap(sign: GatewaySign) = preferredSignTextScale(sign.lines.size + if (sign.exit.isNotBlank()) 1 else 0) *
            if (signs.size == 1) SINGLE_SIGN_TEXT_BOOST else 1f
        val wanted = rows.map { row -> row.maxOf { signHeight(it.lines.size, it.exit.isNotBlank(), cap(it)) } }
        val rowsBudget = (budgetPx - gapPx * (rows.size - 1)).coerceAtLeast(0f)
        val floorScale = fontScale.coerceIn(1f, 1.35f)
        val heights = mutableListOf<Dp>()
        val panels = rows.mapIndexed { index, row ->
            val rowBudget = rowsBudget * wanted[index] / wanted.sum()
            val cellWidth = (sectionWidthPx - gapPx * (row.size - 1)) / row.size - 2 * SIGN_HORIZONTAL_CHROME.dp.toPx()
            val fitted = row.map { fitSign(it, cellWidth, rowBudget, cap(it)) }
            val content = fitted.maxOf { signHeight(it.lineScales, it.sign.exit.isNotBlank(), it.textScale, it.exitFontSize) }
            val floor = row.maxOf { minimumSignHeight(it, compact) } * floorScale
            heights += maxOf(content, minOf(floor.dp.toPx(), rowBudget)).toDp()
            fitted
        }
        SignboardLayout(panels, heights, gap)
    }
}

@Composable
private fun rememberSignTextMetrics(): SignTextMetrics {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = LocalTextStyle.current
    return remember(measurer, density, style) { SignTextMetrics(measurer, density, style) }
}

/** Empty or missing arrows reserve no space; the distance is then centered in its column. */
private fun gatewayHasArrowIcon(arrowIcon: Int) = arrowIcon != 0 && arrowIcon != R.drawable.ic_no_maneuver

/** Compact navigation hierarchy: direction, stable distance, road, short action. */
@Composable
internal fun GatewayManeuverCard(road: String, instruction: String, distance: String,
    arrowIcon: Int, compact: Boolean, modifier: Modifier = Modifier, minimal: Boolean = false,
    maneuverOnRight: Boolean = false) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val dense = compact || maxWidth < 340.dp
        val iconWidth = if (minimal) (maxWidth * .18f).coerceIn(48.dp, 60.dp)
            else (maxWidth * .22f).coerceIn(56.dp, 76.dp)
        Row(Modifier.fillMaxWidth().heightIn(min = if (minimal) 48.dp else if (dense) 70.dp else 76.dp)
            .background(Brush.verticalGradient(listOf(Color(0xFF172F46), Color(0xFF102235))))
            .padding(horizontal = if (minimal) 8.dp else 10.dp, vertical = if (minimal) 3.dp else 5.dp), verticalAlignment = Alignment.CenterVertically) {
            val maneuverColumn = @Composable {
                Column(Modifier.width(iconWidth), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (minimal) 1.dp else 3.dp)) {
                    if (gatewayHasArrowIcon(arrowIcon)) Icon(painterResource(arrowIcon), instruction.ifBlank { null }, tint = Color.White,
                        modifier = Modifier.size(if (minimal) 22.dp else if (dense) 30.dp else 32.dp))
                    if (distance.isNotBlank()) GatewayDistanceLabel(distance, compact = true, textScale = if (minimal) .89f else 1.1f)
                }
            }
            val divider = @Composable {
                Box(Modifier.padding(horizontal = if (minimal) 6.dp else 8.dp).width(1.dp).height(if (minimal) 26.dp else 36.dp).background(Color.White.copy(alpha = .13f)))
            }
            val roadColumn = @Composable {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (minimal) 1.dp else 3.dp)) {
                    if (road.isNotBlank()) GatewayFittingText(road, Color.White,
                        if (minimal) 14.sp else if (dense) 17.sp else 18.sp, 14.sp, FontWeight.SemiBold)
                    if (instruction.isNotBlank()) GatewayFittingText(instruction, Color(0xFFB9CBDD),
                        if (minimal) 12.sp else 15.sp, 12.sp, FontWeight.Normal)
                }
            }
            if (maneuverOnRight) {
                roadColumn(); divider(); maneuverColumn()
            } else {
                maneuverColumn(); divider(); roadColumn()
            }
        }
    }
}

/** Prefer two lines, shrink only to the readable minimum, then grow vertically. */
@Composable
private fun GatewayFittingText(text: String, ink: Color, preferred: TextUnit,
    minimum: TextUnit, weight: FontWeight) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        var fontSize = preferred.value
        fun style() = TextStyle(fontSize = fontSize.sp, lineHeight = (fontSize * 1.2f).sp,
            fontWeight = weight)
        while (fontSize > minimum.value && measurer.measure(text, style = style(),
                constraints = Constraints(maxWidth = constraints.maxWidth)).lineCount > 2) {
            fontSize = (fontSize - 1f).coerceAtLeast(minimum.value)
        }
        Text(text, color = ink, style = style(), softWrap = true)
    }
}

/** Measure the complete value and unit before drawing; never clip the km suffix. */
@Composable
private fun GatewayDistanceLabel(distance: String, compact: Boolean, ink: Color = Color.White, textScale: Float = 1f) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseSize = (if (compact) 18.sp else 21.sp) * textScale
    val style = TextStyle(fontSize = baseSize, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val available = with(density) { maxWidth.toPx() }
        val natural = measurer.measure(distance, style = style, softWrap = false).size.width
        val scale = if (natural > 0) (available / natural).coerceIn(0.01f, 1f) else 1f
        Text(distance, color = ink, style = style.copy(fontSize = baseSize * scale),
            maxLines = 1, softWrap = false)
    }
}

/** Up to four panels keep service order; the maneuver column sits on the chosen side. */
@Composable
internal fun GatewaySignboards(
    signs: List<GatewaySign>, distance: String, arrowIcon: Int, maneuverModifier: String,
    dark: Boolean, compact: Boolean, modifier: Modifier = Modifier,
    showManeuverArrow: Boolean = true, maneuverText: String = "", showDetails: Boolean = true,
    maneuverOnRight: Boolean = false
) {
    val visibleSigns = (if (USE_GATEWAY_SIGNBOARD_TEST_DATA) GATEWAY_SIGNBOARD_TEST_DATA else signs)
        .visibleSignboards()
    if (visibleSigns.isEmpty()) return
    val metrics = rememberSignTextMetrics()
    val density = LocalDensity.current
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val heightFraction = if (isLandscape()) SIGNBOARD_LANDSCAPE_HEIGHT_FRACTION else SIGNBOARD_PORTRAIT_HEIGHT_FRACTION
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val boardBudget = (screenHeight * heightFraction).let {
            if (constraints.hasBoundedHeight) minOf(it, maxHeight) else it
        }
        val dense = compact || maxWidth < 340.dp
        val maneuverWidth = (maxWidth * .25f).coerceIn(if (dense) 76.dp else 84.dp, if (dense) 94.dp else 108.dp)
        val boardShape = RoundedCornerShape(if (dense) 14.dp else 16.dp)
        val signSectionCornerRadius = if (dense) 12.dp else 14.dp
        val boardPadding = if (dense) 5.dp else 6.dp
        val relaxedSignSectionOuterPadding = if (dense) 6.dp else 5.dp
        val relaxedSignSectionInnerPadding = 8.dp
        val sectionSpacing = if (dense) 5.dp else 7.dp
        val maneuverDescription = maneuverText.ifBlank {
            maneuverModifier.ifBlank { stringResource(R.string.txt_maneuver_direction) }
        }
        Crossfade(targetState = visibleSigns, animationSpec = tween(160), label = "signPanels") { panels ->
            val crowdedSignSection = panels.size >= 3
            val signSectionOuterPadding = if (crowdedSignSection) 0.dp else relaxedSignSectionOuterPadding
            val signSectionInnerPadding = if (crowdedSignSection) 4.dp else relaxedSignSectionInnerPadding
            val sectionWidth = maxWidth - boardPadding * 2 - sectionSpacing - 1.dp - maneuverWidth -
                    (signSectionOuterPadding + signSectionInnerPadding) * 2
            val sectionBudget = boardBudget - (boardPadding + signSectionOuterPadding + signSectionInnerPadding) * 2
            val layout = remember(panels, sectionWidth, sectionBudget, dense, metrics) {
                val widthPx = with(density) { sectionWidth.toPx() }.coerceAtLeast(1f)
                val budgetPx = with(density) { sectionBudget.toPx() }.coerceAtLeast(1f)
                metrics.layoutSignboard(panels, 2, widthPx, budgetPx, dense)
            }
            Row(
                Modifier.fillMaxWidth()
                    .clip(boardShape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF172F46), Color(0xFF102235))))
                    .drawBehind {
                        val signSectionWidth = (size.width - boardPadding.toPx() - maneuverWidth.toPx() -
                                1.dp.toPx() - 4.dp.toPx()).coerceAtLeast(0f)
                        drawRoundRect(
                            brush = Brush.verticalGradient(listOf(Color(0xFF0861B5), Color(0xFF03458B))),
                            topLeft = Offset(if (maneuverOnRight) 0f else size.width - signSectionWidth, 0f),
                            size = androidx.compose.ui.geometry.Size(signSectionWidth, size.height),
                            cornerRadius = CornerRadius(signSectionCornerRadius.toPx())
                        )
                    }
                    .border(1.dp, Color.White.copy(alpha = .18f), boardShape)
                    .padding(boardPadding),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val signSection = @Composable {
                    Column(
                        Modifier.weight(1f).padding(signSectionOuterPadding).drawBehind {
                            drawRoundRect(
                                color = Color.White,
                                size = size,
                                cornerRadius = CornerRadius(signSectionCornerRadius.toPx()),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }.padding(signSectionInnerPadding),
                        verticalArrangement = Arrangement.spacedBy(layout.gap)
                    ) {
                        layout.rows.forEachIndexed { index, rowPanels ->
                            GatewaySignRow(rowPanels, layout.rowHeights[index], layout.gap, arrowIcon,
                                maneuverModifier, dark, dense)
                        }
                    }
                }
                val divider = @Composable {
                    Box(
                        Modifier.width(1.dp)
                            .height((layout.height * .85f).coerceIn(36.dp, 112.dp))
                            .background(Color.White.copy(alpha = .20f))
                    )
                }
                val maneuverPadding = if (dense) 5.dp else 7.dp
                val maneuverColumn = @Composable {
                    Column(
                        Modifier.width(maneuverWidth).padding(
                            start = if (maneuverOnRight) maneuverPadding else 0.dp,
                            end = if (maneuverOnRight) 0.dp else maneuverPadding
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (showManeuverArrow && gatewayHasArrowIcon(arrowIcon)) {
                            Icon(
                                painterResource(arrowIcon),
                                contentDescription = maneuverDescription,
                                tint = Color.White,
                                modifier = Modifier.size(if (dense) 32.dp else 38.dp)
                            )
                        }
                        if (distance.isNotBlank()) {
                            GatewayDistanceLabel(
                                distance = distance,
                                compact = true,
                                textScale = if (dense) .95f else 1.08f
                            )
                        }
                    }
                }
                if (maneuverOnRight) {
                    signSection()
                    Spacer(Modifier.width(sectionSpacing))
                    divider()
                    maneuverColumn()
                } else {
                    maneuverColumn()
                    divider()
                    Spacer(Modifier.width(sectionSpacing))
                    signSection()
                }
            }
        }
    }
}

@Composable
private fun GatewaySignRow(
    panels: List<SignPanelLayout>,
    height: Dp,
    gap: Dp,
    arrowIcon: Int,
    maneuverModifier: String,
    dark: Boolean,
    compact: Boolean
) {
    Row(
        Modifier.fillMaxWidth().height(height),
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        panels.forEach { panel ->
            GatewaySignPanel(
                sign = panel.sign,
                plannedTextScale = panel.textScale,
                plannedLineScales = panel.lineScales,
                plannedExitFontSize = panel.exitFontSize,
                distance = "",
                arrowIcon = arrowIcon,
                maneuverModifier = maneuverModifier,
                dark = dark,
                compact = compact,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                showManeuverArrow = false,
                showDetails = false,
                minimal = true,
                embedded = true
            )
        }
    }
}

/** Sign colour comes from the service, never from a guessed road class or name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GatewaySignPanel(
    sign: GatewaySign, distance: String, arrowIcon: Int, maneuverModifier: String,
    dark: Boolean, compact: Boolean, modifier: Modifier = Modifier, showManeuverArrow: Boolean = true, maneuverText: String = "", showDetails: Boolean = true, minimal: Boolean = false, singlePanel: Boolean = false, embedded: Boolean = false,
    plannedTextScale: Float? = null,
    plannedLineScales: List<Float>? = null,
    plannedExitFontSize: Float? = null
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Keep the full-width odd last panel as small as the paired panels.
        val widthScale = if (minimal) .78f else (maxWidth.value / 400f).coerceIn(.78f, 1f)
        val maneuverWidth = (maxWidth * .30f).coerceIn(88.dp, 112.dp)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            // Let the sign measure its full height so the lane footer never covers its content.
            run {
                val dense = compact || sign.lines.size >= 5
                val scale = widthScale * (if (dense) .94f else 1f) * (if (minimal) .88f else 1f) * (if (singlePanel) 1.1f else 1f)
                // Typography follows the available panel width independently of its frame scale.
                val textWidth = this@BoxWithConstraints.maxWidth.value - if (showDetails) maneuverWidth.value + 16f else 12f
                val totalRows = sign.lines.size + if (sign.exit.isNotBlank()) 1 else 0
                val lineCountScale = when {
                    totalRows >= DENSE_SIGN_ROWS -> DENSE_SIGN_TEXT_SCALE
                    totalRows >= 3 -> MULTI_LINE_SIGN_TEXT_SCALE
                    else -> 1f
                }
                val textScale = (if (embedded) (textWidth / 150f).coerceIn(.69f, 1f)
                    else (textWidth / 260f).coerceIn(.82f, 1f) * (if (singlePanel) 1.08f else 1f)) * lineCountScale
                val destinationSize = (16f * textScale).sp
                val badgeSize = (12f * textScale).coerceAtLeast(10f).sp
                val detailScale = if (minimal) .85f else 1f
                val bg = when (sign.colour.lowercase(Locale.ROOT)) {
                    "green" -> Color(0xFF086548)
                    "blue" -> Color(0xFF1556A0)
                    "brown" -> Color(0xFF784B32)
                    "red" -> Color(0xFFB3261E)
                    "grey", "gray" -> Color(0xFF6B6B6B)
                    "orange" -> Color(0xFFF0A128)
                    "yellow" -> Color(0xFFF0D049)
                    "white" -> if (dark) Color(0xFFDDE3E7) else Color(0xFFF7FAFC)
                    "black" -> Color(0xFF222B36)
                    else -> Color(0xFF344859)
                }
                val light = sign.colour.lowercase(Locale.ROOT) in setOf("white", "yellow", "orange")
                val ink = if (light) Color(0xFF14212D) else Color.White
                val shape = RoundedCornerShape(12.dp * scale)
                val panelDecoration = if (embedded) {
                    Modifier.clip(shape)
                        .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = .92f))))
                        .border(1.dp, ink.copy(alpha = .72f), shape)
                } else Modifier.clip(shape)
                    .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = .92f))))
                    .border(1.5.dp * detailScale, ink.copy(alpha = .9f), shape)
                    .padding((if (minimal) 2.dp else 4.dp) * scale)
                    .border(1.dp * detailScale, ink.copy(alpha = .45f), RoundedCornerShape(6.dp * detailScale))
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (embedded) Modifier.fillMaxHeight() else Modifier.heightIn(min = if (showDetails) 0.dp else if (minimal) 48.dp else 82.dp))
                        .then(panelDecoration)
                        .padding(horizontal = (if (minimal) 4.dp else 6.dp) * scale,
                            vertical = if (embedded) 6.dp else (if (minimal) 3.dp else 5.dp) * scale),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy((if (minimal) 1.dp else 3.dp) * scale)) {
                        if (sign.exit.isNotBlank()) {
                            val singleLineExit = plannedExitFontSize != null
                            Text(sign.exitLabel, color = ink,
                                fontSize = (plannedExitFontSize ?: plannedTextScale?.let(::exitFontSize)
                                    ?: (11f * textScale).coerceAtLeast(10f)).sp,
                                lineHeight = when {
                                    plannedExitFontSize != null -> exitLineHeightFor(plannedExitFontSize).sp
                                    plannedTextScale != null -> exitLineHeight(plannedTextScale).sp
                                    embedded && totalRows >= DENSE_SIGN_ROWS -> DENSE_EXIT_LINE_HEIGHT.sp
                                    else -> TextUnit.Unspecified
                                },
                                maxLines = if (singleLineExit) 1 else Int.MAX_VALUE,
                                softWrap = !singleLineExit,
                                overflow = if (singleLineExit) TextOverflow.Ellipsis else TextOverflow.Clip,
                                fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally)
                                    .border(1.dp * detailScale, ink, RoundedCornerShape(3.dp * detailScale))
                                    .padding(horizontal = 4.dp * detailScale, vertical = 2.dp * detailScale))
                        }
                        if (embedded) {
                            GatewayHorizontalSignText(sign.lines, ink, bg, plannedTextScale ?: lineCountScale, plannedLineScales)
                        } else {
                        sign.lines.forEach { line ->
                            FlowRow(Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp * scale),
                                verticalArrangement = Arrangement.spacedBy((if (minimal) 1.dp else 3.dp) * scale)) {
                                line.forEach { part ->
                                    if (part.pictogram.isNotEmpty()) {
                                        val symbol = when (part.pictogram) {
                                            "airport" -> Icons.Default.Flight to stringResource(R.string.txt_sign_airport)
                                            "bus_station" -> Icons.Default.DirectionsBus to stringResource(R.string.txt_sign_bus_station)
                                            "ferry" -> Icons.Default.DirectionsBoat to stringResource(R.string.txt_sign_ferry)
                                            "hospital" -> Icons.Default.LocalHospital to stringResource(R.string.hospital)
                                            else -> Icons.Default.Factory to stringResource(R.string.txt_sign_industrial)
                                        }
                                        Icon(symbol.first, symbol.second, tint = ink,
                                            modifier = Modifier.border(1.dp * detailScale, ink, RoundedCornerShape(2.dp * detailScale)).padding(2.dp * scale).size(16.dp * scale))
                                    } else if (part.route) {
                                        val ref = part.text.uppercase(Locale.ROOT)
                                        val shield = when { ref.startsWith("O") -> Color(0xFFF3C94E)
                                            ref.startsWith("E") -> Color(0xFF096644)
                                            ref.startsWith("D") -> Color(0xFF185AB4)
                                            else -> bg }
                                        val shieldInk = if (ref.startsWith("O")) Color(0xFF18252D) else if (ref.startsWith("E") || ref.startsWith("D")) Color.White else ink
                                        Text(part.text, color = shieldInk, fontSize = badgeSize, lineHeight = badgeSize * 1.25f,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clip(RoundedCornerShape(4.dp * detailScale)).background(shield)
                                                .border(1.5.dp * detailScale, if (shield == bg) ink else Color.White, RoundedCornerShape(4.dp * detailScale))
                                                .padding(horizontal = 5.dp * scale, vertical = 1.dp * scale))
                                    } else {
                                        Text(part.text, color = ink, fontSize = destinationSize,
                                            lineHeight = destinationSize * 1.2f,
                                            fontWeight = FontWeight.SemiBold, softWrap = true)
                                    }
                                }
                            }
                        }
                        }
                        // This is the common sign-group distance, not a selected-panel marker.
                        if (!showDetails && distance.isNotBlank()) {
                            Box(Modifier.fillMaxWidth().padding(top = 2.dp), contentAlignment = Alignment.CenterEnd) {
                                Box(Modifier.widthIn(max = 76.dp).fillMaxWidth()) {
                                    GatewayDistanceLabel(distance, compact = true, ink = ink, textScale = .85f)
                                }
                            }
                        }
                    }
                    if (showDetails) {
                        Spacer(Modifier.width(8.dp * scale))
                        Column(Modifier.width(maneuverWidth),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (showManeuverArrow) {
                                    Icon(painterResource(arrowIcon), contentDescription = maneuverText.ifBlank { stringResource(R.string.txt_maneuver_direction) },
                                        tint = ink, modifier = Modifier.size(if (singlePanel) 26.dp else 24.dp))
                                }
                                if (distance.isNotBlank()) {
                                    Box(Modifier.weight(1f)) {
                                        GatewayDistanceLabel(distance, compact = true, ink = ink, textScale = if (singlePanel) 1f else .9f)
                                    }
                                }
                            }
                            if (!showManeuverArrow) {
                                Text(stringResource(R.string.txt_road_sign), color = ink, fontSize = 11.sp)
                            } else if (maneuverText.isNotBlank()) {
                                Text(maneuverText, color = ink, fontSize = 12.sp, lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Fit whole service lines, including shields and pictograms, before laying them out. */
@Composable
private fun GatewayHorizontalSignText(
    lines: List<List<com.basarsoft.connectedyolbil.screens.map.navigation.GatewaySignPart>>,
    ink: Color, background: Color, contentScale: Float = 1f, lineScales: List<Float>? = null
) {

    val metrics = rememberSignTextMetrics()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp * contentScale)) {
        lines.forEachIndexed { index, parts ->
            val lineScale = lineScales?.getOrNull(index) ?: contentScale
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp * lineScale, Alignment.CenterHorizontally)) {
                parts.forEach { part ->
                    if (part.pictogram.isNotBlank()) {
                        val symbol = when (part.pictogram) {
                            "airport" -> Icons.Default.Flight to stringResource(R.string.txt_sign_airport)
                            "bus_station" -> Icons.Default.DirectionsBus to stringResource(R.string.txt_sign_bus_station)
                            "ferry" -> Icons.Default.DirectionsBoat to stringResource(R.string.txt_sign_ferry)
                            "hospital" -> Icons.Default.LocalHospital to stringResource(R.string.hospital)
                            else -> Icons.Default.Factory to stringResource(R.string.txt_sign_industrial)
                        }
                        Icon(symbol.first, symbol.second, tint = ink,
                            modifier = Modifier.size(19.dp * lineScale))
                    } else if (part.route) {
                        val ref = part.text.uppercase(Locale.ROOT)
                        val shield = when {
                            ref.startsWith("O") -> Color(0xFFF3C94E)
                            ref.startsWith("E") -> Color(0xFF096644)
                            ref.startsWith("D") -> Color(0xFF185AB4)
                            else -> background
                        }
                        val shieldInk = if (ref.startsWith("O")) Color(0xFF18252D)
                            else if (ref.startsWith("E") || ref.startsWith("D")) Color.White else ink
                        Text(part.text, color = shieldInk,
                            style = metrics.partStyle(true, lineScale), maxLines = 1, softWrap = false,
                            modifier = Modifier
                                .background(shield, RoundedCornerShape(3.dp * lineScale))
                                .border(1.dp * lineScale, ink, RoundedCornerShape(3.dp * lineScale))
                                .padding(horizontal = 4.dp * lineScale, vertical = 1.dp * lineScale))
                    } else {
                        Text(part.text, color = ink, style = metrics.partStyle(false, lineScale),
                            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                    }
                }
            }
        }
    }
}

@Composable
internal fun GatewayRoadGuidance(data: GatewayGuidance, dark: Boolean, compact: Boolean = false, modifier: Modifier = Modifier) {
    val alert = data.alerts.firstOrNull() ?: return
    if (alert.distance > 70.0) return
    val context = LocalContext.current.applicationContext
    val warningImage by produceState<CroppedWarningImage?>(null, context, alert.code) {
        value = withContext(Dispatchers.IO) {
            // Panelde rota ikonlarının kod filtresi uygulanmaz.
            GatewayWarningAssetCache.get(context, alert.code)
        }
    }
    val contentColor = Color(0xFF0A285C)
    val currentWarningImage = warningImage
    val isLandscape = isLandscape()
    val configuration = LocalConfiguration.current
    val compactPhone = !isLandscape && configuration.screenHeightDp < 700
    val warningIconArea = when {
        isLandscape -> 48.dp
        compactPhone || compact -> 44.dp
        else -> 58.dp
    }
    val containerHeight = warningIconArea
    Row(
        modifier = modifier
            .height(containerHeight)
            .padding(horizontal = if (compact) 4.dp else 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (currentWarningImage != null) {
            Image(
                bitmap = currentWarningImage.bitmap,
                contentDescription = stringResource(R.string.txt_traffic_warning),
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(warningIconArea)
            )
        } else {
            Icon(Icons.Default.Warning, alert.displayTitle(stringResource(R.string.txt_road_alert)), tint = contentColor,
                modifier = Modifier.size(warningIconArea))
        }
    }
}

@Composable
internal fun GatewayRoadWarningCards(data: GatewayGuidance, compact: Boolean = false, modifier: Modifier = Modifier) {
    val alert = data.alerts.firstOrNull() ?: return
    GatewayRoadWarningCard(alert, compact, modifier)
}

@Composable
private fun GatewayRoadWarningCard(alert: GatewayRoadAlert, compact: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val warningImage by produceState<CroppedWarningImage?>(null, context, alert.code) {
        value = withContext(Dispatchers.IO) {
            // Panelde rota ikonlarının kod filtresi uygulanmaz.
            GatewayWarningAssetCache.get(context, alert.code)
        }
    }
    val danger = alert.category == 1
    val accent = when {
        danger -> Color(0xFFE53935)
        else -> Color(0xFF1F7AE0)
    }
    val background = when {
        danger -> Color(0xFFFFE8E8)
        else -> Color(0xFFEAF3FF)
    }
    val textColor = Color(0xFF1D2430)
    val cardHeight = if (compact) 48.dp else 60.dp
    val iconBoxSize = if (compact) 38.dp else 46.dp
    val iconSize = if (compact) 28.dp else 34.dp
    val width = if (compact) 128.dp else 152.dp

    Row(
        modifier = modifier
            .height(cardHeight)
            .width(width)
            .clip(RoundedCornerShape(13.dp))
            .background(background)
            .border(0.5.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(13.dp))
            .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(iconBoxSize)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.72f)),
            contentAlignment = Alignment.Center
        ) {
            if (warningImage != null) {
                Image(
                    bitmap = warningImage!!.bitmap,
                    contentDescription = alert.displayTitle(stringResource(R.string.txt_road_alert)),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(iconSize)
                )
            } else {
                Icon(
                    Icons.Default.Warning,
                    contentDescription = alert.displayTitle(stringResource(R.string.txt_road_alert)),
                    tint = accent,
                    modifier = Modifier.size(iconSize)
                )
            }
        }

        Spacer(Modifier.width(if (compact) 6.dp else 8.dp))

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = alert.displayTitle(stringResource(R.string.txt_road_alert)),
                color = textColor,
                fontSize = if (compact) 11.sp else 13.sp,
                lineHeight = if (compact) 12.sp else 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (compact) 2 else 2,
                overflow = TextOverflow.Ellipsis
            )
            val distance = gatewayAlertDistance(alert.distance)
            if (distance.isNotBlank()) {
                Text(
                    text = distance,
                    color = textColor.copy(alpha = 0.62f),
                    fontSize = if (compact) 10.sp else 12.sp,
                    lineHeight = if (compact) 11.sp else 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}



@Composable
internal fun GatewayLaneStrip(data: GatewayGuidance, compact: Boolean, modifier: Modifier = Modifier, rounded: Boolean = false, minimal: Boolean = false) {
    if (data.lanes.isEmpty()) return
    val shape = RoundedCornerShape(if (minimal) 12.dp else 16.dp)
    val arrowSize = if (minimal) 28.dp else if (compact) 32.dp else 36.dp
    val frame = if (rounded) {
        Modifier.clip(shape).background(Color(0xFF102235))
            .border(1.dp, Color.White.copy(alpha = .12f), shape)
    } else {
        Modifier.background(Color(0xFF102235)).drawBehind {
            drawLine(Color.White.copy(alpha = .10f), Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
        }
    }
    Row(modifier.fillMaxWidth().then(frame)
        .padding(horizontal = 8.dp, vertical = if (minimal) 2.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        data.lanes.forEachIndexed { index, lane ->
            val highlightedDirection = data.highlightedLaneDirection(lane)
            val recommended = highlightedDirection != null
            val laneDescription = stringResource(R.string.txt_lane_description, index + 1, stringResource(
                if (recommended) R.string.txt_lane_recommended
                else if (lane.valid) R.string.txt_lane_unclear
                else R.string.txt_lane_not_recommended
            ))
            Column(Modifier.weight(1f)
                .drawBehind {
                    if (index > 0) drawLine(Color.White.copy(alpha = .30f), Offset(0f, 2.dp.toPx()),
                        Offset(0f, size.height - 2.dp.toPx()), 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                }
                .semantics { contentDescription = laneDescription }
                .padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                LaneArrow(lane, Modifier.widthIn(max = arrowSize)
                    .fillMaxWidth().height(arrowSize), highlightedDirection)
                Box(Modifier.padding(top = if (minimal) 1.dp else 2.dp).widthIn(max = 22.dp).fillMaxWidth().height(3.dp)
                    .background(if (recommended) Color(0xFF4CA6FF) else Color.Transparent, RoundedCornerShape(2.dp)))
            }
        }
    }
}

/** Branching arrows retain every supplied direction. They are scaled to each lane's real slot. */
@Composable
private fun LaneArrow(lane: GatewayLane, modifier: Modifier, highlightedDirection: String?) {
    Canvas(modifier) {
        val w = size.width.coerceAtMost(size.height); val h = size.height
        val cx = size.width / 2
        val stroke = Stroke(width = 4.4.dp.toPx().coerceAtMost(w * .17f),
            cap = StrokeCap.Round, join = StrokeJoin.Round)
        lane.directions.sortedBy { it == highlightedDirection }.forEach { direction ->
            val branchTint = if (direction == highlightedDirection) Color.White else Color(0xFF65768A)
            val left = direction.contains("left"); val side = if (left) -1f else 1f
            val path = Path(); path.moveTo(cx, h * .91f)
            var tip = Offset(cx, h * .09f)
            when {
                direction == "straight" -> path.lineTo(cx, tip.y)
                direction.startsWith("uturn") || direction == "reverse" -> {
                    path.lineTo(cx, h * .40f)
                    val uSide = if (direction == "uturn_right") 1f else -1f
                    path.cubicTo(cx, h * .08f, cx + uSide * w * .36f, h * .08f, cx + uSide * w * .36f, h * .40f)
                    tip = Offset(cx + uSide * w * .36f, h * .65f); path.lineTo(tip.x, tip.y)
                }
                direction.contains("right") || left -> {
                    val slight = direction.contains("slight")
                    val sharp = direction.contains("sharp")
                    path.lineTo(cx, h * .57f)
                    tip = Offset(cx + side * w * .32f, if (slight) h * .14f else if (sharp) h * .69f else h * .57f)
                    path.lineTo(tip.x, tip.y)
                }
                else -> return@forEach
            }
            drawPath(path, branchTint, style = stroke)
            val angle = when {
                direction.startsWith("uturn") || direction == "reverse" -> Math.PI / 2
                direction == "straight" -> -Math.PI / 2
                else -> kotlin.math.atan2((tip.y - h * .57f).toDouble(), (tip.x - cx).toDouble())
            }
            val len = 7.dp.toPx().coerceAtMost(w * .24f)
            for (delta in listOf(-.65, .65)) {
                drawLine(branchTint, tip, Offset(tip.x - (kotlin.math.cos(angle + delta) * len).toFloat(),
                    tip.y - (kotlin.math.sin(angle + delta) * len).toFloat()), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
        }
    }
}
