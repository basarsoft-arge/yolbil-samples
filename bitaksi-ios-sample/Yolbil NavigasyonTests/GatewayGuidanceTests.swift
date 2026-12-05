//
//  GatewayGuidanceTests.swift
//  Yolbil NavigasyonTests
//
//  SDK nesneleri sahtelenemediği için gösterim kurallarını doğrular.
//

import XCTest
import YolbilMobileSDK
@testable import Yolbil_Navigasyon

final class GatewayGuidanceTests: XCTestCase {

    private func guidance(
        modifier: String = "slight_right",
        signs: [GatewaySign] = [],
        lanes: [GatewayLane] = [],
        laneCount: Int? = nil,
        alerts: [GatewayRoadAlert] = [],
        signDistance: Double? = nil,
        passedSign: Bool = false,
        distanceToManeuver: Double? = 600,
        laneArrow: Int? = nil
    ) -> GatewayGuidance {
        GatewayGuidance(
            instruction: "", modifier: modifier, signs: signs, lanes: lanes,
            laneCount: laneCount, alerts: alerts, currentRoadName: "Current road",
            signDistance: signDistance, passedSign: passedSign,
            maneuverCommand: "TURN_COMMAND_TURN_SLIGHT_RIGHT",
            distanceToManeuver: distanceToManeuver, laneArrow: laneArrow,
            nextRoadName: "Next road")
    }

    private var sampleSign: GatewaySign {
        GatewaySign(colour: "green", exit: "K3", lines: [
            [GatewaySignPart(text: "Havalimanı", route: false),
             GatewaySignPart(text: "", route: false, pictogram: "airport")],
            [GatewaySignPart(text: "O20", route: true)]
        ])
    }

    private func lane(_ valid: Bool, _ hasDirections: Bool = true) -> GatewayLane {
        GatewayLane(directions: hasDirections ? ["slight_right"] : [], valid: valid)
    }

    // MARK: - Panel seçimi

    func testManeuverDistanceRetainsSignAndLaneThresholds() {
        let visible = guidance(signs: [sampleSign], lanes: [lane(true)],
                               signDistance: 1500, distanceToManeuver: 1500)
        XCTAssertEqual(visible.selectPanel(distanceToManeuver: visible.distanceToManeuver), .sign)
        XCTAssertTrue(visible.showLaneStrip(panel: .sign, distanceToManeuver: visible.distanceToManeuver))

        let far = guidance(signs: [sampleSign], lanes: [lane(true)],
                           signDistance: 1500.1, distanceToManeuver: 1500.1)
        XCTAssertEqual(far.selectPanel(distanceToManeuver: far.distanceToManeuver), .maneuver)
        XCTAssertFalse(far.showLaneStrip(panel: .maneuver, distanceToManeuver: far.distanceToManeuver))
    }

    func testMissingDistanceFallsBackToManeuverPanel() {
        let data = guidance(signs: [sampleSign], distanceToManeuver: nil)
        XCTAssertEqual(data.selectPanel(distanceToManeuver: nil), .maneuver)
        XCTAssertFalse(data.showLaneStrip(panel: .maneuver, distanceToManeuver: nil))
    }

    func testInvalidSDKDistanceCannotCrashIntegerConversion() {
        XCTAssertNil(BaseMapViewModel.safeManeuverDistanceMeters(.nan))
        XCTAssertNil(BaseMapViewModel.safeManeuverDistanceMeters(.infinity))
        XCTAssertNil(BaseMapViewModel.safeManeuverDistanceMeters(-1))
        XCTAssertNil(BaseMapViewModel.safeManeuverDistanceMeters(Double(Int.max)))
        XCTAssertEqual(BaseMapViewModel.safeManeuverDistanceMeters(42.9), 42)
    }

    /// Geçiş tabelası manevranın şeritlerini kullanmaz.
    func testNearerPassedSignDoesNotBorrowManeuverLanes() {
        let data = guidance(signs: [sampleSign], lanes: [lane(true)],
                            signDistance: 80, passedSign: true, distanceToManeuver: 600)
        XCTAssertFalse(data.showLaneStrip(panel: .sign, distanceToManeuver: data.distanceToManeuver))
    }

