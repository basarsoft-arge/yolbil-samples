//
//  SpeedCorridorViews.swift
//  Yolbil Navigasyon
//
//  Android SpeedEnforcementViews.kt → SpeedLimitWithCorridor karşılığı (telefon tasarımı):
//  hız limiti tabelası, koridora yaklaşırken ya da koridor içindeyken altına asılan gösterge.
//

import SwiftUI

private let corridorStripe = Color(hex: 0xF2B544)
private let limitRed = Color(hex: 0xD93025)
private let signText = Color(hex: 0x16263D)

/// Açık ve koyu tema renkleri. Hız limiti tabelası iki temada da beyazdır.
private struct EnforcementPalette {
    let dark: Bool

    var corridorSoft: Color { dark ? Color(hex: 0x3A2A12) : Color(hex: 0xFFF4E2) }
    var corridorText: Color { dark ? Color(hex: 0xF2B544) : Color(hex: 0x7A3E06) }
    var radarSoft: Color { dark ? Color(hex: 0x3B1F1E) : Color(hex: 0xFDECEA) }
    var radarText: Color { dark ? Color(hex: 0xF28B82) : Color(hex: 0xA3201A) }
    var hudSurface: Color { dark ? Color(hex: 0x26394B) : .white }
    var hudText: Color { dark ? Color(hex: 0xEDF4FB) : Color(hex: 0x16263D) }
    var hudLabel: Color { dark ? Color(hex: 0x9BAFC1) : Color(hex: 0x5B6B80) }
    var hudDivider: Color { dark ? Color(hex: 0x344B60) : Color(hex: 0xE4E7EC) }
    var hudOverDivider: Color { dark ? Color(hex: 0x5A2E2C) : Color(hex: 0xF3C9C5) }
    var averageMissing: Color { dark ? Color(hex: 0x6B7F92) : Color(hex: 0x9BA3AF) }
    var averageOver: Color { dark ? Color(hex: 0xFF6B60) : Color(hex: 0xC5221F) }
    var averageOk: Color { dark ? Color(hex: 0x4ADE80) : Color(hex: 0x15803D) }
}

/// Bir kilometrenin altında "450 m", üstünde "1,2 km" / "97 km".
func corridorDistanceText(_ meters: Double) -> String {
    guard meters.isFinite else { return "—" }
    if meters < 995 {
        return "\(max(0, Int((meters / 10).rounded()) * 10)) m"
    }
    if meters < 9950 {
        return String(format: "%.1f km", locale: Locale.current, meters / 1000)
    }
    return "\(Int((meters / 1000).rounded())) km"
}

/// Hız limiti tabelası; koridora yaklaşırken ya da koridor içindeyken göstergesi altına eklenir.
/// Gösterge yokken mevcut `StandaloneSpeedLimitSign` olduğu gibi çizilir.
struct SpeedLimitWithCorridor: View {
    /// Yolun hız limiti; 0 = veri yok (koridor varken koridor sınırı gösterilir).
    let speedLimitKmh: Int
    let hud: CorridorHud?
    var compact: Bool = false

    @Environment(\.colorScheme) private var colorScheme

    private var sign: Int { speedLimitKmh > 0 ? speedLimitKmh : (hud?.limitKmh ?? 0) }

    var body: some View {
        if let hud {
            corridorBody(hud)
        } else if sign > 0 {
            StandaloneSpeedLimitSign(limit: sign, compact: compact)
        }
    }

    // Tasarım: tabela kartın üstünde durur; kart tabelanın alt yarısının arkasından başlar.
    private func corridorBody(_ hud: CorridorHud) -> some View {
        let palette = EnforcementPalette(dark: colorScheme == .dark)
        return ZStack(alignment: .top) {
            if hud.approaching {
                approachingCard(hud, palette: palette)
                    .padding(.top, 50)
            } else {
                gaugeCard(hud, palette: palette)
                    .padding(.top, 46)
            }
            // En son çizilir; kartın üstünde kalır.
            CorridorLimitSign(limit: sign)
        }
        .frame(width: 84, alignment: .top)
        .animation(.easeInOut(duration: 0.18), value: hud)
    }

