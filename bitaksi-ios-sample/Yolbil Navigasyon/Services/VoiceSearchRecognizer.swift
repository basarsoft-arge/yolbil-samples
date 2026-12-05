//
//  VoiceSearchRecognizer.swift
//  Yolbil Navigasyon
//

import AVFoundation
import Speech

final class VoiceSearchRecognizer: ObservableObject {

    enum PermissionStatus {
        case authorized
        case notDetermined
        case denied
    }

    enum Phase {
        case listening
        case processing
        case noMatch
        case unavailable
    }

    @Published private(set) var phase: Phase = .listening
    @Published private(set) var transcript = ""

    var onResult: ((String) -> Void)?

    private let endOfSpeechSilence: TimeInterval = 1.5
    private let noSpeechTimeout: TimeInterval = 5
    private let finalResultTimeout: TimeInterval = 3

    private let audioEngine = AVAudioEngine()
    private var speechRecognizer: SFSpeechRecognizer?
    private var recognitionRequest: SFSpeechAudioBufferRecognitionRequest?
    private var recognitionTask: SFSpeechRecognitionTask?
    private var isTapInstalled = false
    private var finishWorkItem: DispatchWorkItem?
    /// Dinleme her durduğunda artar; eski görevden geç gelen geri çağrılar yok sayılır.
    private var generation = 0
    private var previousAudioSession: (category: AVAudioSession.Category, mode: AVAudioSession.Mode, options: AVAudioSession.CategoryOptions)?

    deinit {
        stop()
    }

    // MARK: - Permissions

    static var permissionStatus: PermissionStatus {
        let speechStatus = SFSpeechRecognizer.authorizationStatus()
        let microphoneStatus = AVAudioSession.sharedInstance().recordPermission
        if speechStatus == .denied || speechStatus == .restricted || microphoneStatus == .denied {
            return .denied
        }
        if speechStatus == .authorized && microphoneStatus == .granted {
            return .authorized
        }
        return .notDetermined
    }

    static func requestPermission(completion: @escaping (Bool) -> Void) {
        AVAudioSession.sharedInstance().requestRecordPermission { microphoneGranted in
            guard microphoneGranted else {
                DispatchQueue.main.async { completion(false) }
                return
            }
            SFSpeechRecognizer.requestAuthorization { speechStatus in
                DispatchQueue.main.async { completion(speechStatus == .authorized) }
            }
        }
    }

    // MARK: - Recognition

    func start() {
        stop()
        transcript = ""
        let currentGeneration = generation

        let deviceLocale = Locale(identifier: Locale.preferredLanguages.first ?? Locale.current.identifier)
        guard let recognizer = SFSpeechRecognizer(locale: deviceLocale) ?? SFSpeechRecognizer(),
              recognizer.isAvailable else {
            phase = .unavailable
            return
        }

        let audioSession = AVAudioSession.sharedInstance()
        previousAudioSession = (audioSession.category, audioSession.mode, audioSession.categoryOptions)
        do {
            try audioSession.setCategory(.record, mode: .measurement, options: .duckOthers)
            try audioSession.setActive(true, options: .notifyOthersOnDeactivation)
        } catch {
            print("VoiceSearchRecognizer: Audio session setup failed: \(error.localizedDescription)")
            stop()
            phase = .unavailable
            return
        }

        let inputNode = audioEngine.inputNode
        let inputFormat = inputNode.outputFormat(forBus: 0)
        guard inputFormat.sampleRate > 0, inputFormat.channelCount > 0 else {
            stop()
            phase = .unavailable
            return
        }

        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        request.taskHint = .dictation

        inputNode.installTap(onBus: 0, bufferSize: 1024, format: inputFormat) { buffer, _ in
            request.append(buffer)
        }
        isTapInstalled = true
        audioEngine.prepare()
        do {
            try audioEngine.start()
        } catch {
            print("VoiceSearchRecognizer: Audio engine start failed: \(error.localizedDescription)")
            stop()
            phase = .unavailable
            return
        }

        speechRecognizer = recognizer
        recognitionRequest = request
        recognitionTask = recognizer.recognitionTask(with: request) { [weak self] result, error in
            DispatchQueue.main.async {
                self?.handle(result: result, error: error, generation: currentGeneration)
            }
        }
        phase = .listening
        schedule(after: noSpeechTimeout) { [weak self] in
            self?.finish()
        }
    }

    func finish() {
        guard phase == .listening else { return }
        phase = .processing
        stopAudioInput()
        recognitionRequest?.endAudio()
        schedule(after: finalResultTimeout) { [weak self] in
            self?.complete()
        }
    }

    func cancel() {
        stop()
    }

    private func handle(result: SFSpeechRecognitionResult?, error: Error?, generation: Int) {
        guard generation == self.generation else { return }

        if let result {
            let spokenText = result.bestTranscription.formattedString
            if result.isFinal {
                transcript = spokenText
                complete()
                return
            }
            if spokenText != transcript {
                transcript = spokenText
                if phase == .listening {
                    schedule(after: endOfSpeechSilence) { [weak self] in
                        self?.finish()
                    }
                }
            }
        }

        if error != nil {
            complete()
        }
    }

    private func complete() {
        let spokenText = transcript.trimmingCharacters(in: .whitespacesAndNewlines)
        stop()
        if spokenText.isEmpty {
            phase = .noMatch
        } else {
            onResult?(spokenText)
        }
    }

    private func schedule(after delay: TimeInterval, _ action: @escaping () -> Void) {
        finishWorkItem?.cancel()
        let workItem = DispatchWorkItem(block: action)
        finishWorkItem = workItem
        DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: workItem)
    }

    private func stop() {
        generation += 1
        finishWorkItem?.cancel()
        finishWorkItem = nil
        recognitionTask?.cancel()
        recognitionTask = nil
        recognitionRequest = nil
        speechRecognizer = nil
        stopAudioInput()
        restoreAudioSession()
    }

    private func stopAudioInput() {
        if audioEngine.isRunning {
            audioEngine.stop()
        }
        if isTapInstalled {
            audioEngine.inputNode.removeTap(onBus: 0)
            isTapInstalled = false
        }
    }

    /// Navigasyon sesleri bozulmasın diye dinleme öncesi ses oturumu geri yüklenir.
    private func restoreAudioSession() {
        guard let previousAudioSession else { return }
        self.previousAudioSession = nil
        let audioSession = AVAudioSession.sharedInstance()
        do {
            try audioSession.setCategory(
                previousAudioSession.category,
                mode: previousAudioSession.mode,
                options: previousAudioSession.options
            )
            try audioSession.setActive(false, options: .notifyOthersOnDeactivation)
        } catch {
            print("VoiceSearchRecognizer: Audio session restore failed: \(error.localizedDescription)")
        }
    }
}
