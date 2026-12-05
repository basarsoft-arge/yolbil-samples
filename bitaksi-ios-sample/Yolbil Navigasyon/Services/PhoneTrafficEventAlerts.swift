//
//  PhoneTrafficEventAlerts.swift
//  Yolbil Navigasyon
//
//  Telefonda rotadaki trafik olayı uyarısı ("Hâlâ var mı?"). Android TrafficEventsController /
//  TrafficEventsUi karşılığı: hangi olayın ne zaman uyarılacağına SDK karar verir
//  (YBTrafficEventPopups); uygulama yalnız kartı çizer ve butonları SDK'ya iletir.
//
//  SDK kartın görünümünü bir kaba ekleyip çıkarır. Kart SwiftUI'da çizildiği için SDK'ya boyutsuz
//  bir işaret görünümü verilir; işaret kaba eklenince kart açılır, kaptan çıkınca kapanır.
//

import SwiftUI
import UIKit
import YolbilMobileSDK

/// Kartta gösterilenler; SDK'nın uyarı nesnesi yalnız oluşturma/güncelleme anında okunur.
struct PhoneTrafficAlertContent: Equatable {
    let id: Int64
    let kind: Int
    let distanceMeters: Int
    let canVote: Bool

    init(_ alert: YBTrafficEventAlert) {
        id = alert.getId()
        kind = Int(alert.getKind().rawValue)
        distanceMeters = max(0, Int(alert.getRemainingDistance().rounded()))
        canVote = alert.canVote()
    }
}

/// Telefon navigasyon ekranının okuduğu kart durumu. Ana thread.
final class PhoneTrafficEventAlerts: ObservableObject {
    static let shared = PhoneTrafficEventAlerts()

    /// Açık kart; nil iken kart gizlidir.
    @Published private(set) var current: PhoneTrafficAlertContent?
    /// Oy sonucu gibi tek seferlik mesaj; ekran gösterip temizler.
    @Published var message: String?

    private weak var bundle: YBYolbilNavigationBundle?
    private var popups: YBTrafficEventPopups?
    /// SDK'nın kartı eklediği kap; ekranda değildir, kart SwiftUI'da çizilir.
    private let container = UIView()
    private var actions: YBTrafficEventPopupActions?
    private weak var marker: PhoneTrafficAlertMarkerView?

    private init() {}

    /// Telefonun navigasyon paketi değişti (NavigationService). Bırakılan paketin kartı kapanır.
    func bundleChanged(to newBundle: YBYolbilNavigationBundle?) {
        guard bundle !== newBundle else { return }
        popups?.release()
        popups = nil
        bundle = newBundle
        clear()
        guard let newBundle else { return }
        // Android gibi SDK'nın harita balonları da açık (olayın yerini gösterir).
        newBundle.setTrafficEventPopupsEnabled(true)
        guard let popups = YBTrafficEventPopups(container: container, bundle: newBundle) else {
            Logger.log("[TrafficEvent] Telefon uyarı kartı kaydedilemedi.", level: .warning)
            return
        }
        // Ortak kart her türde açılır.
        popups.setDefaultPopup(PhoneTrafficAlertPopup(owner: self), policy: TrafficEventSDK.makeAlertPolicy())
        popups.voteResultHandler = { [weak self] result in
            let outcome = result.map { Int($0.getOutcome().rawValue) }
            self?.showVoteResult(outcomeRawValue: outcome)
        }
        self.popups = popups
    }

    // MARK: Kart butonları

    func dismiss() {
        actions?.dismiss()
    }

    func vote(stillThere: Bool) {
        guard let actions, actions.vote(stillThere) else { return }
        UISelectionFeedbackGenerator().selectionChanged()
    }

    // MARK: SDK köprüsü

    fileprivate func show(_ content: PhoneTrafficAlertContent,
                          actions: YBTrafficEventPopupActions,
                          marker: PhoneTrafficAlertMarkerView) {
        let isNew = current?.id != content.id
        self.actions = actions
        self.marker = marker
        current = content
        Logger.log("[TrafficEvent] Telefon uyarısı gösterildi id=\(content.id) kind=\(content.kind) \(content.distanceMeters) m", level: .info)
        // Yeni bir olaya yaklaşınca bir kez titret (Android ile aynı).
        if isNew {
            UINotificationFeedbackGenerator().notificationOccurred(.warning)
        }
    }

    fileprivate func update(_ content: PhoneTrafficAlertContent, marker: PhoneTrafficAlertMarkerView) {
        guard self.marker === marker else { return }
        current = content
    }

    fileprivate func markerRemoved(_ marker: PhoneTrafficAlertMarkerView) {
        guard self.marker === marker else { return }
        clear()
    }

    private func clear() {
        current = nil
        actions = nil
        marker = nil
    }

