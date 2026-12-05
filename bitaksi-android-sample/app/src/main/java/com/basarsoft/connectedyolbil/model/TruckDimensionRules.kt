package com.basarsoft.connectedyolbil.model

import kotlin.math.roundToLong

// Kamyon ölçüleri (ağırlık, uzunluk, genişlik, yükseklik) için tek doğrulama noktası
// Slider aralığı, kayıt ve okuma aynı kuralları kullanır.
object TruckDimensionRules {

    /** Slider ve kayıt çözünürlüğü: arayüz değeri tek ondalıkla gösterir. */
    const val STEP = 0.1f

    data class Rule(val min: Float, val max: Float, val defaultValue: Float)

    const val WEIGHT = "param_weight"
    const val LENGTH = "param_length"
    const val WIDTH = "param_width"
    const val HEIGHT = "param_height"

    // Maksimumlar ve varsayılanlar mevcut değerlerdir; minimumlar 0 yerine pozitif ilk adım.
    private val rules = mapOf(
        WEIGHT to Rule(min = 1.0f, max = 100f, defaultValue = 42f),
        LENGTH to Rule(min = 1.0f, max = 30f, defaultValue = 12f),
        WIDTH to Rule(min = 1.0f, max = 5f, defaultValue = 2.5f),
        HEIGHT to Rule(min = 1.0f, max = 5f, defaultValue = 3.8f)
    )

    val keys: Set<String> get() = rules.keys

    fun ruleFor(key: String): Rule? = rules[key]

    /** Değeri adım çözünürlüğüne yuvarlar; geçersizse (NaN, sonsuz, 0, negatif, aralık dışı) null döner. */
    fun normalize(key: String, value: Float): Float? {
        val rule = rules[key] ?: return null
        if (!value.isFinite()) return null
        val rounded = roundToStep(value)
        return rounded.takeIf { it > 0f && it >= rule.min && it <= rule.max }
    }

    /** Kayıttan okunan değer: geçerliyse korunur (yuvarlanmış), değilse varsayılan kullanılır. */
    fun valueOrDefault(key: String, stored: Float): Float {
        val rule = rules.getValue(key)
        return normalize(key, stored) ?: rule.defaultValue
    }

    // Tek ondalığa (STEP = 0.1) yuvarlar; double üzerinden yapılır ki 3.8000002 gibi float artıkları kalmasın.
    private fun roundToStep(value: Float): Float = ((value.toDouble() * 10.0).roundToLong() / 10.0).toFloat()
}
