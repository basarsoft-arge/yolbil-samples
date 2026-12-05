import CarPlay
import UIKit

/// Android Auto'daki 1–4 tabela senaryoları. Gerçek SDK verisine dönmek için enabled = false.
enum CarPlaySignTestData {
    static let enabled = false
    static let scenario = 3

    static var signs: [GatewaySign] { scenarios[scenario] ?? [] }
    private static let scenarios: [Int: [GatewaySign]] = [
        1: [
            GatewaySign(colour: "white", exit: "", lines: [
                [GatewaySignPart(text: "Ankara Şehir Merkezi", route: false)],
                [GatewaySignPart(text: "D200", route: true), GatewaySignPart(text: "Samsun Bulvarı", route: false)],
                [GatewaySignPart(text: "", route: false, pictogram: "airport")]
            ])
        ],
        2: [
            GatewaySign(colour: "blue", exit: "", lines: [
                [GatewaySignPart(text: "Eskişehir", route: false)],
                [GatewaySignPart(text: "Polatlı", route: false)],
                [GatewaySignPart(text: "Dumlupınar Bulvarı", route: false)]
            ]),
            GatewaySign(colour: "blue", exit: "", lines: [
                [GatewaySignPart(text: "Kızılay", route: false)]
            ])
        ],
        3: [
            GatewaySign(colour: "blue", exit: "7", lines: [
                [GatewaySignPart(text: "Çankaya", route: false)],
                [GatewaySignPart(text: "Dikmen Vadisi", route: false)]
            ]),
            GatewaySign(colour: "brown", exit: "", lines: [
                [GatewaySignPart(text: "Anıtkabir", route: false)],
                [GatewaySignPart(text: "Müze Bölgesi", route: false)]
            ]),
            GatewaySign(colour: "blue", exit: "", lines: [
                [GatewaySignPart(text: "O-20", route: true), GatewaySignPart(text: "Çevre Yolu", route: false)],
                [GatewaySignPart(text: "Konya Yolu Çok Uzun Hedef", route: false)],
                [GatewaySignPart(text: "", route: false, pictogram: "hospital")]
            ])
        ],
        4: [
            GatewaySign(colour: "green", exit: "", lines: [
                [GatewaySignPart(text: "İstanbul", route: false)],
                [GatewaySignPart(text: "Bolu Dağı Tüneli", route: false)],
                [GatewaySignPart(text: "O-4", route: true)]
            ]),
            GatewaySign(colour: "blue", exit: "3A", lines: [
                [GatewaySignPart(text: "Üniversiteler Mahallesi", route: false)],
                [GatewaySignPart(text: "Bilkent", route: false)]
            ]),
            GatewaySign(colour: "white", exit: "", lines: [
                [GatewaySignPart(text: "", route: false, pictogram: "airport"), GatewaySignPart(text: "Esenboğa Havalimanı", route: false)],
                [GatewaySignPart(text: "D140", route: true), GatewaySignPart(text: "Akyurt", route: false)]
            ]),
            GatewaySign(colour: "blue", exit: "", lines: [
                [GatewaySignPart(text: "Sanayi Bölgesi Kuzey Kapısı", route: false)],
                [GatewaySignPart(text: "", route: false, pictogram: "industrial_area")],
                [GatewaySignPart(text: "Servis Yolu", route: false)]
            ])
        ]
    ]
}

/// Android Auto ile aynı veri seçimi: aktif manevra, geçerli mesafe, 1500 m, ilk iki tabela.
func carPlaySigns(_ guidance: GatewayGuidance?) -> [GatewaySign] {
    if CarPlaySignTestData.enabled { return Array(CarPlaySignTestData.signs.prefix(maxVisibleSignboards)) }
    guard let guidance, !guidance.passedSign,
          guidance.selectPanel(distanceToManeuver: guidance.distanceToManeuver) == .sign else { return [] }
    return Array(guidance.signs.prefix(maxVisibleSignboards))
}

/// Android'in 500×280 tasarımını UIKit ile çizer; CarPlay native kavşak alanına oranını koruyarak verir.
final class CarPlaySignGuidanceRenderer {
    static let imageSize = CGSize(width: 140, height: 78.4)
    private var cachedSigns: [GatewaySign] = []
    private var cachedImage: UIImage?

