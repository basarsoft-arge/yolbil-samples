package com.basarsoft.connectedyolbil.core.prefs

// SharedPreferences tabanli kalici ayar erisimi icin kullanilan yardimcilari icerir.

import com.basarsoft.connectedyolbil.application.AppSession

val appPreferences: SharedPreferencesManager?
    get() = AppSession.getSharedPreferencesManager()
