package com.basarsoft.connectedyolbil.screens.map.components

// Harita ekranındaki loading ve bekleme durumları için görsel bileşenler sağlar.

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.screens.map.offline.OfflineRoutingDownloadService
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import java.util.Locale

@Composable
fun LoadingScreen(mapViewModel: MapViewModel) {
    val keyboardController = LocalSoftwareKeyboardController.current
    if (mapViewModel.isLoading.value && mapViewModel.currentSheet.value != Enums.SheetType.SHEET_LOCATION_ACTIONS) {
        keyboardController?.hide()

        val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.loading_animation))
        val progress by animateLottieCompositionAsState(
            composition = composition,
            iterations = LottieConstants.IterateForever
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(color = Color(0xAA000000))
                .clickable(enabled = false) {},
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LottieAnimation(
                    composition = composition,
                    progress = { progress },
                    modifier = Modifier.size(80.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(id = R.string.txt_creating_route),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
fun LoadingPoiScreen(mapViewModel: MapViewModel) {
    val keyboardController = LocalSoftwareKeyboardController.current

    if (mapViewModel.isLoadingPoi.value) {
        keyboardController?.hide()

        val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.poi_animation))
        val progress by animateLottieCompositionAsState(
            composition = composition,
            iterations = LottieConstants.IterateForever
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(color = Color(0xAA000000))
                .clickable(enabled = false) {},
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LottieAnimation(
                    composition = composition,
                    progress = { progress },
                    modifier = Modifier.size(80.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(id = R.string.txt_creating_poi),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
fun OfflineDownloadOverlay(mapViewModel: MapViewModel) {
    if (!mapViewModel.isOfflineDownloadRunning.value) return

    val progress = mapViewModel.offlineDownloadProgress.value
    val downloadedBytes = mapViewModel.offlineDownloadBytes.value
    val totalBytes = mapViewModel.offlineDownloadTotalBytes.value
    val formattedDownloaded = downloadedBytes?.let { formatBytes(it) }
    val formattedTotal = totalBytes?.let { formatBytes(it) }
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val cardColor = if (isDarkTheme) Color(0xFFF7FAFE) else MaterialTheme.colorScheme.surface
    val primaryTextColor = if (isDarkTheme) Color(0xFF0F172A) else MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = if (isDarkTheme) Color(0xFF556070) else MaterialTheme.colorScheme.onSurfaceVariant
    val indicatorColor = if (isDarkTheme) Color(0xFF0EA5FF) else MaterialTheme.colorScheme.primaryContainer
    val trackColor = if (isDarkTheme) Color(0x332F3B47) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA000000)),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardColor,
            shadowElevation = 12.dp,
            modifier = Modifier
                .wrapContentWidth()
                .padding(horizontal = 32.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (progress != null)
                        stringResource(id = R.string.txt_offline_download_in_progress, progress)
                    else
                        stringResource(id = R.string.txt_offline_download_in_progress_unknown),
                    style = MaterialTheme.typography.bodyMedium,
                    color = primaryTextColor
                )
                if (formattedDownloaded != null) {
                    Text(
                        text = if (formattedTotal != null)
                            stringResource(id = R.string.txt_offline_download_amount, formattedDownloaded, formattedTotal)
                        else
                            stringResource(id = R.string.txt_offline_download_amount_unknown, formattedDownloaded),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondaryTextColor
                    )
                }
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = progress / 100f,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = indicatorColor,
                        trackColor = trackColor
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = indicatorColor,
                        trackColor = trackColor
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = { OfflineRoutingDownloadService.cancelDownload() },
                    colors = ButtonDefaults.textButtonColors(contentColor = indicatorColor)
                ) {
                    Text(
                        text = stringResource(id = R.string.txt_offline_download_cancel),
                        style = MaterialTheme.typography.labelLarge,
                        color = indicatorColor
                    )
                }
            }
        }
    }
}

@Composable
fun OfflineDownloadConfirmationDialog(
    isMandatory: Boolean,
    promptType: Enums.OfflineDownloadPromptType,
    currentVersion: String?,
    availableVersion: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val titleRes = if (promptType == Enums.OfflineDownloadPromptType.UPDATE) {
        R.string.txt_offline_download_prompt_title_update
    } else {
        R.string.txt_offline_download_prompt_title
    }
    val message = when (promptType) {
        Enums.OfflineDownloadPromptType.UPDATE -> {
            val remote = availableVersion?.ifBlank { null } ?: "-"
            val local = currentVersion?.ifBlank { null } ?: "-"
            stringResource(id = R.string.txt_offline_download_prompt_message_update, remote, local)
        }
        Enums.OfflineDownloadPromptType.INITIAL -> {
            val messageRes = if (isMandatory) {
                R.string.txt_offline_download_prompt_message_mandatory
            } else {
                R.string.txt_offline_download_prompt_message
            }
            stringResource(id = messageRes)
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isMandatory) {
                onDismiss()
            }
        },
        title = {
            Text(
                text = stringResource(id = titleRes),
                color = Color.Black
            )
        },
        text = {
            Text(
                text = message,
                color = Color.Black
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.Black)
            ) {
                Text(text = stringResource(id = R.string.txt_offline_download_prompt_confirm))
            }
        },
        dismissButton = {
            if (!isMandatory) {
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(contentColor = Color.Black)
                ) {
                    Text(text = stringResource(id = R.string.txt_offline_download_prompt_cancel))
                }
            }
        }
    )
}

private fun formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) {
        String.format(Locale.getDefault(), "%.1f GB", mb / 1024.0)
    } else {
        String.format(Locale.getDefault(), "%.1f MB", mb)
    }
}
