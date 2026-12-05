package com.basarsoft.connectedyolbil.screens.map.state

// Ekranlara ait ozellestirilmis state nesnelerini ve state gecis yardimcilarini icerir.

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.basarsoft.connectedyolbil.constants.Enums

class MapOfflineState {
    val isDownloadRunning: MutableState<Boolean> = mutableStateOf(false)
    val downloadProgress: MutableState<Int?> = mutableStateOf(null)
    val downloadBytes: MutableState<Long?> = mutableStateOf(null)
    val downloadTotalBytes: MutableState<Long?> = mutableStateOf(null)

    val isPromptVisible: MutableState<Boolean> = mutableStateOf(false)
    val isPromptMandatory: MutableState<Boolean> = mutableStateOf(false)
    val promptType: MutableState<Enums.OfflineDownloadPromptType> =
        mutableStateOf(Enums.OfflineDownloadPromptType.INITIAL)
    val installedVersion: MutableState<String?> = mutableStateOf(null)
    val availableVersion: MutableState<String?> = mutableStateOf(null)
    private val shouldForceDownload: MutableState<Boolean> = mutableStateOf(false)

    val isOfflineModeActive: MutableState<Boolean> = mutableStateOf(false)

    fun updateDownloadRunning(isRunning: Boolean) {
        isDownloadRunning.value = isRunning
    }

    fun updateDownloadProgress(progress: Int?) {
        downloadProgress.value = progress?.coerceIn(0, 100)
    }

    fun updateDownloadBytes(downloaded: Long?, total: Long?) {
        downloadBytes.value = downloaded
        downloadTotalBytes.value = total
    }

    fun updatePromptVisible(visible: Boolean) {
        isPromptVisible.value = visible
        if (!visible) {
            resetPromptState()
        }
    }

    fun showInitialPrompt(mandatory: Boolean) {
        isPromptMandatory.value = mandatory
        promptType.value = Enums.OfflineDownloadPromptType.INITIAL
        installedVersion.value = null
        availableVersion.value = null
        shouldForceDownload.value = false
        isPromptVisible.value = true
    }

    fun showUpdatePrompt(currentVersion: String?, remoteVersion: String) {
        promptType.value = Enums.OfflineDownloadPromptType.UPDATE
        installedVersion.value = currentVersion
        availableVersion.value = remoteVersion
        isPromptMandatory.value = false
        shouldForceDownload.value = true
        isPromptVisible.value = true
    }

    fun consumeForceDownloadFlag(): Boolean {
        val value = shouldForceDownload.value
        shouldForceDownload.value = false
        return value
    }

    fun updateOfflineModeActive(isActive: Boolean) {
        isOfflineModeActive.value = isActive
    }

    private fun resetPromptState() {
        isPromptMandatory.value = false
        promptType.value = Enums.OfflineDownloadPromptType.INITIAL
        availableVersion.value = null
        installedVersion.value = null
        shouldForceDownload.value = false
    }
}
