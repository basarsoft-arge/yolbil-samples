import Foundation
import UIKit
import YolbilMobileSDK

enum MeasureMode {
    case none
    case distance
    case area
}

class MapMeasurementController {
    static let shared = MapMeasurementController()
    
    private var measureDataSource: YBLocalVectorDataSource?
    private var measureLayer: YBVectorLayer?
    private var measureTool: YBMapMeasureTool?
    
    // UI state updates can be sent via callback
    var onUpdateUI: ((MeasurementSummary?) -> Void)?
    
    private init() {}
    
    func activate(mapView: YolbilMapViewProtocol?, mode: MeasureMode) {
        guard let mapView = mapView else { return }
        
        if mode == .none {
            deactivate(mapView: mapView)
            return
        }
        
        if measureDataSource == nil {
            if let proj = mapView.getOptions()?.getBaseProjection(),
               let ds = YBLocalVectorDataSource(projection: proj) {
                measureDataSource = ds
            }
        }
        
        if measureLayer == nil, let ds = measureDataSource {
            if let layer = YBVectorLayer(dataSource: ds) {
                measureLayer = layer
            }
        }
        
        if let layer = measureLayer {
            mapView.getLayers()?.add(layer)
        }
        
        if measureTool == nil, let ds = measureDataSource, let proj = mapView.getOptions()?.getBaseProjection() {
            if let tool = YBMapMeasureTool(dataSource: ds, projection: proj) {
                // Ölçüm görselleri SDK varsayılanlarından geliyor (Yol Bil V2 tasarımı).
                measureTool = tool
            }
        }
        
        guard let tool = measureTool else { return }
        
        switch mode {
        case .distance:
            tool.startMeasurement(.MEASURE_DISTANCE)
        case .area:
            tool.startMeasurement(.MEASURE_AREA)
        case .none:
            break
        }
        
        updateUI(mode: mode)
    }
    
