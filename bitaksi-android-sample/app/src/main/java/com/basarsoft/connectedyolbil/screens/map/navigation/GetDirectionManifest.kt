package com.basarsoft.connectedyolbil.screens.map.navigation

// Navigasyon komutlarını ikon ve animasyon kaynaklarına eşleyen yardımcıları içerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.support.locale.LocalizationManager
import com.basarsoft.yolbil.navigation.NavigationTextResolver
import com.basarsoft.yolbil.navigation.TurnCommandEnum

// Dinamik simge seçimi fonksiyonu
// modifier: Gateway manevrasının yönü ("slight_right", "left" vb.);
// yalnızca taraf bilgisi gereken manevralarda (otoyol giriş/çıkış) kullanılır.
@DrawableRes
fun getIconForDirection(direction: String, modifier: String = ""): Int {
    return when {
        direction.contains("CONTINUE_NAMED_ROAD", true) || direction.contains("CONTINUE_ONTO", true) -> R.drawable.go_straight

        direction.contains("TURN_SLIGHT_RIGHT", true) -> R.drawable.turn_far_right
        direction.contains("TURN_SLIGHT_LEFT", true) -> R.drawable.turn_far_left
        direction.contains("FERRY", true) -> R.drawable.ic_ferry
        direction.contains("ENTER_SERVICE_AREA", true) -> R.drawable.service_road
        // Yön bilgisi yoksa sağdan trafik gereği sağ varsayılır.
        direction.contains("ENTER_MOTORWAY", true) ->
            if (modifier.contains("left", true)) R.drawable.enter_motorway_left else R.drawable.enter_motorway_right
        direction.contains("LEAVE_MOTORWAY", true) ->
            if (modifier.contains("left", true)) R.drawable.leave_motorway_left else R.drawable.leave_motorway_right
        direction.contains("ROUNDABOUT", true) && !listOf("FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH", "SIXTH").any { direction.contains("TAKE_${it}_EXIT", true) } -> R.drawable.ic_roundabout

        // Sağa dönüş komutları
        direction.contains("TURN_RIGHT_SHARP", true) -> R.drawable.turn_right_sharp
        direction.contains("TURN_FAR_RIGHT", true) -> R.drawable.turn_far_right
        direction.contains("TURN_SECOND_RIGHT", true) -> R.drawable.turn_second_right
        direction.contains("TURN_THIRD_RIGHT", true) -> R.drawable.turn_third_right
        direction.contains("TURN_RIGHT_AT_THE_END_OF_ROAD", true) -> R.drawable.turn_right_at_the_end_of_road
        direction.contains("TURN_RIGHT", true) -> R.drawable.turn_right

        // Sola dönüş komutları
        direction.contains("TURN_LEFT_SHARP", true) -> R.drawable.turn_left_sharp
        direction.contains("TURN_FAR_LEFT", true) -> R.drawable.turn_far_left
        direction.contains("TURN_SECOND_LEFT", true) -> R.drawable.turn_second_left
        direction.contains("TURN_THIRD_LEFT", true) -> R.drawable.turn_third_left
        direction.contains("TURN_LEFT_AT_THE_END_OF_ROAD", true) -> R.drawable.turn_left_at_the_end_of_road
        direction.contains("TURN_LEFT", true) -> R.drawable.turn_left

        // Dönel kavşak çıkışları
        direction.contains("TAKE_FIRST_EXIT_ON_ROUNDABOUT", true) -> R.drawable.take_first_exit_on_roundabout
        direction.contains("TAKE_SECOND_EXIT_ON_ROUNDABOUT", true) -> R.drawable.take_second_exit_on_roundabout
        direction.contains("TAKE_THIRD_EXIT_ON_ROUNDABOUT", true) -> R.drawable.take_third_exit_on_roundabout
        direction.contains("TAKE_FOURTH_EXIT_ON_ROUNDABOUT", true) -> R.drawable.take_fourth_exit_on_roundabout
        direction.contains("TAKE_FIFTH_EXIT_ON_ROUNDABOUT", true) -> R.drawable.take_fifth_exit_on_roundabout
        direction.contains("TAKE_SIXTH_EXIT_ON_ROUNDABOUT", true) -> R.drawable.take_sixth_exit_on_roundabout

        // Düz git / devam et
        direction.contains("GO_STRAIGHT", true) -> R.drawable.go_straight
        direction.contains("CONTINUE_MIDDLE", true) -> R.drawable.continue_middle
        direction.contains("STAY_LEFT", true) -> R.drawable.stay_left
        direction.contains("STAY_RIGHT", true) -> R.drawable.stay_right
        direction.contains("CONTINUE_LEFT", true) -> R.drawable.continue_left
        direction.contains("CONTINUE_RIGHT", true) -> R.drawable.continue_right

        // Tünel geçişleri
        direction.contains("IN_TUNNEL", true) -> R.drawable.in_tunnel
        direction.contains("ABOUT_THE_ENTER_TUNNEL", true) -> R.drawable.about_the_enter_tunnel
        direction.contains("AFTER_TUNNEL", true) -> R.drawable.after_tunnel

        // U dönüşü
        direction.contains("UTURN", true) -> R.drawable.uturn

        // Diğer
        direction.contains("REACHED_YOUR_DESTINATION", true) -> R.drawable.reached_your_destination
        direction.contains("WILL_REACH_YOUR_DESTINATION", true) -> R.drawable.will_reach_your_destination
        direction.contains("PEDESTRIAN_ROAD", true) -> R.drawable.pedestrian_road
        direction.contains("OVERPASS", true) -> R.drawable.overpass
        direction.contains("UNDERPASS", true) -> R.drawable.underpass
        direction.contains("EXCEEDED_THE_SPEED_LIMIT", true) -> R.drawable.exceeded_the_speed_limit
        direction.contains("SERVICE_ROAD", true) -> R.drawable.service_road

        // Varsayılan
        else -> R.drawable.ic_no_maneuver
    }
}


