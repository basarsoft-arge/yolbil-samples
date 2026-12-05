//
//  ContentView.swift
//  Yolbil Navigasyon
//
//  Created by Dilan Çirkin on 16.10.2025.
//
//  Router view that decides which UI to show based on navigation state
//

import SwiftUI
import YolbilMobileSDK
import CoreLocation
import UIKit

struct ContentView: View {
    // MARK: - App Launch Phase (Android: NavHost splash→tutorial→main)
    enum AppLaunchPhase {
        case permission    // Konum izni bekleniyor
        case splash        // Splash animasyonu
        case tutorial      // İlk kez açılışta tutorial
        case main          // Harita
    }

    @StateObject private var mapViewModel = PhoneMapViewModel()
    @StateObject private var favoritesViewModel = FavoritesViewModel()
    @StateObject private var appUpdateViewModel = AppUpdateViewModel()
    @ObservedObject private var locationManager = LocationManager.shared
    @ObservedObject private var sharedNavState = SharedNavigationState.shared
    @ObservedObject private var settingsManager = SettingsManager.shared
    /// Telefon penceresinin sahne durumu. CarPlay kendi sahnesinde çalıştığı
    /// için bu değer yalnızca telefon ekranını temsil eder.
    @Environment(\.scenePhase) private var scenePhase
    @State private var isPhoneMapVisible = false
    /// CarPlay haritası aktifken harita yerine bilgilendirme ekranı gösterilir.
    @State private var isCarPlayMapActive = CarPlaySceneDelegate.isCarPlayMapActive

    // Sheet states
    @State private var isFavoritesSheetPresented = false
    @State private var isThemeSheetPresented = false
    @State private var isSettingsSheetPresented = false
    @State private var showErrorAlert = false
    @State private var isLayersSheetPresented = false
    @State private var launchPhase: AppLaunchPhase = .permission

    /// Whether any navigation is active (phone or CarPlay)
    private var isNavigating: Bool {
        mapViewModel.navigationState == .navigating || sharedNavState.isNavigating
    }

    /// Whether location permission has been granted
    private var isLocationAuthorized: Bool {
        locationManager.authorizationStatus == .authorizedWhenInUse ||
        locationManager.authorizationStatus == .authorizedAlways
    }

