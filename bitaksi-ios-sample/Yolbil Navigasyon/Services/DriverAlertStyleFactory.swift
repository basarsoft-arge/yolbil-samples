//
//  DriverAlertStyleFactory.swift
//  Yolbil Navigasyon
//
//  Rota üzerindeki driver alert ikonlarının filtresi ve görünümü.
//

import UIKit
import YolbilMobileSDK

enum DriverAlertStyleFactory {
    /// Haritadaki çizimin filtresi; sesli uyarıları etkilemez.
    /// nil alan kısıt getirmez, boş liste ise hiçbir uyarıyı göstermez.
    struct Filter: Equatable {
        var codes: [Int32]?
        var categories: [Int32]?
        var minRemainingDistance: Double?
        var maxRemainingDistance: Double?

        static let none = Filter()

        var isEmpty: Bool { self == .none }
    }

    /// .inherit üst stili kullanır; .none üst stilden gelen görseli açıkça kapatır.
    /// İkon veya rozet görseli gerekir.
    enum Artwork {
        case inherit
        case none
        case image(UIImage)
    }

    /// nil alanlar mevcut uygulama stilini veya SDK'nın üst stilini devralır.
    struct Appearance {
        var icon: Artwork = .inherit
        var iconSize: Int32?
        var backgroundColor: UIColor?
        var borderColor: UIColor?
        var borderWidth: Int32?
        var textVisible: Bool?
        var textColor: UIColor?
        var textSize: Int32?
        var textFontName: String?
        var textMargins: UIEdgeInsets?
        var orientationMode: YBBillboardOrientation?
        var scalingMode: YBBillboardScaling?
        var pinVisible: Bool?
        var pinWidth: Int32?
        var pinHeight: Int32?
        var pinColor: UIColor?
        var pinBorderColor: UIColor?
        var pinImage: Artwork = .inherit
        var badgeImage: Artwork = .inherit
        /// Sol üst (0,0), sağ alt (1,1); yalnız tam rozet görselinde geçerli.
        var badgeAnchor: CGPoint?
        var iconOutlineVisible: Bool?
        var cornerRadius: Int32?
        var iconMargins: UIEdgeInsets?
    }

    private struct AppearanceConfiguration {
        var general = Appearance()
        var categories: [Int32: Appearance] = [:]
        var codes: [Int32: Appearance] = [:]
    }

    struct Styles {
        var general: YBNavigationAlertStyle?
        var categories: [Int32: YBNavigationAlertStyle]
        var codes: [Int32: YBNavigationAlertStyle]
    }

    private static var appearanceConfiguration = AppearanceConfiguration()

    /// Seçili uyarılar yalnız önümüzdeki 100 m içinde gösterilir.
    private static var filter = Filter(codes: [
        20, 21,             // okul geçidi (B-14b, T-12)
        16,                 // kasisli yol
        145,                // ışıklı işaret cihazı
        33, 34, 35, 90, 91  // yan yol bağlantıları
    ], maxRemainingDistance: 100)
    private static let lock = NSLock()

    /// Manifest v2 kategorileri. `control` gişe ve hız koridorunu da kapsadığı için
    /// ikon kategoriye değil koda göre seçilir.
    private enum Category {
        static let information: Int32 = 0
        static let hazard: Int32 = 1
        static let prohibition: Int32 = 2
        static let control: Int32 = 4
    }

    private static let iconSize: Int32 = 34
    private static let carPlayIconSize: Int32 = 42
    private static let borderWidth: Int32 = 2
    /// SDK ikonu kareye ölçekler; levhalar bu tuvale oranı korunarak yerleştirilir.
    private static let iconCanvasSide: CGFloat = 128
    /// Kalan pay beyaz kenar ve gölge içindir.
    private static let signFillRatio: CGFloat = 0.78
    private static let outlineRatio: CGFloat = 0.045
    private static let outlineSteps = 16
    /// Asset kataloğundaki `traffic_sign_<code>` aralığı.
    private static let signCodeRange = 0...255

    /// Radar ve kırmızı ışık kamerası; levha koyu zeminle çizilip diğerlerinden ayrışır.
    private static let enforcementCodes: Set<Int32> = [152, 177]

    /// Işıklı işaret cihazı; haritada levha yerine sade bir lamba çizilir.
    private static let trafficLightCode = 145

    private static var badgeColor: YBColor? { YBColor(r: 0x07, g: 0x52, b: 0xD9, a: 0xFF) }
    private static var hazardColor: YBColor? { YBColor(r: 229, g: 57, b: 53, a: 255) }
    private static var enforcementColor: YBColor? { YBColor(r: 24, g: 28, b: 38, a: 255) }
    private static var borderColor: YBColor? { YBColor(r: 255, g: 255, b: 255, a: 255) }
    private static var clearColor: YBColor? { YBColor(r: 0, g: 0, b: 0, a: 0) }

