package com.basarsoft.connectedyolbil.screens.map.navigation

import com.basarsoft.yolbil.navigation.CommandPriorityEnum
import com.basarsoft.yolbil.navigation.NavigationCommand

enum class NavigationCommandCategory { MUST, OPTIONAL }

fun CommandPriorityEnum?.toCategory(): NavigationCommandCategory = when (this) {
    CommandPriorityEnum.COMMAND_PRIORITY_HIGH -> NavigationCommandCategory.MUST
    CommandPriorityEnum.COMMAND_PRIORITY_MEDIUM,
    CommandPriorityEnum.COMMAND_PRIORITY_LOW,
    CommandPriorityEnum.COMMAND_PRIORITY_TRIVIAL -> NavigationCommandCategory.OPTIONAL
    null -> NavigationCommandCategory.OPTIONAL
}

fun NavigationCommand.resolveCategory(): NavigationCommandCategory {
    val priority = runCatching { priority }.getOrNull()
    return priority.toCategory()
}
