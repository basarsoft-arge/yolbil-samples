//
//  SpeedEnforcementCallout.swift
//  Yolbil Navigasyon
//
//  Android SpeedEnforcementCallout.kt + MapCalloutAvoidAreas.kt karşılığı.
//
//  Dokunulan radar ya da koridor işaretinin bilgi kartını uygulama çizer (SDK'nın kendi kartı kapalı);
//  SDK yalnız dokunuşu bildirir. Kart işaretin üstüne, altına, sağına ya da soluna yerleşir ve o kenar
//  boyunca kayar; harita kenarlarını ve `mapCalloutAvoidArea` ile kaydedilmiş uygulama arayüzünü asla
//  örtmez. Boş yer yoksa yer açılana kadar gizlenir. 5 sn sonra, karta ya da boş haritaya dokununca,
//  rota değişince ya da navigasyon bitince kapanır. Navigasyonda mesafe canlıdır. Ana thread.
//
//  Android kartı haritanın içine bitmap olarak çizer; burada aynı ölçü ve kurallarla haritanın üstündeki
//  SwiftUI katmanında çizilir ve işaretin ekran konumu her karede yeniden hesaplanır.
//

import SwiftUI
import UIKit
import YolbilMobileSDK

// MARK: - Uygulama arayüzü alanları (MapCalloutAvoidAreas)

/// Harita üstündeki, kartın hiçbir zaman örtmemesi gereken arayüz; pencere koordinatında.
final class MapCalloutAvoidAreas {
    static let shared = MapCalloutAvoidAreas()
    private(set) var areas: [String: CGRect] = [:]

    func update(_ key: String, _ frame: CGRect) {
        if frame.isEmpty || frame.isInfinite || frame.isNull { areas[key] = nil } else { areas[key] = frame }
    }

    func remove(_ key: String) {
        areas[key] = nil
    }
}

private struct MapCalloutAvoidAreaModifier: ViewModifier {
    let key: String

    func body(content: Content) -> some View {
        content
            .background(
                GeometryReader { proxy in
                    let frame = proxy.frame(in: .global)
                    Color.clear
                        .onAppear { MapCalloutAvoidAreas.shared.update(key, frame) }
                        .onChange(of: frame) { MapCalloutAvoidAreas.shared.update(key, $0) }
                }
            )
            .onDisappear { MapCalloutAvoidAreas.shared.remove(key) }
    }
}

extension View {
    /// Ekrandayken haritadaki radar/koridor kartını bu öğeden uzak tutar. Anahtar görünen öğeler arasında tekil olmalı.
    func mapCalloutAvoidArea(_ key: String) -> some View {
        modifier(MapCalloutAvoidAreaModifier(key: key))
    }
}

// MARK: - Kart

final class SpeedEnforcementCallout: ObservableObject {
    static let shared = SpeedEnforcementCallout()

    private static let durationSeconds: TimeInterval = 5

    // Ölçüler (pt, Android dp ile aynı; tasarım 10).
    fileprivate static let padLeft: CGFloat = 20
    fileprivate static let padRight: CGFloat = 12
    fileprivate static let padY: CGFloat = 12
    fileprivate static let lineGap: CGFloat = 4
    private static let maxText: CGFloat = 182
    private static let narrowText: CGFloat = 112   // NARROW: daha uzun, tabelasız.
    fileprivate static let pillPadX: CGFloat = 8
    fileprivate static let pillPadY: CGFloat = 1
    fileprivate static let sign: CGFloat = 38
    private static let signGap: CGFloat = 12
    fileprivate static let radius: CGFloat = 14
    fileprivate static let tail: CGFloat = 8
    fileprivate static let tailHalf: CGFloat = 7
    private static let tailInset: CGFloat = radius + tailHalf // Kuyruk düz kenarda kalır.
    private static let edge: CGFloat = 8                        // Harita kenarlarında boş bırakılır.
    private static let gap: CGFloat = 4                         // Uygulama arayüzü çevresinde boş bırakılır.

    enum Side { case above, below, right, left }
    /// Sırayla denenen kart biçimleri: harita butonları çoğu zaman tam kart için yer bırakmaz.
    private enum Fit { case full, short, narrow }

