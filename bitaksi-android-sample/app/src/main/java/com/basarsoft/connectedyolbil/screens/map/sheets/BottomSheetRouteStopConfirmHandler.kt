package com.basarsoft.connectedyolbil.screens.map.sheets

// Navigasyon sırasında seçilen konumu ara durak olarak eklemeden önce gösterilen onay sheet'idir.

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.logic.LifecycleAwareBackHandler
import com.basarsoft.connectedyolbil.screens.map.logic.cancelRouteStopConfirmation
import com.basarsoft.connectedyolbil.screens.map.logic.confirmRouteStop
import com.basarsoft.connectedyolbil.screens.map.logic.dismissPendingRouteStop
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.PendingRouteStop
import kotlinx.coroutines.delay
import kotlin.math.ceil

private const val AUTO_ADD_STOP_DURATION_MS = 10_000L

class BottomSheetRouteStopConfirmHandler(
    private val pendingStop: PendingRouteStop,
    private val mapViewModel: MapViewModel,
    private val mapSettingsViewModel: MapSettingsViewModel
) {

    @Composable
    fun BottomSheetContent() {
        val colors = mapSettingsViewModel.appColors
        val canAddStop = !mapViewModel.isCarMode.value
        val progress = remember(pendingStop) { mutableFloatStateOf(0f) }

        LifecycleAwareBackHandler(enabled = true, onBack = { cancelRouteStopConfirmation(mapViewModel) })

        DisposableEffect(pendingStop) {
            onDispose {
                if (mapViewModel.pendingRouteStop.value === pendingStop) {
                    dismissPendingRouteStop(mapViewModel)
                }
            }
        }

        LaunchedEffect(pendingStop, canAddStop) {
            if (!canAddStop) return@LaunchedEffect
            val startedAt = SystemClock.elapsedRealtime()
            while (true) {
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                progress.floatValue = (elapsed.toFloat() / AUTO_ADD_STOP_DURATION_MS).coerceIn(0f, 1f)
                if (elapsed >= AUTO_ADD_STOP_DURATION_MS) break
                delay(100)
            }
            confirmRouteStop(mapViewModel)
        }

        val remainingSeconds = ceil((1f - progress.floatValue) * AUTO_ADD_STOP_DURATION_MS / 1000f).toInt()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Place,
                    contentDescription = null,
                    tint = colors.Neutral900,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pendingStop.name,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.Neutral900,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    pendingStop.subtitle?.takeIf { it.isNotBlank() }?.let {
                        Text(
                            text = it,
                            fontSize = 14.sp,
                            color = colors.Neutral600,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { cancelRouteStopConfirmation(mapViewModel) },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.Primary100,
                        contentColor = colors.AccentForeground
                    )
                ) {
                    Icon(imageVector = Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.txt_cancel), fontSize = 16.sp)
                }

                Button(
                    onClick = { confirmRouteStop(mapViewModel) },
                    enabled = canAddStop,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (canAddStop) colors.Primary500 else colors.Primary500.copy(alpha = 0.4f))
                        .drawBehind {
                            if (canAddStop) {
                                drawRect(
                                    color = Color.Black.copy(alpha = 0.18f),
                                    size = Size(size.width * progress.floatValue, size.height)
                                )
                            }
                        },
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (canAddStop) {
                            stringResource(R.string.txt_add_stop_countdown, remainingSeconds)
                        } else {
                            stringResource(R.string.txt_add_stop)
                        },
                        color = Color.White,
                        fontSize = 16.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
