//
//  AddressInfo.swift
//  Yolbil Navigasyon
//
//  Address info model matching Android reference implementation
//

import Foundation

/// Address info model from autosuggestion API
/// Matches Android DTOAddressInfo structure
struct AddressInfo: Codable {
    var adres: String = ""           // Full address
    var tip: String = ""             // Type: Province, District, P, Y, Neighbor, Town
    var poiadi: String = ""          // POI name
    var csb: String = ""             // CSB (cadde sokak bulvar)
    var mahalle: String = ""         // Neighborhood
    var ilce: String = ""            // District
    var il: String = ""              // Province
    var boylam: Double = 0.0         // Longitude
    var enlem: Double = 0.0          // Latitude
    var ilId: Int = 0                // Province ID
    var ilceId: Int = 0              // District ID
    var mahId: Int = 0               // Neighborhood ID
    var csId: Int = 0                // CSB ID
    var uavt: Int = 0                // UAVT code
    var mesafe: Int = 0              // Distance in meters
    var poiid: Int = 0               // POI ID
    var csbEskiadi: String = ""      // Old CSB name
    var buildingID: Int = 0          // Building ID
    var buildingNO: String = ""      // Building number
    
    /// Check if this address has valid coordinates
    var hasValidCoordinates: Bool {
        return enlem != 0.0 && boylam != 0.0
    }
}

/// Converter for raw API response to AddressInfo
enum AddressInfoConverter {
    
    /// Type priority map for sorting (lower value = higher priority)
    /// Matches Android reference: Province > District > P > Y > Neighbor > Town
    static let typePriorityMap: [String: Int] = [
        "Province": 0,
        "District": 1,
        "P": 2,
        "Y": 3,
        "Neighbor": 4,
        "Town": 5
    ]
    
    /// Convert raw API response to AddressInfo list
    /// API returns: [[adres, tip, poiadi, csb, mahalle, ilce, il, boylam, enlem, il_id, ilce_id, mah_id, cs_id, uavt, mesafe, poiid, csb_eskiadi, buildingID, buildingNO], ...]
    static func fromRawData(_ rawData: [[Any]]) -> [AddressInfo] {
        var addressInfoList: [AddressInfo] = []
        
        for item in rawData {
            guard item.count >= 19 else { continue }
            
            var info = AddressInfo()
            info.adres = (item[0] as? String) ?? ""
            info.tip = (item[1] as? String) ?? ""
            info.poiadi = (item[2] as? String) ?? ""
            info.csb = (item[3] as? String) ?? ""
            info.mahalle = (item[4] as? String) ?? ""
            info.ilce = (item[5] as? String) ?? ""
            info.il = (item[6] as? String) ?? ""
            info.boylam = parseDouble(item[7])
            info.enlem = parseDouble(item[8])
            info.ilId = parseInt(item[9])
            info.ilceId = parseInt(item[10])
            info.mahId = parseInt(item[11])
            info.csId = parseInt(item[12])
            info.uavt = parseInt(item[13])
            info.mesafe = parseInt(item[14])
            info.poiid = parseInt(item[15])
            info.csbEskiadi = (item[16] as? String) ?? ""
            info.buildingID = parseInt(item[17])
            info.buildingNO = (item[18] as? String) ?? ""
            
            addressInfoList.append(info)
        }
        
        // Sort by type priority, then by distance (matching Android reference)
        return addressInfoList.sorted { (a, b) in
            let priorityA = typePriorityMap[a.tip] ?? Int.max
            let priorityB = typePriorityMap[b.tip] ?? Int.max
            
            if priorityA != priorityB {
                return priorityA < priorityB
            }
            
            return a.mesafe < b.mesafe
        }
    }
    
    private static func parseDouble(_ value: Any) -> Double {
        if let doubleValue = value as? Double {
            return doubleValue
        } else if let intValue = value as? Int {
            return Double(intValue)
        } else if let stringValue = value as? String, let parsed = Double(stringValue) {
            return parsed
        }
        return 0.0
    }
    
    private static func parseInt(_ value: Any) -> Int {
        if let intValue = value as? Int {
            return intValue
        } else if let doubleValue = value as? Double {
            return Int(doubleValue)
        } else if let stringValue = value as? String, let parsed = Int(stringValue) {
            return parsed
        }
        return 0
    }
}

// MARK: - SearchResult Extension
extension AddressInfo {
    
    /// Build display title matching Android reference:
    /// Title priority: poiadi -> adres -> mahalle + csb -> "Adres"
    var displayTitle: String {
        if !poiadi.isEmpty {
            return poiadi
        }
        if !adres.isEmpty {
            return adres
        }
        let combined = [mahalle, csb]
            .map { $0.trimmingCharacters(in: .whitespaces) }
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        if !combined.isEmpty {
            return combined
        }
        return "Adres"
    }
    
    /// Build subtitle matching Android reference:
    /// Format: mahalle, csb no, ilce, il
    var displaySubtitle: String {
        var parts: [String] = []
        
        if !mahalle.trimmingCharacters(in: .whitespaces).isEmpty {
            parts.append(mahalle.trimmingCharacters(in: .whitespaces))
        }
        
        // Add street/avenue (csb) and building number after mahalle
        var streetPart = ""
        if !csb.trimmingCharacters(in: .whitespaces).isEmpty {
            streetPart = csb.trimmingCharacters(in: .whitespaces)
        }
        if !buildingNO.trimmingCharacters(in: .whitespaces).isEmpty {
            if !streetPart.isEmpty {
                streetPart += " No: " + buildingNO.trimmingCharacters(in: .whitespaces)
            } else {
                streetPart = "No: " + buildingNO.trimmingCharacters(in: .whitespaces)
            }
        }
        if !streetPart.isEmpty {
            parts.append(streetPart)
        }
        
        if !ilce.trimmingCharacters(in: .whitespaces).isEmpty {
            parts.append(ilce.trimmingCharacters(in: .whitespaces))
        }
        if !il.trimmingCharacters(in: .whitespaces).isEmpty {
            parts.append(il.trimmingCharacters(in: .whitespaces))
        }
        
        var subtitle = parts.joined(separator: ", ")
        
        // If no coordinates, add warning
        if !hasValidCoordinates {
            if !subtitle.isEmpty {
                subtitle += " • "
            }
            subtitle += "Konum yok"
        }
        
        return subtitle.isEmpty ? " " : subtitle
    }
    
    /// Localized type name for display
    var localizedTypeName: String {
        switch tip {
        case "Province": return "İl"
        case "District": return "İlçe"
        case "P": return "Nokta"
        case "Y": return "Yol"
        case "Neighbor": return "Mahalle"
        case "Town": return "Köy/Belde"
        default: return tip
        }
    }
}


