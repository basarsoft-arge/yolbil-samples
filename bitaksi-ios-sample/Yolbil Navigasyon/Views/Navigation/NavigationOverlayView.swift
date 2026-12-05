//
//  NavigationOverlayView.swift
//  Yolbil Navigasyon
//
//  All navigation UI overlays shown during active navigation
//

import SwiftUI

struct NavigationFooterTopPreferenceKey: PreferenceKey {
    static var defaultValue: CGFloat?

    static func reduce(value: inout CGFloat?, nextValue: () -> CGFloat?) {
        value = nextValue() ?? value
    }
}

struct NavigationOverlayView: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    @ObservedObject var sharedNavState: SharedNavigationState
    @ObservedObject private var enforcementUi = SpeedEnforcementUiState.shared
    @ObservedObject private var trafficAlerts = PhoneTrafficEventAlerts.shared
    var onStopNavigation: () -> Void

    @State private var showStopConfirmation: Bool = false
    @State private var overlaySize: CGSize = UIScreen.main.bounds.size

    /// iPad'de size class yönü ayırt etmediği için görünüm boyutunu kullanır.
    private var isLandscape: Bool { overlaySize.width > overlaySize.height }

    private var manifestMaxWidth: CGFloat {
        LandscapeSheetLayout.width(isLandscape: isLandscape)
    }

    private var modalSheetMaxWidth: CGFloat {
        isLandscape ? 640 : .infinity
    }

    /// Manifest her zaman telefonda gösterilebilir (Android parity). CarPlay bağlıyken de aynı toggle.
    private var shouldShowManifest: Bool {
        sharedNavState.showManifestOnPhone || mapViewModel.isManifestVisible
    }


    /// Güzergah Rotası ekranındaki simülasyon aç/kapa butonu (yalnızca geliştirici modu).
    private var simulationToggleButton: some View {
        Button {
            // Navigasyon CarPlay'de yürüyorsa simülasyon orada çalışır.
            mapViewModel.toggleSimulation()
        } label: {
            Text(mapViewModel.isSimulationActive ? "Durdur" : "Simülasyon")
                .font(.system(size: 13, weight: .semibold))
                .foregroundColor(.white)
                .padding(.horizontal, 14)
                .padding(.vertical, 8)
                .background(mapViewModel.isSimulationActive ? Color.red : Color.blue)
                .clipShape(RoundedRectangle(cornerRadius: 12))
        }
        .padding(.top, 12)
        .padding(.leading, 4)
    }

    private var canRemoveStop: Bool {
        mapViewModel.navigationState == .navigating &&
            !mapViewModel.isCarMode &&
            mapViewModel.lastPendingIntermediateStopIndex != nil
    }

    private var isManifestLocked: Bool {
        sharedNavState.isNavigating && sharedNavState.navigationSource == "carplay"
    }

    var body: some View {
        GeometryReader { proxy in
            ZStack {
                if shouldShowManifest {
                    NavigationManifestView(
                        mapViewModel: mapViewModel,
                        onClose: {
                            withAnimation(.easeInOut(duration: 0.25)) {
                                mapViewModel.hideManifest()
                                sharedNavState.showManifestOnPhone = false
                            }
                        },
                        onStopNavigation: onStopNavigation,
                        availableHeight: proxy.size.height,
                        availableWidth: min(proxy.size.width, manifestMaxWidth)
                    )
                    .frame(maxWidth: manifestMaxWidth)
                    .overlay(alignment: .topLeading) {
                        // Geliştirici modunda simülasyon tetiği. CarPlay navigasyonunda
                        // telefon bu ekranı gösterdiği için buton buraya konuyor;
                        // navigasyon panelindeki buton o durumda görünmüyor.
                        if mapViewModel.developerModeEnabled &&
                            (!mapViewModel.developerVideoMode || !mapViewModel.isSimulationActive) {
                            simulationToggleButton
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .zIndex(100)
                } else {
                    VStack(spacing: 0) {
                        NavigationBannerView(
                            mapViewModel: mapViewModel,
                            sharedState: sharedNavState,
                            availableHeight: proxy.size.height,
                            availableWidth: proxy.size.width
                        )
                        // Taşan alt görünümler kapsayıcı genişliğini büyütmesin.
                        .frame(width: proxy.size.width, alignment: .leading)

                        Spacer()

                        VStack(spacing: 1) {
                            NavigationPanelView(
                                viewModel: mapViewModel,
                                sharedState: sharedNavState,
                                availableHeight: proxy.size.height,
                                availableWidth: proxy.size.width,
                                showStopConfirmation: $showStopConfirmation
                            )
                            .padding(.bottom, 16)

                            NavigationProgressLineView(
                                remainingMeters: mapViewModel.navRemainingDistanceMeters,
                                initialMeters: mapViewModel.navInitialDistanceMeters
                            )
                            .id(mapViewModel.navProgressEpoch)
                            .padding(.vertical, 1)
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 16)
                        .background(
                            GeometryReader { footerProxy in
                                Color.clear.preference(
                                    key: NavigationFooterTopPreferenceKey.self,
                                    value: isLandscape ? footerProxy.frame(in: .named("navigationOverlay")).minY : nil
                                )
                            }
                        )
                    }

                    if !sharedNavState.navigationGuidancePending,
                       isLandscape,
                       mapViewModel.currentRouteType != .pedestrian,
                       (SettingsManager.shared.speedLimitEnabled && mapViewModel.currentSpeedLimitKmh > 0) ||
                        enforcementUi.corridorHud != nil {
                        VStack(spacing: 0) {
                            HStack(spacing: 0) {
                                Spacer()
                                // Yatayda hız limitini (ve koridor göstergesini) sağ üstte göster.
                                SpeedLimitWithCorridor(
                                    speedLimitKmh: SettingsManager.shared.speedLimitEnabled
                                        ? mapViewModel.currentSpeedLimitKmh : 0,
                                    hud: enforcementUi.corridorHud
                                )
                                .mapCalloutAvoidArea("speed_limit_landscape")
                                .padding(.trailing, 8)
                            }
                            // Yatayda gizlenen durum çubuğunun payını ekle.
                            .padding(.top, 35)
                            Spacer()
                        }
                        .allowsHitTesting(false)
                    }
                }

                if showStopConfirmation {
                    Color.black.opacity(0.35)
                        .ignoresSafeArea()
                        .onTapGesture { showStopConfirmation = false }
                        .transition(.opacity)
                        .zIndex(199)

                    VStack {
                        Spacer()
                        RouteStopConfirmationSheet(
                            canRemoveStop: canRemoveStop,
                            onCancel: {
                                if canRemoveStop {
                                    mapViewModel.removeLastIntermediateStopDuringNavigation()
                                }
                                withAnimation(.easeInOut(duration: 0.2)) { showStopConfirmation = false }
                            },
                            onConfirm: {
                                withAnimation(.easeInOut(duration: 0.2)) {
                                    showStopConfirmation = false
                                }
                                withAnimation(.easeInOut(duration: 0.25)) {
                                    mapViewModel.stopNavigation()
                                }
                            }
                        )
                        .frame(maxWidth: modalSheetMaxWidth)
                    }
                    .ignoresSafeArea(edges: .bottom)
                    .transition(.move(edge: .bottom))
                    .zIndex(200)
                }

                if mapViewModel.isIncidentReportSheetPresented {
                    Color.black.opacity(0.35)
                        .ignoresSafeArea()
                        .onTapGesture { mapViewModel.dismissIncidentFlow() }
                        .transition(.opacity)
                        .zIndex(209)

                    VStack {
                        Spacer()
                        IncidentReportBottomSheet(
                            mapViewModel: mapViewModel,
                            onClose: { mapViewModel.dismissIncidentFlow() }
                        )
                        .frame(maxWidth: modalSheetMaxWidth)
                    }
                    .ignoresSafeArea(edges: .bottom)
                    .transition(.move(edge: .bottom))
                    .zIndex(210)
                }

                // Rotadaki trafik olayı: "Hâlâ var mı?" (SDK açar/kapatır). Durum Bildir ve
                // daha iyi rota teklifi açıkken onların altında kalmasın diye gizlenir.
                if let alert = trafficAlerts.current,
                   sharedNavState.betterRouteOffer == nil,
                   !mapViewModel.isIncidentReportSheetPresented {
                    VStack {
                        Spacer()
                        PhoneTrafficAlertCard(
                            content: alert,
                            onDismiss: { trafficAlerts.dismiss() },
                            onVote: { trafficAlerts.vote(stillThere: $0) }
                        )
                        .frame(maxWidth: modalSheetMaxWidth)
                    }
                    .transition(.move(edge: .bottom))
                    .zIndex(205)
                }

                if let offer = sharedNavState.betterRouteOffer {
                    VStack {
                        Spacer()
                        BetterRoutePromptView(
                            savingsSeconds: offer.savingsSeconds,
                            onAccept: {
                                mapViewModel.acceptBetterRoute()
                            },
                            onDismiss: {
                                mapViewModel.dismissBetterRoute()
                            }
                        )
                        .id(offer.id)
                    }
                    .transition(.move(edge: .bottom))
                    .zIndex(220)
                }

                if mapViewModel.routeNavSheet == .poiResults {
                    VStack {
                        Spacer()
                        RoutePoiResultsSheet(
                            mapViewModel: mapViewModel,
                            availableHeight: proxy.size.height,
                            isLandscape: isLandscape,
                            bottomInset: proxy.safeAreaInsets.bottom
                        )
                        .frame(maxWidth: modalSheetMaxWidth)
                    }
                    .transition(.move(edge: .bottom))
                    .zIndex(190)
                } else if mapViewModel.routeNavSheet == .stopConfirm {
                    if let pendingStop = mapViewModel.pendingRouteStop {
                        VStack {
                            Spacer()
                            RouteStopConfirmSheet(mapViewModel: mapViewModel, pendingStop: pendingStop)
                                .id(pendingStop.id)
                                .frame(maxWidth: modalSheetMaxWidth)
                        }
                        .transition(.move(edge: .bottom))
                        .zIndex(190)
                    } else {
                        Color.clear
                            .onAppear { mapViewModel.routeNavSheet = .none }
                    }
                }

                if mapViewModel.isRouteSearchPresented {
                    RouteSearchView(mapViewModel: mapViewModel)
                        .transition(.opacity)
                        .zIndex(300)
                }
            }
            .animation(.easeInOut(duration: 0.25), value: mapViewModel.isIncidentReportSheetPresented)
            .animation(.easeInOut(duration: 0.25), value: showStopConfirmation)
            .animation(.easeInOut(duration: 0.25), value: sharedNavState.betterRouteOffer != nil)
            .animation(.easeInOut(duration: 0.25), value: trafficAlerts.current?.id)
            .onChange(of: trafficAlerts.message) { message in
                guard let message else { return }
                trafficAlerts.message = nil
                withAnimation(.easeInOut(duration: 0.35)) {
                    mapViewModel.incidentSubmitToast = message
                }
            }
            .animation(.easeInOut(duration: 0.25), value: mapViewModel.routeNavSheet)
            .animation(.easeInOut(duration: 0.2), value: mapViewModel.isRouteSearchPresented)
            .coordinateSpace(name: "navigationOverlay")
            // Ekran yönü değişince takip merkezini ve yön mesafesini yenile.
            .onAppear {
                overlaySize = proxy.size
                mapViewModel.navigationIsLandscape = isLandscape
            }
            .onChange(of: proxy.size) { overlaySize = $0 }
            .onChange(of: isLandscape) { newValue in
                mapViewModel.navigationIsLandscape = newValue
                mapViewModel.refreshNavigationCameraGeometry()
            }
            .onPreferenceChange(NavigationFooterTopPreferenceKey.self) { footerTop in
                guard let footerTop = footerTop else { return }
                // Yatayda inset haritanın altına göre ölçülsün diye home indicator payı eklenir.
                let proxyIsLandscape = proxy.size.width > proxy.size.height
                let safeAreaBottom = proxyIsLandscape ? proxy.safeAreaInsets.bottom : 0
                let bottomInset = max(0, proxy.size.height + safeAreaBottom - footerTop)
                mapViewModel.updateNavigationViewportBottomInset(bottomInset)
            }
            .onAppear {
                if shouldShowManifest {
                    mapViewModel.resetNavigationViewportInsets()
                }
            }
            .onChange(of: shouldShowManifest) { isVisible in
                if isVisible {
                    mapViewModel.resetNavigationViewportInsets()
                }
            }
            .onDisappear {
                mapViewModel.resetNavigationViewportInsets()
            }
            .sheet(isPresented: $mapViewModel.isNavCategoriesSheetPresented) {
                categoriesSheetContent
            }
            .alert(
                poiAlertTitle(for: mapViewModel.poiNewRouteConfirmation),
                isPresented: poiAlertBinding,
                presenting: mapViewModel.poiNewRouteConfirmation
            ) { poi in
                Button("Hayır", role: .cancel) {
                    mapViewModel.poiNewRouteConfirmation = nil
                }
                Button("Evet") {
                    mapViewModel.startNewRouteFromPOI(poi)
                }
            } message: { poi in
                Text("\(poiName(for: poi)) adresine yeni bir rota oluşturulsun mu?")
            }
            .alert(
                String(localized: "Ara Durak: \(poiName(for: mapViewModel.poiStopConfirmation))", bundle: LanguageChangeHelper.bundle),
                isPresented: poiStopAlertBinding,
                presenting: mapViewModel.poiStopConfirmation
            ) { poi in
                Button("Hayır", role: .cancel) {
                    mapViewModel.poiStopConfirmation = nil
                }
                Button("Evet") {
                    mapViewModel.addMapPoiAsRouteStop(poi)
                }
            } message: { poi in
                Text("\(poiName(for: poi)) ara durak olarak eklensin mi?")
            }
        }
    }

    private var poiAlertBinding: Binding<Bool> {
        Binding(
            get: { mapViewModel.poiNewRouteConfirmation != nil },
            set: { newValue in
                if !newValue { mapViewModel.poiNewRouteConfirmation = nil }
            }
        )
    }

    private var poiStopAlertBinding: Binding<Bool> {
        Binding(
            get: { mapViewModel.poiStopConfirmation != nil },
            set: { newValue in
                if !newValue { mapViewModel.poiStopConfirmation = nil }
            }
        )
    }

    private func poiName(for result: SearchResult?) -> String {
        let poi = result?.poiadi?.trimmingCharacters(in: .whitespaces) ?? ""
        let fallback = result?.name.trimmingCharacters(in: .whitespaces) ?? ""
        let name = !poi.isEmpty ? poi : fallback
        return name.isEmpty ? String(localized: "Seçilen yer", bundle: LanguageChangeHelper.bundle) : name
    }

    private func poiAlertTitle(for result: SearchResult?) -> String {
        String(localized: "Yeni Rota: \(poiName(for: result))", bundle: LanguageChangeHelper.bundle)
    }

    @ViewBuilder
    private var categoriesSheetContent: some View {
        if #available(iOS 16.0, *) {
            NavFavoritesSheetView(
                mapViewModel: mapViewModel,
                onCategorySelected: { category in
                    handleCategorySelected(category)
                },
                onHistorySelected: { item in
                    handleHistorySelected(item)
                },
                onClose: {
                    mapViewModel.isNavCategoriesSheetPresented = false
                }
            )
            .presentationDetents([.fraction(0.55), .large])
            .presentationDragIndicator(.visible)
        } else {
            NavFavoritesSheetView(
                mapViewModel: mapViewModel,
                onCategorySelected: { category in
                    handleCategorySelected(category)
                },
                onHistorySelected: { item in
                    handleHistorySelected(item)
                },
                onClose: {
                    mapViewModel.isNavCategoriesSheetPresented = false
                }
            )
        }
    }

    private func handleCategorySelected(_ category: POICategory) {
        mapViewModel.isNavCategoriesSheetPresented = false
        // Sheet dismiss animasyonu bitince POI overlay temiz render edilsin diye kısa bir bekleme
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { [weak mapViewModel] in
            mapViewModel?.startPOICategorySearch(category)
        }
    }

    private func handleHistorySelected(_ item: SearchResult) {
        UISelectionFeedbackGenerator().selectionChanged()
        mapViewModel.isNavCategoriesSheetPresented = false
        mapViewModel.startNewRouteFromPOI(item)
    }
}

