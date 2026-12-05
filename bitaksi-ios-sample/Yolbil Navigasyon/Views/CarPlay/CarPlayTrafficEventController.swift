//
//  CarPlayTrafficEventController.swift
//  Yolbil Navigasyon
//
//  CarPlay Durum Bildir paneli ve SDK trafik olayı uyarıları.
//

import CarPlay
import SwiftUI
import UIKit
import YolbilMobileSDK

protocol CarPlayTrafficEventHost: AnyObject {
    var trafficEventInterfaceController: CPInterfaceController? { get }
    var trafficEventMapTemplate: CPMapTemplate? { get }
    var trafficEventMapViewModel: CarPlayMapViewModel? { get }
    var trafficEventScreenScale: CGFloat { get }
    /// Görünen Daha İyi Rota teklifini cevaplamadan bekletir.
    func deferBetterRouteOfferForIncidentFlow()
    /// Bekleyen uyarıları sırayla gösterir.
    func drainNavigationAlerts()
}

/// SDK uyarısının ana thread'e taşınan kopyası.
struct CarPlayTrafficAlertSnapshot: Equatable {
    let id: Int64
    let kind: Int
    let distanceMeters: Int
    let canVote: Bool

    init?(_ alert: YBTrafficEventAlert) {
        guard alert.isAvailable() else { return nil }
        id = alert.getId()
        kind = Int(alert.getKind().rawValue)
        distanceMeters = max(0, Int(alert.getRemainingDistance().rounded()))
        canVote = alert.canVote()
    }

    /// Uyarı metni 100 m'de bir güncellenir.
    var distanceBucket: Int { distanceMeters / 100 }
}

final class CarPlayTrafficEventController {

    weak var host: CarPlayTrafficEventHost?

    private weak var navigationService: NavigationService?
    private var alertListener: CarPlayTrafficEventAlertListener?

    // MARK: Panel state
    private var panelTemplate: CPListTemplate?
    private var isClosingPanel = false
    private var panelSelectionLocked = false
    private var panelAutoCloseWorkItem: DispatchWorkItem?
    private var closingPanelSafetyWorkItem: DispatchWorkItem?
    private let panelAutoCloseSeconds: TimeInterval = 30

    // MARK: Report state
    private var reportInFlight = false
    /// Gönderim sonucu gösterilene kadar diğer uyarılar bekler.
    private var awaitingReportFeedback = false
    private var reportFeedbackTimeoutWorkItem: DispatchWorkItem?
    private let reportFeedbackTimeoutSeconds: TimeInterval = 20
    private var lastAcceptedReport: (type: IncidentType, at: Date)?
    private let sameTypeCooldownSeconds: TimeInterval = 30

    // MARK: Feedback state
    private var feedbackAlert: CPNavigationAlert?
    private var pendingReportFeedbackMessage: String?
    /// Süre çubuğu çıkmasın diye uyarı süresiz gösterilip bu süre sonra kapatılır.
    private let feedbackVisibleSeconds: TimeInterval = 2.5
    private var feedbackAutoDismissWorkItem: DispatchWorkItem?

    // MARK: SDK alert state
    private var currentAlert: CarPlayTrafficAlertSnapshot?
    private var presentedAlert: CPNavigationAlert?
    private var presentedSnapshot: CarPlayTrafficAlertSnapshot?
    private var answeredAlertIds = Set<Int64>()
    /// Kaydırılarak kapanan uyarılar; buton cevabı bekleniyor.
    private var awaitingAnswerAlertIds = Set<Int64>()
    /// Sistem kapattı; sonraki SDK güncellemesine kadar yeniden gösterilmez.
    private var systemDismissedAlertId: Int64?
    private var iconCache: [String: UIImage] = [:]

    // MARK: - Lifecycle

