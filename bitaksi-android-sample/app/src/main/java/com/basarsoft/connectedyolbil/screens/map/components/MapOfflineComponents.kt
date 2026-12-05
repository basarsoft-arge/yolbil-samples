package com.basarsoft.connectedyolbil.screens.map.components

// Offline harita indirme ve durum göstergelerine ait UI bileşenlerini içerir.

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.support.device.isLandscape
import com.basarsoft.connectedyolbil.screens.map.logic.MapOfflineDraw
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.connectedyolbil.viewmodel.LocationAndInternetViewModel
import com.basarsoft.yolbil.core.MapPos

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun OfflineDownloadScreen(
    mapViewModel: MapViewModel,
    mainActivity: MainActivity
) {
    BackHandler(enabled = true) {
        mapViewModel.updateIsOnlyMapVisible(false)
        mapViewModel.updateCurrentSheetState(Enums.SheetType.SHEET_SELECT_SEARCHBAR)
    }

    val mapView = mapRuntimeController.mapView
    val ybSource = mapRuntimeController.ybOfflineStoredDataSource

    mapView!!.setFocusPos(AppSession.getLastKnowLocation(), 0.5f)
    mapView.setZoom(19f, 0.3f)
    if (ybSource != null) {
        val mapOfflineDraw = MapOfflineDraw(mapView, ybSource)

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLand = isLandscape()

            val frameWidth = if (isLand) {
                maxWidth * 0.3f
            } else {
                maxWidth * 0.85f
            }

            val frameHeight = frameWidth * 1.2f
            val overlayColor = Color(0xAA000000)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((maxHeight - frameHeight) / 2f)
                    .align(Alignment.TopCenter)
                    .background(overlayColor)
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((maxHeight - frameHeight) / 2f)
                    .align(Alignment.BottomCenter)
                    .background(overlayColor)
            )

            Box(
                modifier = Modifier
                    .width((maxWidth - frameWidth) / 2f)
                    .height(frameHeight)
                    .align(Alignment.CenterStart)
                    .background(overlayColor)
            )

            Box(
                modifier = Modifier
                    .width((maxWidth - frameWidth) / 2f)
                    .height(frameHeight)
                    .align(Alignment.CenterEnd)
                    .background(overlayColor)
            )

            Text(
                text = stringResource(R.string.txt_download_offline_map),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 50.dp),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            )

            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .width(frameWidth)
                    .height(frameHeight)
                    .border(3.dp, Color(0xFF1976D2), RectangleShape)
            )

            Box(
                modifier = Modifier
                    .let {
                        if (isLand) {
                            it.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 32.dp)
                        } else {
                            it.align(Alignment.BottomCenter).padding(bottom = 32.dp)
                        }
                    }
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .border(1.dp, Color.LightGray, RoundedCornerShape(16.dp))
                    .padding(16.dp)
                    .widthIn(max = if (isLand) 300.dp else Dp.Unspecified)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.txt_position_map_area),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = Color(0xFF424242),
                            textAlign = TextAlign.Center
                        ),
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Button(
                        onClick = {
                            mapOfflineDraw.downloadAreaInsideFrame(mainActivity, mapViewModel)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF00BCD4),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(50),
                    ) {
                        androidx.compose.material3.Icon(
                            painter = painterResource(id = R.drawable.download),
                            contentDescription = stringResource(R.string.txt_download),
                            modifier = Modifier.width(18.dp).height(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.txt_download_selected_area),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    } else {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(stringResource(R.string.txt_map_components_loading))
        }
    }
}

@Composable
fun SetLocation(viewModel: LocationAndInternetViewModel, mapViewModel: MapViewModel) {
    val location by viewModel.location.observeAsState()
    LaunchedEffect(location) {
        location?.let { loc ->
            val mapPos = MapPos(loc.longitude, loc.latitude)
            if (AppSession.getLastKnowLocation() == null) {
                AppSession.setLastKnowLocation(mapPos)
                mapRuntimeController.mapView?.setFocusPos(mapPos, 1f)
            }
        }
    }
}

@Composable
fun LocationAndInternetScreen(
    viewModel: LocationAndInternetViewModel,
    mapViewModel: MapViewModel,
    context: Context
) {
    val isLocationEnabled by viewModel.isLocationEnabled.collectAsState()
    val isInternetEnabled by viewModel.isInternetEnabled.collectAsState()

    if (!isLocationEnabled) {
        AlertDialog(
            onDismissRequest = {},
            title = {
                Text(
                    text = stringResource(id = R.string.txt_location_off),
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(id = R.string.txt_location_open),
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                }) {
                    Text(
                        stringResource(id = R.string.txt_settings_open),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            },
        )
    }
    if (mapViewModel.isCheckInternet.value && !isInternetEnabled) {
        AlertDialog(
            onDismissRequest = {},
            title = {
                Text(
                    text = stringResource(id = R.string.txt_network_connection),
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    stringResource(R.string.txt_network),
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                }) {
                    Text(
                        stringResource(R.string.txt_settings),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    mapViewModel.isCheckInternet.value = false
                }) {
                    Text(
                        stringResource(R.string.txt_close),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        )
    }
}
