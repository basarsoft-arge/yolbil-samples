//
//  CarPlayGuidanceRenderers.swift
//  Yolbil Navigasyon
//
//  CarPlay şerit rehberi ve manevra simgeleri.
//

import CarPlay
import UIKit

struct CarPlayLaneArrow: Equatable {
    let direction: String
    let recommended: Bool
}

/// Eksik veride de şerit konumlarını korur.
func carPlayLaneArrows(_ guidance: GatewayGuidance?) -> [[CarPlayLaneArrow]] {
    guard let guidance, let distance = guidance.distanceToManeuver else { return [] }
    // Şeridi tabela görünürken veya manevraya 1000 m kalınca göster.
    let panel = guidance.selectPanel(distanceToManeuver: distance)
    guard guidance.showLaneStrip(panel: panel, distanceToManeuver: distance) else { return [] }

    let known: Set<String> = ["straight", "left", "right", "slight_left", "slight_right",
                              "sharp_left", "sharp_right", "uturn_left", "uturn_right"]
    if guidance.lanes.contains(where: { $0.directions.isEmpty || $0.directions.contains { !known.contains($0) } }) {
        return []
    }

    let arrows = guidance.lanes.map { lane -> [CarPlayLaneArrow] in
        let highlighted = guidance.highlightedLaneDirection(lane)
        var seen = Set<String>()
        return lane.directions.filter { seen.insert($0).inserted }.map {
            CarPlayLaneArrow(direction: $0, recommended: $0 == highlighted)
        }
    }
    // Önerilen şerit yoksa rehber gösterme.
    return arrows.contains(where: { $0.contains { $0.recommended } }) ? arrows : []
}

// MARK: - Şerit rehberi

/// Şerit oklarını CarPlay'in kendi görünümüne aktarır.
final class CarPlayLaneGuidanceRenderer {
    private var cachedArrows: [[CarPlayLaneArrow]] = []

    /// Zayıf referans kullanan host için rehberi şeritler değişene kadar korur.
    private var cachedInstruction = ""
    private var cachedGuidance: AnyObject?

    @available(iOS 18.0, *)
    func laneGuidance(for guidance: GatewayGuidance?) -> CPLaneGuidance? {
        let lanes = carPlayLaneArrows(guidance)
        guard !lanes.isEmpty else {
            cachedArrows = []
            cachedInstruction = ""
            cachedGuidance = nil
            return nil
        }
        let instruction = guidance?.laneInstruction() ?? ""
        if lanes == cachedArrows, instruction == cachedInstruction,
           let existing = cachedGuidance as? CPLaneGuidance {
            return existing
        }
        cachedArrows = lanes
        cachedInstruction = instruction

        let laneGuidance = CPLaneGuidance()
        laneGuidance.lanes = lanes.map { arrows in
            let highlighted = arrows.first { $0.recommended }
            let others = arrows.filter { !$0.recommended }.map { Self.angle($0.direction) }
            if let highlighted {
                return CPLane(angles: others,
                              highlightedAngle: Self.angle(highlighted.direction),
                              isPreferred: true)
            }
            return CPLane(angles: arrows.map { Self.angle($0.direction) })
        }
        // CarPlay boş metin seçeneğiyle şerit rehberini göstermiyor.
        laneGuidance.instructionVariants = [instruction.isEmpty ? "Şerit yönleri" : instruction]
        cachedGuidance = laneGuidance
        return laneGuidance
    }

    /// Düz 0°, sağ pozitif ve sol negatif şerit açısıdır.
    private static func angle(_ direction: String) -> Measurement<UnitAngle> {
        let degrees: Double
        switch direction {
        case "straight": degrees = 0
        case "slight_right": degrees = 45
        case "right": degrees = 90
        case "sharp_right": degrees = 135
        case "uturn_right": degrees = 180
        case "slight_left": degrees = -45
        case "left": degrees = -90
        case "sharp_left": degrees = -135
        case "uturn_left": degrees = -180
        default: degrees = 0
        }
        return Measurement(value: degrees, unit: UnitAngle.degrees)
    }
}

// MARK: - Manevra tipi

