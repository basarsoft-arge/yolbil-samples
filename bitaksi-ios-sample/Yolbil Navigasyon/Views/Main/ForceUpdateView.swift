//
//  ForceUpdateView.swift
//  Yolbil Navigasyon
//

import SwiftUI

struct ForceUpdateView: View {
    let update: AppUpdateResult
    let onUpdate: () -> Void
    let onLater: () -> Void

    var body: some View {
        ZStack {
            Color.black.opacity(0.45)
                .ignoresSafeArea()

            VStack(spacing: 16) {
                Text(update.forceUpdate ? "Zorunlu Güncelleme" : "Güncelleme Mevcut")
                    .font(.title3.bold())
                    .multilineTextAlignment(.center)

                Text(message)
                    .font(.body)
                    .multilineTextAlignment(.center)
                    .foregroundColor(.secondary)

                Button("Güncelle", action: onUpdate)
                    .buttonStyle(.borderedProminent)
                    .frame(maxWidth: .infinity)

                if !update.forceUpdate {
                    Button("Daha Sonra", action: onLater)
                        .buttonStyle(.bordered)
                        .frame(maxWidth: .infinity)
                }
            }
            .padding(24)
            .frame(maxWidth: 320)
            .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .padding(24)
        }
    }

    private var message: String {
        if update.forceUpdate {
            return String(
                localized: "Uygulamanın yeni sürümü (\(update.serverVersion.raw)) yayınlandı. Devam etmek için güncelleme yapmanız gerekiyor.",
                bundle: LanguageChangeHelper.bundle
            )
        }
        return String(
            localized: "Uygulamanın yeni sürümü (\(update.serverVersion.raw)) yayınlandı. Güncellemek ister misiniz?",
            bundle: LanguageChangeHelper.bundle
        )
    }
}
