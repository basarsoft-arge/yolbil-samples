//
//  IncidentReportSheetView.swift
//  Yolbil Navigasyon
//
//  Yol durumu (kaza / yol çalışması vb.) bildirim sheet'i - Android IncidentSelectionSheet + IncidentConfirmSheet parity
//

import SwiftUI

struct IncidentReportSheetView: View {
    @ObservedObject var viewModel: PhoneMapViewModel
    var onClose: () -> Void

    /// Android IncidentSelectionSheet ile aynı: seçenekler ikili satırlara bölünür.
    /// LazyVGrid yerine sabit satırlar; kartlar sheet ile aynı layout pass'inde ölçülür.
    private static let optionRows: [[IncidentType]] = stride(
        from: 0,
        to: IncidentType.reportableTypes.count,
        by: 2
    ).map { start in
        Array(IncidentType.reportableTypes[start..<min(start + 2, IncidentType.reportableTypes.count)])
    }

    var body: some View {
        Group {
            if let pending = viewModel.pendingIncidentType {
                confirmationView(for: pending)
                    .transition(.opacity.combined(with: .move(edge: .trailing)))
            } else {
                selectionView
                    .transition(.opacity.combined(with: .move(edge: .leading)))
            }
        }
    }

    // MARK: - Selection (kategori grid)

    private var selectionView: some View {
        VStack(alignment: .leading, spacing: 20) {
            selectionHeader

            VStack(spacing: 20) {
                ForEach(Self.optionRows, id: \.self) { rowItems in
                    HStack(spacing: 12) {
                        ForEach(rowItems) { type in
                            IncidentCard(type: type) {
                                UISelectionFeedbackGenerator().selectionChanged()
                                withAnimation(.easeInOut(duration: 0.25)) {
                                    viewModel.selectIncidentType(type)
                                }
                            }
                        }
                    }
                }
            }
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 16)
    }

    private var selectionHeader: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Yol Durumu Bildir")
                    .font(.system(size: 20, weight: .bold))
                    .foregroundColor(AppColors.neutral900)

                Text("Sadece güvenliyse dokunun.")
                    .font(.system(size: 14, weight: .regular))
                    .foregroundColor(AppColors.neutral600)
            }

            Spacer()

            Button(action: onClose) {
                Image("ic_close")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 32, height: 32)
            }
        }
    }

    // MARK: - Confirmation

    private func confirmationView(for type: IncidentType) -> some View {
        VStack(spacing: 16) {
            Image(type.iconAssetName)
                .renderingMode(.original)
                .resizable()
                .scaledToFit()
                .frame(width: 40, height: 40)

            Text("\(type.title) bildirilsin mi?")
                .font(.system(size: 18, weight: .semibold))
                .foregroundColor(AppColors.neutral900)
                .multilineTextAlignment(.center)

            HStack(spacing: 12) {
                Button {
                    UISelectionFeedbackGenerator().selectionChanged()
                    withAnimation(.easeInOut(duration: 0.25)) {
                        viewModel.pendingIncidentType = nil
                    }
                } label: {
                    Text("Gönderme")
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(AppColors.neutral700)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(
                            RoundedRectangle(cornerRadius: 14)
                                .stroke(AppColors.neutral400, lineWidth: 1)
                        )
                }
                .disabled(viewModel.isIncidentSubmitting)

                Button {
                    viewModel.submitIncidentReport()
                } label: {
                    HStack(spacing: 8) {
                        if viewModel.isIncidentSubmitting {
                            ProgressView()
                                .progressViewStyle(CircularProgressViewStyle(tint: .white))
                                .scaleEffect(0.85)
                        }
                        Text(viewModel.isIncidentSubmitting ? "Gönderiliyor..." : "Gönder")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundColor(.white)
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 46)
                    .background(
                        RoundedRectangle(cornerRadius: 14)
                            .fill(AppColors.primary500)
                            .opacity(viewModel.isIncidentSubmitting ? 0.75 : 1.0)
                    )
                }
                .disabled(viewModel.isIncidentSubmitting)
            }
            .padding(.top, 4)
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 16)
        .frame(maxWidth: .infinity)
    }
}

private struct IncidentCard: View {
    let type: IncidentType
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 0) {
                Spacer(minLength: 0)
                Image(type.iconAssetName)
                    .renderingMode(.original)
                    .resizable()
                    .scaledToFit()
                    .frame(width: 48, height: 48)
                Spacer(minLength: 0)
                Text(type.title)
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(AppColors.neutral900)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                Spacer(minLength: 0)
            }
            .padding(16)
            .frame(maxWidth: .infinity)
            .frame(height: 110)
            .background(
                RoundedRectangle(cornerRadius: 24)
                    .fill(AppColors.neutral200)
            )
        }
    }
}

#Preview {
    IncidentReportSheetView(viewModel: PhoneMapViewModel(), onClose: {})
}
