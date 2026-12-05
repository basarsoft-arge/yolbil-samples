//
//  VoiceSearchView.swift
//  Yolbil Navigasyon
//

import SwiftUI

struct VoiceSearchView: View {
    let onResult: (String) -> Void

    @StateObject private var recognizer = VoiceSearchRecognizer()
    @State private var isPulsing = false

    private var isMicActive: Bool {
        recognizer.phase == .listening || recognizer.phase == .processing
    }

    private var headline: String {
        if !recognizer.transcript.isEmpty {
            return recognizer.transcript
        }
        switch recognizer.phase {
        case .listening, .processing:
            return "Yer, POI veya adres ara"
        case .noMatch:
            return "Anlaşılamadı"
        case .unavailable:
            return "Sesli arama şu anda kullanılamıyor"
        }
    }

    private var statusText: String {
        switch recognizer.phase {
        case .listening:
            return "Dinleniyor..."
        case .processing:
            return " "
        case .noMatch, .unavailable:
            return "Tekrar denemek için mikrofona dokunun"
        }
    }

    var body: some View {
        VStack(spacing: 20) {
            Text(headline)
                .font(.system(size: 20, weight: .semibold))
                .foregroundColor(recognizer.transcript.isEmpty ? .secondary : .primary)
                .multilineTextAlignment(.center)
                .lineLimit(3)
                .frame(maxWidth: .infinity)

            Button(action: micTapped) {
                ZStack {
                    Circle()
                        .fill(AppColors.primary500.opacity(0.25))
                        .frame(width: 104, height: 104)
                        .scaleEffect(isPulsing ? 1 : 0.75)
                        .opacity(recognizer.phase == .listening ? 1 : 0)
                        .animation(.easeInOut(duration: 0.8).repeatForever(autoreverses: true), value: isPulsing)

                    Circle()
                        .fill(isMicActive ? AppColors.primary500 : Color(.systemGray3))
                        .frame(width: 72, height: 72)

                    Image(systemName: "mic.fill")
                        .font(.system(size: 30, weight: .semibold))
                        .foregroundColor(.white)
                }
            }
            .buttonStyle(.plain)
            .disabled(recognizer.phase == .processing)
            .accessibilityLabel("Sesli Arama")

            Text(statusText)
                .font(.system(size: 14))
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 28)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .onAppear {
            recognizer.onResult = onResult
            recognizer.start()
            isPulsing = true
        }
        .onDisappear {
            recognizer.cancel()
        }
        .voiceSearchSheetDetents()
    }

    private func micTapped() {
        switch recognizer.phase {
        case .listening:
            recognizer.finish()
        case .processing:
            break
        case .noMatch, .unavailable:
            recognizer.start()
        }
    }
}

private extension View {
    @ViewBuilder
    func voiceSearchSheetDetents() -> some View {
        if #available(iOS 16.0, *) {
            self.presentationDetents([.height(300)])
                .presentationDragIndicator(.visible)
        } else {
            self
        }
    }
}
