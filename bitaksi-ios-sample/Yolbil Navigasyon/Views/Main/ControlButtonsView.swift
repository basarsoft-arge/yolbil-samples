//
//  ControlButtonsView.swift
//  Yolbil Navigasyon
//
//  Left and right control buttons for map interaction
//

import SwiftUI

struct ControlButtonsView: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    var onFavoritesTap: () -> Void
    var onThemeTap: () -> Void
    var onSettingsTap: () -> Void
    var onRouteTap: (() -> Void)? = nil
    var showSettingsButton: Bool = true
    var showLeftButtons: Bool = true
    var showRightButtons: Bool = true
    var bottomPadding: CGFloat = 16

    var body: some View {
        HStack(alignment: .bottom) {
            if showLeftButtons {
                VStack(spacing: 12) {
                    if onRouteTap != nil {
                        routeButton
                    }
                    // if mapViewModel.developerModeEnabled {
                    //     mockGPSButton
                    // }
                }
            }

            Spacer()
                .allowsHitTesting(false)

            if showRightButtons {
                controlButtons
            }
        }
        .padding(.horizontal, 16)
        .padding(.bottom, bottomPadding)
    }

    private var routeButton: some View {
        MapAssetButton(
            assetName: "route",
            iconWidth: 22,
            iconHeight: 22,
            iconTint: AppColors.controlForeground,
            backgroundColor: AppColors.controlSurface
        ) {
            onRouteTap?()
        }
    }

    // MARK: - Left Side Buttons

    private var mockGPSButton: some View {
        ControlButton(
            icon: mapViewModel.developerModeEnabled ? "antenna.radiowaves.left.and.right" : "antenna.radiowaves.left.and.right.slash",
            tint: .orange
        ) {
            mapViewModel.toggleDeveloperMode()
        }
    }

    private var favoritesButton: some View {
        Button(action: onFavoritesTap) {
            Label("Favoriler", systemImage: "bookmark.fill")
                .labelStyle(.iconOnly)
                .font(.system(size: 18, weight: .medium))
                .foregroundColor(.orange)
                .frame(width: 48, height: 48)
                .background(Color(.systemBackground))
                .cornerRadius(12)
                .shadow(color: .black.opacity(0.2), radius: 4, x: 0, y: 2)
        }
    }

    private var trafficToggleButton: some View {
        ControlButton(
            icon: mapViewModel.isTrafficLayerEnabled ? "car.fill" : "car",
            tint: mapViewModel.isTrafficLayerEnabled ? .red : .gray
        ) {
            mapViewModel.toggleTrafficLayer()
        }
    }

    private var themeButton: some View {
        ControlButton(
            icon: mapViewModel.currentTheme == "dark" ? "moon.fill" : mapViewModel.currentTheme == "light" ? "sun.max.fill" : "circle.lefthalf.filled",
            tint: .blue
        ) {
            onThemeTap()
        }
    }

    private var settingsButton: some View {
        ControlButton(
            icon: "gearshape.fill",
            tint: .gray
        ) {
            onSettingsTap()
        }
    }

    // MARK: - Right Side Buttons

    private var controlButtons: some View {
        VStack(spacing: 12) {
            MapAssetButton(
                assetName: "add",
                iconWidth: 22,
                iconHeight: 22,
                iconTint: AppColors.controlForeground,
                backgroundColor: AppColors.controlSurface
            ) { mapViewModel.zoomIn() }

            MapAssetButton(
                assetName: "minus",
                iconWidth: 22,
                iconHeight: 4,
                iconTint: AppColors.controlForeground,
                backgroundColor: AppColors.controlSurface
            ) { mapViewModel.zoomOut() }

            MapAssetButton(
                assetName: "location",
                iconWidth: 22,
                iconHeight: 22,
                iconTint: AppColors.controlForeground,
                backgroundColor: AppColors.controlSurface
            ) { mapViewModel.centerOnCurrentLocation() }
        }
    }
}

// MARK: - Control Button

struct ControlButton: View {
    let icon: String
    var tint: Color = .primary
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: icon)
                .font(.system(size: 18, weight: .medium))
                .foregroundColor(tint)
                .frame(width: 44, height: 44)
                .background(AppColors.controlSurface)
                .cornerRadius(8)
                .shadow(color: .black.opacity(0.2), radius: 4, x: 0, y: 2)
        }
    }
}

// MARK: - Map Asset Button (Android CustomMapButton parity)

struct MapAssetButton: View {
    let assetName: String
    var iconWidth: CGFloat = 24
    var iconHeight: CGFloat = 24
    let iconTint: Color
    let backgroundColor: Color
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(assetName)
                .renderingMode(.template)
                .resizable()
                .scaledToFit()
                .frame(width: iconWidth, height: iconHeight)
                .foregroundColor(iconTint)
                .frame(width: 48, height: 48)
                .background(backgroundColor)
                .cornerRadius(10)
                .overlay(
                    RoundedRectangle(cornerRadius: 10)
                        .stroke(AppColors.controlBorder, lineWidth: 1)
                )
                .shadow(color: .black.opacity(0.2), radius: 4, x: 0, y: 2)
        }
    }
}

#Preview {
    ZStack {
        Color.gray.opacity(0.3)
        VStack {
            Spacer()
            ControlButtonsView(
                mapViewModel: PhoneMapViewModel(),
                onFavoritesTap: {},
                onThemeTap: {},
                onSettingsTap: {}
            )
        }
    }
}
