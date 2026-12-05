//
//  VoiceGuidanceManager.swift
//  Yolbil Navigasyon
//
//  Voice guidance and audio instructions for navigation
//

import Foundation
import AVFoundation
import CoreLocation

/// Voice guidance manager for spoken navigation instructions
class VoiceGuidanceManager: NSObject {
    // MARK: - Properties
    private let speechSynthesizer = AVSpeechSynthesizer()
    private var isEnabled: Bool = true
    private var lastAnnouncedInstruction: String?
    private let announcementDistances: [Double] = [1000, 500, 200, 100, 50] // meters
    
    // MARK: - Singleton
    static let shared = VoiceGuidanceManager()
    
    // MARK: - Initialization
    override private init() {
        super.init()
        speechSynthesizer.delegate = self
        setupAudioSession()
    }
    
    // MARK: - Public Methods
    
    /// Enable or disable voice guidance
    func setEnabled(_ enabled: Bool) {
        isEnabled = enabled
        if !enabled {
            stopSpeaking()
        }
    }
    
    /// Announce navigation instruction
    func announce(_ instruction: RouteInstruction, distance: Double) {
        guard isEnabled else { return }
        
        let text = formatInstruction(instruction, distance: distance)
        
        // Avoid repeating the same instruction
        if text == lastAnnouncedInstruction {
            return
        }
        
        speak(text)
        lastAnnouncedInstruction = text
    }
    
    /// Announce general message
    func announceMessage(_ message: String) {
        guard isEnabled else { return }
        speak(message)
    }
    
    /// Stop current speech
    func stopSpeaking() {
        if speechSynthesizer.isSpeaking {
            speechSynthesizer.stopSpeaking(at: .immediate)
        }
        lastAnnouncedInstruction = nil
    }

    // MARK: - System TTS voice guidance (SoundMode.systemTts)

    /// Prepares the audio session before system-TTS guidance starts.
    func prepareForNavigation() {
        setupAudioSession()
    }

    /// System voices offered in Ses Ayarları for the app language.
    /// Android lists at most 8 engine voices for the app language; mirrored here.
    func availableNavigationVoices() -> [AVSpeechSynthesisVoice] {
        let allVoices = AVSpeechSynthesisVoice.speechVoices()
        let targetLanguage = Self.ttsLanguageCode
        let matching = allVoices.filter { $0.language.lowercased().hasPrefix(targetLanguage) }
        let voices = matching.isEmpty ? allVoices : matching

        let sorted = voices.sorted { lhs, rhs in
            let nameOrder = lhs.name.localizedCaseInsensitiveCompare(rhs.name)
            if nameOrder != .orderedSame {
                return nameOrder == .orderedAscending
            }
            // Aynı ses adının kalite varyantları: sıradan → gelişmiş → premium
            return lhs.quality.rawValue < rhs.quality.rawValue
        }

        return Array(sorted.prefix(8))
    }

    /// The voice a navigation announcement will use with the current selection.
    func selectedNavigationVoice() -> AVSpeechSynthesisVoice? {
        let identifier = SettingsManager.shared.ttsVoiceIdentifier
        if !identifier.isEmpty,
           let stored = availableNavigationVoices().first(where: { $0.identifier == identifier }) {
            return stored
        }
        return availableNavigationVoices().first
            ?? AVSpeechSynthesisVoice(language: Self.ttsLanguageCode == "en" ? "en-US" : "tr-TR")
    }

    /// Android: TTS dili uygulama dilinden alınır (tr → tr-TR, en → en-US);
    /// diğer dillerde cihazın varsayılan ses dili kullanılır.
    private static var ttsLanguageCode: String {
        let appLanguage = SettingsManager.shared.systemLanguage.lowercased()
        if appLanguage.hasPrefix("tr") { return "tr" }
        if appLanguage.hasPrefix("en") { return "en" }
        return String(AVSpeechSynthesisVoice.currentLanguageCode().prefix(2)).lowercased()
    }

