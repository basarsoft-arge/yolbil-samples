//
//  AppColors.swift
//  Yolbil Navigasyon
//
//  Android `ui/theme/AppColor.kt` paletinin iOS karşılığı.
//

import SwiftUI

enum AppColors {

    // MARK: - Primary
    static let primary50  = dynamic(light: 0xEDF3F9, dark: 0x1B2D3E)
    static let primary100 = dynamic(light: 0xE1ECF7, dark: 0x243E57)
    static let primary200 = dynamic(light: 0xC6DDF1, dark: 0x315575)
    static let primary300 = dynamic(light: 0x9FC6E8, dark: 0x3E6D94)
    static let primary400 = dynamic(light: 0x5D9BCD, dark: 0x397AB0)
    static let primary500 = dynamic(light: 0x1D639E, dark: 0x245C8E)
    static let primary600 = dynamic(light: 0x1A5688, dark: 0x1C4B76)
    static let primary700 = dynamic(light: 0x174870, dark: 0x163C5F)
    static let primary800 = dynamic(light: 0x153D5E, dark: 0x9DC7EB)
    static let primary900 = dynamic(light: 0x122F49, dark: 0xCAE0F4)
    static let primary950 = dynamic(light: 0x102235, dark: 0xE7F2FB)

    static let lime50 = dynamic(light: 0xF7FEE7, dark: 0xF7FEE7)
    static let lime700 = dynamic(light: 0x4D7C0F, dark: 0x4D7C0F)

    static let red200 = dynamic(light: 0xFECACA, dark: 0xFECACA)
    static let red600 = dynamic(light: 0xDC2626, dark: 0xDC2626)
    static let red700 = dynamic(light: 0xB91C1C, dark: 0xB91C1C)

    static let green200 = dynamic(light: 0xBBF7D0, dark: 0x14532D)
    static let green500 = dynamic(light: 0x22C55E, dark: 0x16A34A)
    static let blue500 = dynamic(light: 0x3B82F6, dark: 0x2563EB)
    static let red500 = dynamic(light: 0xEF4444, dark: 0xDC2626)
    static let orange500 = dynamic(light: 0xF97316, dark: 0xEA580C)
    static let yellow300 = dynamic(light: 0xFDE047, dark: 0x854D0E)
    static let yellow500 = dynamic(light: 0xEAB308, dark: 0xCA8A04)
    static let lime500 = dynamic(light: 0x84CC16, dark: 0x65A30D)

    // MARK: - Neutral
    static let neutral50  = dynamic(light: 0xF9FBFE, dark: 0x26394B)
    static let neutral100 = dynamic(light: 0xF0F5FA, dark: 0x1B2D3E)
    static let neutral200 = dynamic(light: 0xE3EBF3, dark: 0x344B60)
    static let neutral300 = dynamic(light: 0xD2DEEA, dark: 0x42596F)
    static let neutral400 = dynamic(light: 0x8C9FB1, dark: 0x758A9E)
    static let neutral500 = dynamic(light: 0x687D90, dark: 0x9BAFC1)
    static let neutral600 = dynamic(light: 0x52677B, dark: 0xB2C3D4)
    static let neutral700 = dynamic(light: 0x3C536A, dark: 0xC6D5E3)
    static let neutral800 = dynamic(light: 0x273F55, dark: 0xDFE9F3)
    static let neutral900 = dynamic(light: 0x172F46, dark: 0xEDF4FB)
    static let neutral950 = dynamic(light: 0x102235, dark: 0xF4F8FC)

    /// Konum satırlarını birbirine bağlayan kesikli çizgi.
    static let locationLine = dynamic(light: 0xD4D4D4, dark: 0x525252)


    /// Better-route prompt accept button — primary teal palette doesn't fit here.
    static let betterRouteAcceptFill  = dynamic(light: 0x0A3D91, dark: 0x0A3D91)
    static let betterRouteAcceptTrack = dynamic(light: 0xE8EEF8, dark: 0xE8EEF8)

    /// Android `colors.xml` → `primaryBlue`; ses ayarlarındaki seçim vurgusu.
    static let primaryBlue = dynamic(light: 0x0080C9, dark: 0x0080C9)

    /// Android ses ayarlarındaki seçili kartın arka planı (`0xFFCCF4F9`).
    static let selectedOptionBackground = dynamic(light: 0xCCF4F9, dark: 0xCCF4F9)

    static let materialError = dynamic(light: 0xB3261E, dark: 0xF2B8B5)



    // MARK: - Control palette
    // Android kontrol paletiyle eşleşen gündüz ve gece renkleri.
    static let controlSurface         = dynamic(light: 0xF9FBFE, dark: 0x26394B)
    static let controlForeground      = dynamic(light: 0x172F46, dark: 0xEDF4FB)
    static let controlBorder          = dynamic(light: 0xD2DEEA, dark: 0x42596F)
    static let controlActive          = dynamic(light: 0x1D639E, dark: 0x245C8E)
    static let controlBar             = dynamic(light: 0x122538, dark: 0x112235)
    static let controlCloseBackground = dynamic(light: 0xFCE4E7, dark: 0x482D39)
    static let controlCloseForeground = dynamic(light: 0xB3263C, dark: 0xFFB4BD)
    static let controlAccent          = dynamic(light: 0x1D639E, dark: 0xA1D1FF)
    static let controlMuted           = dynamic(light: 0x52677B, dark: 0xB2C3D4)
    static let controlInset           = dynamic(light: 0xEDF3F9, dark: 0x1B2D3E)

    private static func dynamic(light: UInt32, dark: UInt32) -> Color {
        Color(UIColor { traits in
            traits.userInterfaceStyle == .dark ? UIColor(rgb: dark) : UIColor(rgb: light)
        })
    }
}

private extension UIColor {
    convenience init(rgb: UInt32) {
        self.init(
            red: CGFloat((rgb >> 16) & 0xFF) / 255.0,
            green: CGFloat((rgb >> 8) & 0xFF) / 255.0,
            blue: CGFloat(rgb & 0xFF) / 255.0,
            alpha: 1.0
        )
    }
}
