//
//  RouteLocationsContent.swift
//  Yolbil Navigasyon
//
//  Android `BottomSheetNavigationPreview.BottomSheetNavigationContent` karşılığı.
//  `isCompact` true iken üst kart (portre), false iken sheet içi (yatay) yerleşim.
//

import SwiftUI
import UniformTypeIdentifiers

struct RouteLocationsContent: View {
    @ObservedObject var viewModel: PhoneMapViewModel
    let isCompact: Bool
    let isCompactPhone: Bool

    @State private var draggingStop: RouteStop?

    private var rowHeight: CGFloat { isCompactPhone ? 32 : (isCompact ? 38 : 48) }
    private var rowSpacing: CGFloat { isCompact ? 0 : 8 }
    private var railWidth: CGFloat { isCompactPhone ? 24 : (isCompact ? 28 : 36) }
    private var badgeSize: CGFloat { isCompactPhone ? 16 : (isCompact ? 18 : 22) }
    private var stopBadgeSize: CGFloat { isCompactPhone ? 15 : (isCompact ? 17 : 20) }
    private var badgeIconSize: CGFloat { isCompactPhone ? 10 : (isCompact ? 11 : 14) }
    private var trailingBoxSize: CGFloat { isCompactPhone ? 24 : 28 }
    private var rowFontSize: CGFloat { isCompact ? (isCompactPhone ? 12 : 13) : 14 }
    private var deleteIconSize: CGFloat { isCompactPhone ? 15 : (isCompact ? 17 : 22) }
    private var swapIconSize: CGFloat { isCompactPhone ? 16 : (isCompact ? 18 : 25) }

    private var stops: [RouteStop] { viewModel.intermediateStops }
    private var hasDestination: Bool { viewModel.selectedDestination != nil }
    private var totalLocations: Int { 1 + stops.count + (hasDestination ? 1 : 0) }
    private var isTwoLocations: Bool { totalLocations == 2 }
    private var reserveTrailingSpace: Bool { !isTwoLocations }
    private var showDragHandles: Bool { totalLocations >= 3 }

    var body: some View {
        HStack(alignment: .top, spacing: isCompact ? 4 : 8) {
            locationRail
            locationRows
        }
        .frame(maxWidth: 500)
    }

    private var locationRail: some View {
        let totalItems = 2 + stops.count
        let totalHeight = rowHeight * CGFloat(totalItems) + rowSpacing * CGFloat(totalItems - 1)

        return ZStack(alignment: .top) {
            Path { path in
                path.move(to: CGPoint(x: railWidth / 2, y: rowHeight / 2))
                path.addLine(to: CGPoint(x: railWidth / 2, y: totalHeight - rowHeight / 2))
            }
            .stroke(AppColors.locationLine, style: StrokeStyle(lineWidth: 2, dash: [4, 4]))
            .frame(width: railWidth, height: totalHeight)

            VStack(spacing: rowSpacing) {
                badge(color: AppColors.green500, size: badgeSize) {
                    Image("location")
                        .renderingMode(.template)
                        .resizable()
                        .scaledToFit()
                        .frame(width: badgeIconSize, height: badgeIconSize)
                        .foregroundColor(.white)
                }

                ForEach(Array(stops.enumerated()), id: \.element.id) { index, _ in
                    badge(color: AppColors.primary500, size: stopBadgeSize) {
                        Text("\(index + 1)")
                            .font(.system(size: isCompactPhone ? 8 : (isCompact ? 9 : 11), weight: .bold))
                            .foregroundColor(.white)
                    }
                }

                if hasDestination {
                    badge(color: AppColors.blue500, size: badgeSize) {
                        Image("finish")
                            .renderingMode(.template)
                            .resizable()
                            .scaledToFit()
                            .frame(width: badgeIconSize, height: badgeIconSize)
                            .foregroundColor(.white)
                    }
                }
            }
        }
        .frame(width: railWidth, height: totalHeight, alignment: .top)
    }

    private func badge<Content: View>(color: Color, size: CGFloat,
                                      @ViewBuilder content: () -> Content) -> some View {
        ZStack {
            Circle()
                .fill(color)
                .frame(width: size, height: size)
            content()
        }
        .frame(width: railWidth, height: rowHeight)
    }