    struct MarkerSizes {
        var radar: CGFloat = 36
        var approaching: CGFloat = 44
        var dot: CGFloat = 14
        var corridor: CGFloat = 36
    }

    enum Kind: Equatable { case radar, corridorEntry, corridorExit }

    /// SDK tıklama bilgisinden SDK thread'inde kopyalanan düz değerler.
    struct Content: Equatable {
        let longitude: Double
        let latitude: Double
        let kind: Kind
        let markerType: Int
        let corridorName: String
        let lengthM: Double
        let minTransitSec: Double
        let radarCount: Int
        let roadName: String
        let limit: String
        let distanceAtTap: Double?
        let isPreview: Bool
    }

    struct Line: Equatable {
        let text: String
        let size: CGFloat
        let bold: Bool
        let role: Role
        let width: CGFloat
        let height: CGFloat
        enum Role { case kicker, title, detail }
    }

    /// Kart içerik/biçim başına bir kez ölçülür; yerleşim yalnız taşır.
    struct Layout: Equatable {
        let lines: [Line]
        let hasKicker: Bool
        let size: CGSize
        let textHeight: CGFloat
        let sign: Bool
    }

    /// Çizilecek kart: pencere koordinatında dikdörtgen, kuyruk kenarı ve kuyruğun kart üzerindeki konumu.
    struct Presentation: Equatable {
        let layout: Layout
        let rect: CGRect
        let side: Side
        /// Kuyruk ucunun, kayma ekseni boyunca kart başlangıcından uzaklığı.
        let tailOffset: CGFloat
        let accent: UInt32
        let limit: String
    }

    @Published private(set) var presentation: Presentation?
    var markerSizes = MarkerSizes()

    weak var mapView: UIView?
    private var content: Content?
    private var progressAtTap: Double = -1
    private var texts: (kicker: String, title: String, detail: String) = ("", "", "")
    private var layout: Layout?
    private var fit: Fit = .full
    private var side: Side?
    private var shift: CGFloat = 0
    private var closeAt = Date.distantPast
    private var displayLink: CADisplayLink?

    private init() {}

    // MARK: Açma / kapama

    /// Dokunulan işaretin değerleri; SDK thread'inde, onMarkerClicked içinde çağrılır.
    static func content(of info: YBSpeedEnforcementMapClickInfo) -> Content? {
        let type = info.getType().rawValue
        let kind: Kind = type == 4 ? .corridorEntry : (type == 5 ? .corridorExit : .radar)
        let corridor = info.getCorridor()
        return Content(
            longitude: info.getLongitude(),
            latitude: info.getLatitude(),
            kind: kind,
            markerType: type,
            corridorName: corridor?.getName() ?? "",
            lengthM: corridor?.getLengthM() ?? 0,
            minTransitSec: corridor?.getMinTransitSec() ?? 0,
            radarCount: Int(info.getRadarCount()),
            roadName: info.getRoadName() ?? "",
            limit: info.hasSpeedLimit() ? "\(Int(info.getSpeedLimitKmh().rounded()))" : "",
            distanceAtTap: info.hasDistance() ? info.getDistanceM() : nil,
            isPreview: info.isPreview()
        )
    }

