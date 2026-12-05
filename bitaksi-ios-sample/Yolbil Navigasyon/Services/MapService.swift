//
//  MapService.swift
//  Yolbil Navigasyon
//

import Foundation
import UIKit
import YolbilMobileSDK

/// Service responsible for map configuration and layer management
class MapService {
    private let fixedConfiguration: MapConfiguration?
    private var satelliteRasterLayer: YBRasterTileLayer?
    private var baseVectorLayer: YBVectorTileLayer?
    private var offlineVectorTileDataSource: YBYBOfflineStoredDataSource?
    private var indoorOverlayLayer: YBVectorTileLayer?
    private(set) var indoorTileDecoder: YBMBVectorTileDecoder?
    private var baseVectorTileDecoder: YBMBVectorTileDecoder?
    private var baseCompiledStyleSet: YBCompiledStyleSet?
    private var baseVectorLayerMapType: AppMapType?
    /// Android parity: telefon ve araç ekranı ayrı stil paketi kullanır; tema ve
    /// 2D/3D paket değiştirilmeden `selectedTheme` / `mapDimension` parametreleriyle seçilir.
    private(set) var styleTarget: StyleTarget = .phone
    private(set) var mapDimension: String = "3d"
    private var lastAppliedDPI: Float = 0
    var isCarDarkMode = false
    var onBaseVectorLayerChanged: ((YBVectorTileLayer) -> Void)?

   
    private(set) var liveTrafficLayer: YBVectorTileLayer?
    var onTrafficLayerChanged: ((YBVectorTileLayer?) -> Void)?

    /// Trafik stilinin son `routeStarted` değeri; katman yeniden kurulurken korunur.
    private var liveTrafficRouteStarted = false
    
    private static var cachedBlueDotBitmap: YBBitmap?
    private static var cachedBlueDotAssetBitmaps: [String: YBBitmap] = [:]
    private static let blueDotBitmapLock = NSLock()

    enum BlueDotVariant {
        case walk
        case car
        case truck

        var assetName: String {
            switch self {
            case .walk: return "blue_dot_walk"
            case .car: return "blue_dot_car"
            case .truck: return "blue_dot_truck"
            }
        }
    }

    enum StyleTarget {
        case phone
        case carPlay

        var styleAssetName: String {
            switch self {
            case .phone: "bluegray_mobil.zip"
            case .carPlay: "bluegray_aa.zip"
            }
        }
    }

    enum BlueDotPresentation {
        case phone
        case carPlay

        var markerSize: Float {
            switch self {
            case .phone: Constants.Map.blueDotSize
            case .carPlay: Constants.Map.carPlayBlueDotSize
            }
        }

        var animationDuration: Float {
            1.0
        }
    }
    private static let indoorMbtilesAssetName = "ououRcPNsf.mbtiles"
    private static let indoorStyleAssetName = "inavistyle.zip"
    private static let satelliteHiddenRendererLayers = [
        "background", "building",  "su_alani", "dunya_su", "arazi_kullanimi",
        "dunya_buzul", "dunya_arazi_ortusu", "yerlesik_alan", "dunya_yerlesik_alan",
        "ulke_sinir", "dunya_ulke_alan"
    ]
    
    private var configuration: MapConfiguration {
        fixedConfiguration ?? .default
    }

    var currentBaseVectorLayer: YBVectorTileLayer? {
        baseVectorLayer
    }

    init(configuration: MapConfiguration? = nil) {
        self.fixedConfiguration = configuration
    }
    
    /// Creates and configures a map view with default settings
    /// CarPlay ekranı için harita view'ı üretir.
    func createCarPlayMapView(screen: UIScreen?) throws -> YBCarPlayMapView {
        guard let mapView = YBCarPlayMapView(frame: .zero, screen: screen) else {
            throw AppError.mapInitializationFailed
        }
        styleTarget = .carPlay
        // CarPlay ekranının kendi ölçeğini kullan.
        configureMapView(mapView, screenScale: screen?.scale ?? UIScreen.main.scale)
        return mapView
    }

    func createMapView() throws -> YBMapView {
        guard let mapView = YBMapView() else {
            throw AppError.mapInitializationFailed
        }
        
        styleTarget = .phone
        configureMapView(mapView, screenScale: UIScreen.main.scale)
        return mapView
    }
    
    /// Configures the map view with base projection and layers
    private func configureMapView(_ mapView: YolbilMapViewProtocol, screenScale: CGFloat) {
        guard let projection = YBEPSG4326() else {
            print("Failed to create EPSG4326 projection")
            return
        }
        
        // Configure map options
        let options = mapView.getOptions()
        options?.setBaseProjection(projection)
        // Android phone and Auto (24 Sep): 50...90 degrees.
        options?.setTiltRange(YBMapRange(min: 50, max: 90))
        options?.setLocationFollowAnchorRatio(YBScreenPos(x: 0.5, y: 0.60))
        options?.setDrawDistance(6.0) // Android: options.drawDistance = 6f
        applyDPI(to: mapView, screenScale: screenScale)
        options?.setZoom(YBMapRange(min: Constants.Map.minZoomLevel, max: Constants.Map.maxZoomLevel))
        // Enable user input and gestures for the map
        options?.setUserInput(true)  // Critical: enables touch input for panning
        options?.setKineticPan(true) // Enables smooth kinetic panning
        // Note: Default panning mode is FREE, no need to set explicitly
        
        // Enable UIKit-level user interaction
        mapView.isUserInteractionEnabled = true
        
        mapView.setTilt(Constants.Map.defaultTilt, durationSeconds: 0)
        
        reloadMapTypeLayers(
            to: mapView,
            theme: getSystemTheme(),
            mapType: currentMapType
        )
    }
    
    /// Harita yoğunluğunu ekranın kendi ölçeğinden ayarlar.
    func applyDPI(to mapView: YolbilMapViewProtocol, screenScale: CGFloat) {
        let scale = screenScale > 0 ? screenScale : 1.0
        let dpi = Float(scale) * 160.0
        guard abs(dpi - lastAppliedDPI) > 0.5 else { return }
        lastAppliedDPI = dpi
        mapView.getOptions()?.setDPI(dpi)
        print("MapService: DPI=\(dpi) (scale=\(scale), target=\(styleTarget))")
    }

    /// Creates a satellite raster tile layer used as the base for satellite map type.
    private func getSatelliteTileLayer() -> YBRasterTileLayer? {
        guard let httpTileDataSource = YBHTTPTileDataSource(
            minZoom: 0,
            maxZoom: 20,
            baseURL: Constants.API.satelliteTileURL
        ) else {
            print("MapService: Uydu tile data source oluşturulamadı")
            return nil
        }
        
        return YBRasterTileLayer(dataSource: httpTileDataSource)
    }
    
