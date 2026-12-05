//
//  LandscapeNavigationBar.swift
//  Yolbil Navigasyon
//
//  Yatay navigasyon için sabit yükseklikli kontrol çubuğu.
//

import SwiftUI

struct LandscapeNavigationBar: View {
    @ObservedObject var viewModel: PhoneMapViewModel
    @ObservedObject var sharedState: SharedNavigationState
    @Binding var showStopConfirmation: Bool

    @ObservedObject private var settingsManager = SettingsManager.shared
    @ObservedObject private var enforcementState = SpeedEnforcementUiState.shared
    @State private var toolsOpen = false

    private var isVoiceEnabled: Bool { settingsManager.voiceGuidanceEnabled }

    /// Geniş ekranlarda ek araçları gösterir.
    private var showsSpeed: Bool {
        UIScreen.main.bounds.width >= 640 && viewModel.isDeviceOrientationFocused
    }

    var body: some View {
        HStack(spacing: 4) {
            iconButton("ic_expand", label: "Rota adımları", size: 24) {
                if viewModel.isManifestVisible {
                    viewModel.hideManifest()
                    sharedState.showManifestOnPhone = false
                } else {
                    viewModel.showManifest()
                    sharedState.showManifestOnPhone = true
                }
            }

            summaryColumn
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 4)

            if showsSpeed {
                VStack(spacing: 0) {
                    Text("\(viewModel.currentSpeedKmh)")
                        .font(.system(size: 18, weight: .bold))
                        .foregroundColor(.white)
                    Text("km/sa")
                        .font(.system(size: 10))
                        .foregroundColor(Self.secondaryInk)
                }
                .padding(.horizontal, 10)
            }

            PoiSearchClearChip(mapViewModel: viewModel, compact: true)

            iconButton("ic_car", label: "Konumuma dön", size: 22) {
                viewModel.centerMarker()
            }

            iconButton("full", label: "Rotanın tamamı", size: 22) {
                withAnimation(.easeInOut(duration: 0.35)) {
                    viewModel.toggleRouteOverview()
                }
            }

            iconButton(isVoiceEnabled ? "ic_speaker" : "ic_speaker_off",
                       label: isVoiceEnabled ? "Sesli yönlendirmeyi kapat" : "Sesli yönlendirmeyi aç",
                       size: 22) {
                settingsManager.voiceGuidanceEnabled.toggle()
            }

            toolsMenu

            Button {
                showStopConfirmation = true
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(AppColors.controlCloseForeground)
                    .frame(width: 20, height: 20)
                    .padding(6)
                    .background(Circle().fill(AppColors.controlCloseBackground))
            }
            .accessibilityLabel("Rotayı sonlandır")
        }
        .padding(.horizontal, 6)
        .padding(.vertical, 4)
        .frame(maxWidth: .infinity)
        .background(AppColors.controlBar)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
    }

    private static let secondaryInk = Color(red: 0xB9/255, green: 0xCB/255, blue: 0xDD/255)

    private var summaryColumn: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(viewModel.navEtaText ?? "--")
                .font(.system(size: 18, weight: .semibold))
                .foregroundColor(.white)
                .lineLimit(1)
                .truncationMode(.tail)
            Text("\(viewModel.navRemainingDistanceText ?? "--")  ·  \(viewModel.navArrivalTimeText ?? "--")")
                .font(.system(size: 12))
                .foregroundColor(Self.secondaryInk)
                .lineLimit(1)
                .truncationMode(.tail)
        }
    }

    private var toolsMenu: some View {
        Menu {
            Button("Yol uyarısı bildir") {
                viewModel.isIncidentReportSheetPresented = true
            }
            Button("Yol üzerinde ara") {
                viewModel.isRouteSearchPresented = true
            }
            if viewModel.developerModeEnabled {
                Divider()
                if !viewModel.developerVideoMode || !viewModel.isSimulationRunning {
                    Button(viewModel.isSimulationRunning ? "Simülasyonu durdur" : "Simülasyonu başlat") {
                        if viewModel.isSimulationRunning {
                            viewModel.stopSimulation()
                        } else {
                            viewModel.simulateRoute()
                        }
                    }
                }
                if viewModel.isSimulationRunning && !viewModel.developerVideoMode {
                    Button("Hızlan") { viewModel.accelerateSimulation() }
                    Button("Yavaşla") { viewModel.decelerateSimulation() }
                    if enforcementState.radarJumpAvailable {
                        Button("Radar 1,1 km") { viewModel.jumpBeforeNextRadar() }
                    }
                }
            }
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: 18, weight: .semibold))
                .foregroundColor(.white)
                .frame(width: 36, height: 36)
        }
        .accessibilityLabel("Navigasyon araçları")
    }

    private func iconButton(_ asset: String, label: String, size: CGFloat,
                            action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(asset)
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .foregroundColor(.white)
                .frame(width: size, height: size)
                .frame(width: 36, height: 36)
        }
        .accessibilityLabel(label)
    }
}
