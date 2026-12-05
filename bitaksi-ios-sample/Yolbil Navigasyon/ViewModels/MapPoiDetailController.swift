import Foundation
import CoreLocation
import YolbilMobileSDK

struct MapPoiDetail {
    var basarId: Int64
    var adi: String?
    var kategori: String?
    var ustKategori: String?
    var lon: Double
    var lat: Double
    var il: String?
    var ilce: String?
    var telefon: String?
    var web: String?
    var email: String?
    var csbm: String?
    var mahalle: String?
    var photoUrls: [String] = []
}

struct MapPoiSelection: Equatable {
    let id: Int64
    let name: String
    let longitude: Double?
    let latitude: Double?
}

struct MapPoiDetailState {
    let selection: MapPoiSelection
    var loading: Bool = true
    var poi: MapPoiDetail?
    var error: Bool = false
}

final class MapPoiDetailController: ObservableObject {
    @Published private(set) var state: MapPoiDetailState?
    private let service: GatewaySearchService
    private var generation = 0

    init(service: GatewaySearchService = GatewaySearchService()) {
        self.service = service
    }

    func show(_ selection: MapPoiSelection) {
        DispatchQueue.main.async { [weak self] in
            self?.load(selection)
        }
    }

    private func load(_ selection: MapPoiSelection) {
        generation += 1
        let current = generation
        state = MapPoiDetailState(selection: selection)
        service.getMapPoiDetail(id: selection.id) { [weak self] result in
            let poi: MapPoiDetail?
            if case .success(let value) = result {
                poi = value
            } else {
                poi = nil
            }
            DispatchQueue.main.async {
                guard let self, current == self.generation else { return }
                self.state = MapPoiDetailState(selection: selection, loading: false, poi: poi, error: poi == nil)
            }
        }
    }

    func retry() {
        if let selection = state?.selection {
            load(selection)
        }
    }

    func dismiss() {
        generation += 1
        state = nil
    }
}

final class MapPoiTileEventListener: YBVectorTileEventListener {
    weak var viewModel: PhoneMapViewModel?
    weak var layer: YBVectorTileLayer?

    override func onVectorTileClicked(_ clickInfo: YBVectorTileClickInfo!) -> Bool {
        guard let clickInfo,
              clickInfo.getClickType() == .CLICK_TYPE_SINGLE,
              clickInfo.getFeatureLayerName() == "icn",
              let viewModel else { return false }
        let isNavigating = viewModel.navigationState == .navigating
        if isNavigating {
            guard !viewModel.isCarMode,
                  !viewModel.streetViewSession.isActive else { return false }
        } else {
            guard viewModel.canSelectDestinationFromMap,
                  viewModel.favoritePickingKind == nil,
                  !viewModel.isAddingStop,
                  !viewModel.streetViewSession.isActive else { return false }
        }

        guard let feature = clickInfo.getFeature(),
              let json = feature.getProperties()?.description(),
              let data = json.data(using: .utf8),
              let properties = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let id = Int64(Self.optString(properties, key: "id")), id > 0 else { return false }

        var position: YBMapPos?
        if let point = feature.getGeometry() as? YBPointGeometry,
           let pos = point.getPos() {
            position = layer?.getDataSource()?.getProjection()?.toWgs84(pos)
        }
        if isNavigating {
            guard let position else { return false }
            viewModel.requestMapPoiStop(
                name: Self.optString(properties, key: "ad"),
                coordinate: CLLocationCoordinate2D(latitude: position.getY(), longitude: position.getX())
            )
            return true
        }

        let selection = MapPoiSelection(
            id: id,
            name: Self.optString(properties, key: "ad"),
            longitude: position?.getX(),
            latitude: position?.getY()
        )
        viewModel.mapPoiDetails.show(selection)
        return true
    }

    private static func optString(_ object: [String: Any], key: String) -> String {
        guard let value = object[key], !(value is NSNull) else { return "" }
        if let string = value as? String { return string }
        if let number = value as? NSNumber {
            if CFGetTypeID(number) == CFBooleanGetTypeID() {
                return number.boolValue ? "true" : "false"
            }
            let type = String(cString: number.objCType)
            if type == "d" || type == "f" {
                let double = number.doubleValue
                if double.rounded() == double, abs(double) >= 1e-3, abs(double) < 1e7 {
                    return String(format: "%.1f", double)
                }
                return "\(double)"
            }
            return number.stringValue
        }
        if JSONSerialization.isValidJSONObject(value),
           let data = try? JSONSerialization.data(withJSONObject: value),
           let string = String(data: data, encoding: .utf8) {
            return string
        }
        return ""
    }
}

enum MapPoiUri {
    static func scheme(_ uri: String) -> String? {
        guard let separator = uri.firstIndex(of: ":") else { return nil }
        return String(uri[..<separator])
    }

    static func host(_ uri: String) -> String? {
        guard let separator = uri.firstIndex(of: ":") else { return nil }
        let rest = uri[uri.index(after: separator)...]
        guard rest.hasPrefix("//") else { return nil }
        let authorityStart = rest.index(rest.startIndex, offsetBy: 2)
        let authorityEnd = rest[authorityStart...].firstIndex { "/\\?#".contains($0) } ?? rest.endIndex
        let authority = rest[authorityStart..<authorityEnd]
        let hostStart = authority.lastIndex(of: "@").map { authority.index(after: $0) } ?? authority.startIndex
        var hostEnd = authority.endIndex
        var index = authority.endIndex
        while index > authority.startIndex {
            index = authority.index(before: index)
            let character = authority[index]
            if character == ":" {
                hostEnd = index
                break
            }
            if !("0"..."9").contains(character) { break }
        }
        let encodedHost = hostEnd >= hostStart ? String(authority[hostStart..<hostEnd]) : ""
        return encodedHost.removingPercentEncoding ?? encodedHost
    }

    static func url(_ uri: String) -> URL? {
        if let url = URL(string: uri) { return url }
        var allowed = CharacterSet.urlQueryAllowed
        allowed.insert(charactersIn: "#%[]")
        return uri.addingPercentEncoding(withAllowedCharacters: allowed).flatMap(URL.init(string:))
    }
}
