package com.basarsoft.connectedyolbil.screens.map.components

import androidx.compose.ui.res.stringResource
import com.basarsoft.connectedyolbil.R
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.basarsoft.connectedyolbil.screens.map.poi.MapPoiDetailController
import com.basarsoft.connectedyolbil.screens.map.poi.MapPoiDetailState

@Composable
fun MapPoiDetailDialog(controller: MapPoiDetailController, onRoute: (Double, Double, String) -> Unit) {
    val state = controller.state ?: return
    val colors = MaterialTheme.colorScheme
    val name = state.poi?.adi?.takeIf { it.isNotBlank() } ?: state.selection.name.ifBlank { stringResource(R.string.tile_poi_location) }
    val photos = state.poi?.photoUrls.orEmpty()
    var expandedPhoto by remember(state.selection.id) { mutableStateOf<Int?>(null) }
    val longitude = state.poi?.lon ?: state.selection.longitude
    val latitude = state.poi?.lat ?: state.selection.latitude
    val canRoute = longitude != null && latitude != null && longitude.isFinite() && latitude.isFinite() &&
        longitude in -180.0..180.0 && latitude in -90.0..90.0 && (longitude != 0.0 || latitude != 0.0)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Surface(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.5f),
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = colors.surface, shadowElevation = 8.dp
        ) {
            Box(Modifier.fillMaxSize()) {
                val cover = photos.firstOrNull()
                if (cover != null) {
                    AsyncImage(model = cover, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.48f)))
                }
                Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        val foreground = if (cover == null) colors.onSurface else Color.White
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f).then(
                                if (cover != null) Modifier.clickable(
                                    onClickLabel = stringResource(R.string.tile_poi_expand_photo)
                                ) { expandedPhoto = 0 } else Modifier
                            ).padding(8.dp)) {
                                Text(name, color = foreground, style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold)
                                listOfNotNull(state.poi?.kategori, state.poi?.ustKategori)
                                    .filter { it.isNotBlank() }.distinct().joinToString(" · ")
                                    .takeIf { it.isNotEmpty() }?.let { Text(it, color = foreground) }
                            }
                            IconButton(onClick = controller::dismiss) {
                                Icon(Icons.Default.Close, stringResource(R.string.tile_poi_close), tint = foreground)
                            }
                        }
                        if (photos.size > 1) {
                            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                itemsIndexed(photos.drop(1)) { index, url ->
                                    AsyncImage(model = url,
                                        contentDescription = stringResource(R.string.tile_poi_photo_description, name, index + 2),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(80.dp, 64.dp).clip(RoundedCornerShape(10.dp))
                                            .clickable { expandedPhoto = index + 1 })
                                }
                            }
                        }
                        Surface(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(16.dp),
                            color = colors.surface.copy(alpha = 0.94f)) {
                            PoiInformation(state, controller::retry)
                        }
                    }
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                    Button(
                        onClick = { if (canRoute) onRoute(longitude!!, latitude!!, name) }, enabled = canRoute,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().heightIn(min = 52.dp)
                    ) {
                        Icon(Icons.Default.Directions, null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.tile_poi_route), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    expandedPhoto?.let { initial ->
        if (photos.isNotEmpty()) {
            Dialog(onDismissRequest = { expandedPhoto = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Surface(Modifier.fillMaxWidth().fillMaxHeight(0.9f), shape = RoundedCornerShape(24.dp), color = Color(0xFF101820)) {
                    PoiPhotoGallery(photos, name, false, Modifier.fillMaxSize(), initialPage = initial,
                        fullImage = true, onClose = { expandedPhoto = null })
                }
            }
        }
    }
}

@Composable
private fun PoiPhotoGallery(
    photos: List<String>, name: String, loading: Boolean, modifier: Modifier,
    initialPage: Int = 0, fullImage: Boolean = false,
    onExpand: ((Int) -> Unit)? = null, onClose: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val pager = rememberPagerState(initialPage = initialPage.coerceIn(0, (photos.size - 1).coerceAtLeast(0)), pageCount = { photos.size })
    Box(modifier.background(Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceVariant)))) {
        if (photos.isEmpty()) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = CircleShape, color = colors.surface.copy(alpha = 0.65f)) {
                    Icon(Icons.Default.Place, null, Modifier.padding(18.dp).size(36.dp), tint = colors.primary)
                }
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.tile_poi_no_photos), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            }
        } else {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { photos[it] }) { page ->
                var attempt by remember(photos[page]) { mutableIntStateOf(0) }
                val context = LocalContext.current
                val request = remember(photos[page], attempt, context) {
                    ImageRequest.Builder(context).data(photos[page]).crossfade(true).build()
                }
                key(attempt) {
                    SubcomposeAsyncImage(
                        model = request, contentDescription = stringResource(R.string.tile_poi_photo_description, name, page + 1),
                        contentScale = if (fullImage) ContentScale.Fit else ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().then(if (onExpand != null) Modifier.clickable(onClickLabel = context.getString(R.string.tile_poi_expand_photo)) { onExpand(page) } else Modifier),
                        loading = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.dp) } },
                        error = {
                            Column(Modifier.fillMaxSize().background(colors.surfaceVariant).padding(20.dp),
                                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.BrokenImage, null, tint = colors.onSurfaceVariant)
                                Text(stringResource(R.string.tile_poi_photo_error), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.tile_poi_retry)) }
                            }
                        }
                    )
                }
            }
            // Bottom scrim keeps gallery controls readable on bright photos.
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(65.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.48f)))))
            Row(Modifier.align(Alignment.BottomEnd).padding(14.dp).clip(RoundedCornerShape(20.dp))
                .background(Color.Black.copy(alpha = 0.48f)).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Default.PhotoLibrary, null, Modifier.size(16.dp), tint = Color.White)
                Text(stringResource(R.string.tile_poi_photo_count, pager.currentPage + 1, photos.size), color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            if (photos.size > 1) {
                Row(Modifier.align(Alignment.BottomStart).padding(20.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(photos.size.coerceAtMost(7)) { index ->
                        Box(Modifier.height(5.dp).width(if (index == pager.currentPage.coerceAtMost(6)) 18.dp else 5.dp)
                            .clip(CircleShape).background(Color.White.copy(alpha = if (index == pager.currentPage.coerceAtMost(6)) 1f else 0.45f)))
                    }
                }
            }
        }
        if (onExpand != null && photos.isNotEmpty()) {
            IconButton(onClick = { onExpand(pager.currentPage) },
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                    .background(Color.Black.copy(alpha = 0.42f), CircleShape)) {
                Icon(Icons.Default.Fullscreen, context.getString(R.string.tile_poi_expand_photo), tint = Color.White)
            }
        }
        onClose?.let {
            IconButton(onClick = it, modifier = Modifier.align(Alignment.TopEnd).padding(10.dp)
                .background(Color.Black.copy(alpha = 0.42f), CircleShape)) {
                Icon(Icons.Default.Close, stringResource(R.string.tile_poi_close), tint = Color.White)
            }
        }
    }
}