@Composable
fun getLottieAnimForDirection(command: String): Int? {
    return when {
        command.contains("TURN_RIGHT", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_RIGHT_SHARP", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_FAR_RIGHT", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_SECOND_RIGHT", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_THIRD_RIGHT", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_RIGHT_AT_THE_END_OF_ROAD", ignoreCase = true) -> R.raw.turn_right

        command.contains("TURN_LEFT", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_LEFT_SHARP", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_FAR_LEFT", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_SECOND_LEFT", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_THIRD_LEFT", ignoreCase = true) ||
                command.contains("TURN_COMMAND_TURN_LEFT_AT_THE_END_OF_ROAD", ignoreCase = true) -> R.raw.turn_left

        //  command.contains("TURN_COMMAND_STAY_RIGHT", ignoreCase = true) ||
        //          command.contains("TURN_COMMAND_STAY_LEFT", ignoreCase = true) ||
        //          command.contains("TURN_COMMAND_CONTINUE_LEFT", ignoreCase = true) -> R.raw.stay_left
//
        //  command.contains("TURN_COMMAND_CONTINUE_RIGHT", ignoreCase = true) -> R.raw.stay_right

        command.contains("GO_STRAIGHT", ignoreCase = true) ||
                command.contains("TURN_COMMAND_CONTINUE_MIDDLE", ignoreCase = true) -> R.raw.go_straight

        //  command.contains("TURN_COMMAND_TURN_1_OCLOCK", ignoreCase = true) ||
        //          command.contains("TURN_COMMAND_TURN_2_OCLOCK", ignoreCase = true) -> R.raw.slightly_right
//
        //  command.contains("TURN_COMMAND_TURN_10_OCLOCK", ignoreCase = true) ||
        //          command.contains("TURN_COMMAND_TURN_11_OCLOCK", ignoreCase = true) -> R.raw.slightly_left
//
        //  command.contains("UTURN", ignoreCase = true) -> R.raw.uturn
//
        else -> null
    }
}
@Composable
fun getPngIconForDirection(command: String): Int {
    return when {
        // Hafif dönüşler
        command.contains("TURN_1_OCLOCK", ignoreCase = true) ||
                command.contains("TURN_2_OCLOCK", ignoreCase = true) -> R.drawable.turn_far_right

        command.contains("TURN_10_OCLOCK", ignoreCase = true) ||
                command.contains("TURN_11_OCLOCK", ignoreCase = true) -> R.drawable.turn_far_left

        // Sağ / solda kal
        command.contains("STAY_RIGHT", ignoreCase = true) ||
                command.contains("CONTINUE_RIGHT", ignoreCase = true) -> R.drawable.stay_right

        command.contains("STAY_LEFT", ignoreCase = true) ||
                command.contains("CONTINUE_LEFT", ignoreCase = true) -> R.drawable.stay_left

        // U dönüşü
        command.contains("UTURN", ignoreCase = true) -> R.drawable.uturn

        // Roundabout çıkışları
        command.contains("TAKE_FIRST_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> R.drawable.take_first_exit_on_roundabout
        command.contains("TAKE_SECOND_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> R.drawable.take_second_exit_on_roundabout
        command.contains("TAKE_THIRD_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> R.drawable.take_third_exit_on_roundabout
        command.contains("TAKE_FOURTH_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> R.drawable.take_fourth_exit_on_roundabout
        command.contains("TAKE_FIFTH_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> R.drawable.take_fifth_exit_on_roundabout
        command.contains("TAKE_SIXTH_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> R.drawable.take_sixth_exit_on_roundabout

        // Varış
        command.contains("REACHED_YOUR_DESTINATION", ignoreCase = true) -> R.drawable.reached_your_destination

        // Tünel
        command.contains("ABOUT_THE_ENTER_TUNNEL", ignoreCase = true) -> R.drawable.about_the_enter_tunnel
        command.contains("IN_TUNNEL", ignoreCase = true) -> R.drawable.in_tunnel
        command.contains("AFTER_TUNNEL", ignoreCase = true) -> R.drawable.after_tunnel
        command.contains("UNDERPASS", ignoreCase = true) -> R.drawable.underpass

        // Hız aşımı
        command.contains("EXCEEDED_THE_SPEED_LIMIT", ignoreCase = true) -> R.drawable.exceeded_the_speed_limit

        // Düz git
        command.contains("GO_STRAIGHT", ignoreCase = true) ||
                command.contains("CONTINUE_MIDDLE", ignoreCase = true) -> R.drawable.go_straight

        // Sağ dönüş
        command.contains("TURN_RIGHT_SHARP", ignoreCase = true) -> R.drawable.turn_right_sharp
        command.contains("TURN_SECOND_RIGHT", ignoreCase = true) -> R.drawable.turn_second_right
        command.contains("TURN_THIRD_RIGHT", ignoreCase = true) -> R.drawable.turn_third_right
        command.contains("TURN_RIGHT_AT_THE_END_OF_ROAD", ignoreCase = true) -> R.drawable.turn_right_at_the_end_of_road
        command.contains("TURN_RIGHT", ignoreCase = true) -> R.drawable.turn_right

        // Sol dönüş
        command.contains("TURN_LEFT_SHARP", ignoreCase = true) -> R.drawable.turn_left_sharp
        command.contains("TURN_SECOND_LEFT", ignoreCase = true) -> R.drawable.turn_second_left
        command.contains("TURN_THIRD_LEFT", ignoreCase = true) -> R.drawable.turn_third_left
        command.contains("TURN_LEFT_AT_THE_END_OF_ROAD", ignoreCase = true) -> R.drawable.turn_left_at_the_end_of_road
        command.contains("TURN_LEFT", ignoreCase = true) -> R.drawable.turn_left

        // Varsayılan
        else -> R.drawable.ic_no_maneuver
    }
}




/** Use approaching wording only below 500 metres; otherwise include the remaining distance. */
fun getManeuverDisplayText(direction: String, distanceMeters: Double?): String {
    if (direction.contains("ABOUT_THE_ENTER_TUNNEL", ignoreCase = true)) {
        if (distanceMeters == null || !distanceMeters.isFinite() || distanceMeters < 0.0) {
            return MyApplication.instance.getString(R.string.tunnel_entrance)
        }
        if (distanceMeters < 500.0) {
            return MyApplication.instance.getString(R.string.tunnel_entrance_approaching)
        }
        val distanceText = if (distanceMeters >= 1000.0) {
            "${java.text.DecimalFormat("0.#").format(distanceMeters / 1000.0)} km"
        } else {
            "${distanceMeters.toInt()} m"
        }
        return MyApplication.instance.getString(R.string.tunnel_entrance_after_distance, distanceText)
    }
    return getDirectionText(direction)
}

fun getDirectionText(direction: String): String {
    // SDK'nın manevra metni, uygulama dilinde (Localization API; çeviri yoksa Türkçe). Komut adı değilse aşağıdaki tablo.
    TurnCommandEnum.values().firstOrNull { it.name.equals(direction, ignoreCase = true) }?.let { command ->
        val text = LocalizationManager.resolveInAppLanguage(MyApplication.instance) { NavigationTextResolver.getManeuverText(it, command) }
        if (text.isNotEmpty()) return text
    }
    return when {
        direction.contains("TURN_RIGHT_SHARP", true) -> MyApplication.instance.getString(R.string.turn_right_sharp)
        direction.contains("TURN_LEFT_SHARP", true) -> MyApplication.instance.getString(R.string.turn_left_sharp)

        direction.contains("TURN_SLIGHT_RIGHT", true) -> "Hafif sağa dönün"
        direction.contains("TURN_SLIGHT_LEFT", true) -> "Hafif sola dönün"
        direction.contains("BOARD_FERRY", true) -> "Feribota binin"
        direction.contains("LEAVE_FERRY", true) -> "Feribottan inin"
        direction.contains("ENTER_SERVICE_AREA", true) -> "Servis alanına girin"
        direction.contains("ENTER_MOTORWAY", true) -> "Otoyola girin"
        direction.contains("LEAVE_MOTORWAY", true) -> "Otoyoldan çıkın"
        direction.contains("WAYPOINT_ARRIVAL", true) -> "Ara durağa varıyorsunuz"
        direction.contains("DESTINATION_RIGHT", true) -> "Hedefiniz sağda"
        direction.contains("DESTINATION_LEFT", true) -> "Hedefiniz solda"
        direction.contains("CONTINUE_NAMED_ROAD", true) || direction.contains("CONTINUE_ONTO", true) -> "Yolu takip edin"
        direction.contains("ROUNDABOUT", true) -> {
            val ordinals = listOf("FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH", "SIXTH", "SEVENTH", "EIGHTH", "NINTH", "TENTH", "ELEVENTH", "TWELFTH")
            val exit = ordinals.indexOfFirst { direction.contains("TAKE_${it}_EXIT", true) } + 1
            if (exit > 0) "Dönel kavşakta $exit. çıkıştan çıkın" else "Dönel kavşaktan çıkın"
        }

        direction.contains("TURN_RIGHT", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_right)
        direction.contains("TURN_RIGHT_SHARP", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_right_sharp)
        direction.contains("TURN_FAR_RIGHT", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_far_right)
        direction.contains("STAY_RIGHT", ignoreCase = true) -> MyApplication.instance.getString(R.string.stay_right)
        direction.contains("CONTINUE_RIGHT", ignoreCase = true) -> MyApplication.instance.getString(R.string.continue_right)
        direction.contains("TURN_SECOND_RIGHT", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_second_right)
        direction.contains("TURN_THIRD_RIGHT", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_third_right)
        direction.contains("TURN_RIGHT_AT_THE_END_OF_ROAD", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_right_at_the_end_of_road)
        direction.contains("TURN_RIGHT_ONTO_ACCOMODATION", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_right_onto_accomodation)
        direction.contains("TURN_LEFT", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_left)
        direction.contains("TURN_LEFT_SHARP", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_left_sharp)
        direction.contains("TURN_FAR_LEFT", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_far_left)
        direction.contains("STAY_LEFT", ignoreCase = true) -> MyApplication.instance.getString(R.string.stay_left)
        direction.contains("CONTINUE_LEFT", ignoreCase = true) -> MyApplication.instance.getString(R.string.continue_left)
        direction.contains("TURN_SECOND_LEFT", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_second_left)
        direction.contains("TURN_THIRD_LEFT", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_third_left)
        direction.contains("TURN_LEFT_AT_THE_END_OF_ROAD", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_left_at_the_end_of_road)
        direction.contains("TURN_LEFT_ONTO_ACCOMODATION", ignoreCase = true) -> MyApplication.instance.getString(R.string.turn_left_onto_accomodation)
        direction.contains("UTURN", ignoreCase = true) -> MyApplication.instance.getString(R.string.uturn)
        direction.contains("CONTINUE_MIDDLE", ignoreCase = true) -> MyApplication.instance.getString(R.string.continue_middle)
        direction.contains("TAKE_FIRST_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> MyApplication.instance.getString(R.string.take_first_exit_on_roundabout)
        direction.contains("TAKE_SECOND_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> MyApplication.instance.getString(R.string.take_second_exit_on_roundabout)
        direction.contains("TAKE_THIRD_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> MyApplication.instance.getString(R.string.take_third_exit_on_roundabout)
        direction.contains("TAKE_FOURTH_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> MyApplication.instance.getString(R.string.take_fourth_exit_on_roundabout)
        direction.contains("TAKE_FIFTH_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> MyApplication.instance.getString(R.string.take_fifth_exit_on_roundabout)
        direction.contains("TAKE_SIXTH_EXIT_ON_ROUNDABOUT", ignoreCase = true) -> MyApplication.instance.getString(R.string.take_sixth_exit_on_roundabout)
        direction.contains("WILL_REACH_YOUR_DESTINATION", ignoreCase = true) -> MyApplication.instance.getString(R.string.will_reach_your_destination)
        direction.contains("REACHED_YOUR_DESTINATION", ignoreCase = true) -> MyApplication.instance.getString(R.string.reached_your_destination)
        direction.contains("GO_STRAIGHT", ignoreCase = true) -> MyApplication.instance.getString(R.string.go_straight)
        direction.contains("SERVICE_ROAD", ignoreCase = true) -> MyApplication.instance.getString(R.string.service_road)
        direction.contains("UNDERPASS", ignoreCase = true) -> MyApplication.instance.getString(R.string.underpass)
        direction.contains("OVERPASS", ignoreCase = true) -> MyApplication.instance.getString(R.string.overpass)
        direction.contains("PEDESTRIAN_ROAD", ignoreCase = true) -> MyApplication.instance.getString(R.string.pedestrian_road)
        direction.contains("ABOUT_THE_ENTER_TUNNEL", ignoreCase = true) -> MyApplication.instance.getString(R.string.about_the_enter_tunnel)
        direction.contains("IN_TUNNEL", ignoreCase = true) -> MyApplication.instance.getString(R.string.in_tunnel)
        direction.contains("AFTER_TUNNEL", ignoreCase = true) -> MyApplication.instance.getString(R.string.after_tunnel)
        direction.contains("EXCEEDED_THE_SPEED_LIMIT", ignoreCase = true) -> MyApplication.instance.getString(R.string.exceeded_the_speed_limit)
        else -> ""
    }



}




@DrawableRes
fun getIconForTurkishDirection(text: String): Int {
    return when {
        // Hafif dönüşler
        text.contains("hafif sağa", ignoreCase = true) -> R.drawable.turn_far_right
        text.contains("hafif sola", ignoreCase = true) -> R.drawable.turn_far_left

        // Sağ / sol dönüşler
        text.contains("sağa keskin", ignoreCase = true) -> R.drawable.turn_right_sharp
        text.contains("sola keskin", ignoreCase = true) -> R.drawable.turn_left_sharp
        text.contains("ikinci sağa", ignoreCase = true) -> R.drawable.turn_second_right
        text.contains("ikinci sola", ignoreCase = true) -> R.drawable.turn_second_left
        text.contains("üçüncü sağa", ignoreCase = true) -> R.drawable.turn_third_right
        text.contains("üçüncü sola", ignoreCase = true) -> R.drawable.turn_third_left
        text.contains("yol sonunda sağa", ignoreCase = true) -> R.drawable.turn_right_at_the_end_of_road
        text.contains("yol sonunda sola", ignoreCase = true) -> R.drawable.turn_left_at_the_end_of_road
        text.contains("sağa", ignoreCase = true) -> R.drawable.turn_right
        text.contains("sola", ignoreCase = true) -> R.drawable.turn_left

        // Sağda / solda kal
        text.contains("sağda kal", ignoreCase = true) -> R.drawable.stay_right
        text.contains("solda kal", ignoreCase = true) -> R.drawable.stay_left
        text.contains("sağdan devam", ignoreCase = true) -> R.drawable.continue_right
        text.contains("soldan devam", ignoreCase = true) -> R.drawable.continue_left
        text.contains("ortadan devam", ignoreCase = true) -> R.drawable.continue_middle

        // U dönüşü
        text.contains("u dönüşü", ignoreCase = true) -> R.drawable.uturn

        // Roundabout çıkışları
        text.contains("ilk çıkış", ignoreCase = true) -> R.drawable.take_first_exit_on_roundabout
        text.contains("ikinci çıkış", ignoreCase = true) -> R.drawable.take_second_exit_on_roundabout
        text.contains("üçüncü çıkış", ignoreCase = true) -> R.drawable.take_third_exit_on_roundabout
        text.contains("dördüncü çıkış", ignoreCase = true) -> R.drawable.take_fourth_exit_on_roundabout
        text.contains("beşinci çıkış", ignoreCase = true) -> R.drawable.take_fifth_exit_on_roundabout
        text.contains("altıncı çıkış", ignoreCase = true) -> R.drawable.take_sixth_exit_on_roundabout

        // Düz git
        text.contains("düz", ignoreCase = true) -> R.drawable.go_straight

        // Tünel geçişleri
        text.contains("tünele gir", ignoreCase = true) -> R.drawable.about_the_enter_tunnel
        text.contains("tünel", ignoreCase = true) -> R.drawable.in_tunnel
        text.contains("tünel sonrası", ignoreCase = true) -> R.drawable.after_tunnel

        // Yaya yolu
        text.contains("yaya", ignoreCase = true) -> R.drawable.pedestrian_road

        // Altgeçit / üstgeçit
        text.contains("altgeçit", ignoreCase = true) || text.contains("alt geçit", true) -> R.drawable.underpass
        text.contains("üstgeçit", ignoreCase = true) || text.contains("üst geçit", true) -> R.drawable.overpass

        // Servis yolu
        text.contains("servis yolu", ignoreCase = true) -> R.drawable.service_road

        // Hız limiti
        text.contains("hız", ignoreCase = true) -> R.drawable.exceeded_the_speed_limit

        // Varış
        text.contains("hedefe ulaşıldı", ignoreCase = true) -> R.drawable.reached_your_destination
        text.contains("hedefe yaklaş", ignoreCase = true) -> R.drawable.will_reach_your_destination

        // Varsayılan
        else -> R.drawable.ic_no_maneuver
    }
}
