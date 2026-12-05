package com.basarsoft.connectedyolbil.infrastructure.runtime.phone

// Android Auto oturumu acikken telefon MapView'inin GL render thread'ini duraklatir.

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import androidx.compose.runtime.mutableStateOf
import com.basarsoft.connectedyolbil.BuildConfig
import com.basarsoft.yolbil.renderers.MapRendererListener
import com.basarsoft.yolbil.ui.MapView
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger


object PhoneMapRenderGate {
    private const val TAG = "PhoneMapRenderGate"
    private val main = Handler(Looper.getMainLooper())


    private val androidAutoActiveState = mutableStateOf(false)
    val isAndroidAutoActive: Boolean
        get() = androidAutoActiveState.value

    private var boundView: WeakReference<MapView>? = null

    @Volatile private var paused = false

    private val framesWhilePaused = AtomicInteger()
    @Volatile private var awaitingFirstFrameAfterResume = false

    private var frameProbe: MapRendererListener? = null

    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            paused = false
            apply()
        }

        override fun onViewDetachedFromWindow(v: View) {
            paused = false
        }
    }

    fun setAndroidAutoActive(active: Boolean) = runOnMain {
        androidAutoActiveState.value = active
        apply()
    }

    fun bind(mapView: MapView) = runOnMain {
        if (boundView?.get() !== mapView) {
            boundView?.get()?.removeOnAttachStateChangeListener(attachListener)
            boundView = WeakReference(mapView)
            paused = false
            mapView.addOnAttachStateChangeListener(attachListener)
            installFrameProbe(mapView)
        }
        apply()
    }

    private fun apply() {
        val view = boundView?.get() ?: return
        val active = androidAutoActiveState.value
        if (active && !paused) {
            runCatching { view.onPause() }
            paused = true
            if (BuildConfig.DEBUG) Log.d(TAG, "Telefon haritasi render'i duraklatildi")
        } else if (!active && paused) {
            awaitingFirstFrameAfterResume = BuildConfig.DEBUG
            paused = false
            runCatching { view.onResume() }
            if (BuildConfig.DEBUG) {
                Log.d(TAG, "Telefon haritasi render'i devam ettirildi; duraklatmadaki kare sayisi=${framesWhilePaused.get()}")
            }
        }
    }

    private fun installFrameProbe(mapView: MapView) {
        if (!BuildConfig.DEBUG) return
        val renderer = runCatching { mapView.mapRenderer }.getOrNull() ?: return
        if (runCatching { renderer.mapRendererListener }.getOrNull() != null) return
        val probe = frameProbe ?: object : MapRendererListener() {
            override fun onAfterDrawFrame() {
                if (paused) {
                    Log.w(TAG, "Android Auto aktifken telefon haritasi kare cizdi (toplam=${framesWhilePaused.incrementAndGet()})")
                } else if (awaitingFirstFrameAfterResume) {
                    awaitingFirstFrameAfterResume = false
                    Log.d(TAG, "Telefon haritasi devam ettikten sonra ilk kareyi cizdi")
                }
            }
        }.also { frameProbe = it }
        runCatching { renderer.mapRendererListener = probe }
    }

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post { block() }
    }
}
