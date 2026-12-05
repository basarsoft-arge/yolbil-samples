package com.basarsoft.connectedyolbil.screens.map.navigation

import android.content.Context
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.yolbil.navigation.AssetsVoiceNarrator
import com.basarsoft.yolbil.navigation.CommandPriorityEnum
import com.basarsoft.yolbil.speech.LocalSpeechPlayer

/** Single local audio owner shared by phone and Android Auto. */
object ConnectedLocalSpeech {
    private var player: LocalSpeechPlayer? = null
    @Synchronized private fun shared(context: Context): LocalSpeechPlayer =
        player ?: LocalSpeechPlayer(context.applicationContext).also { player = it }

    @Synchronized fun cancel() { player?.cancel() }
    fun isSelected() = SoundMode.isLocalAi(MyApplication.instance.mapSettingsViewModel.soundMode.value)
    private fun allowed(car: Boolean): Boolean {
        val settings = MyApplication.instance.mapSettingsViewModel
        return isSelected() && VoiceGuidanceMode.isEnabled(settings.voiceGuidanceMode.value) &&
            (MapVMProvider.get()?.isCarMode?.value == true)==car
    }
    fun narrator(context: Context, car: Boolean): AssetsVoiceNarrator = object : AssetsVoiceNarrator(shared(context),
        if(car) VoiceOutputTarget.ANDROID_AUTO else VoiceOutputTarget.PHONE) {
        private fun active() = allowed(car)
        override fun playSpeechText(text: String, priority: CommandPriorityEnum) {
            if(active()) { setOutputActive(true); super.playSpeechText(text,priority) }
        }
        override fun playSpeechEvent(json: String) {
            if(active()) { setOutputActive(true); super.playSpeechEvent(json) }
        }
        override fun resetSpeech() { if(active()) super.resetSpeech() }
        override fun cancelSpeech() { if(active()) super.cancelSpeech() }
    }
}