    var body: some View {
        ZStack {
            switch launchPhase {
            case .permission:
                //izin yoksa harita gösterme
                LocationPermissionView(locationManager: locationManager)
                    .transition(.opacity)

            case .splash:
                // SplashScreen → animasyon → sonra tutorial/main'e geç
                SplashView()
                    .transition(.opacity)
                    .onAppear {
                        // Splash bittikten sonra tutorial veya haritaya geç
                        DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) {
                            let tutorialShown = UserDefaults.standard.bool(forKey: "tutorialShown")
                            withAnimation(.easeOut(duration: 0.5)) {
                                launchPhase = tutorialShown ? .main : .tutorial
                            }
                        }
                    }

            case .tutorial:
                TutorialView(onComplete: {
                    withAnimation(.easeInOut(duration: 0.3)) {
                        launchPhase = .main
                    }
                })
                .transition(.opacity)

            case .main:
                // MainScreen → harita + search bar + POI kategorileri
                mainMapContent
            }
        }
        // Apply the saved app theme to splash/onboarding as well as the map.
        .preferredColorScheme(colorScheme)
        .onChange(of: scenePhase) { phase in
            updatePhoneMapRendering(sceneActive: phase != .background)
        }
        .onReceive(NotificationCenter.default.publisher(for: CarPlaySceneDelegate.mapRenderActivityChanged)) { _ in
            let active = CarPlaySceneDelegate.isCarPlayMapActive
            if active != isCarPlayMapActive {
                if active { isLayersSheetPresented = false }
                // Anında gelir; kalkarken harita çizime döndüğü için solar (Android ile aynı).
                withAnimation(active ? nil : .easeOut(duration: 0.3)) {
                    isCarPlayMapActive = active
                }
            }
            updatePhoneMapRendering(sceneActive: scenePhase != .background)
        }
        .onChange(of: locationManager.authorizationStatus) { _ in
            // İzin verildiğinde splash'a geç
            if isLocationAuthorized && launchPhase == .permission {
                withAnimation(.easeInOut(duration: 0.3)) {
                    launchPhase = .splash
                }
            }
        }
        .onAppear {
            // İzin zaten verilmişse direkt splash'a geç
            if isLocationAuthorized {
                launchPhase = .splash
            }

            Task {
                await appUpdateViewModel.checkForUpdateIfNeeded()
            }
            Task {
                await appUpdateViewModel.checkForReleaseNoteIfNeeded()
            }
        }
        // Uygulama dili değişince ekranlar yeniden açılmadan yeni dile geçer
        // (Android: dil değişiminde Compose ekranlarının yeniden çizilmesi).
        .environment(\.locale, Locale(identifier: settingsManager.systemLanguage))
    }


    private func updatePhoneMapRendering(sceneActive: Bool, mapVisible: Bool? = nil) {
        mapViewModel.setRenderActive(MapRenderPolicy.phone(
            sceneActive: sceneActive,
            mapVisible: mapVisible ?? isPhoneMapVisible,
            carPlayMapActive: CarPlaySceneDelegate.isCarPlayMapActive
        ))
    }

    @ViewBuilder
    private var mainMapContent: some View {
        // Panorama acilinca ekran ikiye bolunur: Street View ustte (yatayda
        // solda), harita ve butun bindirmeleri diger yarida. Kapaliyken
        // yerlesim hic degismez.
        StreetViewHost(session: mapViewModel.streetViewSession) {
        ZStack {
            // Map is always in background
            YBMapViewRepresentable(viewModel: mapViewModel)
                .ignoresSafeArea()
                .onAppear {
                    isPhoneMapVisible = true
                    updatePhoneMapRendering(sceneActive: scenePhase != .background, mapVisible: true)
                }
                .onDisappear {
                    isPhoneMapVisible = false
                    updatePhoneMapRendering(sceneActive: scenePhase != .background, mapVisible: false)
                }

            if settingsManager.mapType == .satellite {
                googleMapTilesAttribution
            }

            // Düğme yer değiştirmez; önizleme ve diğer ekran kartları onun üstünde çizilir.
            GeometryReader { geometry in
                let bounds = geometry.frame(in: .global)
                let window = phoneWindow
                let insets = window?.safeAreaInsets ?? .zero
                let width = window?.bounds.width ?? UIScreen.main.bounds.width
                MapLayersButtonSlot(
                    session: mapViewModel.streetViewSession,
                    navigating: isNavigating,
                    isOpen: isLayersSheetPresented
                ) {
                    withAnimation(.easeOut(duration: 0.22)) { isLayersSheetPresented = true }
                }
                .mapCalloutAvoidArea("map_layers_button")
                .padding(.top, 16 + max(0, insets.top - bounds.minY))
                .padding(.trailing, 16 + max(0, bounds.maxX - (width - insets.right)))
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
            }

            // Konum sheet'i açıkken yükleniyor durumu Başlat butonunda gösterilir.
            if mapViewModel.navigationState == .calculating,
               mapViewModel.selectedLocation == nil {
                LoadingOverlay(message: "Rota Hesaplanıyor...")
            }

            // Navigasyonda navigasyon ekranının altında, diğer durumlarda harita arayüzünün üstünde kalır.
            if isCarPlayMapActive {
                CarPlayPhoneCover()
                    .transition(.asymmetric(insertion: .identity, removal: .opacity))
                    .zIndex(isNavigating ? 0 : 185)
            }

            // Navigation or main screen
            if isNavigating {
                NavigationOverlayView(
                    mapViewModel: mapViewModel,
                    sharedNavState: sharedNavState,
                    onStopNavigation: handleStopNavigation
                )
            } else {
                MainMapView(
                    mapViewModel: mapViewModel,
                    favoritesViewModel: favoritesViewModel,
                    isFavoritesSheetPresented: $isFavoritesSheetPresented,
                    isThemeSheetPresented: $isThemeSheetPresented,
                    isSettingsSheetPresented: $isSettingsSheetPresented,
                    isLayersSheetPresented: isLayersSheetPresented
                )
            }

            // Radar/koridor işaret kartı: harita üstünde, `mapCalloutAvoidArea` ile kaydedilen arayüzün dışında.
            SpeedEnforcementCalloutOverlay()
                .zIndex(1)

            if mapViewModel.isPOICategorySearching {
                POISearchOverlay(
                    categoryName: mapViewModel.selectedPOICategory?.displayName ?? String(localized: "Kategori", bundle: LanguageChangeHelper.bundle),
                    accentColor: mapViewModel.selectedPOICategory
                        .map { Color(hex: $0.iconColorHex) } ?? AppColors.primary500,
                    iconName: mapViewModel.selectedPOICategory?.iconName ?? "magnifyingglass"
                )
                .animation(.easeInOut(duration: 0.25), value: mapViewModel.isPOICategorySearching)
                .zIndex(150)
            }

            if let activeUpdate = appUpdateViewModel.activeUpdate {
                ForceUpdateView(
                    update: activeUpdate,
                    onUpdate: openUpdateURL,
                    onLater: appUpdateViewModel.dismissOptionalUpdate
                )
                .zIndex(200)
            } else if let releaseNote = appUpdateViewModel.activeReleaseNote {
                WhatsNewView(
                    releaseNote: releaseNote,
                    onDismiss: appUpdateViewModel.dismissReleaseNote
                )
                .zIndex(190)
            }

            MapPoiDetailDialog(
                controller: mapViewModel.mapPoiDetails,
                onRoute: { longitude, latitude, name in
                    mapViewModel.routeToMapPoi(longitude: longitude, latitude: latitude, name: name)
                },
                onMessage: { message in
                    withAnimation(.easeInOut(duration: 0.35)) {
                        mapViewModel.incidentSubmitToast = message
                    }
                }
            )
            .zIndex(170)

            if let toast = mapViewModel.incidentSubmitToast {
                VStack {
                    Spacer()
                    IncidentToastView(message: toast)
                        .padding(.horizontal, 20)
                        .padding(.bottom, 40)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
                .zIndex(180)
                .allowsHitTesting(false)
            }
        }
        .overlay(alignment: .bottom) {
            ZStack {
                if let toast = mapViewModel.routeStopToast {
                    RouteStopToastView(message: toast.message)
                        .padding(.horizontal, 24)
                        .padding(.bottom, isNavigating ? 140 : 64)
                        .transition(.opacity)
                        .task(id: toast.id) {
                            try? await Task.sleep(nanoseconds: UInt64(toast.duration * 1_000_000_000))
                            guard mapViewModel.routeStopToast?.id == toast.id else { return }
                            mapViewModel.routeStopToast = nil
                        }
                }
            }
            .animation(.easeInOut(duration: 0.2), value: mapViewModel.routeStopToast)
            .allowsHitTesting(false)
        }
        .onChange(of: isNavigating) { navigating in
            guard navigating else { return }
            isLayersSheetPresented = false
            mapViewModel.clearLocationSelection()
            // Street View mavi noktayi panoramaya surerken GPS akisini
            // duraklatmis olabilir; navigasyon basladiginda hemen geri birak.
            mapViewModel.streetViewSession.onNavigationStarted()
        }
        .onChange(of: mapViewModel.incidentSubmitToast) { newValue in
            guard newValue != nil else { return }
            DispatchQueue.main.asyncAfter(deadline: .now() + 2.8) {
                withAnimation(.easeInOut(duration: 0.35)) {
                    mapViewModel.incidentSubmitToast = nil
                }
            }
        }
        .sheet(isPresented: $isFavoritesSheetPresented) {
            FavoritesSheetView(viewModel: favoritesViewModel, mapViewModel: mapViewModel)
        }
        .sheet(isPresented: $isThemeSheetPresented) {
            ThemeSelectionSheetView(viewModel: mapViewModel)
        }
        .sheet(isPresented: $isSettingsSheetPresented) {
            SettingsView(mapViewModel: mapViewModel)
        }
        .alert("Hata", isPresented: $showErrorAlert) {
            Button("Tamam") { mapViewModel.errorMessage = nil }
        } message: {
            Text(mapViewModel.errorMessage ?? "")
        }
        .onChange(of: mapViewModel.errorMessage) { newValue in
            DispatchQueue.main.async {
                showErrorAlert = newValue != nil
            }
        }
        }
        // Katman sayfası pencerenin güvenli alanıyla tam ekran yerleşir.
        .overlay {
            if isLayersSheetPresented {
                GeometryReader { geometry in
                    let insets = phoneWindow?.safeAreaInsets ?? .zero
                    MapLayersSheet(
                        mapViewModel: mapViewModel,
                        streetViewSession: mapViewModel.streetViewSession,
                        contentInsets: EdgeInsets(
                            top: insets.top,
                            leading: insets.left,
                            bottom: insets.bottom,
                            trailing: insets.right
                        )
                    ) {
                        withAnimation(.easeIn(duration: 0.18)) { isLayersSheetPresented = false }
                    }
                    .frame(width: geometry.size.width, height: geometry.size.height)
                }
                .ignoresSafeArea()
                .zIndex(160)
            }
        }
    }

    // MARK: - Helpers

    private var phoneWindow: UIWindow? {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .filter { $0.activationState == .foregroundActive && $0.session.role == .windowApplication }
            .flatMap { $0.windows }
            .first { $0.isKeyWindow }
    }

    private var colorScheme: ColorScheme? {
        switch mapViewModel.currentTheme {
        case "light": return .light
        case "dark": return .dark
        default: return nil
        }
    }
    
    private var googleMapTilesAttribution: some View {
        VStack {
            Spacer()
            HStack {
                Text("Google")
                    .font(.caption2.weight(.semibold))
                    .foregroundColor(.black)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(Color.white.opacity(0.86))
                    .clipShape(RoundedRectangle(cornerRadius: 3))
                    .shadow(radius: 1)
                Spacer()
            }
            .padding(.leading, 8)
            .padding(.bottom, 8)
        }
    }

    private func openUpdateURL() {
        guard let rawURL = appUpdateViewModel.activeUpdate?.redirectURL,
              let url = URL(string: rawURL),
              UIApplication.shared.canOpenURL(url) else {
            return
        }
        UIApplication.shared.open(url)
    }

    // MARK: - Navigation Stop Handler

    private func handleStopNavigation() {
        withAnimation(.easeInOut(duration: 0.25)) {
            mapViewModel.hideManifest()
            sharedNavState.showManifestOnPhone = false

            let isCarPlayNavigating = sharedNavState.isNavigating && sharedNavState.navigationSource == "carplay"
            let isPhoneNavigating = mapViewModel.navigationState == .navigating

            if isPhoneNavigating {
                mapViewModel.stopNavigation()
            }

            if isCarPlayNavigating || sharedNavState.navigationSource == "carplay" {
                sharedNavState.stopNavigation(source: "phone")
                mapViewModel.clearDestinationMarker()
                mapViewModel.selectedDestination = nil

                NotificationCenter.default.post(
                    name: NSNotification.Name("CarPlayStopNavigation"),
                    object: nil,
                    userInfo: ["source": "phone"]
                )
            }
        }
    }
}

