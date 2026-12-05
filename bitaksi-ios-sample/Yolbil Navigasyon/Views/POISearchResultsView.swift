//
//  POISearchResultsView.swift
//  Yolbil Navigasyon
//
//  View for displaying POI search results sorted by distance - matches Android reference
//

import SwiftUI
import CoreLocation
import UIKit
import SafariServices

/// View for displaying POI search results in a custom draggable overlay
struct POISearchResultsView: View {
    let category: POICategory
    let results: [SearchResult]
    @Binding var isPresented: Bool
    var onNavigate: (SearchResult) -> Void
    var onDismiss: () -> Void
    var selectedFilter: PoiFilterPreset? = nil
    var isFiltering = false
    var onFilter: ((PoiFilterPreset?) -> Void)? = nil

    private let favoriteService = SearchService()
    @State private var favoriteRefreshKey = UUID()

    // Drag and height states
    @GestureState(resetTransaction: Transaction(animation: .spring(response: 0.35, dampingFraction: 0.8)))
    private var dragTranslation: CGFloat = 0
    @State private var currentHeightState: HeightState = .medium
    
    private enum HeightState {
        case minimized, medium, expanded
        
        var height: CGFloat {
            switch self {
            case .minimized: return 140
            case .medium: return UIScreen.main.bounds.height * 0.45
            case .expanded: return UIScreen.main.bounds.height * 0.85
            }
        }
    }

    private var offset: CGFloat {
        if currentHeightState == .expanded && dragTranslation < 0 {
            return dragTranslation * 0.3
        }
        return dragTranslation
    }
    
    var body: some View {
        GeometryReader { geometry in
            let fullHeight = geometry.size.height
            let currentTargetHeight = currentHeightState.height
            // Yukari surukleme sheet'i kaydirmak yerine uzatir; alt kenar ekranin altina sabit kalir.
            let sheetHeight = min(currentTargetHeight - min(offset, 0), fullHeight)

            VStack(spacing: 0) {
                // Drag handle + header
                VStack(spacing: 0) {
                    Capsule()
                        .fill(Color.secondary.opacity(0.3))
                        .frame(width: 40, height: 5)
                        .padding(.top, 8)
                    
                    // Header
                    HStack {
                        Text(category.displayName)
                            .font(.title3)
                            .fontWeight(.bold)
                        
                        Spacer()

                        if let onFilter {
                            Menu {
                                Button("Tüm sonuçlar") { onFilter(nil) }
                                ForEach(PoiFilterPreset.allCases) { filter in
                                    Button(LocalizedStringKey(filter.rawValue)) { onFilter(filter) }
                                }
                            } label: {
                                Label(
                                    selectedFilter.map { LocalizedStringKey($0.rawValue) } ?? "Filtrele",
                                    systemImage: "line.3.horizontal.decrease.circle"
                                )
                            }
                            .disabled(isFiltering)
                        }
                        
                        Button(action: {
                            withAnimation(.spring()) {
                                isPresented = false
                                onDismiss()
                            }
                        }) {
                            Image(systemName: "xmark.circle.fill")
                                .font(.system(size: 24))
                                .foregroundColor(.secondary.opacity(0.5))
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.top, 8)
                    .padding(.bottom, 12)
                }
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
                .gesture(sheetDragGesture)
                
                Divider()
                
                // Results list
                if isFiltering {
                    ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if results.isEmpty {
                    VStack(spacing: 16) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 40))
                            .foregroundColor(.secondary)
                        
                        Text("Sonuç bulunamadı")
                            .font(.headline)
                            .foregroundColor(.secondary)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .contentShape(Rectangle())
                    .gesture(sheetDragGesture)
                } else {
                    ScrollView {
                        LazyVStack(spacing: 0) {
                            ForEach(results) { result in
                                POIResultRow(
                                    result: result,
                                    category: category,
                                    isFavorite: isFavorite(result),
                                    onNavigate: { onNavigate(result) },
                                    onSelect: { onSelect(result) },
                                    onToggleFavorite: { toggleFavorite(result) }
                                )
                                .id("\(result.id)-\(favoriteRefreshKey)")

                                Divider()
                                    .padding(.leading, 60)
                            }
                        }
                        .padding(.bottom, 30) // Extra padding for bottom safety
                    }
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: sheetHeight)
            .background(
                Rectangle()
                    .fill(Color(.systemBackground))
                    .overlay(Material.thin)
            )
            .cornerRadius(20, corners: [.topLeft, .topRight])
            .shadow(color: .black.opacity(0.15), radius: 10, x: 0, y: -5)
            .offset(y: fullHeight - sheetHeight + max(offset, 0)) // Shift it to the bottom
        }
        .edgesIgnoringSafeArea(.bottom)
    }

    /// `.global`: view `offset` ile kaydigi icin `.local` olcum titretiyordu.
    private var sheetDragGesture: some Gesture {
        DragGesture(coordinateSpace: .global)
            .updating($dragTranslation) { value, state, _ in
                state = value.translation.height
            }
            .onEnded { value in
                let velocity = value.predictedEndTranslation.height
                let translation = value.translation.height
                
                withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) {
                    if translation > 100 || velocity > 200 {
                        // Downwards gesture
                        switch currentHeightState {
                        case .expanded: currentHeightState = .medium
                        case .medium: currentHeightState = .minimized
                        case .minimized:
                            isPresented = false
                            onDismiss()
                        }
                    } else if translation < -100 || velocity < -200 {
                        // Upwards gesture
                        switch currentHeightState {
                        case .minimized: currentHeightState = .medium
                        case .medium: currentHeightState = .expanded
                        case .expanded: break
                        }
                    }
                }
            }
    }