    func attach(to navigationService: NavigationService) {
        detachListener()
        self.navigationService = navigationService
        guard let listener = CarPlayTrafficEventAlertListener() else {
            Logger.log("[TrafficEvent] CarPlay uyarı dinleyicisi oluşturulamadı.", level: .warning)
            return
        }
        listener.owner = self
        alertListener = listener
        navigationService.trafficEventAlertListener = listener
    }

    func teardown() {
        detachListener()
        cancelPanelAutoClose()
        closingPanelSafetyWorkItem?.cancel()
        closingPanelSafetyWorkItem = nil
        reportFeedbackTimeoutWorkItem?.cancel()
        reportFeedbackTimeoutWorkItem = nil
        panelTemplate = nil
        isClosingPanel = false
        panelSelectionLocked = false
        awaitingReportFeedback = false
        pendingReportFeedbackMessage = nil
        cancelFeedbackAutoDismiss()
        feedbackAlert = nil
        resetAlertState()
    }

    private func detachListener() {
        alertListener?.owner = nil
        if let navigationService, navigationService.trafficEventAlertListener === alertListener {
            navigationService.trafficEventAlertListener = nil
        }
        alertListener = nil
    }

    private func resetAlertState() {
        currentAlert = nil
        presentedAlert = nil
        presentedSnapshot = nil
        answeredAlertIds.removeAll()
        awaitingAnswerAlertIds.removeAll()
        systemDismissedAlertId = nil
    }

    func navigationStateChanged(isNavigating: Bool) {
        guard !isNavigating else { return }
        closePanel()
        if let alert = presentedAlert {
            presentedAlert = nil
            presentedSnapshot = nil
            dismissIfCurrent(alert)
        }
        resetAlertState()
    }

    private var isNavigationActive: Bool {
        host?.trafficEventMapViewModel?.isNavigating == true
    }

    // MARK: - Hold

    var isHoldingAlerts: Bool {
        reconcilePanelState()
        return panelTemplate != nil || isClosingPanel || awaitingReportFeedback
    }

    /// Panel başka bir akışla yığından çıktıysa kapalı say.
    private func reconcilePanelState() {
        guard let panel = panelTemplate else { return }
        let templates = host?.trafficEventInterfaceController?.templates ?? []
        if !templates.contains(where: { $0 === panel }) {
            panelTemplate = nil
            cancelPanelAutoClose()
        }
    }

    // MARK: - Panel

    func openIncidentPanel() {
        guard isNavigationActive,
              panelTemplate == nil,
              !isClosingPanel,
              let interfaceController = host?.trafficEventInterfaceController else { return }
        guard !reportInFlight else {
            Logger.log("[TrafficEvent] Önceki bildirim gönderilirken panel açılmadı.", level: .info)
            return
        }

        host?.deferBetterRouteOfferForIncidentFlow()
        suspendPresentedAlerts(dismiss: true)

        let template = makePanelTemplate()
        panelTemplate = template
        panelSelectionLocked = false
        restartPanelAutoClose()

        interfaceController.pushTemplate(template, animated: true) { [weak self] success, error in
            guard let self else { return }
            if let error {
                Logger.log("[TrafficEvent] Durum Bildir paneli açılamadı: \(error.localizedDescription)", level: .warning)
            }
            guard !success, self.panelTemplate === template else { return }
            self.panelTemplate = nil
            self.cancelPanelAutoClose()
            self.host?.drainNavigationAlerts()
        }
    }

    private func makePanelTemplate() -> CPListTemplate {
        let items: [CPListItem] = IncidentType.carReportableTypes.map { type in
            let item = CPListItem(text: type.title, detailText: nil, image: listIcon(for: type))
            item.handler = { [weak self] _, completion in
                self?.select(type)
                completion()
            }
            return item
        }
        let section = CPListSection(
            items: items,
            header: String(localized: "Sadece güvenliyse dokunun.", bundle: LanguageChangeHelper.bundle),
            sectionIndexTitle: nil
        )
        let template = CPListTemplate(
            title: String(localized: "Durum Bildir", bundle: LanguageChangeHelper.bundle),
            sections: [section]
        )
        template.backButton = CPBarButton(
            title: String(localized: "Kapat", bundle: LanguageChangeHelper.bundle)
        ) { [weak self] _ in
            self?.closePanel()
        }
        return template
    }

