package com.basarsoft.connectedyolbil.streetview

import android.content.res.Configuration
import android.view.Gravity
import android.view.WindowManager
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.basarsoft.connectedyolbil.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.basarsoft.yolbil.streetview.StreetViewPanoramaView
import kotlinx.coroutines.delay
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/**
 * Street View'u harita ekranına yerleştirir.
 *
 * Kapalıyken yalnızca bir düğme ekler; harita yerleşimi hiç değişmez. Panorama
 * açıldığında ekran ikiye bölünür: Street View üstte (yatayda solda), harita diğer
 * yarıda. Harita yalnız bu anda yeniden ölçülür, kapsama kipine geçerken değil.
 */
@Composable
fun StreetViewHost(
    session: StreetViewSession,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val viewer = remember { StreetViewPanoramaView(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(viewer, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewer.onResume()
                Lifecycle.Event.ON_PAUSE -> viewer.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(viewer) {
        session.attachViewer(viewer)
        onDispose {
            session.detachViewer()
            session.release()
            viewer.close()
        }
    }

    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val open = session.mode == StreetViewSession.Mode.OPEN

    val expanded = open && session.expanded

    Box(modifier = Modifier.fillMaxSize()) {
        // Keep both AndroidViews at the same composition call sites and under
        // the same parents. Reparenting a GLSurfaceView recreates its EGL surface.
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Box(modifier = Modifier.fillMaxSize()) {
                    content()
                    if (!expanded) Overlay(session)
                }
                PanoramaPane(viewer, session, Modifier.fillMaxSize())
                Box {
                    if (open) LocationBar(session)
                }
            }
        ) { children, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val sideBySide = open && landscape
            val splitX = if (sideBySide) width / 2 else 0
            val splitY = if (open && !landscape) height / 2 else 0
            val mapWidth = width - splitX
            val mapHeight = height - splitY
            val cardWidth = if (sideBySide && !expanded) mapWidth else width
            val card = children[2].measure(
                Constraints(minWidth = cardWidth, maxWidth = cardWidth, maxHeight = height)
            )
            // In fullscreen the map retains its nonzero split dimensions behind
            // the panorama; only the panorama grows. Its surface stays attached.
            val map = children[0].measure(Constraints.fixed(mapWidth, mapHeight))
            val panoramaWidth = if (sideBySide && !expanded) splitX else width
            val panoramaHeight = when {
                !open -> 0
                expanded -> (height - card.height).coerceAtLeast(0)
                sideBySide -> height
                else -> splitY
            }
            val panorama = children[1].measure(
                Constraints.fixed(panoramaWidth, panoramaHeight)
            )
            layout(width, height) {
                map.placeRelative(splitX, splitY)
                panorama.placeRelative(0, 0)
                card.placeRelative(
                    if (sideBySide && !expanded) splitX else 0,
                    height - card.height
                )
            }
        }
        MessageOverlay(session)
    }
}

@Composable
private fun PanoramaPane(
    viewer: StreetViewPanoramaView,
    session: StreetViewSession,
    modifier: Modifier
) {
    Box(modifier = modifier.background(Color(0xFF18232D))) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = {
                detachFromParent(viewer)
                viewer
            }
        )

        if (session.loading) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .background(Color(0x22000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { },
                contentAlignment = Alignment.Center
            ) {
                Surface(color = Color(0xEFFFFFFF), shape = CircleShape) {
                    CircularProgressIndicator(
                        color = Color(0xFF2E90FF),
                        modifier = Modifier.padding(14.dp).size(36.dp)
                    )
                }
            }
        }

        val captureDate = remember(session.panorama?.captureDate) {
            formatCaptureMonth(session.panorama?.captureDate)
        }
        if (captureDate != null) {
            Text(
                text = captureDate,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x99000000))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(12.dp)
        ) {
            // Pusula: ibre kuzeyin ekrandaki yerini gösterir (bakış açısının tersi),
            // dokununca bakış kuzeye çevrilir.
            RoundButton(
                icon = Icons.Filled.Explore,
                description = stringResource(R.string.txt_street_view_rotate_north),
                rotation = -session.cameraHeading.toFloat(),
                onClick = { session.faceNorth() }
            )
            RoundButton(
                icon = Icons.Filled.Close,
                description = stringResource(R.string.txt_close_street_view),
                onClick = { session.closePanorama() }
            )
        }

        Box(modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp)) {
            RoundButton(
                icon = if (session.expanded) Icons.Filled.FullscreenExit
                else Icons.Filled.Fullscreen,
                description = if (session.expanded) stringResource(R.string.txt_minimize) else stringResource(R.string.txt_fullscreen),
                onClick = { session.toggleExpanded() }
            )
        }
    }
}