    func show(_ value: Content) {
        close()
        guard mapView != nil else { return }
        content = value
        progressAtTap = SpeedEnforcementUiState.shared.routeProgressM
        texts = Self.texts(value, distance: value.distanceAtTap)
        fit = .full
        layout = measure()
        side = nil
        closeAt = Date().addingTimeInterval(Self.durationSeconds)
        let link = CADisplayLink(target: DisplayLinkProxy(self), selector: #selector(DisplayLinkProxy.tick))
        link.add(to: .main, forMode: .common)
        displayLink = link
        tick()
    }

    func close() {
        displayLink?.invalidate()
        displayLink = nil
        content = nil
        layout = nil
        side = nil
        if presentation != nil { presentation = nil }
    }

    /// Kart ya da boş harita dokunuşu.
    func onTapCard() { close() }

    private final class DisplayLinkProxy {
        weak var owner: SpeedEnforcementCallout?
        init(_ owner: SpeedEnforcementCallout) { self.owner = owner }
        @objc func tick() { owner?.tick() }
    }

    private func tick() {
        guard content != nil else { return close() }
        if Date() >= closeAt { return close() }
        if !refreshDistance() { return close() }
        place()
    }

    /// Navigasyonda canlı mesafe: dokunma anındaki mesafeden o andan beri gidilen yol düşülür.
    /// Araç kamerayı geçtiyse false.
    private func refreshDistance() -> Bool {
        guard let value = content, let start = value.distanceAtTap,
              !value.isPreview, progressAtTap >= 0 else { return true }
        let progress = SpeedEnforcementUiState.shared.routeProgressM
        guard progress >= 0 else { return true }
        let distance = start - (progress - progressAtTap)
        if distance <= 0 { return false }
        let next = Self.texts(value, distance: distance)
        if next == texts { return true }
        texts = next
        layout = measure()
        return true
    }

    // MARK: Yerleşim

    private func place() {
        guard let value = content, let map = mapView, map.window != nil,
              var card = layout else { return }
        let mapRect = map.convert(map.bounds, to: nil)
        guard mapRect.width > 0, mapRect.height > 0,
              let marker = markerPoint(value, in: map) else { return hide() }
        let areas = MapCalloutAvoidAreas.shared.areas.values.map { $0.offsetBy(dx: -mapRect.minX, dy: -mapRect.minY) }
        let local = CGPoint(x: marker.x - mapRect.minX, y: marker.y - mapRect.minY)

        var next = placement(marker: local, view: mapRect.size, card: card, lift: lift(value), areas: areas)
        while next == nil && fit != .narrow {
            fit = fit == .full ? .short : .narrow
            guard let measured = measure() else { return hide() }
            card = measured
            layout = card
            side = nil
            next = placement(marker: local, view: mapRect.size, card: card, lift: lift(value), areas: areas)
        }
        guard let next else { return hide() }
        // Yarım nokta adımları: kamera kıpırdamasında yeniden çizim yok.
        let newShift = (next.shift * 2).rounded() / 2
        side = next.side
        shift = newShift

        let w = card.size.width, h = card.size.height
        let reach = lift(value) + Self.tail
        let origin: CGPoint
        let tailOffset: CGFloat
        switch next.side {
        case .above:
            origin = CGPoint(x: local.x + newShift - w / 2, y: local.y - reach - h)
            tailOffset = w / 2 - newShift
        case .below:
            origin = CGPoint(x: local.x + newShift - w / 2, y: local.y + reach)
            tailOffset = w / 2 - newShift
        case .right:
            origin = CGPoint(x: local.x + reach, y: local.y + newShift - h / 2)
            tailOffset = h / 2 - newShift
        case .left:
            origin = CGPoint(x: local.x - reach - w, y: local.y + newShift - h / 2)
            tailOffset = h / 2 - newShift
        }
        let rect = CGRect(origin: CGPoint(x: origin.x + mapRect.minX, y: origin.y + mapRect.minY), size: card.size)
        let accent: UInt32 = value.kind == .corridorEntry ? 0x15803D : (value.kind == .corridorExit ? 0x16263D : 0xB3261E)
        let presented = Presentation(layout: card, rect: rect, side: next.side, tailOffset: tailOffset,
                                     accent: accent, limit: value.limit)
        if presentation != presented { presentation = presented }
    }

    private func hide() {
        side = nil
        if presentation != nil { presentation = nil }
    }

    /// İşaretin pencere koordinatı; harita görünümünün dışındaysa nil.
    private func markerPoint(_ value: Content, in map: UIView) -> CGPoint? {
        guard let ybMap = map as? YolbilMapViewProtocol,
              let projection = ybMap.getOptions()?.getBaseProjection(),
              let mapPos = projection.fromWgs84(YBMapPos(x: value.longitude, y: value.latitude)),
              let screen = ybMap.map(toScreen: mapPos) else { return nil }
        let scale = map.contentScaleFactor > 0 ? map.contentScaleFactor : UIScreen.main.scale
        let point = CGPoint(x: CGFloat(screen.getX()) / scale, y: CGFloat(screen.getY()) / scale)
        guard point.x.isFinite, point.y.isFinite else { return nil }
        return map.convert(point, to: nil)
    }

    /// Kuyruk ucu dokunulan işaretin hemen dışında durur.
    private func lift(_ value: Content) -> CGFloat {
        let pin: CGFloat
        switch value.kind {
        case .corridorEntry, .corridorExit: pin = markerSizes.corridor
        case .radar:
            pin = value.markerType == 1 ? markerSizes.approaching : (value.markerType == 3 ? markerSizes.dot : markerSizes.radar)
        }
        return pin / 2 + 2
    }

    private struct Placement { let side: Side; let shift: CGFloat }

    /// Android placementOf: harita görünümüne göre (pt) yerleşim; yer yoksa nil.
    private func placement(marker m: CGPoint, view: CGSize, card: Layout, lift: CGFloat, areas: [CGRect]) -> Placement? {
        let vw = view.width, vh = view.height
        let gap = Self.gap, edge = Self.edge, tail = Self.tail, tailHalf = Self.tailHalf, tailInset = Self.tailInset
        func blocked(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat) -> Bool {
            areas.contains { b in x0 < b.maxX + gap && x1 > b.minX - gap && y0 < b.maxY + gap && y1 > b.minY - gap }
        }
        // İşaret ekran dışında ya da uygulama arayüzünün altında: gösterecek bir şey yok.
        guard m.x >= 0, m.x <= vw, m.y >= 0, m.y <= vh, !blocked(m.x, m.y, m.x, m.y) else { return nil }
        let w = card.size.width, h = card.size.height
        // Önce mevcut kenar (kart zıplamasın), sonra üst, alt, sağ, sol.
        var sides: [Side] = []
        if let side { sides.append(side) }
        sides += [.above, .below, .right, .left]
        for side in sides {
            let far = lift + tail + 1
            let tailRect: CGRect
            switch side {
            case .above: tailRect = CGRect(x: -tailHalf, y: -far, width: 2 * tailHalf, height: far - lift)
            case .below: tailRect = CGRect(x: -tailHalf, y: lift, width: 2 * tailHalf, height: far - lift)
            case .right: tailRect = CGRect(x: lift, y: -tailHalf, width: far - lift, height: 2 * tailHalf)
            case .left: tailRect = CGRect(x: -far, y: -tailHalf, width: far - lift, height: 2 * tailHalf)
            }
            if blocked(m.x + tailRect.minX, m.y + tailRect.minY, m.x + tailRect.maxX, m.y + tailRect.maxY) { continue }
            // Kart tek eksende kayar; kuyruk düz kenarında kalmalı.
            let vertical = side == .above || side == .below
            let fixed: CGFloat
            switch side {
            case .above: fixed = m.y - lift - tail - h
            case .below: fixed = m.y + lift + tail
            case .right: fixed = m.x + lift + tail
            case .left: fixed = m.x - lift - tail - w
            }
            let fixedSize = vertical ? h : w
            let slideSize = vertical ? w : h
            let viewSize = vertical ? vh : vw
            let slideView = vertical ? vw : vh
            let anchor = vertical ? m.x : m.y
            if fixed < edge || fixed + fixedSize > viewSize - edge { continue }
            let lo = max(edge, anchor - slideSize + tailInset)
            let hi = min(slideView - edge - slideSize, anchor - tailInset)
            if lo > hi { continue }
            let ideal = max(lo, min(hi, anchor - slideSize / 2))
            // Mümkünse ortalı, değilse bir arayüz alanının hemen ötesi; en yakın boş yer kazanır.
            var starts = [ideal]
            for b in areas {
                starts.append((vertical ? b.minX : b.minY) - gap - slideSize - 0.5)
                starts.append((vertical ? b.maxX : b.maxY) + gap + 0.5)
            }
            var best: CGFloat = 0
            var bestDistance = CGFloat.greatestFiniteMagnitude
            for start in starts where start >= lo && start <= hi {
                let hit = vertical ? blocked(start, fixed, start + w, fixed + h) : blocked(fixed, start, fixed + w, start + h)
                if hit { continue }
                let distance = abs(start - ideal)
                if distance < bestDistance { best = start; bestDistance = distance }
            }
            if bestDistance == .greatestFiniteMagnitude { continue }
            return Placement(side: side, shift: best + slideSize / 2 - anchor)
        }
        return nil // Şu an boş yer yok; yer açılınca yeniden görünür.
    }

    // MARK: İçerik

    private static func localized(_ key: String.LocalizationValue) -> String {
        String(localized: key, bundle: LanguageChangeHelper.bundle)
    }

    static func texts(_ c: Content, distance: Double?) -> (kicker: String, title: String, detail: String) {
        let after = distance.map { String(format: localized("%@ sonra"), formatDistance($0)) }
        var kicker: String
        var title: String
        var detail: String
        switch c.kind {
        case .corridorEntry, .corridorExit:
            kicker = c.kind == .corridorEntry ? localized("Hız Koridoru Girişi") : localized("Hız Koridoru Çıkışı")
            title = c.corridorName
            if c.kind == .corridorEntry {
                var parts: [String] = []
                if c.lengthM > 0 { parts.append(String(format: localized("%@ km"), formatKilometres(c.lengthM))) }
                if c.minTransitSec > 0 {
                    parts.append(c.minTransitSec < 60
                        ? String(format: localized("en az %lld sn"), Int(c.minTransitSec.rounded()))
                        : String(format: localized("en az %lld dk"), Int((c.minTransitSec / 60).rounded())))
                }
                if let after { parts.append(after) }
                detail = parts.joined(separator: " · ")
            } else {
                detail = ([after].compactMap { $0 } + [localized("Ortalamanız burada hesaplanır")]).joined(separator: " · ")
            }
        case .radar:
            kicker = c.radarCount > 1 ? String(format: localized("%lld Sabit Radar"), c.radarCount) : localized("Sabit Radar")
            title = after ?? ""
            detail = c.roadName.trimmingCharacters(in: .whitespaces).isEmpty ? localized("Anlık hızınız ölçülür") : c.roadName
        }
        // Boş başlık üst etiketin yerini alır.
        if title.trimmingCharacters(in: .whitespaces).isEmpty { return ("", kicker, detail) }
        return (kicker, title, detail)
    }

    /// Bir kilometrenin altında "450 m", üstünde "1,2 km" (SDK gibi).
    static func formatDistance(_ meters: Double) -> String {
        if meters < 995 { return "\(Int((max(0, meters) / 10).rounded()) * 10) m" }
        let tenths = Int((meters / 100).rounded())
        return "\(tenths / 10),\(tenths % 10) km"
    }

    /// 10 km altında bir ondalık, üstünde tam kilometre.
    static func formatKilometres(_ meters: Double) -> String {
        if meters >= 9950 { return "\(Int((meters / 1000).rounded()))" }
        let tenths = Int((meters / 100).rounded())
        return tenths % 10 == 0 ? "\(tenths / 10)" : "\(tenths / 10),\(tenths % 10)"
    }

    // MARK: Ölçüm

    fileprivate static func font(_ size: CGFloat, bold: Bool) -> UIFont {
        UIFont.systemFont(ofSize: size, weight: bold ? .semibold : .regular)
    }

    private func measure() -> Layout? {
        guard let value = content else { return nil }
        let maxText = fit == .narrow ? Self.narrowText : Self.maxText
        let textLines: Int
        switch fit {
        case .full: textLines = 2
        case .short: textLines = 1
        case .narrow: textLines = 3
        }
        var lines: [Line] = []
        func add(_ text: String, _ size: CGFloat, _ bold: Bool, _ role: Line.Role, _ maxLines: Int) {
            guard !text.trimmingCharacters(in: .whitespaces).isEmpty else { return }
            let font = Self.font(size, bold: bold)
            for part in Self.wrap(text, font: font, maxWidth: maxText, maxLines: maxLines) {
                let width = ceil((part as NSString).size(withAttributes: [.font: font]).width)
                lines.append(Line(text: part, size: size, bold: bold, role: role, width: width, height: ceil(font.lineHeight)))
            }
        }
        let hasKicker = !texts.kicker.isEmpty
        add(texts.kicker, 11, true, .kicker, 1)
        add(texts.title, 15, true, .title, textLines)
        add(texts.detail, 12, false, .detail, textLines)
        var textW: CGFloat = 0
        var textH: CGFloat = 0
        for (index, line) in lines.enumerated() {
            let pill = hasKicker && index == 0
            textW = max(textW, line.width + (pill ? Self.pillPadX : 0))
            textH += line.height + (pill ? 2 * Self.pillPadY : 0)
        }
        textH += Self.lineGap * CGFloat(max(0, lines.count - 1))
        let hasSign = !value.limit.isEmpty && fit != .narrow
        let sign = hasSign ? Self.sign : 0
        let signGap = hasSign ? Self.signGap : 0
        return Layout(
            lines: lines,
            hasKicker: hasKicker,
            size: CGSize(width: Self.padLeft + textW + signGap + sign + Self.padRight,
                         height: max(textH, sign) + 2 * Self.padY),
            textHeight: textH,
            sign: hasSign
        )
    }

    /// `maxWidth` genişliğe sözcük kaydırma, en çok `maxLines` satır; son satır kısaltılır.
    private static func wrap(_ text: String, font: UIFont, maxWidth: CGFloat, maxLines: Int) -> [String] {
        func width(_ s: String) -> CGFloat { (s as NSString).size(withAttributes: [.font: font]).width }
        let words = text.split(separator: " ").map(String.init)
        var lines: [String] = []
        var current = ""
        for (index, word) in words.enumerated() {
            let candidate = current.isEmpty ? word : "\(current) \(word)"
            if width(candidate) <= maxWidth || current.isEmpty || maxLines == 1 { current = candidate; continue }
            lines.append(current)
            current = word
            if lines.count == maxLines - 1 { current = words[index...].joined(separator: " "); break }
        }
        if !current.isEmpty { lines.append(current) }
        return lines.prefix(maxLines).map { line in
            guard width(line) > maxWidth else { return line }
            var cut = line
            while !cut.isEmpty && width(cut + "…") > maxWidth { cut.removeLast() }
            return cut.trimmingCharacters(in: .whitespaces) + "…"
        }
    }
}

// MARK: - Çizim

/// Haritanın üstünde, pencere koordinatında çizilen kart katmanı (ContentView'a eklenir).
struct SpeedEnforcementCalloutOverlay: View {
    @ObservedObject private var callout = SpeedEnforcementCallout.shared
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        GeometryReader { proxy in
            if let presentation = callout.presentation {
                let origin = proxy.frame(in: .global).origin
                CalloutCard(presentation: presentation, dark: colorScheme == .dark)
                    .frame(width: presentation.rect.width, height: presentation.rect.height)
                    .position(x: presentation.rect.midX - origin.x, y: presentation.rect.midY - origin.y)
                    .onTapGesture { callout.onTapCard() } // Karta dokunmak kapatır.
            }
        }
        .ignoresSafeArea()
    }
}