    private func approachingCard(_ hud: CorridorHud, palette: EnforcementPalette) -> some View {
        VStack(spacing: 0) {
            Text(String(localized: "KORİDOR", bundle: LanguageChangeHelper.bundle))
                .font(.system(size: 10, weight: .bold))
            Text(corridorDistanceText(hud.distanceToEntryM))
                .font(.system(size: 14, weight: .bold))
                .monospacedDigit()
        }
        .foregroundColor(palette.corridorText)
        .padding(.horizontal, 8)
        .padding(.top, 16)
        .padding(.bottom, 5)
        .background(
            RoundedRectangle(cornerRadius: 12)
                .fill(palette.corridorSoft)
                .shadow(color: .black.opacity(0.2), radius: 3, y: 2)
        )
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(corridorStripe, lineWidth: 1.5))
    }

    private func gaugeCard(_ hud: CorridorHud, palette: EnforcementPalette) -> some View {
        let over = hud.aboveLimit
        let labelColor = over ? palette.radarText : palette.hudLabel
        let averageColor: Color = hud.averageKmh == nil ? palette.averageMissing : (over ? palette.averageOver : palette.averageOk)
        return VStack(spacing: 0) {
            Rectangle()
                .fill(over ? limitRed : corridorStripe)
                .frame(height: 4)
            Spacer().frame(height: 18)
            Text(String(localized: "ORTALAMA", bundle: LanguageChangeHelper.bundle))
                .font(.system(size: 10, weight: .bold))
                .kerning(0.5)
                .foregroundColor(labelColor)
            Text(hud.averageKmh.map { "\($0)" } ?? "—")
                .font(.system(size: 28, weight: .bold))
                .monospacedDigit()
                .foregroundColor(averageColor)
                .frame(height: 30)
            Rectangle()
                .fill(over ? palette.hudOverDivider : palette.hudDivider)
                .frame(width: 52, height: 1)
                .padding(.top, 5)
                .padding(.bottom, 3)
            if over, let keep = hud.recommendedKmh {
                Text(String(format: String(localized: "≤ %lld ile git", bundle: LanguageChangeHelper.bundle), keep))
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(palette.radarText)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                Text(String(format: String(localized: "%@ kalan", bundle: LanguageChangeHelper.bundle), corridorDistanceText(hud.remainingM)))
                    .font(.system(size: 10))
                    .foregroundColor(palette.radarText)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            } else {
                Text(corridorDistanceText(hud.remainingM))
                    .font(.system(size: 15, weight: .bold))
                    .monospacedDigit()
                    .foregroundColor(palette.hudText)
                Text(String(localized: "kalan", bundle: LanguageChangeHelper.bundle))
                    .font(.system(size: 10))
                    .foregroundColor(palette.hudLabel)
            }
            Spacer().frame(height: 8)
        }
        .frame(width: 84)
        .background(over ? palette.radarSoft : palette.hudSurface)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .shadow(color: .black.opacity(0.22), radius: 5, y: 3)
    }
}

/// Koridor göstergesinin hız limiti tabelası: 64 pt, beyaz yüz, kalın kırmızı halka (tasarımdaki gibi).
private struct CorridorLimitSign: View {
    let limit: Int

    var body: some View {
        let text = limit > 0 ? "\(limit)" : ""
        Text(text)
            .font(.system(size: text.count > 2 ? 22 : 25, weight: .black))
            .foregroundColor(signText)
            .frame(width: 64, height: 64)
            .background(Circle().fill(Color.white))
            .overlay(Circle().strokeBorder(limitRed, lineWidth: 6))
            .shadow(color: .black.opacity(0.22), radius: 4, y: 2)
    }
}

// MARK: - Rota önizleme (Android RouteEnforcementToggle + RouteEnforcementSummaryCard)

private func enforcementText(_ key: String.LocalizationValue) -> String {
    String(localized: key, bundle: LanguageChangeHelper.bundle)
}

/// Kısa koridorlarda "0 dk" yerine saniye.
private func corridorMinutesText(_ seconds: Double) -> String {
    seconds < 60
        ? String(format: enforcementText("%lld sn"), Int(seconds.rounded()))
        : String(format: enforcementText("%lld dk"), Int((seconds / 60).rounded()))
}