    // MARK: - Şeritler

    func testInvalidLaneKeepsItsPositionAndIsNotRecommended() {
        let data = guidance(lanes: [lane(false), lane(false, false), lane(true)], laneArrow: 2)
        XCTAssertEqual(data.lanes.count, 3)
        XCTAssertTrue(data.lanes[1].directions.isEmpty)
        XCTAssertFalse(data.lanes[1].valid)
        XCTAssertNil(data.highlightedLaneDirection(data.lanes[0]))
        XCTAssertEqual(data.highlightedLaneDirection(data.lanes[2]), "slight_right")
    }

    /// Şeridin oku genel manevra yönünden önceliklidir.
    func testLaneArrowOverridesModifier() {
        let data = guidance(modifier: "roundabout",
                            lanes: [GatewayLane(directions: ["straight", "right"], valid: true)],
                            laneArrow: 4)
        XCTAssertEqual(data.highlightedLaneDirection(data.lanes[0]), "right")
    }

    /// Belirsiz kollarda yön seçilmez.
    func testAmbiguousSameSideBranchStaysUnselected() {
        let single = guidance(modifier: "left",
                              lanes: [GatewayLane(directions: ["slight_left"], valid: true)])
        XCTAssertEqual(single.highlightedLaneDirection(single.lanes[0]), "slight_left")

        let ambiguous = guidance(modifier: "left",
                                 lanes: [GatewayLane(directions: ["slight_left", "sharp_left"], valid: true)])
        XCTAssertNil(ambiguous.highlightedLaneDirection(ambiguous.lanes[0]))

        let uturn = guidance(modifier: "uturn",
                             lanes: [GatewayLane(directions: ["left"], valid: true)])
        XCTAssertNil(uturn.highlightedLaneDirection(uturn.lanes[0]))
    }

    func testLaneInstructionFollowsLanePositions() {
        XCTAssertEqual(guidance(lanes: [lane(true), lane(false), lane(false)]).laneInstruction(),
                       "Sol şeridi kullan")
        XCTAssertEqual(guidance(lanes: [lane(false), lane(false), lane(true)]).laneInstruction(),
                       "Sağ şeridi kullan")
        XCTAssertEqual(guidance(lanes: [lane(false), lane(true), lane(false)]).laneInstruction(),
                       "Ortadaki şeridi kullan")
        XCTAssertEqual(guidance(lanes: [lane(true), lane(true)]).laneInstruction(),
                       "Bu şeritlerin hepsini kullanabilirsin")
        XCTAssertEqual(guidance(lanes: [lane(false), lane(false)]).laneInstruction(),
                       "Şerit yönleri")
    }

    /// Eksik şerit dizisi sol/sağ konumu belirleyemez.
    func testIncompleteLaneArrayFallsBackToGenericInstruction() {
        let data = guidance(lanes: [lane(true), lane(false)], laneCount: 4)
        XCTAssertEqual(data.laneInstruction(), "Mavi işaretli şeridi kullan")
    }

    /// Bitişik olmayan şeritler konum ifadesi üretmez.
    func testNonContiguousLanesUseGenericInstruction() {
        let data = guidance(lanes: [lane(true), lane(false), lane(true)])
        XCTAssertEqual(data.laneInstruction(), "Mavi işaretli şeritleri kullan")
    }

    // MARK: - Uyarılar

    func testAlertDistanceIsTenMetreStepsAndEmptyAtZero() {
        XCTAssertEqual(gatewayAlertDistance(0), "")
        XCTAssertEqual(gatewayAlertDistance(9), "")
        XCTAssertEqual(gatewayAlertDistance(500), "500 m")
        XCTAssertEqual(gatewayAlertDistance(517), "510 m")
        XCTAssertEqual(gatewayAlertDistance(.nan), "")
        XCTAssertEqual(gatewayAlertDistance(-1), "")
    }

