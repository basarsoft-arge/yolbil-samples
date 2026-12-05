//
//  NavigationManifestView.swift
//  Yolbil Navigasyon
//
//  Displays the navigation manifest (route instructions list) on the phone screen.
//  Shown when navigation starts from CarPlay or phone.
//  Similar to Android Auto's manifest list implementation.
//

import SwiftUI

/// Full-screen navigation manifest view showing all route instructions
struct NavigationManifestView: View {
    @ObservedObject var sharedState = SharedNavigationState.shared
    @Environment(\.colorScheme) var colorScheme
    
    /// Phone map view model reference
    var mapViewModel: PhoneMapViewModel?
    
    /// Callback when user wants to close the manifest
    var onClose: (() -> Void)?
    
    /// Callback when user wants to stop navigation
    var onStopNavigation: (() -> Void)?

    var availableHeight: CGFloat = 800
    var availableWidth: CGFloat = 390
    
    /// Whether the manifest is loading (no instructions yet)
    private var isLoading: Bool {
        sharedState.manifestInstructions.isEmpty && !sharedState.isNavigating
    }
    
    /// iPad'de size class yönü ayırt etmediği için görünüm boyutunu kullanır.
    private var isLandscape: Bool { availableWidth > availableHeight }

    var body: some View {
        if isLandscape {
            landscapeBody
        } else {
            portraitBody
        }
    }

    /// Yatayda manevrayı solda, adım listesini sağda gösterir.
    private var landscapeBody: some View {
        VStack(spacing: 0) {
            NavigationHeaderView(
                sharedState: sharedState,
                mapViewModel: mapViewModel,
                compact: true,
                showsManeuver: false,
                onClose: onClose,
                onStopNavigation: onStopNavigation
            )

            HStack(spacing: 0) {
                ScrollView {
                    VStack(spacing: 10) {
                        CurrentManeuverCard(sharedState: sharedState, compact: true)
                        if let mapViewModel {
                            ManifestSpeedAndWarning(sharedState: sharedState,
                                                    mapViewModel: mapViewModel,
                                                    compact: true)
                        }
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                }
                .frame(width: 190)

                Divider()

                manifestContent
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }

            NavigationBottomBar(sharedState: sharedState, compact: true)
        }
        .background(backgroundColor)
    }

    private var portraitBody: some View {
        VStack(spacing: 0) {
            // Header with current command
            NavigationHeaderView(
                sharedState: sharedState,
                mapViewModel: mapViewModel,
                onClose: onClose,
                onStopNavigation: onStopNavigation
            )
            
            // Manifest list or loading state
            if isLoading {
                // Loading state - waiting for CarPlay to calculate route
                VStack(spacing: 16) {
                    Spacer()
                    ProgressView()
                        .scaleEffect(1.5)
                    Text("Rota hesaplanıyor...")
                        .font(.headline)
                        .foregroundColor(.secondary)
                    Text("CarPlay üzerinden navigasyon başlatılıyor")
                        .font(.subheadline)
                        .foregroundColor(.secondary.opacity(0.8))
                    Spacer()
                }
                .frame(maxWidth: .infinity)
            } else if sharedState.manifestInstructions.isEmpty {
                // Empty state - navigation active but no instructions loaded yet
                VStack(spacing: 16) {
                    Spacer()
                    Image(systemName: "arrow.triangle.turn.up.right.diamond")
                        .font(.system(size: 48))
                        .foregroundColor(.blue)
                    Text("Navigasyon aktif")
                        .font(.headline)
                        .foregroundColor(.primary)
                    Text("Güzergah bilgileri yükleniyor...")
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                    Spacer()
                }
                .frame(maxWidth: .infinity)
            } else {
                ManifestListView(sharedState: sharedState, compact: false)
            }
            
            // Bottom info bar
            NavigationBottomBar(sharedState: sharedState, compact: false)
        }
        .background(backgroundColor)
    }

    /// Yatay adım listesi dikeydeki yüklenme ve boş durumları da kullanır.
    @ViewBuilder
    private var manifestContent: some View {
        if isLoading {
            VStack(spacing: 8) {
                Spacer()
                ProgressView()
                Text("Rota hesaplanıyor...")
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                Spacer()
            }
            .frame(maxWidth: .infinity)
        } else if sharedState.manifestInstructions.isEmpty {
            VStack(spacing: 8) {
                Spacer()
                Text("Güzergah bilgileri yükleniyor...")
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                Spacer()
            }
            .frame(maxWidth: .infinity)
        } else {
            ManifestListView(sharedState: sharedState, compact: true)
        }
    }

    private var backgroundColor: Color {
        colorScheme == .dark ? Color(white: 0.1) : Color(white: 0.95)
    }
}

// MARK: - Navigation Header

struct NavigationHeaderView: View {
    @ObservedObject var sharedState: SharedNavigationState
    var mapViewModel: PhoneMapViewModel?
    @Environment(\.colorScheme) var colorScheme

