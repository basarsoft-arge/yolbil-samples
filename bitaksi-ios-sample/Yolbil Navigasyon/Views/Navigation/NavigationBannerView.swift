//
//  NavigationBannerView.swift
//  Yolbil Navigasyon
//
//  Turn-by-turn navigation banner showing current direction and distance
//

import SwiftUI


/// Yatay ekranda panel yüksekliğini sınırlamak için içeriği ölçer.
private struct GatewayPanelHeightKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

private struct GatewayLandscapeScroll: ViewModifier {
    let isLandscape: Bool
    let maxHeight: CGFloat

    @State private var contentHeight: CGFloat = 0

    func body(content: Content) -> some View {
        if isLandscape {
            // Kaydırmayı yalnızca içerik yüksekliği sınırı aşınca aç.
            let measured = content.background(
                GeometryReader { proxy in
                    Color.clear.preference(key: GatewayPanelHeightKey.self,
                                           value: proxy.size.height)
                }
            )
            .onPreferenceChange(GatewayPanelHeightKey.self) { height in
                if abs(height - contentHeight) > 0.5 { contentHeight = height }
            }

            if contentHeight > maxHeight {
                ScrollView(.vertical, showsIndicators: false) { measured }
                    .frame(maxHeight: maxHeight)
            } else {
                measured
            }
        } else {
            content
        }
    }
}