private struct CalloutCard: View {
    let presentation: SpeedEnforcementCallout.Presentation
    let dark: Bool

    private typealias C = SpeedEnforcementCallout

    var body: some View {
        let layout = presentation.layout
        let colors = Colors(dark: dark, accent: presentation.accent)
        ZStack(alignment: .topLeading) {
            CalloutShape(side: presentation.side, tailOffset: presentation.tailOffset)
                .fill(colors.card)
                .shadow(color: colors.shadow, radius: 2, y: 2)

            VStack(alignment: .leading, spacing: C.lineGap) {
                ForEach(Array(layout.lines.enumerated()), id: \.offset) { index, line in
                    let text = Text(line.text)
                        .font(Font(C.font(line.size, bold: line.bold)))
                        .lineLimit(1)
                        .fixedSize()
                        .frame(height: line.height)
                    if layout.hasKicker && index == 0 {
                        text
                            .foregroundColor(colors.kickerText)
                            .padding(.vertical, C.pillPadY)
                            .background(
                                RoundedRectangle(cornerRadius: 6)
                                    .fill(colors.kickerFill)
                                    .padding(.horizontal, -C.pillPadX)
                            )
                    } else {
                        text.foregroundColor(line.role == .title ? colors.title : colors.detail)
                    }
                }
            }
            .frame(height: layout.size.height)
            .padding(.leading, C.padLeft)

            if layout.sign {
                // Hız limiti tabelası, yoldaki gibi: her temada beyaz yüz.
                ZStack {
                    Circle().fill(Color(hex: 0xD93025))
                    Circle().fill(Color.white).padding(4)
                    Text(presentation.limit)
                        .font(.system(size: presentation.limit.count > 2 ? 13 : 15, weight: .bold))
                        .foregroundColor(Color(hex: 0x16263D))
                }
                .frame(width: C.sign, height: C.sign)
                .position(x: layout.size.width - C.padRight - C.sign / 2, y: layout.size.height / 2)
            }
        }
        .frame(width: layout.size.width, height: layout.size.height, alignment: .topLeading)
    }

