package com.basarsoft.connectedyolbil.application

// Oturum boyunca kullanilan son bilinen konum bilgisini merkezi olarak saklar.

import com.basarsoft.yolbil.core.MapPos

interface SessionLocationStore {
    fun getLastKnownLocation(): MapPos?
    fun getLastKnownLocationBackground(): MapPos?
}

object AppSessionLocationStore : SessionLocationStore {
    override fun getLastKnownLocation(): MapPos? = AppSession.getLastKnowLocation()

    override fun getLastKnownLocationBackground(): MapPos? =
        AppSession.getLastKnowLocationBackground()
}
