//
//  RoutePlannerSheetView.swift
//  Yolbil Navigasyon
//
//  Android `BottomSheetNavigationPreview` + `SheetWrapper` karşılığı.
//

import SwiftUI
import CoreLocation

struct RoutePlannerSheetView: View {
    @ObservedObject var viewModel: PhoneMapViewModel
    let destination: CLLocationCoordinate2D
    var isLandscape: Bool = false

    @State private var isRouteOptionsPresented = false
    @State private var isFavorited = false

    private let searchService = SearchService()

    // Orijinal ayar değerlerini sakla (değişiklik kontrolü için)
    @State private var originalAvoidHighways = false
    @State private var originalAvoidTolls = false
    @State private var originalAvoidPrivateRoads = false
    @State private var originalUseFerry = true
    @State private var originalCrossings: [Bool] = []

    private var isCompactPhone: Bool { !isLandscape && UIScreen.main.bounds.height < 700 }

    var body: some View {
        VStack(spacing: 0) {
            dragHandle
            header

            if isLandscape {
                landscapeContent
            } else {
                CompactNavigationSummary
            }
        }
        .background(
            AppColors.neutral50
                .cornerRadius(20, corners: [.topLeft, .topRight])
                .ignoresSafeArea(edges: .bottom)
        )
        .shadow(color: .black.opacity(0.12), radius: 10, x: 0, y: -6)
        .background(
            GeometryReader { proxy in
                Color.clear.preference(
                    key: RoutePreviewSheetHeightKey.self,
                    value: proxy.size.height
                )
            }
        )
        .onPreferenceChange(RoutePreviewSheetHeightKey.self) { height in
            guard height > 0, viewModel.routePreviewSheetHeight != height else { return }
            viewModel.routePreviewSheetHeight = height
        }
        .onAppear {
            if viewModel.routeResult == nil,
               viewModel.navigationState != .calculating,
               viewModel.shouldAutoCalculateRouteOnAppear() {
                viewModel.calculatePlannedRoute()
            }
            refreshFavoriteState()
        }
        .onChange(of: viewModel.selectedDestination?.latitude) { _ in refreshFavoriteState() }
        .onChange(of: viewModel.selectedDestination?.longitude) { _ in refreshFavoriteState() }
        .sheet(isPresented: $isRouteOptionsPresented, onDismiss: {
            recalculateRouteIfOptionsChanged()
        }) {
            RouteOptionsSheet()
        }
    }

    private var dragHandle: some View {
        RoundedRectangle(cornerRadius: 3)
            .fill(AppColors.neutral300)
            .frame(width: 42, height: 5)
            .padding(.top, 8)
            .padding(.bottom, 2)
    }

