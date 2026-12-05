package com.basarsoft.connectedyolbil.auto.controls

// Android Auto harita kontrol aksiyonlarini uygulama stateiyle baglayan yardimcilari icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.os.Handler
import android.os.Looper
import com.basarsoft.connectedyolbil.auto.render.AAYolbilBridge
import kotlin.math.ln

object AAMapControls {
    private val main = Handler(Looper.getMainLooper())

    // Session.onCreateScreen içinde set ediliyor:
    // AAMapControls.bridge = surfaceBridge
    // AA bağlı değilken null kalmalı; tüm çağrılar no-op olmalı
    var bridge: AAYolbilBridge? = null

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { block() }
    }

    fun zoomIn(step: Float = 1f) = runCatching {
        runOnMain { bridge?.zoom(+step) }
    }

    fun zoomOut(step: Float = 1f) = runCatching {
        runOnMain { bridge?.zoom(-step) }
    }

    fun recenter() = runCatching {
        runOnMain { bridge?.recenter() }
    }

    fun recenterRoutePreview() = runCatching {
        runOnMain { bridge?.recenterRoutePreview() }
    }

    // AA tarafında tek karelik çizimi tetiklemek için
    fun requestSingleFrame() = runCatching {
        runOnMain { bridge?.requestSingleFrameRegardlessOfPhone() }
    }

    // BlueDot, rota cizgisi ve kamera animasyonlari tamamlanana kadar AA yuzeyini ciz.
    fun requestAnimationFrames(durationMillis: Long = 1100L) = runCatching {
        runOnMain { bridge?.requestAnimationFrames(durationMillis) }
    }

    fun restoreRoutePreviewOverlay() = runCatching {
        runOnMain { bridge?.restoreRoutePreviewOverlay() }
    }

    fun fitSelectedRoutePreview(animated: Boolean = true) = runCatching {
        runOnMain { bridge?.requestRoutePreviewSelectedRouteFit(animated) }
    }

    fun phoneForegroundChanged(isFg: Boolean) = runCatching {
        runOnMain { bridge?.onPhoneForegroundChanged(isFg) }
    }

    fun restoreSpeedHud() = runCatching {
        runOnMain { bridge?.restoreSpeedHud() }
    }

    fun panByPixels(dx: Float, dy: Float) = runCatching {
        // AA pan düğmeleri / gesture’larından gelecek değerler buraya düşecek
        runOnMain { bridge?.panByPixels(dx, dy) }
    }

    // Pinch ölçek faktörünü zoom deltaya çeviriyoruz (log2)
    fun scaleByFactor(scale: Float) = runCatching {
        val dz = (ln(scale.toDouble()) / ln(2.0)).toFloat()
        if (dz != 0f) runOnMain { bridge?.zoom(dz) }
    }

    fun handleOfflineTransition() = runCatching {
        runOnMain { bridge?.handleOfflineTransition() }
    }

    fun resumeAfterOffline() = runCatching {
        runOnMain { bridge?.resumeAfterOffline() }
    }

    fun ensureHostNightTheme() = runCatching {
        main.post { bridge?.ensureHostNightTheme() }
    }
}
