//
//  SoundMode.swift
//  Yolbil Navigasyon
//
//  Navigation voice source selection (Android SoundMode parity)
//

import Foundation

/// Sesli yönlendirmede kullanılacak ses kaynağı.
/// Raw değerler Android tarafındaki `sound_mode` tercihiyle birebir aynıdır.
enum SoundMode: String, CaseIterable, Identifiable {
#if YOLBIL_LOCAL_SPEECH
    /// SDK'nın yerel (çevrimdışı) Türkçe sesi (EMA). Listede ilk sırada görünür.
    /// Yalnız yerel sesli SDK ile derlenen hedefte (SWIFT_ACTIVE_COMPILATION_CONDITIONS += YOLBIL_LOCAL_SPEECH) görünür.
    case localAi = "local_ai"
#endif
    /// Uygulama ses paketi ("Dilan").
    case appVoice = "app_voice"
    /// Önceki uygulama ses paketi ("Çağla").
    case appVoiceLegacy = "app_voice_legacy"
    /// Cihazın kendi TTS motoru.
    case systemTts = "system_tts"

    /// Android ile aynı varsayılan: yerel sesli derlemede EMA, diğerlerinde uygulama ses paketi.
#if YOLBIL_LOCAL_SPEECH
    static let defaultMode: SoundMode = .localAi
#else
    static let defaultMode: SoundMode = .appVoice
#endif

    var id: String { rawValue }

    var displayName: String {
        switch self {
        case .appVoice: return "Dilan"
        case .appVoiceLegacy: return "Çağla"
        case .systemTts: return String(localized: "TTS Sesi", bundle: LanguageChangeHelper.bundle)
#if YOLBIL_LOCAL_SPEECH
        case .localAi: return "EMA"
#endif
        }
    }

    /// SDK narrator'ına verilecek ses paketi; sistem TTS'inde paket kullanılmaz.
    var voiceAssetName: String? {
        switch self {
        case .appVoice: return "CommandVoices.zip"
        case .appVoiceLegacy: return "CommandVoicesLegacy.zip"
        case .systemTts: return nil
#if YOLBIL_LOCAL_SPEECH
        // Yalnız yerel ses oyuncusu açılamazsa kullanılır.
        case .localAi: return "CommandVoices.zip"
#endif
        }
    }

    var isSystemTts: Bool { self == .systemTts }

    var isAppVoice: Bool { self != .systemTts }

    /// Android `SoundMode.normalize` karşılığı: eski ve kısaltılmış
    /// tercih değerleri de geçerli bir moda çevrilir.
    static func normalize(_ raw: String?) -> SoundMode {
        let value = raw?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() ?? ""
        switch value {
        case "": return defaultMode
        case "tts": return .systemTts
        case "yolbil", "app_voice_dilan": return .appVoice
        default: return SoundMode(rawValue: value) ?? defaultMode
        }
    }
}
