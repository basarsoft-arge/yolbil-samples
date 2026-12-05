package com.basarsoft.connectedyolbil.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.basarsoft.connectedyolbil.application.appContainer
import com.basarsoft.connectedyolbil.screens.map.logic.stopNavigationAndClearData

class NavigationNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != LocationTrackingService.ACTION_END_NAVIGATION) return

        val mapViewModel = context.applicationContext.appContainer.mapViewModel
        stopNavigationAndClearData(mapViewModel)
        LocationTrackingService.stop(context.applicationContext)
    }
}
