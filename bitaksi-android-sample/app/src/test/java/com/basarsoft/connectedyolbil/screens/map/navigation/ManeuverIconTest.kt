package com.basarsoft.connectedyolbil.screens.map.navigation

import com.basarsoft.connectedyolbil.R
import org.junit.Assert.assertEquals
import org.junit.Test

class ManeuverIconTest {
    // Otoyol giriş/çıkışı taraf bilgisini manevra yönünden alır; yoksa sağ varsayılır.
    @Test fun motorwayIconsFollowManeuverSide() {
        assertEquals(R.drawable.leave_motorway_right,
            getIconForDirection("TURN_COMMAND_LEAVE_MOTORWAY", "slight_right"))
        assertEquals(R.drawable.leave_motorway_left,
            getIconForDirection("TURN_COMMAND_LEAVE_MOTORWAY", "slight_left"))
        assertEquals(R.drawable.leave_motorway_right, getIconForDirection("LEAVE_MOTORWAY"))
        assertEquals(R.drawable.enter_motorway_left,
            getIconForDirection("TURN_COMMAND_ENTER_MOTORWAY", "left"))
        assertEquals(R.drawable.enter_motorway_right, getIconForDirection("ENTER_MOTORWAY", "straight"))
    }

    // Bilinmeyen komutta yön uydurulmaz.
    @Test fun unknownCommandHasNoArrow() {
        assertEquals(R.drawable.ic_no_maneuver, getIconForDirection("TURN_COMMAND_UNKNOWN"))
        assertEquals(R.drawable.ic_no_maneuver, getIconForDirection(""))
    }
}
