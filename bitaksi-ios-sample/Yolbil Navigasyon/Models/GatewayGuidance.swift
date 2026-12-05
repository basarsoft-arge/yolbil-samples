//
//  GatewayGuidance.swift
//  Yolbil Navigasyon
//
//  SDK yönlendirme verisinin gösterim modeli.
//

import Foundation
import YolbilMobileSDK

/// Telefon ve CarPlay üzerinde servis sırasıyla gösterilecek tabela sınırı.
let maxVisibleSignboards = 2

struct GatewayLane: Equatable {
    let directions: [String]
    let valid: Bool
}

struct GatewaySignPart: Equatable {
    let text: String
    let route: Bool
    var pictogram: String = ""
}

struct GatewaySign: Equatable {
    let colour: String
    let exit: String
    let lines: [[GatewaySignPart]]

    /// Android `exit.isNotBlank()`: yalnızca boşluktan ibaret çıkış yok sayılır.
    var hasExit: Bool {
        !exit.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}

struct GatewayRoadAlert: Equatable {
    let code: Int
    let category: Int
    let title: String
    let distance: Double

    /// Ad servisten gelir; kod numaraları değişebildiği için koda özel başlık tutulmaz.
    var displayTitle: String {
        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? "Yol uyarısı" : title
    }
}

struct GatewayGuidance: Equatable {
    let instruction: String
    let modifier: String
    let signs: [GatewaySign]
    let lanes: [GatewayLane]
    let laneCount: Int?
    let alerts: [GatewayRoadAlert]
    var currentRoadName: String = ""
    var signDistance: Double?
    var passedSign: Bool = false
    var maneuverCommand: String = ""
    var distanceToManeuver: Double?
    var laneArrow: Int?
    var nextRoadName: String = ""
}

// MARK: - SDK okuma

extension GatewayGuidance {

    /// Yönlendirme verisini SDK modellerinden okur.
    static func from(command: YBNavigationCommand) -> GatewayGuidance? {
        guard command.hasGuidance(),
              let root = command.getGuidance(),
              let maneuver = command.getManeuver(),
              root.isAvailable(), maneuver.isAvailable()
        else { return nil }

        let maneuverSigns = readSigns(command.getSigns())

        var maneuverDistance: Double?
        if root.hasDistanceToManeuver() {
            let value = root.getDistanceToManeuver()
            if value.isFinite, value >= 0 { maneuverDistance = value }
        }

        // Aktif manevranın tabelasını ilerideki geçiş tabelasıyla değiştirme.
        let signs = maneuverSigns
        let signDistance = maneuverDistance

        var laneArrow: Int?
        var lanes: [GatewayLane] = []
        if let laneInfo = command.getLanes() {
            if laneInfo.hasArrow() { laneArrow = Int(laneInfo.getArrow()) }
            if let laneArray = laneInfo.getLanes() {
                for index in 0..<Int32(laneArray.size()) {
                    guard let lane = laneArray.get(index), lane.isAvailable() else {
                        // Şerit konumları kaymasın diye geçersiz girdileri koru.
                        lanes.append(GatewayLane(directions: [], valid: false))
                        continue
                    }
                    var directions: [String] = []
                    if let vector = lane.getDirections() {
                        for item in 0..<Int32(vector.size()) {
                            directions.append(vector.get(item) ?? "")
                        }
                    }
                    lanes.append(GatewayLane(directions: directions,
                                             valid: lane.hasValid() && lane.getValid()))
                }
            }
        }

        let segment = root.getSegment()
        var laneCount: Int?
        if let segment, segment.hasLaneCount() {
            let value = Int(segment.getLaneCount())
            if value > 0 { laneCount = value }
        }

        var alerts: [GatewayRoadAlert] = []
        if let alertArray = command.getAlerts() {
            for index in 0..<Int32(alertArray.size()) {
                guard let item = alertArray.get(index),
                      item.isAvailable(), item.hasRemainingDistance(), item.hasCode(),
                      item.hasCategory()
                else { continue }
                // Kategori kısıtı yok; radar ve gişe (kontrol kategorisi) de gösterilir.
                let category = Int(item.getCategory())
                let distance = item.getRemainingDistance()
                let code = Int(item.getCode())
                guard distance.isFinite, distance >= 0, distance < 1000, code >= 0 else { continue }
                alerts.append(GatewayRoadAlert(code: code, category: category,
                                               title: item.getName() ?? "", distance: distance))
            }
        }
        alerts.sort { $0.distance < $1.distance }

        return GatewayGuidance(
            instruction: root.getCommand() ?? "",
            modifier: maneuver.getModifier() ?? "",
            signs: signs,
            lanes: lanes,
            laneCount: laneCount,
            alerts: alerts,
            currentRoadName: segment?.getName() ?? "",
            signDistance: signDistance,
            passedSign: false,
            maneuverCommand: activeManeuverCommand(maneuver),
            distanceToManeuver: maneuverDistance,
            laneArrow: laneArrow,
            nextRoadName: ontoRoadName(maneuver)
        )
    }

