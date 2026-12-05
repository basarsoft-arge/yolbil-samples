//
//  NavigationPanelView.swift
//  Yolbil Navigasyon
//
//  Active navigation bottom bar (Android NavigationInfoBar parity)
//

import SwiftUI

struct NavigationPanelView: View {
    @ObservedObject var viewModel: PhoneMapViewModel
    @ObservedObject var sharedState: SharedNavigationState
    var availableHeight: CGFloat = 800
    var availableWidth: CGFloat = 390
    @Binding var showStopConfirmation: Bool

    @ObservedObject private var settingsManager = SettingsManager.shared
    @ObservedObject private var enforcementState = SpeedEnforcementUiState.shared
    private var isVoiceMuted: Bool { !settingsManager.voiceGuidanceEnabled }

    /// iPad'de size class yönü ayırt etmediği için görünüm boyutunu kullanır.
    private var isLandscape: Bool { availableWidth > availableHeight }
    private var isCompact: Bool {
        availableHeight < 720 || isLandscape
    }

    private var groupSpacing: CGFloat {
        if isLandscape { return 4 }
        if isCompact { return 6 }
        return 12
    }

    private var actionButtonSize: CGFloat { isCompact ? 42 : 48 }
    private var actionIconSize: CGFloat { isCompact ? 18 : 22 }
    private var utilityIconSize: CGFloat { isCompact ? 25 : 30 }
    private var progressCorner: CGFloat { isCompact ? 18 : 24 }
    private var progressVerticalPadding: CGFloat { isCompact ? 9 : 14 }
    private var progressHorizontalPadding: CGFloat { isCompact ? 14 : 20 }
    private var progressIconSize: CGFloat { isCompact ? 28 : 32 }
    private var progressFontSize: CGFloat { isCompact ? 16 : 20 }

    var body: some View {
        // Yatayda sabit yükseklikli kontrol çubuğunu kullan.
        if isLandscape {
            LandscapeNavigationBar(
                viewModel: viewModel,
                sharedState: sharedState,
                showStopConfirmation: $showStopConfirmation
            )
            .mapCalloutAvoidArea("nav_landscape_bar")
        } else {
            portraitBody
        }
    }

    private var portraitBody: some View {
        VStack(spacing: isCompact ? 6 : 12) {
            // Her kontrol grubu ayrı kart alanı: aralarındaki boş harita radar/koridor kartına açık kalır.
            HStack(alignment: .bottom, spacing: 0) {
                leftColumn
                    .mapCalloutAvoidArea("nav_left_controls")
                Spacer(minLength: 8)
                rightColumn
                    .mapCalloutAvoidArea("nav_right_controls")
            }

            progressBar
                .mapCalloutAvoidArea("nav_bottom_bar")
                .background(
                    GeometryReader { barProxy in
                        Color.clear.preference(
                            key: NavigationFooterTopPreferenceKey.self,
                            value: barProxy.frame(in: .named("navigationOverlay")).minY
                        )
                    }
                )

            if viewModel.developerModeEnabled {
                developerControls
                    .mapCalloutAvoidArea("nav_left_developer")
            }
        }
    }

    // MARK: - Sol sütun: Bildirim, rota özeti ve konum

    private var leftColumn: some View {
        VStack(alignment: .leading, spacing: groupSpacing) {
            incidentButton
            routeOverviewButton
            if viewModel.isDeviceOrientationFocused {
                speedPill
            } else {
                recenterButton
            }
        }
    }

    private var voiceToggleButton: some View {
        Button {
            settingsManager.voiceGuidanceEnabled = isVoiceMuted
        } label: {
            Image(isVoiceMuted ? "ic_speaker_off" : "ic_speaker")
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .frame(width: actionIconSize, height: actionIconSize)
                .foregroundColor(isVoiceMuted ? AppColors.controlForeground : .white)
                .frame(width: actionButtonSize, height: actionButtonSize)
                .background(
                    RoundedRectangle(cornerRadius: isCompact ? 12 : 14)
                        .fill(isVoiceMuted ? AppColors.controlSurface : AppColors.controlActive)
                )
                .overlay(RoundedRectangle(cornerRadius: isCompact ? 12 : 14)
                    .stroke(isVoiceMuted ? AppColors.controlBorder : AppColors.controlActive, lineWidth: 1))
                .shadow(color: .black.opacity(0.15), radius: 4, x: 0, y: 2)
        }
    }

