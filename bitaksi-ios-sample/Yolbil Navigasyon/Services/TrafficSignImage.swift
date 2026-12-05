//
//  TrafficSignImage.swift
//  Yolbil Navigasyon
//
//  Android trafik levhalarının görselleri.
//

import UIKit

enum TrafficSignImage {
    private static let cache = NSCache<NSNumber, UIImage>()

    static func image(for code: Int) -> UIImage? {
        guard code >= 0 else { return nil }
        let key = NSNumber(value: code)
        if let cached = cache.object(forKey: key) { return cached }
        guard let source = UIImage(named: "traffic_sign_\(code)") else { return nil }
        let image = cropped(source)
        cache.setObject(image, forKey: key)
        return image
    }

    /// Yalnız 0–70 m içindeki uyarıyı seçer; sınırlar dahildir.
    static func cueAlert(in alerts: [GatewayRoadAlert]) -> GatewayRoadAlert? {
        alerts.first { $0.distance.isFinite && (0...70).contains($0.distance) }
    }

    /// CarPlay başlığını kapatmaması için görsel yüksekliği 18 pt'dir.
    static let cueAttachmentSize = CGSize(width: 64, height: 18)

    static func attributedInstructions(_ variants: [String],
                                       alerts: [GatewayRoadAlert],
                                       enabled: Bool = true) -> [NSAttributedString] {
        guard enabled, let alert = cueAlert(in: alerts), let sign = image(for: alert.code) else { return [] }
        let maximum = cueAttachmentSize
        let factor = min(maximum.width / max(sign.size.width, 1),
                         maximum.height / max(sign.size.height, 1))
        let size = CGSize(width: max(1, sign.size.width * factor),
                          height: max(1, sign.size.height * factor))
        let renderer = UIGraphicsImageRenderer(size: size)
        let scaled = renderer.image { _ in sign.draw(in: CGRect(origin: .zero, size: size)) }
        return variants.map { variant in
            let result = NSMutableAttributedString(string: variant + "  ")
            let attachment = NSTextAttachment()
            attachment.image = scaled
            attachment.bounds = CGRect(x: 0, y: -3, width: size.width, height: size.height)
            result.append(NSAttributedString(attachment: attachment))
            return result
        }
    }

    private static func cropped(_ source: UIImage) -> UIImage {
        guard let cgImage = source.cgImage else { return source }
        let width = cgImage.width
        let height = cgImage.height
        let bytesPerRow = width * 4
        var pixels = [UInt8](repeating: 0, count: bytesPerRow * height)
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        let bitmap = CGBitmapInfo.byteOrder32Big.rawValue |
            CGImageAlphaInfo.premultipliedLast.rawValue
        guard let context = CGContext(data: &pixels, width: width, height: height,
                                      bitsPerComponent: 8, bytesPerRow: bytesPerRow,
                                      space: colorSpace, bitmapInfo: bitmap) else { return source }
        // Bağlam çevrilmez: bellek ve `cropping(to:)` satırları üstten sayar.
        context.draw(cgImage, in: CGRect(x: 0, y: 0, width: width, height: height))

        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for y in 0..<height {
            for x in 0..<width where pixels[y * bytesPerRow + x * 4 + 3] != 0 {
                left = min(left, x)
                top = min(top, y)
                right = max(right, x)
                bottom = max(bottom, y)
            }
        }
        guard right >= left, bottom >= top else { return source }
        let bounds = CGRect(x: max(0, left - 1), y: max(0, top - 1),
                            width: min(width - max(0, left - 1), right - max(0, left - 1) + 2),
                            height: min(height - max(0, top - 1), bottom - max(0, top - 1) + 2))
        guard let cropped = cgImage.cropping(to: bounds) else { return source }
        return UIImage(cgImage: cropped, scale: source.scale, orientation: source.imageOrientation)
    }
}
