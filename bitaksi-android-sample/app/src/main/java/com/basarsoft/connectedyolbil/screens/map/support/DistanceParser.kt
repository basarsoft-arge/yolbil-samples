package com.basarsoft.connectedyolbil.screens.map.support

// Ekranda gösterilen mesafe metinlerini metre cinsine çevirmek için kullanılır.

fun parseDistanceToMeters(text: String): Int {
    return when {
        text.contains("km") -> {
            val value = text.replace("km", "").replace(",", ".").trim().toFloatOrNull() ?: 0f
            (value * 1000).toInt()
        }

        text.contains("m") -> {
            text.replace("m", "").trim().toIntOrNull() ?: 0
        }

        else -> 0
    }
}
