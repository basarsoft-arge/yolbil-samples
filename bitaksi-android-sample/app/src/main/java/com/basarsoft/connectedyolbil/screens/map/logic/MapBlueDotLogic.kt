package com.basarsoft.connectedyolbil.screens.map.logic

// Kullanıcı konumu ve mavi nokta görselleştirmesine ait harita işlemlerini içerir.

import android.app.Activity
import android.content.Context
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.os.Looper
import com.basarsoft.connectedyolbil.MainActivity
import com.basarsoft.connectedyolbil.application.mapRuntimeController
import com.basarsoft.connectedyolbil.screens.map.navigation.IconPrefs
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import com.basarsoft.yolbil.core.BinaryData
import com.basarsoft.yolbil.datasources.BlueDotDataSource
import com.basarsoft.yolbil.graphics.Bitmap
import com.basarsoft.yolbil.graphics.Color
import com.basarsoft.yolbil.utils.BitmapUtils
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

internal const val ANDROID_AUTO_BLUE_DOT_SIZE = 100f

fun applyPedestrianVisualStyle(blueDotDataSource: BlueDotDataSource, centerSize: Float = 25f) {
    blueDotDataSource.setPedestrianVisualStyle(
        centerSize,
        Color(14, 122, 254, 60),
        Color(14, 122, 254, 155),
        1f,
        12.0,
        42f,
        Color(14, 122, 254, 52),
        Color(14, 122, 254, 145),
        1f
    )
}

fun applyAndroidAutoLowAccuracyStyle(blueDotDataSource: BlueDotDataSource) {
    applyPedestrianVisualStyle(blueDotDataSource, centerSize = 36f)
    blueDotDataSource.setLowAccuracyWarningStyle(
        "", // boş metin: SDK'nın metni, uygulama dilinde
        16f,
        3f,
        1f,
        4.5f,
        Color(14, 122, 254, 255),
        Color(255, 255, 255, 255)
    )
}

internal fun hasActiveOrPreviewRoute(vm: MapViewModel): Boolean {
    return vm.isRoutingStarted.value || (mapRuntimeController.navigationResult != null)
}

fun reapplySavedBlueDotIcon(activity: Activity, mapViewModel: MapViewModel) {
    val type = IconPrefs.get(activity)
    val resId = IconPrefs.resIdFor(type)
    applyBlueDotAppearance(activity, mapViewModel, type, resId)
}

fun androidToYolbilBitmapPng(androidBmp: android.graphics.Bitmap): Bitmap {
    return BitmapUtils.createBitmapFromAndroidBitmap(androidBmp)
}

fun updateBlueDotIconForVehicle(
    activity: Activity,
    mapViewModel: MapViewModel,
    mapSettingsViewModel: MapSettingsViewModel
) {
    val type = mapSettingsViewModel.vehicleType.value
    val resId = IconPrefs.resIdFor(type)
    val action = { applyBlueDotAppearance(activity, mapViewModel, type, resId) }
    if (Looper.myLooper() == Looper.getMainLooper()) action() else
        (activity as? MainActivity)?.runOnUiThread { action() }
}

private fun applyBlueDotAppearance(
    activity: Activity,
    mapViewModel: MapViewModel,
    type: Int,
    fallbackBitmapResId: Int
) {
    val resources = activity.resources
    val isTablet = resources.configuration.smallestScreenWidthDp >= 600
    if (applyBlueDotAppearanceCore(
            activity,
            resources,
            mapViewModel,
            type,
            fallbackBitmapResId,
            useTabletScaling = isTablet,
            allowModelForPhone = true
        )
    ) {
        mapRuntimeController.mapView?.invalidate()
    }
}

private fun applyBlueDotAppearanceCore(
    context: Context?,
    resources: Resources,
    mapViewModel: MapViewModel,
    type: Int,
    fallbackBitmapResId: Int,
    useTabletScaling: Boolean,
    allowModelForPhone: Boolean
): Boolean {
    val runtime = mapRuntimeController
    val modelResId = IconPrefs.modelResIdFor(type)
    val customModelPath = if (context != null && IconPrefs.isCustomSelection(type)) {
        IconPrefs.getCustomModelPath(context)
    } else null
    val customModelScale = if (context != null && IconPrefs.isCustomSelection(type)) {
        IconPrefs.getCustomModelScale(context)
    } else null

    var phoneApplied = false
    var aaApplied = false
    if (allowModelForPhone) {
        val modelBytes = when {
            modelResId != null -> runCatching { loadBlueDotModelBytes(resources, modelResId) }.getOrNull()
            !customModelPath.isNullOrBlank() -> runCatching { loadBlueDotModelBytesFromFile(customModelPath) }.getOrNull()
            else -> null
        }
        if (modelBytes != null) {
            val baseScale = customModelScale ?: IconPrefs.modelScaleFor(type)
            val phoneScale = baseScale * 0.8f
            phoneApplied = runtime.blueDotDataSource?.let {
                it.setCustomModel(BinaryData(modelBytes.clone()), phoneScale)
                true
            } ?: false
        }
    }

    val needsFallbackOnPhone = !phoneApplied
    val needsFallbackOnAA = runtime.blueDotDataSourceAA != null
    if (needsFallbackOnPhone || needsFallbackOnAA) {
        val androidBmp = BitmapFactory.decodeResource(resources, fallbackBitmapResId)
        val ybBmp = androidToYolbilBitmapPng(androidBmp)
        if (needsFallbackOnPhone) {
            phoneApplied = runtime.blueDotDataSource?.let {
                it.setCustomBitmap(ybBmp, 60f)
                true
            } ?: false
        }
        if (needsFallbackOnAA) {
            aaApplied = runtime.blueDotDataSourceAA?.let {
                it.setCustomBitmap(ybBmp, ANDROID_AUTO_BLUE_DOT_SIZE)
                true
            } ?: false
        }
    }
    if (aaApplied) {
        runCatching { com.basarsoft.connectedyolbil.auto.controls.AAMapControls.requestSingleFrame() }
    }
    return phoneApplied || aaApplied
}

fun applyBlueDotAppearanceHeadless(
    context: Context,
    mapViewModel: MapViewModel
) {
    val type = IconPrefs.get(context)
    val fallbackBitmapResId = IconPrefs.resIdFor(type)
    applyBlueDotAppearanceCore(
        context,
        context.resources,
        mapViewModel,
        type,
        fallbackBitmapResId,
        useTabletScaling = false,
        allowModelForPhone = false
    )
}

@Throws(IOException::class)
private fun loadBlueDotModelBytes(resources: Resources, resId: Int): ByteArray {
    resources.openRawResource(resId).use { input ->
        val buffer = ByteArrayOutputStream()
        val temp = ByteArray(4096)
        while (true) {
            val read = input.read(temp)
            if (read == -1) break
            buffer.write(temp, 0, read)
        }
        return buffer.toByteArray()
    }
}

@Throws(IOException::class)
private fun loadBlueDotModelBytesFromFile(path: String): ByteArray {
    val file = File(path)
    if (!file.exists()) {
        throw IOException("Model file not found: $path")
    }
    return file.readBytes()
}