    /// Bitmap'ler bir kez üretilir, her paket kurulumunda yeniden çizilmez.
    private static let signIcons: [Int32: YBBitmap] = allSignIcons.filter {
        !enforcementCodes.contains($0.key)
    }

    private static let enforcementIcons: [Int32: YBBitmap] = allSignIcons.filter {
        enforcementCodes.contains($0.key)
    }

    private static let allSignIcons: [Int32: YBBitmap] = {
        var icons: [Int32: YBBitmap] = [:]
        for code in signCodeRange {
            let sign = code == trafficLightCode ? trafficLightImage() : TrafficSignImage.image(for: code)
            guard let sign,
                  let bitmap = YBBitmapUtils.createBitmap(from: squared(sign)) else { continue }
            icons[Int32(code)] = bitmap
        }
        return icons
    }()

    /// Levha paneli açıkken rota ikonları gizlenir.
    static func isEnabled(for routeType: RouteType, settings: SettingsManager) -> Bool {
        routeType != .pedestrian && settings.driverAlertsOnRouteEnabled && !settings.roadSignCardEnabled
    }

    static func apply(to builder: YBYolbilNavigationBundleBuilder?,
                      routeType: RouteType,
                      settings: SettingsManager,
                      carPlay: Bool = false) {
        guard let builder else { return }
        // Uyarı verisi, harita görünürlüğünden bağımsız istenir.
        (builder as? YBGatewayNavigationBundleBuilder)?.setGetDriverAlerts(true)
        builder.setDriverAlertsEnabled(isEnabled(for: routeType, settings: settings))
        if let filter = makeFilter(currentFilter) {
            builder.setDriverAlertFilter(filter)
        }
        let styles = makeStyles(carPlay: carPlay)
        builder.setDriverAlertStyle(styles.general)
        for (category, style) in styles.categories {
            builder.setDriverAlertCategoryStyle(category, style: style)
        }
        for (code, style) in styles.codes {
            builder.setDriverAlertCodeStyle(code, style: style)
        }
    }

    /// Builder ve aktif bundle aynı stil üretimini kullanır; CarPlay boyutu korunur.
    static func makeStyles(carPlay: Bool = false) -> Styles {
        lock.lock()
        let configuration = appearanceConfiguration
        lock.unlock()
        let general = makeBaseStyle(carPlay: carPlay)
        apply(configuration.general, to: general)
        var categories: [Int32: YBNavigationAlertStyle] = [:]
        if let hazard = makeHazardStyle() { categories[Category.hazard] = hazard }
        for (category, appearance) in configuration.categories {
            let style = categories[category] ?? YBNavigationAlertStyle()
            apply(appearance, to: style)
            categories[category] = style
        }
        var codes: [Int32: YBNavigationAlertStyle] = [:]
        for (code, icon) in signIcons { codes[code] = makeSignStyle(icon: icon) }
        for (code, icon) in enforcementIcons { codes[code] = makeEnforcementStyle(icon: icon) }
        for (code, appearance) in configuration.codes {
            let style = codes[code] ?? YBNavigationAlertStyle()
            apply(appearance, to: style)
            codes[code] = style
        }
        return Styles(general: general, categories: categories, codes: codes)
    }

    static func setAppearance(_ appearance: Appearance) {
        lock.lock()
        appearanceConfiguration.general = appearance
        lock.unlock()
        notifySettingsChanged()
    }

    static func setCategoryAppearance(_ appearance: Appearance?, category: Int32) {
        lock.lock()
        appearanceConfiguration.categories[category] = appearance
        lock.unlock()
        notifySettingsChanged()
    }

    static func setCodeAppearance(_ appearance: Appearance?, code: Int32) {
        lock.lock()
        appearanceConfiguration.codes[code] = appearance
        lock.unlock()
        notifySettingsChanged()
    }

    static func resetAppearance() {
        lock.lock()
        appearanceConfiguration = AppearanceConfiguration()
        lock.unlock()
        notifySettingsChanged()
    }

    private static func notifySettingsChanged() {
        NotificationCenter.default.post(name: SettingsManager.driverAlertSettingsChangedNotification, object: nil)
    }

    static var currentFilter: Filter {
        lock.lock()
        defer { lock.unlock() }
        return filter
    }

    /// Aktif navigasyona ve sonraki rotalara uygulanır.
    static func setFilter(_ newFilter: Filter) {
        lock.lock()
        filter = newFilter
        lock.unlock()
        notifySettingsChanged()
    }

