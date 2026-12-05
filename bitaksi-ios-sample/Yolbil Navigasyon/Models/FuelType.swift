//
//  FuelType.swift
//  Yolbil Navigasyon
//
//  Fuel types for routing and consumption calculation
//

import Foundation

/// Vehicle fuel types. Raw values match the SDK's `setFuelType`
/// (0 = Dizel, 1 = Benzin, 2 = LPG).
public enum FuelType: Int, CaseIterable, Identifiable {
    case diesel = 0
    case gasoline = 1
    case lpg = 2

    public var id: Int { rawValue }

    public var displayName: String {
        switch self {
        case .diesel: return String(localized: "Dizel", bundle: LanguageChangeHelper.bundle)
        case .gasoline: return String(localized: "Benzin", bundle: LanguageChangeHelper.bundle)
        case .lpg: return "LPG"
        }
    }
}