    private var searchAlongRouteButton: some View {
        Button {
            viewModel.isRouteSearchPresented = true
        } label: {
            Image("search")
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .frame(width: actionIconSize, height: actionIconSize)
                .foregroundColor(AppColors.controlForeground)
                .frame(width: actionButtonSize, height: actionButtonSize)
                .background(
                    RoundedRectangle(cornerRadius: isCompact ? 12 : 14)
                        .fill(AppColors.controlSurface)
                )
                .overlay(RoundedRectangle(cornerRadius: isCompact ? 12 : 14)
                    .stroke(AppColors.controlBorder, lineWidth: 1))
                .shadow(color: .black.opacity(0.15), radius: 4, x: 0, y: 2)
        }
        .accessibilityLabel(Text("Rota boyunca ara"))
    }

    private var recenterButton: some View {
        Button {
            viewModel.centerMarker()
        } label: {
            HStack(spacing: 8) {
                Image("ic_direction")
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 20, height: 20)
                Text("Ortala")
                    .font(.system(size: 14, weight: .semibold))
            }
            .foregroundColor(AppColors.controlForeground)
            .padding(.horizontal, 18)
            .padding(.vertical, 10)
            .background(
                RoundedRectangle(cornerRadius: 24)
                    .fill(AppColors.controlSurface)
            )
            .overlay(RoundedRectangle(cornerRadius: 24)
                .stroke(AppColors.controlBorder, lineWidth: 1))
            .shadow(color: .black.opacity(0.15), radius: 4, x: 0, y: 2)
        }
    }

    // MARK: - Sağ sütun: Ses, arama ve POI temizleme

    private var rightColumn: some View {
        VStack(alignment: .trailing, spacing: groupSpacing) {
            voiceToggleButton
            searchAlongRouteButton
            PoiSearchClearChip(mapViewModel: viewModel, compact: isCompact)
        }
    }

    private var incidentButton: some View {
        Button {
            viewModel.isIncidentReportSheetPresented = true
        } label: {
            Image("ic_danger")
                .resizable()
                .scaledToFit()
                .frame(width: utilityIconSize, height: utilityIconSize)
                .frame(width: actionButtonSize, height: actionButtonSize)
                .background(
                    RoundedRectangle(cornerRadius: isCompact ? 12 : 14).fill(AppColors.controlSurface)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: isCompact ? 12 : 14)
                        .stroke(AppColors.controlBorder, lineWidth: 1)
                )
                .shadow(color: .black.opacity(0.18), radius: 6, x: 0, y: 3)
        }
    }

    private var routeOverviewButton: some View {
        Button {
            withAnimation(.easeInOut(duration: 0.35)) {
                viewModel.toggleRouteOverview()
            }
        } label: {
            Image("full")
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .frame(width: utilityIconSize * 0.7, height: utilityIconSize * 0.7)
                .foregroundColor(viewModel.isRouteOverviewActive ? .white : AppColors.controlForeground)
                .frame(width: actionButtonSize, height: actionButtonSize)
                .background(
                    RoundedRectangle(cornerRadius: isCompact ? 12 : 14)
                        .fill(viewModel.isRouteOverviewActive ? AppColors.controlActive : AppColors.controlSurface)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: isCompact ? 12 : 14)
                        .stroke(AppColors.controlBorder, lineWidth: 1)
                )
                .shadow(color: .black.opacity(0.15), radius: 6, x: 0, y: 2)
        }
    }

    private var speedPill: some View {
        CurrentSpeedPill(
            speed: viewModel.currentSpeedKmh,
            speedLimitKmh: viewModel.currentSpeedLimitKmh,
            compact: isCompact,
            routeType: viewModel.currentRouteType
        )
    }

    // MARK: - Progress bar (bottom row)

    private var progressBar: some View {
        HStack(spacing: 0) {
            Button {
                if viewModel.isManifestVisible {
                    viewModel.hideManifest()
                    sharedState.showManifestOnPhone = false
                } else {
                    viewModel.showManifest()
                    sharedState.showManifestOnPhone = true
                }
            } label: {
                Image("ic_expand")
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .frame(width: progressIconSize * 0.7, height: progressIconSize * 0.7)
                    .foregroundColor(.white)
                    .frame(width: progressIconSize, height: progressIconSize)
            }

            Spacer(minLength: 0)

            Text(viewModel.navEtaText ?? "--")
                .font(.system(size: progressFontSize, weight: .semibold))
                .foregroundColor(.white)
                .lineLimit(1)

            Spacer(minLength: 0)

            Text("\(viewModel.navRemainingDistanceText ?? "--") - \(viewModel.navArrivalTimeText ?? "--")")
                .font(.system(size: progressFontSize, weight: .regular))
                .foregroundColor(.white)
                .lineLimit(1)
                .truncationMode(.tail)

            Spacer(minLength: 0)

            Button {
                showStopConfirmation = true
            } label: {
                Image("close_two")
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .frame(width: progressIconSize * 0.5, height: progressIconSize * 0.5)
                    .foregroundColor(AppColors.controlCloseForeground)
                    .frame(width: progressIconSize, height: progressIconSize)
                    .background(Circle().fill(AppColors.controlCloseBackground))
            }
        }
        .padding(.vertical, progressVerticalPadding)
        .padding(.horizontal, progressHorizontalPadding)
        .background(
            RoundedRectangle(cornerRadius: progressCorner)
                .fill(AppColors.controlBar)
        )
    }

    // MARK: - Developer

    private var developerControls: some View {
        HStack(spacing: 8) {
            if !viewModel.developerVideoMode || !viewModel.isSimulationRunning {
                simulationButton
            }
            if viewModel.isSimulationRunning && !viewModel.developerVideoMode {
                simulationPedal(
                    title: "GAZ",
                    color: Color(red: 0.37, green: 0.62, blue: 0.17)
                ) {
                    viewModel.accelerateSimulation()
                }
                simulationPedal(
                    title: "FREN",
                    color: Color.red
                ) {
                    viewModel.decelerateSimulation()
                }
                // Simülasyonu bir sonraki radarın 1,1 km gerisine taşır (Android DeveloperRadarJumpButton).
                if enforcementState.radarJumpAvailable {
                    simulationPedal(
                        title: "Radar 1,1 km",
                        color: Color(red: 0.86, green: 0.15, blue: 0.15)
                    ) {
                        viewModel.jumpBeforeNextRadar()
                    }
                }
            }
            Spacer(minLength: 0)
        }
    }

    private var simulationButton: some View {
        Button {
            if viewModel.isSimulationRunning {
                viewModel.stopSimulation()
            } else {
                viewModel.simulateRoute()
            }
        } label: {
            Text(viewModel.isSimulationRunning ? "Durdur" : "Simülasyon")
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(.white)
                .frame(width: 110)
                .padding(.vertical, 10)
                .background(viewModel.isSimulationRunning ? Color.red : Color.blue)
                .clipShape(RoundedRectangle(cornerRadius: 12))
        }
    }

    private func simulationPedal(
        title: LocalizedStringKey,
        color: Color,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 12, weight: .bold))
                .foregroundColor(.white)
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
                .background(color)
                .clipShape(RoundedRectangle(cornerRadius: 12))
        }
    }
}