    var compact: Bool = false
    var showsManeuver: Bool = true
    var onClose: (() -> Void)?
    var onStopNavigation: (() -> Void)?

    @State private var isCarPlayConnected = CarPlaySceneDelegate.isCarPlayConnected

    var body: some View {
        VStack(spacing: compact ? 0 : 12) {
            ZStack {
                Text("Güzergah Rotası")
                    .font(.headline)
                    .foregroundColor(.primary)

                HStack {
                    Spacer()

                    if !isCarPlayConnected {
                        Button(action: { onClose?() }) {
                            Image(systemName: "xmark.circle.fill")
                                .font(.system(size: 24))
                                .foregroundColor(.red)
                                .frame(width: 44, height: 44)
                        }
                    }
                }
            }
            .frame(minHeight: compact ? 44 : 44)
            .padding(.horizontal, 16)
            .padding(.top, compact ? 0 : 8)

            // Current maneuver card
            if showsManeuver {
                CurrentManeuverCard(sharedState: sharedState)
                    .padding(.horizontal, 16)
            }

            // Speed display (hız limiti ve anlık hız) - sol üstte
            if showsManeuver, let mapViewModel {
                ManifestSpeedAndWarning(sharedState: sharedState,
                                        mapViewModel: mapViewModel,
                                        compact: false)
                    .padding(.horizontal, 16)
            }
        }
        .padding(.bottom, compact ? 0 : 12)
        .background(
            RoundedRectangle(cornerRadius: 0)
                .fill(colorScheme == .dark ? Color(white: 0.15) : .white)
                .shadow(color: .black.opacity(0.1), radius: 4, y: 2)
                .ignoresSafeArea()
        )
        .onReceive(NotificationCenter.default.publisher(for: NSNotification.Name("CarPlayConnectionChanged"))) { notification in
            isCarPlayConnected = notification.userInfo?["isConnected"] as? Bool ?? CarPlaySceneDelegate.isCarPlayConnected
        }
    }
}

private struct ManifestSpeedAndWarning: View {
    @ObservedObject var sharedState: SharedNavigationState
    @ObservedObject var mapViewModel: PhoneMapViewModel
    let compact: Bool

    private var isCarPlayNavigation: Bool { sharedState.navigationSource == "carplay" }
    private var speedLimit: Int {
        isCarPlayNavigation ? sharedState.speedLimitKmh : mapViewModel.currentSpeedLimitKmh
    }
    private var currentSpeed: Int {
        isCarPlayNavigation ? sharedState.currentSpeedKmh : mapViewModel.currentSpeedKmh
    }
    private var showsSpeedLimit: Bool {
        SettingsManager.shared.speedLimitEnabled &&
            mapViewModel.currentRouteType != .pedestrian && speedLimit > 0
    }

    @ViewBuilder
    var body: some View {
        if compact {
            VStack(alignment: .leading, spacing: 8) {
                SpeedDisplayView(currentSpeedKmh: currentSpeed,
                                 speedLimitKmh: showsSpeedLimit ? speedLimit : 0,
                                 compact: true)
                if showsSpeedLimit, let guidance = sharedState.gatewayGuidance,
                   !guidance.alerts.isEmpty, SettingsManager.shared.roadSignCardEnabled {
                    GatewayRoadWarningCards(data: guidance, compact: true)
                }
            }
        } else {
            HStack(spacing: 8) {
                SpeedDisplayView(currentSpeedKmh: currentSpeed,
                                 speedLimitKmh: showsSpeedLimit ? speedLimit : 0)
                if showsSpeedLimit, let guidance = sharedState.gatewayGuidance,
                   !guidance.alerts.isEmpty, SettingsManager.shared.roadSignCardEnabled {
                    GatewayRoadWarningCards(data: guidance)
                }
                Spacer(minLength: 0)
            }
        }
    }
}

// MARK: - Current Maneuver Card

struct CurrentManeuverCard: View {
    @ObservedObject var sharedState: SharedNavigationState
    /// Dar sütunda manevra simgesini ve metnini küçültür.
    var compact: Bool = false
    @Environment(\.colorScheme) var colorScheme

