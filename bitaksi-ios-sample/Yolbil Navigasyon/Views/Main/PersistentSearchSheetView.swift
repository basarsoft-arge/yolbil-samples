//
//  PersistentSearchSheetView.swift
//  Yolbil Navigasyon
//

import SwiftUI

private struct TopRoundedSheetShape: Shape {
    let radius: CGFloat

    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: 0, y: rect.height))
        path.addLine(to: CGPoint(x: 0, y: radius))
        path.addQuadCurve(
            to: CGPoint(x: radius, y: 0),
            control: CGPoint(x: 0, y: 0)
        )
        path.addLine(to: CGPoint(x: rect.width - radius, y: 0))
        path.addQuadCurve(
            to: CGPoint(x: rect.width, y: radius),
            control: CGPoint(x: rect.width, y: 0)
        )
        path.addLine(to: CGPoint(x: rect.width, y: rect.height))
        path.addLine(to: CGPoint(x: 0, y: rect.height))
        path.closeSubpath()
        return path
    }
}

struct PersistentSearchSheetView: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel

    @Binding var isShowingPOICategories: Bool
    @Binding var isPOISearching: Bool

    @State private var isSheetExpanded = false
    @State private var isCategoriesExpanded = false
    @State private var dragOffset: CGFloat = 0

    let onPOICategoryTap: () -> Void
    let onPOICategorySelected: (POICategory) -> Void
    let onActivateSearch: () -> Void
    let onFavoritesTap: () -> Void
    let onThemeTap: () -> Void
    let onSettingsTap: () -> Void

    /// Sheet'in kapali haldeyken ekranin altindan kapladigi yukseklik.
    /// `MainMapView` butonlarin bu yuksekligin ustunde kalmasi icin okur.
    static func compactHeight(for screenHeight: CGFloat) -> CGFloat {
        return min(max(screenHeight * 0.26, 210), 240)
    }

    private static var landscapeCompactHeight: CGFloat {
        LandscapeSheetLayout.isTablet ? 220 : 175
    }

    private func expandedHeight(for screenHeight: CGFloat) -> CGFloat {
        return min(max(screenHeight * 0.55, 380), screenHeight * 0.75)
    }

    var body: some View {
        GeometryReader { proxy in
            let screenHeight = proxy.size.height
            let bottomInset = proxy.safeAreaInsets.bottom
            let isLandscape = proxy.size.width > proxy.size.height
            let cHeight = isLandscape ? Self.landscapeCompactHeight : Self.compactHeight(for: screenHeight)
            let eHeight = expandedHeight(for: screenHeight)
            
            let baseOffset = isSheetExpanded ? 0 : (eHeight - cHeight)
            let totalOffset = baseOffset + dragOffset

            VStack(spacing: 0) {
                VStack(spacing: 10) {
                    Capsule()
                        .fill(Color.secondary.opacity(0.35))
                        .frame(width: 42, height: 5)
                        .padding(.top, 8)

                    SearchBarView(
                        mapViewModel: mapViewModel,
                        onPOICategoryTap: {
                            onPOICategoryTap()
                        },
                        onSettingsTap: onSettingsTap,
                        onActivateSearch: onActivateSearch,
                        isEditable: false,
                        showSettingsButton: true,
                        horizontalPadding: 0,
                        topPadding: 0
                    )
                }
                .contentShape(Rectangle())
                .gesture(
                    // `.global`: view `offset` ile kaydigi icin `.local` olcum titretiyordu.
                    DragGesture(coordinateSpace: .global)
                        .onChanged { value in
                            let translation = value.translation.height
                            if isSheetExpanded {
                                dragOffset = max(0, translation)
                            } else {
                                // Acik konumun otesine cekilirse sheet'in alt kenari ekrandan ayrilir.
                                dragOffset = min(0, max(translation, -(eHeight - cHeight)))
                            }
                        }
                        .onEnded { value in
                            let translation = value.translation.height
                            let threshold: CGFloat = 50
                            
                            withAnimation(.spring(response: 0.35, dampingFraction: 0.86)) {
                                if isSheetExpanded {
                                    if translation > threshold {
                                        isSheetExpanded = false
                                        isCategoriesExpanded = false
                                    }
                                } else {
                                    if translation < -threshold {
                                        isSheetExpanded = true
                                        isCategoriesExpanded = true
                                    }
                                }
                                dragOffset = 0
                            }
                        }
                )
                .padding(.horizontal, 16)
                .padding(.top, 0)

                VStack(spacing: 0) {
                    inlinePOICategoryGrid(eHeight: eHeight)
                }
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, max(10, bottomInset))

                Spacer(minLength: 0)
            }
            .frame(maxWidth: LandscapeSheetLayout.width(isLandscape: isLandscape, isSearchSheet: true))
            .frame(height: eHeight + bottomInset, alignment: .top)
            .background(
                TopRoundedSheetShape(radius: 28)
                    .fill(Color(.systemBackground))
                    .shadow(color: .black.opacity(0.16), radius: 20, x: 0, y: -4)
            )
            .offset(y: totalOffset)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
            .onAppear {
                if isLandscape && LandscapeSheetLayout.isTablet { isSheetExpanded = true }
            }
            .onChange(of: isLandscape) { landscape in
                withAnimation(.spring(response: 0.35, dampingFraction: 0.86)) {
                    isSheetExpanded = landscape && LandscapeSheetLayout.isTablet
                    if !isSheetExpanded { isCategoriesExpanded = false }
                    dragOffset = 0
                }
            }
        }
        .ignoresSafeArea()
        .animation(.spring(response: 0.35, dampingFraction: 0.86), value: isShowingPOICategories)
        .animation(.spring(response: 0.35, dampingFraction: 0.86), value: isSheetExpanded)
        .animation(.spring(response: 0.35, dampingFraction: 0.86), value: isCategoriesExpanded)
        .transition(.move(edge: .bottom).combined(with: .opacity))
        .onAppear {
            mapViewModel.loadSearchHistory()
        }
    }

    private func inlinePOICategoryGrid(eHeight: CGFloat) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if isPOISearching {
                HStack {
                    Spacer()
                    ProgressView()
                        .scaleEffect(0.85)
                    Spacer()
                }
            }

            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    if isCategoriesExpanded {
                        LazyVGrid(
                            columns: Array(repeating: GridItem(.flexible(), spacing: 12), count: 4),
                            spacing: 14
                        ) {
                            ForEach(POICategory.allCases) { category in
                                categoryButton(for: category)
                            }
                            
                            Button {
                                withAnimation(.spring(response: 0.35, dampingFraction: 0.86)) {
                                    isCategoriesExpanded = false
                                }
                            } label: {
                                VStack(spacing: 8) {
                                    ZStack {
                                        Circle()
                                            .fill(Color.red)
                                            .frame(width: 46, height: 46)

                                        Image(systemName: "xmark")
                                            .font(.system(size: 18, weight: .bold))
                                            .foregroundColor(.white)
                                    }

                                    Text("Daha Az")
                                        .font(.system(size: 11))
                                        .foregroundColor(.primary)
                                        .lineLimit(1)
                                        .minimumScaleFactor(0.75)
                                }
                                .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.plain)
                        }
                        .padding(.top, 2)
                    } else {
                        HStack(spacing: 0) {
                            ForEach(Array(POICategory.allCases.prefix(4))) { category in
                                categoryButton(for: category)
                            }

                            Button {
                                withAnimation(.spring(response: 0.35, dampingFraction: 0.86)) {
                                    isCategoriesExpanded = true
                                    isSheetExpanded = true
                                }
                            } label: {
                                VStack(spacing: 4) {
                                    ZStack {
                                        Circle()
                                            .fill(Color(hex: "#90CAF9"))
                                            .frame(width: 48, height: 48)

                                        Image(systemName: "plus")
                                            .font(.system(size: 24, weight: .bold))
                                            .foregroundColor(.white)
                                    }

                                    Text("Daha Fazla")
                                        .font(.system(size: 12, weight: .medium))
                                        .foregroundColor(.primary)
                                        .lineLimit(1)
                                        .truncationMode(.tail)
                                        .frame(width: 60)
                                }
                                .frame(maxWidth: .infinity)
                            }
                            .buttonStyle(.plain)
                            .disabled(isPOISearching)
                        }
                    }
                    
                    if !mapViewModel.searchHistory.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Geçmiş Aramalar")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.secondary)
                                .padding(.leading, 4)
                                .padding(.top, 8)

                            Divider()

                            VStack(alignment: .leading, spacing: 0) {
                                ForEach(mapViewModel.searchHistory.prefix(3)) { item in
                                    historyRow(for: item)
                                }
                            }
                        }
                    }
                }
            }
            .frame(maxHeight: eHeight - 120)
        }
    }

    private func categoryButton(for category: POICategory) -> some View {
        Button {
            onPOICategorySelected(category)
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
                    .foregroundColor(.primary)
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .frame(width: 60)
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
        .disabled(isPOISearching)
    }

    private func historyRow(for item: SearchResult) -> some View {
        Button {
            mapViewModel.selectSearchResult(item)
        } label: {
            HStack(spacing: 10) {
                Image(systemName: "clock")
                    .font(.system(size: 14))
                    .foregroundColor(.blue)
                
                let text = [item.name, item.address].compactMap { $0 }.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.joined(separator: " • ")
                
                Text(text)
                    .font(.system(size: 13))
                    .foregroundColor(.primary)
                    .lineLimit(1)
                
                Spacer()
            }
            .padding(.vertical, 8)
            .padding(.horizontal, 4)
        }
        .buttonStyle(.plain)
    }
}
