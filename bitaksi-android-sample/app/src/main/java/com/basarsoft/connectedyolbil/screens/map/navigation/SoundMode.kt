package com.basarsoft.connectedyolbil.screens.map.navigation

object SoundMode {
    const val LOCAL_AI = "local_ai"
    const val DEFAULT = LOCAL_AI
    fun isLocalAi(raw: String?): Boolean = normalize(raw) == LOCAL_AI
    const val APP_VOICE = "app_voice"
    const val APP_VOICE_LEGACY = "app_voice_legacy"
    const val SYSTEM_TTS = "system_tts"

    fun normalize(raw: String?): String {
        return when (raw?.lowercase()) {
            null, "" -> DEFAULT
            "tts" -> SYSTEM_TTS
            "yolbil", "app_voice_dilan" -> APP_VOICE
            LOCAL_AI, APP_VOICE, APP_VOICE_LEGACY, SYSTEM_TTS -> raw.lowercase()
            else -> raw
        }
    }

    fun isSystemTts(raw: String?): Boolean = normalize(raw) == SYSTEM_TTS

    fun isAppVoice(raw: String?): Boolean = normalize(raw) != SYSTEM_TTS
}
