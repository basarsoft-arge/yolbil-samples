package com.basarsoft.connectedyolbil.screens.map.toll

enum class RouteTollStatus { LOADING, FREE, PRICED, INCOMPLETE, UNAVAILABLE }

data class RouteTollAlternative(
    val status: RouteTollStatus,
    val totalPrice: Double? = null,
    val estimated: Boolean = false
)

data class RouteTollState(
    val alternatives: List<RouteTollAlternative> = emptyList(),
    val selectedIndex: Int = 0
) {
    val selected: RouteTollAlternative? get() = alternatives.getOrNull(selectedIndex)
}
