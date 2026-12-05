//
//  PoiServiceProvider.swift
//  Yolbil Navigasyon
//

import Foundation
import YolbilMobileSDK

/// SDK POI servisini POI ve eczane aramalari icin ortak tutar.
/// YBYolbilOnlinePoiService cache'i kendi icinde tuttugu icin her istekte
/// yeniden yaratilmamali; aksi halde cache hicbir zaman isabet etmez ve her
/// arama yeni bir native nesne ayirir.
enum PoiServiceProvider {
    private static let cacheTtlSeconds: Int32 = 300

    static let shared: YBYolbilOnlinePoiService? = {
        let service = YBYolbilOnlinePoiService(
            accId: Constants.API.accountId,
            appCode: Constants.API.appCode
        )
        service?.setCacheEnabled(true)
        service?.setCacheTtlSeconds(cacheTtlSeconds)
        return service
    }()
}
