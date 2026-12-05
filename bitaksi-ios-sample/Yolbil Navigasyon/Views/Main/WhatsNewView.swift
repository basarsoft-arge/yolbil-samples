//
//  WhatsNewView.swift
//  Yolbil Navigasyon
//

import SwiftUI

struct WhatsNewView: View {
    let releaseNote: ReleaseNoteDTO
    let onDismiss: () -> Void

    @State private var listContentHeight: CGFloat = 1

    var body: some View {
        GeometryReader { geometry in
            let isLandscape = geometry.size.width > geometry.size.height

            ZStack {
                Color.black.opacity(0.45)
                    .ignoresSafeArea()
                    .contentShape(Rectangle())
                    .onTapGesture(perform: onDismiss)

                card(isLandscape: isLandscape, availableSize: geometry.size)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .transition(.opacity)
    }

    private func card(isLandscape: Bool, availableSize: CGSize) -> some View {
        let cardWidth = isLandscape
            ? min(availableSize.width * 0.72, 680)
            : min(availableSize.width * 0.90, 520)
        let maximumCardHeight = availableSize.height * 0.92
        let contentPadding: CGFloat = isLandscape ? 14 : 20
        let listMaximumHeight = isLandscape
            ? max(80, maximumCardHeight - 154)
            : min(280, max(120, maximumCardHeight - 184))

        return VStack(spacing: 0) {
            header(isCompact: isLandscape)

            divider
                .padding(.top, isLandscape ? 10 : 16)
                .padding(.bottom, isLandscape ? 4 : 8)

            ScrollView {
                VStack(spacing: 0) {
                    ForEach(Array(releaseNote.items.enumerated()), id: \.offset) { _, item in
                        releaseNoteRow(item, isCompact: isLandscape)
                    }
                }
                .background {
                    GeometryReader { contentGeometry in
                        Color.clear.preference(
                            key: ReleaseNoteListHeightKey.self,
                            value: contentGeometry.size.height
                        )
                    }
                }
            }
            .frame(height: min(listContentHeight, listMaximumHeight))
            .onPreferenceChange(ReleaseNoteListHeightKey.self) { height in
                listContentHeight = max(height, 1)
            }

            divider
                .padding(.top, isLandscape ? 8 : 12)
                .padding(.bottom, isLandscape ? 4 : 8)

            Button(action: onDismiss) {
                Text("Tamam")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: isLandscape ? 42 : 48)
                    .background(AppColors.primary500)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .buttonStyle(.plain)
        }
        .padding(contentPadding)
        .fixedSize(horizontal: false, vertical: true)
        .frame(width: cardWidth)
        .background(AppColors.neutral50)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .shadow(color: .black.opacity(0.22), radius: 16, y: 8)
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .onTapGesture { }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(releaseNote.title)
    }

    private func header(isCompact: Bool) -> some View {
        HStack(spacing: 12) {
            ZStack {
                Circle()
                    .fill(AppColors.primary500.opacity(0.16))

                Image(systemName: "sparkles")
                    .font(.system(size: isCompact ? 18 : 22, weight: .medium))
                    .foregroundStyle(AppColors.primary500)
            }
            .frame(width: isCompact ? 36 : 44, height: isCompact ? 36 : 44)

            VStack(alignment: .leading, spacing: isCompact ? 4 : 6) {
                Text(releaseNote.title)
                    .font(.system(size: isCompact ? 16 : 18, weight: .bold))
                    .foregroundStyle(AppColors.neutral900)
                    .lineLimit(2)

                Text("Sürüm \(releaseNote.version)")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(AppColors.primary500)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(AppColors.primary500.opacity(0.12))
                    .clipShape(Capsule())
            }

            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func releaseNoteRow(_ text: String, isCompact: Bool) -> some View {
        HStack(alignment: .top, spacing: 12) {
            ZStack {
                RoundedRectangle(cornerRadius: 7, style: .continuous)
                    .fill(AppColors.primary500.opacity(0.16))

                Image(systemName: "checkmark")
                    .font(.system(size: isCompact ? 10 : 12, weight: .bold))
                    .foregroundStyle(AppColors.primary500)
            }
            .frame(width: isCompact ? 20 : 22, height: isCompact ? 20 : 22)
            .padding(.top, 1)

            Text(text)
                .font(.system(size: isCompact ? 13 : 14, weight: .medium))
                .foregroundStyle(AppColors.neutral900)
                .lineSpacing(isCompact ? 2 : 3)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.vertical, isCompact ? 3 : 5)
        .accessibilityElement(children: .combine)
    }

    private var divider: some View {
        Rectangle()
            .fill(AppColors.neutral300.opacity(0.5))
            .frame(height: 0.5)
    }
}

private struct ReleaseNoteListHeightKey: PreferenceKey {
    static let defaultValue: CGFloat = 1

    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}
