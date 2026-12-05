//
//  RoutePreviewTopCard.swift
//  Yolbil Navigasyon
//
//  Android `MapScreenScaffoldHost.RouteLocationsTopCard` karşılığı.
//

import SwiftUI

struct RoutePreviewTopCard: View {
    @ObservedObject var viewModel: PhoneMapViewModel

    /// Kartın ekrandaki alt sınırını bildirir; önizleme kamerası bunu kullanır.
    var onBottomChange: (CGFloat) -> Void

    private var isCompactPhone: Bool { UIScreen.main.bounds.height < 700 }

    var body: some View {
        RouteLocationsContent(
            viewModel: viewModel,
            isCompact: true,
            isCompactPhone: isCompactPhone
        )
        .padding(.horizontal, isCompactPhone ? 6 : 8)
        .padding(.vertical, isCompactPhone ? 3 : 6)
        .frame(maxWidth: .infinity)
        .background(
            RoundedRectangle(cornerRadius: isCompactPhone ? 14 : 16)
                .fill(AppColors.neutral50.opacity(0.98))
                .shadow(color: .black.opacity(0.18), radius: 10, x: 0, y: 3)
        )
        .frame(maxWidth: 560)
        .padding(.horizontal, 12)
        .padding(.vertical, isCompactPhone ? 3 : 6)
        .background(
            GeometryReader { proxy in
                Color.clear.preference(
                    key: RoutePreviewCardBottomKey.self,
                    value: proxy.frame(in: .global).maxY
                )
            }
        )
        .onPreferenceChange(RoutePreviewCardBottomKey.self, perform: onBottomChange)
    }
}

private struct RoutePreviewCardBottomKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}
