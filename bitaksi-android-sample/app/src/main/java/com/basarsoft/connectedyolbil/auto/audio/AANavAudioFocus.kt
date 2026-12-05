package com.basarsoft.connectedyolbil.auto.audio

// Android Auto ses ve audio focus akisinda kullanilan yardimci siniflari icerir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

object AANavAudioFocus {
    @Volatile private var audioManager: AudioManager? = null
    @Volatile private var focusRequest: AudioFocusRequest? = null
    @Volatile private var callbacks: FocusCallbacks? = null
    @Volatile private var resumeAfterTransientLoss = false
    private val focusHandler = Handler(Looper.getMainLooper())
    private val abandonRunnable = Runnable { abandon() }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeAfterTransientLoss = false
                callbacks?.onFocusLoss()
                focusRequest = null
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                resumeAfterTransientLoss = true
                callbacks?.onFocusLossTransient(change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                val shouldResume = resumeAfterTransientLoss
                resumeAfterTransientLoss = false
                callbacks?.onFocusGain(shouldResume)
            }
        }
    }

    fun request(context: Context): Boolean {
        val am = (audioManager ?: context.getSystemService(Context.AUDIO_SERVICE) as AudioManager).also { audioManager = it }
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setOnAudioFocusChangeListener(focusChangeListener, focusHandler)
            .setAcceptsDelayedFocusGain(true)
            .setWillPauseWhenDucked(false)
            .setAudioAttributes(attrs)
            .build()

        return when (am.requestAudioFocus(req)) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED,
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                focusHandler.removeCallbacks(abandonRunnable)
                focusRequest = req
                true
            }
            else -> false
        }
    }

    /** Kısa bir yönlendirme uyarısı için: odağı alır ve belirtilen süre sonra otomatik bırakır. */
    fun requestForPrompt(context: Context, abandonAfterMs: Long = 8000L): Boolean {
        val granted = request(context)
        if (granted) {
            focusHandler.removeCallbacks(abandonRunnable)
            focusHandler.postDelayed(abandonRunnable, abandonAfterMs)
        }
        return granted
    }

    fun abandon() {
        val am = audioManager ?: return
        val req = focusRequest ?: return
        runCatching { am.abandonAudioFocusRequest(req) }
        focusRequest = null
        resumeAfterTransientLoss = false
        focusHandler.removeCallbacks(abandonRunnable)
    }

    fun setCallbacks(focusCallbacks: FocusCallbacks?) {
        callbacks = focusCallbacks
        if (focusCallbacks == null) {
            resumeAfterTransientLoss = false
        }
    }

    interface FocusCallbacks {
        fun onFocusLoss()
        fun onFocusLossTransient(canDuck: Boolean)
        fun onFocusGain(shouldResume: Boolean)
    }
}
