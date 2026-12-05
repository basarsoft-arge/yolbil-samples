//
//  MainMapView.swift
//  Yolbil Navigasyon
//
//  Main screen UI when not navigating (search, controls, POI)
//

import SwiftUI

struct MainMapView: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    @ObservedObject var favoritesViewModel: FavoritesViewModel

    @Binding var isFavoritesSheetPresented: Bool
    @Binding var isThemeSheetPresented: Bool
    @Binding var isSettingsSheetPresented: Bool
    var isLayersSheetPresented = false

    @State private var isPOICategorySheetPresented = false
    @State private var isPOISearching = false
    @State private var isInlinePOICategoryPresented = true
    @State private var isSearchPagePresented = false
    @State private var listPOIRouteConfirmation: SearchResult?

    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    private var isRegularWidth: Bool { horizontalSizeClass == .regular }

    private var isRoutePreviewVisible: Bool {
        mapViewModel.isRouteSheetPresented &&
        mapViewModel.selectedDestination != nil &&
        mapViewModel.navigationState != .navigating &&
        !isInitialRouteCalculating
    }

    private var isRouteCalculating: Bool {
        mapViewModel.isRouteSheetPresented &&
        mapViewModel.navigationState == .calculating
    }

    /// Sadece İLK rota hesaplama — recalculation (vehicle tab switch) hariç.
    /// Bu ayrım sayesinde tab değişince sheet flip olmuyor, mevcut route sheet üzerinde loading gösteriliyor.
    private var isInitialRouteCalculating: Bool {
        isRouteCalculating && mapViewModel.routeResult == nil
    }

    private var previewCameraKey: String {
        "\(Int(mapViewModel.routePreviewTopCardBottom))-\(Int(mapViewModel.routePreviewSheetHeight))-\(mapViewModel.routeResult == nil ? 0 : 1)"
    }

    /// İlk rota hesaplanırken arama sheet'i geri görünebilir.
    private var shouldShowPersistentSearchSheet: Bool {
        (!mapViewModel.isRouteSheetPresented || isInitialRouteCalculating) &&
        !mapViewModel.isPOIResultsSheetPresented &&
        mapViewModel.activeMeasureMode == .none &&
        // Favori seçici açıkken arama sheet'i gizlenir.
        mapViewModel.favoritePickingKind == nil &&
        mapViewModel.selectedLocation == nil
    }

    /// Konum sheet'i açıkken kamera yeniden kadrajlanır.
    private var locationFitKey: String? {
        guard let selection = mapViewModel.selectedLocation else { return nil }
        return "\(selection.id)-\(Int(mapViewModel.locationSheetHeight))"
    }

    private func persistentSheetHeight(for screenHeight: CGFloat) -> CGFloat {
        let compactHeight = min(max(screenHeight * 0.15, 110), 150)
        return compactHeight
    }

    /// Pencerenin klavyeden etkilenmeyen safe area degerleri.
    
    private var windowSafeAreaInsets: UIEdgeInsets {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first { $0.activationState == .foregroundActive && $0.session.role == .windowApplication }?
            .windows.first { $0.isKeyWindow }?
            .safeAreaInsets ?? .zero
    }

    /// Zoom (+/-) ve rota butonlarinin konumu sheet'lerden ve klavyeden bagimsizdir.

    private func controlButtonsBottomPadding(isLandscape: Bool) -> CGFloat {
        guard !isLandscape else { return 10 }

        let insets = windowSafeAreaInsets
        let screenHeight = UIScreen.main.bounds.height
        let contentHeight = screenHeight - insets.top - insets.bottom
        let buttonAnchorHeight = min(max(contentHeight * 0.23, 170), 225) + insets.bottom

        // Kucuk ekranlarda (alt safe area'si olmayan cihazlar, orn. iPhone 7)
        let minimumAboveSearchSheet = PersistentSearchSheetView.compactHeight(for: screenHeight)
            + Self.searchSheetClearance
            - insets.bottom

        return max(buttonAnchorHeight + 8, minimumAboveSearchSheet)
    }

    /// Butonlarin arama sheet'i ile arasinda birakilan bosluk.
    private static let searchSheetClearance: CGFloat = 8

    var body: some View {
        GeometryReader { proxy in
            let isLandscape = proxy.size.width > proxy.size.height
            let sheetMaxWidth = LandscapeSheetLayout.width(isLandscape: isLandscape)

            ZStack {
                // Panorama açıkken harita butonları gizlenir.
                HiddenWhileStreetViewOpen(session: mapViewModel.streetViewSession) {
                    VStack {
                        Spacer()
                        ControlButtonsView(
                            mapViewModel: mapViewModel,
                            onFavoritesTap: { isFavoritesSheetPresented = true },
                            onThemeTap: { isThemeSheetPresented = true },
                            onSettingsTap: { isSettingsSheetPresented = true },
                            onRouteTap: { mapViewModel.isSearchDetailFlowActive = true },
                            showSettingsButton: false,
                            showLeftButtons: !isRoutePreviewVisible && !isRouteCalculating,
                            // Rota on izlemede zoom/konum butonlari gizlenir; navigasyonda gorunur kalir.
                            showRightButtons: !isRoutePreviewVisible,
                            bottomPadding: controlButtonsBottomPadding(isLandscape: isLandscape)
                        )
                        .mapCalloutAvoidArea("map_controls")
                    }
                }
                .opacity(isLayersSheetPresented ? 0 : 1)
                .allowsHitTesting(!isLayersSheetPresented)
                .padding(.leading, max(0, windowSafeAreaInsets.left - proxy.frame(in: .global).minX))
                .padding(.trailing, max(0, proxy.frame(in: .global).maxX - (UIScreen.main.bounds.width - windowSafeAreaInsets.right)))
                .ignoresSafeArea(.keyboard, edges: .bottom)
            }
            // Street View açılıp kapanınca arama paneli görünürlüğü güncellenir.
            .overlay(alignment: .bottom) {
                HiddenWhileStreetViewOpen(session: mapViewModel.streetViewSession) {
                if shouldShowPersistentSearchSheet {
                    PersistentSearchSheetView(
                        mapViewModel: mapViewModel,
                        isShowingPOICategories: $isInlinePOICategoryPresented,
                        isPOISearching: $isPOISearching,
                        onPOICategoryTap: {
                            withAnimation(.spring()) {
                                isInlinePOICategoryPresented = true
                            }
                        },
                        onPOICategorySelected: { category in
                            searchPOICategory(category)
                        },
                        onActivateSearch: {
                            mapViewModel.startHomeSearch()
                            isSearchPagePresented = true
                        },
                        onFavoritesTap: { isFavoritesSheetPresented = true },
                        onThemeTap: { isThemeSheetPresented = true },
                        onSettingsTap: { isSettingsSheetPresented = true }
                    )
                    .mapCalloutAvoidArea("bottom_sheet_search")
                    .ignoresSafeArea(edges: .bottom)
                }
                }
            }
            .overlay(alignment: .topLeading) {
                if let mapView = mapViewModel.mapView,
                   mapViewModel.mapService.indoorTileDecoder != nil {
                    IndoorBuildingControls(mapView: mapView, mapService: mapViewModel.mapService)
                }
            }
            .overlay(alignment: .bottom) {
                if let summary = mapViewModel.measurementSummary,
                   mapViewModel.activeMeasureMode != .none {
                    measurementOverlay(summary: summary, bottomInset: proxy.safeAreaInsets.bottom)
                }
            }
            // Favorite picking card, shown while the user taps the map to choose home or work.
            .overlay(alignment: .bottom) {
                if let kind = mapViewModel.favoritePickingKind {
                    favoritePickingOverlay(
                        kind: kind,
                        bottomInset: proxy.safeAreaInsets.bottom,
                        screenHeight: proxy.size.height,
                        sheetMaxWidth: sheetMaxWidth
                    )
                    .frame(maxWidth: sheetMaxWidth)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            // Konum aksiyon sheet'i (Yol Tarifi / Başlat / Kaydet)
            .overlay(alignment: .bottom) {
                if let selection = mapViewModel.selectedLocation {
                    // Silinen ev/iş kaydı sheet'i kapatır.
                    if selection.savedPlaceKind.map({ mapViewModel.savedPlaceFavorite(for: $0) != nil }) ?? true {
                        LocationActionsSheetView(
                            viewModel: mapViewModel,
                            selection: selection,
                            onClose: { mapViewModel.closeLocationSheet() }
                        )
                        .frame(maxWidth: sheetMaxWidth)
                        .id(selection.id)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                    } else {
                        Color.clear
                            .frame(height: 0)
                            .onAppear { mapViewModel.closeLocationSheet() }
                    }
                }
            }
            // POI search overlay
            .overlay(alignment: .bottom) {
                if mapViewModel.isPOIResultsSheetPresented,
                   mapViewModel.selectedLocation == nil,
                   let category = mapViewModel.selectedPOICategory {
                    POISearchResultsView(
                        category: category,
                        results: mapViewModel.poiSearchResults,
                        isPresented: $mapViewModel.isPOIResultsSheetPresented,
                        onNavigate: { result in
                            listPOIRouteConfirmation = result
                        },
                        onDismiss: {
                            mapViewModel.clearPOIMarkers()
                        },
                        selectedFilter: mapViewModel.poiFilter,
                        isFiltering: mapViewModel.isPOICategorySearching,
                        onFilter: category == .nightPharmacy ? nil : { filter in
                            mapViewModel.startPOICategorySearch(category, filter: filter, refreshResults: true)
                        },
                        onSelect: { result in
                            mapViewModel.selectPOI(result)
                        }
                    )
                    .frame(maxWidth: LandscapeSheetLayout.width(isLandscape: isLandscape, isSearchSheet: true))
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .ignoresSafeArea(edges: .bottom)
                    .alert(
                        poiAlertTitle(for: listPOIRouteConfirmation),
                        isPresented: Binding(
                            get: { listPOIRouteConfirmation != nil },
                            set: { if !$0 { listPOIRouteConfirmation = nil } }
                        ),
                        presenting: listPOIRouteConfirmation
                    ) { poi in
                        Button("Hayır", role: .cancel) {}
                        Button("Evet") {
                            navigateToPOI(poi)
                        }
                    } message: { poi in
                        Text("\(poiName(for: poi)) adresine yeni bir rota oluşturulsun mu?")
                    }
                }
            }
            .overlay(alignment: .top) {
                if isRoutePreviewVisible, !isLandscape, mapViewModel.selectedLocation == nil {
                    RoutePreviewTopCard(viewModel: mapViewModel) { bottom in
                        guard bottom > 0, mapViewModel.routePreviewTopCardBottom != bottom else { return }
                        mapViewModel.routePreviewTopCardBottom = bottom
                    }
                    .mapCalloutAvoidArea("route_preview_top_card")
                    .transition(.move(edge: .top).combined(with: .opacity))
                }
            }
            // Route planner overlay
            .overlay(alignment: .bottom) {
                VStack(spacing: 12) {
                    // Konum sheet'i açıkken önizleme sheet'i gizlenir.
                    if isRoutePreviewVisible,
                       mapViewModel.selectedLocation == nil,
                       let destination = mapViewModel.selectedDestination {
                        RoutePlannerSheetView(
                            viewModel: mapViewModel,
                            destination: destination,
                            isLandscape: isLandscape
                        )
                        .frame(maxWidth: sheetMaxWidth)
                        // Sayfa haritanın üstünde kayar; radar/koridor kartı ondan uzak durur.
                        .mapCalloutAvoidArea("bottom_sheet")
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                    }
                }
            }
            // Search Detail (Arama Detayı) — Custom bottom sheet
            .overlay {
                if mapViewModel.isSearchDetailFlowActive {
                    Color.black.opacity(0.35)
                        .ignoresSafeArea()
                        .onTapGesture { mapViewModel.endSearchDetailFlow() }
                        .transition(.opacity)
                        .zIndex(299)

                    VStack {
                        Spacer()
                        SearchDetailBottomSheet(
                            mapViewModel: mapViewModel,
                            isLandscape: isLandscape,
                            onClose: { mapViewModel.endSearchDetailFlow() },
                            onCategorySelected: { category in
                                mapViewModel.endSearchDetailFlow()
                                searchPOICategory(category)
                            }
                        )
                        .frame(maxWidth: sheetMaxWidth)
                    }
                    .ignoresSafeArea(.container, edges: .bottom)
                    .transition(.move(edge: .bottom))
                    .zIndex(300)
                }
            }
            .animation(.easeInOut(duration: 0.25), value: mapViewModel.isSearchDetailFlowActive)
            .animation(.easeInOut(duration: 0.25), value: isInitialRouteCalculating)
            .animation(.easeInOut(duration: 0.25), value: mapViewModel.selectedLocation?.id)
            .onChange(of: locationFitKey) { key in
                guard key != nil else { return }
                // Açılış animasyonundan sonra son yüksekliğe göre kadrajla.
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) {
                    guard locationFitKey == key else { return }
                    mapViewModel.fitLocationSelectionOnMap(topInset: windowSafeAreaInsets.top)
                }
            }
            .onChange(of: previewCameraKey) { _ in
                guard isRoutePreviewVisible, !isRouteCalculating else { return }
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) {
                    mapViewModel.refreshRoutePreviewCamera()
                }
            }
            // POI loading overlay
            .overlay {
                if isPOISearching {
                    LoadingOverlay(message: "Aranıyor...")
                }
            }
            .fullScreenCover(isPresented: $isSearchPagePresented) {
                SearchPageView(mapViewModel: mapViewModel)
            }
            // Picking needs the map, so the search page closes in one step instead of the
            // favorites sheet and the page sliding away one after the other.
            .onChange(of: mapViewModel.favoritePickingKind) { kind in
                guard kind != nil else { return }
                isSearchPagePresented = false
                mapViewModel.isStopSearchPresented = false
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
            // Durak araması MainMapView seviyesinde sunulmalı (sheet içinden sunulunca liste boş dönüyor).
            .background(
                EmptyView()
                    .fullScreenCover(isPresented: $mapViewModel.isStopSearchPresented) {
                        SearchPageView(mapViewModel: mapViewModel)
                    }
            )
        }
        
        .ignoresSafeArea(.keyboard, edges: .bottom)
    }


    // MARK: - POI Marker New Route Confirmation

    private var poiAlertBinding: Binding<Bool> {
        Binding(
            get: { mapViewModel.poiNewRouteConfirmation != nil },
            set: { newValue in
                if !newValue { mapViewModel.poiNewRouteConfirmation = nil }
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

    // MARK: - POI Category Search Helpers

    private func searchPOICategory(_ category: POICategory) {
        // Clear any previous results and markers immediately when starting a new category search
        mapViewModel.clearPOIMarkers()

        isPOISearching = true
        isPOICategorySheetPresented = false
        isInlinePOICategoryPresented = true

        guard let currentLocation = mapViewModel.currentLocation else {
            isPOISearching = false
            mapViewModel.errorMessage = String(localized: "Konum alınamadığı için POI araması yapılamadı.", bundle: LanguageChangeHelper.bundle)
            return
        }

        // Android: rota yokken önce 13. zoom seviyesine in, arama alanını oradan üret.
        mapViewModel.prepareViewportForPOICategorySearch()

        let searchService = SearchService()
        // Use the new API method that supports catId
        searchService.fetchPoiResults(
            catId: category.catId,
            query: category.rawValue,
            near: currentLocation,
            viewportWkt: mapViewModel.buildSearchViewportWkt(),
            routeWkt: mapViewModel.buildActiveRouteWkt()
        ) { result in
            DispatchQueue.main.async {
                isPOISearching = false

                switch result {
                case .success(let results):
                    mapViewModel.poiSearchResults = results.sorted { ($0.distance ?? .infinity) < ($1.distance ?? .infinity) }
                    mapViewModel.selectedPOICategory = category

                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) {
                        mapViewModel.isPOIResultsSheetPresented = true
                        mapViewModel.showPOIMarkers(results)
                    }

                case .failure(let error):
                    print("MainMapView: POI search error: \(error.localizedDescription)")
                    mapViewModel.poiSearchResults = []
                    mapViewModel.errorMessage = error.localizedDescription
                }
            }
        }
    }

    private func navigateToPOI(_ result: SearchResult) {
        mapViewModel.clearPOIMarkers()
        mapViewModel.selectPOI(result)
    }

    /// Yol Bil V2 "Ölçüm Detayı" alt paneli (Figma node 1056-13658).
    /// Confirmation sheet for the map-based home/work picker. Matches the Android
    /// BottomSheetSelectFavoriteHandler layout: centred title, grey address line and a 60% wide
    /// primary button, sized to a fifth of the screen.
    private func favoritePickingOverlay(kind: FavoriteStorageKind, bottomInset: CGFloat, screenHeight: CGFloat, sheetMaxWidth: CGFloat) -> some View {
        VStack(spacing: 0) {
            Spacer(minLength: 4)

            Text("Yer seçmek için haritada dokunun")
                .font(.system(size: 18, weight: .bold))
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity)

            Spacer(minLength: 6)

            Text(favoritePickingAddressText)
                .font(.system(size: 16))
                .foregroundColor(.gray)
                .multilineTextAlignment(.center)
                .lineLimit(2)
                .frame(maxWidth: .infinity)

            Spacer(minLength: 8)

            Button {
                mapViewModel.saveFavoritePicking()
            } label: {
                Text("Tamam")
                    .font(.system(size: 16, weight: .bold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 12)
            }
            .frame(width: min(UIScreen.main.bounds.width, sheetMaxWidth) * 0.6)
            .background(Color(red: 0.0, green: 0.50, blue: 0.79))
            .foregroundColor(.white)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .opacity(mapViewModel.favoritePickingResult == nil ? 0.5 : 1)
            .disabled(mapViewModel.favoritePickingResult == nil)

            Spacer(minLength: 16)
        }
        .frame(maxWidth: .infinity)
        .frame(height: max(screenHeight / 5, 150))
        .padding(.horizontal, 16)
        // Sits flush on the bottom edge like the Android bottom sheet, so no map shows beneath it.
        // The extra padding keeps the button clear of the home indicator.
        .padding(.bottom, bottomInset)
        .background(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(Color(.systemBackground))
                // Pushes the rounded bottom off-screen, leaving only the top corners visible.
                .padding(.bottom, -40)
        )
        .shadow(color: .black.opacity(0.15), radius: 10, x: 0, y: 4)
        // Android leaves the sheet with the system back gesture; iOS has no equivalent here,
        // so the picker keeps an explicit close control.
        .overlay(alignment: .topTrailing) {
            Button {
                mapViewModel.cancelFavoritePicking()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(.secondary)
                    .padding(8)
                    .background(Color(.secondarySystemBackground))
                    .clipShape(Circle())
            }
            .padding(12)
        }
        .ignoresSafeArea(edges: .bottom)
    }

    /// Mirrors Android, which shows "Konumum" until a point has been resolved.
    private var favoritePickingAddressText: String {
        if mapViewModel.favoritePickingIsResolving {
            return String(localized: "Adres alınıyor…", bundle: LanguageChangeHelper.bundle)
        }
        if let result = mapViewModel.favoritePickingResult {
            let address = result.address ?? ""
            if !address.isEmpty { return address }
            if !result.name.isEmpty { return result.name }
            return String(localized: "Seçilen konum", bundle: LanguageChangeHelper.bundle)
        }
        return String(localized: "Konumum", bundle: LanguageChangeHelper.bundle)
    }

    private func measurementOverlay(summary: MeasurementSummary, bottomInset: CGFloat) -> some View {
        VStack(spacing: 0) {
            Capsule()
                .fill(AppColors.neutral900)
                .frame(width: 36, height: 4)
                .padding(.top, 10)
                .padding(.bottom, 12)

            HStack(alignment: .center) {
                Text(summary.title)
                    .font(.system(size: 18, weight: .medium))
                    .foregroundColor(AppColors.neutral900)
                    .frame(maxWidth: .infinity, alignment: .leading)

                Button(action: {
                    mapViewModel.clearMeasurements()
                }) {
                    Image(systemName: "xmark")
                        .font(.system(size: 17, weight: .medium))
                        .foregroundColor(AppColors.red500)
                        .frame(width: 44, height: 44)
                        .background(Circle().fill(AppColors.red500.opacity(0.12)))
                }
                .accessibilityLabel("Ölçümü kapat")
            }
            .padding(.horizontal, 16)
            .padding(.bottom, 12)

            Rectangle()
                .fill(AppColors.neutral200)
                .frame(height: 1)
                .padding(.horizontal, 16)

            HStack(spacing: 12) {
                measurementStat(label: summary.primaryLabel, value: summary.primaryValue)
                measurementStat(label: summary.secondaryLabel, value: summary.secondaryValue)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 16)

            HStack(spacing: 24) {
                Button(action: {
                    mapViewModel.clearMeasurements()
                }) {
                    HStack(spacing: 8) {
                        Image(systemName: "xmark")
                            .font(.system(size: 17, weight: .semibold))
                        Text("Kapat")
                            .font(.system(size: 16, weight: .medium))
                    }
                    .foregroundColor(AppColors.red500)
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .background(Capsule().fill(AppColors.neutral50))
                    .overlay(Capsule().stroke(AppColors.red500, lineWidth: 1))
                }

                Button(action: {
                    mapViewModel.undoMeasurement()
                }) {
                    HStack(spacing: 8) {
                        Image(systemName: "arrow.left")
                            .font(.system(size: 17, weight: .semibold))
                        Text("Geri Al")
                            .font(.system(size: 16, weight: .medium))
                    }
                    .foregroundColor(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .background(Capsule().fill(AppColors.primary500))
                }
            }
            .padding(.horizontal, 16)
            .padding(.bottom, max(20, bottomInset + 8))
        }
        .frame(maxWidth: .infinity)
        .background(
            UnevenRoundedRectangleShape(topLeft: 16, topRight: 16)
                .fill(AppColors.neutral50)
                .shadow(color: .black.opacity(0.10), radius: 12, x: 0, y: -2)
                .ignoresSafeArea(edges: .bottom)
        )
    }

    private func measurementStat(label: String, value: String) -> some View {
        (Text("\(label) : ").foregroundColor(AppColors.neutral600)
            + Text(value).foregroundColor(AppColors.neutral900))
            .font(.system(size: 15))
            .lineLimit(1)
            .minimumScaleFactor(0.8)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// MARK: - Loading Overlay

struct LoadingOverlay: View {
    let message: LocalizedStringKey

    var body: some View {
        ZStack {
            Color.black.opacity(0.66)
                .edgesIgnoringSafeArea(.all)
                .contentShape(Rectangle())
                .onTapGesture {}

            VStack(spacing: 16) {
                LottieLoopView(name: "loading_animation")
                    .frame(width: 80, height: 80)

                Text(message)
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundColor(.white)
            }
        }
        .transition(.opacity)
        .zIndex(100)
    }
}

struct SearchDetailBottomSheet: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    var isLandscape: Bool = false
    var onClose: () -> Void
    var onCategorySelected: (POICategory) -> Void

    @State private var isCategoriesExpanded: Bool = false

    private var maxHeight: CGFloat {
        let base = UIScreen.main.bounds.height
        if isLandscape { return base }
        if mapViewModel.isFromToFieldFocused || mapViewModel.isFromToSuggestionListVisible {
            return base * 0.92
        }
        return isCategoriesExpanded ? base * 0.88 : base * 0.55
    }

    var body: some View {
        VStack(spacing: 0) {
            Capsule()
                .fill(Color.gray.opacity(0.4))
                .frame(width: 32, height: 4)
                .padding(.vertical, 8)

            SearchDetailSheetView(
                viewModel: mapViewModel,
                isLandscape: isLandscape,
                onClose: onClose,
                onCategorySelected: onCategorySelected,
                onCategoriesExpandedChanged: { expanded in
                    withAnimation(.spring(response: 0.4, dampingFraction: 0.85)) {
                        isCategoriesExpanded = expanded
                    }
                }
            )
            .frame(maxHeight: maxHeight)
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
        .animation(.spring(response: 0.4, dampingFraction: 0.85), value: isCategoriesExpanded)
    }
}

struct POISearchOverlay: View {
    let categoryName: String
    let accentColor: Color
    let iconName: String

    var body: some View {
        ZStack {
            Color.black.opacity(0.5)
                .edgesIgnoringSafeArea(.all)
                .contentShape(Rectangle())

            VStack(spacing: 20) {
                ZStack {
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .fill(accentColor.opacity(0.12))
                        .frame(width: 64, height: 64)

                    CategoryIconView(iconName: iconName, size: 28)
                        .foregroundColor(accentColor)
                }

                VStack(spacing: 6) {
                    Text(categoryName)
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundColor(.primary)

                    Text("Rota üstünde uygun yerler aranıyor")
                        .font(.system(size: 13, weight: .regular))
                        .foregroundColor(.secondary)
                        .multilineTextAlignment(.center)
                }

                ProgressView()
                    .progressViewStyle(CircularProgressViewStyle(tint: accentColor))
                    .scaleEffect(1.05)
                    .padding(.top, 2)
            }
            .padding(.horizontal, 28)
            .padding(.vertical, 26)
            .frame(maxWidth: 300)
            .background(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .fill(Color(UIColor.systemBackground))
                    .shadow(color: .black.opacity(0.18), radius: 24, x: 0, y: 10)
            )
        }
        .transition(.opacity)
        .zIndex(120)
    }
}

#Preview {
    MainMapView(
        mapViewModel: PhoneMapViewModel(),
        favoritesViewModel: FavoritesViewModel(),
        isFavoritesSheetPresented: .constant(false),
        isThemeSheetPresented: .constant(false),
        isSettingsSheetPresented: .constant(false)
    )
}
