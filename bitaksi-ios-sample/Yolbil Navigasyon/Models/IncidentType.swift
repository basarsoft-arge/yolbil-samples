import SwiftUI

enum IncidentType: String, CaseIterable, Identifiable {
    case accident
    case roadWork
    case police
    case slowdown
    case laneClosed
    case objectOnRoad
    case breakdown

    var id: String { rawValue }

    var title: String {
        switch self {
        case .accident: return String(localized: "Kaza", bundle: LanguageChangeHelper.bundle)
        case .roadWork: return String(localized: "Yol Çalışması", bundle: LanguageChangeHelper.bundle)
        case .police: return String(localized: "Çevirme", bundle: LanguageChangeHelper.bundle)
        case .slowdown: return String(localized: "Yavaşlama", bundle: LanguageChangeHelper.bundle)
        case .laneClosed: return String(localized: "Kapalı Şerit", bundle: LanguageChangeHelper.bundle)
        case .objectOnRoad: return String(localized: "Yolda Nesne", bundle: LanguageChangeHelper.bundle)
        case .breakdown: return String(localized: "Arızalı Araç", bundle: LanguageChangeHelper.bundle)
        }
    }

    var iconSystemName: String {
        switch self {
        case .accident: return "exclamationmark.octagon.fill"
        case .roadWork: return "hammer.fill"
        case .police: return "shield.fill"
        case .slowdown: return "speedometer"
        case .laneClosed: return "nosign"
        case .objectOnRoad: return "exclamationmark.triangle.fill"
        case .breakdown: return "car.fill"
        }
    }

    var iconAssetName: String {
        switch self {
        case .accident: return "ic_incident_accident"
        case .roadWork: return "ic_incident_road_work"
        case .police: return "ic_incident_police"
        case .slowdown: return "ic_incident_road_work"
        case .laneClosed: return "ic_incident_lane_closed"
        case .objectOnRoad: return "ic_incident_object_on_road"
        case .breakdown: return "ic_incident_breakdown"
        }
    }

    var accentColor: Color {
        switch self {
        case .accident: return AppColors.red500
        case .roadWork: return AppColors.orange500
        case .police: return AppColors.blue500
        case .slowdown: return AppColors.yellow500
        case .laneClosed: return AppColors.primary500
        case .objectOnRoad: return AppColors.lime500
        case .breakdown: return AppColors.yellow500
        }
    }

    var iconBackgroundColor: Color {
        accentColor.opacity(0.18)
    }

    var apiIssueType: Int { 30 }

    var apiDescription: String {
        switch self {
        case .accident: return "[SITUATION] Traffic accident on the road"
        case .roadWork: return "[SITUATION] Road maintenance or construction work"
        case .police: return "[SITUATION] Police checkpoint or control"
        case .slowdown: return "[SITUATION] Traffic is slowing down ahead"
        case .laneClosed: return "[SITUATION] One or more lanes are closed"
        case .objectOnRoad: return "[SITUATION] Object detected on the road"
        case .breakdown: return "[SITUATION] Broken-down vehicle on the road"
        }
    }
}
