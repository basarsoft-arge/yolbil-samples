package com.basarsoft.connectedyolbil.infrastructure.map

import com.basarsoft.yolbil.ui.ClickType
import com.basarsoft.yolbil.ui.MapClickInfo
import com.basarsoft.yolbil.ui.MapEventListener
import com.basarsoft.yolbil.ui.MapInteractionInfo
import com.basarsoft.yolbil.ui.MapView
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Harita olaylarını birden çok dinleyiciye dağıtır.
 *
 * `MapView.mapEventListener` tek bir alan: ikinci bir yere atama yapan, öncekini
 * sessizce düşürür. Uygulamada bu alan dört ayrı yerden atanıyordu (harita kurulumu,
 * favori seçimi, navigasyon, Street View) ve her biri diğerini iptal ediyordu; üçünde
 * de aynı "pan/zoom olunca yön takibini kapat" kodu kopyalanmıştı, çünkü başka türlü
 * kayboluyordu.
 *
 * Artık `MapView`'e bir kez bu dağıtıcı kuruluyor ve kipler kendi [Handler]'ını
 * ekleyip çıkarıyor:
 *
 * ```
 * val handler = object : MapEventDispatcher.Handler() { ... }
 * mapView.events().add(handler)     // kip açılırken
 * mapView.events().remove(handler)  // kip kapanırken
 * ```
 *
 * Dokunma en son eklenen kipe önce gider; kip `true` döndürürse dokunma tüketilir ve
 * alttaki kipler görmez. Pan/zoom gibi bilgilendirme olayları herkese gider.
 */
class MapEventDispatcher internal constructor(internal val mapView: MapView) : MapEventListener() {

    abstract class Handler {
        /** Bu kip aktifken native ve uygulama uzun basma akislarini engeller. */
        open val blocksLongPress: Boolean get() = false

        /** Dokunmayı işler. `true` dönerse olay tüketilir. */
        open fun onMapClicked(mapClickInfo: MapClickInfo): Boolean = false

        open fun onMapInteraction(mapInteractionInfo: MapInteractionInfo) {}

        open fun onMapMoved() {}

        open fun onMapStable() {}

        open fun onMapIdle() {}
    }

    private val handlers = CopyOnWriteArrayList<Handler>()

    /** Kipi en üste ekler. Aynı kip iki kez eklenmez. */
    fun add(handler: Handler) {
        handlers.remove(handler)
        handlers.add(handler)
    }

    fun remove(handler: Handler?) {
        if (handler != null) handlers.remove(handler)
    }

    fun contains(handler: Handler?): Boolean = handler != null && handlers.contains(handler)

    fun isLongPressBlocked(): Boolean = handlers.any { it.blocksLongPress }

    override fun onMapClicked(mapClickInfo: MapClickInfo) {
        if (mapClickInfo.clickType == ClickType.CLICK_TYPE_LONG && isLongPressBlocked()) return
        // En son eklenen kip önce görür: açık olan kip, altındakini gölgeler.
        for (index in handlers.indices.reversed()) {
            if (handlers[index].onMapClicked(mapClickInfo)) return
        }
        super.onMapClicked(mapClickInfo)
    }

    override fun onMapInteraction(mapInteractionInfo: MapInteractionInfo?) {
        if (mapInteractionInfo != null) {
            handlers.forEach { it.onMapInteraction(mapInteractionInfo) }
        }
        super.onMapInteraction(mapInteractionInfo)
    }

    override fun onMapMoved() {
        handlers.forEach { it.onMapMoved() }
        super.onMapMoved()
    }

    override fun onMapStable() {
        handlers.forEach { it.onMapStable() }
        super.onMapStable()
    }

    override fun onMapIdle() {
        handlers.forEach { it.onMapIdle() }
        super.onMapIdle()
    }

    internal companion object {
        /**
         * Kurulu dağıtıcı. `mapEventListener` okunduğunda SWIG proxy'sinin aynı Java
         * nesnesini döndüreceğine güvenilmediği için burada tutuluyor.
         */
        var installed: MapEventDispatcher? = null
    }
}

/** Bu haritanın olay dağıtıcısı; ilk çağrıda kurulur. */
fun MapView.events(): MapEventDispatcher {
    val existing = MapEventDispatcher.installed
    if (existing != null && existing.mapView === this) {
        return existing
    }
    val dispatcher = MapEventDispatcher(this)
    mapEventListener = dispatcher
    MapEventDispatcher.installed = dispatcher
    return dispatcher
}
