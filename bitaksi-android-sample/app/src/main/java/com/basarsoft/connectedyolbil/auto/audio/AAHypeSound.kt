package com.basarsoft.connectedyolbil.auto.audio

// Android Auto ses ve audio focus akisinda kullanilan yardimci siniflari icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper

object AAHypeSound {
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var tg: ToneGenerator? = null

    fun playStart() {
        stop()
        try {
            tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
            tg?.startTone(ToneGenerator.TONE_PROP_ACK, 150)
            handler.postDelayed({ tg?.startTone(ToneGenerator.TONE_PROP_BEEP2, 180) }, 180)
            handler.postDelayed({ stop() }, 600)
        } catch (_: Throwable) {
            // no-op
        }
    }

    fun stop() {
        try {
            tg?.stopTone()
        } catch (_: Throwable) {}
        try {
            tg?.release()
        } catch (_: Throwable) {}
        tg = null
    }
}