struct NavigationBannerView: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    @ObservedObject var sharedState: SharedNavigationState
    @ObservedObject private var enforcementUi = SpeedEnforcementUiState.shared
    var availableHeight: CGFloat = 800
    var availableWidth: CGFloat = 390

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.horizontalSizeClass) private var horizontalSizeClass
    @State private var selectedStopIndex = 0
    /// Ok ve mesafenin bantta gösterileceği taraf: "left" / "right".
    @AppStorage(SettingsManager.maneuverInfoPositionKey) private var maneuverInfoPosition = SettingsManager.defaultManeuverInfoPosition
    private var maneuverOnRight: Bool { maneuverInfoPosition == "right" }

    /// iPad'de size class yönü ayırt etmediği için görünüm boyutunu kullanır.
    private var isLandscape: Bool { availableWidth > availableHeight }
    private var isCompact: Bool {
        availableHeight < 700 || isLandscape
    }

    /// Yatayda gizlenen durum çubuğu için üst boşluk bırakır.
    private static let landscapeStatusBarInset: CGFloat = 24

    private var guidanceTopPadding: CGFloat {
        isLandscape ? Self.landscapeStatusBarInset + 3 : (isCompact ? 4 : 6)
    }

    /// Bekleme panelinin üst boşluğu.
    private var pendingTopPadding: CGFloat {
        isLandscape ? Self.landscapeStatusBarInset + 11 : (isCompact ? 9 : 11)
    }
    private var landscapeCardWidth: CGFloat { min(max(availableWidth * 0.40, 260), 340) }

    // MARK: - Gateway guidance

    private var guidance: GatewayGuidance? { sharedState.gatewayGuidance }

    /// Manevraya kalan mesafe; varsa Gateway değerini kullanır.
    private var displayDistanceMeters: Double? {
        if let guidance { return guidance.distanceToManeuver }
        let meters = sharedState.commandDistanceMeters
        return meters > 0 ? meters : nil
    }

    /// Mesafeyi 10 m adımlarıyla, 1 km üstünde ondalıklı gösterir.
    private var formattedDistance: String {
        guard let meters = displayDistanceMeters, meters.isFinite else { return "-" }
        let value = Int(meters)
        guard value > 0 else { return "" }
        if value >= 1000 { return String(format: "%.1f km", Double(value) / 1000) }
        let rounded = (value / 10) * 10
        return rounded == 0 ? "" : "\(rounded) m"
    }

    private var arrowIcon: String {
        guard let guidance, !guidance.maneuverCommand.isEmpty else {
            return sharedState.currentCommandIcon.isEmpty ? "maneuver_none" : sharedState.currentCommandIcon
        }
        return BaseMapViewModel.iconAssetName(forDirection: guidance.maneuverCommand,
                                              modifier: guidance.modifier)
    }

    private var maneuverText: String {
        guard let guidance, !guidance.maneuverCommand.isEmpty else {
            if sharedState.currentCommandIcon == "maneuver_about_the_enter_tunnel" {
                return BaseMapViewModel.maneuverDisplayText(
                    forDirection: "ABOUT_THE_ENTER_TUNNEL", distanceMeters: displayDistanceMeters)
            }
            return sharedState.currentCommandText
        }
        return BaseMapViewModel.maneuverDisplayText(
            forDirection: guidance.maneuverCommand, distanceMeters: displayDistanceMeters)
    }

    private var nextRoad: String {
        guidance?.nextRoadName ?? sharedState.currentRoadText
    }

    private var panel: GatewayPanel {
        guidance?.selectPanel(distanceToManeuver: displayDistanceMeters) ?? .maneuver
    }

    private var showingSigns: Bool {
        guard guidance != nil else { return false }
        return panel == .sign
    }
    private var showLanes: Bool {
        guidance?.showLaneStrip(panel: panel, distanceToManeuver: displayDistanceMeters) ?? false
    }

    /// İlk kullanılabilir yönlendirme gelene kadar bekler.
    private var waitingForFirstGuidance: Bool {
        guard guidance == nil else { return false }
        return sharedState.manifestCommandName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            || !sharedState.commandDistanceMeters.isFinite
            || sharedState.commandDistanceMeters < 0
    }

    private var guidancePending: Bool {
        sharedState.navigationGuidancePending || waitingForFirstGuidance
    }

    private var isDarkMode: Bool { colorScheme == .dark }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if guidancePending {
                pendingCard
                    .mapCalloutAvoidArea("nav_guidance_pending")
                    .transition(.move(edge: .top).combined(with: .opacity))
            } else {
                guidanceStack
                    .modifier(GatewayLandscapeScroll(
                        isLandscape: isLandscape,
                        maxHeight: max(availableHeight - 138, 140)))
                    .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .frame(width: isLandscape ? landscapeCardWidth : nil, alignment: .leading)
        // Paneli yatay alanda sola hizala.
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    // MARK: - Bekleme paneli

    private var pendingCard: some View {
        HStack(spacing: 0) {
            ProgressView()
                .progressViewStyle(.circular)
                .tint(.white)
                .frame(width: 24, height: 24)
            Spacer().frame(width: 12)
            Text(sharedState.navigationGuidancePending ? String(localized: "Rota yeniden hesaplanıyor", bundle: LanguageChangeHelper.bundle) : String(localized: "Yönlendirme hazırlanıyor", bundle: LanguageChangeHelper.bundle))
                .font(.system(size: 16, weight: .semibold))
                .foregroundColor(.white)
            Spacer()
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 20)
        .background(AppColors.primary700)
        .clipShape(RoundedRectangle(cornerRadius: 20))
        .padding(.horizontal, 8)
        .padding(.top, pendingTopPadding)
    }

    // MARK: - Guidance yığını

    @ViewBuilder
    private var guidanceStack: some View {
        VStack(alignment: .leading, spacing: 0) {
            // Tabela görünürken manevra kendi sütununda kalır.
            if showingSigns, let guidance {
                GatewaySignboards(signs: guidance.signs,
                                  distance: formattedDistance,
                                  arrowIcon: arrowIcon,
                                  maneuverModifier: guidance.modifier,
                                  dark: isDarkMode,
                                  compact: isCompact,
                                  showManeuverArrow: true,
                                  maneuverText: maneuverText,
                                  showDetails: true,
                                  maneuverOnRight: maneuverOnRight)
                    .mapCalloutAvoidArea("nav_top_signs")
            }

            if !showingSigns {
                VStack(spacing: 0) {
                    GatewayManeuverCard(road: nextRoad,
                                        instruction: maneuverText,
                                        distance: formattedDistance,
                                        arrowIcon: arrowIcon,
                                        compact: isCompact,
                                        minimal: showingSigns,
                                        maneuverOnRight: maneuverOnRight)
                    if showLanes, let guidance, !showingSigns {
                        GatewayLaneStrip(data: guidance, compact: isCompact, minimal: true)
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 16))
                .mapCalloutAvoidArea("nav_top_maneuver")
            }

            if showLanes, let guidance, showingSigns {
                GatewayLaneStrip(data: guidance, compact: isCompact, rounded: true, minimal: true)
                    .mapCalloutAvoidArea("nav_top_lanes")
                    .padding(.top, 2)
            }

            // Uyarıyı ve hız limitini aynı satırda göster.
            if showsPortraitSpeedLimit || showsRoadAlert {
                HStack(alignment: .center, spacing: 0) {
                    if let guidance, showsRoadAlert {
                        GatewayRoadGuidance(data: guidance,
                                            isLandscape: isLandscape,
                                            compact: !isLandscape && availableHeight < 700)
                            .mapCalloutAvoidArea("nav_top_road_alert")
                    }
                    Spacer(minLength: 0)
                    if showsPortraitSpeedLimit {
                        // Koridor göstergesi tabelanın altına asılır (Android SpeedLimitWithCorridor).
                        SpeedLimitWithCorridor(speedLimitKmh: portraitSpeedLimitKmh,
                                               hud: corridorHud,
                                               compact: availableHeight < 700)
                            .mapCalloutAvoidArea("speed_limit")
                    }
                }
                .padding(.top, 3)
            }

            if let item = currentStopItem {
                IntermediateStopPagerCard(
                    item: item,
                    index: clampedStopIndex,
                    total: stopItems.count,
                    isLandscape: isLandscape,
                    compactHeight: !isLandscape && availableHeight < 700,
                    isDarkMode: isDarkMode,
                    onPrev: { if clampedStopIndex > 0 { selectedStopIndex = clampedStopIndex - 1 } },
                    onNext: { if clampedStopIndex < stopItems.count - 1 { selectedStopIndex = clampedStopIndex + 1 } }
                )
                .padding(.trailing, showsPortraitSpeedLimit ? (corridorHud != nil ? 92 : 76) : 0)
                .offset(y: intermediateCardOffset)
                .animation(.easeInOut(duration: 0.18), value: intermediateCardOffset)
                .mapCalloutAvoidArea("nav_top_stop")
            }
        }
        .padding(.horizontal, 8)
        .padding(.top, guidanceTopPadding)
    }

    private var stopItems: [PhoneMapViewModel.IntermediateStopStatusItem] {
        mapViewModel.intermediateStopStatusItems
    }

    private var clampedStopIndex: Int {
        stopItems.isEmpty ? 0 : min(max(selectedStopIndex, 0), stopItems.count - 1)
    }

    private var currentStopItem: PhoneMapViewModel.IntermediateStopStatusItem? {
        stopItems.isEmpty ? nil : stopItems[clampedStopIndex]
    }

    private var intermediateCardOffset: CGFloat {
        // Koridor göstergesi uzun: ara durak kartı onun altına kaydırılmaz, satırın altında kalır.
        guard showsPortraitSpeedLimit, !showsRoadAlert, corridorHud == nil else { return 0 }
        return -(availableHeight < 700 ? 46 : 60)
    }

    /// Koridora yaklaşırken ya da koridordayken gösterge.
    private var corridorHud: CorridorHud? {
        mapViewModel.currentRouteType == .pedestrian ? nil : enforcementUi.corridorHud
    }

    /// Tabelada gösterilecek yol limiti: ayar kapalıyken yalnız koridor göstergesi için tabela çizilir.
    private var portraitSpeedLimitKmh: Int {
        SettingsManager.shared.speedLimitEnabled ? mapViewModel.currentSpeedLimitKmh : 0
    }

    private var showsPortraitSpeedLimit: Bool {
        // Android: gösterge tabelanın altına asıldığı için koridor tabelayı da gösterir.
        !isLandscape && !guidancePending &&
            mapViewModel.currentRouteType != .pedestrian &&
            ((SettingsManager.shared.speedLimitEnabled && mapViewModel.currentSpeedLimitKmh > 0) ||
             corridorHud != nil)
    }

    private var showsRoadAlert: Bool {
        guard !guidancePending, SettingsManager.shared.roadSignCardEnabled,
              let distance = guidance?.alerts.first?.distance else { return false }
        return distance <= 70
    }

}