    private struct Colors {
        let card: Color
        let title: Color
        let detail: Color
        let shadow: Color
        let kickerFill: Color
        let kickerText: Color

        init(dark: Bool, accent: UInt32) {
            let cardHex: UInt32 = dark ? 0x26394B : 0xFFFFFF
            card = Color(hex: cardHex)
            title = Color(hex: dark ? 0xEDF4FB : 0x16263D)
            detail = Color(hex: dark ? 0x9BAFC1 : 0x5B6B80)
            shadow = dark ? Color.black.opacity(0.4) : Color(hex: 0x16263D).opacity(0.16)
            // Üst etiket: işaret renginin karta doğru tonu; yazı açıkta daha koyu, koyuda daha açık.
            let base: UInt32 = (dark && accent == 0x16263D) ? 0x9BAFC1 : accent
            kickerFill = Color(hex: Self.mix(base, cardHex, dark ? 0.78 : 0.88))
            kickerText = dark
                ? Color(hex: Self.mix(accent == 0x16263D ? 0x9BAFC1 : accent, 0xFFFFFF, 0.45))
                : Color(hex: Self.mix(accent, 0x000000, 0.12))
        }

        static func mix(_ from: UInt32, _ to: UInt32, _ t: Double) -> UInt32 {
            func c(_ shift: UInt32) -> UInt32 {
                let a = Double((from >> shift) & 0xFF), b = Double((to >> shift) & 0xFF)
                return UInt32((a + (b - a) * t).rounded())
            }
            return (c(16) << 16) | (c(8) << 8) | c(0)
        }
    }
}

