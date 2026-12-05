//
//  SharedNavigationState.swift
//  Yolbil Navigasyon
//
//  Shared navigation state between Phone and CarPlay screens.
//  Modeled after Android Auto's AANavigationDataHolder pattern.
//  Both screens feed from this single source of truth.
//

import Foundation
import Combine
import CoreLocation
import YolbilMobileSDK

/// A pending better-route offer. The id increments with each new offer so
/// SwiftUI can key the prompt view and reset its state automatically.
struct BetterRouteOffer: Equatable {
    let id: Int
    let savingsSeconds: Double
    /// SDK candidate totals (Android Auto alert subtitle)
    let candidateDistanceMeters: Double
    let candidateDurationSeconds: Double
}

/// Represents a single instruction/maneuver in the route manifest
struct ManifestInstruction: Identifiable, Equatable {
    let id = UUID()
    let index: Int
    let instruction: String
    let streetName: String
    let distance: Double // meters
    let time: Double // seconds
    let iconName: String?
    

    /// Adımın ikonu: manevra kodundan (geometri etiketindeki "commands"), yoksa metinden. Metin sunucudan gelir ve
    /// dile göre değişebilir; kod değişmez.
    static func iconAsset(for instruction: YBRoutingInstruction) -> String {
        if let tag = instruction.getGeometryTag(), tag.containsObjectKey("commands"), let codes = tag.getObjectElement("commands") {
            // Otoyol giriş ve çıkışının yönü Gateway manevrasından gelir, canlı manevra panelindeki gibi.
            let modifier = tag.containsObjectKey("gateway")
                ? tag.getObjectElement("gateway")?.getObjectElement("maneuver")?.getObjectElement("modifier")?.getString() ?? ""
                : ""
            for index in 0..<Int(codes.getArraySize()) {
                guard let code = codes.getArrayElement(Int32(index)),
                      let command = YBTurnCommandEnum(rawValue: Int(code.getLong())) else { continue }
                let name = BaseMapViewModel.getCommandName(from: command)
                if ["NO_COMMAND", "THEN", "AFTERWARDS", "ALONG"].contains(name) { continue }
                let asset = BaseMapViewModel.iconAssetName(forDirection: name, modifier: modifier)
                if asset != "maneuver_none" { return asset }
            }
        }
        return iconAsset(for: instruction.getInstruction() ?? "")
    }

    /// Android getIconForTurkishDirection ile aynı metin kuralları ve öncelik sırası.
    /// Statik manifest SDK yönergesini kullanır; canlı manevra komutuyla karıştırılmaz.
    static func iconAsset(for instruction: String) -> String {
        let text = instruction.lowercased(with: Locale(identifier: "tr_TR"))
        if text.contains("hafif sağa") { return "maneuver_turn_far_right" }
        if text.contains("hafif sola") { return "maneuver_turn_far_left" }
        if text.contains("sağa keskin") { return "maneuver_turn_right_sharp" }
        if text.contains("sola keskin") { return "maneuver_turn_left_sharp" }
        if text.contains("ikinci sağa") { return "maneuver_turn_second_right" }
        if text.contains("ikinci sola") { return "maneuver_turn_second_left" }
        if text.contains("üçüncü sağa") { return "maneuver_turn_third_right" }
        if text.contains("üçüncü sola") { return "maneuver_turn_third_left" }
        if text.contains("yol sonunda sağa") { return "maneuver_turn_right_at_the_end_of_road" }
        if text.contains("yol sonunda sola") { return "maneuver_turn_left_at_the_end_of_road" }
        if text.contains("sağa") { return "maneuver_turn_right" }
        if text.contains("sola") { return "maneuver_turn_left" }
        if text.contains("sağda kal") { return "maneuver_stay_right" }
        if text.contains("solda kal") { return "maneuver_stay_left" }
        if text.contains("sağdan devam") { return "maneuver_continue_right" }
        if text.contains("soldan devam") { return "maneuver_continue_left" }
        if text.contains("ortadan devam") { return "maneuver_continue_middle" }
        if text.contains("u dönüşü") { return "maneuver_uturn" }
        if text.contains("ilk çıkış") { return "maneuver_take_first_exit_on_roundabout" }
        if text.contains("ikinci çıkış") { return "maneuver_take_second_exit_on_roundabout" }
        if text.contains("üçüncü çıkış") { return "maneuver_take_third_exit_on_roundabout" }
        if text.contains("dördüncü çıkış") { return "maneuver_take_fourth_exit_on_roundabout" }
        if text.contains("beşinci çıkış") { return "maneuver_take_fifth_exit_on_roundabout" }
        if text.contains("altıncı çıkış") { return "maneuver_take_sixth_exit_on_roundabout" }
        if text.contains("düz") { return "maneuver_go_straight" }
        if text.contains("tünele gir") { return "maneuver_about_the_enter_tunnel" }
        if text.contains("tünel") { return "maneuver_in_tunnel" }
        if text.contains("tünel sonrası") { return "maneuver_after_tunnel" }
        if text.contains("yaya") { return "maneuver_pedestrian_road" }
        if text.contains("altgeçit") || text.contains("alt geçit") { return "maneuver_underpass" }
        if text.contains("üstgeçit") || text.contains("üst geçit") { return "maneuver_overpass" }
        if text.contains("servis yolu") { return "maneuver_service_road" }
        if text.contains("hız") { return "maneuver_exceeded_the_speed_limit" }
        if text.contains("hedefe ulaşıldı") { return "maneuver_reached_your_destination" }
        if text.contains("hedefe yaklaş") { return "maneuver_will_reach_your_destination" }
        return "maneuver_none"
    }