    func deactivate(mapView: YolbilMapViewProtocol?) {
        if let tool = measureTool {
            // Note: clearMeasurement / finishMeasurement are typically available or stopMeasurement
            // If they aren't, creating a new tool is sufficient when we clear the data source.
            if tool.responds(to: #selector(YBMapMeasureTool.clearMeasurement)) {
                tool.perform(#selector(YBMapMeasureTool.clearMeasurement))
            }
            if tool.responds(to: #selector(YBMapMeasureTool.finishMeasurement)) {
                tool.perform(#selector(YBMapMeasureTool.finishMeasurement))
            }
        }
        
        measureDataSource?.clear()
        
        if let layer = measureLayer {
            mapView?.getLayers()?.remove(layer)
        }
        
        measureTool = nil
        measureLayer = nil
        measureDataSource = nil
        
        onUpdateUI?(nil)
    }
    
    func handleMapClick(clickInfo: YBMapClickInfo, mode: MeasureMode, mapView: YolbilMapViewProtocol) {
        guard let tool = measureTool else { return }
        
        if mode == .area && tool.isPolygonClosed() {
            updateUI(mode: mode)
            return
        }
        
        if mode == .area && !tool.isPolygonClosed() && tool.getPointCount() >= 3 {
            let points = tool.getPoints()
            if let points = points, points.size() > 0, let first = points.get(0) {
                let firstScreen = mapView.map(toScreen: first)
                let clickScreen = mapView.map(toScreen: clickInfo.getClickPos())
                
                let scale = UIScreen.main.scale
                let strictThresholdPx: Float = Float(64.0 * scale)
                
                guard let fScreen = firstScreen, let cScreen = clickScreen else { return }
                
                let dx: Float = Float(fScreen.getX() - cScreen.getX())
                let dy: Float = Float(fScreen.getY() - cScreen.getY())
                var isClosingIntent = (dx * dx + dy * dy) <= (strictThresholdPx * strictThresholdPx)
                
                if !isClosingIntent && tool.getPointCount() >= 3 {
                    let lastIdx = Int32(points.size()) - 1
                    let prevLast = points.get(lastIdx)
                    if let prevLast = prevLast, let prevLastScreen = mapView.map(toScreen: prevLast) {
                        let crossingThresholdPx: Float = Float(24.0 * scale)
                        if isSegmentCrossingStartPoint(
                            targetPx: cScreen.getX(), targetPy: cScreen.getY(),
                            segmentStartX: fScreen.getX(), segmentStartY: fScreen.getY(),
                            segmentEndX: prevLastScreen.getX(), segmentEndY: prevLastScreen.getY(),
                            thresholdPx: crossingThresholdPx) {
                            isClosingIntent = true
                        }
                    }
                }
                
                if isClosingIntent {
                    tool.closePolygon()
                    updateUI(mode: mode)
                    return
                }
            }
        }
        
        tool.addPoint(clickInfo.getClickPos())
        updateUI(mode: mode)
    }
    
    func undoLastPoint(mode: MeasureMode) {
        guard let tool = measureTool else { return }
        if tool.responds(to: #selector(YBMapMeasureTool.undoLastPoint)) {
            tool.perform(#selector(YBMapMeasureTool.undoLastPoint))
            updateUI(mode: mode)
        }
    }
    
    private func updateUI(mode: MeasureMode) {
        guard let tool = measureTool else {
            onUpdateUI?(nil)
            return
        }

        let pointCount = tool.getPointCount()

        switch mode {
        case .distance:
            onUpdateUI?(MeasurementSummary(
                title: String(localized: "Mesafe Ölçüm Detayı", bundle: LanguageChangeHelper.bundle),
                primaryLabel: String(localized: "Toplam Mesafe", bundle: LanguageChangeHelper.bundle),
                primaryValue: tool.getFormattedTotalDistance() ?? "0m",
                secondaryLabel: String(localized: "Nokta Sayısı", bundle: LanguageChangeHelper.bundle),
                secondaryValue: "\(pointCount)"))
        case .area:
            // Alan ve çevre ancak poligon kapandığında anlamlı.
            let closed = tool.isPolygonClosed()
            onUpdateUI?(MeasurementSummary(
                title: String(localized: "Alan Ölçüm Detayı", bundle: LanguageChangeHelper.bundle),
                primaryLabel: String(localized: "Alan", bundle: LanguageChangeHelper.bundle),
                primaryValue: closed ? (tool.getFormattedArea() ?? "—") : "—",
                secondaryLabel: String(localized: "Çevre", bundle: LanguageChangeHelper.bundle),
                secondaryValue: closed ? (tool.getFormattedPerimeter() ?? "—") : "—"))
        case .none:
            onUpdateUI?(nil)
        }
    }

    private func isSegmentCrossingStartPoint(targetPx: Float, targetPy: Float,
                                             segmentStartX: Float, segmentStartY: Float,
                                             segmentEndX: Float, segmentEndY: Float,
                                             thresholdPx: Float) -> Bool {
        let dx = segmentEndX - segmentStartX
        let dy = segmentEndY - segmentStartY
        
        if dx == 0 && dy == 0 {
            let distX = targetPx - segmentStartX
            let distY = targetPy - segmentStartY
            return sqrt(distX * distX + distY * distY) <= thresholdPx
        }
        
        let t = ((targetPx - segmentStartX) * dx + (targetPy - segmentStartY) * dy) / (dx * dx + dy * dy)
        let closestX: Float
        let closestY: Float
        
        if t < 0 {
            closestX = segmentStartX
            closestY = segmentStartY
        } else if t > 1 {
            closestX = segmentEndX
            closestY = segmentEndY
        } else {
            closestX = segmentStartX + t * dx
            closestY = segmentStartY + t * dy
        }
        
        let distX = targetPx - closestX
        let distY = targetPy - closestY
        return sqrt(distX * distX + distY * distY) <= thresholdPx
    }
}

struct MeasurementSummary: Equatable {
    let title: String
    let primaryLabel: String
    let primaryValue: String
    let secondaryLabel: String
    let secondaryValue: String
}
