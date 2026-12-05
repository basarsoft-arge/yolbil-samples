// common/singleton bir dosya
package com.basarsoft.connectedyolbil

import android.content.Context
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapSettingsViewModel
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel

object MapVMProvider {

    @Volatile private var configured = false

    /** Uygulama açılırken (örn. Application.onCreate) bir kez çağır. */
    fun configureFactories(
        mapFactory: (Context) -> MapViewModel,
        settingsFactory: () -> MapSettingsViewModel
    ) {
        configured = true
    }

    /** Android Auto için: Activity açılmadan VM/Settings’i kurar. */
    fun ensureForCar(ctx: Context) {
        if (!configured) {
            throw IllegalStateException(
                "MapVMProvider: Application.onCreate içinde configureFactories(...) çağırın."
            )
        }
        ctx.applicationContext as? MyApplication
            ?: error("MapVMProvider: application context MyApplication değil.")
    }

    private val container
        get() = MyApplication.instance.appContainer

    /** Telefon tarafında Activity bağlamak için. */
    fun setActivity(mainActivity: MainActivity?) {
        container.appRuntimeState.setMainActivity(mainActivity)
    }
    fun setPhoneForeground(fg: Boolean): Boolean = container.appRuntimeState.setPhoneForeground(fg)

    /** Eğer Activity açıldıktan sonra VM/Settings set etmek istersen. */
    fun set(vm: MapViewModel) = Unit
    fun setSettings(vm: MapSettingsViewModel) = Unit
    fun setAll(map: MapViewModel, settings: MapSettingsViewModel) = Unit

    fun get(): MapViewModel? = container.mapViewModel
    fun getSettings(): MapSettingsViewModel? = container.mapSettingsViewModel
    fun getActivity(): MainActivity? = container.appRuntimeState.getMainActivity()
    fun isPhoneForeground(): Boolean = container.appRuntimeState.isPhoneForeground()

    /** Sadece Activity referansını bırak. (AA headless devam edebilir) */
    fun clearActivity() {
        container.appRuntimeState.setMainActivity(null)
    }

    /** Hepsini temizle (örn. logout/shutdown). */
    fun clearAll() {
        container.appRuntimeState.setMainActivity(null)
    }
}