private struct EnforcementKindColors {
    let dark: Bool
    var corridor: Color { dark ? Color(hex: 0xF2B544) : Color(hex: 0xB45309) }
    var corridorSoft: Color { dark ? Color(hex: 0x3A2A12) : Color(hex: 0xFFF4E2) }
    var radar: Color { dark ? Color(hex: 0xF28B82) : Color(hex: 0xB3261E) }
    var radarSoft: Color { dark ? Color(hex: 0x3B1F1E) : Color(hex: 0xFDECEA) }
}

/// Yuvarlak zeminde kamera simgesi.
private struct CameraGlyph: View {
    let color: Color
    let background: Color
    var size: CGFloat = 24
    var ring: Color?

    var body: some View {
        ZStack {
            Circle().fill(background)
            if let ring { Circle().strokeBorder(ring, lineWidth: 2) }
            Canvas { context, canvasSize in
                let w = canvasSize.width, h = canvasSize.height
                context.fill(Path(roundedRect: CGRect(x: 0, y: h * 0.2, width: w, height: h * 0.7), cornerRadius: w * 0.15),
                             with: .color(color))
                let r = w * 0.18
                context.fill(Path(ellipseIn: CGRect(x: w / 2 - r, y: h * 0.56 - r, width: 2 * r, height: 2 * r)),
                             with: .color(background))
            }
            .frame(width: size * 0.5, height: size * 0.5)
        }
        .frame(width: size, height: size)
    }
}

