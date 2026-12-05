package com.basarsoft.connectedyolbil.model

// Konum aksiyon sheet'inde (Yol Tarifi / Başlat / Kaydet) gösterilen seçimi taşır.

import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.dto.DTOAddressInfo

data class LocationSelection(
    val address: DTOAddressInfo,
    // Seçim kayıtlı ev/iş adresine aitse anahtarı; sheet adresi her seferinde
    // SharedPreferences'tan güncel okur ve haritaya ayrıca seçim pini koyulmaz.
    val savedPlaceKey: String? = null,
    // Sheet kapatılınca dönülecek sheet (örn. açık rota önizlemesi).
    val returnSheet: Enums.SheetType = Enums.SheetType.NONE,
    // POI aramasından gelen seçimin kaynağı; kapatma davranışını belirler.
    val poiSource: PoiSource? = null
) {
    enum class PoiSource {
        // Listeden seçildi: kapatınca POI işaretçileri temizlenir.
        LIST,
        // İşaretçiye basıldı: kapatınca işaretçiler kalır, liste yeniden açılır.
        MAP_MARKER
    }
}
