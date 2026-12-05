//
//  GuidanceSoundType.swift
//  Yolbil Navigasyon
//
//  Yönlendirme türü seçimi (Android GuidanceSoundType karşılığı)
//

import Foundation

/// Yönlendirme türü, 1. derece navigasyon anonslarının sesli mi yoksa bip ile mi çalınacağını belirler.
/// Raw değerler Android `guidance_sound_type` tercihiyle birebir aynıdır.
enum GuidanceSoundType: String, CaseIterable, Identifiable {
    case voice = "voice"
    case beep = "beep"

    /// Varsayılan yönlendirme türü sesli yönlendirmedir.
    static let defaultType: GuidanceSoundType = .voice

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .voice: return String(localized: "Sesli yönlendirme", bundle: LanguageChangeHelper.bundle)
        case .beep: return String(localized: "Bip ile yönlendirme", bundle: LanguageChangeHelper.bundle)
        }
    }

    var isBeep: Bool { self == .beep }

    /// Bilinmeyen ya da boş değerler varsayılan sesli yönlendirmeye çevrilir.
    static func normalize(_ raw: String?) -> GuidanceSoundType {
        let value = raw?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() ?? ""
        return GuidanceSoundType(rawValue: value) ?? defaultType
    }
}
