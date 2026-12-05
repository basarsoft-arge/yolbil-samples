
//  Konum aksiyon sheet'inde gösterilen seçimi taşır.

import Foundation

struct LocationSelection: Identifiable {
    enum Source {
        /// Arama sonucu, son aramalar veya favori listesi.
        case search
        /// Haritaya uzun basılan nokta; adı ters geokodlamayla sonradan gelir.
        case mapPoint
        /// Haritadaki ev/iş markerı.
        case savedPlace
    }

    /// Seçim kimliği kamera ve geç geokodlama eşleşmesi için değişir.
    let id = UUID()
    var result: SearchResult
    /// Kayıtlı ev/iş seçimlerinde sheet güncel kaydı okur.
    let savedPlaceKind: FavoriteStorageKind?
    let source: Source
    /// Uzun basma adı henüz çözülmediyse false olur.
    var isNameResolved: Bool
}
