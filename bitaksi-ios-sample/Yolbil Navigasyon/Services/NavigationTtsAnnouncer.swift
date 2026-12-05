//
//  NavigationTtsAnnouncer.swift
//  Yolbil Navigasyon
//
//  Turns navigation commands into spoken sentences when the user picked
//  the system TTS voice (Android NavigationTtsManager parity)
//

import Foundation
import YolbilMobileSDK

/// "TTS Sesi" seçiliyken navigasyon komutlarını cümleye çevirip
/// `VoiceGuidanceManager` üzerinden seslendirir. Uygulama ses paketi
/// (Dilan / Çağla) seçiliyse seslendirmeyi SDK narrator'ı yaptığı için
/// buradaki tüm anonslar atlanır.
final class NavigationTtsAnnouncer {

    static let shared = NavigationTtsAnnouncer()

    /// Android ile aynı: 3.5 sn içinde gelen ikinci komut seslendirilmez.
    private let minimumGapSeconds: TimeInterval = 3.5

    private var lastAnnouncementTime: TimeInterval = 0
    private var lastSpokenStaticIndex: Int?

    private init() {}

    /// Navigasyon başlarken/biterken çağrılır; anons geçmişini sıfırlar.
    func reset() {
        lastAnnouncementTime = 0
        lastSpokenStaticIndex = nil
        VoiceGuidanceManager.shared.stopSpeaking()
    }

    /// Yeni bir komut geldiğinde seslendirir (Android `onCommandReady` akışı).
    /// Mod filtresi async güvenliği için burada da doğrulanır.
    func announce(command: YBNavigationCommand) {
        guard isSystemTtsActive else { return }
        guard !Self.shouldSuppressNarrator(
            mode: SettingsManager.shared.voiceGuidanceMode,
            category: Self.commandCategory(from: command)
        ) else { return }

        // Bip modunda TTS konuşmaz; yalnızca manevra anında, TTS'in bekleme ve tekrar kurallarına girmeden bir kez bip çalar.
        if GuidanceBeep.shared.isSelected {
            if GuidanceBeep.shared.isManeuverMoment(command), GuidanceBeep.shared.claimManeuverBeep(command) {
                _ = GuidanceBeep.shared.playInsteadOfSpeech(priority: command.getPriority())
            }
            return
        }

        // Hedefe varış anonsunu SDK/uygulama akışı zaten yönetiyor.
        guard !containsDestinationReached(command) else { return }

        guard let nextCommands = command.getNextCommands(), nextCommands.size() > 0 else { return }

        let now = Date().timeIntervalSinceReferenceDate
        guard now - lastAnnouncementTime >= minimumGapSeconds else { return }

        let staticIndex = max(0, Int(command.getStaticManifestCommandIndex()))
        guard lastSpokenStaticIndex != staticIndex else { return }

        let text = buildText(from: command)
        guard !text.isEmpty else { return }

        lastSpokenStaticIndex = staticIndex
        lastAnnouncementTime = now
        VoiceGuidanceManager.shared.speakNavigation(text)
    }

    /// Bip modunda TTS seçiliyken yeniden rota hesaplaması başlarken, Dilan/Çağla'daki SDK bipiyle aynı anda bir kez bip çalar.
    func beepRouteRecalculation() {
        guard isSystemTtsActive, GuidanceBeep.shared.isSelected else { return }
        _ = GuidanceBeep.shared.playInsteadOfSpeech(priority: .COMMAND_PRIORITY_HIGH)
    }

    /// Rota yeniden hesaplandığında seslendirilir (Android `onNavigationRecalculated` akışı).
    func announceRouteRecalculating() {
        guard isSystemTtsActive else { return }
        // Bip modunda yeniden rota konuşulmaz; bip hesaplama başlarken beepRouteRecalculation ile çalar.
        guard !GuidanceBeep.shared.isSelected else { return }

        let now = Date().timeIntervalSinceReferenceDate
        guard now - lastAnnouncementTime >= minimumGapSeconds else { return }

        lastAnnouncementTime = now
        lastSpokenStaticIndex = nil
        VoiceGuidanceManager.shared.speakNavigation(String(localized: "Rota yeniden hesaplanıyor.", bundle: LanguageChangeHelper.bundle), interrupt: true)
    }