    /// Görünürlüğü ve filtreyi navigasyonu yeniden başlatmadan günceller.
    static func applySettings(to bundle: YBYolbilNavigationBundle?,
                              routeType: RouteType,
                              settings: SettingsManager,
                              carPlay: Bool = false) {
        guard let bundle else { return }
        let styles = makeStyles(carPlay: carPlay)
        bundle.setDriverAlertStyle(styles.general)
        bundle.clearDriverAlertCategoryStyles()
        bundle.clearDriverAlertCodeStyles()
        for (category, style) in styles.categories {
            bundle.setDriverAlertCategoryStyle(category, style: style)
        }
        for (code, style) in styles.codes {
            bundle.setDriverAlertCodeStyle(code, style: style)
        }
        if let filter = makeFilter(currentFilter) {
            bundle.setDriverAlertFilter(filter)
        } else {
            bundle.clearDriverAlertFilter()
        }
        bundle.setDriverAlertsVisible(isEnabled(for: routeType, settings: settings))
    }

    private static func apply(_ appearance: Appearance, to style: YBNavigationAlertStyle?) {
        guard let style else { return }
        func bitmap(_ image: UIImage) -> YBBitmap? { YBBitmapUtils.createBitmap(from: image) }
        switch appearance.icon {
        case .inherit: break
        case .none: style.setIcon(nil)
        case .image(let image):
            if let image = bitmap(image) { style.setIcon(image) }
        }
        switch appearance.pinImage {
        case .inherit: break
        case .none: style.setPinImage(nil)
        case .image(let image):
            if let image = bitmap(image) { style.setPinImage(image) }
        }
        switch appearance.badgeImage {
        case .inherit: break
        case .none: style.setBadgeImage(nil)
        case .image(let image):
            if let image = bitmap(image) { style.setBadgeImage(image) }
        }
        if let value = appearance.iconSize { style.setIconSize(value) }
        if let value = appearance.backgroundColor { style.setBackgroundColor(sdkColor(value)) }
        if let value = appearance.borderColor { style.setBorderColor(sdkColor(value)) }
        if let value = appearance.borderWidth { style.setBorderWidth(value) }
        if let value = appearance.textVisible { style.setTextVisible(value) }
        if let value = appearance.textColor { style.setTextColor(sdkColor(value)) }
        if let value = appearance.textSize { style.setTextSize(value) }
        if let value = appearance.textFontName { style.setTextFontName(value) }
        if let value = appearance.orientationMode { style.setOrientationMode(value) }
        if let value = appearance.scalingMode { style.setScalingMode(value) }
        if let value = appearance.pinVisible { style.setPinVisible(value) }
        if let value = appearance.pinWidth { style.setPinWidth(value) }
        if let value = appearance.pinHeight { style.setPinHeight(value) }
        if let value = appearance.pinColor { style.setPinColor(sdkColor(value)) }
        if let value = appearance.pinBorderColor { style.setPinBorderColor(sdkColor(value)) }
        if let value = appearance.badgeAnchor {
            style.setBadgeAnchorX(Float(value.x))
            style.setBadgeAnchorY(Float(value.y))
        }
        if let value = appearance.iconOutlineVisible { style.setIconOutlineVisible(value) }
        if let value = appearance.cornerRadius { style.setCornerRadius(value) }
        if let value = appearance.iconMargins {
            style.setIconMarginLeft(logicalMargin(value.left))
            style.setIconMarginTop(logicalMargin(value.top))
            style.setIconMarginRight(logicalMargin(value.right))
            style.setIconMarginBottom(logicalMargin(value.bottom))
        }
        if let value = appearance.textMargins {
            style.setTextMarginLeft(logicalMargin(value.left))
            style.setTextMarginTop(logicalMargin(value.top))
            style.setTextMarginRight(logicalMargin(value.right))
            style.setTextMarginBottom(logicalMargin(value.bottom))
        }
    }

    private static func logicalMargin(_ value: CGFloat) -> Int32 {
        guard value.isFinite else { return 0 }
        return Int32(min(256, max(0, value)).rounded())
    }

    private static func sdkColor(_ color: UIColor) -> YBColor? {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        color.getRed(&r, green: &g, blue: &b, alpha: &a)
        return YBColor(r: UInt8((min(1, max(0, r)) * 255).rounded()),
                       g: UInt8((min(1, max(0, g)) * 255).rounded()),
                       b: UInt8((min(1, max(0, b)) * 255).rounded()),
                       a: UInt8((min(1, max(0, a)) * 255).rounded()))
    }