/// Komutu CarPlay manevra tipine çevirir; özel eşleşmeler önce gelir.
@available(iOS 17.4, *)
func carPlayManeuverType(forDirection command: String) -> CPManeuverType {
    let c = command.uppercased()
    func has(_ needle: String) -> Bool { c.contains(needle) }

    if has("TURN_FAR_LEFT") || has("TURN_SLIGHT_LEFT") || has("SECOND_LEFT")
        || has("THIRD_LEFT") || has("CONTINUE_LEFT") { return .slightLeftTurn }
    if has("TURN_FAR_RIGHT") || has("TURN_SLIGHT_RIGHT") || has("SECOND_RIGHT")
        || has("THIRD_RIGHT") || has("CONTINUE_RIGHT") { return .slightRightTurn }
    // CarPlay'deki özel "yol sonunda dön" tipini kullan.
    if has("TURN_LEFT_AT_THE_END_OF_ROAD") { return .leftTurnAtEnd }
    if has("TURN_LEFT") { return .leftTurn }
    if has("TURN_RIGHT_AT_THE_END_OF_ROAD") { return .rightTurnAtEnd }
    if has("TURN_RIGHT") { return .rightTurn }
    if has("UTURN") || has("U-TURN") { return .uTurn }
    if has("ON_RAMP") { return .onRamp }
    if has("OFF_RAMP") { return .offRamp }
    if has("FORK_LEFT") { return .keepLeft }
    if has("FORK_RIGHT") { return .keepRight }
    if has("MERGE") { return .changeHighway }
    if has("ROUNDABOUT") && has("EXIT") { return .exitRoundabout }
    if has("ROUNDABOUT") { return .enterRoundabout }
    if has("GO_STRAIGHT") || has("STRAIGHT") { return .straightAhead }
    if has("FERRY") { return .enter_Ferry }
    if has("REACHED_YOUR_DESTINATION") || has("DESTINATION_RIGHT") { return .arriveAtDestinationRight }
    if has("DESTINATION_LEFT") { return .arriveAtDestinationLeft }
    if has("DESTINATION_STRAIGHT") || has("WILL_REACH_YOUR_DESTINATION") { return .arriveAtDestination }
    if has("DESTINATION") { return .arriveAtDestination }
    return .noTurn
}

// MARK: - Şerit sembolü (CarPlay ekranı)

/// Şerit simgesini ikinci manevra için 120×18 pt alana çizer.
final class CarPlayLaneSymbolRenderer {
    static let maximumSize = CGSize(width: 120, height: 18)

    /// Ok çizim alanı: x ∈ [-25, 25], y ∈ [5, 68].
    private static let sourceSize = CGSize(width: 50, height: 63)
    private static let sourceTop: CGFloat = 5

    private var cachedArrows: [[CarPlayLaneArrow]] = []
    private var cachedImageSet: CPImageSet?

    func imageSet(for guidance: GatewayGuidance?) -> CPImageSet? {
        let lanes = carPlayLaneArrows(guidance)
        guard !lanes.isEmpty else {
            cachedArrows = []
            cachedImageSet = nil
            return nil
        }
        if lanes == cachedArrows, let cached = cachedImageSet { return cached }
        let set = CPImageSet(lightContentImage: Self.render(lanes, dark: false),
                             darkContentImage: Self.render(lanes, dark: true))
        cachedArrows = lanes
        cachedImageSet = set
        return set
    }

    private static func render(_ lanes: [[CarPlayLaneArrow]], dark: Bool) -> UIImage {
        let size = maximumSize
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 3
        format.opaque = false

        return UIGraphicsImageRenderer(size: size, format: format).image { context in
            let cg = context.cgContext
            let cell = size.width / CGFloat(lanes.count)
            // En-boy oranını koruyarak oku hücreye sığdır.
            let scale = min(cell / sourceSize.width, size.height / sourceSize.height)

            cg.setLineCap(.round)
            cg.setLineJoin(.round)

            for (index, arrows) in lanes.enumerated() {
                cg.saveGState()
                // Okun gövdesini hücre merkezine hizala.
                cg.translateBy(x: cell * (CGFloat(index) + 0.5), y: 0)
                cg.scaleBy(x: scale, y: scale)
                cg.translateBy(x: 0, y: -sourceTop)

                // Önerilen dalı vurgusu görünür kalacak şekilde son çiz.
                for arrow in arrows.sorted(by: { !$0.recommended && $1.recommended }) {
                    cg.setStrokeColor(color(recommended: arrow.recommended, dark: dark).cgColor)
                    cg.setLineWidth(arrow.recommended ? 11 : 6.5)
                    let (stem, head) = path(for: arrow.direction)
                    cg.addPath(stem.cgPath)
                    cg.strokePath()
                    cg.addPath(head.cgPath)
                    cg.strokePath()
                }
                cg.restoreGState()
            }
        }
    }