    private var shouldShowNextCommandIcon: Bool {
        guard !sharedState.nextCommandIcon.isEmpty else { return false }
        guard !sharedState.manifestInstructions.isEmpty else { return false }
        let currentCommandText = sharedState.currentCommandText.uppercased()
        if currentCommandText.contains(String(localized: "Hedefinize ulaşmak üzeresiniz", bundle: LanguageChangeHelper.bundle).uppercased()) ||
            currentCommandText.contains(String(localized: "Hedefinize ulaştınız", bundle: LanguageChangeHelper.bundle).uppercased()) {
            return false
        }
        return sharedState.currentManifestIndex < sharedState.manifestInstructions.count - 1
    }

    var body: some View {
        HStack(spacing: compact ? 8 : 16) {
            // Direction icon
            ZStack {
                Circle()
                    .fill(Color.blue)
                    .frame(width: compact ? 40 : 56, height: compact ? 40 : 56)

                Image(sharedState.currentCommandIcon.isEmpty ? "maneuver_go_straight" : sharedState.currentCommandIcon)
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .foregroundColor(.white)
                    .frame(width: compact ? 26 : 32, height: compact ? 26 : 32)
            }

            // Command details
            VStack(alignment: .leading, spacing: 4) {
                Text(sharedState.commandDistance.isEmpty ? "—" : sharedState.commandDistance)
                    .font(.system(size: compact ? 20 : 28, weight: .bold, design: .rounded))
                    .foregroundColor(.primary)

                let roadText = sharedState.currentRoadText.trimmingCharacters(in: .whitespacesAndNewlines)
                Text(roadText.isEmpty ? (sharedState.currentCommandText.isEmpty ? String(localized: "Navigasyon aktif", bundle: LanguageChangeHelper.bundle) : sharedState.currentCommandText) : roadText)
                    .font(.system(size: compact ? 13 : 15, weight: .semibold))
                    .foregroundColor(.secondary)
                    .lineLimit(1)

                if !roadText.isEmpty && !sharedState.currentCommandText.isEmpty {
                    Text(sharedState.currentCommandText)
                        .font(.system(size: compact ? 11 : 13))
                        .foregroundColor(.secondary.opacity(0.85))
                        .lineLimit(2)
                }
            }

            Spacer()

            // Dar sütunda sonraki manevra simgesini gizle.
            if !compact, shouldShowNextCommandIcon {
                VStack(spacing: 6) {
                    Text("Ardından")
                        .font(.caption2)
                        .foregroundColor(.secondary)
                    Image(sharedState.nextCommandIcon)
                        .renderingMode(.template)
                        .resizable()
                        .scaledToFit()
                        .foregroundColor(.primary)
                        .frame(width: 20, height: 20)
                }
                .padding(.horizontal, 10)
            }
        }
        .padding(.horizontal, compact ? 10 : 16)
        .padding(.vertical, compact ? 12 : 16)
        .background(
            RoundedRectangle(cornerRadius: compact ? 14 : 16)
                .fill(colorScheme == .dark ? Color(white: 0.2) : Color(white: 0.98))
                .shadow(color: .black.opacity(0.05), radius: 2, y: 1)
        )
    }
}

// MARK: - Manifest List

struct ManifestListView: View {
    @ObservedObject var sharedState: SharedNavigationState
    var compact: Bool = false

    var body: some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(Array(sharedState.manifestInstructions.enumerated()), id: \.element.id) { index, instruction in
                        ManifestInstructionRow(
                            instruction: instruction,
                            isCurrentStep: index == sharedState.currentManifestIndex,
                            isPastStep: index < sharedState.currentManifestIndex,
                            compact: compact
                        )
                        .id(index)
                        
                        if index < sharedState.manifestInstructions.count - 1 {
                            Divider()
                                .padding(.leading, compact ? 54 : 72)
                        }
                    }
                }
                .padding(.vertical, 8)
            }
            .onChange(of: sharedState.currentManifestIndex) { newIndex in
                withAnimation(.easeInOut(duration: 0.3)) {
                    proxy.scrollTo(newIndex, anchor: .top)
                }
            }
        }
    }
}

