package com.basarsoft.connectedyolbil.screens.map.navigation

object VoiceGuidanceMode {
    const val ALL = "all"
    const val MUST_ONLY = "must_only"
    const val OFF = "off"

    fun normalize(raw: String?): String = when (raw?.lowercase()?.trim()) {
        ALL -> ALL
        MUST_ONLY -> MUST_ONLY
        OFF -> OFF
        "all_enabled" -> ALL   // iOS parity alias
        "disabled" -> OFF      // iOS parity alias
        "true" -> ALL          // migration from legacy boolean pref
        "false" -> OFF
        else -> ALL            // null, "" ve bilinmeyen değerler → varsayılan açık
    }

    fun isEnabled(mode: String) = normalize(mode) != OFF

    fun shouldPlay(mode: String, category: NavigationCommandCategory): Boolean =
        when (normalize(mode)) {
            OFF -> false
            MUST_ONLY -> category == NavigationCommandCategory.MUST
            else -> true
        }

    fun shouldSpeakTtsCommand(
        mode: String,
        category: NavigationCommandCategory,
        hasNextCommand: Boolean,
        destinationReached: Boolean
    ): Boolean {
        if (!shouldPlay(mode, category)) return false
        return (hasNextCommand && !destinationReached) ||
            (normalize(mode) == MUST_ONLY && category == NavigationCommandCategory.MUST)
    }

}
