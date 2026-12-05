import UIKit
import YolbilMobileSDK

/// Modern marker icon generator
class ModernMarkerIcon {
    
    /// Creates a modern pin-style marker icon
    static func createPinIcon(color: UIColor, size: CGFloat = 40.0) -> UIImage? {
        let iconSize = CGSize(width: size, height: size * 1.3) // Pin shape is taller
        let pinSize = CGSize(width: size * 0.8, height: size)
        
        UIGraphicsBeginImageContextWithOptions(iconSize, false, 0)
        defer { UIGraphicsEndImageContext() }
        
        guard let context = UIGraphicsGetCurrentContext() else { return nil }
        
        // Pin body (circle at top)
        let circleRadius = pinSize.width * 0.35
        let circleCenter = CGPoint(x: iconSize.width / 2, y: circleRadius + 6)
        
        // Shadow
        context.saveGState()
        context.setShadow(offset: CGSize(width: 0, height: 2), blur: 4, color: UIColor.black.withAlphaComponent(0.3).cgColor)
        
        // Pin shape path
        let pinPath = UIBezierPath()
        
        // Circle part
        pinPath.addArc(withCenter: circleCenter, radius: circleRadius, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        
        // Bottom point - pin'in tam alt ucu (anchor point için kritik)
        let bottomPoint = CGPoint(x: iconSize.width / 2, y: iconSize.height - 2) // Bottom edge için 2px margin
        pinPath.move(to: CGPoint(x: circleCenter.x - circleRadius * 0.4, y: circleCenter.y + circleRadius * 0.8))
        pinPath.addLine(to: bottomPoint)
        pinPath.addLine(to: CGPoint(x: circleCenter.x + circleRadius * 0.4, y: circleCenter.y + circleRadius * 0.8))
        pinPath.close()
        
        // Fill with gradient
        color.setFill()
        pinPath.fill()
        
        context.restoreGState()
        
        // Inner circle (white)
        let innerCircleRadius = circleRadius * 0.4
        let innerCirclePath = UIBezierPath(arcCenter: circleCenter, radius: innerCircleRadius, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        UIColor.white.setFill()
        innerCirclePath.fill()
        
        // Highlight effect
        let highlightPath = UIBezierPath(arcCenter: CGPoint(x: circleCenter.x - circleRadius * 0.3, y: circleCenter.y - circleRadius * 0.3), radius: circleRadius * 0.2, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        UIColor.white.withAlphaComponent(0.6).setFill()
        highlightPath.fill()
        
        return UIGraphicsGetImageFromCurrentImageContext()
    }
    
    /// Creates a modern circle marker icon
    static func createCircleIcon(color: UIColor, size: CGFloat = 32.0) -> UIImage? {
        let iconSize = CGSize(width: size, height: size)
        
        UIGraphicsBeginImageContextWithOptions(iconSize, false, 0)
        defer { UIGraphicsEndImageContext() }
        
        guard let context = UIGraphicsGetCurrentContext() else { return nil }
        
        let center = CGPoint(x: iconSize.width / 2, y: iconSize.height / 2)
        let radius = size * 0.4
        
        // Shadow
        context.saveGState()
        context.setShadow(offset: CGSize(width: 0, height: 1), blur: 3, color: UIColor.black.withAlphaComponent(0.25).cgColor)
        
        // Outer circle
        let outerCircle = UIBezierPath(arcCenter: center, radius: radius, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        color.setFill()
        outerCircle.fill()
        
        context.restoreGState()
        
        // Inner circle (white)
        let innerCircle = UIBezierPath(arcCenter: center, radius: radius * 0.5, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        UIColor.white.setFill()
        innerCircle.fill()
        
        // Border
        let borderCircle = UIBezierPath(arcCenter: center, radius: radius, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        borderCircle.lineWidth = 2
        UIColor.white.setStroke()
        borderCircle.stroke()
        
        return UIGraphicsGetImageFromCurrentImageContext()
    }
    
    /// Creates a modern location dot icon (GPS style)
    static func createLocationDotIcon(color: UIColor, size: CGFloat = 24.0) -> UIImage? {
        let iconSize = CGSize(width: size, height: size)
        
        UIGraphicsBeginImageContextWithOptions(iconSize, false, 0)
        defer { UIGraphicsEndImageContext() }
        
        guard let context = UIGraphicsGetCurrentContext() else { return nil }
        
        let center = CGPoint(x: iconSize.width / 2, y: iconSize.height / 2)
        let radius = size * 0.45
        
        // Outer ring (pulse effect)
        let outerRing = UIBezierPath(arcCenter: center, radius: radius, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        color.withAlphaComponent(0.3).setFill()
        outerRing.fill()
        
        // Main dot
        let mainDot = UIBezierPath(arcCenter: center, radius: radius * 0.6, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        color.setFill()
        mainDot.fill()
        
        // Inner dot (bright)
        let innerDot = UIBezierPath(arcCenter: center, radius: radius * 0.3, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        UIColor.white.setFill()
        innerDot.fill()
        
        return UIGraphicsGetImageFromCurrentImageContext()
    }
    
    static func createNumberedIcon(number: Int, color: UIColor, size: CGFloat = 64.0) -> UIImage? {
        createNumberedIcon(text: "\(number)", color: color, size: size)
    }

    static func createNumberedIcon(text: String, color: UIColor, size: CGFloat = 64.0) -> UIImage? {
        let iconSize = CGSize(width: size, height: size)

        UIGraphicsBeginImageContextWithOptions(iconSize, false, 0)
        defer { UIGraphicsEndImageContext() }

        guard UIGraphicsGetCurrentContext() != nil else { return nil }

        let center = CGPoint(x: size / 2, y: size / 2)
        let radius = size / 2 - size * 0.06

        let circle = UIBezierPath(arcCenter: center, radius: radius, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        color.setFill()
        circle.fill()

        let border = UIBezierPath(arcCenter: center, radius: radius, startAngle: 0, endAngle: 2 * .pi, clockwise: true)
        border.lineWidth = size * 0.09
        UIColor.white.setStroke()
        border.stroke()

        let fontSize = size * 0.42
        let attributes: [NSAttributedString.Key: Any] = [
            .font: UIFont.systemFont(ofSize: fontSize, weight: .bold),
            .foregroundColor: UIColor.white
        ]
        let textSize = (text as NSString).size(withAttributes: attributes)
        let textRect = CGRect(
            x: center.x - textSize.width / 2,
            y: center.y - textSize.height / 2,
            width: textSize.width,
            height: textSize.height
        )
        (text as NSString).draw(in: textRect, withAttributes: attributes)

        return UIGraphicsGetImageFromCurrentImageContext()
    }

    /// Converts UIImage to YBBitmap for use with YolbilMobileSDK
    static func createYBBitmap(from image: UIImage) -> YBBitmap? {
        return YBBitmapUtils.createBitmap(from: image)
    }
}

/// Marker icon types
enum MarkerIconType {
    case defaultIcon    // SDK default marker
    case pin           // Modern pin-style marker
    case circle        // Modern circle marker
    case locationDot   // GPS-style location dot
}

/// Marker style configuration
struct MarkerStyle {
    let color: MarkerColor
    let size: Float
    let iconType: MarkerIconType
    
    static let `default` = MarkerStyle(color: .red, size: 32.0, iconType: .defaultIcon)
    static let longPress = MarkerStyle(color: .modernBlue, size: 36.0, iconType: .pin)
    static let modern = MarkerStyle(color: .modernRed, size: 40.0, iconType: .pin)
    static let location = MarkerStyle(color: .modernGreen, size: 32.0, iconType: .circle)
    static let destination = MarkerStyle(color: .modernRed, size: 40.0, iconType: .pin)
}

/// Marker colors
enum MarkerColor {
    case red
    case blue
    case green
    case orange
    case purple
    
    // Modern gradient colors
    case modernRed
    case modernBlue
    case modernGreen
    case modernOrange
    case modernPurple
    case modernTeal
    case modernPink
    
    var rgbValue: (r: Float, g: Float, b: Float, a: Float) {
        switch self {
        // Classic colors
        case .red:
            return (1.0, 0.0, 0.0, 1.0)
        case .blue:
            return (0.0, 0.5, 1.0, 1.0)
        case .green:
            return (0.0, 0.8, 0.0, 1.0)
        case .orange:
            return (1.0, 0.6, 0.0, 1.0)
        case .purple:
            return (0.6, 0.0, 0.8, 1.0)
            
        // Modern gradient colors (iOS-inspired)
        case .modernRed:
            return (1.0, 0.231, 0.188, 1.0) // SF Red
        case .modernBlue:
            return (0.0, 0.478, 1.0, 1.0) // SF Blue
        case .modernGreen:
            return (0.204, 0.78, 0.349, 1.0) // SF Green
        case .modernOrange:
            return (1.0, 0.584, 0.0, 1.0) // SF Orange
        case .modernPurple:
            return (0.686, 0.322, 0.871, 1.0) // SF Purple
        case .modernTeal:
            return (0.353, 0.784, 0.98, 1.0) // SF Teal
        case .modernPink:
            return (1.0, 0.176, 0.333, 1.0) // SF Pink
        }
    }
    
    var uiColor: UIColor {
        let rgb = self.rgbValue
        return UIColor(red: CGFloat(rgb.r), green: CGFloat(rgb.g), blue: CGFloat(rgb.b), alpha: CGFloat(rgb.a))
    }
}