// MARK: - Theme Selection Sheet

struct ThemeSelectionSheetView: View {
    @ObservedObject var viewModel: PhoneMapViewModel
    @Environment(\.dismiss) var dismiss

    var body: some View {
        NavigationView {
            List {
                Section {
                    // "Açık" anahtarı Açık/Kapalı anlamında çevrildiği için tema adı ayrı anahtar kullanır.
                    ThemeOptionRow(
                        title: "Açık (tema)",
                        previewAssetName: "theme_light_preview",
                        isSelected: viewModel.currentTheme == "light"
                    ) {
                        viewModel.changeTheme("light")
                        dismiss()
                    }

                    ThemeOptionRow(
                        title: "Koyu",
                        previewAssetName: "theme_dark_preview",
                        isSelected: viewModel.currentTheme == "dark"
                    ) {
                        viewModel.changeTheme("dark")
                        dismiss()
                    }

                    ThemeOptionRow(
                        title: "Sistem",
                        previewAssetName: "theme_system_preview",
                        isSelected: viewModel.currentTheme == "auto"
                    ) {
                        viewModel.changeTheme("auto")
                        dismiss()
                    }
                } header: {
                    Text("Tema Seçimi")
                } footer: {
                    Text("Sistem modunda telefon teması kullanılır")
                }
            }
            .navigationTitle("Tema")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Kapat") {
                        dismiss()
                    }
                }
            }
        }
    }
}