    private static func color(recommended: Bool, dark: Bool) -> UIColor {
        if recommended {
            return dark ? UIColor(red: 105/255, green: 195/255, blue: 255/255, alpha: 1)
                        : UIColor(red: 0, green: 122/255, blue: 230/255, alpha: 1)
        }
        return dark ? UIColor(red: 83/255, green: 91/255, blue: 102/255, alpha: 1)
                    : UIColor(red: 151/255, green: 158/255, blue: 168/255, alpha: 1)
    }

    /// Şerit okunun dallarını çizer.
    private static func path(for direction: String) -> (UIBezierPath, UIBezierPath) {
        let side: CGFloat = (direction == "left" || direction.hasSuffix("left")) ? -1 : 1
        let stem = UIBezierPath()
        stem.move(to: CGPoint(x: 0, y: 65))
        stem.addLine(to: CGPoint(x: 0, y: 39))

        let x: CGFloat
        let y: CGFloat
        let angle: CGFloat

        if direction == "straight" {
            x = 0; y = 8; angle = -.pi / 2
            stem.addLine(to: CGPoint(x: x, y: y))
        } else if direction.hasPrefix("uturn") {
            x = side * 20; y = 39; angle = .pi / 2
            stem.addLine(to: CGPoint(x: 0, y: 27))
            stem.addCurve(to: CGPoint(x: x, y: 27),
                          controlPoint1: CGPoint(x: 0, y: 9),
                          controlPoint2: CGPoint(x: x, y: 9))
            stem.addLine(to: CGPoint(x: x, y: y))
        } else if direction.hasPrefix("sharp") {
            x = side * 21; y = 43; angle = side > 0 ? .pi / 4 : .pi * 3 / 4
            stem.addLine(to: CGPoint(x: 0, y: 24))
            stem.addLine(to: CGPoint(x: x, y: y))
        } else if direction.hasPrefix("slight") {
            x = side * 20; y = 16; angle = side > 0 ? -.pi / 4 : -.pi * 3 / 4
            stem.addLine(to: CGPoint(x: 0, y: 36))
            stem.addLine(to: CGPoint(x: x, y: y))
        } else {
            x = side * 23; y = 26; angle = side > 0 ? 0 : .pi
            stem.addQuadCurve(to: CGPoint(x: side * 12, y: y), controlPoint: CGPoint(x: 0, y: y))
            stem.addLine(to: CGPoint(x: x, y: y))
        }

        let head = UIBezierPath()
        head.move(to: CGPoint(x: x - 13 * cos(angle - 0.65), y: y - 13 * sin(angle - 0.65)))
        head.addLine(to: CGPoint(x: x, y: y))
        head.addLine(to: CGPoint(x: x - 13 * cos(angle + 0.65), y: y - 13 * sin(angle + 0.65)))
        return (stem, head)
    }
}

/// Mesafe ve SDK nesne kimlikleri sunum değişikliği değildir.
struct CarPlayGuidancePresentation: Equatable {
    let instructions: [String]
    let command: String
    let icon: String
    let signs: [GatewaySign]
    let laneArrows: [[CarPlayLaneArrow]]
    let laneInstruction: String
    let alertCode: Int?

    static func == (lhs: Self, rhs: Self) -> Bool {
        // Aynı görünen dönüş için SDK'nın farklı anons komutları yeni kart değildir.
        lhs.instructions == rhs.instructions && lhs.icon == rhs.icon &&
        lhs.signs == rhs.signs && lhs.laneArrows == rhs.laneArrows &&
        lhs.laneInstruction == rhs.laneInstruction && lhs.alertCode == rhs.alertCode
    }

    init(instructions: [String], command: String, icon: String, guidance: GatewayGuidance?,
         roadSignCardEnabled: Bool = true) {
        self.instructions = instructions
        self.command = command
        self.icon = icon
        signs = carPlaySigns(guidance)
        laneArrows = carPlayLaneArrows(guidance)
        laneInstruction = laneArrows.isEmpty ? "" : guidance?.laneInstruction() ?? ""
        // Yalnız görünür uyarı kartın yenilenmesini tetikler.
        alertCode = roadSignCardEnabled && signs.isEmpty ? TrafficSignImage.cueAlert(in: guidance?.alerts ?? [])?.code : nil
    }
}
