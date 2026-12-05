//
//  GatewayGuidanceCards.swift
//  Yolbil Navigasyon
//
//  Manevra, tabela, şerit ve yol uyarısı kartları.
//

import SwiftUI

// MARK: - Sabit renkler
//
// Tabela renkleri temadan bağımsızdır.

private enum GatewayInk {
    static let cardTop = Color(hex: 0x172F46)
    static let cardBottom = Color(hex: 0x102235)
    static let cardSecondaryText = Color(hex: 0xB9CBDD)
    static let boardTop = Color(hex: 0x0861B5)
    static let boardBottom = Color(hex: 0x03458B)
    static let boardBorder = Color(hex: 0xE3F2FF)
    static let strip = Color(hex: 0x102235)
    static let laneHighlight = Color(hex: 0x4CA6FF)
    static let laneInactive = Color(hex: 0x65768A)
}

extension Color {
    init(hex: UInt32) {
        self.init(.sRGB,
                  red: Double((hex >> 16) & 0xFF) / 255,
                  green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255,
                  opacity: 1)
    }
}


// MARK: - Genişlik ölçer
//
// Kart yüksekliğini değiştirmeden kullanılabilir genişliği ölçer.

private struct GatewayWidthKey: PreferenceKey {
    static var defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) {
        value = max(value, nextValue())
    }
}

private extension View {
    func gatewayReadWidth(_ width: Binding<CGFloat>) -> some View {
        background(
            GeometryReader { proxy in
                Color.clear.preference(key: GatewayWidthKey.self, value: proxy.size.width)
            }
        )
        .onPreferenceChange(GatewayWidthKey.self) { measured in
            if abs(measured - width.wrappedValue) > 0.5 { width.wrappedValue = measured }
        }
        // Alt görünüm ölçümünü üst kapsayıcıya sızdırma.
        .preference(key: GatewayWidthKey.self, value: 0)
    }
}

/// İçerik ölçüm döngüsü oluşturmadan kapsayıcı genişliğini okur.
private struct GatewayWidthReader<Content: View>: View {
    @State private var width: CGFloat = 0
    @ViewBuilder let content: (CGFloat) -> Content

    var body: some View {
        VStack(spacing: 0) {
            Color.clear
                .frame(height: 0)
                .gatewayReadWidth($width)
            content(width)
        }
    }
}

// MARK: - Manevra kartı

/// Boş ("maneuver_none") ya da bulunamayan ikona yer ayırmamak için kullanılır;
/// ikon yoksa mesafe sütunda ortalanır.
private func gatewayHasArrowIcon(_ name: String) -> Bool {
    !name.isEmpty && name != "maneuver_none" && UIImage(named: name) != nil
}

/// Yön, mesafe, yol ve eylem bilgisini gösterir.
struct GatewayManeuverCard: View {
    let road: String
    let instruction: String
    let distance: String
    let arrowIcon: String
    let compact: Bool
    var minimal: Bool = false
    var maneuverOnRight: Bool = false

    var body: some View {
        // Kartı kullanılabilir genişliğe yay.
        GatewayWidthReader { width in
            content(maxWidth: width)
        }
    }

    /// İçeriğe göre büyüyebilen en düşük kart yüksekliği.
    private var measuredHeight: CGFloat { minimal ? 48 : (compact ? 70 : 76) }

    private func content(maxWidth: CGFloat) -> some View {
        let dense = compact || maxWidth < 340
        let iconWidth = minimal
            ? min(max(maxWidth * 0.18, 48), 60)
            : min(max(maxWidth * 0.22, 56), 76)
        let iconSize: CGFloat = minimal ? 22 : (dense ? 30 : 32)

        let maneuverColumn = VStack(spacing: minimal ? 1 : 3) {
            if gatewayHasArrowIcon(arrowIcon) {
                Image(arrowIcon)
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .foregroundStyle(.white)
                    .frame(width: iconSize, height: iconSize)
            }
            if !distance.isEmpty {
                GatewayDistanceLabel(distance: distance, compact: true,
                                     textScale: minimal ? 0.89 : 1.1)
            }
        }
        .frame(width: iconWidth)

        let divider = Rectangle()
            .fill(Color.white.opacity(0.13))
            .frame(width: 1, height: minimal ? 26 : 36)
            .padding(.horizontal, minimal ? 6 : 8)

        let roadColumn = VStack(alignment: .leading, spacing: minimal ? 1 : 3) {
            if !road.isEmpty {
                GatewayFittingText(text: road, ink: .white,
                                   preferred: minimal ? 14 : (dense ? 17 : 18),
                                   minimum: 14, weight: .semibold)
            }
            if !instruction.isEmpty {
                GatewayFittingText(text: instruction, ink: GatewayInk.cardSecondaryText,
                                   preferred: minimal ? 12 : 15,
                                   minimum: 12, weight: .regular)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)

        return HStack(spacing: 0) {
            if maneuverOnRight {
                roadColumn
                divider
                maneuverColumn
            } else {
                maneuverColumn
                divider
                roadColumn
            }
        }
        .padding(.horizontal, minimal ? 8 : 10)
        .padding(.vertical, minimal ? 3 : 5)
        .frame(maxWidth: .infinity, minHeight: measuredHeight)
        .background(
            LinearGradient(colors: [GatewayInk.cardTop, GatewayInk.cardBottom],
                           startPoint: .top, endPoint: .bottom)
        )
    }
}

// MARK: - Ölçekleyen metin yardımcıları

/// Metni okunabilir alt sınıra kadar küçültür, gerekirse alta taşır.
private struct GatewayFittingText: View {
    let text: String
    let ink: Color
    let preferred: CGFloat
    let minimum: CGFloat
    let weight: Font.Weight