    private static func ontoRoadName(_ maneuver: YBGuidanceManeuver) -> String {
        let name = (maneuver.getOntoName() ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if !name.isEmpty { return name }
        guard let onto: YBGuidanceRoad = maneuver.getOnto() else { return "" }
        return onto.gatewayRef.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// Manevrayı aktif rota adımından okur.
    private static func activeManeuverCommand(_ maneuver: YBGuidanceManeuver) -> String {
        let modifier = maneuver.getModifier() ?? ""
        let exit = Int(maneuver.getExit())
        let ordinals = ["FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH", "SIXTH",
                        "SEVENTH", "EIGHTH", "NINTH", "TENTH", "ELEVENTH", "TWELFTH"]
        if modifier == "roundabout", (1...12).contains(exit) {
            return "TURN_COMMAND_TAKE_\(ordinals[exit - 1])_EXIT_ON_ROUNDABOUT"
        }
        if let codes = maneuver.getCommands() {
            for index in 0..<Int32(codes.size()) {
                let command = commandName(forGuidanceCode: Int(codes.get(index)))
                // WALK_DIRECTION yön oku taşımadığından yön aşağıdaki modifier eşlemesinden gösterilir.
                if !command.isEmpty, command != "TURN_COMMAND_ROUNDABOUT_EXIT",
                   command != "TURN_COMMAND_WALK_DIRECTION" { return command }
            }
        }
        switch modifier {
        case "right": return "TURN_COMMAND_TURN_RIGHT"
        case "left": return "TURN_COMMAND_TURN_LEFT"
        case "slight_right": return "TURN_COMMAND_TURN_SLIGHT_RIGHT"
        case "slight_left": return "TURN_COMMAND_TURN_SLIGHT_LEFT"
        case "sharp_right": return "TURN_COMMAND_TURN_RIGHT_SHARP"
        case "sharp_left": return "TURN_COMMAND_TURN_LEFT_SHARP"
        case "uturn", "uturn_left", "uturn_right": return "TURN_COMMAND_UTURN"
        case "straight": return "TURN_COMMAND_GO_STRAIGHT"
        case "roundabout": return "TURN_COMMAND_ROUNDABOUT_EXIT"
        case "arrive": return "TURN_COMMAND_WILL_REACH_YOUR_DESTINATION"
        default: return ""
        }
    }

    /// Gateway komut kodları `YBTurnCommandEnum` değerlerinden farklıdır.
    private static func commandName(forGuidanceCode code: Int) -> String {
        switch code {
        case 68: return "TURN_COMMAND_TURN_SLIGHT_RIGHT"
        case 69: return "TURN_COMMAND_TURN_SLIGHT_LEFT"
        case 70: return "TURN_COMMAND_WALK_DIRECTION"
        case 71: return "TURN_COMMAND_CONTINUE_NAMED_ROAD"
        case 72: return "TURN_COMMAND_CROSS_WALK"
        case 73: return "TURN_COMMAND_TAKE_STAIRS"
        case 74: return "TURN_COMMAND_TAKE_PEDESTRIAN_OVERPASS"
        case 75: return "TURN_COMMAND_TAKE_PEDESTRIAN_UNDERPASS"
        case 76: return "TURN_COMMAND_WALK_THROUGH_PARK"
        case 77: return "TURN_COMMAND_BOARD_FERRY"
        case 78: return "TURN_COMMAND_LEAVE_FERRY"
        case 79: return "TURN_COMMAND_DESTINATION_RIGHT"
        case 80: return "TURN_COMMAND_DESTINATION_LEFT"
        case 81: return "TURN_COMMAND_CONTINUE_ONTO"
        case 63: return "TURN_COMMAND_WAYPOINT_ARRIVAL"
        case 64: return "TURN_COMMAND_ROUNDABOUT_EXIT"
        case 65: return "TURN_COMMAND_ENTER_SERVICE_AREA"
        case 66: return "TURN_COMMAND_ENTER_MOTORWAY"
        case 67: return "TURN_COMMAND_LEAVE_MOTORWAY"
        case 1: return "TURN_COMMAND_TURN_RIGHT_SHARP"
        case 2: return "TURN_COMMAND_TURN_FAR_RIGHT"
        case 3: return "TURN_COMMAND_TURN_RIGHT"
        case 4: return "TURN_COMMAND_STAY_RIGHT"
        case 5: return "TURN_COMMAND_CONTINUE_RIGHT"
        case 7: return "TURN_COMMAND_TURN_SECOND_RIGHT"
        case 8: return "TURN_COMMAND_TURN_THIRD_RIGHT"
        case 9: return "TURN_COMMAND_TURN_RIGHT_AT_THE_END_OF_ROAD"
        case 10: return "TURN_COMMAND_TURN_LEFT_SHARP"
        case 11: return "TURN_COMMAND_TURN_FAR_LEFT"
        case 12: return "TURN_COMMAND_TURN_LEFT"
        case 13: return "TURN_COMMAND_STAY_LEFT"
        case 14: return "TURN_COMMAND_CONTINUE_LEFT"
        case 16: return "TURN_COMMAND_TURN_SECOND_LEFT"
        case 17: return "TURN_COMMAND_TURN_THIRD_LEFT"
        case 18: return "TURN_COMMAND_TURN_LEFT_AT_THE_END_OF_ROAD"
        case 19: return "TURN_COMMAND_CONTINUE_MIDDLE"
        case 21: return "TURN_COMMAND_WILL_REACH_YOUR_DESTINATION"
        case 22: return "TURN_COMMAND_REACHED_YOUR_DESTINATION"
        case 24: return "TURN_COMMAND_TAKE_FIRST_EXIT_ON_ROUNDABOUT"
        case 25: return "TURN_COMMAND_TAKE_SECOND_EXIT_ON_ROUNDABOUT"
        case 26: return "TURN_COMMAND_TAKE_THIRD_EXIT_ON_ROUNDABOUT"
        case 27: return "TURN_COMMAND_TAKE_FOURTH_EXIT_ON_ROUNDABOUT"
        case 28: return "TURN_COMMAND_TAKE_FIFTH_EXIT_ON_ROUNDABOUT"
        case 29: return "TURN_COMMAND_TAKE_SIXTH_EXIT_ON_ROUNDABOUT"
        case 30: return "TURN_COMMAND_TAKE_SEVENTH_EXIT_ON_ROUNDABOUT"
        case 31: return "TURN_COMMAND_TAKE_EIGHTH_EXIT_ON_ROUNDABOUT"
        case 32: return "TURN_COMMAND_TAKE_NINTH_EXIT_ON_ROUNDABOUT"
        case 33: return "TURN_COMMAND_TAKE_TENTH_EXIT_ON_ROUNDABOUT"
        case 34: return "TURN_COMMAND_TAKE_ELEVENTH_EXIT_ON_ROUNDABOUT"
        case 35: return "TURN_COMMAND_TAKE_TWELFTH_EXIT_ON_ROUNDABOUT"
        case 36: return "TURN_COMMAND_UTURN"
        case 39: return "TURN_COMMAND_SERVICE_ROAD"
        case 40: return "TURN_COMMAND_UNDERPASS"
        case 41: return "TURN_COMMAND_OVERPASS"
        case 42: return "TURN_COMMAND_TURN_RIGHT_ONTO_ACCOMODATION"
        case 43: return "TURN_COMMAND_TURN_LEFT_ONTO_ACCOMODATION"
        case 44: return "TURN_COMMAND_ABOUT_THE_ENTER_TUNNEL"
        case 45: return "TURN_COMMAND_IN_TUNNEL"
        case 46: return "TURN_COMMAND_AFTER_TUNNEL"
        case 48: return "TURN_COMMAND_GO_STRAIGHT"
        case 50: return "TURN_COMMAND_PEDESTRIAN_ROAD"
        case 51: return "TURN_COMMAND_TURN_1_OCLOCK"
        case 52: return "TURN_COMMAND_TURN_2_OCLOCK"
        case 53: return "TURN_COMMAND_TURN_3_OCLOCK"
        case 54: return "TURN_COMMAND_TURN_4_OCLOCK"
        case 55: return "TURN_COMMAND_TURN_5_OCLOCK"
        case 56: return "TURN_COMMAND_TURN_6_OCLOCK"
        case 57: return "TURN_COMMAND_TURN_7_OCLOCK"
        case 58: return "TURN_COMMAND_TURN_8_OCLOCK"
        case 59: return "TURN_COMMAND_TURN_9_OCLOCK"
        case 60: return "TURN_COMMAND_TURN_10_OCLOCK"
        case 61: return "TURN_COMMAND_TURN_11_OCLOCK"
        case 62: return "TURN_COMMAND_TURN_12_OCLOCK"
        default: return ""
        }
    }

    private static func readSigns(_ array: YBGuidanceSignVector?) -> [GatewaySign] {
        guard let array else { return [] }
        let pictograms: Set<String> = ["airport", "bus_station", "ferry", "hospital", "industrial_area"]
        var result: [GatewaySign] = []

        for index in 0..<Int32(array.size()) {
            guard let sign = array.get(index), sign.isAvailable() else { continue }

            // İkon ve yol rozetleri için SDK sırasını koru.
            var lines: [[GatewaySignPart]] = []
            if let rows = sign.getLines() {
                for rowIndex in 0..<Int32(rows.size()) {
                    guard let elements = rows.get(rowIndex)?.getElements() else { continue }
                    var parts: [GatewaySignPart] = []
                    for partIndex in 0..<Int32(elements.size()) {
                        guard let part = elements.get(partIndex) else { continue }
                        let type = part.getType() ?? ""
                        let text: String
                        switch type {
                        case "route":
                            let ref = part.getRef() ?? ""
                            text = ref.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? (part.getRaw() ?? "") : ref
                        case "destination":
                            text = part.getText() ?? ""
                        default:
                            text = ""
                        }
                        let pictogram = part.getName() ?? ""
                        if type == "pictogram", pictograms.contains(pictogram) {
                            parts.append(GatewaySignPart(text: "", route: false, pictogram: pictogram))
                        } else if !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            parts.append(GatewaySignPart(text: text, route: type == "route"))
                        }
                    }
                    if !parts.isEmpty { lines.append(parts) }
                }
            }

            if lines.isEmpty {
                let raw = sign.getRaw() ?? ""
                guard !raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { continue }
                lines = [[GatewaySignPart(text: raw, route: false)]]
            }

            result.append(GatewaySign(
                colour: gatewaySignColour(sign.getColour() ?? "",
                                          sign.hasColourCode() ? Int(sign.getColourCode()) : nil),
                exit: sign.getExit() ?? "",
                lines: lines))
        }
        return result
    }
}

// MARK: - Sunum kuralları

/// Yakın manevrayı tabelaya göre önceliklendirerek tek panel seçer.
enum GatewayPanel {
    case maneuver
    case sign
}

extension GatewayGuidance {

