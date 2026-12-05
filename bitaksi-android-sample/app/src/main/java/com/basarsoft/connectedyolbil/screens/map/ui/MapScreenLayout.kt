package com.basarsoft.connectedyolbil.screens.map.ui

// Harita ekranındaki ana yerleşim ve görünüm organizasyonunu kurar.

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.zIndex
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.support.device.isLandscape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.basarsoft.connectedyolbil.infrastructure.runtime.measurement.MapMeasurementController
fun ensureDetachedFromParent(view: View) {
    (view.parent as? ViewGroup)?.removeView(view)
}

@Composable
internal fun MeasureOverlay(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    val mapUiState by mapViewModel.uiState.collectAsState()
    val mode = mapUiState.activeMeasureMode
    if (mode == Enums.MeasureMode.NONE) return

    // measureResultText her nokta/geri al işleminde değişir; paneli yeniden çizdirir.
    val resultText = mapUiState.measureResultText
    val tool = mapRuntimeController.measureTool
    val summary = remember(resultText, mode) { MapMeasurementController.summary(tool, mode) }
    val pointCount = runCatching { tool?.getPointCount() ?: 0 }.getOrDefault(0)
    val colors = mapSettingsViewModel.appColors

    val closeMeasurement = {
        mapViewModel.deactivateMeasure()
        if (!mapViewModel.isRoutingStarted.value) {
            mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
        }
    }

    // Yol Bil V2 "Ölçüm Detayı" alt paneli (Figma node 1056-13658).
    Box(modifier = Modifier.fillMaxSize()) {
        Surface(
            shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
            shadowElevation = 12.dp,
            color = colors.Neutral50,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = mapViewModel.sheetHeight.value)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 10.dp, bottom = 12.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .background(colors.Neutral900, CircleShape)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = summary.title,
                        color = colors.Neutral900,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(colors.Red500.copy(alpha = 0.12f))
                            .clickable(onClick = closeMeasurement)
                            .testTag("measureHeaderCloseButton")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(id = R.string.txt_close),
                            tint = colors.Red500,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    thickness = 1.dp,
                    color = colors.Neutral200
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .testTag("measureResultText"),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    MeasureStat(summary.primaryLabel, summary.primaryValue, colors.Neutral600, colors.Neutral900, Modifier.weight(1f))
                    MeasureStat(summary.secondaryLabel, summary.secondaryValue, colors.Neutral600, colors.Neutral900, Modifier.weight(1f))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = closeMeasurement,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("measureCloseButton"),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.Red500),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colors.Neutral50,
                            contentColor = colors.Red500
                        )
                    ) {
                        Icon(imageVector = Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.txt_close), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }

                    Button(
                        onClick = { mapViewModel.undoMeasureLastPoint() },
                        enabled = pointCount > 0,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .testTag("measureUndoButton"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.Primary500,
                            contentColor = Color.White,
                            disabledContainerColor = colors.Primary500.copy(alpha = 0.4f),
                            disabledContentColor = Color.White
                        )
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_arrow_left),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.txt_undo), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun MeasureStat(label: String, value: String, labelColor: Color, valueColor: Color, modifier: Modifier) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = labelColor)) { append("$label : ") }
            withStyle(SpanStyle(color = valueColor)) { append(value) }
        },
        fontSize = 15.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
fun SheetWrapper(
    modifier: Modifier = Modifier,
    title: String,
    mapSettingsViewModel: MapSettingsViewModel,
    onClose: () -> Unit,
    action: (@Composable () -> Unit)? = null,
    headerBottomPadding: Dp = 8.dp,
    compactHeader: Boolean = false,
    content: @Composable () -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = if (compactHeader) 4.dp else 10.dp,
                    end = 8.dp,
                    start = 16.dp,
                    bottom = headerBottomPadding
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Text(
                text = title,
                fontSize = if (compactHeader) 19.sp else 20.sp,
                fontWeight = FontWeight.Bold,
                color = mapSettingsViewModel.appColors.Neutral800,
                modifier = Modifier.weight(1f)
            )

            action?.invoke()

            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(if (compactHeader) 44.dp else 55.dp)
                    .zIndex(1f)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = stringResource(id = R.string.txt_close),
                    tint = Color.Unspecified,
                    modifier = Modifier.size(if (compactHeader) 32.dp else 40.dp)
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
fun StatusBarAwareSheet(
    activity: MainActivity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    content: @Composable () -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val landscape = isLandscape()
        val configuration = LocalConfiguration.current
        val isTablet = configuration.smallestScreenWidthDp >= 600
        val statusBarTopPx = WindowInsets.statusBars.getTop(density)
        val availableHeight = if (statusBarTopPx == 0) {
            Dp.Unspecified
        } else {
            maxHeight - with(density) { statusBarTopPx.toDp() }
        }

        val wrapperModifier =
            if (mapViewModel.currentSheet.value == Enums.SheetType.SHEET_MANIFEST_LIST) {
                Modifier.fillMaxWidth().fillMaxHeight()
            } else {
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = availableHeight)
                    .then(
                        if (isTablet) {
                            Modifier.navigationBarsPadding()
                        } else {
                            // Nav bar inset'ini tüketir; böylece imePadding klavye açıkken nav bar'ı ikinci kez eklemez.
                            Modifier.windowInsetsPadding(
                                WindowInsets.navigationBars
                                    .only(WindowInsetsSides.Bottom)
                            )
                        }
                    )
                    .imePadding()
            }

        Box(modifier = wrapperModifier) {
            content()
        }
    }
}