    static func == (lhs: ManifestInstruction, rhs: ManifestInstruction) -> Bool {
        lhs.index == rhs.index &&
        lhs.instruction == rhs.instruction &&
        lhs.distance == rhs.distance
    }
}

/// Shared navigation state singleton - single source of truth for navigation data
/// Both Phone and CarPlay screens observe this state
final class SharedNavigationState: ObservableObject {
    
    // MARK: - Singleton
    static let shared = SharedNavigationState()
    
    // MARK: - Published Properties (Observable by both screens)
    
    /// Whether navigation is currently active
    @Published var isNavigating: Bool = false
    
    /// Current navigation command text (e.g., "Sola dönün")
    @Published var currentCommandText: String = ""
    @Published var manifestCommandName: String = ""
    /// Panelde hız sınırı uyarısı gösteriliyor mu; metne bakılmaz, çünkü uyarı metni SDK'dan dile göre gelir.
    private var isShowingSpeedWarning = false

    /// Current road/street text (e.g., "Atatürk Bulvarı")
    @Published var currentRoadText: String = ""
    
    /// Current navigation command icon name (SF Symbol)
    @Published var currentCommandIcon: String = ""

    /// Next maneuver icon name, if available
    @Published var nextCommandIcon: String = ""
    
    /// Distance to next maneuver (formatted string, e.g., "500 m" or "1.2 km")
    @Published var commandDistance: String = ""
    
    /// Distance to next maneuver in meters (raw value)
    @Published var commandDistanceMeters: Double = 0
    
    /// Total remaining distance to destination (formatted string)
    @Published var totalDistance: String = ""
    
    /// Total remaining distance in meters (raw value)
    @Published var totalDistanceMeters: Double = 0
    
    /// Remaining time to destination (formatted string, e.g., "15 dk")
    @Published var remainingTime: String = ""
    
    /// Remaining time in seconds (raw value)
    @Published var remainingTimeSeconds: Double = 0
    
    /// Estimated arrival time (e.g., "15:30")
    @Published var arrivalTime: String = ""
    
    /// Start location name
    @Published var startLocationName: String = ""
    
    /// End/destination location name
    @Published var endLocationName: String = ""
    
    /// Vehicle type (e.g., "Araç", "Yaya")
    @Published var vehicleType: String = "Araç"
    
    /// Current speed in km/h
    @Published var currentSpeedKmh: Int = 0
    
    /// Speed limit in km/h (0 if unknown)
    @Published var speedLimitKmh: Int = 0
    
    /// Current manifest index (which instruction we're on)
    @Published var currentManifestIndex: Int = 0
    
    /// All route instructions (manifest list)
    @Published var manifestInstructions: [ManifestInstruction] = []
    
