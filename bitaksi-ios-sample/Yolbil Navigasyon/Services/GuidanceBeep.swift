//
//  GuidanceBeep.swift
//  Yolbil Navigasyon
//
//  Bip ile yönlendirme (Android GuidanceBeep karşılığı)
//

import Foundation
import AVFoundation
import YolbilMobileSDK

/// Bip ile yönlendirmenin ses dosyasını, SDK oynatıcı ayarını ve ayar ekranı önizlemesini yönetir; ana thread'de kullanılır.
final class GuidanceBeep {

    static let shared = GuidanceBeep()

    ///  çift bip içeren ses dosyasıdır.
    private static let assetName = "maneuver_beep.wav"

    private var beepSound: YBBinaryData?
    /// TTS seçiliyken bipi çalan ve navigasyona bağlanmayan SDK oynatıcısıdır.
    private var ttsBeepPlayer: AssetsVoiceNarrator?
    private var previewPlayer: AVAudioPlayer?

    private init() {}

    /// Kullanıcının seçtiği yönlendirme türü bip ise true döner.
    var isSelected: Bool {
        SettingsManager.shared.guidanceSoundType.isBeep
    }

    /// SDK oynatıcısını bip modunda 1. derece bip ve 2. derece sessiz, sesli modda iki derece sesli olacak şekilde ayarlar.
    func configure(_ narrator: YBVoiceNarrator) {
        if isSelected {
            narrator.setBeepSound(loadBeep())
            narrator.setSoundStyle(.ANNOUNCEMENT_LEVEL_PRIMARY, style: .GUIDANCE_SOUND_STYLE_BEEP)
            narrator.setSoundStyle(.ANNOUNCEMENT_LEVEL_SECONDARY, style: .GUIDANCE_SOUND_STYLE_SILENT)
        } else {
            narrator.setSoundStyle(.ANNOUNCEMENT_LEVEL_PRIMARY, style: .GUIDANCE_SOUND_STYLE_VOICE)
            narrator.setSoundStyle(.ANNOUNCEMENT_LEVEL_SECONDARY, style: .GUIDANCE_SOUND_STYLE_VOICE)
        }
    }

    /// Komut bip çalınacak manevra anıysa true döner; karar SDK oynatıcısıyla aynı kuraldan gelir.
    func isManeuverMoment(_ command: YBNavigationCommand) -> Bool {
        YBVoiceNarrator.isManeuverMoment(command)
    }

    /// TTS yolunda aynı manevra anı için bipin bir kez çalması için son bipin anahtarı ve zamanıdır.
    private var lastBeepKey: String?
    private var lastBeepTime: TimeInterval = 0
    /// Aynı manevra anı bu süre içinde tekrar gelirse bip yeniden çalınmaz.
    private static let repeatWindowSeconds: TimeInterval = 10

    /// Bu manevra anı için yakın zamanda bip çalınmadıysa kaydeder ve true döner.
    func claimManeuverBeep(_ command: YBNavigationCommand) -> Bool {
        var codes: [String] = []
        if let commands = command.getCommands() {
            for index in 0..<Int(commands.size()) { codes.append(String(commands.get(Int32(index)).rawValue)) }
        }
        let key = "\(command.getStaticManifestCommandIndex())|\(codes.joined(separator: ","))"
        let now = Date().timeIntervalSinceReferenceDate
        if key == lastBeepKey, now - lastBeepTime < Self.repeatWindowSeconds { return false }
        lastBeepKey = key
        lastBeepTime = now
        return true
    }

    /// Önceki navigasyonun ya da rotanın bip kaydı yeni rotanın ilk manevra bipini engellemesin diye kaydı siler.
    func resetManeuverBeeps() {
        lastBeepKey = nil
        lastBeepTime = 0
    }

    /// Bip modunda konuşma kuyruğundaki 2. derece uyarılar (radar, koridor, trafik olayı) seslendirilmez.
    func silences(_ item: YBNavigationSpeechItem) -> Bool {
        isSelected && item.getLevel() == .ANNOUNCEMENT_LEVEL_SECONDARY
    }

    /// TTS seçiliyken bipi aynı öncelikle bir kez çalar ve çalınamazsa false döner.
    func playInsteadOfSpeech(priority: YBCommandPriorityEnum) -> Bool {
        guard let beep = loadBeep(), let player = ttsPlayer(), let audios = YBBinaryDataVector() else { return false }
        audios.add(beep)
        player.playAudioQueue(audios, priority: priority)
        return true
    }

    /// Ayar ekranındaki ses denemesinde bipi bir kez çalar.
    func playPreview() {
        guard let url = Bundle.main.url(forResource: "maneuver_beep", withExtension: "wav") else {
            Logger.log("GuidanceBeep: \(Self.assetName) uygulama paketinde bulunamadı.", level: .warning)
            return
        }
        do {
            // TTS ses örneğiyle aynı oturum ayarı kullanılır (VoiceGuidanceManager.setupAudioSession).
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .voicePrompt, options: [.duckOthers, .mixWithOthers])
            try session.setActive(true)
            let player = try AVAudioPlayer(contentsOf: url)
            previewPlayer = player
            player.play()
        } catch {
            Logger.log("GuidanceBeep: bip önizlemesi çalınamadı: \(error.localizedDescription)", level: .warning)
        }
    }

    // MARK: - Private

    /// Bip sesini ilk kullanımda uygulama paketinden bir kez yükler.
    private func loadBeep() -> YBBinaryData? {
        if let beepSound { return beepSound }
        guard let data = YBAssetUtils.loadAsset(Self.assetName), data.size() > 0 else {
            Logger.log("GuidanceBeep: \(Self.assetName) yüklenemedi.", level: .warning)
            return nil
        }
        beepSound = data
        return data
    }

    /// TTS modunda bipi çalacak oynatıcıyı varsayılan ses paketiyle bir kez oluşturur.
    private func ttsPlayer() -> AssetsVoiceNarrator? {
        if let ttsBeepPlayer { return ttsBeepPlayer }
        guard let assetName = SoundMode.defaultMode.voiceAssetName,
              let zipData = YBAssetUtils.loadAsset(assetName),
              let assetPackage = YBZippedAssetPackage(zip: zipData) else { return nil }
        let created: AssetsVoiceNarrator? = AssetsVoiceNarrator(voiceAssets: assetPackage)
        ttsBeepPlayer = created
        return created
    }
}