    /// Speaks a navigation announcement with the system TTS voice.
    /// - Parameter interrupt: `true` flushes the queue (Android `QUEUE_FLUSH`),
    ///   `false` lets the current utterance finish first (`QUEUE_ADD`).
    func speakNavigation(_ text: String, interrupt: Bool = false) {
        guard !text.isEmpty else { return }
        guard SettingsManager.shared.voiceGuidanceEnabled,
              SettingsManager.shared.soundMode.isSystemTts else { return }

        speak(text, interrupt: interrupt)
    }

    // MARK: - Tracked announcements (SDK NavigationSpeechQueue)

    /// token -> konuşma; konuşma kimliği -> tamamlama. Ana thread'de kullanılır.
    private var trackedUtterances: [String: AVSpeechUtterance] = [:]
    private var trackedCompletions: [ObjectIdentifier: () -> Void] = [:]

    /// Radar/koridor uyarısını sistem TTS ile okur ve bitişini (bitti, kesildi, iptal) tam bir kez
    /// bildirir. Android `speakTracked` gibi seçili ses modundan bağımsızdır: uygulama ses paketinde
    /// kaydı olmayan uyarılar da okunur. Mevcut konuşmayı kesmez, arkasına eklenir. Ana thread.
    @discardableResult
    func speakTracked(_ text: String, onFinished: @escaping () -> Void) -> String {
        let token = "tracked-\(UUID().uuidString)"
        guard !text.isEmpty else {
            onFinished()
            return token
        }
        let utterance = speak(text, interrupt: false)
        trackedUtterances[token] = utterance
        trackedCompletions[ObjectIdentifier(utterance)] = onFinished
        return token
    }

    /// Takip edilen konuşmayı durdurur; tamamlaması hemen ve bir kez çalışır. Ana thread.
    func cancelTracked(_ token: String) {
        guard let utterance = trackedUtterances.removeValue(forKey: token) else { return }
        let completion = trackedCompletions.removeValue(forKey: ObjectIdentifier(utterance))
        cancelledUtterances.insert(ObjectIdentifier(utterance))
        if speakingUtterance === utterance {
            speechSynthesizer.stopSpeaking(at: .immediate)
        }
        completion?()
    }

    private weak var speakingUtterance: AVSpeechUtterance?
    /// İptal edilmiş ama sırada bekleyen konuşmalar: başlarsa hemen durdurulur.
    private var cancelledUtterances: Set<ObjectIdentifier> = []

    private func finishTracked(_ utterance: AVSpeechUtterance) {
        let id = ObjectIdentifier(utterance)
        cancelledUtterances.remove(id)
        guard let completion = trackedCompletions.removeValue(forKey: id) else { return }
        if let token = trackedUtterances.first(where: { $0.value === utterance })?.key {
            trackedUtterances.removeValue(forKey: token)
        }
        completion()
    }

    /// Plays the sample sentence used when a voice is picked in Ses Ayarları.
    func previewSelectedVoice() {
        speak(String(localized: "Navigasyon ses örneği.", bundle: LanguageChangeHelper.bundle), interrupt: true)
    }
    
    /// Announce off-route
    func announceOffRoute() {
        announceMessage("Rotadan çıktınız. Yeni rota hesaplanıyor.")
    }
    
    /// Announce arrival
    func announceArrival() {
        announceMessage("Hedefinize ulaştınız.")
    }
    
    /// Announce route calculation
    func announceRouteCalculating() {
        announceMessage("Rota hesaplanıyor.")
    }
    
    /// Announce route found
    func announceRouteFound(distance: Double, duration: Double) {
        let distanceText = RoutingService.formatDistance(distance)
        let durationText = RoutingService.formatDuration(duration)
        announceMessage("Rota bulundu. Toplam mesafe \(distanceText), tahmini süre \(durationText).")
    }
    
    // MARK: - Private Methods
    
    private func setupAudioSession() {
        do {
            let audioSession = AVAudioSession.sharedInstance()
            try audioSession.setCategory(.playback, mode: .voicePrompt, options: [.duckOthers, .mixWithOthers])
            try audioSession.setActive(true)
        } catch {
            print("VoiceGuidanceManager: Failed to setup audio session: \(error.localizedDescription)")
        }
    }
    