/// Yuvarlak köşeli kart ve işarete bakan kuyruk.
private struct CalloutShape: Shape {
    let side: SpeedEnforcementCallout.Side
    let tailOffset: CGFloat

    func path(in rect: CGRect) -> Path {
        let r = SpeedEnforcementCallout.radius
        let t = SpeedEnforcementCallout.tail
        let h = SpeedEnforcementCallout.tailHalf
        var path = Path(roundedRect: rect, cornerRadius: r)
        var tail = Path()
        switch side {
        case .above:
            tail.move(to: CGPoint(x: tailOffset - h, y: rect.maxY - 1))
            tail.addLine(to: CGPoint(x: tailOffset + h, y: rect.maxY - 1))
            tail.addLine(to: CGPoint(x: tailOffset, y: rect.maxY + t))
        case .below:
            tail.move(to: CGPoint(x: tailOffset - h, y: rect.minY + 1))
            tail.addLine(to: CGPoint(x: tailOffset + h, y: rect.minY + 1))
            tail.addLine(to: CGPoint(x: tailOffset, y: rect.minY - t))
        case .right:
            tail.move(to: CGPoint(x: rect.minX + 1, y: tailOffset - h))
            tail.addLine(to: CGPoint(x: rect.minX + 1, y: tailOffset + h))
            tail.addLine(to: CGPoint(x: rect.minX - t, y: tailOffset))
        case .left:
            tail.move(to: CGPoint(x: rect.maxX - 1, y: tailOffset - h))
            tail.addLine(to: CGPoint(x: rect.maxX - 1, y: tailOffset + h))
            tail.addLine(to: CGPoint(x: rect.maxX + t, y: tailOffset))
        }
        tail.closeSubpath()
        path.addPath(tail)
        return path
    }
}