// MARK: - Manifest Instruction Row

struct ManifestInstructionRow: View {
    let instruction: ManifestInstruction
    let isCurrentStep: Bool
    let isPastStep: Bool
    var compact: Bool = false

    @Environment(\.colorScheme) var colorScheme

    private var circleSize: CGFloat { compact ? 34 : 40 }

    var body: some View {
        HStack(spacing: compact ? 10 : 16) {
            // Step indicator / icon
            ZStack {
                if isCurrentStep {
                    Circle()
                        .fill(Color.blue)
                        .frame(width: circleSize, height: circleSize)
                } else if isPastStep {
                    Circle()
                        .fill(Color.green)
                        .frame(width: circleSize, height: circleSize)
                } else {
                    Circle()
                        .stroke(Color.gray.opacity(0.5), lineWidth: 2)
                        .frame(width: circleSize, height: circleSize)
                }
                
                if isPastStep {
                    Image(systemName: "checkmark")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(.white)
                } else {
                    Image(instruction.iconName ?? ManifestInstruction.iconAsset(for: instruction.instruction))
                        .renderingMode(.template)
                        .resizable()
                        .scaledToFit()
                        .frame(width: compact ? 18 : 22, height: compact ? 18 : 22)
                        .foregroundColor(isCurrentStep ? .white : .gray)
                }
            }
            
            // Instruction text
            VStack(alignment: .leading, spacing: 4) {
                // Adım metni gerektiğinde yeni satıra geçer.
                Text(instruction.instruction.isEmpty ? String(localized: "Devam edin", bundle: LanguageChangeHelper.bundle) : instruction.instruction)
                    .font(.system(size: compact ? 14 : 16, weight: isCurrentStep ? .semibold : .regular))
                    .foregroundColor(isPastStep ? .secondary : .primary)
                    .fixedSize(horizontal: false, vertical: true)
                
                // Distance
                Label(formatDistance(instruction.distance), systemImage: "arrow.forward")
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            
            Spacer()
            
            // Step number
            Text("\(instruction.index + 1)")
                .font(.caption)
                .foregroundColor(.secondary)
                .frame(width: 24)
        }
        .padding(.horizontal, compact ? 10 : 16)
        .padding(.vertical, compact ? 8 : 12)
        .frame(minHeight: compact ? 68 : 88)
        .background(
            isCurrentStep
                ? Color.blue.opacity(colorScheme == .dark ? 0.2 : 0.1)
                : Color.clear
        )
    }
    
    private func formatDistance(_ meters: Double) -> String {
        if meters >= 1000 {
            return String(format: "%.1f km", meters / 1000)
        } else {
            return String(format: "%.0f m", meters)
        }
    }
}

// MARK: - Navigation Bottom Bar

struct NavigationBottomBar: View {
    @ObservedObject var sharedState: SharedNavigationState
    var compact: Bool = false
    @Environment(\.colorScheme) var colorScheme

    var body: some View {
        HStack(spacing: 0) {
            // Total distance
            InfoItem(
                icon: "arrow.triangle.turn.up.right.diamond",
                value: sharedState.totalDistance.isEmpty ? "—" : sharedState.totalDistance,
                label: "Kalan",
                compact: compact
            )
            
            Divider()
                .frame(height: 40)
            
            // Remaining time
            InfoItem(
                icon: "clock",
                value: sharedState.remainingTime.isEmpty ? "—" : sharedState.remainingTime,
                label: "Süre",
                compact: compact
            )
            
            Divider()
                .frame(height: 40)
            
            // Arrival time
            InfoItem(
                icon: "flag.checkered",
                value: sharedState.arrivalTime.isEmpty ? "—" : sharedState.arrivalTime,
                label: "Varış",
                compact: compact
            )
        }
        .padding(.vertical, compact ? 4 : 12)
        .frame(height: compact ? 52 : 72)
        .background(
            colorScheme == .dark ? Color(white: 0.15) : .white
        )
        .shadow(color: .black.opacity(0.1), radius: 4, y: -2)
    }
}

// MARK: - Info Item

struct InfoItem: View {
    let icon: String
    let value: String
    let label: LocalizedStringKey
    var compact: Bool = false

