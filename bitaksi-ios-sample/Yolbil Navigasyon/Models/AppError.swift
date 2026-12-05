//
//  AppError.swift
//  Yolbil Navigasyon
//

import Foundation

enum AppError: LocalizedError {
    case mapInitializationFailed
    case locationPermissionDenied
    case vectorTileLoadFailed
    case projectionInitializationFailed
    case invalidURL
    case noData
    case parseError
    case routingFailed
    case searchFailed
    case navigationFailed
    
    var errorDescription: String? {
        switch self {
        case .mapInitializationFailed:
            return String(localized: "Harita başlatılamadı", bundle: LanguageChangeHelper.bundle)
        case .locationPermissionDenied:
            return String(localized: "Konum izni reddedildi", bundle: LanguageChangeHelper.bundle)
        case .vectorTileLoadFailed:
            return String(localized: "Vektör harita katmanı yüklenemedi", bundle: LanguageChangeHelper.bundle)
        case .projectionInitializationFailed:
            return String(localized: "Harita projeksiyonu başlatılamadı", bundle: LanguageChangeHelper.bundle)
        case .invalidURL:
            return String(localized: "Geçersiz URL", bundle: LanguageChangeHelper.bundle)
        case .noData:
            return String(localized: "Veri alınamadı", bundle: LanguageChangeHelper.bundle)
        case .parseError:
            return String(localized: "Veri ayrıştırma hatası", bundle: LanguageChangeHelper.bundle)
        case .routingFailed:
            return String(localized: "Rota hesaplanamadı", bundle: LanguageChangeHelper.bundle)
        case .searchFailed:
            return String(localized: "Arama başarısız", bundle: LanguageChangeHelper.bundle)
        case .navigationFailed:
            return String(localized: "Navigasyon başarısız", bundle: LanguageChangeHelper.bundle)
        }
    }
}

