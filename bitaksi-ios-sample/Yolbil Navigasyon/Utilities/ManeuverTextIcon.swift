//
//  ManeuverTextIcon.swift
//  Yolbil Navigasyon
//
//  Android `getIconForTurkishDirection` karşılığı. Kontrol sırası Android ile
//  aynı olmalıdır; sıra değişirse iki platform aynı talimat için farklı ikon gösterir.
//

import Foundation

func maneuverIconName(forTurkishDirection text: String) -> String {
    if text.ybContains("hafif sağa") { return "maneuver_turn_far_right" }
    if text.ybContains("hafif sola") { return "maneuver_turn_far_left" }

    if text.ybContains("sağa keskin") { return "maneuver_turn_right_sharp" }
    if text.ybContains("sola keskin") { return "maneuver_turn_left_sharp" }
    if text.ybContains("ikinci sağa") { return "maneuver_turn_second_right" }
    if text.ybContains("ikinci sola") { return "maneuver_turn_second_left" }
    if text.ybContains("üçüncü sağa") { return "maneuver_turn_third_right" }
    if text.ybContains("üçüncü sola") { return "maneuver_turn_third_left" }
    if text.ybContains("yol sonunda sağa") { return "maneuver_turn_right_at_the_end_of_road" }
    if text.ybContains("yol sonunda sola") { return "maneuver_turn_left_at_the_end_of_road" }
    if text.ybContains("sağa") { return "maneuver_turn_right" }
    if text.ybContains("sola") { return "maneuver_turn_left" }

    if text.ybContains("sağda kal") { return "maneuver_stay_right" }
    if text.ybContains("solda kal") { return "maneuver_stay_left" }
    if text.ybContains("sağdan devam") { return "maneuver_continue_right" }
    if text.ybContains("soldan devam") { return "maneuver_continue_left" }
    if text.ybContains("ortadan devam") { return "maneuver_continue_middle" }

    if text.ybContains("u dönüşü") { return "maneuver_uturn" }

    if text.ybContains("ilk çıkış") { return "maneuver_take_first_exit_on_roundabout" }
    if text.ybContains("ikinci çıkış") { return "maneuver_take_second_exit_on_roundabout" }
    if text.ybContains("üçüncü çıkış") { return "maneuver_take_third_exit_on_roundabout" }
    if text.ybContains("dördüncü çıkış") { return "maneuver_take_fourth_exit_on_roundabout" }
    if text.ybContains("beşinci çıkış") { return "maneuver_take_fifth_exit_on_roundabout" }
    if text.ybContains("altıncı çıkış") { return "maneuver_take_sixth_exit_on_roundabout" }

    if text.ybContains("düz") { return "maneuver_go_straight" }

    if text.ybContains("tünele gir") { return "maneuver_about_the_enter_tunnel" }
    if text.ybContains("tünel") { return "maneuver_in_tunnel" }
    if text.ybContains("tünel sonrası") { return "maneuver_after_tunnel" }

    if text.ybContains("yaya") { return "maneuver_pedestrian_road" }

    if text.ybContains("altgeçit") || text.ybContains("alt geçit") { return "maneuver_underpass" }
    if text.ybContains("üstgeçit") || text.ybContains("üst geçit") { return "maneuver_overpass" }

    if text.ybContains("servis yolu") { return "maneuver_service_road" }
    if text.ybContains("hız") { return "maneuver_exceeded_the_speed_limit" }

    if text.ybContains("hedefe ulaşıldı") { return "maneuver_reached_your_destination" }
    if text.ybContains("hedefe yaklaş") { return "maneuver_will_reach_your_destination" }

    // Bilinmeyen talimat için yön göstermeyin.
    return "maneuver_none"
}

private extension String {
    /// Kotlin `contains(other, ignoreCase = true)` ile aynı: locale'den bağımsız arama.
    func ybContains(_ other: String) -> Bool {
        range(of: other, options: .caseInsensitive, range: nil, locale: nil) != nil
    }
}
