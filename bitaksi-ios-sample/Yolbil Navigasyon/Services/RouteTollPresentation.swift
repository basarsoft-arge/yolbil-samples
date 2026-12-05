import Foundation
import UIKit
import ObjectiveC
import YolbilMobileSDK

/// A bundle owns its listener and immutable popup data across preview/guidance handoffs.
/// Requires the SDK's NavigationToll and RouteTimePopupStyleProvider iOS bindings.
final class RouteTollPresentation {
    private static var associationKey: UInt8 = 0
    private weak var bundle: YBYolbilNavigationBundle?
    private var listener: RouteTollResultsListener?
    private var provider: TollRoutePopupStyleProvider?
    private weak var markerMap: YolbilMapViewProtocol?
    private var markerLayer: YBVectorLayer?
    private var markerCoordinates: [TollGateCoordinate] = []

    private struct TollGateCoordinate: Hashable {
        let longitude: Double
        let latitude: Double
        let isExit: Bool
    }
    private var onSelectedPriceChanged: ((String) -> Void)?
    private(set) var selectedPriceText = ""

    static func configure(_ builder: YBYolbilNavigationBundleBuilder?, routeType: RouteType) {
        builder?.setRouteTimePopupsEnabled(false)
        // Gişe eşleme Yerli Navigasyon gateway'inin token isteyen servisidir; servicesopt V2'de yok.
        if Constants.API.gatewayTokenFeaturesEnabled {
            builder?.setTollMatchingEnabled(routeType != .pedestrian)
            builder?.setTollVehicleClass(routeType == .truck ? 3 : 1)
            builder?.setTollPriceEstimated(routeType == .truck)
        }
    }

    @discardableResult
    static func install(on bundle: YBYolbilNavigationBundle,
                        onSelectedPriceChanged: ((String) -> Void)? = nil) -> RouteTollPresentation {
        if let current = objc_getAssociatedObject(bundle, &associationKey) as? RouteTollPresentation {
            return current
        }
        let presentation = RouteTollPresentation()
        presentation.bundle = bundle
        presentation.onSelectedPriceChanged = onSelectedPriceChanged
        objc_setAssociatedObject(bundle, &associationKey, presentation, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
        presentation.provider = TollRoutePopupStyleProvider(prices: [])
        bundle.setRouteTimePopupStyleProvider(presentation.provider)
        presentation.listener = RouteTollResultsListener { [weak presentation] in
            DispatchQueue.main.async { presentation?.refresh() }
        }
        bundle.setTollListener(presentation.listener)
        DispatchQueue.main.async { [weak presentation] in presentation?.refresh() }
        return presentation
    }

    static func attach(_ bundle: YBYolbilNavigationBundle, to map: YolbilMapViewProtocol?) {
        let presentation = install(on: bundle)
        if presentation.markerMap !== map {
            presentation.clearMarkers()
            presentation.markerMap = map
        }
        if let phone = map as? YBMapView {
            bundle.setRouteTimePopupRenderer(phone.getMapRenderer())
        } else if let car = map as? YBCarPlayMapView {
            bundle.setRouteTimePopupRenderer(car.getMapRenderer())
        }
        presentation.refresh()
    }

    func refresh() {
        dispatchPrecondition(condition: .onQueue(.main))
        guard let bundle, let snapshot = bundle.getTollSnapshot() else { return }
        let count = Int(snapshot.getRouteCount())
        let prices = (0..<count).map { index -> String? in
            guard snapshot.getRouteState(Int32(index)) == "priced",
                  let result = snapshot.getResult(Int32(index)), result.hasTotalPrice() else { return nil }
            let amount = result.getTotalPrice()
            guard amount.isFinite, amount >= 0 else { return nil }
            let formatter = NumberFormatter()
            formatter.numberStyle = .decimal
            formatter.maximumFractionDigits = 2
            guard let text = formatter.string(from: NSNumber(value: amount)) else { return nil }
            return "\(snapshot.isPriceEstimated() ? "≈ " : "")\(text) TL"
        }
        // Provider callbacks can run on SDK workers; never mutate their data in place.
        provider = TollRoutePopupStyleProvider(prices: prices)
        bundle.setRouteTimePopupStyleProvider(provider)
        let selected = Int(snapshot.getSelectedIndex())
        selectedPriceText = prices.indices.contains(selected) ? (prices[selected] ?? "") : ""
        onSelectedPriceChanged?(selectedPriceText)
        renderGates(snapshot)
    }

    private func renderGates(_ snapshot: YBNavigationTollSnapshot) {
        guard let map = markerMap else { return }
        let index = snapshot.getSelectedIndex()
        var coordinates: [TollGateCoordinate] = []
        var seen = Set<TollGateCoordinate>()
        if index >= 0, index < snapshot.getRouteCount(), let result = snapshot.getResult(index) {
            for i in 0..<Int(result.getGateCount()) {
                guard let gate = result.getGate(Int32(i)) else { continue }
                let point = TollGateCoordinate(longitude: gate.getLongitude(), latitude: gate.getLatitude(), isExit: gate.getSeqnr() == 1)
                guard point.longitude.isFinite, point.latitude.isFinite,
                      abs(point.longitude) <= 180, abs(point.latitude) <= 90 else { continue }
                if seen.insert(point).inserted { coordinates.append(point) }
            }
        }
        guard coordinates != markerCoordinates else { return }
        clearMarkers()
        guard !coordinates.isEmpty, let projection = YBEPSG4326(),
              let source = YBLocalVectorDataSource(projection: projection),
              let entryStyle = makeGateStyle(isExit: false),
              let exitStyle = makeGateStyle(isExit: true),
              let layer = YBVectorLayer(dataSource: source) else { return }
        for point in coordinates {
            source.add(YBMarker(pos: YBMapPos(x: point.longitude, y: point.latitude),
                                style: point.isExit ? exitStyle : entryStyle))
        }
        layer.setVisibleZoom(YBMapRange(min: 8, max: Float.greatestFiniteMagnitude))
        map.getLayers()?.add(layer)
        markerLayer = layer
        markerCoordinates = coordinates
    }

    private func makeGateStyle(isExit: Bool) -> YBMarkerStyle? {
        guard let bitmap = YBBitmapUtils.createBitmap(from: TollMarkerIcon.createMarkerIcon(isExit: isExit)),
              let builder = YBMarkerStyleBuilder() else { return nil }
        builder.setBitmap(bitmap)
        builder.setSize(20)
        builder.setScaleWithDPI(true)
        builder.setHideIfOverlapped(true)
        builder.setCausesOverlap(false)
        builder.setPlacementPriority(20)
        return builder.buildStyle()
    }

    private func clearMarkers() {
        if let layer = markerLayer { _ = markerMap?.getLayers()?.remove(layer) }
        markerLayer = nil
        markerCoordinates = []
    }

    deinit {
        // Native callbacks retain no presentation; detach the app-owned layer
        // on main even if the bundle wrapper is released by a worker.
        let layer = markerLayer
        let map = markerMap
        if let layer, let map {
            DispatchQueue.main.async { _ = map.getLayers()?.remove(layer) }
        }
    }
}

final class RouteTollResultsListener: YBNavigationTollListener {
    private var changed: () -> Void = {}