    // MARK: - Command Category

    /// `YBCommandPriorityEnum` → MUST/OPTIONAL eşlemesi; tanımsız değerler MUST sayılır.
    static func commandCategory(from command: YBNavigationCommand) -> VoiceCommandCategory {
        category(forPriorityRawValue: command.getPriority().rawValue)
    }

    static func category(forPriorityRawValue raw: Int) -> VoiceCommandCategory {
        switch raw {
        case 1, 2, 3: return .optional
        default:      return .must
        }
    }

    static func shouldSuppressNarrator(mode: VoiceGuidanceMode, category: VoiceCommandCategory) -> Bool {
        mode == .disabled || (mode == .mustOnly && category == .optional)
    }

    // MARK: - Private

    private var isSystemTtsActive: Bool {
        SettingsManager.shared.voiceGuidanceEnabled && SettingsManager.shared.soundMode.isSystemTts
    }

    private func containsDestinationReached(_ command: YBNavigationCommand) -> Bool {
        guard let commands = command.getCommands() else { return false }
        for index in 0..<Int(commands.size()) {
            let turnCommand = commands.get(Int32(index))
            if BaseMapViewModel.getCommandName(from: turnCommand) == "REACHED_YOUR_DESTINATION" {
                return true
            }
        }
        return false
    }

    /// Komutlar arasından seslendirilecek manevrayı seçer: dönüş benzeri
    /// komutlar önceliklidir, yoksa ilk komut kullanılır (Android parity).
    private func spokenCommandName(from command: YBNavigationCommand) -> String? {
        guard let commands = command.getCommands(), commands.size() > 0 else { return nil }

        var fallback: String?
        for index in 0..<Int(commands.size()) {
            let turnCommand = commands.get(Int32(index))
            let name = BaseMapViewModel.getCommandName(from: turnCommand)
            guard name != "NO_COMMAND" else { continue }

            if (name.hasPrefix("TURN_") && name != "TURN_12_OCLOCK")
                || name.hasPrefix("KEEP_") || name.hasPrefix("STAY_")
                || name.contains("ROUNDABOUT") || name.contains("UTURN") {
                return name
            }

            if fallback == nil { fallback = name }
        }
        return fallback
    }

    private func buildText(from command: YBNavigationCommand) -> String {
        // SDK'nın cümlesi, uygulama dilinde (Localization API; çeviri yoksa Türkçe).
        if let text = LocalizationManager.shared.resolveInAppLanguage({ YBNavigationTextResolver.getManeuverSpeech($0, command: command, includeRoadName: true) }),
           !text.isEmpty {
            return text
        }

        let distanceText = formatDistanceForSpeech(command.getDistanceToCommand())

        let roadName = command.getNextRoadName()?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let roadPart = roadName.isEmpty ? "" : " \(roadName) yönünde"

        return (distanceText + roadPart + actionPart(for: spokenCommandName(from: command)))
            .trimmingCharacters(in: .whitespaces)
    }

    private func formatDistanceForSpeech(_ distance: Double) -> String {
        guard distance.isFinite, distance >= 0 else { return "" }

        if distance >= 1000.0 {
            let roundedKm = (distance / 100.0).rounded() / 10.0
            if roundedKm.truncatingRemainder(dividingBy: 1.0) == 0 {
                return "\(Int(roundedKm)) kilometre sonra"
            }
            return "\(roundedKm) kilometre sonra"
        }

        let normalizedDistance = max(10, Int(distance / 10.0) * 10)
        return "\(normalizedDistance) metre sonra"
    }

