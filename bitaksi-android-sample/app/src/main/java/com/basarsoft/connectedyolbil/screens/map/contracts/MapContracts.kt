package com.basarsoft.connectedyolbil.screens.map.contracts

import com.basarsoft.connectedyolbil.constants.Enums
import com.basarsoft.connectedyolbil.model.IncidentType

// Harita ekranının Compose tarafından gözlemlenen özet UI state modeli.
// Amaç, ekranda gerçekten ihtiyaç duyulan görünür durumu tek nesnede toplamak.
data class MapUiState(
    val currentSheet: Enums.SheetType = Enums.SheetType.NONE, // Ekranda açık olan alt sheet
    val isRouting: Boolean = false, // Rota hesaplama / gösterme akışı aktif mi?
    val isRoutingStarted: Boolean = false, // Turn-by-turn navigasyon gerçekten başladı mı?
    val isLoading: Boolean = false, // Genel yüklenme durumu
    val isLoadingPoi: Boolean = false, // POI arama / çizim yüklenmesi
    val isInPipMode: Boolean = false, // Activity Picture-in-Picture modunda mı?
    val activeMeasureMode: Enums.MeasureMode = Enums.MeasureMode.NONE, // Şu an çalışan ölçüm modu
    val pendingMeasureMode: Enums.MeasureMode = Enums.MeasureMode.NONE, // Harita hazır olunca başlatılacak ölçüm modu
    val measureResultText: String = "", // Ölçüm kartında gösterilen sonuç özeti
    val incidentReportSheetVisible: Boolean = false, // Olay bildirimi seçim sheet'i açık mı?
    val incidentReportConfirmationVisible: Boolean = false, // Olay bildirimi onay ekranı açık mı?
    val incidentReportSending: Boolean = false, // Olay bildirimi servise gönderiliyor mu?
    val selectedIncidentType: IncidentType? = null // Kullanıcının seçtiği olay tipi
)

// Harita ekranına dışarıdan gönderilen basit UI niyetleri.
// Şu an küçük tutuluyor; ileride View -> Action -> ViewModel akışı büyürse bu yapı genişletilebilir.
sealed interface MapAction {
    data object EnsureDefaultSheet : MapAction // Hiç sheet açık değilse varsayılan arama sheet'ini aç.
}
