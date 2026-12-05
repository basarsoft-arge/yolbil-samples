package com.basarsoft.connectedyolbil.screens.map.navigation

import android.content.Context
import android.util.Log
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.yolbil.navigation.AssetsVoiceNarrator
import com.basarsoft.yolbil.utils.AssetUtils
import com.basarsoft.yolbil.utils.ZippedAssetPackage

private const val COMMAND_VOICES_ASSET = "CommandVoices.zip"
private const val COMMAND_VOICES_LEGACY_ASSET = "CommandVoicesLegacy.zip"
private const val TAG = "VoiceNarratorFactory"

/** The phone narrator in use; radar and corridor clips play on it so they never overlap the maneuver voice. */
@Volatile
var phoneVoiceNarrator: AssetsVoiceNarrator? = null
    private set

/** The Android Auto narrator in use, for the same reason. */
@Volatile
var carVoiceNarrator: AssetsVoiceNarrator? = null
    private set

fun createNavigationVoiceNarrator(soundMode: String): AssetsVoiceNarrator {
    // EMA kayıt çalamadığı için bip seçiliyken bipi çalan normal oynatıcı kullanılır.
    if (SoundMode.isLocalAi(soundMode) && !GuidanceBeep.isSelected()) {
        return ConnectedLocalSpeech.narrator(MyApplication.instance, false).also { phoneVoiceNarrator = it }
    }
    val assetName = resolveVoiceAssetName(soundMode)

    return runCatching {
        createVoiceNarrator(assetName)
    }.onFailure {
        Log.w(TAG, "Voice package $assetName could not be loaded, using default package: ${it.message}")
    }.getOrElse {
        createVoiceNarrator(COMMAND_VOICES_ASSET)
    }.also {
        // Seçili yönlendirme türü (sesli / bip) oynatıcının 1. derece anonslarına uygulanır.
        GuidanceBeep.configure(it)
        phoneVoiceNarrator = it
    }
}

fun createAndroidAutoNavigationVoiceNarrator(
    context: Context,
    soundMode: String
): AssetsVoiceNarrator {
    // EMA kayıt çalamadığı için bip seçiliyken bipi çalan normal oynatıcı kullanılır.
    if (SoundMode.isLocalAi(soundMode) && !GuidanceBeep.isSelected()) {
        return ConnectedLocalSpeech.narrator(context, true).also { carVoiceNarrator = it }
    }
    val assetName = resolveVoiceAssetName(soundMode)

    return runCatching {
        createReliableAndroidAutoVoiceNarrator(context, assetName)
    }.onFailure {
        Log.w(TAG, "Android Auto voice package $assetName could not be loaded, using default package: ${it.message}")
    }.getOrElse {
        createReliableAndroidAutoVoiceNarrator(context, COMMAND_VOICES_ASSET)
    }.also {
        // Seçili yönlendirme türü (sesli / bip) oynatıcının 1. derece anonslarına uygulanır.
        GuidanceBeep.configure(it)
        carVoiceNarrator = it
    }
}

private fun resolveVoiceAssetName(soundMode: String): String =
    when (SoundMode.normalize(soundMode)) {
        SoundMode.APP_VOICE_LEGACY -> COMMAND_VOICES_LEGACY_ASSET
        else -> COMMAND_VOICES_ASSET
    }

private fun createVoiceNarrator(assetName: String): AssetsVoiceNarrator {
    return AssetsVoiceNarrator(
        ZippedAssetPackage(
            AssetUtils.loadAsset(assetName)
        )
    )
}

private fun createReliableAndroidAutoVoiceNarrator(
    context: Context,
    assetName: String
): AssetsVoiceNarrator {
    return ReliableAndroidAutoVoiceNarrator(
        context.applicationContext,
        ZippedAssetPackage(
            AssetUtils.loadAsset(assetName)
        )
    )
}