    var body: some View {
        VStack(spacing: 4) {
            HStack(spacing: 6) {
                Image(systemName: icon)
                    .font(.system(size: 14))
                    .foregroundColor(.blue)
                
                Text(value)
                    .font(.system(size: compact ? 16 : 18, weight: .semibold, design: .rounded))
                    .foregroundColor(.primary)
                    .lineLimit(1)
            }

            Text(label)
                .font(.system(size: compact ? 10 : 12))
                .foregroundColor(.secondary)
        }
        .frame(maxWidth: .infinity)
    }
}

// MARK: - Compact Navigation Banner

/// Compact navigation banner shown at top of map when navigation is active
struct NavigationCompactBanner: View {
    @ObservedObject var sharedState = SharedNavigationState.shared
    @Environment(\.colorScheme) var colorScheme
    
    /// Callback when banner is tapped to show full manifest
    var onTap: (() -> Void)?

    private var shouldShowNextCommandIcon: Bool {
        guard !sharedState.nextCommandIcon.isEmpty else { return false }
        guard !sharedState.manifestInstructions.isEmpty else { return false }
        let currentCommandText = sharedState.currentCommandText.uppercased()
        if currentCommandText.contains(String(localized: "Hedefinize ulaşmak üzeresiniz", bundle: LanguageChangeHelper.bundle).uppercased()) ||
            currentCommandText.contains(String(localized: "Hedefinize ulaştınız", bundle: LanguageChangeHelper.bundle).uppercased()) {
            return false
        }
        return sharedState.currentManifestIndex < sharedState.manifestInstructions.count - 1
    }
    
    var body: some View {
        Button(action: { onTap?() }) {
            HStack(spacing: 12) {
                // Direction icon
                ZStack {
                    Circle()
                        .fill(Color.blue)
                        .frame(width: 44, height: 44)
                    
                    Image(sharedState.currentCommandIcon.isEmpty ? "maneuver_go_straight" : sharedState.currentCommandIcon)
                        .renderingMode(.template)
                        .resizable()
                        .scaledToFit()
                        .foregroundColor(.white)
                        .frame(width: 24, height: 24)
                }
                
                // Command info
                VStack(alignment: .leading, spacing: 2) {
                    Text(sharedState.commandDistance.isEmpty ? "—" : sharedState.commandDistance)
                        .font(.system(size: 20, weight: .bold, design: .rounded))
                        .foregroundColor(.primary)
                    
                    let roadText = sharedState.currentRoadText.trimmingCharacters(in: .whitespacesAndNewlines)
                    Text(roadText.isEmpty ? (sharedState.currentCommandText.isEmpty ? String(localized: "Navigasyon aktif", bundle: LanguageChangeHelper.bundle) : sharedState.currentCommandText) : roadText)
                        .font(.caption.weight(.semibold))
                        .foregroundColor(.secondary)
                        .lineLimit(1)

                    if !roadText.isEmpty && !sharedState.currentCommandText.isEmpty {
                        Text(sharedState.currentCommandText)
                            .font(.caption2)
                            .foregroundColor(.secondary.opacity(0.85))
                            .lineLimit(1)
                    }
                }
                
                Spacer()

                if shouldShowNextCommandIcon {
                    VStack(spacing: 4) {
                        Text("Ardından")
                            .font(.system(size: 10, weight: .medium))
                            .foregroundColor(.secondary)
                        Image(sharedState.nextCommandIcon)
                            .renderingMode(.template)
                            .resizable()
                            .scaledToFit()
                            .foregroundColor(.primary)
                            .frame(width: 16, height: 16)
                    }
                    .padding(.horizontal, 8)
                }
                
                // ETA
                VStack(alignment: .trailing, spacing: 2) {
                    Text(sharedState.arrivalTime.isEmpty ? "—" : sharedState.arrivalTime)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(.primary)
                    
                    Text(sharedState.remainingTime.isEmpty ? "—" : sharedState.remainingTime)
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                
                // Expand indicator
                Image(systemName: "chevron.up")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(.secondary)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(
                RoundedRectangle(cornerRadius: 16)
                    .fill(colorScheme == .dark ? Color(white: 0.15) : .white)
                    .shadow(color: .black.opacity(0.15), radius: 8, y: 4)
            )
        }
        .buttonStyle(PlainButtonStyle())
    }
}

// MARK: - Preview

struct NavigationManifestView_Previews: PreviewProvider {
    static var previews: some View {
        NavigationManifestView(mapViewModel: nil)
    }
}
