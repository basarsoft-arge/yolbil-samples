package com.basarsoft.connectedyolbil.screens.map.logic

import com.basarsoft.connectedyolbil.screens.map.state.MapOfflineState

// Offline indirme ve offline mod state geçişlerini tek yerde toplar.
// ViewModel burada yalnızca yönlendirici rol oynar.
class MapOfflineDelegate(
    private val onOfflineModeChanged: (Boolean) -> Unit
) {
    fun updateDownloadRunning(state: MapOfflineState, isRunning: Boolean) {
        state.updateDownloadRunning(isRunning)
    }

    fun updateDownloadProgress(state: MapOfflineState, progress: Int?) {
        state.updateDownloadProgress(progress)
    }

    fun updateDownloadBytes(state: MapOfflineState, downloaded: Long?, total: Long?) {
        state.updateDownloadBytes(downloaded, total)
    }

    fun updateDownloadPromptVisible(state: MapOfflineState, visible: Boolean) {
        state.updatePromptVisible(visible)
    }

    fun requestDownloadConfirmation(
        state: MapOfflineState,
        hasOfflineData: Boolean,
        mandatory: Boolean
    ) {
        // Veri zaten varsa veya indirme sürüyorsa kullanıcıya tekrar prompt gösterilmez.
        if (state.isDownloadRunning.value || hasOfflineData) return
        state.showInitialPrompt(mandatory)
    }

    fun showUpdatePrompt(
        state: MapOfflineState,
        currentVersion: String?,
        remoteVersion: String
    ) {
        state.showUpdatePrompt(currentVersion, remoteVersion)
    }

    fun consumeForceDownloadFlag(state: MapOfflineState): Boolean {
        return state.consumeForceDownloadFlag()
    }

    fun updateOfflineMode(state: MapOfflineState, isActive: Boolean) {
        state.updateOfflineModeActive(isActive)
        onOfflineModeChanged(isActive)
    }
}
