package com.basarsoft.connectedyolbil.application

import com.basarsoft.connectedyolbil.MainActivity
import java.lang.ref.WeakReference

// Uygulamanın process boyunca paylaşacağı küçük runtime bilgilerini tutar.
// Activity referansı weak tutulur; böylece yaşam döngüsü sızıntısı azaltılır.
class AppRuntimeState {
    private var mainActivityRef: WeakReference<MainActivity>? = null
    private var phoneForeground: Boolean = true

    fun setMainActivity(activity: MainActivity?) {
        mainActivityRef = activity?.let(::WeakReference)
    }

    fun getMainActivity(): MainActivity? {
        return mainActivityRef?.get()
    }

    fun setPhoneForeground(isForeground: Boolean): Boolean {
        if (phoneForeground == isForeground) return false
        phoneForeground = isForeground
        return true
    }

    fun isPhoneForeground(): Boolean {
        return phoneForeground
    }
}