/** ISO çekim tarihini veya ay/yıl bilgisini "Eylül 2026" biçimine çevirir. */
private fun formatCaptureMonth(captureDate: String?): String? {
    val value = captureDate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val locale = Locale.forLanguageTag("tr-TR")
    val textFormat = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern("MMMM uuuu")
        .toFormatter(locale)
    val month = runCatching { YearMonth.parse(value.take(7)) }
        .recoverCatching { YearMonth.parse(value, textFormat) }
        .getOrNull() ?: return null
    return month.format(DateTimeFormatter.ofPattern("LLLL uuuu", locale))
        .replaceFirstChar { it.titlecase(locale) }
}

/** Panorama üzerindeki yuvarlak düğmeler; referans arayüzle aynı görünüm. */
@Composable
private fun RoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    rotation: Float = 0f
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(Color(0xCC000000))
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.rotate(rotation)
        )
    }
}

/**
 * Ekranın en altındaki "bulunduğum yer" çubuğu: yol adı ve ters geokodlanmış adres.
 *
 * Street View açıkken uygulamanın kendi alt paneli (adres arama ve POI kısayolları)
 * gizleniyor; onun yerini bu çubuk alıyor.
 */
@Composable
private fun LocationBar(session: StreetViewSession, modifier: Modifier = Modifier) {
    val streetName = session.displayStreetName.orEmpty()
    val address = session.address?.takeIf { it.isNotBlank() && it != streetName }.orEmpty()

    val outline = Color(0xFFD2DEEA)
    val secondary = Color(0xFF52677B)

    Surface(
        color = Color(0xFFF9FBFE),
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, outline),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                // Adres uzunlugu degisse de kartin yuksekligi sabit kalir; bolge
                // etiketi kaldirildigi icin 120.dp'den indirildi.
                .height(86.dp)
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(Color(0xFFE3EEF8))
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = Color(0xFF1D639E),
                        modifier = Modifier.size(21.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = streetName.ifBlank { stringResource(R.string.txt_street_view_fallback_title) },
                        color = Color(0xFF19334C),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = address,
                        color = secondary,
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

/** Street View düğmesi, yükleme göstergesi ve kısa bilgi mesajı. */
@Composable
private fun BoxScope.Overlay(session: StreetViewSession) {
    // Ayri Street View dugmesi kaldirildi: kip artik harita katmanlari sayfasindaki
    // "Street View" anahtariyla aciliyor (MapLayersSheet.kt). Burada yalniz kapsama
    // kipinin ipucu kaliyor.

    if (session.mode == StreetViewSession.Mode.PICKING) {
        Surface(
            color = Color(0xCC000000),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (session.loading) stringResource(R.string.txt_street_view_searching) else stringResource(R.string.txt_street_view_tap_hint),
                    color = Color.White,
                    fontSize = 13.sp
                )
            }
        }
    }

}

/** A separate window keeps feedback above modal map menus in both orientations. */
@Composable
private fun BoxScope.MessageOverlay(session: StreetViewSession) {
    val message = session.message ?: return
    val accessibility = LocalAccessibilityManager.current
    val timeout = accessibility?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = 5000L, containsIcons = true,
        containsText = true, containsControls = true
    ) ?: 5000L
    LaunchedEffect(message, timeout) {
        delay(timeout)
        if (session.message == message) session.dismissMessage()
    }
    Dialog(
        onDismissRequest = { session.dismissMessage() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.apply {
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
                setGravity(Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
            }
        }
        Box(
            Modifier.fillMaxWidth().safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                color = Color(0xFF173247),
                contentColor = Color.White,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = .16f)),
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
            ) {
                Row(
                    Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null,
                        tint = Color(0xFF9CD8FF), modifier = Modifier.size(24.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.txt_street_view),
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(message, fontSize = 13.sp, lineHeight = 18.sp,
                            color = Color(0xFFE0EBF2), modifier = Modifier.padding(top = 3.dp))
                    }
                    IconButton(onClick = { session.dismissMessage() }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.txt_close),
                            tint = Color.White.copy(alpha = .8f), modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

/** AndroidView yeniden bağlarken görünümün eski ebeveyninde kalmamasını sağlar. */
private fun detachFromParent(view: View) {
    (view.parent as? ViewGroup)?.removeView(view)
}