    /// Whether to show manifest on phone screen
    @Published var showManifestOnPhone: Bool = false
    
    /// Source that started navigation ("phone" or "carplay")
    @Published var navigationSource: String = ""
    
    /// Destination coordinate
    @Published var destinationCoordinate: CLLocationCoordinate2D?

    /// Aktif navigasyonun kurulduğu araç profili; ekranlar arası devirde korunur.
    var routeType: RouteType?

    /// Route points for visualization
    @Published var routePoints: [CLLocationCoordinate2D] = []

    /// Non-nil while a better-route offer is pending.
    @Published var betterRouteOffer: BetterRouteOffer? = nil

    // MARK: - Private

    private var nextBetterRouteOfferId = 0
    private var cancellables = Set<AnyCancellable>()
    
    private init() {
        setupNotificationObservers()
    }
    
    // MARK: - Public Methods

    /// Shows a new better-route offer. Each call increments the offer ID so the
    /// prompt view resets its timer and handled state automatically.
    func showBetterRouteOffer(
        savingsSeconds: Double,
        candidateDistanceMeters: Double,
        candidateDurationSeconds: Double
    ) {
        nextBetterRouteOfferId += 1
        betterRouteOffer = BetterRouteOffer(
            id: nextBetterRouteOfferId,
            savingsSeconds: savingsSeconds,
            candidateDistanceMeters: candidateDistanceMeters,
            candidateDurationSeconds: candidateDurationSeconds
        )
    }