    private static func makeFilter(_ filter: Filter) -> YBNavigationAlertFilter? {
        guard !filter.isEmpty, let result = YBNavigationAlertFilter() else { return nil }
        if let codes = filter.codes { result.setCodes(intVector(codes)) }
        if let categories = filter.categories { result.setCategories(intVector(categories)) }
        if let min = filter.minRemainingDistance { result.setMinRemainingDistance(min) }
        if let max = filter.maxRemainingDistance { result.setMaxRemainingDistance(max) }
        return result
    }

    private static func intVector(_ values: [Int32]) -> YBIntVector? {
        let vector = YBIntVector()
        values.forEach { vector?.add($0) }
        return vector
    }

    /// Kod ve kategori stillerinin ortak görünüm ayarları.
    private static func makeBaseStyle(carPlay: Bool) -> YBNavigationAlertStyle? {
        let style = YBNavigationAlertStyle()
        style?.setBackgroundColor(badgeColor)
        style?.setBorderColor(borderColor)
        style?.setBorderWidth(borderWidth)
        style?.setIconSize(carPlay ? carPlayIconSize : iconSize)
        style?.setTextVisible(false)
        style?.setPinVisible(true)
        if let screenSize = YBBillboardScaling(rawValue: 1) { style?.setScalingMode(screenSize) }
        return style
    }

    private static func makeHazardStyle() -> YBNavigationAlertStyle? {
        let style = YBNavigationAlertStyle()
        style?.setBackgroundColor(hazardColor)
        return style
    }

    /// Levhalar kartsız çizilir; haritadan ayrışmayı beyaz kenar ve gölge sağlar.
    private static func makeSignStyle(icon: YBBitmap) -> YBNavigationAlertStyle? {
        let style = YBNavigationAlertStyle()
        style?.setIcon(icon)
        style?.setBackgroundColor(clearColor)
        style?.setIconOutlineVisible(true)
        return style
    }

    private static func makeEnforcementStyle(icon: YBBitmap) -> YBNavigationAlertStyle? {
        let style = YBNavigationAlertStyle()
        style?.setIcon(icon)
        style?.setBackgroundColor(enforcementColor)
        return style
    }

    private static func trafficLightImage() -> UIImage {
        let width: CGFloat = 50
        let size = CGSize(width: width, height: width * 2.2)
        let lampDiameter = width * 0.56
        let lampColors = [
            UIColor(red: 0.95, green: 0.42, blue: 0.33, alpha: 1),
            UIColor(red: 0.98, green: 0.80, blue: 0.25, alpha: 1),
            UIColor(red: 0.30, green: 0.78, blue: 0.30, alpha: 1)
        ]
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2
        return UIGraphicsImageRenderer(size: size, format: format).image { _ in
            UIColor(red: 0.13, green: 0.14, blue: 0.16, alpha: 1).setFill()
            UIBezierPath(roundedRect: CGRect(origin: .zero, size: size), cornerRadius: width * 0.3).fill()
            for (index, color) in lampColors.enumerated() {
                let centerY = size.height * (0.21 + 0.29 * CGFloat(index))
                color.setFill()
                UIBezierPath(ovalIn: CGRect(x: (width - lampDiameter) / 2, y: centerY - lampDiameter / 2,
                                            width: lampDiameter, height: lampDiameter)).fill()
            }
        }
    }

    /// Levhayı kare tuvale ortalar, etrafına şeklini izleyen beyaz kenar ve gölge ekler.
    private static func squared(_ image: UIImage) -> UIImage {
        let side = iconCanvasSide
        let target = side * signFillRatio
        let factor = min(target / max(image.size.width, 1), target / max(image.size.height, 1))
        let size = CGSize(width: image.size.width * factor, height: image.size.height * factor)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: format)
        let signRect = CGRect(x: (side - size.width) / 2, y: (side - size.height) / 2,
                              width: size.width, height: size.height)
        let silhouette = image.withTintColor(.white, renderingMode: .alwaysOriginal)
        let outline = side * outlineRatio
        return renderer.image { context in
            let cgContext = context.cgContext
            // Kenar tek katmanda çizilir ki gölge yalnız dış hatta düşsün.
            cgContext.setShadow(offset: CGSize(width: 0, height: side * 0.02),
                                blur: side * 0.06,
                                color: UIColor.black.withAlphaComponent(0.35).cgColor)
            cgContext.beginTransparencyLayer(auxiliaryInfo: nil)
            for step in 0..<outlineSteps {
                let angle = CGFloat(step) / CGFloat(outlineSteps) * 2 * .pi
                silhouette.draw(in: signRect.offsetBy(dx: cos(angle) * outline, dy: sin(angle) * outline))
            }
            cgContext.endTransparencyLayer()
            cgContext.setShadow(offset: .zero, blur: 0, color: nil)
            image.draw(in: signRect)
        }
    }
}
