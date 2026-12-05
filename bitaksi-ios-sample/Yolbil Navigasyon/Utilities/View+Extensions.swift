import SwiftUI

// MARK: - View Extension for Safe Presentation Detents
extension View {
    @ViewBuilder
    func safePresentationDetents() -> some View {
        if #available(iOS 16.0, *) {
            self.presentationDetents([.medium, .large])
        } else {
            self
        }
    }

    @ViewBuilder
    func poiResultsDetents() -> some View {
        if #available(iOS 16.0, *) {
            self.presentationDetents([.height(140), .medium, .large])
                .presentationDragIndicator(.visible)
        } else {
            self
        }
    }
}

// MARK: - Landscape Bottom Sheet Width
enum LandscapeSheetLayout {
    static let maxWidth: CGFloat = 500
    static let smallPhoneSearchSheetWidth: CGFloat = 370

    static var isTablet: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    private static var isSmallPhone: Bool {
        let size = UIScreen.main.bounds.size
        return !isTablet && max(size.width, size.height) <= 700 && min(size.width, size.height) <= 400
    }

    static func width(isLandscape: Bool, isSearchSheet: Bool = false) -> CGFloat {
        guard isLandscape else { return .infinity }
        return isSearchSheet && isSmallPhone ? smallPhoneSearchSheetWidth : maxWidth
    }
}

// MARK: - Category/POI Icon Support (Supports SF Symbols and Custom Assets)
struct CategoryIconView: View {
    let iconName: String
    var size: CGFloat = 18
    
    var body: some View {
        if UIImage(systemName: iconName) != nil {
            Image(systemName: iconName)
                .font(.system(size: size, weight: .medium))
        } else {
            Image(iconName)
                .renderingMode(.template)
                .resizable()
                .aspectRatio(contentMode: .fit)
                .frame(width: size, height: size)
        }
    }
}

extension UIImage {
    static func categoryIcon(named name: String, pointSize: CGFloat, weight: UIImage.SymbolWeight = .medium) -> UIImage? {
        if let systemImage = UIImage(systemName: name) {
            return systemImage.withConfiguration(UIImage.SymbolConfiguration(pointSize: pointSize, weight: weight))
        } else {
            guard let customImage = UIImage(named: name) else { return nil }
            let size = CGSize(width: pointSize, height: pointSize)
            UIGraphicsBeginImageContextWithOptions(size, false, 0.0)
            customImage.draw(in: CGRect(origin: .zero, size: size))
            let resizedImage = UIGraphicsGetImageFromCurrentImageContext()
            UIGraphicsEndImageContext()
            return resizedImage?.withRenderingMode(.alwaysTemplate)
        }
    }
}

// MARK: - Int Extension for ETA formatting
extension Int {
    /// Formats minutes into "X dk" or "H s M dk" format (e.g. 77 -> "1 s 17 dk")
    func formattedEta() -> String {
        if self < 60 {
            return String(localized: "\(self) dk", bundle: LanguageChangeHelper.bundle)
        } else {
            let hours = self / 60
            let minutes = self % 60
            if minutes == 0 {
                return String(localized: "\(hours) s", bundle: LanguageChangeHelper.bundle)
            } else {
                return String(localized: "\(hours) s \(minutes) dk", bundle: LanguageChangeHelper.bundle)
            }
        }
    }
}

