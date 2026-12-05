//
//  MapRenderPolicy.swift
//  Yolbil Navigasyon
//

/// Telefon ve CarPlay haritasının çizip çizmeyeceğine karar verir.
enum MapRenderPolicy {
    static func phone(sceneActive: Bool, mapVisible: Bool, carPlayMapActive: Bool) -> Bool {
        sceneActive && mapVisible && !carPlayMapActive
    }

    static func carPlay(sceneActive: Bool, templateVisible: Bool, mapViewVisible: Bool, mapReady: Bool) -> Bool {
        sceneActive && templateVisible && mapViewVisible && mapReady
    }
}