private struct IntermediateStopPagerCard: View {
    let item: PhoneMapViewModel.IntermediateStopStatusItem
    let index: Int
    let total: Int
    let isLandscape: Bool
    let compactHeight: Bool
    let isDarkMode: Bool
    let onPrev: () -> Void
    let onNext: () -> Void

    private var compact: Bool { isLandscape || compactHeight }
    private var cardBackground: Color { isDarkMode ? AppColors.controlSurface : .white }
    private var primaryText: Color { isDarkMode ? AppColors.controlForeground : AppColors.neutral900 }
    private var secondaryText: Color {
        isDarkMode ? AppColors.neutral600 : Color(red: 0x78 / 255, green: 0x90 / 255, blue: 0xA8 / 255)
    }
    private var borderColor: Color { isDarkMode ? AppColors.controlBorder : AppColors.primary500.opacity(0.08) }
    private var arrowArea: CGFloat { compact ? 28 : 30 }
    private var showArrows: Bool { total > 1 }
    private var canPrev: Bool { index > 0 }
    private var canNext: Bool { index < total - 1 }

    private var startPadding: CGFloat { showArrows ? arrowArea - 6 : 10 }
    private var endPadding: CGFloat {
        if !showArrows { return 10 }
        return isLandscape ? max(arrowArea - 4, 0) : 8 + arrowArea - 6
    }

