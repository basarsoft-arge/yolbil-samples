package com.basarsoft.connectedyolbil.screens.splash

// Splash ve onboarding akisinda kullanilan ekran ve yardimci bilesenleri icerir.

import android.annotation.SuppressLint
import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.core.prefs.appPreferences as sharedPreferencesManager
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource

// Tutorial durumu runtime'da okunmalı; global sabit olarak alınırsa hep false kalabilir.



@SuppressLint("RememberReturnType")
@Composable
fun SplashScreen(navController: NavController, mainActivity: MainActivity, mapViewModel: MapViewModel, mapSettingsViewModel: MapSettingsViewModel) {
    val scale = remember { Animatable(0.5f) } // Logo'nun büyümesi için
    val rotation = remember { Animatable(0f) } // Logo'nun dönmesi için
    val sharedPrefsManagerState = remember { sharedPreferencesManager }


    LaunchedEffect(sharedPrefsManagerState) {

        sharedPrefsManagerState?.let {
            val tutorialSeen = it.isTutorialShown()
            if (!tutorialSeen){
                it.saveSetting("setAlternativeRoute", true)

            }


            val vehicleSelection = it.getVehicleSelection()
            val topSpeedVisible = it.getTopSpeedVisible("speed_limit")
            val liveTraffic = it.getSetting("setLiveTraffic", true)
            val alternativeRoute = it.getSetting("setAlternativeRoute", true)
            val avoidHighway = it.getSetting("setAvoidHighway")
            val useFerry = it.getSetting("setUseFerry")
            val avoidTollRoad = it.getSetting("setAvoidTollRoad")
            val avoidPrivateRoad = it.getSetting("setAvoidPrivateRoad")


            mapSettingsViewModel.updateSetting("setLiveTraffic", liveTraffic)
            mapSettingsViewModel.updateSetting("setAlternativeRoute", alternativeRoute)
            mapSettingsViewModel.updateSetting("setAvoidHighway", avoidHighway)
            mapSettingsViewModel.updateSetting("setUseFerry", useFerry)
            mapSettingsViewModel.updateSetting("setAvoidTollRoad", avoidTollRoad)
            mapSettingsViewModel.updateSetting("setAvoidPrivateRoad", avoidPrivateRoad)
            mapSettingsViewModel.updateTranslation(vehicleSelection)
            mapSettingsViewModel.updateTopSpeedVisible(topSpeedVisible)
            mapSettingsViewModel.loadTruckParamsFromSharedPreferences()
            mapSettingsViewModel.loadDangerousGoodsFromSharedPreferences()
        }
    }
    // Animasyonlar
    LaunchedEffect(sharedPrefsManagerState) {
        // Splash animasyonu (opsiyonel ama istersen kalsın)
        rotation.animateTo(
            targetValue = 360f,
            animationSpec = tween(durationMillis = 1000, easing = FastOutSlowInEasing)
        )
        scale.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1000, easing = FastOutSlowInEasing)
        )

        delay(1000)

        val tutorialSeen = sharedPrefsManagerState?.isTutorialShown() ?: false
        if (!tutorialSeen) {
            navController.navigate("tutorial") {
                popUpTo("splash") { inclusive = true }
            }
        } else {
            navController.navigate("main") {
                popUpTo("splash") { inclusive = true }
            }
        }
    }


    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface), // arka plan rengi
    ) {
        // (İstersen ortada animasyonlu ikonun)
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            val isDarkTheme = mapSettingsViewModel.isDarkMode

            Image(
                painter = painterResource(id = R.drawable.ic_app_icon),
                contentDescription = stringResource(R.string.txt_logo),
                modifier = Modifier
                    .size(140.dp)
                    .graphicsLayer(
                        scaleX = scale.value,
                        scaleY = scale.value,
                        rotationZ = rotation.value
                    ),
                colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(mapSettingsViewModel.appColors.AccentForeground)
            )

        }

        Image(
            painter = painterResource(id = R.drawable.ic_app_name),
            contentDescription = stringResource(R.string.txt_logo),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 2.dp)
                .size(100.dp),
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(mapSettingsViewModel.appColors.AccentForeground)

        )
    }

}