    var onSelect: (SearchResult) -> Void

    private func isFavorite(_ result: SearchResult) -> Bool {
        favoriteService.containsFavorite(result, kind: .regular) ||
        favoriteService.containsFavorite(result, kind: .home) ||
        favoriteService.containsFavorite(result, kind: .work)
    }

    private func toggleFavorite(_ result: SearchResult) {
        UISelectionFeedbackGenerator().selectionChanged()
        if isFavorite(result) {
            favoriteService.removeFavorite(result, kind: .regular)
            favoriteService.removeFavorite(result, kind: .home)
            favoriteService.removeFavorite(result, kind: .work)
        } else {
            favoriteService.saveFavorite(result, kind: .regular)
        }
        favoriteRefreshKey = UUID()
    }
}

/// SwiftUI wrapper around SFSafariViewController for in-app web browsing.
private struct SafariView: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> SFSafariViewController {
        SFSafariViewController(url: url)
    }

    func updateUIViewController(_ uiViewController: SFSafariViewController, context: Context) {}
}

/// Individual row for a POI result
struct POIResultRow: View {
    let result: SearchResult
    let category: POICategory
    let isFavorite: Bool
    var onNavigate: () -> Void
    var onSelect: () -> Void

    @State private var websiteURL: IdentifiableURL?
    var onToggleFavorite: () -> Void
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 12) {
                // Category icon
                ZStack {
                    Circle()
                        .fill(Color(hex: result.iconColorHex ?? category.iconColorHex))
                        .frame(width: 40, height: 40)
                    
                    CategoryIconView(iconName: result.iconName ?? category.iconName, size: 18)
                        .foregroundColor(.white)
                }
                
                // Name and address
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(result.name)
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundColor(.primary)
                            .lineLimit(1)

                        if result.isNightPharmacy {
                            Text("Nöbetçi")
                                .font(.system(size: 11, weight: .semibold))
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .foregroundColor(.white)
                                .background(Color(hex: "#D32F2F"))
                                .cornerRadius(6)
                        }
                    }
                    
                    if let address = result.address, !address.isEmpty {
                        Text(address)
                            .font(.system(size: 13))
                            .foregroundColor(.secondary)
                            .lineLimit(1)
                    }

                    // if let dutyText = dutyText(for: result) {
                    //     Text(dutyText)
                    //         .font(.system(size: 12))
                    //         .foregroundColor(Color(hex: "#D32F2F"))
                    //         .lineLimit(1)
                    // }
                }
                
                Spacer()
                
                // Distance
                if let distance = result.distance {
                    Text(formatDistance(distance))
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(Color(hex: "#00BFA5"))
                }
            }
            
            // Action buttons (Android-parity: flat icon+label, Primary500)
            HStack {
                actionButton(icon: "location.fill", title: "Konum") {
                    onNavigate()
                }
                Spacer()
                actionButton(icon: "phone.fill", title: "Ara") {
                    call(result.phone)
                }
                Spacer()
                actionButton(icon: "globe", title: "Web") {
                    guard let websiteString = result.website?.trimmingCharacters(in: .whitespacesAndNewlines),
                          !websiteString.isEmpty,
                          let url = normalizedWebsiteURL(websiteString) else { return }
                    websiteURL = IdentifiableURL(url)
                }
                Spacer()
            }
            .padding(.leading, 52)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 14)
        .contentShape(Rectangle())
        .onTapGesture {
            onSelect()
        }
        .sheet(item: $websiteURL) { identifiable in
            SafariView(url: identifiable.url)
                .ignoresSafeArea()
        }
    }

    private func normalizedWebsiteURL(_ raw: String) -> URL? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let prefixed = trimmed.lowercased().hasPrefix("http") ? trimmed : "https://\(trimmed)"
        return URL(string: prefixed)
    }
    
    @ViewBuilder
    private func actionButton(icon: String, title: LocalizedStringKey, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.system(size: 14))
                Text(title)
                    .font(.system(size: 13))
            }
            .foregroundColor(AppColors.controlAccent)
        }
        .buttonStyle(.plain)
    }
    
    private func formatDistance(_ meters: Double) -> String {
        if meters < 1000 {
            return String(format: "%.0fm", meters)
        } else {
            return String(format: "%.1fkm", meters / 1000)
        }
    }

    // private func dutyText(for result: SearchResult) -> String? {
    //     guard result.isNightPharmacy else { return nil }

    //     let start = result.dutyStart?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    //     let end = result.dutyEnd?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""

    //     if !start.isEmpty && !end.isEmpty {
    //         return "Nöbet: \(start) - \(end)"
    //     }
    //     if !start.isEmpty {
    //         return "Nöbet başlangıç: \(start)"
    //     }
    //     if !end.isEmpty {
    //         return "Nöbet bitiş: \(end)"
    //     }
    //     return nil
    // }

    private func call(_ phone: String?) {
        let digits = phone?.filter { $0.isNumber } ?? ""
        guard !digits.isEmpty,
              let url = URL(string: "tel://\(digits)"),
              UIApplication.shared.canOpenURL(url) else {
            return
        }

        UIApplication.shared.open(url)
    }
}

private extension View {
    func cornerRadius(_ radius: CGFloat, corners: UIRectCorner) -> some View {
        clipShape(RoundedCorner(radius: radius, corners: corners))
    }
}

private struct IdentifiableURL: Identifiable {
    let id: String
    let url: URL

    init(_ url: URL) {
        self.id = url.absoluteString
        self.url = url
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
