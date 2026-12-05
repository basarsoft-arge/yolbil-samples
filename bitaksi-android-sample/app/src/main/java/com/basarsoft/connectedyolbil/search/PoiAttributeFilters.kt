package com.basarsoft.connectedyolbil.search

import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import androidx.annotation.StringRes
import com.basarsoft.connectedyolbil.R

/**
 * POI attribute rehberindeki ("Kullanışlı attribute'lar") istemci filtreleri.
 *
 * Tanınmayan bir attribute adı ya da geçersiz operatör sunucuda hata vermez, filtre
 * sessizce yok sayılır. Bu yüzden adlar ve operatörler serbest metin değil, bu listedir.
 */
enum class PoiAttribute(val key: String, val operators: Set<String>) {
    WORKING_HOURS("working hours", setOf("openat", "open", "close", "fullday")),
    FOOD_CARD("food card", setOf("contains")),
    DELIVERY("delivery", setOf("equals")),
    ALCOHOLIC_DRINK("alcoholic drink", setOf("equals")),
    ATM_ONSITE("atm onsite", setOf("equals")),
    ATM_ACCESS("atm access", setOf("contains")),
    ATM_SERVICE("atm service", setOf("equals")),
    ATM_MONEY_RECOGNITION("atm money recognition", setOf("equals")),
    ATM_COIN("atm coin", setOf("equals")),
    ATM_BARCODE_READER("atm barcode reader", setOf("equals")),
    GREEN_CHARGE("green charge", setOf("equals")),
    SOCKET("socket", setOf("contains")),
    RATING("rating", setOf("ge", "g", "le", "l")),
    STOP_TYPE("stop type", setOf("contains")),
    LOCATION_TYPE("location type", setOf("contains")),
    CAPACITY("capacity", setOf("equals")),
    PRICE("price", setOf("contains")),
    OUTLET("outlet", setOf("equals")),
    HISTORICAL("historical", setOf("equals")),
    FLOOR_NUMBER("floor number", setOf("equals"))
}

/** Tek bir `poiAttr@<attribute>&<operatör>` filtresi. Aynı anahtardaki değerler VEYA ile birleşir. */
data class PoiAttributeFilter(
    val attribute: PoiAttribute,
    val operator: String,
    val values: List<String>
) {
    init {
        require(operator in attribute.operators) { "${attribute.key} does not support operator $operator" }
        require(values.isNotEmpty() && values.none(String::isBlank)) { "Attribute filter needs a value" }
    }

    val filterKey: String get() = "poiAttr@${attribute.key}&$operator"

    companion object {
        private val TURKEY: ZoneId = ZoneId.of("Europe/Istanbul")

        /** Verilen anda açık olanlar. Servis saat dilimi dönüşümü yapmaz; değer Türkiye saatiyle gönderilir. */
        fun openAt(moment: ZonedDateTime = ZonedDateTime.now(TURKEY)): PoiAttributeFilter {
            val local = moment.withZoneSameInstant(TURKEY)
            val day = local.dayOfWeek.name.lowercase(Locale.ROOT)
            val time = String.format(Locale.ROOT, "%02d:%02d", local.hour, local.minute)
            return PoiAttributeFilter(PoiAttribute.WORKING_HOURS, "openat", listOf("$day=$time"))
        }
    }
}

/** Ekranda çip olarak sunulan hazır filtre. Değerler POI attribute rehberindeki örneklerdir. */
class PoiFilterPreset(@StringRes val labelRes: Int, val build: () -> PoiAttributeFilter)

val POI_FILTER_PRESETS: List<PoiFilterPreset> = listOf(
    PoiFilterPreset(R.string.txt_poi_filter_open_now) { PoiAttributeFilter.openAt() },
    PoiFilterPreset(R.string.txt_poi_filter_delivery) { PoiAttributeFilter(PoiAttribute.DELIVERY, "equals", listOf("yes")) },
    PoiFilterPreset(R.string.txt_poi_filter_alcohol) { PoiAttributeFilter(PoiAttribute.ALCOHOLIC_DRINK, "equals", listOf("yes")) },
    PoiFilterPreset(R.string.txt_poi_filter_multinet) { PoiAttributeFilter(PoiAttribute.FOOD_CARD, "contains", listOf("multinet")) },
    PoiFilterPreset(R.string.txt_poi_filter_outdoor_atm) { PoiAttributeFilter(PoiAttribute.ATM_ACCESS, "contains", listOf("outdoor")) },
    PoiFilterPreset(R.string.txt_poi_filter_dc_charging) { PoiAttributeFilter(PoiAttribute.SOCKET, "contains", listOf("dc;ccs")) },
    PoiFilterPreset(R.string.txt_poi_filter_rating) { PoiAttributeFilter(PoiAttribute.RATING, "ge", listOf("4")) }
)
