package com.basarsoft.connectedyolbil.screens.map.contracts

import com.basarsoft.connectedyolbil.constants.Enums

// Arama sheet'i açılırken ViewModel'e verilen başlangıç isteği.
// Arama ekranı hangi sheet'e geri dönecek, hangi metinle açılacak gibi geçici UI bilgileri burada taşınır.
data class SearchSheetRequest(
    val returnSheet: Enums.SheetType = Enums.SheetType.NONE, // Arama tamamlanınca geri dönülecek sheet tipi
    val query: String = "", // Arama çubuğunda başlangıçta gösterilecek metin
    val selectText: Boolean = false // Ekran açılınca mevcut metin seçili gelsin mi?
)
