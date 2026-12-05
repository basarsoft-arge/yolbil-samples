//
//  VoiceGuidanceMode.swift
//  Yolbil Navigasyon
//
//  Navigation voice guidance filtering mode (Android parity)
//

import Foundation

/// Sesli komutun önemi; eşleme `NavigationTtsAnnouncer.category(forPriorityRawValue:)` içinde yapılır.
enum VoiceCommandCategory {
    case must
    case optional
}

/// Hangi komutların seslendirildiğini belirler.
/// Raw değerler Android `voice_guidance_mode` tercihiyle eşleşir.
enum VoiceGuidanceMode: String, CaseIterable, Identifiable {
    case allEnabled = "all_enabled"
    case mustOnly   = "must_only"
    case disabled   = "disabled"

    static let defaultMode: VoiceGuidanceMode = .allEnabled

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .allEnabled: return String(localized: "Tüm seslendirme açık", bundle: LanguageChangeHelper.bundle)
        case .mustOnly:   return String(localized: "Sadece zorunlu komutlar", bundle: LanguageChangeHelper.bundle)
        case .disabled:   return String(localized: "Seslendirme kapalı", bundle: LanguageChangeHelper.bundle)
        }
    }

    var shortLabel: String {
        switch self {
        case .allEnabled: return String(localized: "Tümü", bundle: LanguageChangeHelper.bundle)
        case .mustOnly:   return String(localized: "Zorunlu", bundle: LanguageChangeHelper.bundle)
        case .disabled:   return String(localized: "Kapalı", bundle: LanguageChangeHelper.bundle)
        }
    }

    /// `disabled` dışındaki modlarda ses aktif sayılır.
    var isEnabled: Bool { self != .disabled }

    /// Eski `voiceGuidanceEnabled` bool değerlerini de kabul eder.
    static func normalize(_ raw: String?) -> VoiceGuidanceMode {
        guard let rawValue = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !rawValue.isEmpty else {
            return defaultMode
        }
        let value = rawValue.lowercased()
        switch value {
        case "true", "on":   return .allEnabled
        case "false", "off": return .disabled
        default:             return VoiceGuidanceMode(rawValue: value) ?? defaultMode
        }
    }
}
