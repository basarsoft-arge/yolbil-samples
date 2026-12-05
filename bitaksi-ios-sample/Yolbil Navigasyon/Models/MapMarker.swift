import Foundation
import YolbilMobileSDK

/// Model for map markers
struct MapMarker: Identifiable, Equatable {
    let id = UUID()
    let coordinate: LocationData
    let title: String?
    let subtitle: String?
    let timestamp: Date
    
    // Equatable conformance
    static func == (lhs: MapMarker, rhs: MapMarker) -> Bool {
        return lhs.id == rhs.id
    }
    
    init(coordinate: LocationData, title: String? = nil, subtitle: String? = nil) {
        self.coordinate = coordinate
        self.title = title
        self.subtitle = subtitle
        self.timestamp = Date()
    }
    
    /// Creates a marker with latitude and longitude
    init(latitude: Double, longitude: Double, title: String? = nil, subtitle: String? = nil) {
        self.coordinate = LocationData(latitude: latitude, longitude: longitude)
        self.title = title
        self.subtitle = subtitle
        self.timestamp = Date()
    }
    
    /// Converts to map coordinates using the given projection
    func mapPosition(with projection: YBProjection) -> YBMapPos? {
        return coordinate.mapPosition(with: projection)
    }
    
    /// Default marker for long press
    static func longPressMarker(at location: LocationData) -> MapMarker {
        return MapMarker(
            coordinate: location,
            title: "İşaretlenen Konum",
            subtitle: "Koordinatlar: \(String(format: "%.4f", location.latitude)), \(String(format: "%.4f", location.longitude))"
        )
    }
}

// MarkerIconType, MarkerStyle, and MarkerColor are defined in Utilities/ModernMarkerIcon.swift