/// Önizleme: varış saatinin altında küçük düğme. Yalnızca seçili alternatifteki denetim türlerinin
/// simgeleri; sayılar açtığı kartta ve erişilebilirlik açıklamasında.
struct RouteEnforcementToggle: View {
    @ObservedObject private var state = SpeedEnforcementUiState.shared
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        if let summary = state.routeSummary, summary.corridorName != nil || summary.radarCount > 0 {
            let dark = colorScheme == .dark
            let palette = EnforcementKindColors(dark: dark)
            let expanded = state.summaryExpanded
            let surface = expanded ? AppColors.primary500 : AppColors.neutral50
            let parts = [
                summary.corridorName != nil ? String(format: enforcementText("%lld hız koridoru"), 1 + summary.extraCorridors) : nil,
                summary.radarCount > 0 ? String(format: enforcementText("%lld radar"), summary.radarCount) : nil
            ].compactMap { $0 }.joined(separator: ", ")
            Button {
                withAnimation(.easeInOut(duration: 0.18)) { state.summaryExpanded.toggle() }
            } label: {
                HStack(spacing: 6) {
                    // Rotadaki türlerin üst üste binen simgeleri.
                    HStack(spacing: -7) {
                        if summary.corridorName != nil {
                            CameraGlyph(color: palette.corridor, background: palette.corridorSoft, size: 22, ring: surface)
                        }
                        if summary.radarCount > 0 {
                            CameraGlyph(color: palette.radar, background: palette.radarSoft, size: 22, ring: surface)
                        }
                    }
                    Image(systemName: expanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundColor(expanded ? .white : (dark ? AppColors.primary800 : AppColors.primary500))
                }
                .padding(.leading, 4)
                .padding(.trailing, 9)
                .frame(height: 32)
                .background(Capsule().fill(surface))
                .overlay(Capsule().strokeBorder(expanded ? AppColors.primary500 : AppColors.neutral300, lineWidth: 1.5))
                .shadow(color: .black.opacity(expanded ? 0.18 : 0.08), radius: expanded ? 3 : 1, y: 1)
                .frame(minHeight: 44) // Dokunma alanı.
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(String(format: expanded
                ? enforcementText("Hız denetimleri: %@. Ayrıntıları gizle")
                : enforcementText("Hız denetimleri: %@. Ayrıntıları göster"), parts))
        }
    }
}

/// Önizleme: seçili alternatifin koridor ve radar ayrıntıları; `RouteEnforcementToggle` ile açılır.
struct RouteEnforcementSummaryCard: View {
    @ObservedObject private var state = SpeedEnforcementUiState.shared
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        if let summary = state.routeSummary, state.summaryExpanded {
            let palette = EnforcementKindColors(dark: colorScheme == .dark)
            VStack(alignment: .leading, spacing: 0) {
                if let name = summary.corridorName {
                    HStack(spacing: 10) {
                        CameraGlyph(color: palette.corridor, background: palette.corridorSoft, size: 28)
                        VStack(alignment: .leading, spacing: 0) {
                            Text(enforcementText("HIZ KORİDORU"))
                                .font(.system(size: 11, weight: .bold))
                                .kerning(0.2)
                                .foregroundColor(palette.corridor)
                            Text((name.isEmpty ? enforcementText("Ortalama hız koridoru") : name) +
                                 (summary.extraCorridors > 0
                                    ? "  " + String(format: enforcementText("+%lld koridor"), summary.extraCorridors) : ""))
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(AppColors.neutral900)
                                .lineLimit(1)
                            Text(String(format: enforcementText("%@ · en az %@"),
                                        corridorDistanceText(summary.corridorLengthM),
                                        corridorMinutesText(summary.corridorMinTransitSec)) + " · " +
                                 (summary.corridorMeasured ? enforcementText("ortalama hız ölçülür")
                                                           : enforcementText("kısmi geçiş · ortalama ölçülmez")))
                                .font(.system(size: 12))
                                .foregroundColor(AppColors.neutral500)
                                .lineLimit(1)
                        }
                        Spacer(minLength: 0)
                        if summary.corridorLimitKmh > 0 {
                            StandaloneLimitRing(limit: summary.corridorLimitKmh)
                        }
                    }
                    .padding(.vertical, 7)
                }
                if summary.corridorName != nil && summary.radarCount > 0 {
                    Rectangle().fill(AppColors.neutral200).frame(height: 1).padding(.leading, 38)
                }
                if summary.radarCount > 0 {
                    HStack(spacing: 10) {
                        CameraGlyph(color: palette.radar, background: palette.radarSoft, size: 28)
                        VStack(alignment: .leading, spacing: 0) {
                            Text(enforcementText("SABİT RADAR"))
                                .font(.system(size: 11, weight: .bold))
                                .kerning(0.2)
                                .foregroundColor(palette.radar)
                            Text(String(format: enforcementText("%lld radar"), summary.radarCount))
                                .font(.system(size: 14, weight: .bold))
                                .foregroundColor(AppColors.neutral900)
                        }
                        Spacer(minLength: 0)
                        if summary.nearestRadarM >= 0 {
                            VStack(alignment: .trailing, spacing: 0) {
                                Text(enforcementText("en yakını"))
                                    .font(.system(size: 12))
                                    .foregroundColor(AppColors.neutral500)
                                Text(String(format: enforcementText("%@ ileride"), corridorDistanceText(summary.nearestRadarM)))
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundColor(AppColors.neutral900)
                            }
                        }
                    }
                    .padding(.vertical, 7)
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 4)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(RoundedRectangle(cornerRadius: 14).fill(AppColors.neutral50))
            .transition(.opacity.combined(with: .move(edge: .top)))
        }
    }
}

/// 34 pt hız limiti halkası (önizleme kartı).
private struct StandaloneLimitRing: View {
    let limit: Int

    var body: some View {
        Text("\(limit)")
            .font(.system(size: 12, weight: .bold))
            .foregroundColor(signText)
            .frame(width: 34, height: 34)
            .background(Circle().fill(Color.white))
            .overlay(Circle().strokeBorder(limitRed, lineWidth: 3))
    }
}

#Preview {
    HStack(alignment: .top, spacing: 16) {
        SpeedLimitWithCorridor(speedLimitKmh: 90,
                               hud: CorridorHud(limitKmh: 90, approaching: true, distanceToEntryM: 450,
                                                averageKmh: nil, aboveLimit: false, remainingM: 12_000,
                                                recommendedKmh: nil))
        SpeedLimitWithCorridor(speedLimitKmh: 90,
                               hud: CorridorHud(limitKmh: 90, approaching: false, distanceToEntryM: 0,
                                                averageKmh: 84, aboveLimit: false, remainingM: 4_200,
                                                recommendedKmh: nil))
        SpeedLimitWithCorridor(speedLimitKmh: 90,
                               hud: CorridorHud(limitKmh: 90, approaching: false, distanceToEntryM: 0,
                                                averageKmh: 97, aboveLimit: true, remainingM: 3_100,
                                                recommendedKmh: 82))
    }
    .padding()
    .background(Color.gray.opacity(0.3))
}