    private func showVoteResult(outcomeRawValue: Int?) {
        let result = TrafficEventReportResult.from(outcomeRawValue: outcomeRawValue)
        message = result == .accepted
            ? String(localized: "Teşekkürler, cevabınız alındı.", bundle: LanguageChangeHelper.bundle)
            : result.userMessage
    }
}

// MARK: - SDK popup

/// SDK'nın kaba eklediği boyutsuz görünüm; kaptan çıkması kartın kapanmasıdır.
private final class PhoneTrafficAlertMarkerView: UIView {
    var onRemoved: ((PhoneTrafficAlertMarkerView) -> Void)?

    override func didMoveToSuperview() {
        super.didMoveToSuperview()
        if superview == nil { onRemoved?(self) }
    }
}

/// Uygulamanın tüm olay türleri için SDK'ya verdiği ortak popup. SDK ana thread'de çağırır.
private final class PhoneTrafficAlertPopup: NSObject, YBTrafficEventPopup {
    private weak var owner: PhoneTrafficEventAlerts?

    init(owner: PhoneTrafficEventAlerts) {
        self.owner = owner
    }

    func createView(with alert: YBTrafficEventAlert, actions: YBTrafficEventPopupActions) -> UIView {
        let marker = PhoneTrafficAlertMarkerView(frame: .zero)
        marker.isUserInteractionEnabled = false
        marker.onRemoved = { [weak owner] view in owner?.markerRemoved(view) }
        owner?.show(PhoneTrafficAlertContent(alert), actions: actions, marker: marker)
        return marker
    }

    func update(_ view: UIView, alert: YBTrafficEventAlert) {
        guard let marker = view as? PhoneTrafficAlertMarkerView else { return }
        owner?.update(PhoneTrafficAlertContent(alert), marker: marker)
    }
}

// MARK: - Kart

/// Rotada yaklaşılan olay: mesafe ve "Hâlâ var mı?" sorusu. Alttan açılan sheet.
struct PhoneTrafficAlertCard: View {
    let content: PhoneTrafficAlertContent
    var onDismiss: () -> Void
    var onVote: (Bool) -> Void

    private var incidentType: IncidentType? {
        IncidentType(trafficEventKindRawValue: content.kind)
    }

    private var accent: Color {
        incidentType?.accentColor ?? .orange
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                icon
                VStack(alignment: .leading, spacing: 2) {
                    Text(TrafficEventSDK.title(forKindRawValue: content.kind))
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundColor(AppColors.neutral900)
                    Text(distanceText)
                        .font(.system(size: 14))
                        .foregroundColor(AppColors.neutral500)
                }
                Spacer(minLength: 0)
                Button(action: onDismiss) {
                    Text("Kapat")
                        .font(.system(size: 15, weight: .medium))
                        .foregroundColor(AppColors.primary500)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 6)
                }
            }

            if content.canVote {
                Text("Hâlâ var mı?")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(AppColors.neutral900)

                HStack(spacing: 12) {
                    Button { onVote(true) } label: {
                        Text("Evet, var")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .background(AppColors.primary500, in: Capsule())
                    }
                    Button { onVote(false) } label: {
                        Text("Hayır, yok")
                            .font(.system(size: 15, weight: .medium))
                            .foregroundColor(AppColors.neutral700)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                            .background(AppColors.neutral200, in: Capsule())
                    }
                }
                .frame(height: 52)
            }
        }
        .padding(.horizontal, 20)
        .padding(.top, 20)
        .padding(.bottom, 28)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            UnevenRoundedRectangleShape(
                topLeft: Constants.Navigation.bottomSheetCornerRadius,
                topRight: Constants.Navigation.bottomSheetCornerRadius,
                bottomLeft: 0,
                bottomRight: 0
            )
            .fill(Color(.systemBackground))
            .shadow(color: .black.opacity(0.15), radius: 12, x: 0, y: -2)
            .ignoresSafeArea(edges: .bottom)
        )
    }

    private var icon: some View {
        ZStack {
            if let assetName = incidentType?.iconAssetName {
                Image(assetName)
                    .renderingMode(.original)
                    .resizable()
                    .scaledToFit()
            } else {
                Image(systemName: "exclamationmark.triangle.fill")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundColor(accent)
            }
        }
        .frame(width: 44, height: 44)
    }

    private var distanceText: String {
        guard content.distanceMeters > 0 else {
            return String(localized: "Bulunduğunuz yolda", bundle: LanguageChangeHelper.bundle)
        }
        return String(
            localized: "\(Self.roundedDistanceText(content.distanceMeters)) ileride",
            bundle: LanguageChangeHelper.bundle
        )
    }

    /// CarPlay uyarısıyla aynı yuvarlama.
    static func roundedDistanceText(_ meters: Int) -> String {
        if meters >= 1000 {
            return String(format: "%.1f km", Double(meters) / 1000)
        }
        let rounded = meters >= 100 ? (meters / 50) * 50 : max(10, (meters / 10) * 10)
        return "\(rounded) m"
    }
}
