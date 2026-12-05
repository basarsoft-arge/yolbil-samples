import Foundation

enum IconPrefs {
    private static let key = "blue_dot_icon_type"
    private static let keyCustomModelPath = "custom_model_path"
    private static let keyCustomModelId = "custom_model_id"
    private static let keyCustomModelScale = "custom_model_scale"

    static let typeCar = 0
    static let typeTruck = 1
    static let typeWalk = 2
    static let typeCustom = 1000

    static let changedNotification = Notification.Name("BlueDotIconChanged")

    private static var defaults: UserDefaults { .standard }

    static func get() -> Int {
        guard defaults.object(forKey: key) != nil else { return typeWalk }
        return defaults.integer(forKey: key)
    }

    static func set(_ value: Int) {
        defaults.set(value, forKey: key)
        if value != typeCustom {
            defaults.removeObject(forKey: keyCustomModelId)
            defaults.removeObject(forKey: keyCustomModelPath)
            defaults.removeObject(forKey: keyCustomModelScale)
        }
        NotificationCenter.default.post(name: changedNotification, object: nil)
    }

    static func setCustomModel(modelId: String, filePath: String, scale: Float?) {
        defaults.set(typeCustom, forKey: key)
        defaults.set(modelId, forKey: keyCustomModelId)
        defaults.set(filePath, forKey: keyCustomModelPath)
        if let scale {
            defaults.set(scale, forKey: keyCustomModelScale)
        } else {
            defaults.removeObject(forKey: keyCustomModelScale)
        }
        NotificationCenter.default.post(name: changedNotification, object: nil)
    }

    static func getCustomModelPath() -> String? {
        defaults.string(forKey: keyCustomModelPath)
    }

    static func getCustomModelId() -> String? {
        defaults.string(forKey: keyCustomModelId)
    }

    static func getCustomModelScale() -> Float? {
        guard defaults.object(forKey: keyCustomModelScale) != nil else { return nil }
        return defaults.float(forKey: keyCustomModelScale)
    }

    static func isCustomSelection(_ selection: Int) -> Bool {
        selection == typeCustom
    }

    static func resIdFor(_ type: Int) -> MapService.BlueDotVariant {
        switch type {
        case typeCar: return .car
        case typeTruck: return .truck
        case typeCustom: return .car
        default: return .walk
        }
    }

    static func modelResIdFor(_ type: Int) -> String? {
        switch type {
        case typeCar: return "ferrari360.nml"
        case typeTruck: return "milktruck.nml"
        default: return nil
        }
    }

    static func modelScaleFor(_ type: Int) -> Float {
        switch type {
        case typeCar: return 1900
        case typeTruck: return 66
        case typeWalk: return 5
        default: return 0.35
        }
    }
}