    /// Creates a vector tile layer with the specified theme
    func getVectorTileLayer(theme: String = "light", mapType: AppMapType = .standard) -> YBVectorTileLayer? {
        YBLog.setEnabled(true)
        YBLog.setShowRouteHttp(false)
        YBLog.setShowInfo(true)

        // Stil dosyasını yükle (Android: telefon/araç ekranı için tek paket)
        let styleFileName = styleTarget.styleAssetName
        
        // Asset'i yükle
        guard let styleAsset = YBAssetUtils.loadAsset(styleFileName) else {
            print("MapService: Stil dosyası bulunamadı: \(styleFileName)")
            return nil
        }
        
        // Android parity (VectorTileStyleRepository): Türkiye basarmaptiles ve dünya
        // tile'ları yn-test'ten gateway token'ı ile alınıp tek kaynakta birleştirilir.
        // Yeni stil paketleri bu şemanın katman adlarına (yolagi, yerlesik_alan, ...) göre yazıldı.
        let tokenManager = GatewayAuthConfigurator.configure()
        guard let httpTileDataSource = YBHTTPTileDataSource(
            minZoom: Constants.API.basarMapTilesMinZoom,
            maxZoom: Constants.API.basarMapTilesMaxZoom,
            baseURL: Constants.API.basarMapTilesURL
        ), let worldTileDataSource = YBHTTPTileDataSource(
            minZoom: Constants.API.worldMapTilesMinZoom,
            maxZoom: Constants.API.worldMapTilesMaxZoom,
            baseURL: Constants.API.worldMapTilesURL
        ) else {
            print("MapService: HTTP tile data source oluşturulamadı")
            return nil
        }
        if let tokenManager {
            httpTileDataSource.setTokenManager(tokenManager)
            worldTileDataSource.setTokenManager(tokenManager)
        }

        let subdomains = YBStringVector()
        configuration.subdomains.forEach { subdomains?.add($0) }
        if let subdomains {
            httpTileDataSource.setSubdomains(subdomains)
        }

        guard let mergedTileDataSource = YBMergedMBVTTileDataSource(
            dataSource1: worldTileDataSource,
            dataSource2: httpTileDataSource
        ) else {
            print("MapService: Birleşik tile data source oluşturulamadı")
            return nil
        }
        
        // Android Dev ile aynı şekilde haritada kullanılan PBF kaynağını kalıcı
        // SQLite cache üzerinden geçir. Rota yokken road-snap yalnız bu cache'te
        // bulunan tile'ları okur; ayrıca bir tile isteği başlatmaz.
        let vectorTileDataSource: YBTileDataSource
        if let offlineDataSource = makeOfflineVectorTileDataSource(wrapping: mergedTileDataSource) {
            vectorTileDataSource = offlineDataSource
            offlineVectorTileDataSource = offlineDataSource
        } else {
            // Cache oluşturulamazsa mevcut harita davranışını bozma.
            vectorTileDataSource = mergedTileDataSource
            offlineVectorTileDataSource = nil
        }

        // Asset package oluştur
        guard let assetPackage = YBZippedAssetPackage(zip: styleAsset) else {
            print("MapService: Asset package oluşturulamadı")
            return nil
        }
        
        // Compiled style set oluştur
        guard let compiledStyleSet = YBCompiledStyleSet(
            assetPackage: assetPackage,
            styleName: "transport_style"
        ) else {
            print("MapService: Compiled style set oluşturulamadı")
            return nil
        }
        
        // Tile decoder oluştur
        guard let tileDecoder = YBMBVectorTileDecoder(compiledStyleSet: compiledStyleSet) else {
            print("MapService: Tile decoder oluşturulamadı")
            return nil
        }
        // Navigasyon paketi alt geçitte bu stil setini karanlık olanla değiştiriyor;
        // geri yükleyebilmek için orijinalini sakla.
        baseCompiledStyleSet = compiledStyleSet
        
        tileDecoder.setStyleParameter("selectedTheme", value: theme)
        tileDecoder.setStyleParameter("mapDimension", value: mapDimension)
        applyPoiFilters(to: tileDecoder)
        
        // VectorTileLayer oluştur
        guard let vectorTileLayer = YBVectorTileLayer(
            dataSource: vectorTileDataSource,
            decoder: tileDecoder
        ) else {
            print("MapService: Vektör katmanı oluşturulamadı")
            return nil
        }
        
        applyMapTypeAppearance(to: vectorTileLayer, mapType: mapType)
        
        return vectorTileLayer
    }

    private func makeOfflineVectorTileDataSource(
        wrapping onlineDataSource: YBTileDataSource
    ) -> YBYBOfflineStoredDataSource? {
        let fileManager = FileManager.default
        guard let applicationSupportDirectory = fileManager.urls(
            for: .applicationSupportDirectory,
            in: .userDomainMask
        ).first else {
            print("MapService: Application Support dizini bulunamadı")
            return nil
        }

        let cacheDirectory = applicationSupportDirectory
            .appendingPathComponent("YolbilVectorTiles", isDirectory: true)
        do {
            try fileManager.createDirectory(
                at: cacheDirectory,
                withIntermediateDirectories: true
            )
        } catch {
            print("MapService: Vector tile cache dizini oluşturulamadı: \(error)")
            return nil
        }

        // Şema değişti: eski VectorMap tile'larıyla karışmaması için yeni cache
        // dosyası (Android: vectortile_combined_v1.cachetile.db).
        let databasePath = cacheDirectory
            .appendingPathComponent("vectortile_combined_v1.cachetile.db")
            .path
        guard let offlineDataSource = YBYBOfflineStoredDataSource(
            dataSource: onlineDataSource,
            databasePath: databasePath
        ) else {
            print("MapService: Offline vector tile data source oluşturulamadı")
            return nil
        }

        offlineDataSource.setCacheOnlyMode(false)
        offlineDataSource.setCapacity(256 * 1024 * 1024)
        print("MapService: Vector tile cache hazır open=\(offlineDataSource.isOpen()) path=\(databasePath)")
        return offlineDataSource
    }

