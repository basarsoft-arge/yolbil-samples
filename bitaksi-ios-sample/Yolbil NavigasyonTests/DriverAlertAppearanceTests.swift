import Testing
import UIKit
import YolbilMobileSDK
@testable import Yolbil_Navigasyon

@Suite(.serialized)
struct DriverAlertAppearanceTests {
    @Test func appearanceReachesNewAndRestoredStyles() throws {
        defer { DriverAlertStyleFactory.resetAppearance() }
        var appearance = DriverAlertStyleFactory.Appearance()
        appearance.pinWidth = 9
        appearance.pinHeight = 21
        appearance.pinColor = .red
        appearance.pinBorderColor = .blue
        appearance.cornerRadius = 4
        appearance.iconMargins = UIEdgeInsets(top: 1, left: 2, bottom: 3, right: 4)
        appearance.textMargins = UIEdgeInsets(top: 5, left: 6, bottom: 7, right: 8)
        appearance.textFontName = "Courier"
        appearance.badgeAnchor = CGPoint(x: 0.25, y: 0.75)
        DriverAlertStyleFactory.setAppearance(appearance)
        let styles = DriverAlertStyleFactory.makeStyles()
        let style = try #require(styles.general)
        #expect(style.getPinWidth() == 9)
        #expect(style.getPinHeight() == 21)
        #expect(style.getPinColor()?.getR() == 255)
        #expect(style.getPinBorderColor()?.getB() == 255)
        #expect(style.getCornerRadius() == 4)
        #expect(style.getIconMarginTop() == 1)
        #expect(style.getIconMarginLeft() == 2)
        #expect(style.getIconMarginBottom() == 3)
        #expect(style.getIconMarginRight() == 4)
        #expect(style.getTextMarginTop() == 5)
        #expect(style.getTextMarginLeft() == 6)
        #expect(style.getTextMarginBottom() == 7)
        #expect(style.getTextMarginRight() == 8)
        #expect(style.getTextFontName() == "Courier")
        #expect(style.getBadgeAnchorX() == 0.25)
        #expect(style.getBadgeAnchorY() == 0.75)
        DriverAlertStyleFactory.resetAppearance()
        let restored = try #require(DriverAlertStyleFactory.makeStyles().general)
        #expect(!restored.hasCornerRadius())
        #expect(restored.isPinVisible())
        #expect(restored.getIconSize() == 34)
        #expect(DriverAlertStyleFactory.makeStyles(carPlay: true).general?.getIconSize() == 42)
    }

    @Test func codeArtworkCanDisableAndRestoreInheritance() throws {
        defer { DriverAlertStyleFactory.resetAppearance() }
        let image = UIGraphicsImageRenderer(size: CGSize(width: 20, height: 10)).image { context in
            UIColor.red.setFill()
            context.fill(CGRect(x: 0, y: 0, width: 20, height: 10))
        }
        var general = DriverAlertStyleFactory.Appearance()
        general.badgeImage = .image(image)
        DriverAlertStyleFactory.setAppearance(general)
        var code = DriverAlertStyleFactory.Appearance()
        code.badgeImage = .none
        code.pinImage = .image(image)
        DriverAlertStyleFactory.setCodeAppearance(code, code: 999)
        let styles = DriverAlertStyleFactory.makeStyles()
        #expect(styles.general?.getBadgeImage() != nil)
        #expect(styles.codes[999]?.hasBadgeImage() == true)
        #expect(styles.codes[999]?.getBadgeImage() == nil)
        #expect(styles.codes[999]?.getPinImage() != nil)
        DriverAlertStyleFactory.setCodeAppearance(nil, code: 999)
        #expect(DriverAlertStyleFactory.makeStyles().codes[999] == nil)
    }
}
