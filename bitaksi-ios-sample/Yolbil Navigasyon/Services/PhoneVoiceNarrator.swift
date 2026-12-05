//
//  PhoneVoiceNarrator.swift
//  Yolbil Navigasyon
//
//  Telefon navigasyonunun ses paketi oynatıcısı. Manevra anonslarını eskisi gibi SDK'nın
//  AssetsVoiceNarrator'ı çalar; radar ve ortalama hız koridoru kayıtları da aynı oynatıcıda,
//  en düşük öncelikle çalınır (Android AssetsVoiceNarrator.playVoices / cancelVoices karşılığı).
//
//  (Yeni SDK'daki AssetsVoiceNarrator.cancelVoices ile çakışmasın diye iptal cancelWarningVoices adını taşır.)
//  Eski iOS SDK'larında playVoices/cancelVoices yok; bu sınıf onları SDK'nın kendi fonksiyonlarıyla
//  (loadVoices + playAudioQueue) kurar:
//  - Manevra kuyruğu (SDK → playAudioQueue) üst sınıfa olduğu gibi gider; çalan uyarıyı keser.
//  - Uyarı, oynatıcı daha önemli bir sesle meşgulse o bitene kadar bekler: iki ses üst üste binmez.
//  - Bitiş, oynatıcının çalma durumundan izlenir (okunamazsa WAV sürelerinden hesaplanır) ve
//    SDK konuşma kuyruğuna tam bir kez bildirilir.


import Foundation
import AVFoundation
import YolbilMobileSDK

final class PhoneVoiceNarrator: AssetsVoiceNarrator {
    /// YBCommandPriorityEnum: HIGH=0, MEDIUM=1, LOW=2, TRIVIAL=3. Uyarılar en düşük öncelikte.
    private static let warningPriorityRaw = 3
    /// Manevra çalarken uyarı en çok bu kadar bekler; sonra metin TTS ile okunur.
    private static let maxWaitSeconds: TimeInterval = 6
    private static let pollInterval: TimeInterval = 0.1
    /// Ses çalmıyorken "kuyruk çalıyor" bayrağı bu kadar okuma boyunca sürerse takılı sayılır
    /// (klipler arası geçiş anlıktır).
    private static let stalePolls = 3

    /// Uyarının sonu.
    enum Outcome: String {
        case played = "kayıtla çalındı"
        case interrupted = "manevra anonsu kesti"
        case cancelled = "iptal edildi"
        case notStarted = "oynatıcı kaydı başlatmadı"
        case busyTimeout = "oynatıcı meşgul kaldı"

        /// Kayıt hiç duyulmadı: metin TTS ile okunmalı.
        var needsFallback: Bool { self == .notStarted || self == .busyTimeout }
    }

    private struct Warning {
        let clips: YBBinaryDataVector
        let estimatedSeconds: TimeInterval
        let finished: (Outcome) -> Void
    }

    // Ana thread'e özel durum.
    private var pending: Warning?
    private var pendingSince = Date.distantPast
    private var active: Warning?
    private var activeSince = Date.distantPast
    /// Aktif uyarı için oynatıcının ses çaldığı görüldü mü.
    private var sawPlaying = false
    private var idlePolls = 0
    private var staleFlagPolls = 0
    private var poll: Timer?

    deinit {
        // Zamanlayıcı run loop'ta kalır: oynatıcı bırakılınca durdurulur.
        poll?.invalidate()
    }

    // MARK: SDK manevra kuyruğu

    override func playAudioQueue(_ audioArray: YBBinaryDataVector!, priority: YBCommandPriorityEnum) {
        // Manevra her zaman uyarıdan önemlidir: oynatıcı uyarının yerine manevrayı çalar,
        // kesilen uyarının bitişi bildirilir (Android: uyarı TRIVIAL önceliktedir).
        if priority.rawValue < Self.warningPriorityRaw {
            DispatchQueue.main.async { [weak self] in self?.finishActive(.interrupted) }
        }
        super.playAudioQueue(audioArray, priority: priority)
    }

    // MARK: Radar / koridor kayıtları

    /// Kayıtları manevra sesleriyle aynı oynatıcıda çalar. Ana thread.
    /// - Returns: false — ses paketinde bu kayıtlardan biri yok; metin TTS ile okunmalı.
    ///   true — `onFinished` tam bir kez çağrılır; `needsFallback` ise kayıt hiç duyulmadı.
    func playVoices(_ names: [String], onFinished: @escaping (Outcome) -> Void) -> Bool {
        // Yerel ses seçiliyken SDK uyarıları kendisi okur; kayıt kuyruğu bu modda kullanılamaz.
        guard !isLocalSpeechActive else { return false }
        guard !names.isEmpty, let vector = YBStringVector() else { return false }
        names.forEach { vector.add($0) }
        guard let clips = loadVoices(vector), Int(clips.size()) == names.count else { return false }

        // SDK kuyruğu bir anda tek uyarı gönderir; öncekinden kalan varsa kapatılır.
        finishPending(.cancelled)
        if active != nil {
            stopWarning()
            finishActive(.cancelled)
        }
        pending = Warning(clips: clips, estimatedSeconds: Self.duration(of: clips), finished: onFinished)
        pendingSince = Date()
        staleFlagPolls = 0
        startPolling()
        tick()
        return true
    }

    /// Çalan ya da bekleyen uyarıyı durdurur; bitişi bir kez bildirilir. Manevraya dokunmaz. Ana thread.
    func cancelWarningVoices() {
        finishPending(.cancelled)
        guard active != nil else { return }
        stopWarning()
        finishActive(.cancelled)
    }

    // MARK: İzleme