    private var header: some View {
        HStack(spacing: 0) {
            Text(vehicleTitle)
                .font(.system(size: 17, weight: .bold))
                .foregroundColor(AppColors.neutral800)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)

            Button {
                saveOriginalSettings()
                isRouteOptionsPresented = true
            } label: {
                Image(systemName: "slider.horizontal.3")
                    .font(.system(size: 18, weight: .medium))
                    .foregroundColor(AppColors.neutral800)
                    .frame(width: 40, height: 40)
            }
            .buttonStyle(.plain)

            Button {
                withAnimation(.easeInOut(duration: 0.25)) {
                    viewModel.closeRouteSheet()
                }
            } label: {
                Image("ic_close")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 32, height: 32)
                    .frame(width: 40, height: 40)
            }
            .buttonStyle(.plain)
        }
        .padding(.top, 4)
        .padding(.leading, 16)
        .padding(.trailing, 8)
    }

    private var vehicleTitle: String {
        switch viewModel.currentRouteType {
        case .truck: return String(localized: "Kamyon", bundle: LanguageChangeHelper.bundle)
        case .pedestrian: return String(localized: "Yaya", bundle: LanguageChangeHelper.bundle)
        case .car: return String(localized: "Araba", bundle: LanguageChangeHelper.bundle)
        }
    }

    private var CompactNavigationSummary: some View {
        VStack(spacing: 0) {
            vehicleTabs
            summaryRow

            // Seçili alternatifin koridoru ve radarları; yukarıdaki düğmeyle açılır.
            RouteEnforcementSummaryCard()
                .padding(.horizontal, 16)
                .padding(.bottom, isCompactPhone ? 4 : 8)

            Rectangle()
                .fill(AppColors.neutral300)
                .frame(height: 1)
                .padding(.horizontal, 16)

            actionChipsRow
        }
        .padding(.bottom, 4)
    }

    private var vehicleTabs: some View {
        HStack(spacing: 0) {
            ForEach(RouteRequest.RouteType.allCases, id: \.self) { type in
                let selected = viewModel.currentRouteType == type
                VStack(spacing: 0) {
                    HStack(spacing: 0) {
                        Image(type.assetIcon)
                            .renderingMode(.template)
                            .resizable()
                            .scaledToFit()
                            .frame(width: 17, height: 17)
                            .foregroundColor(selected ? AppColors.primary500 : AppColors.neutral600)

                        if selected {
                            Spacer().frame(width: 6)
                            Text(totalTimeText)
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(trafficColor ?? AppColors.controlAccent)
                                .lineLimit(1)
                        }
                    }
                    .frame(height: isCompactPhone ? 28 : 34)

                    Rectangle()
                        .fill(selected ? AppColors.primary500 : AppColors.neutral300)
                        .frame(height: selected ? 3 : 1)
                }
                .padding(.top, 2)
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
                .onTapGesture {
                    guard viewModel.currentRouteType != type else { return }
                    viewModel.currentRouteType = type
                    viewModel.onRouteTypeChanged()
                }
            }
        }
        .padding(.horizontal, 16)
    }

    private var summaryRow: some View {
        HStack(alignment: .center) {
            // Süre trafik renginde, mesafe nötr (Android ile aynı).
            (Text(totalTimeText).foregroundColor(trafficColor ?? AppColors.neutral900)
                + Text(" (\(totalDistanceText))").foregroundColor(AppColors.neutral900))
                .font(.system(size: isCompactPhone ? 16 : 18, weight: .semibold))
                .lineLimit(1)
                .minimumScaleFactor(0.8)

            Spacer(minLength: 8)

            VStack(alignment: .trailing, spacing: 3) {
                Text("Tahmini Varış")
                    .font(.system(size: 9))
                    .foregroundColor(AppColors.neutral500)
                    .lineLimit(1)
                Text(arrivalTimeText)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundColor(AppColors.neutral800)
                    .lineLimit(1)
                routePriceLabel
                // Aşağıdaki koridor/radar ayrıntılarını açar; rotada denetim yoksa görünmez.
                RouteEnforcementToggle()
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, isCompactPhone ? 4 : 8)
    }

    @ViewBuilder
    private var routePriceLabel: some View {
        if let priceText = routePriceText {
            HStack(spacing: 4) {
                Image(systemName: "turkishlirasign.circle")
                Text(priceText)
            }
            .font(.system(size: isCompactPhone ? 11 : 13, weight: .medium))
            .foregroundColor(Color(red: 213 / 255, green: 132 / 255, blue: 14 / 255))
            .lineLimit(1)
            .padding(.top, 4)
        }
    }

    private var actionChipsRow: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Spacer().frame(width: 8)

                compactRouteAction(
                    text: hasRoute ? "Başla" : "Yol Tarifi",
                    icon: hasRoute ? "subtract" : "route",
                    primary: true,
                    enabled: !hasRoute || canStartNavigation
                ) {
                    if hasRoute {
                        viewModel.startNavigationFromPlanner()
                    } else {
                        viewModel.calculatePlannedRoute()
                    }
                }

                compactRouteAction(
                    text: "Durak Ekle",
                    icon: "ic_plus",
                    enabled: viewModel.canAddMoreStops
                ) {
                    viewModel.beginAddingStop()
                }

                compactRouteAction(
                    text: isFavorited ? "Eklendi" : "Favorilere Ekle",
                    icon: isFavorited ? "bookmark_filled" : "bookmark"
                ) {
                    toggleFavorite()
                }

                Spacer().frame(width: 8)
            }
        }
        .padding(.top, isCompactPhone ? 4 : 10)
        .padding(.bottom, 2)
    }

    private func compactRouteAction(text: LocalizedStringKey,
                                    icon: String,
                                    primary: Bool = false,
                                    enabled: Bool = true,
                                    action: @escaping () -> Void) -> some View {
        let background = primary ? AppColors.primary500 : AppColors.primary500.opacity(0.12)
        let content = primary ? Color.white : AppColors.primary500

        return Button(action: action) {
            HStack(spacing: 6) {
                Image(icon)
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 16, height: 16)
                Text(text)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(1)
            }
            .foregroundColor(content.opacity(enabled ? 1 : 0.45))
            .padding(.horizontal, 12)
            .frame(height: isCompactPhone ? 34 : 38)
            .background(background.opacity(enabled ? 1 : 0.45))
            .clipShape(RoundedRectangle(cornerRadius: 20))
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
    }

    private var landscapeContent: some View {
        ScrollView {
            VStack(spacing: 0) {
                RouteLocationsContent(
                    viewModel: viewModel,
                    isCompact: false,
                    isCompactPhone: false
                )

                Spacer().frame(height: 16)

                actionButtonRow

                Spacer().frame(height: 16)

                routeSummaryCard

                RouteEnforcementSummaryCard()
                    .padding(.top, 8)

                Spacer().frame(height: 16)

                favoriteAndStartRow

                Spacer().frame(height: 4)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
        }
        .frame(maxHeight: 320)
    }

    private var actionButtonRow: some View {
        HStack(spacing: 8) {
            HStack(spacing: 8) {
                ForEach(RouteRequest.RouteType.allCases, id: \.self) { type in
                    let selected = viewModel.currentRouteType == type
                    Button {
                        guard viewModel.currentRouteType != type else { return }
                        viewModel.currentRouteType = type
                        viewModel.onRouteTypeChanged()
                    } label: {
                        HStack(spacing: 0) {
                            Image(systemName: type.icon)
                                .font(.system(size: 18))
                            if selected {
                                Spacer().frame(width: 6)
                                Text(totalTimeText)
                                    .font(.system(size: 13, weight: .semibold))
                            }
                        }
                        .foregroundColor(selected ? .white : AppColors.neutral600)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .background(selected ? AppColors.primary500 : AppColors.neutral100)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    }
                    .buttonStyle(.plain)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            Button {
                viewModel.beginAddingStop()
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "plus")
                        .font(.system(size: 14, weight: .semibold))
                    Text("Durak Ekle")
                        .font(.system(size: 13, weight: .semibold))
                }
                .foregroundColor(viewModel.canAddMoreStops ? AppColors.controlAccent : AppColors.neutral400)
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(AppColors.primary500.opacity(0.1))
                .clipShape(RoundedRectangle(cornerRadius: 12))
            }
            .buttonStyle(.plain)
            .disabled(!viewModel.canAddMoreStops)
        }
    }

    private var routeSummaryCard: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 0) {
                Text(totalDistanceText)
                    .font(.system(size: 20, weight: .bold))
                    .foregroundColor(AppColors.neutral900)
                Text(totalTimeText)
                    .font(.system(size: 14, weight: .medium))
                    .foregroundColor(trafficColor ?? AppColors.controlAccent)



                if viewModel.currentRouteType != .pedestrian, let fuelText = fuelConsumptionText {
                    HStack(spacing: 4) {
                        Image(systemName: "fuelpump.fill")
                            .font(.system(size: 12))
                            .foregroundColor(AppColors.controlAccent)
                        Text(fuelText)
                            .font(.system(size: 13, weight: .medium))
                            .foregroundColor(AppColors.controlAccent)
                    }
                    .padding(.top, 4)
                }
            }

            Spacer(minLength: 8)

            VStack(alignment: .trailing, spacing: 0) {
                Text("Tahmini Varış")
                    .font(.system(size: 12))
                    .foregroundColor(AppColors.neutral500)
                Text(arrivalTimeText)
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundColor(AppColors.neutral800)

                routePriceLabel
                RouteEnforcementToggle()


            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
        .background(
            RoundedRectangle(cornerRadius: 16)
                .fill(AppColors.primary500.opacity(0.05))
                .overlay(
                    RoundedRectangle(cornerRadius: 16)
                        .stroke(AppColors.neutral300, lineWidth: 1)
                )
        )
    }

    private var favoriteAndStartRow: some View {
        HStack(spacing: 12) {
            Button {
                toggleFavorite()
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: isFavorited ? "bookmark.fill" : "bookmark")
                        .font(.system(size: 18))
                    Text(isFavorited ? "Eklendi" : "Favorilere Ekle")
                        .font(.system(size: 14, weight: .semibold))
                        .lineLimit(1)
                }
                .foregroundColor(isFavorited ? AppColors.primary500 : AppColors.neutral700)
                .frame(maxWidth: .infinity)
                .frame(height: 52)
                .background(isFavorited ? AppColors.primary500.opacity(0.15) : AppColors.neutral200)
                .clipShape(RoundedRectangle(cornerRadius: 14))
            }
            .buttonStyle(.plain)
            .frame(maxWidth: .infinity)

            Button {
                if hasRoute {
                    viewModel.startNavigationFromPlanner()
                } else {
                    viewModel.calculatePlannedRoute()
                }
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: hasRoute ? "location.north.fill" : "arrow.triangle.turn.up.right.diamond.fill")
                        .font(.system(size: 18))
                    Text(hasRoute ? "Başla" : "Yol Tarifi")
                        .font(.system(size: 16, weight: .bold))
                }
                .foregroundColor(.white)
                .frame(maxWidth: .infinity)
                .frame(height: 52)
                .background(AppColors.primary500.opacity(hasRoute && !canStartNavigation ? 0.45 : 1.0))
                .clipShape(RoundedRectangle(cornerRadius: 14))
            }
            .buttonStyle(.plain)
            .disabled(hasRoute && !canStartNavigation)
        }
    }

    private var hasRoute: Bool { viewModel.isRouteDisplayed }

    private var canStartNavigation: Bool {
        let destinationText = viewModel.destinationDisplayName
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return destinationText.caseInsensitiveCompare(String(localized: "Konumum", bundle: LanguageChangeHelper.bundle)) != .orderedSame
    }

    /// Rota trafik seviyesinin rengi; bilinmiyorsa nil (mevcut renk kalır).
    private var trafficColor: Color? {
        viewModel.routeTrafficLevel.color
    }

    private var totalTimeText: String {
        viewModel.totalTimeText.isEmpty ? "-" : viewModel.totalTimeText
    }

    private var totalDistanceText: String {
        viewModel.totalDistanceText.isEmpty ? "-" : viewModel.totalDistanceText
    }

    private var arrivalTimeText: String {
        viewModel.arrivalTimeText.isEmpty ? "-" : viewModel.arrivalTimeText
    }

    private var fuelConsumptionText: String? {
        let amount = viewModel.totalFuelConsumptionText
        guard !amount.isEmpty else { return nil }
        let type = viewModel.fuelTypeText
        return type.isEmpty ? amount : "\(amount) (\(type))"
    }

    private var routePriceText: String? {
        guard viewModel.isRoutePriceEnabled, !viewModel.routePriceText.isEmpty else { return nil }
        return viewModel.routePriceText
    }

    private func refreshFavoriteState() {
        guard let candidate = currentFavoriteCandidate else {
            isFavorited = false
            return
        }
        isFavorited = searchService.containsFavorite(candidate, kind: .home) ||
            searchService.containsFavorite(candidate, kind: .work) ||
            searchService.containsFavorite(candidate, kind: .regular)
    }

    private func toggleFavorite() {
        guard let candidate = currentFavoriteCandidate else { return }
        if isFavorited {
            searchService.removeFavorite(candidate, kind: .home)
            searchService.removeFavorite(candidate, kind: .work)
            searchService.removeFavorite(candidate, kind: .regular)
            isFavorited = false
        } else {
            viewModel.saveCurrentDestinationAsFavorite(kind: .regular)
            isFavorited = true
        }
    }

    private var currentFavoriteCandidate: SearchResult? {
        let coordinate = viewModel.selectedDestination ?? viewModel.routeResult?.geometry.last ?? destination

        if let poi = viewModel.selectedPOI {
            return SearchResult(
                name: viewModel.destinationName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? poi.name : viewModel.destinationName,
                address: poi.address,
                coordinate: coordinate,
                category: poi.category,
                distance: nil,
                type: poi.type,
                mahalle: poi.mahalle,
                ilce: poi.ilce,
                il: poi.il,
                csb: poi.csb,
                poiadi: poi.poiadi,
                buildingNO: poi.buildingNO,
                phone: poi.phone,
                isNightPharmacy: poi.isNightPharmacy,
                dutyStart: poi.dutyStart,
                dutyEnd: poi.dutyEnd,
                code: poi.code,
                rawAddress: poi.rawAddress,
                searchResultId: poi.searchResultId,
                searchResultType: poi.searchResultType,
                searchSource: poi.searchSource,
                searchIsUserData: poi.searchIsUserData,
                searchHistoryDate: poi.searchHistoryDate,
                searchPoiBrandId: poi.searchPoiBrandId,
                searchBrandIds: poi.searchBrandIds,
                searchPoiSubCategoryId: poi.searchPoiSubCategoryId,
                searchWkt: poi.searchWkt,
                searchRawPayload: poi.searchRawPayload,
                searchDetailPayload: poi.searchDetailPayload,
                iconName: poi.iconName,
                iconColorHex: poi.iconColorHex
            )
        }

        let trimmedName = viewModel.destinationName.trimmingCharacters(in: .whitespacesAndNewlines)
        return SearchResult(
            name: trimmedName.isEmpty ? "Favori Konum" : trimmedName,
            address: trimmedName.isEmpty ? nil : trimmedName,
            coordinate: coordinate,
            type: "address",
            rawAddress: trimmedName.isEmpty ? nil : trimmedName,
            searchResultType: "address",
            searchSource: "address"
        )
    }

    private static func crossingPreferences(_ settings: SettingsManager) -> [Bool] {
        [settings.avoidJuly15MartyrsBridge, settings.avoidFatihSultanMehmetBridge,
         settings.avoidYavuzSultanSelimBridge, settings.avoidOsmangaziBridge, settings.avoidEurasiaTunnel]
    }

    private func saveOriginalSettings() {
        let settings = SettingsManager.shared
        originalAvoidHighways = settings.avoidHighwaysEnabled
        originalAvoidTolls = settings.avoidTollsEnabled
        originalAvoidPrivateRoads = settings.avoidPrivateRoadsEnabled
        originalUseFerry = settings.useFerryEnabled
        originalCrossings = Self.crossingPreferences(settings)
    }

    private func recalculateRouteIfOptionsChanged() {
        let settings = SettingsManager.shared
        let hasChanges = settings.avoidHighwaysEnabled != originalAvoidHighways ||
                         settings.avoidTollsEnabled != originalAvoidTolls ||
                         settings.avoidPrivateRoadsEnabled != originalAvoidPrivateRoads ||
                         settings.useFerryEnabled != originalUseFerry ||
                         Self.crossingPreferences(settings) != originalCrossings

        guard hasChanges else { return }

        if viewModel.isRouteSheetPresented && viewModel.selectedDestination != nil {
            viewModel.calculatePlannedRoute()
        }
    }
}

private struct RoutePreviewSheetHeightKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

private extension View {
    func cornerRadius(_ radius: CGFloat, corners: UIRectCorner) -> some View {
        clipShape(RoundedCorner(radius: radius, corners: corners))
    }
}

private struct RoundedCorner: Shape {
    var radius: CGFloat = .infinity
    var corners: UIRectCorner = .allCorners

    func path(in rect: CGRect) -> Path {
        let path = UIBezierPath(
            roundedRect: rect,
            byRoundingCorners: corners,
            cornerRadii: CGSize(width: radius, height: radius)
        )
        return Path(path.cgPath)
    }
}

struct RouteOptionsSheet: View {
    @ObservedObject private var settings = SettingsManager.shared
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            List {
                Section {
                    Toggle(isOn: $settings.avoidHighwaysEnabled) {
                        Label("Otoyollardan Kaçın", systemImage: "road.lanes")
                    }

                    Toggle(isOn: $settings.avoidTollsEnabled) {
                        Label("Ücretli Yollardan Kaçın", systemImage: "creditcard.trianglebadge.exclamationmark")
                    }

                    Toggle(isOn: $settings.avoidPrivateRoadsEnabled) {
                        Label("Özel Yollardan Kaçın", systemImage: "lock.fill")
                    }

                    Toggle(isOn: $settings.useFerryEnabled) {
                        Label("Feribot Kullan", systemImage: "ferry.fill")
                    }

                    BosphorusCrossingsSection()

                } header: {
                    Text("Yol Tercihleri")
                }
            }
            .navigationTitle("Rota Seçenekleri")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Tamam") {
                        dismiss()
                    }
                    .font(.body.weight(.semibold))
                }
            }
        }
    }
}