    /// Android ile aynı: başlık her kodda servisten gelir, boşsa genel metin kullanılır.
    func testAlertTitlesComeFromService() {
        for code in [152, 177, 13, 7] {
            XCTAssertEqual(GatewayRoadAlert(code: code, category: 1, title: "Sunucudaki ad", distance: 100).displayTitle,
                           "Sunucudaki ad")
            XCTAssertEqual(GatewayRoadAlert(code: code, category: 1, title: "", distance: 100).displayTitle,
                           "Yol uyarısı")
            XCTAssertEqual(GatewayRoadAlert(code: code, category: 1, title: "  ", distance: 100).displayTitle,
                           "Yol uyarısı")
        }
    }

    // MARK: - Tabela rengi

    func testSignColourComesFromServiceCode() {
        XCTAssertEqual(gatewaySignColour("anything", 1), "green")
        XCTAssertEqual(gatewaySignColour("anything", 2), "blue")
        XCTAssertEqual(gatewaySignColour("anything", 3), "red")
        XCTAssertEqual(gatewaySignColour("anything", 4), "brown")
        XCTAssertEqual(gatewaySignColour("anything", 6), "white")
        XCTAssertEqual(gatewaySignColour("anything", 8), "orange")
        // Kod yoksa servis adı küçük harfe indirilir.
        XCTAssertEqual(gatewaySignColour("  GREEN ", nil), "green")
        XCTAssertEqual(gatewaySignColour("", nil), "")
    }

    // MARK: - Manevra ikonu ve metni

