//
//  SearchBarView.swift
//  Yolbil Navigasyon
//

import SwiftUI

struct SearchBarView<HeaderContent: View>: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    var onPOICategoryTap: () -> Void
    var onSettingsTap: (() -> Void)? = nil
    var onActivateSearch: (() -> Void)? = nil
    var onSelectionCompleted: (() -> Void)? = nil
    var onBackTap: (() -> Void)? = nil
    var isEditable: Bool = true
    var autoFocusOnAppear: Bool = false
    var isFullScreenMode: Bool = false
    var showSettingsButton: Bool = false
    var horizontalPadding: CGFloat = 16
    var topPadding: CGFloat = 24
    var placeholder: LocalizedStringKey = "Adres arama"
    var showsHistoryOnFocus: Bool = true
    var headerContent: HeaderContent

    @FocusState private var isSearchFocused: Bool
    @Environment(\.colorScheme) private var colorScheme
    @State private var isVoiceSearchPresented = false
    @State private var isVoicePermissionAlertPresented = false
    @State private var pendingVoiceSearchText: String?

    init(
        mapViewModel: PhoneMapViewModel,
        onPOICategoryTap: @escaping () -> Void,
        onSettingsTap: (() -> Void)? = nil,
        onActivateSearch: (() -> Void)? = nil,
        onSelectionCompleted: (() -> Void)? = nil,
        onBackTap: (() -> Void)? = nil,
        isEditable: Bool = true,
        autoFocusOnAppear: Bool = false,
        isFullScreenMode: Bool = false,
        showSettingsButton: Bool = false,
        horizontalPadding: CGFloat = 16,
        topPadding: CGFloat = 24,
        placeholder: LocalizedStringKey = "Adres arama",
        showsHistoryOnFocus: Bool = true,
        @ViewBuilder headerContent: () -> HeaderContent
    ) {
        self.mapViewModel = mapViewModel
        self.onPOICategoryTap = onPOICategoryTap
        self.onSettingsTap = onSettingsTap
        self.onActivateSearch = onActivateSearch
        self.onSelectionCompleted = onSelectionCompleted
        self.onBackTap = onBackTap
        self.isEditable = isEditable
        self.autoFocusOnAppear = autoFocusOnAppear
        self.isFullScreenMode = isFullScreenMode
        self.showSettingsButton = showSettingsButton
        self.horizontalPadding = horizontalPadding
        self.topPadding = topPadding
        self.placeholder = placeholder
        self.showsHistoryOnFocus = showsHistoryOnFocus
        self.headerContent = headerContent()
    }

    private var shouldShowHistory: Bool {
        showsHistoryOnFocus && isSearchFocused && mapViewModel.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var body: some View {
        VStack(spacing: 12) {
            HStack(spacing: 12) {
                if isFullScreenMode, let onBackTap {
                    Button(action: onBackTap) {
                        Image(systemName: "chevron.left")
                            .foregroundColor(.primary)
                            .font(.system(size: 18, weight: .semibold))
                    }
                    .buttonStyle(.plain)
                }

                if isEditable {
                    if !isFullScreenMode {
                        Image(systemName: "magnifyingglass")
                            .foregroundColor(.secondary)
                            .font(.system(size: 16, weight: .medium))
                    }

                    TextField(
                        placeholder,
                        text: $mapViewModel.searchQuery
                    )
                    .focused($isSearchFocused)
                    .onChange(of: mapViewModel.searchQuery) { _ in
                        DispatchQueue.main.async {
                            mapViewModel.performSearch()
                        }
                    }
                    .textFieldStyle(.plain)
                    .autocorrectionDisabled(true)
                    .textInputAutocapitalization(.never)
                    .font(.system(size: 16))
                } else {
                    Button {
                        onActivateSearch?()
                    } label: {
                        HStack(spacing: 12) {
                            if !isFullScreenMode {
                                Image(systemName: "magnifyingglass")
                                    .foregroundColor(.secondary)
                                    .font(.system(size: 16, weight: .medium))
                            }
                            
                            Text("Adres arama")
                                .foregroundColor(.secondary)
                                .font(.system(size: 16))
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }

                if mapViewModel.isSearching && isEditable {
                    ProgressView()
                        .scaleEffect(0.8)
                        .padding(.trailing, 4)
                } else if !mapViewModel.searchQuery.isEmpty && isEditable {
                    Button {
                        DispatchQueue.main.async {
                            mapViewModel.clearSearch()
                        }
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundColor(.secondary)
                            .font(.system(size: 18))
                    }
                }

                Button(action: startVoiceSearch) {
                    Image(systemName: "mic.fill")
                        .foregroundColor(AppColors.controlAccent)
                        .font(.system(size: 20))
                }
                .accessibilityLabel("Sesli Arama")

                if showSettingsButton, let onSettingsTap {
                    Button(action: onSettingsTap) {
                        Image(systemName: "gearshape.fill")
                            .foregroundColor(.gray)
                            .font(.system(size: 20))
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .background(Color(.systemBackground))
            .overlay(
                RoundedRectangle(cornerRadius: 14)
                    .stroke(
                        colorScheme == .dark ? Color.white.opacity(0.9) : Color.black.opacity(0.12),
                        lineWidth: colorScheme == .dark ? 1.2 : 1
                    )
            )
            .cornerRadius(14)
            .shadow(color: .black.opacity(0.1), radius: 8, x: 0, y: 2)

            headerContent

            if isEditable && shouldShowHistory && !mapViewModel.searchHistory.isEmpty {
                historyList
            } else if isEditable && mapViewModel.isShowingBrandLocations {
                brandLocationsList
            } else if isEditable && !mapViewModel.searchResults.isEmpty {
                searchResultsList
            }
        }
        .padding(.horizontal, horizontalPadding)
        .padding(.top, topPadding)
        .onAppear {
            DispatchQueue.main.async {
                mapViewModel.loadSearchHistory()
                // Sesli aramayla metin dolu açılan sayfada klavye açılmaz (Android ile aynı).
                if autoFocusOnAppear && isEditable && mapViewModel.searchQuery.isEmpty {
                    isSearchFocused = true
                }
            }
        }
        .sheet(isPresented: $isVoiceSearchPresented, onDismiss: applyPendingVoiceSearchText) {
            VoiceSearchView { spokenText in
                pendingVoiceSearchText = spokenText
                isVoiceSearchPresented = false
            }
        }
        .alert("Mikrofon İzni Gerekli", isPresented: $isVoicePermissionAlertPresented) {
            Button("Vazgeç", role: .cancel) {}
            Button("Ayarları Aç") {
                guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
                UIApplication.shared.open(url)
            }
        } message: {
            Text("Sesli arama için Ayarlar'dan mikrofon ve konuşma tanıma izinlerini açın.")
        }
    }

    private func startVoiceSearch() {
        switch VoiceSearchRecognizer.permissionStatus {
        case .authorized:
            isVoiceSearchPresented = true
        case .notDetermined:
            VoiceSearchRecognizer.requestPermission { granted in
                if granted {
                    isVoiceSearchPresented = true
                }
            }
        case .denied:
            isVoicePermissionAlertPresented = true
        }
    }

    private func applyPendingVoiceSearchText() {
        guard let spokenText = pendingVoiceSearchText else { return }
        pendingVoiceSearchText = nil
        mapViewModel.applyVoiceSearchQuery(spokenText)
        if !spokenText.isEmpty {
            onActivateSearch?()
        }
    }

    private var historyList: some View {
        resultsContainer(title: "Geçmiş Aramalar", items: mapViewModel.searchHistory)
    }

    private var searchResultsList: some View {
        resultsContainer(title: nil, items: mapViewModel.searchResults)
    }

    private var brandLocationsList: some View {
        resultsContainer(
            title: nil,
            items: mapViewModel.brandLocationResults,
            showMore: mapViewModel.nextBrandLocationOffset != nil
        )
    }

    private func resultsContainer(
        title: LocalizedStringKey?,
        items: [SearchResult],
        showMore: Bool = false
    ) -> some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                if let title {
                    HStack(spacing: 10) {
                        Text(title)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundColor(.secondary)

                        Spacer()
                    }
                    .padding(.horizontal, 14)
                    .padding(.top, 10)
                    .padding(.bottom, 6)
                }

                ForEach(items) { item in
                    Button {
                        isSearchFocused = false
                        let shouldCompleteSelection = mapViewModel.isShowingBrandLocations || !item.isSearchCollection
                        DispatchQueue.main.async {
                            if mapViewModel.isShowingBrandLocations {
                                mapViewModel.selectBrandLocation(item)
                            } else {
                                mapViewModel.selectSearchResult(item)
                            }
                            if shouldCompleteSelection {
                                onSelectionCompleted?()
                            }
                        }
                    } label: {
                        HStack(spacing: 12) {
                            Image(systemName: iconForType(item.type))
                                .foregroundColor(colorForType(item.type))
                                .font(.system(size: 22))
                                .frame(width: 32, height: 32)

                            VStack(alignment: .leading, spacing: 4) {
                                Text(item.name)
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundColor(item.hasValidCoordinates ? .primary : .secondary)
                                    .lineLimit(2)
                                    .multilineTextAlignment(.leading)

                                Text(item.address ?? " ")
                                    .font(.system(size: 11))
                                    .foregroundColor(item.isSearchCollection ? .blue : .secondary)
                                    .lineLimit(2)
                                    .multilineTextAlignment(.leading)

                                HStack(spacing: 6) {
                                    if !item.searchTypeLabel.isEmpty {
                                        Text(item.searchTypeLabel)
                                            .font(.system(size: 10, weight: .semibold))
                                            .foregroundColor(.blue)
                                    }

                                    if let label = item.searchSourceLabel, !label.isEmpty {
                                        Text(label)
                                            .font(.system(size: 10, weight: .semibold))
                                            .foregroundColor(.teal)
                                    }
                                }

                                if item.isSearchCollection {
                                    Text("Tüm konumları gör")
                                        .font(.system(size: 10, weight: .semibold))
                                        .foregroundColor(.blue)
                                }
                            }

                            Spacer()

                            if let distance = item.distance, distance > 0 {
                                Text(formatDistance(distance))
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundColor(.blue)
                            }
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 10)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
//                    .swipeActions(edge: .trailing, allowsFullSwipe: false) {
//                        if title == "Geçmiş Aramalar" {
//                            Button(role: .destructive) {
//                                mapViewModel.deleteSearchHistoryItem(item)
//                            } label: {
//                                Label("Sil", systemImage: "trash")
//                            }
//                        }
//                    }

                    if item.id != items.last?.id {
                        Divider()
                            .padding(.leading, 56)
                    }
                }
                if showMore {
                    Button("Daha fazla göster") {
                        mapViewModel.loadMoreBrandLocations()
                    }
                    .disabled(mapViewModel.isLoadingBrandLocations)
                    .padding()
                }

            }
            .padding(.vertical, isFullScreenMode ? 0 : 6)
        }
        .frame(maxHeight: isFullScreenMode ? .infinity : 320)
        .background(isFullScreenMode ? Color.clear : Color(.systemBackground))
        .clipShape(RoundedRectangle(cornerRadius: isFullScreenMode ? 0 : 14, style: .continuous))
        .shadow(color: .black.opacity(isFullScreenMode ? 0 : 0.12), radius: 8, x: 0, y: 2)
    }

    private func formatDistance(_ meters: Double) -> String {
        if meters < 1000 {
            return String(format: "%.0f m", meters)
        }
        return String(format: "%.1f km", meters / 1000)
    }

    private func iconForType(_ type: String?) -> String {
        switch type {
        case "Province": return "building.2.fill"
        case "District": return "building.fill"
        case "P", "poi": return "mappin.circle.fill"
        case "Y": return "road.lanes"
        case "Neighbor": return "house.fill"
        case "Town": return "tree.fill"
        case "brand": return "tag.fill"
        default: return "mappin.circle.fill"
        }
    }

    private func colorForType(_ type: String?) -> Color {
        switch type {
        case "Province": return .purple
        case "District": return .indigo
        case "P", "poi": return .blue
        case "Y": return .orange
        case "Neighbor": return .green
        case "Town": return .teal
        case "brand": return .pink
        default: return .blue
        }
    }
}

// MARK: - Extension for default SearchBarView without injected header content
extension SearchBarView where HeaderContent == EmptyView {
    init(
        mapViewModel: PhoneMapViewModel,
        onPOICategoryTap: @escaping () -> Void,
        onSettingsTap: (() -> Void)? = nil,
        onActivateSearch: (() -> Void)? = nil,
        onSelectionCompleted: (() -> Void)? = nil,
        onBackTap: (() -> Void)? = nil,
        isEditable: Bool = true,
        autoFocusOnAppear: Bool = false,
        isFullScreenMode: Bool = false,
        showSettingsButton: Bool = false,
        horizontalPadding: CGFloat = 16,
        topPadding: CGFloat = 24
    ) {
        self.init(
            mapViewModel: mapViewModel,
            onPOICategoryTap: onPOICategoryTap,
            onSettingsTap: onSettingsTap,
            onActivateSearch: onActivateSearch,
            onSelectionCompleted: onSelectionCompleted,
            onBackTap: onBackTap,
            isEditable: isEditable,
            autoFocusOnAppear: autoFocusOnAppear,
            isFullScreenMode: isFullScreenMode,
            showSettingsButton: showSettingsButton,
            horizontalPadding: horizontalPadding,
            topPadding: topPadding,
            headerContent: { EmptyView() }
        )
    }
}