    private func actionPart(for commandName: String?) -> String {
        guard let name = commandName else { return " düz git" }

        switch name {
        // Dönel kavşak
        case "TAKE_FIRST_EXIT_ON_ROUNDABOUT": return " dönel kavşaktan birinci çıkıştan çık"
        case "TAKE_SECOND_EXIT_ON_ROUNDABOUT": return " dönel kavşaktan ikinci çıkıştan çık"
        case "TAKE_THIRD_EXIT_ON_ROUNDABOUT": return " dönel kavşaktan üçüncü çıkıştan çık"
        case "TAKE_FOURTH_EXIT_ON_ROUNDABOUT": return " dönel kavşaktan dördüncü çıkıştan çık"
        case "TAKE_FIFTH_EXIT_ON_ROUNDABOUT": return " dönel kavşaktan beşinci çıkıştan çık"
        case "TAKE_SIXTH_EXIT_ON_ROUNDABOUT": return " dönel kavşaktan altıncı çıkıştan çık"

        // Sağa dönüşler
        case "TURN_RIGHT_SHARP": return " sağa keskin dön"
        case "TURN_FAR_RIGHT": return " en sağa dön"
        case "TURN_SECOND_RIGHT": return " ikinci sağa dön"
        case "TURN_THIRD_RIGHT": return " üçüncü sağa dön"
        case "TURN_RIGHT_AT_THE_END_OF_ROAD": return " yolun sonunda sağa dön"
        case "TURN_RIGHT_ONTO_ACCOMODATION": return " konaklama noktasına doğru sağa dön"
        case "STAY_RIGHT": return " sağda kal"
        case "CONTINUE_RIGHT": return " sağdan devam et"
        case "TURN_RIGHT": return " sağa dön"

        // Sola dönüşler
        case "TURN_LEFT_SHARP": return " sola keskin dön"
        case "TURN_FAR_LEFT": return " en sola dön"
        case "TURN_SECOND_LEFT": return " ikinci sola dön"
        case "TURN_THIRD_LEFT": return " üçüncü sola dön"
        case "TURN_LEFT_AT_THE_END_OF_ROAD": return " yolun sonunda sola dön"
        case "TURN_LEFT_ONTO_ACCOMODATION": return " konaklama noktasına doğru sola dön"
        case "STAY_LEFT": return " solda kal"
        case "CONTINUE_LEFT": return " soldan devam et"
        case "TURN_LEFT": return " sola dön"

        // Düz / orta
        case "CONTINUE_MIDDLE": return " ortadan devam et"
        case "GO_STRAIGHT": return " düz git"

        // Saat yönü komutları (12 = düz, 3 = sağ, 6 = geri, 9 = sol)
        case "TURN_12_OCLOCK": return " düz git"
        case "TURN_1_OCLOCK", "TURN_2_OCLOCK": return " hafif sağa dön"
        case "TURN_3_OCLOCK": return " sağa dön"
        case "TURN_4_OCLOCK", "TURN_5_OCLOCK": return " keskin sağa dön"
        case "TURN_6_OCLOCK": return " u dönüşü yap"
        case "TURN_7_OCLOCK", "TURN_8_OCLOCK": return " keskin sola dön"
        case "TURN_9_OCLOCK": return " sola dön"
        case "TURN_10_OCLOCK", "TURN_11_OCLOCK": return " hafif sola dön"

        // Diğer yönlendirmeler
        case "UTURN": return " u dönüşü yap"
        case "SERVICE_ROAD": return " servis yolundan devam et"
        case "PEDESTRIAN_ROAD": return " yaya yolundan devam et"
        case "UNDERPASS": return " alt geçitten geç"
        case "OVERPASS": return " üst geçitten geç"
        case "ABOUT_THE_ENTER_TUNNEL": return " tünele gir"
        case "IN_TUNNEL": return " tüneldesin"
        case "AFTER_TUNNEL": return " tünelden sonra devam et"
        case "EXCEEDED_THE_SPEED_LIMIT": return " hızın limitin üzerindedir"
        // Bağlaç komutlar: spokenCommandName bunları turn-priority komut varsa seçmez.
        // Tek başına gelseler de yalnızca mesafe duyulur, eylem eklenmez.
        case "THEN", "AFTERWARDS", "ALONG": return ""
        case "WILL_REACH_YOUR_DESTINATION": return " hedefine ulaşacaksın"
        case "REACHED_YOUR_DESTINATION": return " hedefine vardın"

        default:
            if name.contains("ROUNDABOUT") { return " dönel kavşakta devam et" }
            return " düz git"
        }
    }
}