struct ThemeOptionRow: View {
    let title: LocalizedStringKey
    let previewAssetName: String
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack {
                Image(previewAssetName)
                    .resizable()
                    .aspectRatio(contentMode: .fill)
                    .frame(width: 68, height: 38)
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(
                        RoundedRectangle(cornerRadius: 8)
                            .stroke(isSelected ? Color.blue : Color.clear, lineWidth: 2)
                    )

                Text(title)
                    .foregroundColor(.primary)

                Spacer()

                if isSelected {
                    Image(systemName: "checkmark")
                        .foregroundColor(.blue)
                        .font(.system(size: 16, weight: .semibold))
                }
            }
        }
    }
}

struct RouteStopToastView: View {
    let message: String

    var body: some View {
        Text(message)
            .font(.system(size: 14))
            .foregroundColor(.white)
            .multilineTextAlignment(.center)
            .lineLimit(3)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(
                Capsule()
                    .fill(Color(red: 0x32 / 255, green: 0x32 / 255, blue: 0x32 / 255).opacity(0.92))
            )
    }
}

struct IncidentToastView: View {
    let message: String

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "checkmark.circle.fill")
                .font(.system(size: 20, weight: .semibold))
                .foregroundColor(.white)

            Text(message)
                .font(.system(size: 15, weight: .semibold))
                .foregroundColor(.white)
                .lineLimit(2)
                .multilineTextAlignment(.leading)

            Spacer(minLength: 0)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
        .background(
            RoundedRectangle(cornerRadius: 16)
                .fill(AppColors.primary500)
                .shadow(color: .black.opacity(0.25), radius: 16, x: 0, y: 8)
        )
    }
}

#Preview {
    ContentView()
}