#Preview {
    VStack {
        Spacer()
        NavigationPanelView(
            viewModel: PhoneMapViewModel(),
            sharedState: SharedNavigationState.shared,
            showStopConfirmation: .constant(false)
        )
        .padding(.horizontal, 16)
        .padding(.bottom, 20)
    }
    .background(Color.gray.opacity(0.3))
}

struct RouteStopConfirmationSheet: View {
    var canRemoveStop: Bool = false
    var onCancel: () -> Void
    var onConfirm: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            Capsule()
                .fill(Color(.systemGray4))
                .frame(width: 32, height: 4)
                .padding(.vertical, 22)

            VStack(spacing: 0) {
                Text(canRemoveStop ? LocalizedStringKey("Navigasyondan çıkılsın mı?") : LocalizedStringKey("Çıkmak istediğinizden emin misiniz?"))
                    .font(.system(size: 16, weight: .regular))
                    .foregroundColor(AppColors.neutral900)
                    .multilineTextAlignment(.center)
                    .padding(.vertical, 8)

                Rectangle()
                    .fill(Color(.separator))
                    .frame(height: 1)
                    .padding(.vertical, 8)

                HStack(spacing: 8) {
                    Button(action: onCancel) {
                        HStack(spacing: 8) {
                            Image(systemName: "xmark")
                                .font(.system(size: 18, weight: .semibold))
                            Text(canRemoveStop ? LocalizedStringKey("Durağı Kaldır") : LocalizedStringKey("İptal"))
                                .font(.system(size: 14))
                        }
                        .foregroundColor(AppColors.primary500)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(
                            Capsule()
                                .stroke(AppColors.primary500, lineWidth: 1.5)
                        )
                    }

                    Button(action: onConfirm) {
                        HStack(spacing: 8) {
                            Image("ic_out")
                                .renderingMode(.template)
                                .resizable()
                                .scaledToFit()
                                .frame(width: 20, height: 20)
                            Text(canRemoveStop ? LocalizedStringKey("Çıkış") : LocalizedStringKey("Evet, sonlandır"))
                                .font(.system(size: 12))
                        }
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(
                            Capsule()
                                .fill(AppColors.primary500)
                        )
                    }
                }
                .padding(.vertical, 8)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 4)
            .padding(.bottom, 20)
        }
        .frame(maxWidth: .infinity)
        .background(
            UnevenRoundedRectangleShape(
                topLeft: 20,
                topRight: 20,
                bottomLeft: 0,
                bottomRight: 0
            )
            .fill(Color(.systemBackground))
        )
    }
}
