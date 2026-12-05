//
//  FavoritesSheetView.swift
//  Yolbil Navigasyon
//
//  SwiftUI sheet that lets users manage favorite locations on the phone.
//

import SwiftUI
import CoreLocation

struct FavoritesSheetView: View {
    @ObservedObject var viewModel: FavoritesViewModel
    var mapViewModel: PhoneMapViewModel? = nil
    var onSelect: ((SearchResult) -> Void)? = nil
    /// Called instead of the default behaviour when the presenter has extra layers to close
    /// before the map becomes visible for picking.
    var onEdit: ((FavoriteStorageKind, SearchResult?) -> Void)? = nil
    @Environment(\.dismiss) private var dismiss
    
    /// Shared cache, so the durations are already on screen when the sheet opens.
    @ObservedObject private var etaStore = FavoriteEtaStore.shared

    private func updateFavoriteEtas() {
        etaStore.refresh()
    }
    
    var body: some View {
        NavigationView {
            List {
                favoritesSection
            }
            .listStyle(.insetGrouped)
            .navigationTitle("Favori Konumlar")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Kapat") {
                        dismiss()
                    }
                }
            }
            .onAppear {
                viewModel.refreshData()
                updateFavoriteEtas()
            }
            .onReceive(LocationManager.shared.$currentLocation) { _ in
                updateFavoriteEtas()
            }
            .onReceive(viewModel.objectWillChange) { _ in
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
        /*/.alert(item: Binding(
            get: {
                guard let message = viewModel.infoMessage else { return nil }
                return AlertMessage(message: message)
            },
            set: { _ in
                viewModel.infoMessage = nil
            }
        )) { alertMessage in
            Alert(title: Text(alertMessage.text))
        }*/
    }
    
    // MARK: - Sections
    
    private var favoritesSection: some View {
        Section {
            if viewModel.homeFavorite == nil && viewModel.workFavorite == nil && viewModel.favorites.isEmpty {
                Text("Henüz favori adres eklenmedi.")
                    .foregroundColor(.secondary)
            } else {
                if let homeFavorite = viewModel.homeFavorite {
                    FavoriteRow(
                        result: homeFavorite,
                        kind: .home,
                        eta: etaStore.minutes[homeFavorite.etaKey()],
                        selectAction: {
                            selectFavorite(homeFavorite)
                        },
                        editAction: {
                            editFavorite(homeFavorite, kind: .home)
                        }
                    )
                    .swipeActions(edge: .trailing) {
                        Button("Sil", role: .destructive) {
                            viewModel.removeFavorite(homeFavorite, kind: .home)
                        }
                    }
                }

                if let workFavorite = viewModel.workFavorite {
                    FavoriteRow(
                        result: workFavorite,
                        kind: .work,
                        eta: etaStore.minutes[workFavorite.etaKey()],
                        selectAction: {
                            selectFavorite(workFavorite)
                        },
                        editAction: {
                            editFavorite(workFavorite, kind: .work)
                        }
                    )
                    .swipeActions(edge: .trailing) {
                        Button("Sil", role: .destructive) {
                            viewModel.removeFavorite(workFavorite, kind: .work)
                        }
                    }
                }

                ForEach(viewModel.favorites) { favorite in
                    FavoriteRow(
                        result: favorite,
                        kind: .regular,
                        eta: etaStore.minutes[favorite.etaKey()],
                        selectAction: {
                            selectFavorite(favorite)
                        },
                        editAction: {
                            editFavorite(favorite, kind: .regular)
                        }
                    )
                    .swipeActions(edge: .trailing) {
                        Button("Sil", role: .destructive) {
                            viewModel.removeFavorite(favorite, kind: .regular)
                        }
                    }
                }
            }

            Button {
                addFavorite()
            } label: {
                Label("Favorilere Ekle", systemImage: "plus")
                    .font(.subheadline.weight(.semibold))
            }
        } header: {
            Text("Favoriler")
        }
    }

    /// Opens the map picker with no favorite attached, so saving appends a new entry.
    private func addFavorite() {
        if let onEdit {
            onEdit(.regular, nil)
        } else {
            mapViewModel?.startFavoritePicking(kind: .regular)
            dismiss()
        }
    }
    
    /// Sends the favorite back to the map picker so a new location can replace it.
    private func editFavorite(_ result: SearchResult, kind: FavoriteStorageKind) {
        if let onEdit {
            onEdit(kind, result)
        } else {
            mapViewModel?.startFavoritePicking(kind: kind, editing: result)
            dismiss()
        }
    }

    private func selectFavorite(_ result: SearchResult) {
        if let onSelect = onSelect {
            onSelect(result)
        } else {
            mapViewModel?.selectSearchResult(result)
            dismiss()
        }
    }
    
    // MARK: - Helper Views
    
    /// Mirrors the Android FavoritePlaceRow: leading icon, a weighted title/address column,
    /// then the duration and the edit action on the same baseline.
    private struct FavoriteRow: View {
        let result: SearchResult
        let kind: FavoriteStorageKind
        var eta: Int? = nil
        let selectAction: () -> Void
        let editAction: () -> Void

        var body: some View {
            HStack(spacing: 10) {
                Image(systemName: iconName)
                    .font(.system(size: 16))
                    .foregroundColor(iconColor)
                    .frame(width: 22)

                VStack(alignment: .leading, spacing: 2) {
                    Text(result.name)
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                        .truncationMode(.tail)
                    Text(result.address ?? coordinateString)
                        .font(.caption)
                        .foregroundColor(.secondary)
                        .lineLimit(1)
                        .truncationMode(.tail)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
                .onTapGesture {
                    selectAction()
                }

                if let eta {
                    Text(eta.formattedEta())
                        .font(.subheadline.weight(.bold))
                        .foregroundColor(.blue)
                        .fixedSize(horizontal: true, vertical: false)
                }

                Button("Düzenle", action: editAction)
                    .buttonStyle(BorderlessButtonStyle())
                    .font(.footnote.weight(.semibold))
                    .foregroundColor(.blue)
                    .fixedSize(horizontal: true, vertical: false)
            }
            .padding(.vertical, 6)
        }

        private var iconName: String {
            switch kind {
            case .home: return "house.fill"
            case .work: return "briefcase.fill"
            case .regular: return "bookmark.fill"
            }
        }

        private var iconColor: Color {
            kind == .regular ? Color(red: 1.0, green: 0.31, blue: 0.53) : .primary
        }

        private var coordinateString: String {
            String(format: "%.4f, %.4f", result.coordinate.latitude, result.coordinate.longitude)
        }
    }

    private struct AlertMessage: Identifiable {
        let id = UUID()
        let text: String
    }
}

#Preview {
    FavoritesSheetView(viewModel: FavoritesViewModel())
}
