//
//  RouteSearchViews.swift
//  Yolbil Navigasyon
//

import SwiftUI
import CoreLocation

struct RouteSearchView: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel

    private var isQueryEmpty: Bool {
        mapViewModel.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        VStack(spacing: 0) {
            SearchBarView(
                mapViewModel: mapViewModel,
                onPOICategoryTap: {},
                onBackTap: {
                    mapViewModel.isRouteSearchPresented = false
                },
                isEditable: true,
                autoFocusOnAppear: true,
                isFullScreenMode: true,
                showSettingsButton: false,
                horizontalPadding: 16,
                topPadding: 8,
                placeholder: "Rota boyunca ara",
                showsHistoryOnFocus: false
            ) {
                if isQueryEmpty && mapViewModel.searchResults.isEmpty && !mapViewModel.isShowingBrandLocations {
                    inlineContent
                }
            }

            Spacer(minLength: 0)
        }
        .background(AppColors.neutral50.ignoresSafeArea())
        .onAppear {
            mapViewModel.clearSearch()
        }
        .onDisappear {
            mapViewModel.clearSearch()
        }
    }

    private var inlineContent: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(POICategory.allCases) { category in
                            categoryCard(category)
                        }
                    }
                    .padding(.vertical, 4)
                }
                .padding(.top, 8)

                Rectangle()
                    .fill(AppColors.neutral100)
                    .frame(height: 8)
                    .padding(.top, 12)

                let history = Array(mapViewModel.searchHistory.prefix(10))
                if !history.isEmpty {
                    Text("En son")
                        .font(.system(size: 16, weight: .medium))
                        .foregroundColor(AppColors.neutral900)
                        .padding(.top, 16)
                        .padding(.bottom, 8)
                }
                ForEach(history) { item in
                    recentSearchRow(item)
                }
            }
        }
    }

    private func categoryCard(_ category: POICategory) -> some View {
        Button {
            UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
            mapViewModel.searchRouteCategory(category)
        } label: {
            VStack(spacing: 4) {
                ZStack {
                    Circle()
                        .fill(Color(hex: category.iconColorHex))
                        .frame(width: 48, height: 48)
                    CategoryIconView(iconName: category.iconName, size: 24)
                        .foregroundColor(.white)
                }
                Text(category.displayName)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(AppColors.neutral950)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .frame(width: 84)
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 10)
            .background(RoundedRectangle(cornerRadius: 12).fill(AppColors.neutral100))
        }
        .buttonStyle(.plain)
    }

    private func recentSearchRow(_ item: SearchResult) -> some View {
        let title = [item.poiadi, item.name]
            .compactMap { $0?.trimmingCharacters(in: .whitespaces) }
            .first(where: { !$0.isEmpty }) ?? item.name
        let subtitle = item.address?.trimmingCharacters(in: .whitespaces)

        return Button {
            UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
            mapViewModel.selectSearchResult(item)
        } label: {
            HStack(spacing: 16) {
                ZStack {
                    Circle()
                        .fill(AppColors.neutral100)
                        .frame(width: 40, height: 40)
                    Image("ic_last_search")
                        .renderingMode(.template)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 20, height: 20)
                        .foregroundColor(AppColors.neutral700)
                }

                VStack(alignment: .leading, spacing: 0) {
                    Text(title)
                        .font(.system(size: 16))
                        .foregroundColor(AppColors.neutral900)
                        .lineLimit(1)
                    if let subtitle, !subtitle.isEmpty, subtitle != title {
                        Text(subtitle)
                            .font(.system(size: 13))
                            .foregroundColor(AppColors.neutral600)
                            .lineLimit(1)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

struct RoutePoiResultsSheet: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    var availableHeight: CGFloat
    var isLandscape: Bool
    var bottomInset: CGFloat = 0

    @State private var isExpanded = false
    @State private var dragOffset: CGFloat = 0

    private let handleHeight: CGFloat = 16
    private let headerHeight: CGFloat = 56

    private var collapsedHeight: CGFloat { isLandscape ? 160 : 260 }
    private var expandedListHeight: CGFloat { availableHeight * 0.6 }

    private var categoryColor: Color {
        mapViewModel.selectedPOICategory.map { Color(hex: $0.iconColorHex) } ?? AppColors.primary500
    }

    var body: some View {
        VStack(spacing: 0) {
            Capsule()
                .fill(Color.gray.opacity(0.4))
                .frame(width: 32, height: 4)
                .padding(.top, 8)
                .padding(.bottom, 4)

            header

            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(mapViewModel.routePoiResults) { poi in
                        poiRow(poi)
                        Rectangle()
                            .fill(AppColors.neutral200)
                            .frame(height: 0.5)
                    }
                }
            }
            .frame(height: isExpanded ? expandedListHeight : max(0, collapsedHeight - handleHeight - headerHeight - bottomInset))
        }
        .frame(maxWidth: .infinity)
        .background(
            UnevenRoundedRectangleShape(topLeft: 20, topRight: 20, bottomLeft: 0, bottomRight: 0)
                .fill(AppColors.neutral50)
                .ignoresSafeArea(edges: .bottom)
        )
        .offset(y: dragOffset)
        .gesture(
            DragGesture()
                .onChanged { value in
                    dragOffset = isExpanded ? max(0, value.translation.height) : min(0, value.translation.height) / 3
                }
                .onEnded { value in
                    withAnimation(.easeInOut(duration: 0.25)) {
                        if value.translation.height < -40 {
                            isExpanded = true
                        } else if value.translation.height > 40 {
                            isExpanded = false
                        }
                        dragOffset = 0
                    }
                }
        )
    }

    private var header: some View {
        HStack(spacing: 0) {
            Text(mapViewModel.selectedPOICategory?.displayName ?? "")
                .font(.system(size: 19, weight: .bold))
                .foregroundColor(AppColors.neutral800)
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)

            Button {
                mapViewModel.isRouteSearchPresented = true
            } label: {
                Image("search")
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 20, height: 20)
                    .foregroundColor(AppColors.neutral800)
                    .frame(width: 40, height: 40)
                    .background(Circle().fill(AppColors.neutral100))
            }
            .accessibilityLabel(Text("Rota boyunca ara"))

            Button {
                mapViewModel.closeRoutePoiResults()
            } label: {
                Image("ic_close")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 32, height: 32)
                    .frame(width: 44, height: 44)
            }
        }
        .frame(height: 44)
        .padding(.leading, 16)
        .padding(.trailing, 8)
        .padding(.top, 4)
        .padding(.bottom, 8)
    }

    private func poiTitle(_ poi: SearchResult) -> String {
        let poiName = poi.poiadi?.trimmingCharacters(in: .whitespaces) ?? ""
        if !poiName.isEmpty { return poiName }
        let name = poi.name.trimmingCharacters(in: .whitespaces)
        return name.isEmpty ? String(localized: "Bilinmeyen", bundle: LanguageChangeHelper.bundle) : name
    }

    private func poiDetails(_ poi: SearchResult) -> String {
        var parts: [String] = []
        if let distance = distanceText(poi) {
            parts.append(distance)
        }
        let address = [poi.mahalle, poi.ilce, poi.il]
            .compactMap { $0?.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
            .joined(separator: ", ")
        if !address.isEmpty {
            parts.append(address)
        }
        return parts.joined(separator: " · ")
    }

    private func distanceText(_ poi: SearchResult) -> String? {
        guard let user = mapViewModel.locationManager.currentLocation,
              poi.coordinate.latitude != 0.0 || poi.coordinate.longitude != 0.0 else { return nil }
        let meters = user.distance(from: CLLocation(latitude: poi.coordinate.latitude, longitude: poi.coordinate.longitude))
        if meters < 1000 {
            return String(format: "%.0f m", meters)
        }
        return String(format: "%.1f km", meters / 1000)
    }

    private func poiRow(_ poi: SearchResult) -> some View {
        let details = poiDetails(poi)
        let phoneDigits = poi.phone?.filter { $0.isNumber } ?? ""
        let canAddStop = !mapViewModel.isCarMode

        return VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 12) {
                ZStack {
                    Circle()
                        .fill(categoryColor)
                        .frame(width: 30, height: 30)
                    CategoryIconView(iconName: mapViewModel.selectedPOICategory?.iconName ?? "mappin", size: 16)
                        .foregroundColor(.white)
                }

                VStack(alignment: .leading, spacing: 0) {
                    Text(poiTitle(poi))
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(AppColors.neutral900)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    if !details.isEmpty {
                        Text(details)
                            .font(.system(size: 13))
                            .foregroundColor(AppColors.neutral600)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }

            HStack(spacing: 8) {
                Button {
                    mapViewModel.openRouteStopConfirmation(
                        name: poiTitle(poi),
                        subtitle: details.isEmpty ? nil : details,
                        coordinate: poi.coordinate
                    )
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "mappin.and.ellipse")
                            .font(.system(size: 15, weight: .semibold))
                        Text("Durak Ekle")
                            .font(.system(size: 14))
                    }
                    .foregroundColor(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(Capsule().fill(AppColors.primary500))
                    .opacity(canAddStop ? 1 : 0.4)
                }
                .disabled(!canAddStop)

                Button {
                    guard let url = URL(string: "tel://\(phoneDigits)"),
                          UIApplication.shared.canOpenURL(url) else { return }
                    UIApplication.shared.open(url)
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "phone.fill")
                            .font(.system(size: 15, weight: .semibold))
                        Text("Ara")
                            .font(.system(size: 14))
                    }
                    .foregroundColor(AppColors.controlAccent)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(Capsule().fill(AppColors.primary100))
                    .opacity(phoneDigits.isEmpty ? 0.4 : 1)
                }
                .disabled(phoneDigits.isEmpty)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .contentShape(Rectangle())
        .onTapGesture {
            mapViewModel.focusOn(coordinate: poi.coordinate, zoom: 16)
        }
    }
}

