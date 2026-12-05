package com.basarsoft.connectedyolbil.ui.dialogs

import android.content.res.Configuration
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.basarsoft.connectedyolbil.BuildConfig
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.core.prefs.appPreferences
import com.basarsoft.connectedyolbil.core.update.ReleaseNoteDto
import com.basarsoft.connectedyolbil.core.update.UpdateManager
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.ui.theme.AppColorSet

private const val LAST_SHOWN_RELEASE_NOTE_KEY = "last_shown_release_note_id"

private object WhatsNewSessionState {
    private val shownReleaseIds = mutableSetOf<String>()

    fun hasShown(releaseId: String): Boolean = releaseId in shownReleaseIds

    fun markShown(releaseId: String) {
        shownReleaseIds += releaseId
    }
}

@Composable
fun WhatsNewModalHost(
    mapSettingsViewModel: MapSettingsViewModel,
    // Güncelleme dialogu ekranda iken release note açılmamalı; sırayı çağıran katman belirler.
    canShow: Boolean = true
) {
    val prefs = remember { appPreferences }
    var releaseNote by remember { mutableStateOf<ReleaseNoteDto?>(null) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            releaseNote = UpdateManager().getReleaseNote(BuildConfig.VERSION_NAME)
        } catch (e: Exception) {
            Log.e("UpdateManager", "Release notes alınamadı", e)
        }
    }

    // Release note hazır ve sıra kendisine geldiğinde açılır.
    LaunchedEffect(canShow, releaseNote) {
        val fetched = releaseNote
        if (!canShow || fetched == null || visible) return@LaunchedEffect

        val wasShownBefore = fetched.showOncePerVersion &&
            prefs?.getString(LAST_SHOWN_RELEASE_NOTE_KEY) == fetched.id
        if (!wasShownBefore && !WhatsNewSessionState.hasShown(fetched.id)) {
            WhatsNewSessionState.markShown(fetched.id)
            visible = true
        }
    }

    val currentReleaseNote = releaseNote
    if (visible && currentReleaseNote != null) {
        WhatsNewModal(
            mapSettingsViewModel = mapSettingsViewModel,
            releaseNote = currentReleaseNote,
            onDismiss = {
                if (currentReleaseNote.showOncePerVersion) {
                    prefs?.saveString(LAST_SHOWN_RELEASE_NOTE_KEY, currentReleaseNote.id)
                }
                visible = false
            }
        )
    }
}

@Composable
fun WhatsNewModal(
    mapSettingsViewModel: MapSettingsViewModel,
    releaseNote: ReleaseNoteDto,
    onDismiss: () -> Unit
) {
    val accent = mapSettingsViewModel.appColors.Primary500
    val accentSoft = mapSettingsViewModel.appColors.Primary100
    val neutral = mapSettingsViewModel.appColors
    val containerColor = if (mapSettingsViewModel.isDarkMode) {
        neutral.Neutral50
    } else {
        MaterialTheme.colorScheme.surface
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        if (isLandscape) {
            LandscapeWhatsNewCard(
                releaseNote = releaseNote,
                accent = accent,
                accentSoft = accentSoft,
                neutral = neutral,
                containerColor = containerColor,
                maxDialogHeight = (configuration.screenHeightDp * 0.92f).dp,
                onDismiss = onDismiss
            )
        } else {
            PortraitWhatsNewCard(
                releaseNote = releaseNote,
                accent = accent,
                accentSoft = accentSoft,
                neutral = neutral,
                containerColor = containerColor,
                onDismiss = onDismiss
            )
        }
    }
}

@Composable
private fun PortraitWhatsNewCard(
    releaseNote: ReleaseNoteDto,
    accent: Color,
    accentSoft: Color,
    neutral: AppColorSet,
    containerColor: Color,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth(0.9f)
            .wrapContentHeight()
            .padding(horizontal = 8.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) {
            WhatsNewHeader(
                accent = accent,
                accentSoft = accentSoft,
                iconSize = 44.dp,
                iconInnerSize = 24.dp,
                titleSizeSp = 18,
                versionSpacing = 6.dp,
                title = releaseNote.title,
                version = releaseNote.version
            )

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(
                color = neutral.Neutral300.copy(alpha = 0.5f),
                thickness = 0.5.dp
            )
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
            ) {
                items(releaseNote.items) { item ->
                    WhatsNewListRow(
                        text = item,
                        accent = accent,
                        accentSoft = accentSoft
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(
                color = neutral.Neutral300.copy(alpha = 0.5f),
                thickness = 0.5.dp
            )
            Spacer(modifier = Modifier.height(8.dp))

            WhatsNewFooter(
                accent = accent,
                onDismiss = onDismiss,
                buttonHeight = 48.dp
            )
        }
    }
}

@Composable
private fun LandscapeWhatsNewCard(
    releaseNote: ReleaseNoteDto,
    accent: Color,
    accentSoft: Color,
    neutral: AppColorSet,
    containerColor: Color,
    maxDialogHeight: Dp,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth(0.72f)
            .heightIn(max = maxDialogHeight)
            .padding(horizontal = 12.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxDialogHeight)
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            WhatsNewHeader(
                accent = accent,
                accentSoft = accentSoft,
                iconSize = 36.dp,
                iconInnerSize = 20.dp,
                titleSizeSp = 16,
                versionSpacing = 4.dp,
                title = releaseNote.title,
                version = releaseNote.version
            )

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(
                color = neutral.Neutral300.copy(alpha = 0.5f),
                thickness = 0.5.dp
            )
            Spacer(modifier = Modifier.height(4.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                items(releaseNote.items) { item ->
                    WhatsNewListRow(
                        text = item,
                        accent = accent,
                        accentSoft = accentSoft,
                        compact = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(
                color = neutral.Neutral300.copy(alpha = 0.5f),
                thickness = 0.5.dp
            )
            Spacer(modifier = Modifier.height(4.dp))

            WhatsNewFooter(
                accent = accent,
                onDismiss = onDismiss,
                buttonHeight = 42.dp
            )
        }
    }
}

@Composable
private fun WhatsNewHeader(
    accent: Color,
    accentSoft: Color,
    iconSize: Dp,
    iconInnerSize: Dp,
    titleSizeSp: Int,
    versionSpacing: Dp,
    title: String,
    version: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(iconSize)
                .clip(CircleShape)
                .background(accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(iconInnerSize)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = titleSizeSp.sp
            )
            Spacer(modifier = Modifier.height(versionSpacing))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(accent.copy(alpha = 0.12f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.whats_new_version,
                        version
                    ),
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun WhatsNewFooter(
    accent: Color,
    onDismiss: () -> Unit,
    buttonHeight: Dp
) {
    Button(
        onClick = onDismiss,
        modifier = Modifier
            .fillMaxWidth()
            .height(buttonHeight),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = accent,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Text(
            text = stringResource(R.string.txt_ok),
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
    }
}

@Composable
private fun WhatsNewListRow(
    text: String,
    accent: Color,
    accentSoft: Color,
    compact: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) 3.dp else 5.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(if (compact) 20.dp else 22.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(accentSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(if (compact) 12.dp else 14.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = if (compact) 13.sp else 14.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = if (compact) 18.sp else 20.sp,
            modifier = Modifier.weight(1f)
        )
    }
}
