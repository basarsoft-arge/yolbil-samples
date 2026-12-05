//
//  CarPlayEnforcementRenderer.swift
//  Yolbil Navigasyon
//
//  CarPlay hız koridoru/radar satırı: manevra kartının ikinci satırı (Android AACorridorCardRenderer).
//  Yaklaşma: [kamera Hız Koridoru · 300 m]. İçeride: [kamera ort. hız] │ [tabela] │ [kalan].
//  CarPlay burada yalnız ≤64×25 pt görsel ekleri gösterir; bölümler görsel olarak çizilir.
//

import CarPlay
import UIKit

/// İkinci manevra satırında gösterilen hız denetimi bilgisi.
struct CarPlayEnforcementLine {
    enum Kind: Equatable { case radar, approach, inside }
    /// Android AACorridorCardRenderer.Tone (+ radar).
    enum Tone: Equatable { case radar, approach, ok, above, unknown }

    /// Değer ve birimi (ör. "115" + "km/sa").
    struct Value: Equatable {
        let number: String
        let unit: String?
        var plain: String { unit.map { "\(number)\u{00A0}\($0)" } ?? number }
    }

    let kind: Kind
    let tone: Tone
    /// Sol bölüm (kamera yanındaki değer).
    let lead: Value
    /// Orta bölüm: hız sınırı tabelası; 0 ise yok.
    let limitKmh: Int
    /// Sağ bölüm: kalan mesafe.
    let trail: Value?
    /// Düz metin karşılığı; değişiklik karşılaştırması için.
    let variants: [String]
    /// CarPlay koyu görünümde mi (kart zemini koyu; açıkta beyaz).
    var dark = true

    /// Aynı aşama, renk ve tema mı.
    func samePhase(as other: CarPlayEnforcementLine?) -> Bool {
        guard let other else { return false }
        return kind == other.kind && tone == other.tone && limitKmh == other.limitKmh && dark == other.dark
    }

    /// En sık yenilenme aralığı (her yenileme üst kartı da çizdirir); yaklaşmada 100 m adımlar atlanmasın.
    var refreshInterval: TimeInterval {
        switch kind {
        case .inside: return 30
        case .approach, .radar: return 2
        }
    }

    /// Şu anki satır; yoksa nil. Ana thread.
    static func current(dark: Bool) -> CarPlayEnforcementLine? {
        var line = current()
        line?.dark = dark
        return line
    }

    /// Yakın radar koridordan önce gelir.
    private static func current() -> CarPlayEnforcementLine? {
        let state = SpeedEnforcementUiState.shared
        let radar = state.radarApproachM
        if radar >= 0 {
            let distance = approachDistance(radar)
            let title = String(format: text("Radar · %@"), distance.number)
            return CarPlayEnforcementLine(kind: .radar, tone: .radar,
                                          lead: Value(number: title, unit: distance.unit), limitKmh: 0, trail: nil,
                                          variants: [String(format: text("Radar · %@"), distance.plain)])
        }
        guard let hud = state.corridorHud else { return nil }
        if hud.approaching {
            let entry = approachDistance(hud.distanceToEntryM)
            let title = String(format: text("Hız Koridoru · %@"), entry.number)
            return CarPlayEnforcementLine(kind: .approach, tone: .approach,
                                          lead: Value(number: title, unit: entry.unit), limitKmh: 0, trail: nil,
                                          variants: [String(format: text("Hız Koridoru · %@"), entry.plain)])
        }
        let remaining = corridorDistance(hud.remainingM)
        let average = Value(number: hud.averageKmh.map { "\($0)" } ?? "—",
                            unit: hud.averageKmh == nil ? nil : text("km/sa"))
        let tone: Tone = hud.averageKmh == nil ? .unknown : (hud.aboveLimit ? .above : .ok)
        return CarPlayEnforcementLine(kind: .inside, tone: tone, lead: average, limitKmh: hud.limitKmh,
                                      trail: remaining, variants: ["\(average.plain)  │  \(remaining.plain)"])
    }

    /// ≥10 km tam km, 1–10 km 0,1 km, altı 100 m.
    private static func corridorDistance(_ metres: Double) -> Value {
        if metres >= 10_000 { return Value(number: "\(Int((metres / 1000).rounded()))", unit: "km") }
        if metres >= 1000 {
            return Value(number: String(format: "%.1f", locale: Locale.current, metres / 1000), unit: "km")
        }
        return Value(number: "\(max(100, Int((metres / 100).rounded()) * 100))", unit: "m")
    }