struct RouteStopConfirmSheet: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    let pendingStop: PhoneMapViewModel.PendingRouteStop

    @State private var progress: CGFloat = 0

    private let autoAddDuration: TimeInterval = 10

    private var canAddStop: Bool { !mapViewModel.isCarMode }

    private var remainingSeconds: Int {
        Int(ceil((1 - progress) * autoAddDuration))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 16) {
                Image(systemName: "mappin")
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundColor(AppColors.neutral900)
                    .frame(width: 36, height: 36)

                VStack(alignment: .leading, spacing: 0) {
                    Text(pendingStop.name)
                        .font(.system(size: 20, weight: .semibold))
                        .foregroundColor(AppColors.neutral900)
                        .lineLimit(2)
                    if let subtitle = pendingStop.subtitle, !subtitle.trimmingCharacters(in: .whitespaces).isEmpty {
                        Text(subtitle)
                            .font(.system(size: 14))
                            .foregroundColor(AppColors.neutral600)
                            .lineLimit(2)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }

            HStack(spacing: 12) {
                Button {
                    mapViewModel.cancelRouteStopConfirmation()
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "xmark")
                            .font(.system(size: 17, weight: .semibold))
                        Text("İptal")
                            .font(.system(size: 16))
                    }
                    .foregroundColor(AppColors.controlAccent)
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .background(Capsule().fill(AppColors.primary100))
                }

                Button {
                    mapViewModel.confirmRouteStop()
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "checkmark")
                            .font(.system(size: 17, weight: .semibold))
                        Text(canAddStop
                             ? String(localized: "Durak ekle (\(remainingSeconds))", bundle: LanguageChangeHelper.bundle)
                             : String(localized: "Durak Ekle", bundle: LanguageChangeHelper.bundle))
                            .font(.system(size: 16))
                            .lineLimit(1)
                    }
                    .foregroundColor(.white)
                    .padding(.horizontal, 12)
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .background(
                        GeometryReader { proxy in
                            ZStack(alignment: .leading) {
                                Rectangle()
                                    .fill(canAddStop ? AppColors.primary500 : AppColors.primary500.opacity(0.4))
                                if canAddStop {
                                    Rectangle()
                                        .fill(Color.black.opacity(0.18))
                                        .frame(width: proxy.size.width * progress)
                                }
                            }
                        }
                    )
                    .clipShape(Capsule())
                }
                .disabled(!canAddStop)
            }
            .padding(.top, 20)
        }
        .padding(.horizontal, 20)
        .padding(.top, 12)
        .padding(.bottom, 20)
        .frame(maxWidth: .infinity)
        .background(
            UnevenRoundedRectangleShape(topLeft: 20, topRight: 20, bottomLeft: 0, bottomRight: 0)
                .fill(AppColors.neutral50)
                .ignoresSafeArea(edges: .bottom)
        )
        .task(id: pendingStop.id) {
            progress = 0
            guard canAddStop else { return }
            let startedAt = Date()
            while !Task.isCancelled {
                let elapsed = Date().timeIntervalSince(startedAt)
                progress = CGFloat(min(1, max(0, elapsed / autoAddDuration)))
                if elapsed >= autoAddDuration { break }
                try? await Task.sleep(nanoseconds: 100_000_000)
            }
            guard !Task.isCancelled, mapViewModel.pendingRouteStop?.id == pendingStop.id else { return }
            mapViewModel.confirmRouteStop()
        }
        .onDisappear {
            if mapViewModel.pendingRouteStop?.id == pendingStop.id {
                mapViewModel.dismissPendingRouteStop()
            }
        }
    }
}