    func testIconMappingMatchesAndroidOrder() {
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "TURN_COMMAND_CONTINUE_ONTO"),
                       "maneuver_go_straight")
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "TURN_COMMAND_TURN_SLIGHT_RIGHT"),
                       "maneuver_turn_far_right")
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "TURN_COMMAND_BOARD_FERRY"),
                       "maneuver_ferry")
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "TURN_COMMAND_ROUNDABOUT_EXIT"),
                       "maneuver_roundabout")
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "TURN_COMMAND_TAKE_THIRD_EXIT_ON_ROUNDABOUT"),
                       "maneuver_take_third_exit_on_roundabout")
        // Otoyol giriş/çıkışı taraf bilgisini manevra yönünden alır; yoksa sağ varsayılır.
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "TURN_COMMAND_LEAVE_MOTORWAY",
                                                      modifier: "slight_right"),
                       "maneuver_leave_motorway_right")
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "TURN_COMMAND_LEAVE_MOTORWAY",
                                                      modifier: "slight_left"),
                       "maneuver_leave_motorway_left")
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "LEAVE_MOTORWAY"),
                       "maneuver_leave_motorway_right")
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "TURN_COMMAND_ENTER_MOTORWAY",
                                                      modifier: "left"),
                       "maneuver_enter_motorway_left")
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "ENTER_MOTORWAY", modifier: "straight"),
                       "maneuver_enter_motorway_right")
        // Bilinmeyen komutta yön uydurulmaz.
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: "TURN_COMMAND_UNKNOWN"), "maneuver_none")
        XCTAssertEqual(BaseMapViewModel.iconAssetName(forDirection: ""), "maneuver_none")
    }

    func testDirectionTextComesFromSdk() {
        // Manevra metni SDK'dan, uygulama dilinde gelir (Android ile aynı kaynak); "TURN_COMMAND_" öneki olsun olmasın.
        for name in ["TURN_SLIGHT_LEFT", "LEAVE_MOTORWAY", "CONTINUE_NAMED_ROAD", "TAKE_SECOND_EXIT_ON_ROUNDABOUT", "ROUNDABOUT_EXIT"] {
            guard let command = BaseMapViewModel.turnCommand(named: "TURN_COMMAND_" + name) else {
                XCTFail("Bilinmeyen komut: \(name)")
                continue
            }
            let sdkText = YBNavigationTextResolver.getManeuverText(LocalizationManager.shared.service, command: command) ?? ""
            XCTAssertFalse(sdkText.isEmpty, name)
            XCTAssertEqual(BaseMapViewModel.directionText(forDirection: "TURN_COMMAND_" + name), sdkText)
            XCTAssertEqual(BaseMapViewModel.directionText(forDirection: name), sdkText)
        }
        XCTAssertNil(BaseMapViewModel.turnCommand(named: "TURN_COMMAND_UNKNOWN_NAME"))
        XCTAssertEqual(BaseMapViewModel.directionText(forDirection: ""), "")
    }

    // MARK: - CarPlay native tabela

    func testCarPlaySignsFollowManeuverBoundaryAndRejectPassedSigns() {
        XCTAssertEqual(carPlaySigns(guidance(signs: [sampleSign], distanceToManeuver: 1500)), [sampleSign])
        XCTAssertTrue(carPlaySigns(guidance(signs: [sampleSign], distanceToManeuver: 1500.1)).isEmpty)
        XCTAssertTrue(carPlaySigns(guidance(signs: [sampleSign], passedSign: true)).isEmpty)
        for distance: Double? in [nil, -1, .nan, .infinity] {
            XCTAssertTrue(carPlaySigns(guidance(signs: [sampleSign], distanceToManeuver: distance)).isEmpty)
        }
        XCTAssertEqual(carPlaySigns(guidance(signs: Array(repeating: sampleSign, count: 5))).count, 4)
    }

    func testCarPlayJunctionImageCachesContentAndClearsMissingGuidance() {
        let renderer = CarPlaySignGuidanceRenderer()
        let first = renderer.image(for: guidance(signs: [sampleSign]))
        XCTAssertNotNil(first)
        XCTAssertEqual(first?.size.width, 140)
        XCTAssertEqual(first?.size.height, 78.4)
        XCTAssertTrue(first === renderer.image(for: guidance(signs: [sampleSign], distanceToManeuver: 400)))
        let changed = GatewaySign(colour: "blue", exit: "", lines: [[GatewaySignPart(text: "Ankara", route: false)]])
        XCTAssertFalse(first === renderer.image(for: guidance(signs: [changed])))
        XCTAssertNil(renderer.image(for: nil))
        XCTAssertNotNil(renderer.image(for: guidance(signs: [sampleSign])))
    }

    func testCarPlaySignLayoutsPreserveAndroidAspectRatioAndContent() throws {
        let signs = [
            GatewaySign(colour: "green", exit: "7", lines: [
                [GatewaySignPart(text: "İstanbul", route: false)],
                [GatewaySignPart(text: "O-4", route: true), GatewaySignPart(text: "Bolu", route: false)]]),
            GatewaySign(colour: "blue", exit: "", lines: [
                [GatewaySignPart(text: "Eskişehir", route: false)],
                [GatewaySignPart(text: "Polatlı", route: false)],
                [GatewaySignPart(text: "Dumlupınar Bulvarı", route: false)]]),
            GatewaySign(colour: "white", exit: "3A", lines: [
                [GatewaySignPart(text: "", route: false, pictogram: "airport"),
                 GatewaySignPart(text: "Esenboğa Havalimanı", route: false)],
                [GatewaySignPart(text: "D140", route: true), GatewaySignPart(text: "Akyurt", route: false)]]),
            GatewaySign(colour: "brown", exit: "", lines: [
                [GatewaySignPart(text: "Anıtkabir", route: false)],
                [GatewaySignPart(text: "", route: false, pictogram: "hospital")]])
        ]
        let renderer = CarPlaySignGuidanceRenderer()
        for count in 1...4 {
            let data = guidance(signs: Array(signs.prefix(count)))
            XCTAssertEqual(carPlaySigns(data), Array(signs.prefix(count)))
            let image = try XCTUnwrap(renderer.image(for: data))
            XCTAssertEqual(image.size.width / image.size.height, 500.0 / 280.0, accuracy: 0.001)
            let attachment = XCTAttachment(image: image)
            attachment.name = "CarPlay-signs-\(count)"
            attachment.lifetime = .keepAlways
            add(attachment)
        }
        XCTAssertNil(renderer.image(for: guidance(signs: [sampleSign], distanceToManeuver: 1500.1)))
        XCTAssertNotNil(renderer.image(for: guidance(signs: [sampleSign], distanceToManeuver: 1500)))
        XCTAssertNil(renderer.image(for: guidance(signs: [])))
    }

    func testCarPlayPresentationIgnoresDistanceButTracksVisibleContent() {
        func snapshot(_ data: GatewayGuidance?) -> CarPlayGuidancePresentation {
            CarPlayGuidancePresentation(instructions: ["Sağa dön"], command: "right",
                                       icon: "maneuver_turn_right", guidance: data)
        }
        let initial = snapshot(guidance(signs: [sampleSign], distanceToManeuver: 800))
        for distance in [799.0, 750, 400, 100] {
            XCTAssertEqual(initial, snapshot(guidance(signs: [sampleSign], distanceToManeuver: distance)))
        }
        XCTAssertNotEqual(initial, snapshot(guidance(signs: [])))
        XCTAssertNotEqual(initial, snapshot(guidance(signs: [sampleSign], distanceToManeuver: 1501)))
        let changed = GatewaySign(colour: "blue", exit: "", lines: sampleSign.lines)
        XCTAssertNotEqual(initial, snapshot(guidance(signs: [changed])))
        XCTAssertNotEqual(initial, snapshot(guidance(signs: [sampleSign],
                                                    lanes: [lane(true)], laneArrow: 2)))
        // Yön tabelası açıkken yaklaşan uyarı gizlidir; kartı değiştirmemeli.
        XCTAssertEqual(initial, snapshot(guidance(signs: [sampleSign], alerts: [
            GatewayRoadAlert(code: 152, category: 1, title: "", distance: 60)])))
    }

    // MARK: - CarPlay şerit seçimi

    /// Şerit paneli 1000 m sonrasında kapanır.
    func testCarPlayLanesHonourDistanceThreshold() {
        let far = guidance(lanes: [lane(false), lane(true)],
                           distanceToManeuver: 1200, laneArrow: 2)
        XCTAssertTrue(carPlayLaneArrows(far).isEmpty)

        let near = guidance(lanes: [lane(false), lane(true)],
                            distanceToManeuver: 900, laneArrow: 2)
        XCTAssertEqual(carPlayLaneArrows(near).count, 2)
    }

    func testCarPlayLanesRequireAtLeastOneRecommendation() {
        let noneRecommended = guidance(lanes: [lane(false), lane(false)], distanceToManeuver: 400)
        XCTAssertTrue(carPlayLaneArrows(noneRecommended).isEmpty)

        let recommended = guidance(lanes: [lane(false), lane(true)],
                                   distanceToManeuver: 400, laneArrow: 2)
        XCTAssertEqual(carPlayLaneArrows(recommended).count, 2)
        XCTAssertTrue(carPlayLaneArrows(recommended)[1].contains { $0.recommended })
    }

    /// Bilinmeyen bir şerit yönü tüm şeridi geçersiz kılar.
    func testCarPlayLanesRejectUnknownDirections() {
        let data = guidance(lanes: [GatewayLane(directions: ["diagonal"], valid: true)],
                            distanceToManeuver: 400, laneArrow: 2)
        XCTAssertTrue(carPlayLaneArrows(data).isEmpty)
    }

    func testCarPlayWaitsForNewGuidanceDuringRecalculation() {
        XCTAssertTrue(CarPlayMapViewModel.shouldWaitForGuidance(
            pending: true, hasGuidance: false, rawDistance: 320, legacyCommand: "maneuver_turn_right"))
        XCTAssertFalse(CarPlayMapViewModel.shouldWaitForGuidance(
            pending: false, hasGuidance: true, rawDistance: 320, legacyCommand: ""))
        XCTAssertFalse(CarPlayMapViewModel.shouldWaitForGuidance(
            pending: false, hasGuidance: false, rawDistance: 320, legacyCommand: "maneuver_turn_right"))
    }

    func testTrafficSignAssetsUseAlertCode() {
        XCTAssertNotNil(TrafficSignImage.image(for: 152))
        XCTAssertNotNil(TrafficSignImage.image(for: 177))
        XCTAssertNil(TrafficSignImage.image(for: -1))
        XCTAssertNil(TrafficSignImage.image(for: 999_999))
    }

    func testCarPlayCueContainsAvailableTrafficSign() {
        let alert = GatewayRoadAlert(code: 152, category: 1, title: "", distance: 70)
        let variants = TrafficSignImage.attributedInstructions(["Sağa dön"], alerts: [alert])
        XCTAssertEqual(variants.count, 1)
        XCTAssertNotNil(variants[0].attribute(.attachment, at: variants[0].length - 1,
                                             effectiveRange: nil))
    }

    /// Geçersiz mesafeli uyarı CarPlay metnine eklenmez.
    func testCarPlayCueSkipsAlertsWithInvalidDistance() {
        let broken = GatewayRoadAlert(code: 152, category: 1, title: "", distance: .nan)
        let negative = GatewayRoadAlert(code: 177, category: 1, title: "", distance: -5)
        let valid = GatewayRoadAlert(code: 20, category: 0, title: "", distance: 60)

        XCTAssertEqual(TrafficSignImage.cueAlert(in: [broken, negative, valid])?.code, 20)
        XCTAssertNil(TrafficSignImage.cueAlert(in: [broken, negative]))
        XCTAssertTrue(TrafficSignImage.attributedInstructions(["Sağa dön"],
                                                              alerts: [broken]).isEmpty)
    }

    func testCarPlayCueOnlyIncludesAlertsWithinSeventyMeters() {
        for distance in [0.0, 69.9, 70.0] {
            let alert = GatewayRoadAlert(code: 152, category: 4, title: "", distance: distance)
            XCTAssertNotNil(TrafficSignImage.cueAlert(in: [alert]))
        }
        for distance in [-1.0, 70.1, 250.0, Double.infinity, Double.nan] {
            let alert = GatewayRoadAlert(code: 152, category: 4, title: "", distance: distance)
            XCTAssertNil(TrafficSignImage.cueAlert(in: [alert]))
            XCTAssertTrue(TrafficSignImage.attributedInstructions(["Sağa dön"], alerts: [alert]).isEmpty)
        }
    }

    func testCarPlayCueToggleChangesVisiblePresentation() {
        let alert = GatewayRoadAlert(code: 152, category: 4, title: "", distance: 60)
        let data = guidance(alerts: [alert])
        func snapshot(enabled: Bool, data: GatewayGuidance) -> CarPlayGuidancePresentation {
            CarPlayGuidancePresentation(instructions: ["Sağa dön"], command: "right",
                                       icon: "maneuver_turn_right", guidance: data,
                                       roadSignCardEnabled: enabled)
        }
        let visible = snapshot(enabled: true, data: data)
        let hidden = snapshot(enabled: false, data: data)
        XCTAssertEqual(visible.alertCode, 152)
        XCTAssertNil(hidden.alertCode)
        XCTAssertNotEqual(visible, hidden)
        XCTAssertTrue(TrafficSignImage.attributedInstructions(["Sağa dön"], alerts: [alert],
                                                            enabled: false).isEmpty)
        XCTAssertFalse(TrafficSignImage.attributedInstructions(["Sağa dön"], alerts: [alert],
                                                             enabled: true).isEmpty)
        let far = guidance(alerts: [GatewayRoadAlert(code: 152, category: 4, title: "", distance: 70.1)])
        XCTAssertNil(snapshot(enabled: true, data: far).alertCode)
        XCTAssertNotEqual(visible, snapshot(enabled: true, data: far))
        XCTAssertEqual(hidden, snapshot(enabled: true, data: far))
    }

}