    @discardableResult
    private func speak(_ text: String, interrupt: Bool = true, voice: AVSpeechSynthesisVoice? = nil) -> AVSpeechUtterance {
        // Stop any ongoing speech
        if interrupt, speechSynthesizer.isSpeaking {
            speechSynthesizer.stopSpeaking(at: .word)
        }

        setupAudioSession()

        let settings = SettingsManager.shared
        let utterance = AVSpeechUtterance(string: text)
        utterance.voice = voice ?? selectedNavigationVoice()
        // Ses Ayarları'ndaki 0.5x - 1.5x çarpanı iOS'un varsayılan hızına uygulanır.
        utterance.rate = min(
            max(AVSpeechUtteranceDefaultSpeechRate * settings.ttsRate, AVSpeechUtteranceMinimumSpeechRate),
            AVSpeechUtteranceMaximumSpeechRate
        )
        utterance.pitchMultiplier = 1.0
        utterance.volume = settings.ttsVolume

        speechSynthesizer.speak(utterance)
        return utterance
    }
    
    private func formatInstruction(_ instruction: RouteInstruction, distance: Double) -> String {
        let distanceText = formatDistance(distance)
        let direction = formatDirection(icon: instruction.icon)
        
        if distance > 500 {
            return "\(distanceText) sonra \(direction)"
        } else if distance > 100 {
            return "\(distanceText) sonra \(direction)"
        } else if distance > 50 {
            return "\(direction)"
        } else {
            return "Şimdi \(direction)"
        }
    }
    
    private func formatDistance(_ meters: Double) -> String {
        if meters < 100 {
            return "\(Int(meters)) metre"
        } else if meters < 1000 {
            return "\(Int(meters / 100) * 100) metre"
        } else {
            let km = meters / 1000
            if km < 10 {
                return String(format: "%.1f kilometre", km)
            } else {
                return "\(Int(km)) kilometre"
            }
        }
    }
    
    private func formatDirection(icon: String) -> String {
        // Map SF Symbol icon names to Turkish direction instructions
        switch icon {
        case "location.fill":
            return "yola çıkın"
        case "arrow.left":
            return "sola dönün"
        case "arrow.right":
            return "sağa dönün"
        case "arrowshape.turn.up.left":
            return "keskin sola dönün"
        case "arrowshape.turn.up.right":
            return "keskin sağa dönün"
        case "arrow.up":
            return "düz gidin"
        case "arrow.uturn.left":
            return "U dönüşü yapın"
        case "arrow.triangle.2.circlepath":
            return "kavşağa girin"
        case "arrow.forward":
            return "devam edin"
        case "checkmark.circle.fill":
            return "hedefinize ulaştınız"
        default:
            return "devam edin"
        }
    }
    
    /// Determine if instruction should be announced at given distance
    func shouldAnnounce(distance: Double) -> Bool {
        // Announce at specific distances
        for announcementDistance in announcementDistances {
            if abs(distance - announcementDistance) < 10 { // Within 10 meters of announcement point
                return true
            }
        }
        return false
    }
}

// MARK: - AVSpeechSynthesizerDelegate
extension VoiceGuidanceManager: AVSpeechSynthesizerDelegate {
    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didStart utterance: AVSpeechUtterance) {
        DispatchQueue.main.async {
            self.speakingUtterance = utterance
            if self.cancelledUtterances.remove(ObjectIdentifier(utterance)) != nil {
                synthesizer.stopSpeaking(at: .immediate)
            }
        }
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didFinish utterance: AVSpeechUtterance) {
        DispatchQueue.main.async { self.finishTracked(utterance) }
    }

    func speechSynthesizer(_ synthesizer: AVSpeechSynthesizer, didCancel utterance: AVSpeechUtterance) {
        DispatchQueue.main.async { self.finishTracked(utterance) }
    }
}