    private var locationRows: some View {
        VStack(spacing: rowSpacing) {
            locationRow(
                text: viewModel.startPointDisplayName,
                textColor: AppColors.green500,
                showDragHandle: false,
                onTap: { viewModel.beginEditingStart() }
            ) {
                AnyView(
                    Image("location")
                        .renderingMode(.template)
                        .resizable()
                        .scaledToFit()
                        .frame(
                            width: isCompactPhone ? 15 : 18,
                            height: isCompactPhone ? 15 : 18
                        )
                        .foregroundColor(AppColors.green500)
                )
            }

            if isCompact { rowDivider }

            ForEach(Array(stops.enumerated()), id: \.element.id) { _, stop in
                locationRow(
                    text: stop.name,
                    placeholder: String(localized: "Durak Ekle", bundle: LanguageChangeHelper.bundle),
                    textColor: AppColors.neutral900,
                    showDragHandle: showDragHandles,
                    stopForDrag: stop,
                    onTap: { viewModel.beginEditingStop(stop) }
                ) {
                    AnyView(
                        Group {
                            if totalLocations > 2 {
                                Button {
                                    viewModel.removeIntermediateStop(stop)
                                } label: {
                                    Image(systemName: "trash")
                                        .font(.system(size: deleteIconSize))
                                        .foregroundColor(AppColors.red500)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    )
                }

                if isCompact { rowDivider }
            }

            locationRow(
                text: viewModel.destinationDisplayName,
                placeholder: String(localized: "Varış Noktası Seçin", bundle: LanguageChangeHelper.bundle),
                textColor: AppColors.blue500,
                showDragHandle: showDragHandles && hasDestination,
                stopForDrag: viewModel.combinedStops.last,
                onTap: { viewModel.beginEditingDestination() }
            ) {
                AnyView(destinationTrailing)
            }
        }
    }

    @ViewBuilder
    private var destinationTrailing: some View {
        if isTwoLocations && hasDestination {
            Button {
                viewModel.toggleRouteDirection()
            } label: {
                Image("vector")
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .frame(width: swapIconSize, height: swapIconSize)
                    .foregroundColor(AppColors.blue500)
            }
            .buttonStyle(.plain)
        } else if totalLocations > 2 && hasDestination {
            Button {
                if let lastStop = viewModel.intermediateStops.last {
                    viewModel.promoteStopToDestination(lastStop)
                }
            } label: {
                Image(systemName: "trash")
                    .font(.system(size: deleteIconSize))
                    .foregroundColor(AppColors.red500)
            }
            .buttonStyle(.plain)
        }
    }

    private var rowDivider: some View {
        Rectangle()
            .fill(AppColors.neutral300)
            .frame(height: 1)
            .padding(.horizontal, 8)
    }

    private func locationRow(text: String,
                             placeholder: String = "",
                             textColor: Color,
                             showDragHandle: Bool,
                             stopForDrag: RouteStop? = nil,
                             onTap: @escaping () -> Void,
                             @ViewBuilder trailing: () -> AnyView) -> some View {
        HStack(spacing: 0) {
            HStack(spacing: 0) {
                Text(text.isEmpty ? placeholder : text)
                    .font(.system(size: rowFontSize, weight: .medium))
                    .foregroundColor(text.isEmpty ? AppColors.neutral500 : textColor)
                    .lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: .leading)

                trailing()
                    .frame(width: trailingBoxSize, height: trailingBoxSize)
            }
            .padding(.leading, isCompact ? 8 : 14)
            .padding(.trailing, isCompact ? 4 : 8)
            .frame(height: rowHeight)
            .background(
                Group {
                    if !isCompact {
                        RoundedRectangle(cornerRadius: rowHeight / 2)
                            .stroke(AppColors.primary500, lineWidth: 1)
                    }
                }
            )
            .contentShape(Rectangle())
            .onTapGesture(perform: onTap)

            if showDragHandle || reserveTrailingSpace {
                Spacer().frame(width: 8)
            }

            if showDragHandle, let stopForDrag {
                dragHandle(for: stopForDrag)
            } else if reserveTrailingSpace {
                Spacer().frame(width: 40)
            }
        }
        .frame(height: rowHeight)
    }

    private func dragHandle(for stop: RouteStop) -> some View {
        VStack(spacing: 3) {
            ForEach(0..<3, id: \.self) { _ in
                RoundedRectangle(cornerRadius: 1.5)
                    .fill(AppColors.neutral600)
                    .frame(width: 20, height: 3)
            }
        }
        .frame(width: 40, height: rowHeight)
        .contentShape(Rectangle())
        .opacity(draggingStop?.id == stop.id ? 0.5 : 1.0)
        .onDrag {
            draggingStop = stop
            return NSItemProvider(object: stop.id.uuidString as NSString)
        }
        .onDrop(
            of: [UTType.text],
            delegate: RouteStopReorderDropDelegate(
                target: stop,
                viewModel: viewModel,
                dragging: $draggingStop
            )
        )
    }
}

struct RouteStopReorderDropDelegate: DropDelegate {
    let target: RouteStop
    let viewModel: PhoneMapViewModel
    @Binding var dragging: RouteStop?

    func dropEntered(info: DropInfo) {
        guard let dragging, dragging.id != target.id else { return }
        withAnimation(.easeInOut(duration: 0.18)) {
            viewModel.moveCombinedStopLive(fromId: dragging.id, toId: target.id)
        }
    }

    func dropUpdated(info: DropInfo) -> DropProposal? {
        DropProposal(operation: .move)
    }

    func performDrop(info: DropInfo) -> Bool {
        dragging = nil
        viewModel.finishStopReorder()
        return true
    }
}
