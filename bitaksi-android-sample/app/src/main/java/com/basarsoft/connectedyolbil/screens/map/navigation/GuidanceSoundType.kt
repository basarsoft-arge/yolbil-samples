package com.basarsoft.connectedyolbil.screens.map.navigation

/** Yönlendirme türü, 1. derece navigasyon anonslarının sesli mi yoksa bip ile mi çalınacağını belirler. */
object GuidanceSoundType {
    const val VOICE = "voice"
    const val BEEP = "beep"

    /** Telefon ve Android Auto'nun ortak okuduğu tercih anahtarıdır. */
    const val PREF_KEY = "guidance_sound_type"

    /** Bilinmeyen ya da boş değerler varsayılan sesli yönlendirmeye çevrilir. */
    fun normalize(raw: String?): String = when (raw?.trim()?.lowercase()) {
        BEEP -> BEEP
        else -> VOICE
    }

    fun isBeep(raw: String?): Boolean = normalize(raw) == BEEP
}
