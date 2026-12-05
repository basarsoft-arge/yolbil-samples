package com.basarsoft.connectedyolbil.screens.arnavigation

// AR navigasyon ekraninda kullanilan kamera ve goruntu bilesenlerini icerir.

import android.content.Context
import android.content.res.Configuration
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.screens.map.navigation.getDirectionText
import com.basarsoft.connectedyolbil.screens.map.navigation.getLottieAnimForDirection
import com.basarsoft.connectedyolbil.screens.map.navigation.getPngIconForDirection
import com.basarsoft.connectedyolbil.viewmodel.AROverlayViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import android.app.Activity
import com.basarsoft.connectedyolbil.core.location.PermissionUtils

@Composable
fun ARNavigationScreen(
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel,
    context: Context = LocalContext.current,
    lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current
) {
    BackHandler(enabled = true) {
    }
    val overlayViewModel = remember { AROverlayViewModel(mapViewModel, context) }
    Box(modifier = Modifier.fillMaxSize()) {
        CameraPreview(lifecycleOwner = lifecycleOwner, modifier = Modifier.matchParentSize().zIndex(0f))
        AROverlay(viewModel = overlayViewModel, modifier = Modifier.matchParentSize().zIndex(1f),mapSettingsViewModel)
        IconButton(
            onClick = { mapViewModel.changeArNavigation.value = !mapViewModel.changeArNavigation.value },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_map),
                contentDescription = stringResource(R.string.txt_close_ar_navigation),
                modifier = Modifier.size(48.dp)
            )
        }
    }

    LaunchedEffect(Unit) {
        overlayViewModel.startSensors()
    }

    DisposableEffect(Unit) {
        onDispose {
            overlayViewModel.stopSensors()
        }
    }
}

@Composable
fun CameraPreview(lifecycleOwner: LifecycleOwner, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val lifecycleOwnerState = rememberUpdatedState(lifecycleOwner)

    val cameraProviderState = remember { mutableStateOf<ProcessCameraProvider?>(null) }
    val retryCountState = remember { mutableStateOf(0) }

    fun pickAvailableSelector(provider: ProcessCameraProvider): CameraSelector? {
        return when {
            provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
            else -> null
        }
    }

    fun hasCameraPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun bindCamera() {
        if (!hasCameraPermission()) {
            Log.w("CameraPreview", "Camera permission not granted; skipping bind")
            return
        }
        val cameraProvider = ProcessCameraProvider.getInstance(context).get()
        cameraProviderState.value = cameraProvider
        try {
            val preview = Preview.Builder().build().apply {
                setSurfaceProvider(previewView.surfaceProvider)
            }
            val selector = pickAvailableSelector(cameraProvider)
            if (selector == null) {
                Log.e("CameraPreview", "No available camera on device")
                return
            }
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(lifecycleOwnerState.value, selector, preview)
            Log.d("CameraPreview", "Camera bound successfully")
            retryCountState.value = 0
        } catch (e: Exception) {
            Log.e("CameraPreview", "Error binding camera: ${e.message}")
            if (retryCountState.value < 3) {
                retryCountState.value = retryCountState.value + 1
                try {
                    kotlinx.coroutines.delay(300L * retryCountState.value)
                } catch (_: Exception) {}
                bindCamera()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission()) {
            (context as? Activity)?.let { activity ->
                PermissionUtils.requestCameraPermission(activity)
            }
        } else {
            bindCamera()
        }
    }

    LaunchedEffect(previewView) {
        if (hasCameraPermission()) {
            bindCamera()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            cameraProviderState.value?.let { provider ->
                runCatching { provider.unbindAll() }
                Log.d("CameraPreview", "Camera unbound on dispose")
            }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier.fillMaxSize()
    )
}

@Composable
fun AROverlay(
    viewModel: AROverlayViewModel,
    modifier: Modifier = Modifier,
    mapSettingsViewModel: MapSettingsViewModel
) {
    if (!viewModel.isVisible.value) return

    val mapViewModel = viewModel.mapViewModel
    val speed = mapSettingsViewModel.currentSpeed.value
    val command = getDirectionText(mapViewModel.dynamicManifestCommand.value)
    val distance = mapViewModel.dynamicManifestDistance.value
    val manifestText = mapViewModel.dynamicManifestText.value

    val lottieRes = getLottieAnimForDirection(mapViewModel.dynamicManifestCommand.value)
    val pngRes = getPngIconForDirection(mapViewModel.dynamicManifestCommand.value)

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(
        modifier = modifier.fillMaxSize()
            .padding(WindowInsets.navigationBars.asPaddingValues())) {

        if (lottieRes != null) {
            val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(lottieRes))
            val progress by animateLottieCompositionAsState(composition, iterations = LottieConstants.IterateForever)

            LottieAnimation(
                composition = composition,
                progress = { progress },
                modifier = Modifier
                    .size(200.dp)
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
            )
        } else {
            Image(
                painter = painterResource(id = pngRes),
                contentDescription = stringResource(R.string.txt_direction_icon),
                modifier = Modifier
                    .size(120.dp)
                    .align(Alignment.TopCenter)
                    .padding(top = 32.dp)
            )
        }

        // Bilgi Paneli
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 16.dp, top = 230.dp)
                .background(
                    color = Color(0xCC000000),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(vertical = 12.dp, horizontal = 20.dp)
        ) {
            Column(horizontalAlignment = Alignment.Start) {
                Text(
                    text = "$distance m",
                    color = Color.White,
                    fontSize = 20.sp
                )
                Text(
                    text = command,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Text(
                    text = manifestText,
                    color = Color.LightGray,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        // Hız göstergesi (yatayda üst sol, dikeyde alt sol)
        Box(
            modifier = Modifier
                .let {
                    if (isLandscape)
                        it.align(Alignment.TopStart).padding(start = 16.dp, top = 16.dp)
                    else
                        it.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 16.dp)
                }
                .size(80.dp)
                .border(2.dp, Color.White, CircleShape)
                .background(Color(0x99000000), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$speed",
                    color = Color.White,
                    fontSize = 20.sp
                )
                Text(
                    text = "km/s",
                    color = Color.White,
                    fontSize = 14.sp
                )
            }
        }

        // Mod değiştirme butonu
        IconButton(
            onClick = {
                mapViewModel.changeArNavigation.value = !mapViewModel.changeArNavigation.value
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .size(56.dp)
                .background(Color.White, shape = CircleShape)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_map),
                contentDescription = stringResource(R.string.txt_switch_to_map_mode),
                tint = Color.Black,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}