    private func createIndoorOverlayLayer(theme: String) -> YBVectorTileLayer? {
        guard let styleAsset = YBAssetUtils.loadAsset(Self.indoorStyleAssetName) else {
            print("MapService: Indoor stil dosyası bulunamadı")
            return nil
        }
        guard let assetPackage = YBZippedAssetPackage(zip: styleAsset) else {
            print("MapService: Indoor asset package oluşturulamadı")
            return nil
        }
        guard let compiledStyleSet = YBCompiledStyleSet(assetPackage: assetPackage, styleName: "inavistyle") else {
            print("MapService: Indoor compiled style set oluşturulamadı")
            return nil
        }
        guard let decoder = YBMBVectorTileDecoder(compiledStyleSet: compiledStyleSet) else {
            print("MapService: Indoor tile decoder oluşturulamadı")
            return nil
        }

        guard let mbtilesPath = YBAssetUtils.calculateResourcePath(Self.indoorMbtilesAssetName),
              !mbtilesPath.isEmpty else {
            print("MapService: Indoor MBTiles dosya yolu hesaplanamadı")
            return nil
        }
        guard let dataSource = YBMBTilesTileDataSource(path: mbtilesPath) else {
            print("MapService: Indoor MBTiles data source oluşturulamadı")
            return nil
        }

        decoder.setStyleParameter("selectedTheme", value: theme)
        decoder.setStyleParameter("floorIndex", value: "0")
        decoder.setStyleParameter("buildingDisplay", value: "outdoor")
        decoder.setStyleParameter("emergencyMode", value: "false")

        guard let layer = YBVectorTileLayer(dataSource: dataSource, decoder: decoder) else {
            print("MapService: Indoor overlay layer oluşturulamadı")
            return nil
        }

        if let labelOrder = YBVectorTileRenderOrder(rawValue: 1) {
            layer.setLabel(labelOrder)
        }
        if let buildingOrder = YBVectorTileRenderOrder(rawValue: 0) {
            layer.setBuilding(buildingOrder)
        }

        indoorTileDecoder = decoder
        return layer
    }
    