struct PoiSearchClearChip: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    var compact: Bool = false

    private var isVisible: Bool {
        !mapViewModel.poiSearchResults.isEmpty && mapViewModel.routeNavSheet == .none
    }

    var body: some View {
        if isVisible {
            Button {
                mapViewModel.clearPOIMarkers()
            } label: {
                HStack(spacing: 6) {
                    if let label = mapViewModel.selectedPOICategory?.displayName, !label.isEmpty {
                        Text(label)
                            .font(.system(size: compact ? 13 : 14, weight: .semibold))
                            .lineLimit(1)
                            .truncationMode(.tail)
                            .frame(maxWidth: 120)
                    }
                    Image(systemName: "xmark")
                        .font(.system(size: compact ? 13 : 15, weight: .bold))
                        .frame(width: compact ? 18 : 20, height: compact ? 18 : 20)
                }
                .foregroundColor(AppColors.controlForeground)
                .padding(.horizontal, compact ? 10 : 12)
                .padding(.vertical, compact ? 6 : 8)
                .background(
                    RoundedRectangle(cornerRadius: compact ? 12 : 14)
                        .fill(AppColors.controlSurface)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: compact ? 12 : 14)
                        .stroke(AppColors.controlBorder, lineWidth: 1)
                )
                .shadow(color: .black.opacity(0.15), radius: 4, x: 0, y: 2)
            }
            .accessibilityLabel(Text("POI’leri Temizle"))
        }
    }
}