@Composable
private fun PoiInformation(state: MapPoiDetailState, retry: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme
    fun open(action: String, uri: Uri) {
        runCatching { context.startActivity(Intent(action, uri)) }.onFailure {
            Toast.makeText(context, context.getString(R.string.tile_poi_no_app), Toast.LENGTH_SHORT).show()
        }
    }
    Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        when {
            state.loading -> {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.tile_poi_loading), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            state.error -> {
                Text(stringResource(R.string.tile_poi_error), color = colors.onSurfaceVariant)
                FilledTonalButton(onClick = retry) { Text(stringResource(R.string.tile_poi_retry)) }
            }
            else -> state.poi?.let { poi ->
                val address = listOfNotNull(poi.mahalle, poi.csbm, poi.ilce, poi.il).filter { it.isNotBlank() }.distinct().joinToString(", ")
                if (address.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(18.dp), color = colors.surfaceVariant.copy(alpha = 0.45f)) {
                        Row(Modifier.padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.LocationOn, null, tint = colors.primary, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) { PoiDetailField(stringResource(R.string.tile_poi_address), address) }
                            IconButton(onClick = {
                                clipboard.setText(AnnotatedString(address))
                                Toast.makeText(context, context.getString(R.string.tile_poi_copied), Toast.LENGTH_SHORT).show()
                            }) { Icon(Icons.Default.ContentCopy, stringResource(R.string.tile_poi_copy_address), Modifier.size(20.dp), tint = colors.primary) }
                        }
                    }
                }
                val phones = listOf(R.string.tile_poi_phone to poi.telefon, R.string.tile_poi_mobile to state.mobilePhone)
                    .mapNotNull { (label, value) -> value?.trim()?.takeIf(String::isNotEmpty)?.let { label to it } }
                    .distinctBy { it.second }
                phones.forEach { (label, phone) ->
                    OutlinedButton(onClick = { open(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null)) },
                        shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Icon(Icons.Default.Phone, null, Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)); Text("${stringResource(label)}: $phone")
                    }
                }
                poi.web?.trim()?.takeIf { it.isNotBlank() }?.let { web ->
                    val uri = Uri.parse(if (web.contains("://")) web else "https://$web")
                    if (uri.scheme?.lowercase() in listOf("http", "https")) {
                        OutlinedButton(onClick = { open(Intent.ACTION_VIEW, uri) }, shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Icon(Icons.Default.Language, null, Modifier.size(18.dp)); Spacer(Modifier.width(10.dp)); Text(stringResource(R.string.tile_poi_website))
                        }
                    }
                }
                poi.email?.takeIf { it.isNotBlank() }?.let { PoiDetailField(stringResource(R.string.tile_poi_email), it) }
                if (address.isBlank() && phones.isEmpty() && poi.web.isNullOrBlank() && poi.email.isNullOrBlank()) {
                    Text(stringResource(R.string.tile_poi_no_contact), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun PoiDetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