    var body: some View {
        // Yüksekliği gerçek satır sayısına göre belirle.
        GatewayWidthReader { width in
            let size = fittedSize(width: width)
            Text(text)
                .font(.system(size: size, weight: weight))
                .lineSpacing(size * 0.2)
                .foregroundStyle(ink)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func fittedSize(width: CGFloat) -> CGFloat {
        guard width > 0 else { return preferred }
        var size = preferred
        while size > minimum, GatewayTextMeasure.lineCount(text, size: size, weight: weight, width: width) > 2 {
            size = max(size - 1, minimum)
        }
        return size
    }
}

/// Mesafeyi birimiyle birlikte ölçerek kırpılmasını önler.
private struct GatewayDistanceLabel: View {
    let distance: String
    let compact: Bool
    var ink: Color = .white
    var textScale: CGFloat = 1

    var body: some View {
        let baseSize = (compact ? 18.0 : 21.0) * textScale
        Text(distance)
            .font(.system(size: baseSize, weight: .bold).monospacedDigit())
            .foregroundStyle(ink)
            .lineLimit(1)
            .minimumScaleFactor(0.01)
            .frame(maxWidth: .infinity)
    }
}

enum GatewayTextMeasure {
    static func lineCount(_ text: String, size: CGFloat, weight: Font.Weight, width: CGFloat) -> Int {
        let font = UIFont.systemFont(ofSize: size, weight: weight.uiKit)
        let bounds = (text as NSString).boundingRect(
            with: CGSize(width: width, height: .greatestFiniteMagnitude),
            options: [.usesLineFragmentOrigin, .usesFontLeading],
            attributes: [.font: font],
            context: nil)
        return max(1, Int((bounds.height / font.lineHeight).rounded()))
    }

    static func width(_ text: String, size: CGFloat, weight: Font.Weight) -> CGFloat {
        let font = UIFont.systemFont(ofSize: size, weight: weight.uiKit)
        return (text as NSString).size(withAttributes: [.font: font]).width
    }
}

private extension Font.Weight {
    var uiKit: UIFont.Weight {
        switch self {
        case .bold: return .bold
        case .semibold: return .semibold
        case .medium: return .medium
        case .light: return .light
        default: return .regular
        }
    }
}


// MARK: - Tabela test verisi
//
// Geliştirme için örnek tabela verisi; varsayılan olarak kapalıdır.

private let useGatewaySignboardTestData = false

private let gatewaySignboardTestData: [GatewaySign] = [
    GatewaySign(colour: "green", exit: "", lines: [
        [GatewaySignPart(text: "Polatlı", route: false)],
        [GatewaySignPart(text: "Eskişehir", route: false)],
        // [GatewaySignPart(text: "İzmir", route: false)],
        // [GatewaySignPart(text: "aydın", route: false)],
    ]),
    GatewaySign(colour: "white", exit: "", lines: [
        [GatewaySignPart(text: "Otogar", route: false),
         GatewaySignPart(text: "", route: false, pictogram: "bus_station")],
        [GatewaySignPart(text: "Kızılay", route: false)],
        // [GatewaySignPart(text: "Eskişehir", route: false)],
        // [GatewaySignPart(text: "İzmir", route: false)],
    ]),
    GatewaySign(colour: "blue", exit: "", lines: [
        [GatewaySignPart(text: "Konya", route: false)],
        [GatewaySignPart(text: "Niğde", route: false)],
    ]),
    GatewaySign(colour: "white", exit: "", lines: [
        [GatewaySignPart(text: "Otogar", route: false),
         GatewaySignPart(text: "", route: false, pictogram: "bus_station")],
        [GatewaySignPart(text: "Kızılay", route: false)],
        [GatewaySignPart(text: "Eskişehir", route: false)],
        // [GatewaySignPart(text: "İzmir", route: false)],
    ]),
]

// MARK: - Yol tabelaları

/// En fazla iki tabelayı servis sırasıyla gösterir.
struct GatewaySignboards: View {
    let signs: [GatewaySign]
    let distance: String
    let arrowIcon: String
    let maneuverModifier: String
    let dark: Bool
    let compact: Bool
    var showManeuverArrow: Bool = true
    var maneuverText: String = ""
    var showDetails: Bool = true
    var maneuverOnRight: Bool = false

    private var visibleSigns: [GatewaySign] {
        // Telefon ve CarPlay aynı tabela sınırını kullanır.
        Array((useGatewaySignboardTestData ? gatewaySignboardTestData : signs).prefix(maxVisibleSignboards))
    }

    var body: some View {
        if visibleSigns.isEmpty {
            EmptyView()
        } else {
            GatewayWidthReader { width in
                board(maxWidth: width)
            }
            .animation(.easeInOut(duration: 0.16), value: visibleSigns)
        }
    }

    /// Tabelaları ikişerli, manevrayı seçilen tarafta gösterir.
    private func board(maxWidth: CGFloat) -> some View {
        let dense = compact || maxWidth < 340
        let maneuverWidth = min(max(maxWidth * 0.25, dense ? 76 : 84), dense ? 94 : 108)
        let boardRadius: CGFloat = dense ? 14 : 16
        let signSectionRadius: CGFloat = dense ? 12 : 14
        let boardPadding: CGFloat = dense ? 5 : 6
        let sectionSpacing: CGFloat = dense ? 5 : 7

        let rows = visibleSigns.chunked(into: 2)
        // Çoklu tabelada boşlukları daralt.
        let crowded = visibleSigns.count >= 3
        let sectionOuterPadding: CGFloat = crowded ? 0 : (dense ? 6 : 5)
        let sectionInnerPadding: CGFloat = crowded ? 4 : 8
        // Mavi zemin yalnızca tabelaların arkasındadır.
        let signSectionWidth = max(maxWidth - boardPadding - maneuverWidth - 1 - 4, 0)

        // Satır genişliğini önceden hesapla; içerik ölçümü panoyu büyütmesin.
        let sectionSlot = max(maxWidth - 2 * boardPadding - sectionSpacing - 1
                              - maneuverWidth, 0)
        let rowWidth = max(sectionSlot - 2 * sectionOuterPadding - 2 * sectionInnerPadding, 0)

        let signSection = VStack(spacing: 4) {
            ForEach(Array(rows.enumerated()), id: \.offset) { _, rowSigns in
                GatewaySignRow(signs: rowSigns, rowWidth: rowWidth, arrowIcon: arrowIcon,
                               maneuverModifier: maneuverModifier, dark: dark, compact: dense)
            }
        }
        .padding(sectionInnerPadding)
        .frame(maxWidth: .infinity)
        .overlay(
            RoundedRectangle(cornerRadius: signSectionRadius)
                .stroke(Color.white, lineWidth: 1)
        )
        .padding(sectionOuterPadding)

        let divider = Rectangle()
            .fill(Color.white.opacity(0.20))
            .frame(width: 1, height: rows.count > 1 ? 112 : 52)

        let maneuverColumn = VStack(spacing: 3) {
            if showManeuverArrow, gatewayHasArrowIcon(arrowIcon) {
                Image(arrowIcon)
                    .renderingMode(.template)
                    .resizable()
                    .scaledToFit()
                    .foregroundStyle(.white)
                    .frame(width: dense ? 32 : 38, height: dense ? 32 : 38)
                    .accessibilityLabel(maneuverDescription)
            }
            if !distance.isEmpty {
                GatewayDistanceLabel(distance: distance, compact: true,
                                     textScale: dense ? 0.95 : 1.08)
            }
        }
        // Manevra boşluğunu sabit sütun genişliğinin içinde tut.
        .frame(width: max(maneuverWidth - (dense ? 5 : 7), 0))
        .padding(maneuverOnRight ? .leading : .trailing, dense ? 5 : 7)

        return HStack(spacing: 0) {
            if maneuverOnRight {
                signSection
                Spacer().frame(width: sectionSpacing)
                divider
                maneuverColumn
            } else {
                maneuverColumn
                divider
                Spacer().frame(width: sectionSpacing)
                signSection
            }
        }
        .padding(boardPadding)
        .frame(width: maxWidth > 0 ? maxWidth : nil)
        .background(alignment: maneuverOnRight ? .leading : .trailing) {
            RoundedRectangle(cornerRadius: signSectionRadius)
                .fill(LinearGradient(colors: [GatewayInk.boardTop, GatewayInk.boardBottom],
                                     startPoint: .top, endPoint: .bottom))
                .frame(width: signSectionWidth)
        }
        .background(
            LinearGradient(colors: [GatewayInk.cardTop, GatewayInk.cardBottom],
                           startPoint: .top, endPoint: .bottom)
        )
        .clipShape(RoundedRectangle(cornerRadius: boardRadius))
        .overlay(
            RoundedRectangle(cornerRadius: boardRadius)
                .strokeBorder(Color.white.opacity(0.18), lineWidth: 1)
        )
    }

    private var maneuverDescription: String {
        let text = maneuverText.trimmingCharacters(in: .whitespacesAndNewlines)
        if !text.isEmpty { return text }
        let modifier = maneuverModifier.trimmingCharacters(in: .whitespacesAndNewlines)
        return modifier.isEmpty ? "Manevra yönü" : modifier
    }
}

/// En fazla iki tabelayı ortak satır yüksekliğinde gösterir.
private struct GatewaySignRow: View {
    let signs: [GatewaySign]
    /// Ölçüm döngüsünü önlemek için pano genişliğini kullanır.
    let rowWidth: CGFloat
    let arrowIcon: String
    let maneuverModifier: String
    let dark: Bool
    let compact: Bool

    var body: some View {
        // Panelleri eşit genişlikte tut.
        let spacing: CGFloat = 4
        let count = max(signs.count, 1)
        let panelWidth = max((rowWidth - spacing * CGFloat(count - 1)) / CGFloat(count), 0)

        return HStack(spacing: spacing) {
            ForEach(Array(signs.enumerated()), id: \.offset) { _, sign in
                GatewaySignPanel(sign: sign, distance: "", arrowIcon: arrowIcon,
                                 maneuverModifier: maneuverModifier, dark: dark, compact: compact,
                                 showManeuverArrow: false, showDetails: false,
                                 minimal: true, embedded: true, embeddedHeight: rowHeight)
                    // Taşan içeriği sol kenarlığı koruyacak yönde hizala.
                    .frame(width: panelWidth > 0 ? panelWidth : nil, height: rowHeight,
                           alignment: .leading)
            }
        }
        .frame(width: rowWidth > 0 ? rowWidth : nil, height: rowHeight, alignment: .leading)
    }

    private var rowHeight: CGFloat {
        // Dinamik yazı ölçeğini 1...1.35 aralığında tut.
        let fontScale = min(max(UIFontMetrics.default.scaledValue(for: 100) / 100, 1), 1.35)
        let base = signs.map { sign -> CGFloat in
            let hasExit = sign.hasExit
            let targetRows = min(max(sign.lines.count + (hasExit ? 1 : 0), 1), 8)
            switch targetRows {
            case 1:
                return hasExit ? (compact ? 66 : 70) : (compact ? 58 : 62)
            case 2:
                return hasExit ? (compact ? 68 : 72) : (compact ? 50 : 54)
            default:
                let target = (compact ? CGFloat(54) : 58) + CGFloat(targetRows - 3) * 14
                return target + (hasExit ? 28 : 0)
            }
        }.max() ?? (compact ? 58 : 62)
        return base * fontScale
    }
}

private extension Array {
    func chunked(into size: Int) -> [[Element]] {
        guard size > 0 else { return [self] }
        return stride(from: 0, to: count, by: size).map {
            Array(self[$0..<Swift.min($0 + size, count)])
        }
    }
}

/// Tabela rengini yalnızca servis verisinden alır.
private struct GatewaySignPanel: View {
    let sign: GatewaySign
    let distance: String
    let arrowIcon: String
    let maneuverModifier: String
    let dark: Bool
    let compact: Bool
    var showManeuverArrow: Bool = true
    var maneuverText: String = ""
    var showDetails: Bool = true
    var minimal: Bool = false
    var singlePanel: Bool = false
    var embedded: Bool = false
    var embeddedHeight: CGFloat? = nil

    var body: some View {
        GatewayWidthReader { width in
            panel(maxWidth: width)
        }
    }

    private var minHeightValue: CGFloat {
        // Gömülü paneller ortak satır yüksekliğini kullanır.
        if embedded { return 0 }
        if showDetails { return 0 }
        return minimal ? 48 : 82
    }

    private var background: Color {
        switch sign.colour.lowercased() {
        case "green": return Color(hex: 0x086548)
        case "blue": return Color(hex: 0x1556A0)
        case "brown": return Color(hex: 0x784B32)
        case "red": return Color(hex: 0xB3261E)
        case "grey", "gray": return Color(hex: 0x6B6B6B)
        case "orange": return Color(hex: 0xF0A128)
        case "yellow": return Color(hex: 0xF0D049)
        case "white": return dark ? Color(hex: 0xDDE3E7) : Color(hex: 0xF7FAFC)
        case "black": return Color(hex: 0x222B36)
        default: return Color(hex: 0x344859)
        }
    }

    private var isLightBackground: Bool {
        ["white", "yellow", "orange"].contains(sign.colour.lowercased())
    }

    private var ink: Color { isLightBackground ? Color(hex: 0x14212D) : .white }

    private func panel(maxWidth: CGFloat) -> some View {
        // Tek kalan panelin ölçeğini diğerleriyle eşitle.
        let widthScale: CGFloat = minimal ? 0.78 : min(max(maxWidth / 400, 0.78), 1)
        let maneuverWidth = min(max(maxWidth * 0.30, 88), 112)
        let dense = compact || sign.lines.count >= 5
        let scale = widthScale * (dense ? 0.94 : 1) * (minimal ? 0.88 : 1) * (singlePanel ? 1.1 : 1)
        // Yazı ölçeğini panel genişliğine göre belirle.
        let textWidth = maxWidth - (showDetails ? maneuverWidth + 16 : 12)
        // Çok satırlı tabelada metni küçült. Android `totalRows` ile aynı:
        // çıkış rozeti de bir satır sayılır.
        let totalRows = sign.lines.count + (sign.hasExit ? 1 : 0)
        let lineCountScale: CGFloat = totalRows >= 3 ? 0.65 : 1
        let textScale: CGFloat = (embedded
            ? min(max(textWidth / 150, 0.69), 1)
            : min(max(textWidth / 260, 0.82), 1) * (singlePanel ? 1.08 : 1)) * lineCountScale
        let destinationSize = 16 * textScale
        let badgeSize = max(12 * textScale, 10)
        let detailScale: CGFloat = minimal ? 0.85 : 1
        let shapeRadius = 12 * scale

        return HStack(spacing: 0) {
            VStack(alignment: .leading, spacing: (minimal ? 1 : 3) * scale) {
                if sign.hasExit {
                    // İçeriği yatayda ortala.
                    Text("ÇIKIŞ \(sign.exit)")
                        .font(.system(size: max(11 * textScale, 10), weight: .bold))
                        .foregroundStyle(ink)
                        .padding(.horizontal, 4 * detailScale)
                        .padding(.vertical, 2 * detailScale)
                        .overlay(
                            RoundedRectangle(cornerRadius: 3 * detailScale)
                                .strokeBorder(ink, lineWidth: 1 * detailScale)
                        )
                        .frame(maxWidth: .infinity, alignment: .center)
                }

                if embedded {
                    GatewayHorizontalSignText(lines: sign.lines, ink: ink, background: background,
                                              contentScale: lineCountScale)
                } else {
                    ForEach(Array(sign.lines.enumerated()), id: \.offset) { _, parts in
                        GatewayWrappingLine(parts: parts, ink: ink, background: background,
                                            destinationSize: destinationSize, badgeSize: badgeSize,
                                            scale: scale, detailScale: detailScale, minimal: minimal)
                    }
                }

                // Mesafe tüm tabela grubuna aittir.
                if !showDetails, !distance.isEmpty {
                    HStack {
                        Spacer()
                        GatewayDistanceLabel(distance: distance, compact: true, ink: ink, textScale: 0.85)
                            .frame(maxWidth: 76)
                    }
                    .padding(.top, 2)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            if showDetails {
                Spacer().frame(width: 8 * scale)
                VStack(spacing: 3) {
                    HStack(spacing: 4) {
                        if showManeuverArrow {
                            Image(arrowIcon)
                                .renderingMode(.template)
                                .resizable()
                                .scaledToFit()
                                .foregroundStyle(ink)
                                .frame(width: singlePanel ? 26 : 24, height: singlePanel ? 26 : 24)
                        }
                        if !distance.isEmpty {
                            GatewayDistanceLabel(distance: distance, compact: true, ink: ink,
                                                 textScale: singlePanel ? 1 : 0.9)
                        }
                    }
                    if !showManeuverArrow {
                        Text("Yol tabelası").font(.system(size: 11)).foregroundStyle(ink)
                    } else if !maneuverText.isEmpty {
                        Text(maneuverText)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(ink)
                            .multilineTextAlignment(.center)
                    }
                }
                .frame(width: maneuverWidth)
            }
        }
        .padding(.horizontal, (minimal ? 4 : 6) * scale)
        .padding(.vertical, embedded ? 6 : (minimal ? 3 : 5) * scale)
        .frame(maxWidth: .infinity, minHeight: minHeightValue)
        // Android'deki fillMaxHeight: renk ve çerçeve ortak satırın tamamını kaplar.
        .frame(height: embeddedHeight)
        .modifier(GatewayPanelDecoration(embedded: embedded, colour: sign.colour,
                                         background: background, ink: ink,
                                         radius: shapeRadius, scale: scale,
                                         detailScale: detailScale, minimal: minimal))
    }
}

/// Gömülü tabelanın kenarlığını belirler.
private struct GatewayPanelDecoration: ViewModifier {
    let embedded: Bool
    let colour: String
    let background: Color
    let ink: Color
    let radius: CGFloat
    let scale: CGFloat
    let detailScale: CGFloat
    let minimal: Bool

    func body(content: Content) -> some View {
        if embedded {
            // Mavi tabelalarda gradyanlı zemin ve çerçeve kullan.
            content
                .background(
                    LinearGradient(colors: [background, background.opacity(0.92)],
                                   startPoint: .top, endPoint: .bottom)
                )
                .clipShape(RoundedRectangle(cornerRadius: radius))
                .overlay(RoundedRectangle(cornerRadius: radius)
                    .strokeBorder(ink.opacity(0.72), lineWidth: 1))
        } else {
            content
                .padding((minimal ? 2 : 4) * scale)
                .overlay(RoundedRectangle(cornerRadius: 6 * detailScale)
                    .strokeBorder(ink.opacity(0.45), lineWidth: 1 * detailScale))
                .background(
                    LinearGradient(colors: [background, background.opacity(0.92)],
                                   startPoint: .top, endPoint: .bottom)
                )
                .clipShape(RoundedRectangle(cornerRadius: radius))
                .overlay(RoundedRectangle(cornerRadius: radius)
                    .strokeBorder(ink.opacity(0.9), lineWidth: 1.5 * detailScale))
        }
    }
}

/// Tabela parçalarını sığdıkları satırlara yerleştirir.
private struct GatewayWrappingLine: View {
    let parts: [GatewaySignPart]
    let ink: Color
    let background: Color
    let destinationSize: CGFloat
    let badgeSize: CGFloat
    let scale: CGFloat
    let detailScale: CGFloat
    let minimal: Bool

    var body: some View {
        // iOS 15'te satır kırılımı için genişliği elle ölç.
        GatewayWidthReader { width in
            VStack(alignment: .leading, spacing: (minimal ? 1 : 3) * scale) {
                ForEach(Array(rows(maxWidth: width).enumerated()), id: \.offset) { _, row in
                    HStack(spacing: 5 * scale) {
                        ForEach(Array(row.enumerated()), id: \.offset) { _, part in
                            GatewaySignPartView(part: part, ink: ink, background: background,
                                                destinationSize: destinationSize, badgeSize: badgeSize,
                                                scale: scale, detailScale: detailScale)
                        }
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    private func partWidth(_ part: GatewaySignPart) -> CGFloat {
        if !part.pictogram.isEmpty { return 16 * scale + 4 * scale + 2 * detailScale }
        if part.route {
            return GatewayTextMeasure.width(part.text, size: badgeSize, weight: .bold) + 10 * scale
        }
        return GatewayTextMeasure.width(part.text, size: destinationSize, weight: .semibold)
    }

    private func rows(maxWidth: CGFloat) -> [[GatewaySignPart]] {
        guard maxWidth > 0 else { return parts.isEmpty ? [] : [parts] }
        var result: [[GatewaySignPart]] = []
        var current: [GatewaySignPart] = []
        var used: CGFloat = 0
        for part in parts {
            let width = partWidth(part)
            let needed = current.isEmpty ? width : used + 5 * scale + width
            if needed > maxWidth, !current.isEmpty {
                result.append(current)
                current = [part]
                used = width
            } else {
                current.append(part)
                used = needed
            }
        }
        if !current.isEmpty { result.append(current) }
        return result
    }
}

private struct GatewaySignPartView: View {
    let part: GatewaySignPart
    let ink: Color
    let background: Color
    let destinationSize: CGFloat
    let badgeSize: CGFloat
    let scale: CGFloat
    let detailScale: CGFloat

    var body: some View {
        if !part.pictogram.isEmpty {
            // SF Symbol boyutunu metinle birlikte ölçekle.
            Image(systemName: GatewayPictogram.symbol(part.pictogram))
                .resizable()
                .scaledToFit()
                .foregroundStyle(ink)
                .frame(width: 16 * scale, height: 16 * scale)
                .padding(2 * scale)
                .overlay(RoundedRectangle(cornerRadius: 2 * detailScale)
                    .strokeBorder(ink, lineWidth: 1 * detailScale))
        } else if part.route {
            let shield = GatewayShield.fill(for: part.text, fallback: background)
            Text(part.text)
                .font(.system(size: badgeSize, weight: .bold))
                .foregroundStyle(GatewayShield.ink(for: part.text, fallback: ink))
                .padding(.horizontal, 5 * scale)
                .padding(.vertical, 1 * scale)
                .background(shield)
                .clipShape(RoundedRectangle(cornerRadius: 4 * detailScale))
                .overlay(RoundedRectangle(cornerRadius: 4 * detailScale)
                    .strokeBorder(shield == background ? ink : .white, lineWidth: 1.5 * detailScale))
        } else {
            Text(part.text)
                .font(.system(size: destinationSize, weight: .semibold))
                .foregroundStyle(ink)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

enum GatewayPictogram {
    /// Tabela piktogramlarını SF Symbol ile eşleştirir.
    static func symbol(_ pictogram: String) -> String {
        switch pictogram {
        case "airport": return "airplane"
        case "bus_station": return "bus"
        case "ferry": return "ferry"
        case "hospital": return "cross.case"
        default: return "building.2"
        }
    }

    static func label(_ pictogram: String) -> String {
        switch pictogram {
        case "airport": return "Havalimanı"
        case "bus_station": return "Otogar"
        case "ferry": return "Feribot"
        case "hospital": return "Hastane"
        default: return "Sanayi bölgesi"
        }
    }
}

enum GatewayShield {
    static func fill(for text: String, fallback: Color) -> Color {
        let ref = text.uppercased()
        if ref.hasPrefix("O") { return Color(hex: 0xF3C94E) }
        if ref.hasPrefix("E") { return Color(hex: 0x096644) }
        if ref.hasPrefix("D") { return Color(hex: 0x185AB4) }
        return fallback
    }

    static func ink(for text: String, fallback: Color) -> Color {
        let ref = text.uppercased()
        if ref.hasPrefix("O") { return Color(hex: 0x18252D) }
        if ref.hasPrefix("E") || ref.hasPrefix("D") { return .white }
        return fallback
    }
}

/// Tabela satırlarını kalkan ve piktogramlarla birlikte sığdırır.
private struct GatewayHorizontalSignText: View {
    let lines: [[GatewaySignPart]]
    let ink: Color
    let background: Color
    /// Çok satırlı tabelanın tüm öğelerini birlikte küçültür.
    var contentScale: CGFloat = 1

    var body: some View {
        GatewayWidthReader { width in
            let fit = fitFactor(available: max(width - 2, 0))
            // Satırları yatayda ortala.
            VStack(alignment: .center, spacing: 3 * contentScale) {
                ForEach(Array(lines.enumerated()), id: \.offset) { _, parts in
                    HStack(spacing: 3 * fit * contentScale) {
                        ForEach(Array(parts.enumerated()), id: \.offset) { _, part in
                            horizontalPart(part, fit: fit)
                        }
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(maxWidth: .infinity, alignment: .center)
        }
    }

    @ViewBuilder
    private func horizontalPart(_ part: GatewaySignPart, fit: CGFloat) -> some View {
        if !part.pictogram.isEmpty {
            Image(systemName: GatewayPictogram.symbol(part.pictogram))
                .resizable()
                .scaledToFit()
                .foregroundStyle(ink)
                .frame(width: 19 * fit * contentScale, height: 19 * fit * contentScale)
        } else if part.route {
            let shield = GatewayShield.fill(for: part.text, fallback: background)
            Text(part.text)
                .font(.system(size: 12 * fit * contentScale, weight: .semibold))
                .foregroundStyle(GatewayShield.ink(for: part.text, fallback: ink))
                .lineLimit(1)
                .padding(.horizontal, 4 * fit * contentScale)
                .padding(.vertical, 1 * fit * contentScale)
                .background(shield, in: RoundedRectangle(cornerRadius: 3 * fit * contentScale))
                .overlay(RoundedRectangle(cornerRadius: 3 * fit * contentScale)
                    .strokeBorder(ink, lineWidth: 1 * fit * contentScale))
        } else {
            Text(part.text)
                .font(.system(size: 16 * fit * contentScale, weight: .semibold))
                .foregroundStyle(ink)
                .lineLimit(1)
        }
    }

    /// Piksel yuvarlaması için ölçeklemeden sonra yeniden ölçer.
    private func fitFactor(available: CGFloat) -> CGFloat {
        guard available > 0 else { return 1 }
        if fits(factor: 1, available: available) { return 1 }
        var lower: CGFloat = 0.001
        var upper: CGFloat = 1
        for _ in 0..<18 {
            let candidate = (lower + upper) / 2
            if fits(factor: candidate, available: available) { lower = candidate } else { upper = candidate }
        }
        return lower
    }

    private func fits(factor: CGFloat, available: CGFloat) -> Bool {
        lines.allSatisfy { lineWidth($0, factor: factor) <= available }
    }

    private func lineWidth(_ parts: [GatewaySignPart], factor: CGFloat) -> CGFloat {
        let content = parts.reduce(CGFloat(0)) { total, part in
            if !part.pictogram.isEmpty { return total + 19 * factor * contentScale }
            let size = (part.route ? 12 : 16) * factor * contentScale
            let text = GatewayTextMeasure.width(part.text, size: size, weight: .semibold)
            return total + text + (part.route ? 4 * factor * contentScale * 2 : 0)
        }
        return content + 3 * factor * contentScale * CGFloat(max(parts.count - 1, 0))
    }
}

// MARK: - Yol uyarısı

struct GatewayRoadGuidance: View {
    let data: GatewayGuidance
    var isLandscape: Bool = false
    var compact: Bool = false

    /// Uyarı levhasını son 70 metrede gösterir.
    private static let visibilityDistanceMetres: Double = 70

    /// Ekran boyutuna göre uyarı simgesini ölçekler.
    private var iconArea: CGFloat {
        if isLandscape { return 48 }
        return compact ? 44 : 58
    }

    var body: some View {
        if let alert = data.alerts.first,
           alert.distance <= Self.visibilityDistanceMetres {
            alertIcon(alert, size: iconArea)
                .padding(.horizontal, compact ? 4 : 5)
        }
    }
}

private func alertIcon(_ alert: GatewayRoadAlert, size: CGFloat,
                       fallbackTint: Color = Color(hex: 0x0A285C)) -> some View {
    Group {
        if let image = TrafficSignImage.image(for: alert.code) {
            Image(uiImage: image)
                .resizable()
                .scaledToFit()
        } else {
            Image(systemName: "exclamationmark.triangle.fill")
                .resizable()
                .scaledToFit()
                .foregroundStyle(fallbackTint)
        }
    }
    .frame(width: size, height: size)
    .accessibilityLabel(alert.displayTitle)
}

/// Manifestte uyarıları hız rozetiyle birlikte gösterir.
struct GatewayRoadWarningCards: View {
    let data: GatewayGuidance
    var compact: Bool = false

    var body: some View {
        if let alert = data.alerts.first {
            card(alert)
        }
    }

    private func card(_ alert: GatewayRoadAlert) -> some View {
        let accent = alert.category == 1 ? Color(hex: 0xE53935) : Color(hex: 0x1F7AE0)
        let background = alert.category == 1 ? Color(hex: 0xFFE8E8) : Color(hex: 0xEAF3FF)
        let label = gatewayAlertDistance(alert.distance)

        return HStack(spacing: compact ? 6 : 8) {
            ZStack {
                RoundedRectangle(cornerRadius: 10)
                    .fill(Color.white.opacity(0.72))
                // Levha ve yedek simge aynı alanı kullanır.
                alertIcon(alert, size: compact ? 28 : 34, fallbackTint: accent)
            }
            .frame(width: compact ? 38 : 46, height: compact ? 38 : 46)

            VStack(alignment: .leading, spacing: 2) {
                Text(alert.displayTitle)
                    .font(.system(size: compact ? 11 : 13, weight: .semibold))
                    .lineLimit(2)
                if !label.isEmpty {
                    Text(label)
                        .font(.system(size: compact ? 10 : 12))
                        .foregroundStyle(Color(hex: 0x1D2430).opacity(0.62))
                        .lineLimit(1)
                }
            }
            .foregroundStyle(Color(hex: 0x1D2430))
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.horizontal, compact ? 6 : 8)
        .frame(width: compact ? 128 : 152, height: compact ? 48 : 60)
        .background(background)
        .clipShape(RoundedRectangle(cornerRadius: 13))
        .overlay(RoundedRectangle(cornerRadius: 13).strokeBorder(accent.opacity(0.22), lineWidth: 0.5))
    }
}

// MARK: - Şerit şeridi

struct GatewayLaneStrip: View {
    let data: GatewayGuidance
    let compact: Bool
    var rounded: Bool = false
    var minimal: Bool = false

    private var arrowSize: CGFloat { minimal ? 28 : (compact ? 32 : 36) }
    private var cornerRadius: CGFloat { minimal ? 12 : 16 }

    var body: some View {
        if data.lanes.isEmpty {
            EmptyView()
        } else {
            HStack(spacing: 0) {
                ForEach(Array(data.lanes.enumerated()), id: \.offset) { index, lane in
                    laneColumn(lane, index: index)
                }
            }
            .padding(.horizontal, 8)
            .padding(.vertical, minimal ? 2 : 3)
            .frame(maxWidth: .infinity)
            .modifier(GatewayLaneFrame(rounded: rounded, cornerRadius: cornerRadius))
        }
    }

    private func laneColumn(_ lane: GatewayLane, index: Int) -> some View {
        let highlighted = data.highlightedLaneDirection(lane)
        let recommended = highlighted != nil
        let state = recommended ? "önerilen yön" : (lane.valid ? "dönüş yönü belirsiz" : "rota için önerilmiyor")

        return VStack(spacing: 0) {
            LaneArrow(lane: lane, highlightedDirection: highlighted)
                .frame(maxWidth: arrowSize)
                .frame(height: arrowSize)
            RoundedRectangle(cornerRadius: 2)
                .fill(recommended ? GatewayInk.laneHighlight : .clear)
                .frame(maxWidth: 22)
                .frame(height: 3)
                .padding(.top, minimal ? 1 : 2)
        }
        .padding(.horizontal, 3)
        .frame(maxWidth: .infinity)
        .accessibilityLabel("\(index + 1). şerit: \(state)")
        .overlay(alignment: .leading) {
            if index > 0 {
                GatewayVerticalLine()
                    .stroke(Color.white.opacity(0.30),
                            style: StrokeStyle(lineWidth: 1.5, dash: [5, 4]))
                    .frame(width: 1.5)
                    .padding(.vertical, 2)
            }
        }
    }
}

private struct GatewayLaneFrame: ViewModifier {
    let rounded: Bool
    let cornerRadius: CGFloat

    func body(content: Content) -> some View {
        if rounded {
            content
                .background(GatewayInk.strip)
                .clipShape(RoundedRectangle(cornerRadius: cornerRadius))
                .overlay(RoundedRectangle(cornerRadius: cornerRadius)
                    .strokeBorder(Color.white.opacity(0.12), lineWidth: 1))
        } else {
            content
                .background(GatewayInk.strip)
                .overlay(alignment: .top) {
                    Rectangle().fill(Color.white.opacity(0.10)).frame(height: 1)
                }
        }
    }
}


/// Şeritler arasındaki kesikli ayırıcı.
private struct GatewayVerticalLine: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.midX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.midX, y: rect.maxY))
        return path
    }
}

/// Her yön dalını şerit genişliğine göre çizer.
private struct LaneArrow: View {
    let lane: GatewayLane
    let highlightedDirection: String?

    var body: some View {
        Canvas { context, size in
            let w = min(size.width, size.height)
            let h = size.height
            let cx = size.width / 2
            let strokeWidth = min(4.4, w * 0.17)
            let style = StrokeStyle(lineWidth: strokeWidth, lineCap: .round, lineJoin: .round)

            // Vurgulanan kolu en üste çiz.
            let ordered = lane.directions.sorted { a, b in
                (a == highlightedDirection ? 1 : 0) < (b == highlightedDirection ? 1 : 0)
            }

            for direction in ordered {
                let tint = direction == highlightedDirection ? Color.white : GatewayInk.laneInactive
                let left = direction.contains("left")
                let side: CGFloat = left ? -1 : 1
                var path = Path()
                path.move(to: CGPoint(x: cx, y: h * 0.91))
                var tip = CGPoint(x: cx, y: h * 0.09)

                if direction == "straight" {
                    path.addLine(to: tip)
                } else if direction.hasPrefix("uturn") || direction == "reverse" {
                    path.addLine(to: CGPoint(x: cx, y: h * 0.40))
                    let uSide: CGFloat = direction == "uturn_right" ? 1 : -1
                    path.addCurve(to: CGPoint(x: cx + uSide * w * 0.36, y: h * 0.40),
                                  control1: CGPoint(x: cx, y: h * 0.08),
                                  control2: CGPoint(x: cx + uSide * w * 0.36, y: h * 0.08))
                    tip = CGPoint(x: cx + uSide * w * 0.36, y: h * 0.65)
                    path.addLine(to: tip)
                } else if direction.contains("right") || left {
                    let slight = direction.contains("slight")
                    let sharp = direction.contains("sharp")
                    path.addLine(to: CGPoint(x: cx, y: h * 0.57))
                    tip = CGPoint(x: cx + side * w * 0.32,
                                  y: slight ? h * 0.14 : (sharp ? h * 0.69 : h * 0.57))
                    path.addLine(to: tip)
                } else {
                    continue
                }

                context.stroke(path, with: .color(tint), style: style)

                let angle: Double = {
                    if direction.hasPrefix("uturn") || direction == "reverse" { return .pi / 2 }
                    if direction == "straight" { return -.pi / 2 }
                    return atan2(Double(tip.y - h * 0.57), Double(tip.x - cx))
                }()
                let length = min(7, w * 0.24)
                for delta in [-0.65, 0.65] {
                    var head = Path()
                    head.move(to: tip)
                    head.addLine(to: CGPoint(x: tip.x - CGFloat(cos(angle + delta)) * length,
                                             y: tip.y - CGFloat(sin(angle + delta)) * length))
                    context.stroke(head, with: .color(tint),
                                   style: StrokeStyle(lineWidth: strokeWidth, lineCap: .round))
                }
            }
        }
    }
}
