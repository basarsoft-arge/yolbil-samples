//
//  NavFavoritesSheetView.swift
//  Yolbil Navigasyon
//
//  Nav sırasında 4-dot categories butonuyla açılan "Favoriler" sheet'i (Android parity).
//

import SwiftUI

struct NavFavoritesSheetView: View {
    @ObservedObject var mapViewModel: PhoneMapViewModel
    var onCategorySelected: (POICategory) -> Void
    var onHistorySelected: (SearchResult) -> Void
    var onClose: () -> Void

    @State private var showAllCategories: Bool = false

    private var favoriteCategories: [POICategory] {
        Array(POICategory.allCases.prefix(4))
    }

    private var remainingCategories: [POICategory] {
        Array(POICategory.allCases.dropFirst(4))
    }

    private let compactColumns: [GridItem] = Array(repeating: GridItem(.flexible(), spacing: 12), count: 5)

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            header

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    LazyVGrid(columns: compactColumns, alignment: .center, spacing: 12) {
                        ForEach(favoriteCategories) { category in
                            categoryButton(category)
                        }
                        expandCollapseButton
                    }

                    if showAllCategories, !remainingCategories.isEmpty {
                        Divider()

                        LazyVGrid(columns: compactColumns, alignment: .center, spacing: 12) {
                            ForEach(remainingCategories) { category in
                                categoryButton(category)
                            }
                        }
                    }

                    if !mapViewModel.searchHistory.isEmpty {
                        Text("Arama Geçmişi")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(.primary)
                            .padding(.top, 4)

                        Divider()

                        VStack(alignment: .leading, spacing: 0) {
                            ForEach(mapViewModel.searchHistory.prefix(4)) { item in
                                historyRow(for: item)
                                if item.id != mapViewModel.searchHistory.prefix(4).last?.id {
                                    Divider()
                                        .padding(.leading, 32)
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)
                .padding(.bottom, 20)
            }
        }
        .padding(.top, 8)
        .background(Color(UIColor.systemBackground))
    }

    private var header: some View {
        HStack(alignment: .center) {
            Text("Favoriler")
                .font(.system(size: 20, weight: .bold))
                .foregroundColor(.primary)

            Spacer()

            Button(action: onClose) {
                Image(systemName: "xmark")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundColor(AppColors.red600)
                    .frame(width: 32, height: 32)
                    .background(Circle().fill(AppColors.red200))
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 8)
        .padding(.bottom, 4)
    }

    @ViewBuilder
    private func categoryButton(_ category: POICategory) -> some View {
        Button {
            UISelectionFeedbackGenerator().selectionChanged()
            onCategorySelected(category)
        } label: {
            VStack(spacing: 6) {
                ZStack {
                    Circle()
                        .fill(Color(hex: category.iconColorHex))
                        .frame(width: 48, height: 48)

                    CategoryIconView(iconName: category.iconName, size: 22)
                        .foregroundColor(.white)
                }

                Text(category.displayName)
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(.primary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }
            .frame(maxWidth: 60)
        }
    }

    private var expandCollapseButton: some View {
        Button {
            withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) {
                showAllCategories.toggle()
            }
        } label: {
            VStack(spacing: 6) {
                ZStack {
                    Circle()
                        .fill(Color(red: 0.565, green: 0.792, blue: 0.976))
                        .frame(width: 48, height: 48)

                    Image(systemName: showAllCategories ? "xmark" : "plus")
                        .font(.system(size: 20, weight: .bold))
                        .foregroundColor(.white)
                }

                Text(showAllCategories ? "Daha Az" : "Daha Fazla")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundColor(.primary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }
            .frame(maxWidth: 60)
        }
    }

    private func historyRow(for item: SearchResult) -> some View {
        Button {
            onHistorySelected(item)
        } label: {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: "clock.arrow.circlepath")
                    .font(.system(size: 16, weight: .medium))
                    .foregroundColor(AppColors.primary500)
                    .frame(width: 20, alignment: .center)
                    .padding(.top, 2)

                VStack(alignment: .leading, spacing: 2) {
                    let title = [item.poiadi, item.name].compactMap { $0?.trimmingCharacters(in: .whitespaces) }
                        .first(where: { !$0.isEmpty }) ?? item.name

                    Text(title)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(.primary)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)

                    if let addr = item.address?.trimmingCharacters(in: .whitespaces), !addr.isEmpty {
                        Text(addr)
                            .font(.system(size: 12))
                            .foregroundColor(.secondary)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                    }
                }

                Spacer()
            }
            .padding(.vertical, 10)
        }
        .buttonStyle(.plain)
    }
}

#Preview {
    NavFavoritesSheetView(
        mapViewModel: PhoneMapViewModel(),
        onCategorySelected: { _ in },
        onHistorySelected: { _ in },
        onClose: {}
    )
}