    private func closePanel() {
        cancelPanelAutoClose()
        guard let panel = panelTemplate else { return }
        panelTemplate = nil

        guard let interfaceController = host?.trafficEventInterfaceController,
              interfaceController.templates.contains(where: { $0 === panel }) else {
            host?.drainNavigationAlerts()
            return
        }

        isClosingPanel = true
        let finish: () -> Void = { [weak self] in
            guard let self, self.isClosingPanel else { return }
            self.isClosingPanel = false
            self.closingPanelSafetyWorkItem?.cancel()
            self.closingPanelSafetyWorkItem = nil
            self.host?.drainNavigationAlerts()
        }
        // Pop tamamlaması gelmezse uyarılar takılı kalmasın.
        let safety = DispatchWorkItem(block: finish)
        closingPanelSafetyWorkItem?.cancel()
        closingPanelSafetyWorkItem = safety
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5, execute: safety)

        if interfaceController.topTemplate === panel {
            interfaceController.popTemplate(animated: true) { _, _ in
                DispatchQueue.main.async(execute: finish)
            }
        } else {
            interfaceController.popToRootTemplate(animated: true) { _, _ in
                DispatchQueue.main.async(execute: finish)
            }
        }
    }

    private func restartPanelAutoClose() {
        cancelPanelAutoClose()
        let workItem = DispatchWorkItem { [weak self] in
            guard let self, self.panelTemplate != nil else { return }
            Logger.log("[TrafficEvent] Durum Bildir paneli kullanılmadığı için kapatıldı.", level: .info)
            self.closePanel()
        }
        panelAutoCloseWorkItem = workItem
        DispatchQueue.main.asyncAfter(deadline: .now() + panelAutoCloseSeconds, execute: workItem)
    }

    private func cancelPanelAutoClose() {
        panelAutoCloseWorkItem?.cancel()
        panelAutoCloseWorkItem = nil
    }

    // MARK: - Report

    /// Onaysız gönderim; ikinci dokunuş yok sayılır.
    private func select(_ type: IncidentType) {
        guard panelTemplate != nil, !panelSelectionLocked else { return }
        panelSelectionLocked = true

        guard !reportInFlight else {
            Logger.log("[TrafficEvent] Önceki bildirim sürerken seçim yok sayıldı: \(type.rawValue)", level: .info)
            closePanel()
            return
        }

        beginAwaitingReportFeedback()
        closePanel()

        if let last = lastAcceptedReport,
           last.type == type,
           Date().timeIntervalSince(last.at) < sameTypeCooldownSeconds {
            Logger.log("[TrafficEvent] Aynı tür kısa süre önce bildirildi, tekrar gönderilmedi: \(type.rawValue)", level: .info)
            showReportFeedback(String(localized: "Bu durumu az önce bildirdiniz.", bundle: LanguageChangeHelper.bundle))
            return
        }

        reportInFlight = true
        let location = LocationManager.shared.carPlayGPSLocationSource?.getLastLocation()
        let route = navigationService?.activeNavigationResult

        TrafficEventReportService.shared.report(
            type: type,
            location: location,
            route: route,
            logPrefix: "report(CarPlay)"
        ) { [weak self] result in
            guard let self else { return }
            self.reportInFlight = false
            if result == .accepted {
                self.lastAcceptedReport = (type, Date())
            }
            self.showReportFeedback(result.userMessage)
        }
    }

    private func beginAwaitingReportFeedback() {
        awaitingReportFeedback = true
        reportFeedbackTimeoutWorkItem?.cancel()
        let workItem = DispatchWorkItem { [weak self] in
            guard let self, self.awaitingReportFeedback else { return }
            Logger.log("[TrafficEvent] Bildirim geri bildirimi zaman aşımına uğradı.", level: .warning)
            self.pendingReportFeedbackMessage = nil
            self.finishReportFeedback()
        }
        reportFeedbackTimeoutWorkItem = workItem
        DispatchQueue.main.asyncAfter(deadline: .now() + reportFeedbackTimeoutSeconds, execute: workItem)
    }

    private func finishReportFeedback() {
        reportFeedbackTimeoutWorkItem?.cancel()
        reportFeedbackTimeoutWorkItem = nil
        guard awaitingReportFeedback else { return }
        awaitingReportFeedback = false
        host?.drainNavigationAlerts()
    }

    private func showReportFeedback(_ message: String) {
        guard host?.trafficEventMapTemplate != nil else {
            pendingReportFeedbackMessage = nil
            finishReportFeedback()
            return
        }
        pendingReportFeedbackMessage = message
        host?.drainNavigationAlerts()
    }

    /// Sırada ilk denenir.
    @discardableResult
    func presentPendingReportFeedbackIfPossible() -> Bool {
        reconcilePanelState()
        guard let message = pendingReportFeedbackMessage,
              panelTemplate == nil,
              !isClosingPanel,
              feedbackAlert == nil,
              presentedAlert == nil,
              let mapTemplate = host?.trafficEventMapTemplate,
              mapTemplate.currentNavigationAlert == nil else { return false }
        pendingReportFeedbackMessage = nil
        presentFeedback(message, on: mapTemplate)
        return true
    }

    private func presentFeedback(_ message: String, on mapTemplate: CPMapTemplate) {
        let okAction = CPAlertAction(
            title: String(localized: "Tamam", bundle: LanguageChangeHelper.bundle),
            style: .cancel
        ) { _ in }
        let alert = CPNavigationAlert(
            titleVariants: [message],
            subtitleVariants: nil,
            image: nil,
            primaryAction: okAction,
            secondaryAction: nil,
            duration: 0
        )
        feedbackAlert = alert
        mapTemplate.present(navigationAlert: alert, animated: true)
        scheduleFeedbackAutoDismiss(for: alert)
    }

    private func scheduleFeedbackAutoDismiss(for alert: CPNavigationAlert) {
        cancelFeedbackAutoDismiss()
        let workItem = DispatchWorkItem { [weak self, weak alert] in
            guard let self, let alert else { return }
            self.feedbackAutoDismissWorkItem = nil
            self.dismissFeedbackAlert(alert)
        }
        feedbackAutoDismissWorkItem = workItem
        DispatchQueue.main.asyncAfter(deadline: .now() + feedbackVisibleSeconds, execute: workItem)
    }

    private func cancelFeedbackAutoDismiss() {
        feedbackAutoDismissWorkItem?.cancel()
        feedbackAutoDismissWorkItem = nil
    }

    /// Görünmüyorsa didDismiss gelmez; yuva burada boşaltılır.
    private func dismissFeedbackAlert(_ alert: CPNavigationAlert) {
        guard feedbackAlert === alert else { return }
        guard let mapTemplate = host?.trafficEventMapTemplate,
              mapTemplate.currentNavigationAlert === alert else {
            clearFeedbackAlert(alert)
            return
        }
        mapTemplate.dismissNavigationAlert(animated: true) { [weak self, weak alert] dismissed in
            guard !dismissed, let alert else { return }
            DispatchQueue.main.async { self?.clearFeedbackAlert(alert) }
        }
    }

    private func clearFeedbackAlert(_ alert: CPNavigationAlert) {
        guard feedbackAlert === alert else { return }
        feedbackAlert = nil
        finishReportFeedback()
        host?.drainNavigationAlerts()
    }

    // MARK: - SDK alerts

    fileprivate func handleSDKAlert(_ snapshot: CarPlayTrafficAlertSnapshot) {
        guard isNavigationActive,
              !answeredAlertIds.contains(snapshot.id) else { return }
        currentAlert = snapshot
        if systemDismissedAlertId == snapshot.id {
            systemDismissedAlertId = nil
        }

        if let presented = presentedAlert, let shown = presentedSnapshot {
            if shown.id == snapshot.id && shown.canVote == snapshot.canVote && shown.kind == snapshot.kind {
                if shown.distanceBucket != snapshot.distanceBucket {
                    let content = alertTexts(for: snapshot)
                    presented.updateTitleVariants([content.title], subtitleVariants: [content.subtitle])
                    presentedSnapshot = snapshot
                }
                return
            }
            // Farklı uyarı: mevcut kapanır, yenisi sırayla gösterilir.
            presentedAlert = nil
            presentedSnapshot = nil
            dismissIfCurrent(presented)
            return
        }
        host?.drainNavigationAlerts()
    }

    fileprivate func handleSDKAlertHidden() {
        currentAlert = nil
        systemDismissedAlertId = nil
        guard let presented = presentedAlert else { return }
        presentedAlert = nil
        presentedSnapshot = nil
        dismissIfCurrent(presented)
    }

    fileprivate func handleVoteResult(outcomeRawValue: Int?) {
        let result = TrafficEventReportResult.from(outcomeRawValue: outcomeRawValue)
        let message = result == .accepted
            ? String(localized: "Teşekkürler, cevabınız alındı.", bundle: LanguageChangeHelper.bundle)
            : result.userMessage
        // Yuva doluysa gösterilmez.
        guard !isHoldingAlerts,
              feedbackAlert == nil,
              presentedAlert == nil,
              let mapTemplate = host?.trafficEventMapTemplate,
              mapTemplate.currentNavigationAlert == nil else {
            Logger.log("[TrafficEvent] Oy sonucu gösterilmedi (uyarı yuvası dolu): \(message)", level: .info)
            return
        }
        presentFeedback(message, on: mapTemplate)
    }

    @discardableResult
    func presentTrafficAlertIfPossible() -> Bool {
        guard !isHoldingAlerts,
              isNavigationActive,
              presentedAlert == nil,
              feedbackAlert == nil,
              let snapshot = currentAlert,
              !answeredAlertIds.contains(snapshot.id),
              !awaitingAnswerAlertIds.contains(snapshot.id),
              systemDismissedAlertId != snapshot.id,
              let mapTemplate = host?.trafficEventMapTemplate,
              mapTemplate.currentNavigationAlert == nil else { return false }

        let content = alertTexts(for: snapshot)
        let alertId = snapshot.id
        let primaryAction: CPAlertAction
        let secondaryAction: CPAlertAction?
        if snapshot.canVote {
            primaryAction = CPAlertAction(
                title: String(localized: "Evet, var", bundle: LanguageChangeHelper.bundle),
                style: .default
            ) { [weak self] _ in
                self?.answerAlert(alertId, vote: true)
            }
            secondaryAction = CPAlertAction(
                title: String(localized: "Hayır, yok", bundle: LanguageChangeHelper.bundle),
                style: .default
            ) { [weak self] _ in
                self?.answerAlert(alertId, vote: false)
            }
        } else {
            primaryAction = CPAlertAction(
                title: String(localized: "Kapat", bundle: LanguageChangeHelper.bundle),
                style: .cancel
            ) { [weak self] _ in
                self?.answerAlert(alertId, vote: nil)
            }
            secondaryAction = nil
        }

        // Süresiz: geri sayım ve otomatik kabul yok.
        let alert = CPNavigationAlert(
            titleVariants: [content.title],
            subtitleVariants: [content.subtitle],
            image: alertIcon(forKind: snapshot.kind),
            primaryAction: primaryAction,
            secondaryAction: secondaryAction,
            duration: 0
        )
        presentedAlert = alert
        presentedSnapshot = snapshot
        mapTemplate.present(navigationAlert: alert, animated: true)
        Logger.log("[TrafficEvent] CarPlay uyarısı gösterildi id=\(alertId) kind=\(snapshot.kind) \(snapshot.distanceMeters) m", level: .info)
        return true
    }

    /// vote nil: Kapat.
    private func answerAlert(_ alertId: Int64, vote: Bool?) {
        awaitingAnswerAlertIds.remove(alertId)
        guard !answeredAlertIds.contains(alertId) else { return }
        answeredAlertIds.insert(alertId)
        if presentedSnapshot?.id == alertId {
            presentedAlert = nil
            presentedSnapshot = nil
        }
        if currentAlert?.id == alertId {
            currentAlert = nil
        }
        Task { @MainActor [weak self] in
            guard let navigationService = self?.navigationService else { return }
            if let vote {
                navigationService.voteTrafficEventAlert(id: alertId, stillThere: vote)
            } else {
                navigationService.dismissTrafficEventAlert(id: alertId)
            }
        }
    }

    /// Bu sınıfın uyarısıysa true döner.
    func handleNavigationAlertDismissed(_ alert: CPNavigationAlert, context: CPNavigationAlert.DismissalContext) -> Bool {
        if alert === feedbackAlert {
            cancelFeedbackAutoDismiss()
            feedbackAlert = nil
            finishReportFeedback()
            return true
        }
        guard alert === presentedAlert, let snapshot = presentedSnapshot else { return false }
        presentedAlert = nil
        presentedSnapshot = nil

        switch context {
        case .userDismissed:
            // .userDismissed buton işleyicisinden önce gelir; buton gelmezse kaydırma sayılıp kapatılır.
            awaitingAnswerAlertIds.insert(snapshot.id)
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { [weak self] in
                guard let self, self.awaitingAnswerAlertIds.contains(snapshot.id) else { return }
                self.answerAlert(snapshot.id, vote: nil)
            }
        case .timeout:
            break
        case .systemDismissed:
            systemDismissedAlertId = snapshot.id
        @unknown default:
            systemDismissedAlertId = snapshot.id
        }
        return true
    }

    /// Kapatmayı host yapar; uyarı teklif kapanınca yeniden gösterilir.
    func suspendForBetterRoute() {
        suspendPresentedAlerts(dismiss: false)
    }

    private func suspendPresentedAlerts(dismiss: Bool) {
        if let alert = presentedAlert {
            presentedAlert = nil
            presentedSnapshot = nil
            if dismiss { dismissIfCurrent(alert) }
        }
        if let alert = feedbackAlert {
            cancelFeedbackAutoDismiss()
            feedbackAlert = nil
            if dismiss { dismissIfCurrent(alert) }
            finishReportFeedback()
        }
    }

    private func dismissIfCurrent(_ alert: CPNavigationAlert) {
        guard let mapTemplate = host?.trafficEventMapTemplate,
              mapTemplate.currentNavigationAlert === alert else { return }
        mapTemplate.dismissNavigationAlert(animated: true) { [weak self] dismissed in
            guard !dismissed else { return }
            DispatchQueue.main.async { self?.host?.drainNavigationAlerts() }
        }
    }

    // MARK: - Content

    private func alertTexts(for snapshot: CarPlayTrafficAlertSnapshot) -> (title: String, subtitle: String) {
        let title = TrafficEventSDK.title(forKindRawValue: snapshot.kind)
        let distanceText: String
        if snapshot.distanceMeters > 0 {
            distanceText = String(
                localized: "\(Self.roundedDistanceText(snapshot.distanceMeters)) ileride",
                bundle: LanguageChangeHelper.bundle
            )
        } else {
            distanceText = String(localized: "Bulunduğunuz yolda", bundle: LanguageChangeHelper.bundle)
        }
        guard snapshot.canVote else { return (title, distanceText) }
        let question = String(localized: "Hâlâ var mı?", bundle: LanguageChangeHelper.bundle)
        return (title, "\(distanceText) · \(question)")
    }

    private static func roundedDistanceText(_ meters: Int) -> String {
        if meters >= 1000 {
            return String(format: "%.1f km", Double(meters) / 1000)
        }
        let rounded = meters >= 100 ? (meters / 50) * 50 : max(10, (meters / 10) * 10)
        return "\(rounded) m"
    }

    private func listIcon(for type: IncidentType) -> UIImage? {
        tintedIcon(assetName: type.iconAssetName, color: UIColor(type.accentColor), size: CPListItem.maximumImageSize)
    }

    private func alertIcon(forKind kind: Int) -> UIImage? {
        let type = IncidentType(trafficEventKindRawValue: kind)
        let assetName = type?.iconAssetName ?? "ic_warning"
        let color = type.map { UIColor($0.accentColor) } ?? UIColor.systemOrange
        return tintedIcon(assetName: assetName, color: color, size: CGSize(width: 24, height: 24))
    }

    private func tintedIcon(assetName: String, color: UIColor, size: CGSize) -> UIImage? {
        let cacheKey = "\(assetName)-\(Int(size.width))x\(Int(size.height))"
        if let cached = iconCache[cacheKey] { return cached }
        guard let source = UIImage(named: assetName)?.withRenderingMode(
            assetName.hasPrefix("ic_incident_") ? .alwaysOriginal : .alwaysTemplate),
              size.width > 0, size.height > 0 else { return nil }
        let format = UIGraphicsImageRendererFormat()
        format.opaque = false
        format.scale = host?.trafficEventScreenScale ?? UIScreen.main.scale
        let image = UIGraphicsImageRenderer(size: size, format: format).image { _ in
            color.set()
            let inset = size.width * 0.12
            let box = CGRect(origin: .zero, size: size).insetBy(dx: inset, dy: inset)
            let scale = min(box.width / source.size.width, box.height / source.size.height)
            let drawSize = CGSize(width: source.size.width * scale, height: source.size.height * scale)
            source.draw(in: CGRect(
                x: box.midX - drawSize.width / 2,
                y: box.midY - drawSize.height / 2,
                width: drawSize.width,
                height: drawSize.height
            ))
        }.withRenderingMode(.alwaysOriginal)
        iconCache[cacheKey] = image
        return image
    }
}