    func selectPanel(distanceToManeuver: Double?) -> GatewayPanel {
        guard let distanceToManeuver, distanceToManeuver.isFinite, distanceToManeuver >= 0 else {
            return .maneuver
        }
        if (signDistance ?? distanceToManeuver) <= 1500, !signs.isEmpty { return .sign }
        return .maneuver
    }

    /// Şeritleri manevra veya tabelaya bağlı alt şerit olarak gösterir.
    func showLaneStrip(panel: GatewayPanel, distanceToManeuver: Double?) -> Bool {
        guard let distance = distanceToManeuver, distance.isFinite, distance >= 0 else { return false }
        // Manevra şeritlerini sonraki geçiş tabelasına bağlama.
        if panel == .sign, passedSign { return false }
        return !lanes.isEmpty && (panel == .sign || distance <= 1000)
    }

    /// Eksik şerit verisinde sol/sağ konum çıkarmaz.
    func laneInstruction() -> String {
        let active = lanes.indices.filter { lanes[$0].valid }
        if active.isEmpty { return "Şerit yönleri" }
        let generic = active.count == 1 ? "Mavi işaretli şeridi kullan" : "Mavi işaretli şeritleri kullan"
        if let laneCount, laneCount != lanes.count { return generic }
        if active.count == lanes.count {
            return lanes.count == 1 ? "Bu şeridi takip et" : "Bu şeritlerin hepsini kullanabilirsin"
        }
        let contiguous = active.last! - active.first! + 1 == active.count
        if !contiguous { return generic }
        if active.first! == 0 {
            return active.count == 1 ? "Sol şeridi kullan" : "Soldaki \(active.count) şeridi kullan"
        }
        if active.last! == lanes.count - 1 {
            return active.count == 1 ? "Sağ şeridi kullan" : "Sağdaki \(active.count) şeridi kullan"
        }
        return active.count == 1 ? "Ortadaki şeridi kullan" : "Ortadaki \(active.count) şeridi kullan"
    }

