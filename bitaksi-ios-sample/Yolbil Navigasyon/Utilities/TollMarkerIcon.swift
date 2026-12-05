import UIKit

/// Entry/fixed gates use the toll accent; exit gates use gray.
enum TollMarkerIcon {
    static func createMarkerIcon(isExit: Bool) -> UIImage {
        let size = CGSize(width: 32, height: 32)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2
        return UIGraphicsImageRenderer(size: size, format: format).image { _ in
            UIColor.white.setFill()
            UIBezierPath(ovalIn: CGRect(x: 1, y: 1, width: 30, height: 30)).fill()
            (isExit ? UIColor.gray : UIColor(red: 213 / 255, green: 132 / 255, blue: 14 / 255, alpha: 1)).setFill()
            UIBezierPath(ovalIn: CGRect(x: 3, y: 3, width: 26, height: 26)).fill()
            let attributes: [NSAttributedString.Key: Any] = [
                .font: UIFont.boldSystemFont(ofSize: 20), .foregroundColor: UIColor.white
            ]
            let text = "₺" as NSString
            let measured = text.size(withAttributes: attributes)
            text.draw(at: CGPoint(x: (size.width - measured.width) / 2,
                                  y: (size.height - measured.height) / 2), withAttributes: attributes)
        }
    }

    static func createCardIcon(for booth: TollBooth) -> UIImage? {
        createMarkerIcon(isExit: booth.pointType == .exit)
    }
}
