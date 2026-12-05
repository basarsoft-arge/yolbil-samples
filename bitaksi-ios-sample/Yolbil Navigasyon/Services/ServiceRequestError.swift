//
//  ServiceRequestError.swift
//  Yolbil Navigasyon
//

import Foundation

enum ServiceRequestError: LocalizedError {
    case invalidURL
    case noData
    case sdkException(String)

    var errorDescription: String? {
        switch self {
        case .invalidURL:
            return String(localized: "Geçersiz servis adresi", bundle: LanguageChangeHelper.bundle)
        case .noData:
            return String(localized: "Sunucudan veri alınamadı", bundle: LanguageChangeHelper.bundle)
        case .sdkException(let message):
            return message
        }
    }
}