    func image(for guidance: GatewayGuidance?) -> UIImage? {
        let signs = carPlaySigns(guidance)
        guard !signs.isEmpty else {
            cachedSigns = []
            cachedImage = nil
            return nil
        }
        if signs == cachedSigns { return cachedImage }
        let format = UIGraphicsImageRendererFormat.default()
        // 140×78.4 pt için tam piksel boyutu (700×392); en-boy oranını yuvarlama.
        format.scale = 5
        format.opaque = false
        let image = UIGraphicsImageRenderer(size: Self.imageSize, format: format).image { context in
            let cg = context.cgContext
            cg.scaleBy(x: 0.28, y: 0.28)
            Self.gradient(in: CGRect(x: 0, y: 0, width: 500, height: 280), radius: 16,
                          top: Self.color(0x172F46), bottom: Self.color(0x102235), context: cg)
            let pattern = signs.count == 1 ? [1] : signs.count == 2 ? [2] : signs.count == 3 ? [2, 1] : [2, 2]
            let gap: CGFloat = signs.count == 1 ? 0 : 2
            let height = (272 - gap * CGFloat(pattern.count - 1)) / CGFloat(pattern.count)
            var index = 0
            for (row, columns) in pattern.enumerated() {
                let width = (492 - gap * CGFloat(columns - 1)) / CGFloat(columns)
                for column in 0..<columns {
                    let rect = CGRect(x: 4 + CGFloat(column) * (width + gap),
                                      y: 4 + CGFloat(row) * (height + gap), width: width, height: height)
                    Self.draw(signs[index], in: rect, twoPanel: signs.count == 2, context: cg)
                    index += 1
                }
            }
        }.withRenderingMode(.alwaysOriginal)
        cachedSigns = signs
        cachedImage = image
        return image
    }