    /// Determines the system theme (light/dark)
    func getSystemTheme() -> String {
        if #available(iOS 13.0, *) {
            return UITraitCollection.current.userInterfaceStyle == .dark ? "dark" : "light"
        } else {
            return "light"
        }
    }
    
    /// Sets the map focus to a specific coordinate
    // func setMapFocus(
    //     _ mapView: YolbilMapViewProtocol,
    //     latitude: Double,
    //     longitude: Double,
    //     zoom: Float? = nil,
    //     animated: Bool = true
    // ) {
    //     let zoomLevel = zoom ?? configuration.initialZoom
    //     let duration: Float = animated ? Constants.Map.animationDuration : 0
        
    //     guard let projection = mapView.getOptions()?.getBaseProjection() else {
    //         print("Failed to get map projection")
    //         return
    //     }
        
    //     guard let mapPos = projection.fromWgs84(YBMapPos(x: longitude, y: latitude)) else {
    //         print("Failed to convert coordinates")
    //         return
    //     }
        
    //     mapView.setZoom(zoomLevel, durationSeconds: duration)
    //     mapView.setFocus(mapPos, durationSeconds: duration)
    // }
        func setMapFocus(
        _ mapView: YolbilMapViewProtocol,
        to location: LocationData,
        zoom: Float? = nil,
        animated: Bool = true
    ) {
        // Only enable rendering if it was disabled (avoid unnecessary state changes)
        // Note: We don't disable rendering here to prevent GPU command buffer conflicts
        
        let zoomLevel = zoom ?? configuration.initialZoom
        // Clamp zoom level to valid range to prevent rendering issues
        let clampedZoom = max(Constants.Map.minZoomLevel, min(Constants.Map.maxZoomLevel, zoomLevel))
        let duration: Float = animated ? 0.5 : 0
        
        // Haritanın projection'ını al ve koordinatları çevir
        guard let options = mapView.getOptions(),
              let projection = options.getBaseProjection(),
              let mapPos = location.mapPosition(with: projection) else {
            print("Failed to convert location coordinates for map focus")
            return
        }
        
        // Set zoom and focus - SDK handles the order internally
        mapView.setZoom(clampedZoom, durationSeconds: duration)
        mapView.setFocus(mapPos, durationSeconds: duration)
    }
    
    /// Sets the map focus to a CLLocation (overload for CoreLocation compatibility)
    func setMapFocus(
        _ mapView: YolbilMapViewProtocol,
        to location: CLLocation,
        zoom: Float? = nil,
        animated: Bool = true
    ) {
        // Only enable rendering if it was disabled (avoid unnecessary state changes)
        // Note: We don't disable rendering here to prevent GPU command buffer conflicts
        
        let zoomLevel = zoom ?? configuration.initialZoom
        // Clamp zoom level to valid range to prevent rendering issues
        let clampedZoom = max(Constants.Map.minZoomLevel, min(Constants.Map.maxZoomLevel, zoomLevel))
        let duration: Float = animated ? 0.5 : 0
        
        // Haritanın projection'ını al ve koordinatları çevir
        guard let options = mapView.getOptions(),
              let projection = options.getBaseProjection() else {
            print("Failed to convert location coordinates for map focus - projection missing")
            return
        }
        
        guard location.coordinate.latitude.isFinite,
              location.coordinate.longitude.isFinite,
              CLLocationCoordinate2DIsValid(location.coordinate) else {
            print("Geçersiz koordinat ile harita odağı istendi, yok sayıldı")
            return
        }

        let wgs84Pos = YBMapPos(x: location.coordinate.longitude, y: location.coordinate.latitude)
        guard let mapPos = projection.fromWgs84(wgs84Pos) else {
            print("Failed to convert CLLocation coordinates for map focus - projection conversion failed")
            return
        }
        
        // Set zoom and focus - SDK handles the order internally
        mapView.setZoom(clampedZoom, durationSeconds: duration)
        mapView.setFocus(mapPos, durationSeconds: duration)
    }
    
    /// Sadece harita odağını günceller, zoom seviyesini değiştirmez
    /// Navigasyon sırasında sürekli konum güncellemelerinde kullanılır
    func setMapFocusPosition(
        _ mapView: YolbilMapViewProtocol,
        to location: CLLocation,
        animated: Bool = true
    ) {
        let duration: Float = animated ? 0.3 : 0
        
        guard let options = mapView.getOptions(),
              let projection = options.getBaseProjection() else {
            return
        }
        
        guard location.coordinate.latitude.isFinite,
              location.coordinate.longitude.isFinite,
              CLLocationCoordinate2DIsValid(location.coordinate) else {
            print("Geçersiz koordinat ile harita odağı istendi, yok sayıldı")
            return
        }

        let wgs84Pos = YBMapPos(x: location.coordinate.longitude, y: location.coordinate.latitude)
        guard let mapPos = projection.fromWgs84(wgs84Pos) else {
            return
        }
        
        // Sadece focus konumunu güncelle, zoom'a dokunma
        mapView.setFocus(mapPos, durationSeconds: duration)
    }
    
    /// Gets the current zoom level of the map
    func getCurrentZoom(_ mapView: YolbilMapViewProtocol) -> Float {
        return mapView.getZoom()
    }
    
    /// Zooms in by one level
    func zoomIn(_ mapView: YolbilMapViewProtocol, animated: Bool = true) {
        // Avoid unnecessary rendering state changes to prevent GPU command buffer conflicts
        
        let currentZoom = getCurrentZoom(mapView)
        let newZoom = min(currentZoom + Constants.Map.zoomStep, Constants.Map.maxZoomLevel)
        let duration: Float = animated ? Constants.Map.animationDuration : 0
        
        mapView.setZoom(newZoom, durationSeconds: duration)
    }
    
    /// Zooms out by one level
    func zoomOut(_ mapView: YolbilMapViewProtocol, animated: Bool = true) {
        // Avoid unnecessary rendering state changes to prevent GPU command buffer conflicts
        
        let currentZoom = getCurrentZoom(mapView)
        let newZoom = max(currentZoom - Constants.Map.zoomStep, Constants.Map.minZoomLevel)
        let duration: Float = animated ? Constants.Map.animationDuration : 0
        
        mapView.setZoom(newZoom, durationSeconds: duration)
    }
    
    /// Sets a specific zoom level
    func setZoom(_ mapView: YolbilMapViewProtocol, to zoomLevel: Float, animated: Bool = true) {
        let clampedZoom = max(Constants.Map.minZoomLevel, min(Constants.Map.maxZoomLevel, zoomLevel))
        let duration: Float = animated ? Constants.Map.animationDuration : 0
        mapView.setZoom(clampedZoom, durationSeconds: duration)
    }
    
    /// Reloads base map layers using the selected map type.
    func reloadMapTypeLayers(to mapView: YolbilMapViewProtocol, theme: String, mapType: AppMapType) {
        guard let layers = mapView.getLayers() else { return }
        
        var overlayLayers: [YBLayer] = []
        var vectorLayersToRemove: [YBVectorTileLayer] = []
        let layerCount = layers.count()
        for i in 0..<layerCount {
            guard let layer = layers.get(i) else { continue }
            if let vectorLayer = layer as? YBVectorTileLayer, isTransportStyleLayer(vectorLayer) {
                vectorLayersToRemove.append(vectorLayer)
                continue
            }
            if let vectorLayer = layer as? YBVectorTileLayer, isIndoorStyleLayer(vectorLayer) {
                vectorLayersToRemove.append(vectorLayer)
                continue
            }
            if let satelliteRasterLayer = satelliteRasterLayer, layer.isEqual(satelliteRasterLayer) {
                continue
            }
            // Trafik katmanı overlay'lerle birlikte üste taşınmaz; altlık kurulduktan sonra
            // onun hemen üstüne yeniden yerleştirilir (Android parity).
            if let liveTrafficLayer = liveTrafficLayer, layer.isEqual(liveTrafficLayer) {
                continue
            }
            overlayLayers.append(layer)
        }
        
        guard let newVectorTileLayer = getVectorTileLayer(theme: theme, mapType: mapType) else {
            print("MapService: Yeni altlık katmanı üretilemedi, mevcut katmanlar korunuyor")
            return
        }
        let newSatelliteLayer = mapType == .satellite ? getSatelliteTileLayer() : nil
        let newIndoorOverlayLayer = createIndoorOverlayLayer(theme: theme)

        for layer in vectorLayersToRemove {
            layers.remove(layer)
        }
        
        if let satelliteRasterLayer = satelliteRasterLayer {
            layers.remove(satelliteRasterLayer)
            self.satelliteRasterLayer = nil
        }
        baseVectorLayer = nil
        indoorOverlayLayer = nil
        indoorTileDecoder = nil
        
        if let newSatelliteLayer {
            layers.add(newSatelliteLayer)
            satelliteRasterLayer = newSatelliteLayer
        }
        
        layers.add(newVectorTileLayer)
        baseVectorLayer = newVectorTileLayer
        baseVectorTileDecoder = newVectorTileLayer.getTileDecoder() as? YBMBVectorTileDecoder
        baseVectorLayerMapType = mapType
        onBaseVectorLayerChanged?(newVectorTileLayer)

        if let newIndoorOverlayLayer {
            layers.add(newIndoorOverlayLayer)
            indoorOverlayLayer = newIndoorOverlayLayer
        }
        
        bringOverlayLayersToFront(overlayLayers, in: layers)

        // Altlık yenilendi; trafik yeni altlığın üstüne geri kurulur.
        if let currentTrafficLayer = liveTrafficLayer {
            let rebuilt = placeTrafficLayerAboveBase(
                on: mapView,
                layer: currentTrafficLayer,
                isRoutingStarted: liveTrafficRouteStarted
            )
            if rebuilt == nil {
                liveTrafficLayer = nil
                onTrafficLayerChanged?(nil)
            }
        }
    }
    
    /// Reloads vector tile layer with new theme while preserving the selected map type.
    ///
    /// Android parity: katman zaten kuruluysa paket yeniden derlenmez, yalnızca
    /// `selectedTheme` parametresi değiştirilir (daha hızlı, tile'lar yeniden inmez).
    func reloadVectorTileLayer(to mapView: YolbilMapViewProtocol, theme: String) {
        if baseVectorLayer != nil,
           let decoder = baseVectorTileDecoder,
           baseVectorLayerMapType == currentMapType {
            decoder.setStyleParameter("selectedTheme", value: theme)
            indoorTileDecoder?.setStyleParameter("selectedTheme", value: theme)
            // POI görünürlüğü değişikliği de bu yoldan gelir.
            applyPoiFilters(to: decoder)
            return
        }
        reloadMapTypeLayers(
            to: mapView,
            theme: theme,
            mapType: currentMapType
        )
    }
    
    /// Android parity: POI'ler "icn" katmanında, kategori "sembol" alanında.
    private func applyPoiFilters(to decoder: YBMBVectorTileDecoder) {
        if let poiLayerNames = YBStringVector() {
            poiLayerNames.add("icn")
            decoder.setPOILayerNames(poiLayerNames)
        }
        if let filterKeys = YBStringVector() {
            filterKeys.add("sembol")
            decoder.setPOICategoryFilterKeys(filterKeys)
        }
        if let hiddenPoiCategories = YBStringVector() {
            SettingsManager.shared.hiddenPoiStyleSymbols.forEach { hiddenPoiCategories.add($0) }
            decoder.setHiddenPOICategories(hiddenPoiCategories)
        }
    }

    var currentMapType: AppMapType {
        switch styleTarget {
        case .phone: SettingsManager.shared.mapType
        case .carPlay: SettingsManager.shared.carPlayMapType
        }
    }

    /// Uygulanacak tema (araç karanlıksa "dark"; ayar "auto" ise CarPlay'de "light", telefonda sistem teması).
    var currentEffectiveTheme: String {
        if isCarDarkMode { return "dark" }
        let setting = SettingsManager.shared.carPlayTheme
        if setting == "auto" && styleTarget == .carPlay { return "light" }
        return setting == "auto" ? getSystemTheme() : setting
    }

    /// Navigasyon bittiğinde altlığı temiz duruma döndürür.
    ///
    /// SDK'nın alt geçit karanlık modu, altlık decoder'ının derlenmiş stil setini
    /// karanlık paketle değiştiriyor ve katmanı "senkron yenileme" kipine alıyor.
    /// Bu durum yalnızca hedefe varışta geri alınıyor; kullanıcı navigasyonu elle
    /// bitirdiğinde altlık karanlık stilde ya da hiç tile çizmeyen kipte kalabiliyor.
    /// Navigasyon sırasında SDK altlık stilini değiştirebiliyor (tünel/karanlık
    /// geçişleri). Bu bayrak, stilin gerçekten geri yüklenmesi gereken tek bir
    /// oturumu işaretler: `setCompiledStyleSet` + `setStyleParameter` görünür
    /// tüm karoların yeniden çözülmesine yol açtığı için, aynı bitişte ikinci
    /// kez çağrılmak gözle görülür bir donma yaratıyordu.
    private var baseMapNeedsNavigationRestore = false

    /// Navigasyon başlarken çağrılır; bitişte bir kez geri yükleme yapılmasını sağlar.
    func markNavigationBaseMapDirty() {
        baseMapNeedsNavigationRestore = true
    }

    func restoreBaseMapAfterNavigation() {
        guard baseMapNeedsNavigationRestore else { return }
        baseMapNeedsNavigationRestore = false
        guard let layer = baseVectorLayer else { return }

        let theme = currentEffectiveTheme
        let wasSynchronized = layer.isSynchronizedRefresh()
        let decoder = baseVectorTileDecoder
        let currentTheme = decoder?.getStyleParameter("selectedTheme") ?? "-"
        let currentDimension = decoder?.getStyleParameter("mapDimension") ?? "-"
        let indoorTheme = indoorTileDecoder?.getStyleParameter("selectedTheme")

        // SDK gerçekten stil setini değiştirdi mi? Aynı nesne duruyorsa tünel
        // geçişi olmamış demektir ve setCompiledStyleSet çağırmak yalnızca
        // görünür karoların boşuna yeniden çözülmesine yol açar.
        let styleSetChanged: Bool = {
            guard let baseCompiledStyleSet, let decoder else { return false }
            guard let active = decoder.getCompiledStyleSet() else { return true }
            return !active.isEqual(baseCompiledStyleSet)
        }()
        let themeChanged = currentTheme != theme
        let dimensionChanged = currentDimension != mapDimension
        let indoorThemeChanged = indoorTheme != nil && indoorTheme != theme

        guard wasSynchronized || styleSetChanged || themeChanged || dimensionChanged || indoorThemeChanged else {
            print("MapService: altlık zaten güncel (tema=\(theme), hedef=\(styleTarget)); geri yükleme atlandı")
            return
        }

        // Her setStyleParameter/setCompiledStyleSet çağrısı görünür karoların
        // yeniden çözülmesini tetikliyor ve bu ana thread'de yüz milisaniyeler
        // sürebiliyor. Bu yüzden yalnızca gerçekten değişen alanlar yazılır.
        let startedAt = CFAbsoluteTimeGetCurrent()
        print("MapService: altlık geri yükleniyor (tema=\(currentTheme)->\(theme), stilSeti=\(styleSetChanged), boyut=\(currentDimension)->\(mapDimension), senkronYenileme=\(wasSynchronized), hedef=\(styleTarget))")

        if wasSynchronized {
            layer.setSynchronizedRefresh(false)
        }
        if styleSetChanged, let baseCompiledStyleSet {
            decoder?.setCompiledStyleSet(baseCompiledStyleSet)
        }
        // setCompiledStyleSet stil parametrelerini de sıfırladığı için, set
        // değiştiyse tema ve boyut her hâlükârda yeniden yazılmalı.
        if styleSetChanged || themeChanged {
            decoder?.setStyleParameter("selectedTheme", value: theme)
        }
        if styleSetChanged || dimensionChanged {
            decoder?.setStyleParameter("mapDimension", value: mapDimension)
        }
        if indoorThemeChanged {
            indoorTileDecoder?.setStyleParameter("selectedTheme", value: theme)
        }

        let elapsedMs = (CFAbsoluteTimeGetCurrent() - startedAt) * 1000
        print(String(format: "MapService: altlık geri yükleme %.0f ms sürdü (hedef=%@)", elapsedMs, "\(styleTarget)"))
    }

    /// Android parity (toggle3DMode): 2D/3D görünüm stil parametresiyle seçilir.
    func setMapDimension(is3D: Bool) {
        mapDimension = is3D ? "3d" : "2d"
        baseVectorTileDecoder?.setStyleParameter("mapDimension", value: mapDimension)
    }

    /// Changes map type and rebuilds base layers with current effective theme.
    func changeMapType(to mapView: YolbilMapViewProtocol, mapType: AppMapType) {
        if applyMapTypeInPlace(to: mapView, mapType: mapType) { return }
        reloadMapTypeLayers(to: mapView, theme: currentEffectiveTheme, mapType: mapType)
    }

    /// Harita tipinin altlık katmanına yansıyan görünüm ayarları: uydu preset'i,
    /// gizlenen renderer katmanları ve render sıraları.
    ///
    /// Katman ilk kurulurken de tip yerinde değişirken de buradan uygulanır; iki
    /// yolun aynı sonucu vermesi bu tek kaynağa bağlı. Preset görünürlük ayarlarını
    /// sıfırlayabildiği için render sıraları ondan sonra yazılır.
    private func applyMapTypeAppearance(to layer: YBVectorTileLayer, mapType: AppMapType) {
        if let preset = YBMapPreset(rawValue: mapType == .satellite ? 1 : 0) {
            layer.apply(preset)
        }
        if let labelOrder = YBVectorTileRenderOrder(rawValue: 1) {
            layer.setLabel(labelOrder)
        }
        if let buildingOrder = YBVectorTileRenderOrder(rawValue: 0) {
            layer.setBuilding(buildingOrder)
        }
        if let hiddenLayers = YBStringVector() {
            if mapType == .satellite {
                // Android parity: uydu rasterının üstünü kapatan dolgu katmanları gizlenir;
                // yol, demiryolu, sınır ve yol etiketleri açık kalır.
                Self.satelliteHiddenRendererLayers.forEach { hiddenLayers.add($0) }
            }
            layer.setHiddenRendererLayers(hiddenLayers)
        }
    }

    /// Harita tipini altlık paketini yeniden derlemeden değiştirir.
    private func applyMapTypeInPlace(to mapView: YolbilMapViewProtocol, mapType: AppMapType) -> Bool {
        guard let layers = mapView.getLayers(),
              let baseVectorLayer,
              baseVectorLayerMapType != nil else { return false }
        guard baseVectorLayerMapType != mapType else { return true }

        let isSatellite = mapType == .satellite
        // Uydu rasterı vektör altlığın altında kalmalı; tam kurulumda da ilk sırada.
        let newSatelliteLayer = isSatellite ? getSatelliteTileLayer() : nil
        if isSatellite && newSatelliteLayer == nil { return false }

        applyMapTypeAppearance(to: baseVectorLayer, mapType: mapType)

        if let satelliteRasterLayer {
            layers.remove(satelliteRasterLayer)
            self.satelliteRasterLayer = nil
        }
        if let newSatelliteLayer {
            layers.insert(0, layer: newSatelliteLayer)
            satelliteRasterLayer = newSatelliteLayer
        }

        baseVectorLayerMapType = mapType
        return true
    }
    
    private func isTransportStyleLayer(_ layer: YBVectorTileLayer) -> Bool {
        guard let decoder = layer.getTileDecoder() as? YBMBVectorTileDecoder,
              let styleSet = decoder.getCompiledStyleSet(),
              let styleName = styleSet.getStyleName() else {
            return false
        }
        return styleName == "transport_style"
    }

    private func isIndoorStyleLayer(_ layer: YBVectorTileLayer) -> Bool {
        guard let decoder = layer.getTileDecoder() as? YBMBVectorTileDecoder,
              let styleSet = decoder.getCompiledStyleSet(),
              let styleName = styleSet.getStyleName() else {
            return false
        }
        return styleName == "inavistyle"
    }

    private func bringOverlayLayersToFront(_ overlayLayers: [YBLayer], in layers: YBLayers) {
        for layer in overlayLayers {
            layers.remove(layer)
            layers.add(layer)
        }
    }

    func setIndoorFloor(_ floorIndex: Int?) {
        guard let decoder = indoorTileDecoder else { return }
        if let floorIndex {
            decoder.setStyleParameter("floorIndex", value: String(floorIndex))
            decoder.setStyleParameter("buildingDisplay", value: "indoor")
        } else {
            decoder.setStyleParameter("floorIndex", value: "0")
            decoder.setStyleParameter("buildingDisplay", value: "outdoor")
        }
    }
    
    /// Changes map theme (light/dark/system)
    func changeMapTheme(to mapView: YolbilMapViewProtocol, theme: String) {
        switch theme {
        case "dark":
            reloadVectorTileLayer(to: mapView, theme: "dark")
        case "light":
            reloadVectorTileLayer(to: mapView, theme: "light")
        case "system":
            let systemTheme = getSystemTheme()
            reloadVectorTileLayer(to: mapView, theme: systemTheme)
        default:
            print("MapService: Geçersiz tema: \(theme)")
        }
    }
    
    // MARK: - Traffic Layer
    
    /// Creates traffic style set (cached for performance)
    private static var cachedTrafficStyleSet: YBCompiledStyleSet?
    private static let trafficStyleSetLock = NSLock()
    
    /// Ensures traffic style set is loaded and cached
    private func ensureTrafficStyleSet() -> YBCompiledStyleSet? {
        Self.trafficStyleSetLock.lock()
        defer { Self.trafficStyleSetLock.unlock() }
        
        if let cached = Self.cachedTrafficStyleSet {
            return cached
        }
        
        guard let styleAsset = YBAssetUtils.loadAsset("traffic_style.zip") else {
            print("MapService: Trafik stili bulunamadı")
            return nil
        }
        
        guard let assetPackage = YBZippedAssetPackage(zip: styleAsset) else {
            print("MapService: Trafik asset package oluşturulamadı")
            return nil
        }
        
        guard let compiledStyleSet = YBCompiledStyleSet(
            assetPackage: assetPackage,
            styleName: "traffic_style"
        ) else {
            print("MapService: Trafik compiled style set oluşturulamadı")
            return nil
        }
        
        Self.cachedTrafficStyleSet = compiledStyleSet
        return compiledStyleSet
    }
    
    /// Creates and attaches traffic layer to map view
    func attachTrafficLayer(
        to mapView: YolbilMapViewProtocol,
        isRoutingStarted: Bool = false
    ) -> YBVectorTileLayer? {
        guard let compiledStyle = ensureTrafficStyleSet() else {
            return nil
        }
        
        guard let dataSource = YBHTTPTileDataSource(
            minZoom: 0,
            maxZoom: 18,
            baseURL: Constants.API.liveTrafficTileURL
        ) else {
            print("MapService: Trafik HTTP tile data source oluşturulamadı")
            return nil
        }
        
        // Set subdomains for load balancing
        let subdomains = YBStringVector()
        subdomains?.add("1")
        subdomains?.add("2")
        subdomains?.add("3")
        dataSource.setSubdomains(subdomains)

        // Android parity: her tile yüklemesinde güncel trafik verisini sunucudan iste.
        if let headers = YBStringMap() {
            headers.set("Cache-Control", x: "no-cache, no-store, max-age=0")
            headers.set("Pragma", x: "no-cache")
            dataSource.setHTTPHeaders(headers)
        }

        guard let decoder = YBMBVectorTileDecoder(compiledStyleSet: compiledStyle) else {
            print("MapService: Trafik tile decoder oluşturulamadı")
            return nil
        }
        
        // Set style parameter for route state
        decoder.setStyleParameter("routeStarted", value: isRoutingStarted ? "true" : "false")
        
        guard let vectorLayer = YBVectorTileLayer(
            dataSource: dataSource,
            decoder: decoder
        ) else {
            print("MapService: Trafik vector tile layer oluşturulamadı")
            return nil
        }

        // Android parity: görünümden çıkan tile'ları tekrar kullanım için bellekte saklama.
        // Görünür tile'ların çizim verisi SDK tarafından tutulmaya devam eder.
        vectorLayer.setTileCacheCapacity(0)

        // Set render order
        if let labelOrder = YBVectorTileRenderOrder(rawValue: 2) { // VECTOR_TILE_RENDER_ORDER_LAST
            vectorLayer.setLabel(labelOrder)
        }
        if let buildingOrder = YBVectorTileRenderOrder(rawValue: 0) { // VECTOR_TILE_RENDER_ORDER_LAYER
            vectorLayer.setBuilding(buildingOrder)
        }
        
        // Android parity (`placeTrafficLayerAboveBase`): trafik altlığın hemen üstünde durur,
        // rota çizgisi / marker'lar / BlueDot onun üstünde kalır.
        if let layers = mapView.getLayers() {
            let baseIndex = indexOfLayer(baseVectorLayer, in: layers)
            layers.insert(baseIndex.map { $0 + 1 } ?? 0, layer: vectorLayer)
        }

        liveTrafficLayer = vectorLayer
        liveTrafficRouteStarted = isRoutingStarted
        onTrafficLayerChanged?(vectorLayer)

        return vectorLayer
    }

    private func indexOfLayer(_ target: YBLayer?, in layers: YBLayers) -> Int32? {
        guard let target = target else { return nil }
        let layerCount = layers.count()
        for index in 0..<layerCount where layers.get(index)?.isEqual(target) == true {
            return index
        }
        return nil
    }
    
    /// Removes traffic layer from map view
    func detachTrafficLayer(from mapView: YolbilMapViewProtocol, layer: YBVectorTileLayer?) {
        guard let layer = layer else { return }
        mapView.getLayers()?.remove(layer)
        if liveTrafficLayer === layer {
            liveTrafficLayer = nil
            onTrafficLayerChanged?(nil)
        }
    }
    
    /// Trafik katmanını altlık vektör katmanının hemen üstüne geri yerleştirir.
    /// Returns the layer that is now attached, or nil if it could not be rebuilt.
    func placeTrafficLayerAboveBase(
        on mapView: YolbilMapViewProtocol,
        layer: YBVectorTileLayer?,
        isRoutingStarted: Bool
    ) -> YBVectorTileLayer? {
        guard let layer = layer,
              let layers = mapView.getLayers() else { return layer }

        guard layers.remove(layer) else { return layer }

        return attachTrafficLayer(to: mapView, isRoutingStarted: isRoutingStarted)
    }
    
    /// Updates traffic layer style parameter for route state
    func updateTrafficLayerRouteState(_ layer: YBVectorTileLayer?, isRoutingStarted: Bool) {
        liveTrafficRouteStarted = isRoutingStarted

        guard let layer = layer,
              let decoder = layer.getTileDecoder() as? YBMBVectorTileDecoder else {
            return
        }
        
        decoder.setStyleParameter("routeStarted", value: isRoutingStarted ? "true" : "false")
    }
    
    // MARK: - Blue Dot
    
    /// Creates a blue dot layer for location display
    func createBlueDotLayer(
        locationSource: GPSLocationSource,
        initialLocation: CLLocation,
        variant: BlueDotVariant = .walk,
        presentation: BlueDotPresentation = .phone
    ) -> YBVectorLayer? {
        guard let projection = YBEPSG4326() else {
            print("Failed to create EPSG4326 projection")
            return nil
        }

        let blueDotDataSource = YBBlueDotDataSource(
            projection: projection,
            locationSource: locationSource
        )

        blueDotDataSource?.init()
        // Düşük doğruluk uyarısı navigasyon olmadan da uygulama dilinde (SDK Localization API).
        if let blueDotDataSource {
            YBBlueDotLocalization.attach(blueDotDataSource, service: LocalizationManager.shared.service)
        }

        if let dotBitmap = blueDotBitmap(for: variant, size: CGFloat(presentation.markerSize)) {
            blueDotDataSource?.setCustomBitmap(dotBitmap, size: presentation.markerSize)
        } else {
            blueDotDataSource?.useDefaultCenterBitmapMarker(presentation.markerSize)
        }
        configureBlueDotDataSource(blueDotDataSource, presentation: presentation)

        updateBlueDotLocation(blueDotDataSource: blueDotDataSource, location: initialLocation)

        return YBVectorLayer(dataSource: blueDotDataSource)
    }

    func applyBlueDotBitmap(
        to dataSource: YBBlueDotDataSource?,
        variant: BlueDotVariant,
        presentation: BlueDotPresentation = .phone
    ) {
        guard let dataSource,
              let bitmap = blueDotBitmap(for: variant, size: CGFloat(presentation.markerSize)) else {
            return
        }
        dataSource.setCustomBitmap(bitmap, size: presentation.markerSize)
        configureBlueDotDataSource(dataSource, presentation: presentation)
    }

    func applyBlueDotAppearance(
        to dataSource: YBBlueDotDataSource?,
        type: Int,
        presentation: BlueDotPresentation
    ) {
        guard let dataSource else { return }
        if presentation == .phone {
            let customModelPath = IconPrefs.isCustomSelection(type) ? IconPrefs.getCustomModelPath() : nil
            let customModelScale = IconPrefs.isCustomSelection(type) ? IconPrefs.getCustomModelScale() : nil
            let modelData: YBBinaryData?
            if let modelResId = IconPrefs.modelResIdFor(type) {
                modelData = YBAssetUtils.loadAsset(modelResId)
            } else if let customModelPath, !customModelPath.isEmpty {
                modelData = loadBlueDotModelBytesFromFile(customModelPath)
            } else {
                modelData = nil
            }
            if let modelData {
                let baseScale = customModelScale ?? IconPrefs.modelScaleFor(type)
                dataSource.setCustomModel(modelData, scale: baseScale * 0.8)
                return
            }
        }
        applyBlueDotBitmap(to: dataSource, variant: IconPrefs.resIdFor(type), presentation: presentation)
    }

    private func loadBlueDotModelBytesFromFile(_ path: String) -> YBBinaryData? {
        let file = VehicleDownloadManager.vehicleAssetsDir().appendingPathComponent(path)
        guard let data = try? Data(contentsOf: file) else { return nil }
        return VehicleDownloadManager.binaryData(from: data)
    }

    /// Yaya modu merkez nokta, doğruluk çemberi ve yön hunisi (Android MapBlueDotLogic.applyPedestrianVisualStyle).
    /// SDK varsayılanlarından tek farkı huni uzunluğu: 8 m yerine 12 m.
    private func applyPedestrianVisualStyle(_ dataSource: YBBlueDotDataSource, centerSize: Float) {
        dataSource.setPedestrianVisualStyle(
            centerSize,
            accuracyFill: YBColor(r: 14, g: 122, b: 254, a: 60),
            accuracyLineColor: YBColor(r: 14, g: 122, b: 254, a: 155),
            accuracyLineWidth: 1,
            directionLengthMeters: 12,
            directionAngleDegrees: 42,
            directionFill: YBColor(r: 14, g: 122, b: 254, a: 52),
            directionLineColor: YBColor(r: 14, g: 122, b: 254, a: 145),
            directionLineWidth: 1
        )
    }

    func configureBlueDotDataSource(
        _ dataSource: YBBlueDotDataSource?,
        presentation: BlueDotPresentation
    ) {
        guard let dataSource else { return }
        dataSource.setAnimationDuration(presentation.animationDuration)
        applyPedestrianVisualStyle(
            dataSource,
            centerSize: presentation == .carPlay ? Constants.Map.carPlayPedestrianCenterSize : 25
        )

        guard presentation == .carPlay else { return }
        // CarPlay ekran yoğunluğuna uygun görünür ölçüler.
        dataSource.setLowAccuracyWarningStyle(
            "", // boş metin: SDK'nın metni, uygulama dilinde
            fontSize: Constants.Map.carPlayLowAccuracyFontSize,
            horizontalPadding: 2,
            verticalPadding: 0.75,
            verticalOffset: 3,
            backgroundColor: YBColor(r: 14, g: 122, b: 254, a: 255),
            textColor: YBColor(r: 255, g: 255, b: 255, a: 255)
        )
    }

    /// Updates blue dot location
    /// - Parameters:
    ///   - heading: Raw device heading (North = 0, clockwise)
    ///   - accuracy: Heading accuracy in degrees
    func updateBlueDotLocation(blueDotDataSource: YBBlueDotDataSource?, location: CLLocation, heading: Double? = nil, accuracy: Double? = nil) {
        // NaN yön/koordinat BlueDot'un dönüşünü bozuyor; takip modunda bu değer
        // kameraya da geçtiği için altlık siyah kalabiliyor.
        guard location.coordinate.latitude.isFinite,
              location.coordinate.longitude.isFinite else {
            print("Geçersiz koordinat ile BlueDot güncellemesi istendi, yok sayıldı")
            return
        }
        guard let projection = YBEPSG4326(),
              let mapPos = projection.fromWgs84(YBMapPos(x: location.coordinate.longitude, y: location.coordinate.latitude)) else {
            print("Failed to convert location coordinates for blue dot")
            return
        }
        
        let locationBuilder = YBLocationBuilder()
        locationBuilder?.setCoordinate(mapPos)
        
        // Android parity: yön yalnızca ters çevrilmiş 'map heading' olarak
        // setDirectionInfo ile veriliyor. Location.direction'ı doldurmuyoruz -
        // BlueDotDataSource::updateBlueDot onu zaten okumuyor, Android de hiç set etmiyor.
        
        let rawHeading: Double
        if let h = heading, h.isFinite {
            rawHeading = h
        } else {
            let course = location.course
            rawHeading = (!course.isNaN && course >= 0) ? course : 0
        }
        
        let normalizedRaw = rawHeading.truncatingRemainder(dividingBy: 360.0)
        let mapHeading = (360.0 - normalizedRaw).truncatingRemainder(dividingBy: 360.0)

        // Set icon rotation (Map North based)
        //locationBuilder?.setDirection(normalizedRaw)
        
        // Set direction indicator (fan/cone)
        // Use provided accuracy or default to 1.0
        let accuracyValue = accuracy.flatMap { $0.isFinite ? $0 : nil } ?? 1.0
        let acc = Float(accuracyValue)
       // blueDotDataSource?.setDirectionInfo(Float(mapHeading), accuracyDegree: acc)
        
        let speed = location.speed
        if !speed.isNaN && speed >= 0 {
            locationBuilder?.setSpeed(speed)
        }
        locationBuilder?.setHorizontalAccuracy(location.horizontalAccuracy)
        locationBuilder?.setVerticalAccuracy(location.verticalAccuracy)
        locationBuilder?.setAltitude(location.altitude)
        locationBuilder?.setTimestamp(Int64(location.timestamp.timeIntervalSince1970 * 1000))
        
        if let builtLocation = locationBuilder?.build() {
            blueDotDataSource?.updateBlueDot(builtLocation)
        }
    }

    func setBlueDotAnimationDuration(_ blueDotDataSource: YBBlueDotDataSource?, duration: Float) {
        blueDotDataSource?.setAnimationDuration(max(0, duration))
    }
    
    // MARK: - Blue dot rendering

    func blueDotBitmap(for variant: BlueDotVariant = .walk, size: CGFloat) -> YBBitmap? {
        let assetName = variant.assetName

        Self.blueDotBitmapLock.lock()
        if let cached = Self.cachedBlueDotAssetBitmaps[assetName] {
            Self.blueDotBitmapLock.unlock()
            return cached
        }
        Self.blueDotBitmapLock.unlock()

        if let image = UIImage(named: assetName),
           let bitmap = YBBitmapUtils.createBitmap(from: image) {
            Self.blueDotBitmapLock.lock()
            Self.cachedBlueDotAssetBitmaps[assetName] = bitmap
            Self.blueDotBitmapLock.unlock()
            return bitmap
        }

        print("Blue dot asset '\(assetName)' not found, falling back to drawn bitmap")
        return makeBlueDotBitmap(size: size)
    }

    /// Creates or returns cached blue dot bitmap (cached to prevent GPU memory issues)
    func makeBlueDotBitmap(size: CGFloat) -> YBBitmap? {
        guard size > 0 else { return nil }
        
        // Check cache first to avoid frequent bitmap recreation
        Self.blueDotBitmapLock.lock()
        defer { Self.blueDotBitmapLock.unlock() }
        
        if let cached = Self.cachedBlueDotBitmap {
            return cached
        }
        
        guard let img = UIImage(named: "android_blue_dot") else { return nil }

        // Cache the bitmap to prevent frequent recreation
        if let bitmap = YBBitmapUtils.createBitmap(from: img) {
            Self.cachedBlueDotBitmap = bitmap
            return bitmap
        }
        
        return nil
    }
}