struct IncidentReportBottomSheet: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    var onClose: () -> Void

    @State private var dragOffset: CGFloat = 0

    var body: some View {
        VStack(spacing: 0) {
            Capsule()
                .fill(Color.gray.opacity(0.4))
                .frame(width: 32, height: 4)
                .padding(.top, 8)
                .padding(.bottom, 4)

            IncidentReportSheetView(
                viewModel: mapViewModel,
                onClose: onClose
            )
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
            .fill(AppColors.neutral50)
        )
        .offset(y: dragOffset)
        .simultaneousGesture(
            DragGesture()
                .onChanged { value in
                    dragOffset = max(0, value.translation.height)
                }
                .onEnded { value in
                    let shouldDismiss = value.translation.height > 100 ||
                                        value.predictedEndTranslation.height > 200
                    if shouldDismiss {
                        withAnimation(.easeInOut(duration: 0.25)) {
                            dragOffset = 0
                            onClose()
                        }
                    } else {
                        withAnimation(.easeInOut(duration: 0.25)) {
                            dragOffset = 0
                        }
                    }
                }
        )
    }
}

#Preview {
    ZStack {
        Color.gray.opacity(0.3)
        NavigationOverlayView(
            mapViewModel: PhoneMapViewModel(),
            sharedNavState: SharedNavigationState.shared,
            onStopNavigation: {}
        )
    }
}
