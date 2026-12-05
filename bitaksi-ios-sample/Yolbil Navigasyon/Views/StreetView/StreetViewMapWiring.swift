//
//  StreetViewMapWiring.swift
//  Yolbil Navigasyon
//
//  Street View oturumunun haritaya baglandigi yer. Android'de bu baglar
//  `mapRuntimeController` uzerinden okunuyor; burada view model'in zaten
//  tuttugu alanlar sozlesmeye baglaniyor.
//

import Foundation
import CoreLocation
import YolbilMobileSDK

extension PhoneMapViewModel: StreetViewMapContext {

    var streetViewMapView: YolbilMapViewProtocol? { mapView }

    var streetViewBlueDotDataSource: YBBlueDotDataSource? { blueDotDataSource }

    /// Kapsama cizgileri altliktan sonra, trafik ve konum isaretlerinden once
    /// cizilmeli. Trafik katmani varsa onun altina, yoksa mavi noktanin altina
    /// giriyor; ikisi de yoksa en uste eklenir.
    var streetViewCoverageAnchorLayer: YBLayer? { trafficLayer ?? blueDotLayer }

    var streetViewLocationSource: GPSLocationSource? { locationManager.gpsLocationSource }

    var streetViewCurrentLocation: CLLocation? { locationManager.currentLocation }

    var streetViewIsNavigating: Bool {
        navigationState == .navigating || SharedNavigationState.shared.isNavigating
    }

    var streetViewMapService: MapService { mapService }
}