    /// 100 m adımla, ≥1 km 0,1 km.
    private static func approachDistance(_ metres: Double) -> Value {
        if metres >= 1000 {
            return Value(number: String(format: "%.1f", locale: Locale.current, metres / 1000), unit: "km")
        }
        return Value(number: "\(max(100, Int((metres / 100).rounded()) * 100))", unit: "m")
    }

    private static func text(_ key: String.LocalizationValue) -> String {
        String(localized: key, bundle: LanguageChangeHelper.bundle)
    }
}

/// Satırı ikinci manevra olarak hazırlar.
final class CarPlayEnforcementRenderer {
    static let maneuverUserInfo = "speedEnforcement"

    /// Bölüm genişlikleri (pt); toplam 160 pt, en dar kartta (~175 pt) tek satıra sığar.
    private static let leadWidth: CGFloat = 76
    private static let signWidth: CGFloat = 27
    private static let trailWidth: CGFloat = 45
    private static let separatorWidth: CGFloat = 6
    private static let singleWidth: CGFloat = 160

    /// CarPlay metin eki sınırı: 64×25 pt.
    private static let height: CGFloat = 25
    private static let maxTileWidth: CGFloat = 64

    /// Yazı ve ayırıcı rengi: koyu kartta beyaz, açık kartta koyu lacivert.
    private static func textColor(dark: Bool) -> UIColor { dark ? .white : rgb(22, 38, 61) }

    /// Yazı boyutları; sığmazsa hepsi birlikte küçülür.
    private static let maxNumberSize: CGFloat = 17
    private static let minNumberSize: CGFloat = 8
    private static let unitRatio: CGFloat = 0.65
    private static let cameraRatio: CGFloat = 1.1

    func maneuver(for line: CarPlayEnforcementLine) -> CPManeuver {
        let maneuver = CPManeuver()
        maneuver.instructionVariants = line.variants
        maneuver.attributedInstructionVariants = [Self.attributedLine(line)]
        maneuver.userInfo = Self.maneuverUserInfo
        return maneuver
    }

    // MARK: Satır

    private static func attributedLine(_ line: CarPlayEnforcementLine) -> NSAttributedString {
        let result = NSMutableAttributedString()
        let color = textColor(dark: line.dark)
        let hasColumns = line.limitKmh > 0 || line.trail != nil
        append(drawLead(line, width: hasColumns ? leadWidth : singleWidth, color: color), to: result)
        if line.limitKmh > 0 {
            append(drawSeparator(color: color), to: result)
            append(drawSign(line.limitKmh), to: result)
        }
        if let trail = line.trail {
            append(drawSeparator(color: color), to: result)
            append(drawSection(width: trailWidth) { rect in
                let size = fittingSize(trail, extra: 0, maxWidth: rect.width - 2)
                let text = styled(trail, size: size, color: color)
                let textSize = text.size()
                text.draw(at: CGPoint(x: (rect.width - textSize.width) / 2, y: (rect.height - textSize.height) / 2))
            }, to: result)
        }
        return result
    }

    /// Bölümü ≤64 pt'lik bitişik dilimler hâlinde ekler.
    private static func append(_ image: UIImage, to result: NSMutableAttributedString) {
        guard let cgImage = image.cgImage else { return }
        let scale = image.scale
        let tiles = Int((image.size.width / maxTileWidth).rounded(.up))
        let tileWidth = image.size.width / CGFloat(tiles)
        for index in 0..<tiles {
            let crop = CGRect(x: CGFloat(index) * tileWidth * scale, y: 0,
                              width: tileWidth * scale, height: image.size.height * scale).integral
            guard let piece = cgImage.cropping(to: crop) else { continue }
            let attachment = NSTextAttachment()
            attachment.image = UIImage(cgImage: piece, scale: scale, orientation: .up)
                .withRenderingMode(.alwaysOriginal)
            attachment.bounds = CGRect(x: 0, y: -6, width: CGFloat(piece.width) / scale, height: height)
            result.append(NSAttributedString(attachment: attachment))
        }
    }

    // MARK: Bölümler

    private static func drawSection(width: CGFloat, _ draw: (CGRect) -> Void) -> UIImage {
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 3
        format.opaque = false
        let size = CGSize(width: width, height: height)
        return UIGraphicsImageRenderer(size: size, format: format).image { _ in
            draw(CGRect(origin: .zero, size: size))
        }
    }