    var body: some View {
        ZStack {
            HStack(spacing: 0) {
                ZStack {
                    Circle()
                        .fill(AppColors.primary500)
                        .frame(width: compact ? 26 : 30, height: compact ? 26 : 30)
                    Text("\(item.order)")
                        .font(.system(size: compact ? 11 : 12, weight: .bold))
                        .foregroundColor(.white)
                }

                Spacer().frame(width: 8)

                VStack(alignment: .leading, spacing: 2) {
                    Text(item.name)
                        .font(.system(size: compact ? 12 : 14, weight: .bold))
                        .androidBodyLineHeight(fontSize: compact ? 12 : 14, weight: .bold)
                        .foregroundColor(primaryText)
                        .lineLimit(isLandscape ? 1 : 2)
                    Text("\(item.distanceText) • \(item.timeText)")
                        .font(.system(size: compact ? 10 : 11))
                        .androidBodyLineHeight(fontSize: compact ? 10 : 11, weight: .regular)
                        .foregroundColor(secondaryText)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                if total > 1 {
                    Spacer().frame(width: 6)
                    Text("\(index + 1)/\(total)")
                        .font(.system(size: compact ? 10 : 11, weight: .medium))
                        .androidBodyLineHeight(fontSize: compact ? 10 : 11, weight: .medium)
                        .foregroundColor(secondaryText)
                        .lineLimit(1)
                }
            }
            .padding(.leading, startPadding)
            .padding(.trailing, endPadding)
            .padding(.top, compact ? 6 : 8)
            .padding(.bottom, 4)

            if showArrows {
                HStack(spacing: 0) {
                    arrowButton("chevron.left", enabled: canPrev, action: onPrev)
                        .padding(.leading, 2)
                    Spacer(minLength: 0)
                    arrowButton("chevron.right", enabled: canNext, action: onNext)
                        .padding(.trailing, 2)
                }
            }
        }
        .frame(maxWidth: .infinity)
        .background(RoundedRectangle(cornerRadius: 14).fill(cardBackground))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(borderColor, lineWidth: 1))
        .shadow(color: .black.opacity(item.isActive ? 0.18 : 0.12), radius: item.isActive ? 4 : 2, x: 0, y: 1)
        .gesture(
            DragGesture(minimumDistance: 10)
                .onEnded { value in
                    guard total > 1 else { return }
                    if value.translation.width > 28 && canPrev { onPrev() }
                    if value.translation.width < -28 && canNext { onNext() }
                }
        )
    }

    private func arrowButton(_ systemName: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: compact ? 15 : 16, weight: .semibold))
                .foregroundColor(enabled ? AppColors.primary500 : AppColors.primary500.opacity(0.35))
                .frame(width: arrowArea, height: arrowArea)
        }
        .disabled(!enabled)
    }
}

private extension Text {
    func androidBodyLineHeight(fontSize: CGFloat, weight: UIFont.Weight) -> some View {
        let fontLineHeight = UIFont.systemFont(ofSize: fontSize, weight: weight).lineHeight
        let extra = max(0, 24 - fontLineHeight)
        return self
            .tracking(0.5)
            .lineSpacing(extra)
            .padding(.vertical, extra / 2)
    }
}

#Preview {
    ZStack {
        Color.gray.opacity(0.3)
        NavigationBannerView(mapViewModel: PhoneMapViewModel(), sharedState: SharedNavigationState.shared)
    }
}
