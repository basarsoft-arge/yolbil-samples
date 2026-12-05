package com.basarsoft.connectedyolbil.auto.ui

// Android Auto arayuzunde kullanilan ekran composable ve ekran siniflarini icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.model.*
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager

class AAZoomProfileScreen(carContext: CarContext) : Screen(carContext) {
    override fun onGetTemplate(): Template {
        val prefs = runCatching { SharedPreferencesManager.get() }.getOrNull()
        val current = prefs?.getString("zoom_profile", "far") ?: "far"

        fun row(title: String, value: String): Row =
            Row.Builder()
                .setTitle(title)
                .addText(if (current == value) "✓" else "")
                .setOnClickListener {
                    prefs?.saveString("zoom_profile", value)
                    screenManager.pop()
                }
                .build()

        val list = ItemList.Builder()
             .addItem(row(carContext.getString(R.string.txt_zoom_profile_close), "close"))
            .addItem(row(carContext.getString(R.string.txt_zoom_profile_far), "far"))
            .addItem(row(carContext.getString(R.string.txt_zoom_profile_very_far), "very_far"))
            .build()

        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.txt_zoom_profile_title))
            .setHeaderAction(Action.BACK)
            .setSingleList(list)
            .build()
    }
}