    /// Kamera ve değer, bölümde ortalı.
    private static func drawLead(_ line: CarPlayEnforcementLine, width: CGFloat, color: UIColor) -> UIImage {
        drawSection(width: width) { rect in
            let gapRatio: CGFloat = 0.2
            let size = fittingSize(line.lead, extra: cameraRatio + gapRatio, maxWidth: rect.width - 2)
            let camera = size * cameraRatio, gap = size * gapRatio
            let text = styled(line.lead, size: size, color: color)
            let textSize = text.size()
            let x = (rect.width - camera - gap - textSize.width) / 2
            drawCamera(in: CGRect(x: x, y: (rect.height - camera) / 2, width: camera, height: camera),
                       color: accent(for: line.tone))
            text.draw(at: CGPoint(x: x + camera + gap, y: (rect.height - textSize.height) / 2))
        }
    }

    /// Hız sınırı tabelası.
    private static func drawSign(_ limit: Int) -> UIImage {
        drawSection(width: signWidth) { rect in
            let side: CGFloat = 22
            let circle = CGRect(x: (rect.width - side) / 2, y: (rect.height - side) / 2, width: side, height: side)
            UIColor.white.setFill()
            UIBezierPath(ovalIn: circle).fill()
            let ring = UIBezierPath(ovalIn: circle.insetBy(dx: 1.4, dy: 1.4))
            ring.lineWidth = 2.8
            rgb(217, 48, 37).setStroke()
            ring.stroke()
            let value = "\(limit)" as NSString
            let font = UIFont.systemFont(ofSize: value.length > 2 ? 9 : 11, weight: .heavy)
            let attributes: [NSAttributedString.Key: Any] = [.font: font, .foregroundColor: rgb(22, 38, 61)]
            let size = value.size(withAttributes: attributes)
            value.draw(at: CGPoint(x: circle.midX - size.width / 2, y: circle.midY - size.height / 2),
                       withAttributes: attributes)
        }
    }

    /// İnce dikey ayırıcı çizgi.
    private static func drawSeparator(color: UIColor) -> UIImage {
        drawSection(width: separatorWidth) { rect in
            color.withAlphaComponent(0.35).setFill()
            UIBezierPath(rect: CGRect(x: (rect.width - 1) / 2, y: 3, width: 1, height: rect.height - 6)).fill()
        }
    }

    // MARK: Yazı

    /// Sayı kalın, birim küçük.
    private static func styled(_ value: CarPlayEnforcementLine.Value, size: CGFloat,
                               color: UIColor = .white) -> NSAttributedString {
        let result = NSMutableAttributedString(string: value.number, attributes: [
            .font: UIFont.systemFont(ofSize: size, weight: .bold), .foregroundColor: color
        ])
        if let unit = value.unit {
            result.append(NSAttributedString(string: "\u{00A0}" + unit, attributes: [
                .font: UIFont.systemFont(ofSize: size * unitRatio, weight: .semibold),
                .foregroundColor: color.withAlphaComponent(0.85)
            ]))
        }
        return result
    }

    /// Genişliğe sığan en büyük yazı boyutu.
    private static func fittingSize(_ value: CarPlayEnforcementLine.Value, extra: CGFloat, maxWidth: CGFloat) -> CGFloat {
        var size = maxNumberSize
        while size > minNumberSize, styled(value, size: size).size().width + size * extra > maxWidth {
            size -= 0.5
        }
        return size
    }

    /// Durum renginde kamera simgesi.
    private static func drawCamera(in rect: CGRect, color: UIColor) {
        let s = rect.width / 24
        func r(_ x: CGFloat, _ y: CGFloat, _ w: CGFloat, _ h: CGFloat) -> CGRect {
            CGRect(x: rect.minX + x * s, y: rect.minY + y * s, width: w * s, height: h * s)
        }
        color.setFill()
        UIBezierPath(roundedRect: r(8, 4, 8, 4), cornerRadius: 1.5 * s).fill()
        UIBezierPath(roundedRect: r(2, 6.5, 20, 14), cornerRadius: 3.5 * s).fill()
        let lens = r(7.5, 8.5, 9, 9)
        UIColor.black.withAlphaComponent(0.45).setFill()
        UIBezierPath(ovalIn: lens).fill()
        color.setFill()
        UIBezierPath(ovalIn: lens.insetBy(dx: 2.2 * s, dy: 2.2 * s)).fill()
    }

    // MARK: Renkler (Android AACorridorCardRenderer accentOf)

    private static func accent(for tone: CarPlayEnforcementLine.Tone) -> UIColor {
        switch tone {
        case .ok: return rgb(52, 211, 120)
        case .above, .radar: return rgb(248, 92, 80)
        case .approach: return rgb(242, 181, 68)
        case .unknown: return rgb(150, 164, 178)
        }
    }

    private static func rgb(_ r: CGFloat, _ g: CGFloat, _ b: CGFloat) -> UIColor {
        UIColor(red: r / 255, green: g / 255, blue: b / 255, alpha: 1)
    }
}