    /// Starts navigation state - called when navigation begins from either screen
    /// - Parameters:
    ///   - source: "phone" or "carplay"
    ///   - destination: Destination coordinate
    ///   - destinationName: Name of destination
    ///   - routeType: Rotanın kurulduğu araç profili
    func startNavigation(source: String, destination: CLLocationCoordinate2D, destinationName: String, routeType: RouteType? = nil) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }

            self.isNavigating = true
            self.navigationSource = source
            self.destinationCoordinate = destination
            self.routeType = routeType
            self.endLocationName = destinationName
            // Only show manifest on phone if navigation started from CarPlay
            // Phone navigation should show banner, not manifest
            self.showManifestOnPhone = (source == "carplay")
            self.currentManifestIndex = 0
            self.currentRoadText = ""
            self.nextCommandIcon = ""
            
            // Post notification for observers
            NotificationCenter.default.post(
                name: .sharedNavigationStarted,
                object: nil,
                userInfo: [
                    "source": source,
                    "destination": destination,
                    "destinationName": destinationName
                ]
            )
        }
    }
    
    /// Stops navigation state - called when navigation ends
    /// - Parameter source: "phone" or "carplay"
    func stopNavigation(source: String) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            
            self.isNavigating = false
            self.showManifestOnPhone = false
            self.currentCommandText = ""
            self.manifestCommandName = ""
            self.isShowingSpeedWarning = false
            self.currentRoadText = ""
            self.currentCommandIcon = ""
            self.nextCommandIcon = ""
            self.commandDistance = ""
            self.commandDistanceMeters = 0
            self.totalDistance = ""
            self.totalDistanceMeters = 0
            self.remainingTime = ""
            self.remainingTimeSeconds = 0
            self.arrivalTime = ""
            self.currentManifestIndex = 0
            self.manifestInstructions = []
            self.routePoints = []
            self.destinationCoordinate = nil
            self.routeType = nil
            self.startLocationName = ""
            self.endLocationName = ""
            // Android Auto: onNavigationStopped -> dismissBetterRouteOffer(rejectCandidate = false)
            self.betterRouteOffer = nil
            
            // Post notification for observers
            NotificationCenter.default.post(
                name: .sharedNavigationStopped,
                object: nil,
                userInfo: ["source": source]
            )
        }
    }

    // MARK: - Gateway guidance

    /// SDK'dan okunan aktif manevra, tabela ve şerit bilgisi.
    @Published var gatewayGuidance: GatewayGuidance?

    /// Yeniden hesaplama sırasında gösterilen bekleme durumu.
    @Published var navigationGuidancePending: Bool = false

    /// Yeniden hesaplama sırasında eski rota komutlarını yok sayar.
    private var isRecalculating = false

    /// Gateway verisi geldikten sonra eski komutlar beklemeyi bitiremez.
    private var gatewayGuidanceRequired = false

    func gatewayNavigationStarted() {
        DispatchQueue.main.async { [weak self] in
            // Yeni rota için önceki yönlendirmeyi temizle.
            self?.isRecalculating = false
            self?.gatewayGuidance = nil
        }
    }

    func gatewayWillRecalculate() {
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            self.navigationGuidancePending = true
            self.gatewayGuidanceRequired = self.gatewayGuidanceRequired || self.gatewayGuidance != nil
            self.gatewayGuidance = nil
            self.isRecalculating = true
        }
    }

    func gatewayRecalculated() {
        DispatchQueue.main.async { [weak self] in
            // Yeni yönlendirme gelene kadar bekleme panelini koru.
            self?.navigationGuidancePending = true
            self?.gatewayGuidance = nil
            self?.isRecalculating = false
        }
    }

    func gatewayNavigationStopped() {
        DispatchQueue.main.async { [weak self] in
            self?.navigationGuidancePending = false
            self?.gatewayGuidanceRequired = false
            self?.gatewayGuidance = nil
            self?.isRecalculating = false
        }
    }

    /// Yönlendirme özeti değiştiğinde tanılama kaydı oluşturur.
    private var lastGuidanceTrace: String?

    private func logGuidanceTrace(_ guidance: GatewayGuidance?, command: YBNavigationCommand) {
        let panel = guidance.map { "\($0.selectPanel(distanceToManeuver: Double(command.getDistanceToCommand())))" } ?? "-"
        let trace = "step=\(command.getStaticManifestCommandIndex())"
            + " road=\(guidance?.currentRoadName ?? "-")"
            + " signs=\(guidance?.signs.count ?? 0)"
            + " lanes=\(guidance?.lanes.count ?? 0)"
            + " alerts=\(guidance?.alerts.count ?? 0)"
            + " cmd=\(guidance?.maneuverCommand.isEmpty == false ? guidance!.maneuverCommand : "-")"
            + " icon=\(guidance.map { BaseMapViewModel.iconAssetName(forDirection: $0.maneuverCommand, modifier: $0.modifier) } ?? "-")"
            + " passed=\(guidance?.passedSign.description ?? "-")"
            + " panel=\(panel)"
        guard trace != lastGuidanceTrace else { return }
        lastGuidanceTrace = trace
        Logger.log("[GatewayGuidance] \(trace)", level: .info)
    }

    /// Her SDK komutunda yönlendirme verisini günceller.
    func updateGatewayGuidance(from command: YBNavigationCommand) {
        let guidance = isRecalculating ? nil : GatewayGuidance.from(command: command)
        gatewayGuidance = guidance
        if guidance != nil { gatewayGuidanceRequired = true }
        logGuidanceTrace(guidance, command: command)

        let legacyCommandCount = Int(command.getCommands()?.size() ?? 0)
        if !isRecalculating, command.getStaticManifestCommandIndex() >= 0,
           guidance != nil || (!gatewayGuidanceRequired && legacyCommandCount > 0) {
            navigationGuidancePending = false
        }
    }

    /// Clears data belonging to the previous route while keeping navigation active.
    /// Prevents the old maneuver, ETA, and manifest from being shown as current data
    /// while recalculation is in progress.
    func beginNavigationRecalculation() {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }

            self.currentCommandText = ""
            self.manifestCommandName = ""
            self.isShowingSpeedWarning = false
            self.currentRoadText = ""
            self.currentCommandIcon = ""
            self.nextCommandIcon = ""
            self.commandDistance = ""
            self.commandDistanceMeters = 0
            self.totalDistance = ""
            self.totalDistanceMeters = 0
            self.remainingTime = ""
            self.remainingTimeSeconds = 0
            self.arrivalTime = ""
            self.currentManifestIndex = 0
            self.manifestInstructions = []
            self.routePoints = []
            self.betterRouteOffer = nil
        }
    }
    
    /// Updates maneuver state from SDK command.
    /// Android parity:
    /// - onCommandReady: update primary maneuver text/icon/index
    /// - onLocationChanged: update dynamic fields only, don't rewrite main maneuver
    /// - Parameters:
    ///   - command: Navigation command from SDK
    ///   - iconName: SF Symbol icon name
    func updateCommand(command: YBNavigationCommand, iconName: String, updatePrimaryManeuver: Bool = true) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            
            let distanceMeters = max(0, Double(command.getDistanceToCommand()))
            let baseViewModel = BaseMapViewModel.commandTextFormatter
            let currentCommandName = baseViewModel.commandName(from: command) ?? ""
            
            self.commandDistanceMeters = distanceMeters
            // Manevra noktasina varildiginda SDK 0 m gonderiyor; "0 m" yazisini
            // gostermek yerine mesafeyi gizliyoruz (banner bos stringde alani saklar).
            self.commandDistance = distanceMeters >= 10 ? self.formatDistance(meters: distanceMeters) : ""

            if updatePrimaryManeuver {
                self.currentCommandIcon = iconName
                self.currentCommandText = baseViewModel.localizedDirection(from: command)
                self.manifestCommandName = baseViewModel.commandName(from: command) ?? "Komut Yok"
                self.isShowingSpeedWarning = currentCommandName == "EXCEEDED_THE_SPEED_LIMIT"

                // Update manifest index from static manifest command index only when SDK promotes a new maneuver
                let staticIndex = command.getStaticManifestCommandIndex()
                if staticIndex >= 0 {
                    self.currentManifestIndex = Int(staticIndex)
                } else if currentCommandName == "WILL_REACH_YOUR_DESTINATION",
                          !self.manifestInstructions.isEmpty {
                    // SDK son manevrada indeks olarak -1 gönderiyor.
                    self.currentManifestIndex = max(self.currentManifestIndex, self.manifestInstructions.count - 1)
                }
            } else {
                // onLocationChanged callback'i: Eğer mevcut komut metni hız sınırı uyarısıysa
                // ve yeni komut artık hız sınırı aşımı değilse, uyarıyı temizle ve
                // güncel manevra metnine geri dön.
                let isCurrentlyShowingSpeedWarning = self.isShowingSpeedWarning
                let isNewCommandSpeedWarning = currentCommandName == "EXCEEDED_THE_SPEED_LIMIT"
                
                if isCurrentlyShowingSpeedWarning && !isNewCommandSpeedWarning {
                    self.isShowingSpeedWarning = false
                    self.currentCommandIcon = iconName
                    self.currentCommandText = baseViewModel.localizedDirection(from: command)
                }
            }

            var nextCommandIcon = baseViewModel.nextNavigationIconName(from: command) ?? ""
            let isFinalCommand = currentCommandName == "WILL_REACH_YOUR_DESTINATION" ||
                currentCommandName == "REACHED_YOUR_DESTINATION"
            let isLastInstruction = !self.manifestInstructions.isEmpty &&
                self.currentManifestIndex >= self.manifestInstructions.count - 1
            if isFinalCommand || isLastInstruction {
                nextCommandIcon = ""
            }
            self.nextCommandIcon = nextCommandIcon

            let fallbackStreetName: String?
            if self.currentManifestIndex >= 0 && self.currentManifestIndex < self.manifestInstructions.count {
                fallbackStreetName = self.manifestInstructions[self.currentManifestIndex].streetName
            } else {
                fallbackStreetName = self.manifestInstructions.first(where: { !$0.streetName.isEmpty })?.streetName
            }
            self.currentRoadText = baseViewModel.commandRoadName(
                from: command,
                fallbackStreetName: fallbackStreetName
            )

            let speedLimit = Int(command.getSpeedLimit())
            if speedLimit > 0 {
                self.speedLimitKmh = speedLimit
            }
        }
    }
    
    /// Updates remaining distance and time
    /// - Parameters:
    ///   - totalDistanceMeters: Total remaining distance in meters
    ///   - remainingSeconds: Remaining time in seconds
    ///   - arrivalTimeString: Formatted arrival time string
    func updateProgress(totalDistanceMeters: Double, remainingSeconds: Double, arrivalTimeString: String) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            
            self.totalDistanceMeters = totalDistanceMeters
            self.totalDistance = self.formatDistance(meters: totalDistanceMeters)
            self.remainingTimeSeconds = remainingSeconds
            self.remainingTime = self.formatTime(seconds: remainingSeconds)
            self.arrivalTime = arrivalTimeString
        }
    }

    /// Clears only remaining values while waiting for a fresh Route Progress response.
    func resetProgress() {
        DispatchQueue.main.async { [weak self] in
            self?.totalDistance = ""
            self?.totalDistanceMeters = 0
            self?.remainingTime = ""
            self?.remainingTimeSeconds = 0
            self?.arrivalTime = ""
        }
    }
    
    /// Updates speed information
    /// - Parameters:
    ///   - currentSpeed: Current speed in km/h
    ///   - speedLimit: Speed limit in km/h (0 if unknown)
    func updateSpeed(currentSpeed: Int, speedLimit: Int) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            
            self.currentSpeedKmh = currentSpeed
            self.speedLimitKmh = speedLimit
        }
    }
    
    /// Updates route manifest instructions
    /// - Parameter instructions: Array of instructions from SDK
    func updateManifestInstructions(_ instructions: [ManifestInstruction]) {
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            
            self.manifestInstructions = instructions
        }
    }

    func markAllInstructionsCompleted() {
        DispatchQueue.main.async { [weak self] in
            guard let self = self, !self.manifestInstructions.isEmpty else { return }

            self.currentManifestIndex = self.manifestInstructions.count
        }
    }
    
    /// Loads instructions from YBNavigationResult
    /// - Parameter result: Navigation result from SDK
    func loadInstructionsFromResult(_ result: YBNavigationResult) {
        var manifestItems: [ManifestInstruction] = []
        if let instructions = result.getInstructions() {
            let count = Int(instructions.size())
            for i in 0..<count {
                if let ins = instructions.get(Int32(i)) {
                    let instruction = ManifestInstruction(
                        index: i,
                        instruction: ins.getInstruction() ?? "",
                        streetName: ins.getStreetName() ?? "",
                        distance: Double(ins.getDistance()),
                        time: Double(ins.getTime()),
                        iconName: ManifestInstruction.iconAsset(for: ins)
                    )
                    manifestItems.append(instruction)
                }
            }
        }

        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            // Replace the index and list in one main-queue transaction so the UI
            // cannot observe a new list with the old active index.
            self.currentManifestIndex = 0
            self.manifestInstructions = manifestItems
        }
    }
    
    /// Toggle manifest visibility on phone
    func toggleManifestVisibility() {
        DispatchQueue.main.async { [weak self] in
            self?.showManifestOnPhone.toggle()
        }
    }
    
    // MARK: - Private Helpers
    
    private func setupNotificationObservers() {
        // Listen for navigation state changes from other components
    }
    
    private func formatDistance(meters: Double) -> String {
        guard meters.isFinite, meters > 0 else {
            return "0 m"
        }

        if meters < 1000 {
            let rounded = Int(meters / 10) * 10
            return rounded == 0 ? "0 m" : "\(rounded) m"
        }

        if meters < 10_000 {
            let km = meters / 1000
            let formatter = NumberFormatter()
            formatter.numberStyle = .decimal
            formatter.minimumFractionDigits = 0
            formatter.maximumFractionDigits = 1
            return "\(formatter.string(from: NSNumber(value: km)) ?? String(format: "%.1f", km)) km"
        }

        return "\(Int(meters / 1000)) km"
    }
    
    private func formatTime(seconds: Double) -> String {
        let totalMinutes = Int(ceil(seconds / 60))
        if totalMinutes < 60 {
            return String(localized: "\(max(1, totalMinutes)) dk", bundle: LanguageChangeHelper.bundle)
        } else {
            let hours = totalMinutes / 60
            let minutes = totalMinutes % 60
            return String(localized: "\(hours) sa \(minutes) dk", bundle: LanguageChangeHelper.bundle)
        }
    }
    
    

}

// MARK: - Notification Names

extension Notification.Name {
    static let sharedNavigationStarted = Notification.Name("SharedNavigationStarted")
    static let sharedNavigationStopped = Notification.Name("SharedNavigationStopped")
    static let sharedNavigationUpdated = Notification.Name("SharedNavigationUpdated")
}
