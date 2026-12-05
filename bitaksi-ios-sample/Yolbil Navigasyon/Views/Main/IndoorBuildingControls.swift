import SwiftUI
import Combine
import YolbilMobileSDK

private let indoorMinLongitude = 32.754168
private let indoorMaxLongitude = 32.760874
private let indoorMinLatitude = 39.897957
private let indoorMaxLatitude = 39.904913
private let indoorDetailMinZoom: Float = 17
private let indoorUpdateInterval: TimeInterval = 0.25

private struct IndoorFloor: Identifiable, Equatable {
    let index: Int?
    let label: String

    var id: Int { index ?? Int.min }
}

private let indoorFloors: [IndoorFloor] = [
    IndoorFloor(index: nil, label: "Dis"),
    IndoorFloor(index: -2, label: "B2"),
    IndoorFloor(index: -1, label: "B1"),
    IndoorFloor(index: 0, label: "Z"),
    IndoorFloor(index: 1, label: "1"),
    IndoorFloor(index: 2, label: "2"),
    IndoorFloor(index: 3, label: "3"),
    IndoorFloor(index: 4, label: "4"),
    IndoorFloor(index: 5, label: "5"),
    IndoorFloor(index: 6, label: "6"),
    IndoorFloor(index: 7, label: "7"),
    IndoorFloor(index: 8, label: "8"),
    IndoorFloor(index: 9, label: "9"),
    IndoorFloor(index: 10, label: "10")
]

struct IndoorBuildingControls: View {
    let mapView: YolbilMapViewProtocol
    let mapService: MapService

    @State private var selectedFloor: Int?
    @State private var selectorVisible = false

    private let timer = Timer.publish(every: indoorUpdateInterval, on: .main, in: .common).autoconnect()

    var body: some View {
        Group {
            if selectorVisible {
                ScrollViewReader { proxy in
                    ScrollView(.vertical, showsIndicators: false) {
                        VStack(spacing: 6) {
                            ForEach(indoorFloors) { floor in
                                Button {
                                    selectedFloor = floor.index
                                    mapService.setIndoorFloor(floor.index)
                                } label: {
                                    Text(floor.label)
                                        .font(.system(size: 14, weight: floor.index == selectedFloor ? .semibold : .medium))
                                        .foregroundColor(floor.index == selectedFloor ? .white : .primary)
                                        .frame(width: 46, height: 44)
                                        .background(floor.index == selectedFloor ? Color(.darkGray) : Color.clear)
                                        .clipShape(RoundedRectangle(cornerRadius: 10))
                                }
                                .buttonStyle(.plain)
                                .id(floor.id)
                            }
                        }
                    }
                    .padding(4)
                    .frame(width: 54, height: 176)
                    .background(.regularMaterial)
                    .clipShape(RoundedRectangle(cornerRadius: 14))
                    .shadow(color: .black.opacity(0.15), radius: 8, x: 0, y: 4)
                    .padding(.top, 96)
                    .padding(.leading, 16)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .onChange(of: selectedFloor) { floor in
                        let targetId = floor ?? Int.min
                        withAnimation(.easeInOut(duration: 0.2)) {
                            proxy.scrollTo(targetId, anchor: .center)
                        }
                    }
                }
            }
        }
        .onAppear {
            selectedFloor = nil
            mapService.setIndoorFloor(nil)
            refreshVisibility()
        }
        .onReceive(timer) { _ in
            refreshVisibility()
        }
    }

    private func refreshVisibility() {
        let isNearBuilding = mapView.getZoom() >= indoorDetailMinZoom && isIndoorBuildingVisible()
        if !isNearBuilding, selectorVisible {
            selectedFloor = nil
            mapService.setIndoorFloor(nil)
        }
        selectorVisible = isNearBuilding
    }

    private func isIndoorBuildingVisible() -> Bool {
        let width = mapView.bounds.width
        let height = mapView.bounds.height
        guard width > 0,
              height > 0,
              let projection = mapView.getOptions()?.getBaseProjection() else {
            return false
        }

        let scale = mapView.contentScaleFactor > 0 ? mapView.contentScaleFactor : UIScreen.main.scale
        let corners = [
            YBScreenPos(x: 0, y: 0),
            YBScreenPos(x: Float(width * scale), y: 0),
            YBScreenPos(x: Float(width * scale), y: Float(height * scale)),
            YBScreenPos(x: 0, y: Float(height * scale))
        ]

        let coordinates = corners.compactMap { screenPos -> (lon: Double, lat: Double)? in
            guard let mapPos = mapView.screen(toMap: screenPos),
                  let wgs84Pos = projection.toWgs84(mapPos) else {
                return nil
            }
            return (lon: wgs84Pos.getX(), lat: wgs84Pos.getY())
        }

        guard coordinates.count == corners.count else {
            return false
        }

        let minLongitude = coordinates.map(\.lon).min() ?? 0
        let maxLongitude = coordinates.map(\.lon).max() ?? 0
        let minLatitude = coordinates.map(\.lat).min() ?? 0
        let maxLatitude = coordinates.map(\.lat).max() ?? 0

        return maxLongitude >= indoorMinLongitude &&
            minLongitude <= indoorMaxLongitude &&
            maxLatitude >= indoorMinLatitude &&
            minLatitude <= indoorMaxLatitude
    }
}