// MARK: - SDK listener

/// SDK callback'leri arka thread'den gelir.
private final class CarPlayTrafficEventAlertListener: YBTrafficEventAlertListener {
    weak var owner: CarPlayTrafficEventController?

    override func onAlertShown(_ alert: YBTrafficEventAlert!) {
        forward(alert)
    }

    override func onAlertUpdated(_ alert: YBTrafficEventAlert!) {
        forward(alert)
    }

    override func onAlertHidden() {
        DispatchQueue.main.async { [weak self] in
            self?.owner?.handleSDKAlertHidden()
        }
    }

    override func onVoteResult(_ result: YBTrafficEventReportResult!) {
        let outcome = result.map { Int($0.getOutcome().rawValue) }
        DispatchQueue.main.async { [weak self] in
            self?.owner?.handleVoteResult(outcomeRawValue: outcome)
        }
    }

    private func forward(_ alert: YBTrafficEventAlert?) {
        guard let alert else { return }
        guard let snapshot = CarPlayTrafficAlertSnapshot(alert) else {
            DispatchQueue.main.async { [weak self] in
                self?.owner?.handleSDKAlertHidden()
            }
            return
        }
        DispatchQueue.main.async { [weak self] in
            self?.owner?.handleSDKAlert(snapshot)
        }
    }
}