@Composable
fun TutorialScreen(navController: NavController, mapSettingsViewModel: MapSettingsViewModel) {
    val pages = listOf(R.drawable.tutorial1, R.drawable.tutorial2, R.drawable.tutorial3)
    val titles = listOf(
        stringResource(R.string.title_quick_start),
        stringResource(R.string.title_route_creation),
        stringResource(R.string.title_start_and_drive)
    )

    val descriptions = listOf(
        stringResource(R.string.desc_quick_start),
        stringResource(R.string.desc_route_creation),
        stringResource(R.string.desc_start_and_drive)
    )


    var pageIndex by remember { mutableStateOf(0) }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Sol: Görsel
            Image(
                painter = painterResource(id = pages[pageIndex]),
                contentDescription = titles[pageIndex],
                modifier = Modifier
                    .weight(1f)
                    .sizeIn(maxHeight = 280.dp)
            )

            Spacer(modifier = Modifier.width(24.dp))

            // Sağ: Metin + noktalar + butonlar
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = titles[pageIndex], style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = descriptions[pageIndex],
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    repeat(pages.size) { index ->
                        Box(
                            modifier = Modifier
                                .padding(4.dp)
                                .size(10.dp)
                                .background(
                                    color = if (index == pageIndex)
                                        mapSettingsViewModel.appColors.Primary500
                                    else
                                        mapSettingsViewModel.appColors.Primary100,
                                    shape = CircleShape
                                )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (pageIndex > 0) {
                        Button(
                            onClick = { pageIndex-- },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = mapSettingsViewModel.appColors.Primary100,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            )
                        ) {
                            Text(
                                text = stringResource(R.string.txt_back),
                                color = mapSettingsViewModel.appColors.AccentForeground
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Button(
                        onClick = {
                            if (pageIndex < pages.size - 1) {
                                pageIndex++
                            } else {
                                sharedPreferencesManager!!.setTutorialShown(true)
                                navController.navigate("main") {
                                    popUpTo("tutorial") { inclusive = true }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = mapSettingsViewModel.appColors.Primary500,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = if (pageIndex == pages.size - 1)
                                stringResource(R.string.txt_complete)
                            else
                                stringResource(R.string.txt_next)
                        )
                    }
                }
            }
        }
    } else {
        // 📱 DİKEY MOD — Senin orijinal yapın
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            Image(
                painter = painterResource(id = pages[pageIndex]),
                contentDescription = titles[pageIndex],
                modifier = Modifier.size(260.dp)
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 12.dp)) {
                Text(text = titles[pageIndex], style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = descriptions[pageIndex],
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            Row(
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth()
            ) {
                repeat(pages.size) { index ->
                    Box(
                        modifier = Modifier
                            .padding(4.dp)
                            .size(10.dp)
                            .background(
                                color = if (index == pageIndex)
                                    mapSettingsViewModel.appColors.Primary500
                                else
                                    mapSettingsViewModel.appColors.Primary100,
                                shape = CircleShape
                            )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (pageIndex > 0) {
                    Button(
                        onClick = { pageIndex-- },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = mapSettingsViewModel.appColors.Primary100,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.txt_back_page),
                            color = mapSettingsViewModel.appColors.AccentForeground
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                Spacer(modifier = Modifier.width(16.dp))

                Button(
                    onClick = {
                        if (pageIndex < pages.size - 1) {
                            pageIndex++
                        } else {
                            sharedPreferencesManager!!.setTutorialShown(true)
                            navController.navigate("main") {
                                popUpTo("tutorial") { inclusive = true }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = mapSettingsViewModel.appColors.Primary500,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = if (pageIndex == pages.size - 1)
                            stringResource(R.string.txt_complete)
                        else
                            stringResource(R.string.txt_next)
                    )
                }
            }
        }
    }
}