    /// Belirsiz kollarda yön seçmeden SDK şerit yönünü kullanır.
    func highlightedLaneDirection(_ lane: GatewayLane) -> String? {
        guard lane.valid else { return nil }

        // Dönel kavşakta genel manevra yerine şeridin yönünü kullan.
        if let laneArrow {
            let directions: Set<String>
            switch laneArrow {
            case 1: directions = ["straight"]
            case 2: directions = ["slight_right"]
            case 4: directions = ["right"]
            case 8: directions = ["sharp_right"]
            case 16: directions = ["uturn_left"]
            case 32: directions = ["sharp_left"]
            case 64: directions = ["left"]
            case 128: directions = ["slight_left"]
            default: directions = []
            }
            let matches = Array(Set(lane.directions)).filter { directions.contains($0) }
            return matches.count == 1 ? matches[0] : nil
        }

        if lane.directions.contains(modifier) { return modifier }

        // Yalnızca tek anlamlı sağ/sol kolda yönü taraftan çıkar.
        let sameSide: Set<String>
        switch modifier {
        case "left", "slight_left", "sharp_left": sameSide = ["left", "slight_left", "sharp_left"]
        case "right", "slight_right", "sharp_right": sameSide = ["right", "slight_right", "sharp_right"]
        default: return nil
        }
        let matches = Array(Set(lane.directions)).filter { sameSide.contains($0) }
        return matches.count == 1 ? matches[0] : nil
    }
}

/// Mesafeyi 10 m adımlarıyla gösterir; sıfırda etiketi gizler.
func gatewayAlertDistance(_ metres: Double) -> String {
    guard metres.isFinite, metres > 0 else { return "" }
    let rounded = Int(metres / 10) * 10
    return rounded == 0 ? "" : "\(rounded) m"
}

/// Servis renk kodları ARGB değil, kategori değerleridir.
func gatewaySignColour(_ name: String, _ code: Int?) -> String {
    switch code {
    case 1: return "green"
    case 2: return "blue"
    case 3: return "red"
    case 4: return "brown"
    case 6: return "white"
    case 8: return "orange"
    default: return name.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    }
}

// MARK: - SDK başlık uyumluluğu

extension YBGuidanceRoad {
    /// Çift SDK tanımı nedeniyle belirsizleşen `getRef()` çağrısını
    /// Objective-C çalışma zamanı üzerinden çözer.
    var gatewayRef: String {
        (value(forKey: "ref") as? String) ?? ""
    }
}
