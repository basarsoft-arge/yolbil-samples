//
//  BetterRoutePromptView.swift
//  Yolbil Navigasyon
//
//  Bottom sheet prompt shown when the SDK finds a faster alternative route.
//

import SwiftUI

struct BetterRoutePromptView: View {
    let savingsSeconds: Double
    var onAccept: () -> Void
    var onDismiss: () -> Void

    @State private var progress: CGFloat = 0
    @State private var handled = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 14) {
                    Text(titleText)
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundColor(AppColors.neutral900)

                    Text("Haritadaki alternatif rotaya geçmek ister misiniz?")
                        .font(.system(size: 14))
                        .foregroundColor(AppColors.neutral500)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                closeButton
            }

            HStack(spacing: 12) {
                rejectButton
                acceptButton
            }
            .frame(height: 52)
        }
        .padding(.horizontal, 20)
        .padding(.top, 20)
        .padding(.bottom, 28)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            UnevenRoundedRectangleShape(
                topLeft: Constants.Navigation.bottomSheetCornerRadius,
                topRight: Constants.Navigation.bottomSheetCornerRadius,
                bottomLeft: 0,
                bottomRight: 0
            )
            .fill(Color(.systemBackground))
            .ignoresSafeArea(edges: .bottom)
        )
        .task {
            withAnimation(.linear(duration: Constants.Navigation.betterRouteOfferTimeoutSeconds)) {
                progress = 1.0
            }
            try? await Task.sleep(nanoseconds: UInt64(Constants.Navigation.betterRouteOfferTimeoutSeconds * 1_000_000_000))
            guard !Task.isCancelled else { return } // answered elsewhere (CarPlay alert, stop, recalculation)
            // Android (BetterRoutePrompt): süre dolunca teklif kabul edilmez, X'e basılmış gibi kapanır;
            fire(accept: false)
        }
    }

    // MARK: - Buttons
    ///  Kapat (X) — teklifi kabul etmeden kapatır. Çevresindeki halka 15 sn'de dolar.
    private var closeButton: some View {
        Button { fire(accept: false) } label: {
            Image(systemName: "xmark")
                .font(.system(size: 22, weight: .semibold))
                .foregroundColor(AppColors.neutral700)
                .frame(width: 40, height: 40)
                .background(AppColors.neutral200, in: Circle())
                .overlay {
                    Circle()
                        .inset(by: 1.5)
                        .trim(from: 0, to: progress)
                        .stroke(AppColors.neutral700, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                }
        }
        .accessibilityLabel(Text("Kapat"))
    }

    private var rejectButton: some View {
        Button { fire(accept: false) } label: {
            Text("Reddet")
                .font(.system(size: 15, weight: .medium))
                .foregroundColor(AppColors.neutral700)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(AppColors.neutral200, in: Capsule())
        }
    }

    private var acceptButton: some View {
        Button { fire(accept: true) } label: {
            Text("Kabul et")
                .font(.system(size: 15, weight: .medium))
                .foregroundColor(.white)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(AppColors.betterRouteAcceptFill, in: Capsule())
        }
        .frame(maxWidth: .infinity)
    }

    // MARK: - Helpers
    private var titleText: String {
        BetterRoutePromptView.titleText(for: savingsSeconds)
    }

    static func titleText(for savingsSeconds: Double) -> String {
        guard savingsSeconds > 0 else { return String(localized: "Daha hızlı rota bulundu", bundle: LanguageChangeHelper.bundle) }
        let mins = max(1, Int(ceil(savingsSeconds / 60)))
        if mins < 60 {
            return String(localized: "\(mins) dk daha hızlı rota bulundu", bundle: LanguageChangeHelper.bundle)
        }
        let h = mins / 60
        let m = mins % 60
        let duration = m == 0
            ? String(localized: "\(h) sa", bundle: LanguageChangeHelper.bundle)
            : String(localized: "\(h) sa \(m) dk", bundle: LanguageChangeHelper.bundle)
        return String(localized: "\(duration) daha hızlı rota bulundu", bundle: LanguageChangeHelper.bundle)
    }

    private func fire(accept: Bool) {
        guard !handled else { return }
        handled = true
        if accept { onAccept() } else { onDismiss() }
    }
}