    private func startPolling() {
        guard poll == nil else { return }
        let timer = Timer(timeInterval: Self.pollInterval, repeats: true) { [weak self] _ in self?.tick() }
        RunLoop.main.add(timer, forMode: .common)
        poll = timer
    }

    private func stopPollingIfIdle() {
        guard pending == nil, active == nil else { return }
        poll?.invalidate()
        poll = nil
    }

    private func tick() {
        if let warning = pending {
            if isSoundPlaying == true {
                // Daha önemli bir ses (manevra) çalıyor: üstüne binmeden bitmesini bekle.
                staleFlagPolls = 0
                if Date().timeIntervalSince(pendingSince) > Self.maxWaitSeconds { finishPending(.busyTimeout) }
            } else if queueFlag == true, staleFlagPolls < Self.stalePolls {
                // Ses yok ama bayrak "çalıyor": klipler arası geçiş olabilir, kısa süre bekle.
                staleFlagPolls += 1
            } else if isLocalSpeechActive {
                // Yerel sese geçildi: kayıt çalınamaz, metin TTS ile okunur.
                finishPending(.notStarted)
            } else {
                // Bayrak takılı kaldıysa (durdurma bayrağı sıfırlamaz) sıfırlanır; yoksa oynatıcı uyarıyı reddeder.
                if queueFlag == true { resetQueueFlag() }
                pending = nil
                active = warning
                activeSince = Date()
                sawPlaying = false
                idlePolls = 0
                super.playAudioQueue(warning.clips, priority: Self.warningPriority)
            }
        } else if let warning = active {
            let elapsed = Date().timeIntervalSince(activeSince)
            if let playing = isSoundPlaying {
                if playing { sawPlaying = true }
                // Klipler arası anlık boşluklar bitiş sayılmaz: ardışık boş okumalar gerekir.
                idlePolls = playing ? 0 : idlePolls + 1
                if sawPlaying, idlePolls >= Self.stalePolls {
                    finishActive(.played)
                } else if !sawPlaying, elapsed > 0.5 {
                    // Oynatıcı kaydı hiç başlatmadı: çağıran TTS'e düşer.
                    finishActive(.notStarted)
                }
            } else if elapsed >= warning.estimatedSeconds + 0.2 {
                finishActive(.played) // Oynatıcı durumu okunamadı: WAV süresine göre.
            }
            // Güvenlik: hiçbir durumda kuyruğu kayıt süresinden fazla tutma.
            if active != nil, elapsed > warning.estimatedSeconds + 3 { finishActive(.played) }
        }
        stopPollingIfIdle()
    }

    private func finishPending(_ outcome: Outcome) {
        guard let warning = pending else { return }
        pending = nil
        warning.finished(outcome)
        stopPollingIfIdle()
    }

    private func finishActive(_ outcome: Outcome) {
        guard let warning = active else { return }
        active = nil
        warning.finished(outcome)
        stopPollingIfIdle()
    }

    // MARK: Oynatıcı durumu

    private static var warningPriority: YBCommandPriorityEnum {
        YBCommandPriorityEnum(rawValue: warningPriorityRaw)!
    }

    /// Üst sınıfın oynatıcısı şu an ses çalıyor mu; okunamazsa nil.
    private var isSoundPlaying: Bool? {
        guard responds(to: NSSelectorFromString("mediaPlayer")) else { return nil }
        return (value(forKey: "mediaPlayer") as? AVAudioPlayer)?.isPlaying == true
    }

    /// Üst sınıfın "kuyruk çalıyor" bayrağı; okunamazsa nil. Yalnız doğal bitişte sıfırlanır.
    private var queueFlag: Bool? {
        guard responds(to: NSSelectorFromString("queuePlaying")) else { return nil }
        return value(forKey: "queuePlaying") as? Bool
    }

    private func resetQueueFlag() {
        guard responds(to: NSSelectorFromString("setQueuePlaying:")) else { return }
        setValue(false, forKey: "queuePlaying")
    }

    /// Çalan uyarıyı durdurur. SDK'nın kendi yolu: boş kuyruk, uyarı önceliğinde. Oynatıcı bunu kabul
    /// edip durur ve bayrağı sıfırlar; bir manevra çalıyorsa daha önemli olduğu için reddeder (manevra kesilmez).
    private func stopWarning() {
        guard !isLocalSpeechActive, let empty = YBBinaryDataVector() else { return }
        super.playAudioQueue(empty, priority: Self.warningPriority)
    }

    /// Yerel ses modunda SDK kayıt kuyruğunu (playAudioQueue) reddeder.
    private var isLocalSpeechActive: Bool {
#if YOLBIL_LOCAL_SPEECH
        return speechMode == .localAI
#else
        return false
#endif
    }

    /// WAV kliplerinin toplam süresi (başlıktaki bayt hızından).
    private static func duration(of clips: YBBinaryDataVector) -> TimeInterval {
        var total: TimeInterval = 0
        for index in 0..<Int(clips.size()) {
            guard let clip = clips.get(Int32(index)), let bytes = clip.getData() else { continue }
            let size = Int(clip.size())
            guard size > 44 else { continue }
            let byteRate = Int(bytes[28]) | Int(bytes[29]) << 8 | Int(bytes[30]) << 16 | Int(bytes[31]) << 24
            total += byteRate > 0 ? Double(size - 44) / Double(byteRate) : 1
        }
        return total
    }
}

#if YOLBIL_LOCAL_SPEECH
/// Telefon ve CarPlay için tek yerel ses oynatıcısı (Android ConnectedLocalSpeech karşılığı). Model paketi
/// (YolbilSpeechModels.bundle, SDK'nın Swift paketiyle gelir) bulunamazsa nil: anlatıcı kayıtlı ses paketine düşer.
enum LocalSpeechHub {
    static let player: LocalSpeechPlayer? = LocalSpeechPlayer()
}
#endif