    // SWIG's init() dynamically calls init(cptr:swigOwnCObject:). Keeping
    // all properties defaulted and using convenience init inherits both.
    convenience init?(changed: @escaping () -> Void) {
        self.init()
        self.changed = changed
    }

    override func onTollResultsChanged() { changed() }
}

final class TollRoutePopupStyleProvider: YBRouteTimePopupStyleProvider {
    private var prices: [String?] = []

    // Do not introduce a designated initializer: the SDK needs its native
    // pointer initializer to remain inherited during director construction.
    convenience init?(prices: [String?]) {
        self.init()
        self.prices = prices
    }

    override func onCreateStyle(_ routeIndex: Int32, durationSeconds: Double,
                                distanceMeters: Double, selected: Bool, recommended: Bool,
                                savingsSeconds: Double, dpToPX: Float) -> YBMarkerStyle! {
        let minutes = max(1, Int((durationSeconds / 60).rounded()))
        let formatter = DateComponentsFormatter()
        formatter.allowedUnits = minutes >= 60 ? [.hour, .minute] : [.minute]
        formatter.unitsStyle = .abbreviated
        let time = formatter.string(from: TimeInterval(minutes * 60)) ?? "\(minutes) min"
        let index = Int(routeIndex)
        let price = prices.indices.contains(index) ? prices[index] : nil
        let lines = [Optional(time), price].compactMap { $0 }
        let density = CGFloat(max(dpToPX, 0.1))
        let font = UIFont.systemFont(ofSize: 10 * density)
        let attributes: [NSAttributedString.Key: Any] = [
            .font: font,
            .foregroundColor: selected ? UIColor.white : UIColor(red: 30/255, green: 40/255, blue: 55/255, alpha: 1)
        ]
        let width = ceil(lines.map { ($0 as NSString).size(withAttributes: attributes).width }.max()! + 12 * density)
        let bodyHeight = (lines.count > 1 ? 32.0 : 19.0) * density
        let height = ceil(bodyHeight + 4 * density)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = false
        let image = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { _ in
            (selected ? UIColor(red: 7/255, green: 82/255, blue: 217/255, alpha: 1) : UIColor.white).setFill()
            UIBezierPath(roundedRect: CGRect(x: 0, y: 0, width: width, height: bodyHeight), cornerRadius: 5 * density).fill()
            let pointer = UIBezierPath()
            pointer.move(to: CGPoint(x: width / 2 - 3 * density, y: bodyHeight - density))
            pointer.addLine(to: CGPoint(x: width / 2 + 3 * density, y: bodyHeight - density))
            pointer.addLine(to: CGPoint(x: width / 2, y: height))
            pointer.close()
            pointer.fill()
            for (index, text) in lines.enumerated() {
                let size = (text as NSString).size(withAttributes: attributes)
                (text as NSString).draw(at: CGPoint(x: (width - size.width) / 2,
                    y: (9.5 + CGFloat(index) * 13) * density - size.height / 2), withAttributes: attributes)
            }
        }
        guard let bitmap = YBBitmapUtils.createBitmap(from: image), let style = YBMarkerStyleBuilder() else { return nil }
        style.setBitmap(bitmap)
        style.setSize(Float(width))
        style.setScaleWithDPI(false)
        style.setAnchorPointX(0, anchorPointY: -1)
        return style.buildStyle()
    }
}