    private static func gradient(in rect: CGRect, radius: CGFloat, top: UIColor, bottom: UIColor, context: CGContext) {
        context.saveGState()
        UIBezierPath(roundedRect: rect, cornerRadius: radius).addClip()
        let gradient = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(),
                                  colors: [top.cgColor, bottom.cgColor] as CFArray, locations: [0, 1])!
        context.drawLinearGradient(gradient, start: CGPoint(x: 0, y: rect.minY),
                                   end: CGPoint(x: 0, y: rect.maxY), options: [])
        context.restoreGState()
    }

    private static func draw(_ sign: GatewaySign, in rect: CGRect, twoPanel: Bool, context: CGContext) {
        let (background, ink) = style(sign.colour)
        var red: CGFloat = 0, green: CGFloat = 0, blue: CGFloat = 0, alpha: CGFloat = 0
        background.getRed(&red, green: &green, blue: &blue, alpha: &alpha)
        let bottom = UIColor(red: floor(red * 255 * 0.92) / 255,
                             green: floor(green * 255 * 0.92) / 255,
                             blue: floor(blue * 255 * 0.92) / 255, alpha: 1)
        gradient(in: rect, radius: 7, top: background, bottom: bottom, context: context)
        ink.setStroke()
        let border = UIBezierPath(roundedRect: rect.insetBy(dx: 2, dy: 2), cornerRadius: 7)
        border.lineWidth = 4
        border.stroke()
        let gridCell = rect.width < 250
        var content = rect.insetBy(dx: gridCell ? 10 : 9, dy: gridCell ? 7 : 8)
        if sign.hasExit {
            let font = UIFont.boldSystemFont(ofSize: 12)
            let label = "ÇIKIŞ \(sign.exit)"
            let width = textWidth(label, font: font) + 12
            let exitRect = CGRect(x: content.midX - width / 2, y: content.minY, width: width, height: 18)
            let exitBorder = UIBezierPath(roundedRect: exitRect, cornerRadius: 3)
            exitBorder.lineWidth = 1
            exitBorder.stroke()
            drawText(label, in: exitRect, font: font, ink: ink)
            let offset = exitRect.height + 4
            content.origin.y += offset
            content.size.height -= offset
        }
        let rows = sign.lines.map { $0.compactMap(renderable) }.filter { !$0.isEmpty }
        guard !rows.isEmpty else { return }
        let size = fittedSize(rows, in: content, panel: rect, twoPanel: twoPanel)
        let font = UIFont.boldSystemFont(ofSize: size)
        let lineHeight = size * 1.16
        var y = content.minY + max(0, (content.height - CGFloat(rows.count) * lineHeight) / 2)
        for row in rows {
            var x = content.minX + max(0, (content.width - rowWidth(row, font: font)) / 2)
            for part in row {
                let width = partWidth(part, font: font)
                if part.pictogram == "airport" {
                    let side = airportSize(size)
                    drawAirport(in: CGRect(x: x, y: y + (lineHeight - side) / 2, width: side, height: side), ink: ink, context: context)
                } else if part.route {
                    let ref = part.text.uppercased(with: Locale(identifier: "en_US_POSIX"))
                    let shield: UIColor
                    let shieldInk: UIColor
                    if ref.hasPrefix("O") { shield = color(0xF3C94E); shieldInk = color(0x18252D) }
                    else if ref.hasPrefix("E") { shield = color(0x096644); shieldInk = .white }
                    else if ref.hasPrefix("D") { shield = color(0x185AB4); shieldInk = .white }
                    else { shield = background; shieldInk = ink }
                    let badgeRect = CGRect(x: x, y: y + (lineHeight - size * 1.35) / 2, width: width, height: size * 1.35)
                    let badge = UIBezierPath(roundedRect: badgeRect, cornerRadius: 4)
                    shield.setFill()
                    badge.fill()
                    (shield == background ? ink : UIColor.white).setStroke()
                    badge.lineWidth = 1
                    badge.stroke()
                    drawText(part.text, in: badgeRect, font: font, ink: shieldInk)
                } else {
                    drawText(part.text, in: CGRect(x: x, y: y, width: width, height: lineHeight), font: font, ink: ink)
                }
                x += width + gap(size)
            }
            y += lineHeight
        }
    }

    private static func fittedSize(_ rows: [[GatewaySignPart]], in content: CGRect, panel: CGRect, twoPanel: Bool) -> CGFloat {
        let count = rows.count
        let preferred: CGFloat
        if twoPanel {
            preferred = count <= 1 ? 34 : count == 2 ? 32 : count <= 4 ? 28 : 23
        } else {
            let widthSize: CGFloat = panel.width >= 450 ? 36 : panel.width >= 230 ? 25 : panel.width >= 155 ? 19 : 16
            let rowScale: CGFloat = count >= 6 ? 0.74 : count >= 4 ? 0.84 : count >= 3 ? 0.92 : 1
            preferred = widthSize * rowScale
        }
        var low: CGFloat = twoPanel ? 10 : 9
        var high = min(preferred, max(1, content.height) / CGFloat(count) / 1.16)
        if twoPanel { high = max(low, high) }
        for _ in 0..<(twoPanel ? 16 : 14) {
            let candidate = (low + high) / 2
            let font = UIFont.boldSystemFont(ofSize: candidate)
            if CGFloat(count) * candidate * 1.16 <= max(1, content.height),
               rows.allSatisfy({ rowWidth($0, font: font) <= content.width }) { low = candidate }
            else { high = candidate }
        }
        return max(twoPanel ? 10 : 9, low)
    }

    private static func textWidth(_ text: String, font: UIFont) -> CGFloat {
        (text as NSString).size(withAttributes: [.font: font]).width
    }

    private static func drawText(_ text: String, in rect: CGRect, font: UIFont, ink: UIColor) {
        let point = CGPoint(x: rect.midX - textWidth(text, font: font) / 2, y: rect.midY - font.lineHeight / 2)
        (text as NSString).draw(at: point, withAttributes: [.font: font, .foregroundColor: ink])
    }

    private static func gap(_ size: CGFloat) -> CGFloat { min(7, max(3, size * 0.22)) }
    private static func routePad(_ size: CGFloat) -> CGFloat { min(7, max(4, size * 0.32)) }
    private static func airportSize(_ size: CGFloat) -> CGFloat { min(32, max(14, size * 1.18)) }

    private static func rowWidth(_ row: [GatewaySignPart], font: UIFont) -> CGFloat {
        row.reduce(0) { $0 + partWidth($1, font: font) } + CGFloat(max(0, row.count - 1)) * gap(font.pointSize)
    }

    private static func partWidth(_ part: GatewaySignPart, font: UIFont) -> CGFloat {
        if part.pictogram == "airport" { return airportSize(font.pointSize) }
        return textWidth(part.text, font: font) + (part.route ? routePad(font.pointSize) * 2 : 0)
    }

    /// Android ile aynı uçak silueti; işletim sisteminin SF Symbol sürümünden bağımsız.
    private static func drawAirport(in rect: CGRect, ink: UIColor, context: CGContext) {
        context.saveGState()
        context.translateBy(x: rect.minX, y: rect.minY)
        context.scaleBy(x: rect.width / 24, y: rect.height / 24)
        let path = UIBezierPath()
        path.move(to: CGPoint(x: 21, y: 16)); path.addLine(to: CGPoint(x: 21, y: 14))
        path.addLine(to: CGPoint(x: 13, y: 9)); path.addLine(to: CGPoint(x: 13, y: 3.5))
        path.addCurve(to: CGPoint(x: 11.5, y: 2), controlPoint1: CGPoint(x: 13, y: 2.67), controlPoint2: CGPoint(x: 12.33, y: 2))
        path.addCurve(to: CGPoint(x: 10, y: 3.5), controlPoint1: CGPoint(x: 10.67, y: 2), controlPoint2: CGPoint(x: 10, y: 2.67))
        for point in [CGPoint(x: 10, y: 9), CGPoint(x: 2, y: 14), CGPoint(x: 2, y: 16), CGPoint(x: 10, y: 13.5),
                      CGPoint(x: 10, y: 19), CGPoint(x: 8, y: 20.5), CGPoint(x: 8, y: 22), CGPoint(x: 11.5, y: 21),
                      CGPoint(x: 15, y: 22), CGPoint(x: 15, y: 20.5), CGPoint(x: 13, y: 19), CGPoint(x: 13, y: 13.5)] {
            path.addLine(to: point)
        }
        path.close()
        ink.setFill()
        path.fill()
        context.restoreGState()
    }

    private static func renderable(_ part: GatewaySignPart) -> GatewaySignPart? {
        if part.pictogram == "airport" { return GatewaySignPart(text: "", route: part.route, pictogram: "airport") }
        let fallback = ["bus_station": "Otogar", "ferry": "Feribot", "hospital": "Hastane", "industrial_area": "Sanayi"]
        let value = part.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? fallback[part.pictogram, default: ""] : part.text
        return value.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? nil : GatewaySignPart(text: value, route: part.route)
    }

    private static func color(_ rgb: UInt32) -> UIColor {
        UIColor(red: CGFloat((rgb >> 16) & 255) / 255, green: CGFloat((rgb >> 8) & 255) / 255,
                blue: CGFloat(rgb & 255) / 255, alpha: 1)
    }

    private static func style(_ value: String) -> (UIColor, UIColor) {
        let name = value.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let backgrounds: [String: UInt32] = ["green": 0x086548, "yeşil": 0x086548, "#008000": 0x086548,
            "blue": 0x1556A0, "mavi": 0x1556A0, "#0000ff": 0x1556A0, "brown": 0x784B32,
            "red": 0xB3261E, "grey": 0x6B6B6B, "gray": 0x6B6B6B, "black": 0x222B36,
            "white": 0xF7FAFC, "beyaz": 0xF7FAFC, "#ffffff": 0xF7FAFC, "#fff": 0xF7FAFC,
            "orange": 0xF0A128, "turuncu": 0xF0A128, "#ffa500": 0xF0A128,
            "yellow": 0xF0D049, "sarı": 0xF0D049, "#ffff00": 0xF0D049]
        let light = ["white", "beyaz", "#ffffff", "#fff", "orange", "turuncu", "#ffa500", "yellow", "sarı", "#ffff00"].contains(name)
        return (color(backgrounds[name, default: 0x344859]), light ? color(0x14212D) : .white)
    }
}
