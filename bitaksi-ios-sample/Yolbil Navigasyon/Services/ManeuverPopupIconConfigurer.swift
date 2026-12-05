import UIKit
import YolbilMobileSDK

private let phoneManeuverIconSize: CGFloat = 14

private func createManeuverPopupIcon(
    assetName: String,
    size: CGFloat
) -> YBBitmap? {
    guard let sourceImage = UIImage(named: assetName)?
        .withTintColor(.white, renderingMode: .alwaysOriginal) else {
        return nil
    }

    let safeSize = max(size, 1)
    let rendererFormat = UIGraphicsImageRendererFormat()
    rendererFormat.opaque = false
    rendererFormat.scale = UIScreen.main.scale

    let image = UIGraphicsImageRenderer(
        size: CGSize(width: safeSize, height: safeSize),
        format: rendererFormat
    ).image { _ in
        let scale = min(safeSize / sourceImage.size.width, safeSize / sourceImage.size.height)
        let drawSize = CGSize(
            width: sourceImage.size.width * scale,
            height: sourceImage.size.height * scale
        )
        let drawRect = CGRect(
            x: (safeSize - drawSize.width) / 2,
            y: (safeSize - drawSize.height) / 2,
            width: drawSize.width,
            height: drawSize.height
        )
        sourceImage.draw(in: drawRect)
    }

    return YBBitmapUtils.createBitmap(from: image)
}

private func maneuverPopupAssetName(for command: YBTurnCommandEnum) -> String {
    switch Int(command.rawValue) {
    case 1, 9:
        return "maneuver_turn_right"
    case 2:
        return "maneuver_turn_right_sharp"
    case 3:
        return "maneuver_turn_far_right"
    case 4:
        return "maneuver_stay_right"
    case 5:
        return "maneuver_continue_right"
    case 6:
        return "maneuver_turn_second_right"
    case 7:
        return "maneuver_turn_third_right"
    case 8:
        return "maneuver_turn_right_at_the_end_of_road"
    case 10, 18:
        return "maneuver_turn_left"
    case 11:
        return "maneuver_turn_left_sharp"
    case 12:
        return "maneuver_turn_far_left"
    case 13:
        return "maneuver_stay_left"
    case 14:
        return "maneuver_continue_left"
    case 15:
        return "maneuver_turn_second_left"
    case 16:
        return "maneuver_turn_third_left"
    case 17:
        return "maneuver_turn_left_at_the_end_of_road"
    case 19:
        return "maneuver_uturn"
    case 20:
        return "maneuver_continue_middle"
    case 21:
        return "maneuver_take_first_exit_on_roundabout"
    case 22:
        return "maneuver_take_second_exit_on_roundabout"
    case 23:
        return "maneuver_take_third_exit_on_roundabout"
    case 24:
        return "maneuver_take_fourth_exit_on_roundabout"
    case 25:
        return "maneuver_take_fifth_exit_on_roundabout"
    case 26:
        return "maneuver_take_sixth_exit_on_roundabout"
    case 33:
        return "maneuver_will_reach_your_destination"
    case 34:
        return "maneuver_reached_your_destination"
    case 51:
        return "maneuver_service_road"
    case 52:
        return "maneuver_underpass"
    case 53:
        return "maneuver_overpass"
    case 54:
        return "maneuver_pedestrian_road"
    case 55:
        return "maneuver_about_the_enter_tunnel"
    case 56:
        return "maneuver_in_tunnel"
    case 57:
        return "maneuver_after_tunnel"
    case 58:
        return "maneuver_exceeded_the_speed_limit"
    default:
        return "maneuver_go_straight"
    }
}

func configurePhoneManeuverPopupIcons(_ builder: YBYolbilNavigationBundleBuilder?) {
    guard let builder else { return }
    configureManeuverPopupIcons(builder, size: phoneManeuverIconSize)
}

private func configureManeuverPopupIcons(
    _ builder: YBYolbilNavigationBundleBuilder,
    size: CGFloat
) {
    var iconCache: [String: YBBitmap] = [:]

    for rawValue in 0...58 {
        guard let command = YBTurnCommandEnum(rawValue: rawValue) else { continue }

        let assetName = maneuverPopupAssetName(for: command)
        let icon = iconCache[assetName] ?? createManeuverPopupIcon(
            assetName: assetName,
            size: size
        )
        guard let icon else { continue }

        iconCache[assetName] = icon
        builder.setManeuverPopupIcon(command, bitmap: icon)
    }
}
