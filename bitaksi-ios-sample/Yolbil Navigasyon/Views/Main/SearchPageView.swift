//
//  SearchPageView.swift
//  Yolbil Navigasyon
//

import SwiftUI

struct SearchPageView: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    @Environment(\.dismiss) private var dismiss
    @StateObject private var favoritesViewModel = FavoritesViewModel()
    @State private var isFavoritesSheetPresented = false
    @State private var homeFavorite: SearchResult?
    @State private var workFavorite: SearchResult?
    /// Shared cache, so the durations are already on screen when the page opens.
    @ObservedObject private var etaStore = FavoriteEtaStore.shared

    private let searchService = SearchService()

    private func closeSearchPage() {
        mapViewModel.clearSearch()
        dismiss()
    }

    private func refreshQuickFavorites() {
        homeFavorite = searchService.getHomeFavorite()
        workFavorite = searchService.getWorkFavorite()
        favoritesViewModel.refreshData()
        updateFavoriteEtas()
    }

    private func updateFavoriteEtas() {
        etaStore.refresh()
    }
    private func selectFavorite(_ result: SearchResult) {
        mapViewModel.selectSearchResult(result)
        dismiss()
    }

    // MARK: - Home / work picking

    /// Hands the map the picking mode, so the address is chosen by tapping the map exactly like
    /// the Android favorite picker. MainMapView closes this page as soon as picking starts.
    private func startPickingFavorite(_ kind: FavoriteStorageKind) {
        mapViewModel.startFavoritePicking(kind: kind)
    }

    var body: some View {
        NavigationView {
            VStack(spacing: 0) {
                SearchBarView(
                    mapViewModel: mapViewModel,
                    onPOICategoryTap: {},
                    onSelectionCompleted: {
                        dismiss()
                    },
                    onBackTap: {
                        closeSearchPage()
                    },
                    isEditable: true,
                    autoFocusOnAppear: true,
                    isFullScreenMode: true,
                    showSettingsButton: false,
                    horizontalPadding: 0,
                    topPadding: 8
                ) {
                    if mapViewModel.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
                        mapViewModel.searchResults.isEmpty &&
                        !mapViewModel.isShowingBrandLocations {
                        quickFavoritesBar
                            .padding(.horizontal, 4)
                            .padding(.top, 4)
                    }
                }

                Spacer(minLength: 0)
            }
            .background(Color(.systemBackground).ignoresSafeArea())
            .navigationBarHidden(true)
            .sheet(isPresented: $isFavoritesSheetPresented, onDismiss: {
                refreshQuickFavorites()
            }) {
                FavoritesSheetView(
                    viewModel: favoritesViewModel,
                    mapViewModel: mapViewModel,
                    onSelect: { result in
                        mapViewModel.selectSearchResult(result)
                        isFavoritesSheetPresented = false
                        dismiss()
                    },
                    onEdit: { kind, favorite in
                        // Only the picking mode is set here; MainMapView closes this page and the
                        // sheet goes with it, so the map appears in a single step.
                        mapViewModel.startFavoritePicking(kind: kind, editing: favorite)
                    }
                )
            }
            .onAppear {
                refreshQuickFavorites()
            }
            .onReceive(LocationManager.shared.$currentLocation) { _ in
                updateFavoriteEtas()
            }
            .onReceive(favoritesViewModel.objectWillChange) { _ in
                DispatchQueue.main.async {
                    updateFavoriteEtas()
                }
            }
            .onReceive(SettingsManager.shared.objectWillChange) { _ in
                DispatchQueue.main.async {
                    updateFavoriteEtas()
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private var quickFavoritesBar: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                quickFavoriteButton(
                    title: "Ev",
                    subtitle: homeFavorite?.name ?? String(localized: "Ev adresi ekle", bundle: LanguageChangeHelper.bundle),
                    icon: "house.fill",
                    tint: Color(red: 0.33, green: 0.42, blue: 0.46),
                    eta: homeFavorite.flatMap { etaStore.minutes[$0.etaKey()] },
                    action: {
                        if let homeFavorite {
                            selectFavorite(homeFavorite)
                        } else {
                            startPickingFavorite(.home)
                        }
                    }
                )

                Divider()
                    .frame(height: 44)
                    .padding(.horizontal, 6)

                quickFavoriteButton(
                    title: "İş",
                    subtitle: workFavorite?.name ?? String(localized: "İş adresi ekle", bundle: LanguageChangeHelper.bundle),
                    icon: "briefcase.fill",
                    tint: Color(red: 0.33, green: 0.42, blue: 0.46),
                    eta: workFavorite.flatMap { etaStore.minutes[$0.etaKey()] },
                    action: {
                        if let workFavorite {
                            selectFavorite(workFavorite)
                        } else {
                            startPickingFavorite(.work)
                        }
                    }
                )

                Divider()
                    .frame(height: 44)
                    .padding(.horizontal, 6)

                Button {
                    isFavoritesSheetPresented = true
                } label: {
                    HStack(spacing: 6) {
                        ZStack {
                            Circle()
                                .stroke(Color.primary.opacity(0.35), lineWidth: 1)
                                .frame(width: 36, height: 36)
                            Image(systemName: "ellipsis")
                                .font(.system(size: 16, weight: .bold))
                                .foregroundColor(.primary)
                        }

                        Text("Daha Fazla")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(.primary)
                            .lineLimit(1)
                    }
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 4)
            }

            Divider()
                .padding(.top, 6)
        }
        .padding(.top, 6)
        .background(Color(.systemBackground))
    }

    private func quickFavoriteButton(
        title: LocalizedStringKey,
        subtitle: String,
        icon: String,
        tint: Color,
        eta: Int? = nil,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                ZStack {
                    Circle()
                        .fill(tint)
                        .frame(width: 36, height: 36)
                    Image(systemName: icon)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundColor(.white)
                }

                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 4) {
                        Text(title)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(.primary)
                            .layoutPriority(1)
                        
                        if let eta = eta {
                            Text(eta.formattedEta())
                                .font(.system(size: 11, weight: .bold))
                                .foregroundColor(.blue)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                        }
                    }
                    Text(subtitle)
                        .font(.system(size: 10))
                        .foregroundColor(.secondary)
                        .lineLimit(1)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 4)
        }
        .buttonStyle(.plain)
    }
}
