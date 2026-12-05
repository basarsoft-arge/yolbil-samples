//
//  LocationActionsSheetView.swift
//  Yolbil Navigasyon
//
//  Seçilen konum için Yol Tarifi, Başla ve Kaydet aksiyonlarını gösterir.
//

import SwiftUI

struct LocationActionsSheetView: View {
    @ObservedObject var viewModel: PhoneMapViewModel
    let selection: LocationSelection
    let onClose: () -> Void

    @ObservedObject private var etaStore = FavoriteEtaStore.shared
    @ObservedObject private var settings = SettingsManager.shared

    @State private var isSaved = false
    @State private var isStartPressed = false
    @State private var actionRowWidth: CGFloat = 0

    private let searchService = SearchService()

    /// Ev/iş için güncel kayıt, diğer seçimlerde seçimin kendisi kullanılır.
    private var place: SearchResult {
        selection.savedPlaceKind.flatMap(viewModel.savedPlaceFavorite(for:)) ?? selection.result
    }
    private var isBusy: Bool {
        viewModel.navigationState == .calculating
    }

    private var isStartLoading: Bool {
        (isStartPressed || viewModel.isStartingNavigationFromLocation) && isBusy
    }

    var body: some View {
        VStack(spacing: 0) {
            dragHandle
            header
            content
        }
        .background(
            UnevenRoundedRectangleShape(topLeft: 20, topRight: 20)
                .fill(AppColors.neutral50)
                .ignoresSafeArea(edges: .bottom)
        )
        .shadow(color: .black.opacity(0.12), radius: 10, x: 0, y: -6)
        .background(
            GeometryReader { proxy in
                Color.clear.preference(key: LocationSheetHeightKey.self, value: proxy.size.height)
            }
        )
        .onPreferenceChange(LocationSheetHeightKey.self) { height in
            guard height > 0, viewModel.locationSheetHeight != height else { return }
            viewModel.locationSheetHeight = height
        }
        .onAppear {
            isSaved = isInFavorites()
            etaStore.refresh()
        }
        // Uzun basılan noktanın adı geokodlamayla gelir.
        .onChange(of: selection.isNameResolved) { _ in
            isSaved = isInFavorites()
        }
        .onReceive(settings.objectWillChange) { _ in
            DispatchQueue.main.async {
                etaStore.refresh()
            }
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
            Text(headerTitle)
                .font(.system(size: 17, weight: .bold))
                .foregroundColor(AppColors.neutral800)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)

            Button(action: onClose) {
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
        .padding(.bottom, 4)
    }

    private var content: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .center, spacing: 12) {
                ZStack {
                    Circle()
                        .fill(AppColors.primary500.opacity(0.12))
                    placeIcon
                        .frame(width: 20, height: 20)
                        .foregroundColor(AppColors.controlAccent)
                }
                .frame(width: 40, height: 40)

                VStack(alignment: .leading, spacing: 0) {
                    Text(title)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(AppColors.neutral900)
                        .lineLimit(2)

                    if !region.isEmpty || etaMinutes != nil {
                        HStack(spacing: 0) {
                            if !region.isEmpty {
                                Text(region)
                                    .lineLimit(1)
                            }
                            if let etaMinutes {
                                if !region.isEmpty {
                                    Text(" · ")
                                }
                                Image(vehicleIcon)
                                    .renderingMode(.template)
                                    .resizable()
                                    .scaledToFit()
                                    .frame(width: 12, height: 12)
                                    .padding(.trailing, 4)
                                Text(etaMinutes.formattedEta())
                                    .lineLimit(1)
                                    .fixedSize()
                            }
                        }
                        .font(.system(size: 13))
                        .foregroundColor(AppColors.neutral500)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, 16)

            Spacer().frame(height: 12)

            actionRow
        }
        .padding(.bottom, 12)
    }

    /// Aksiyonlar sığarsa satırı paylaşır, sığmazsa yatay kayar.
    private var actionRow: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                actionChip(
                    text: "Yol Tarifi",
                    icon: "route",
                    background: AppColors.primary500.opacity(0.12),
                    content: AppColors.controlAccent
                ) {
                    viewModel.startRoutingToLocation(startNavigationWhenReady: false)
                }

                actionChip(
                    text: isStartLoading ? "Rota yükleniyor…" : "Başla",
                    icon: "subtract",
                    background: AppColors.primary500,
                    content: .white
                ) {
                    isStartPressed = true
                    viewModel.startRoutingToLocation(startNavigationWhenReady: true)
                }

                actionChip(
                    text: isSaved ? "Kaydedildi" : "Kaydet",
                    icon: isSaved ? "bookmark_filled" : "bookmark",
                    background: isSaved ? AppColors.primary500.opacity(0.15) : AppColors.neutral200,
                    content: isSaved ? AppColors.controlAccent : AppColors.neutral700
                ) {
                    toggleFavorite()
                }
            }
            .padding(.horizontal, 16)
            .frame(minWidth: actionRowWidth)
        }
        .background(
            GeometryReader { proxy in
                Color.clear
                    .onAppear { actionRowWidth = proxy.size.width }
                    .onChange(of: proxy.size.width) { actionRowWidth = $0 }
            }
        )
    }

    private func actionChip(
        text: LocalizedStringKey,
        icon: String,
        background: Color,
        content: Color,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Image(icon)
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 16, height: 16)
                Text(text)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(1)
                    .fixedSize()
            }
            .foregroundColor(content)
            .padding(.horizontal, 10)
            .frame(maxWidth: .infinity)
            .frame(height: 36)
            .background(background)
            .clipShape(Capsule())
        }
        .buttonStyle(.plain)
        .disabled(isBusy)
    }

    @ViewBuilder
    private var placeIcon: some View {
        switch selection.savedPlaceKind {
        case .home:
            Image(systemName: "house.fill").resizable().scaledToFit()
        case .work:
            Image(systemName: "briefcase.fill").resizable().scaledToFit()
        default:
            Image("location").renderingMode(.template).resizable().scaledToFit()
        }
    }

    private var headerTitle: LocalizedStringKey {
        switch selection.savedPlaceKind {
        case .home: return "Ev"
        case .work: return "İş"
        default: return "Konum bilgisi"
        }
    }

    private var title: String {
        let poiName = place.poiadi?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let name = place.name.trimmingCharacters(in: .whitespacesAndNewlines)
        if selection.savedPlaceKind == nil, !poiName.isEmpty { return poiName }
        if !name.isEmpty { return name }
        return selection.savedPlaceKind != nil
            ? String(localized: "Adres", bundle: LanguageChangeHelper.bundle)
            : String(localized: "İşaretli konum", bundle: LanguageChangeHelper.bundle)
    }

    private var region: String {
        let region = [place.ilce, place.il]
            .compactMap { $0?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .joined(separator: " / ")
        if !region.isEmpty { return region }
        // Bölge yoksa adres satırı gösterilir.
        let address = place.address?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        return address == title ? "" : address
    }

    private var etaMinutes: Int? {
        etaStore.minutes(for: place)
    }

    private var vehicleIcon: String {
        (RouteRequest.RouteType(rawValue: settings.routeType) ?? .car).assetIcon
    }

    private func isInFavorites() -> Bool {
        searchService.containsFavorite(place, kind: .regular)
    }

    private func toggleFavorite() {
        if isSaved {
            searchService.removeFavorite(place, kind: .regular)
        } else {
            searchService.saveFavorite(place, kind: .regular)
        }
        isSaved = isInFavorites()
    }
}

private struct LocationSheetHeightKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}
