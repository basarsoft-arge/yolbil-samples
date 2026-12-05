package com.basarsoft.connectedyolbil.screens.map.navigation

// Navigasyon seslendirmesi için Android TTS akışını merkezi olarak yönetir.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.media.AudioAttributes
import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.connectedyolbil.support.locale.LocalizationManager
import com.basarsoft.yolbil.navigation.NavigationCommand
import com.basarsoft.yolbil.navigation.NavigationTextResolver
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.roundToInt

private const val TAG = "NavigationTtsManager"

enum class VoiceGuidanceSource {
    PHONE, CAR
}

/**
 * Yolbil için sistem TTS yöneticisi
 * - Android'in kendi TTS sesini kullanır
 * - enable/disable ile açılıp kapanır
 * - Komutları Türkçe seslendirir
 */
object NavigationTtsManager : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isReady = false
    private var currentLocale: Locale = Locale("tr", "TR")

    // Ensure all TTS interactions happen on the main thread (AA hosts are sensitive to this)
    private val mainHandler = Handler(Looper.getMainLooper())

    // Track whether an utterance is currently playing; used to serialize commands
    @Volatile private var isSpeakingNow: Boolean = false

    @Volatile private var lastUtteranceStartMs: Long = 0L
    @Volatile private var lastUtteranceId: String? = null

    private const val STUCK_TIMEOUT_MS = 12000L

    private fun scheduleStuckWatchdog(expectedUtteranceId: String) {
        mainHandler.postDelayed({
            // If still speaking the same utterance for too long, recover.
            if (isSpeakingNow && lastUtteranceId == expectedUtteranceId) {
                val age = SystemClock.uptimeMillis() - lastUtteranceStartMs
                if (age >= STUCK_TIMEOUT_MS) {
                    Log.w(TAG, "TTS watchdog: stuck for ${age}ms, stopping and recovering")
                    runCatching { tts?.stop() }
                    isSpeakingNow = false
                    finishTracked(utteranceTokens.remove(expectedUtteranceId))
                    abandonNavAudioFocus()
                    flushPendingQueue()
                }
            }
        }, STUCK_TIMEOUT_MS + 500L)
    }

    private fun onUtteranceFinished(reason: String, utteranceId: String? = null) {
        isSpeakingNow = false
        lastUtteranceId = null
        utteranceId?.let { finishTracked(utteranceTokens.remove(it)) }
        mainHandler.post {
            abandonNavAudioFocus()
            flushPendingQueue()
        }
        Log.d(TAG, "Utterance finished: $reason")
    }

    // --- Audio focus for navigation guidance (especially important on Android Auto hosts) ---
    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null
    @Volatile private var hasAudioFocus: Boolean = false

    private fun ensureAudioManager() {
        if (audioManager != null) return
        val ctx = MyApplication.instance.applicationContext
        audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }

    private fun requestNavAudioFocus() {
        ensureAudioManager()
        val am = audioManager ?: return

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { change ->
                hasAudioFocus = change == AudioManager.AUDIOFOCUS_GAIN ||
                        change == AudioManager.AUDIOFOCUS_GAIN_TRANSIENT ||
                        change == AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                Log.d(TAG, "AudioFocus change=$change hasAudioFocus=$hasAudioFocus")

                // If focus is lost while speaking, stop and recover so we don't get stuck.
                if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    mainHandler.post {
                        runCatching { tts?.stop() }
                        isSpeakingNow = false
                        abandonNavAudioFocus()
                        flushPendingQueue()
                        Log.w(TAG, "AudioFocus lost -> stop TTS and recover")
                    }
                }
            }
            .setAcceptsDelayedFocusGain(true)
            .build()

        focusRequest = req
        val res = am.requestAudioFocus(req)
        hasAudioFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.d(TAG, "requestNavAudioFocus result=$res granted=$hasAudioFocus")
    }

    private fun abandonNavAudioFocus() {
        val am = audioManager ?: return
        val req = focusRequest ?: return
        runCatching {
            val res = am.abandonAudioFocusRequest(req)
            Log.d(TAG, "abandonNavAudioFocus result=$res")
        }
        hasAudioFocus = false
    }

    // Preferences-driven TTS settings
    private var desiredSpeechRate: Float = 1.0f
    private var desiredVoiceName: String = ""
    private var desiredSoundMode: String = SoundMode.DEFAULT

    // --- Preview/Test speech guard ---
    // Prevent unexpected "navigation voice sample" playback unless UI explicitly requests it.
    @Volatile private var allowPreviewOnce: Boolean = false

    /** Call this right before playing a preview (e.g., user taps a voice/sample in settings). */
    fun requestPreviewOnce() {
        allowPreviewOnce = true
    }

    private fun isPreviewText(text: String): Boolean {
        val t = text.lowercase(Locale.ROOT)
        return t.contains("navigasyon ses") ||
                t.contains("ses örneği") ||
                t.contains("ses ornegi") ||
                t.contains("sesli yönlendirme testi") ||
                t.contains("sesli yonlendirme testi")
    }

    private fun canSpeakPreview(text: String): Boolean {
        if (!isPreviewText(text)) return true
        return allowPreviewOnce
    }

    // Hangi kaynak için ses açık?
    private var phoneEnabled = false
    private var carEnabled = false

    // TTS hazır olmadan gelen istekleri kaydetmek için
    private data class PendingUtterance(
        val source: VoiceGuidanceSource,
        val text: String,
        val flush: Boolean,
        val createdAtMs: Long = android.os.SystemClock.uptimeMillis(),
        /** Tracked (SDK speech queue) utterance: its completion callback must always run. */
        val token: String? = null,
        /** Radar/corridor warnings have no app-voice recordings; system TTS speaks them in every sound mode. */
        val bypassSoundMode: Boolean = false
    )

    private val pendingQueue: ConcurrentLinkedQueue<PendingUtterance> =
        ConcurrentLinkedQueue()

    // Tracked utterances (SDK NavigationSpeechQueue): token -> completion, utteranceId -> token.
    private val trackedCallbacks = ConcurrentHashMap<String, () -> Unit>()
    private val utteranceTokens = ConcurrentHashMap<String, String>()

    /** Runs a tracked completion exactly once. */
    private fun finishTracked(token: String?) {
        if (token == null) return
        trackedCallbacks.remove(token)?.let { callback -> runCatching { callback() }.onFailure { Log.w(TAG, "tracked completion failed: ${it.message}") } }
    }

    private fun finishAllTracked() {
        utteranceTokens.clear()
        trackedCallbacks.keys.toList().forEach { finishTracked(it) }
    }

    /**
     * Speaks a warning from the SDK speech queue and reports its end exactly once
     * (done, error, stop, drop, cancel or shutdown). Returns the cancellation token.
     */
    fun speakTracked(
        source: VoiceGuidanceSource,
        text: String,
        systemLanguage: String,
        onFinished: () -> Unit
    ): String {
        val token = "tracked-${UUID.randomUUID()}"
        trackedCallbacks[token] = onFinished
        enable(source, systemLanguage)
        Log.d(TAG, "Speaking tracked warning for $source -> $text")
        mainHandler.post { speakInternal(source, text, flush = false, token = token, bypassSoundMode = true) }
        return token
    }

    /** Stops a tracked utterance if it is waiting or playing; its completion still runs once. */
    fun cancelTracked(token: String) {
        mainHandler.post {
            val waiting = pendingQueue.firstOrNull { it.token == token }
            if (waiting != null) {
                pendingQueue.remove(waiting)
                finishTracked(token)
                return@post
            }
            val playing = utteranceTokens.entries.firstOrNull { it.value == token }?.key
            if (playing != null && playing == lastUtteranceId) {
                runCatching { tts?.stop() }
                // Some engines never report onStop after stop(); complete here (idempotent).
                onUtteranceFinished("cancel tracked id=$playing", playing)
            } else {
                finishTracked(token)
            }
        }
    }

    // ---------- Public API ----------

    /**
     * Settings UI bu fonksiyonu çağırınca:
     * - sound_mode / tts_rate / tts_voice_name okunur
     * - engine hazırsa anında uygulanır
     */
    fun reloadFromPrefs() {
        // Navigation callbacks may arrive on background threads before prefs are initialized.
        // Ensure SharedPreferencesManager is ready to avoid JNI abort.
        runCatching {
            val ctx = MyApplication.instance.applicationContext
            SharedPreferencesManager.ensure(ctx)
        }.onFailure {
            Log.w(TAG, "reloadFromPrefs: ensure prefs failed: ${it.message}")
        }

        runCatching {
            val prefs = SharedPreferencesManager.get()

            desiredSpeechRate = prefs.getFloat("tts_rate", 1.0f)
            desiredVoiceName = prefs.getString("tts_voice_name", "") ?: ""
            val rawMode = prefs.getString("sound_mode", SoundMode.DEFAULT) ?: SoundMode.DEFAULT
            desiredSoundMode = SoundMode.normalize(rawMode)

            Log.d(TAG, "reloadFromPrefs voice=$desiredVoiceName rate=$desiredSpeechRate mode=$desiredSoundMode")
        }.onFailure {
            // Never crash navigation thread due to prefs; keep safe defaults.
            desiredSpeechRate = 1.0f
            desiredVoiceName = ""
            desiredSoundMode = SoundMode.DEFAULT
            Log.w(TAG, "reloadFromPrefs: get prefs failed, using defaults: ${it.message}")
        }
    }

    fun enable(source: VoiceGuidanceSource, systemLanguage: String) {
        Log.d(TAG, "enable: source=$source, lang=$systemLanguage")

        // Prefs'i her zaman çek (UI değişiklikleri anında yansısın)
        reloadFromPrefs()

        // Parametre olarak gelen dil, gerekirse locale’i override etsin
        currentLocale = when (systemLanguage.lowercase(Locale.ROOT)) {
            "tr", "tr-tr" -> Locale("tr", "TR")
            "en", "en-us", "en-gb" -> Locale("en", "US")
            else -> currentLocale
        }

        when (source) {
            VoiceGuidanceSource.PHONE -> phoneEnabled = true
            VoiceGuidanceSource.CAR -> carEnabled = true
        }

        ensureTtsInitialized()
    }

    fun disable(source: VoiceGuidanceSource) {
        Log.d(TAG, "disable: source=$source")
        when (source) {
            VoiceGuidanceSource.PHONE -> phoneEnabled = false
            VoiceGuidanceSource.CAR -> carEnabled = false
        }
        // İkisi de kapalıysa engine'i kapatabiliriz
        if (!phoneEnabled && !carEnabled) {
            isSpeakingNow = false
            pendingQueue.clear()
            finishAllTracked()
            shutdown()
        }
    }

    fun resetQueue(source: VoiceGuidanceSource) {
        Log.d(TAG, "resetQueue: source=$source")
        tts?.stop()
        isSpeakingNow = false
        pendingQueue.clear()
        finishAllTracked()
    }

    /**
     * NavigationCommand'dan cümle üretip okur.
     */
    fun speak(
        source: VoiceGuidanceSource,
        command: NavigationCommand,
        systemLanguage: String
    ) {
        enable(source, systemLanguage)

        val text = buildTextFromCommand(command, source)
        Log.d(TAG, "Speaking command for $source -> $text")

        // Navigation commands should be queued so AA keeps speaking subsequent commands.
        // If you need to interrupt, call resetQueue() first.
        mainHandler.post { speakInternal(source, text, flush = false) }
    }

    /**
     * Düz metni okur (ör: “Rota yeniden hesaplanıyor”)
     */
    fun speakText(
        source: VoiceGuidanceSource,
        text: String,
        systemLanguage: String
    ) {
        enable(source, systemLanguage)
        Log.d(TAG, "Speaking text for $source -> $text")
        // Text announcements are usually important; keep flush=true.
        mainHandler.post { speakInternal(source, text, flush = true) }
    }

    // ---------- TTS core ----------

    private fun applyEngineSettingsIfReady(force: Boolean = false) {
        val engine = tts ?: return
        if (!isReady && !force) return

        runCatching {
            val r = engine.setLanguage(currentLocale)
            Log.d(TAG, "applyEngineSettings: setLanguage result=$r, locale=$currentLocale")
        }.onFailure {
            Log.w(TAG, "applyEngineSettings: setLanguage failed: ${it.message}")
        }

        runCatching {
            val rate = desiredSpeechRate.coerceIn(0.1f, 2.0f)
            engine.setSpeechRate(rate)
            Log.d(TAG, "applyEngineSettings: setSpeechRate=$rate")
        }.onFailure {
            Log.w(TAG, "applyEngineSettings: setSpeechRate failed: ${it.message}")
        }

        if (desiredVoiceName.isNotBlank()) {
            runCatching {
                val v = engine.voices?.firstOrNull { it.name == desiredVoiceName }
                if (v != null) {
                    engine.voice = v
                    Log.d(TAG, "applyEngineSettings: voice set to ${v.name}")
                } else {
                    Log.w(TAG, "applyEngineSettings: requested voice not found: $desiredVoiceName")
                }
            }.onFailure {
                Log.w(TAG, "applyEngineSettings: setVoice failed: ${it.message}")
            }
        }
    }

    private fun ensureTtsInitialized() {
        if (tts != null) return

        val ctx = MyApplication.instance.applicationContext
        ensureAudioManager()
        Log.d(TAG, "Initializing TextToSpeech...")
        tts = TextToSpeech(ctx, this).apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )

            // Critical for AA: clear speaking state on completion so next commands can play
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    isSpeakingNow = true
                    lastUtteranceStartMs = SystemClock.uptimeMillis()
                    lastUtteranceId = utteranceId

                    // Arm watchdog for ALL utterances (including ones started via flushPendingQueue)
                    if (!utteranceId.isNullOrBlank()) {
                        scheduleStuckWatchdog(utteranceId)
                    }
                }

                override fun onDone(utteranceId: String?) {
                    onUtteranceFinished("done id=$utteranceId", utteranceId)
                }

                override fun onError(utteranceId: String?) {
                    onUtteranceFinished("error id=$utteranceId", utteranceId)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    onUtteranceFinished("error id=$utteranceId code=$errorCode", utteranceId)
                }

                override fun onStop(utteranceId: String?, interrupted: Boolean) {
                    // Some devices/hosts call onStop when an utterance is cut off; treat as completion.
                    onUtteranceFinished("stop id=$utteranceId interrupted=$interrupted", utteranceId)
                }
            })
        }

        // init tamamlanmadan önce seçilen rate/voice varsa kaybolmasın
        applyEngineSettingsIfReady(force = true)
    }

    override fun onInit(status: Int) {
        Log.d(TAG, "onInit: status=$status")
        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "TTS init failed, status=$status")
            isReady = false
            return
        }

        isReady = true
        applyEngineSettingsIfReady(force = true)

        // TTS hazırlandı, bekleyen cümleleri sırayla oku (main thread)
        mainHandler.post { flushPendingQueue() }
    }

    private fun speakInternal(
        source: VoiceGuidanceSource,
        text: String,
        flush: Boolean,
        token: String? = null,
        bypassSoundMode: Boolean = false
    ) {
        if (SoundMode.isLocalAi(MyApplication.instance.mapSettingsViewModel.soundMode.value)) {
            finishTracked(token)
            return
        }

        // Block unexpected preview/test announcements on main screen.
        if (!canSpeakPreview(text)) {
            Log.d(TAG, "Blocked preview speech (no explicit request): text=\"$text\"")
            finishTracked(token)
            return
        }

        // If this source is not enabled, do nothing.
        if (!isSourceEnabled(source)) {
            Log.d(TAG, "speakInternal ignored (source disabled): source=$source text=\"$text\"")
            finishTracked(token)
            return
        }

        // Respect sound mode preference. If user selected app voice, do not use system TTS on PHONE.
        // On Android Auto (CAR), always allow system TTS so guidance works.
        if (!bypassSoundMode && desiredSoundMode != "system_tts" && source == VoiceGuidanceSource.PHONE) {
            Log.d(TAG, "speakInternal ignored on PHONE (sound_mode=$desiredSoundMode): text=\"$text\"")
            finishTracked(token)
            return
        }

        val engine = tts
        if (engine == null || !isReady) {
            pendingQueue.add(PendingUtterance(source, text, flush, token = token, bypassSoundMode = bypassSoundMode))
            ensureTtsInitialized()
            return
        }

        // If an utterance is currently playing and we are not explicitly flushing, queue it.
        if (isSpeakingNow && !flush) {
            pendingQueue.add(PendingUtterance(source, text, false, token = token, bypassSoundMode = bypassSoundMode))
            Log.d(TAG, "speakInternal queued (already speaking): text=\"$text\"")
            return
        }

        applyEngineSettingsIfReady()

        val queueMode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        val utteranceId = "nav-${System.currentTimeMillis()}-${UUID.randomUUID()}"

        // Request transient navigation audio focus (important for AA routing)
        requestNavAudioFocus()

        if (token != null) utteranceTokens[utteranceId] = token
        val r = engine.speak(text, queueMode, null, utteranceId)
        Log.d(TAG, "speak result=$r, queueMode=$queueMode, text=\"$text\"")

        if (r == TextToSpeech.SUCCESS) {
            isSpeakingNow = true
            lastUtteranceStartMs = SystemClock.uptimeMillis()
            lastUtteranceId = utteranceId
            scheduleStuckWatchdog(utteranceId)
        } else {
            utteranceTokens.remove(utteranceId)
            pendingQueue.add(PendingUtterance(source, text, flush, token = token, bypassSoundMode = bypassSoundMode))
            isSpeakingNow = false
            Log.w(TAG, "speak failed (queued for retry), result=$r")
            ensureTtsInitialized()
        }

        // Consume permission after a preview speak attempt.
        if (isPreviewText(text)) {
            allowPreviewOnce = false
        }
    }

    private fun flushPendingQueue() {
        if (SoundMode.isLocalAi(MyApplication.instance.mapSettingsViewModel.soundMode.value)) {
            while (true) {
                val item = pendingQueue.poll() ?: break
                finishTracked(item.token)
            }
            return
        }
        val engine = tts ?: return
        if (!isReady) return

        if (desiredSoundMode != "system_tts") {
            // When the user selects app voice mode, we still must allow Android Auto (CAR) TTS guidance.
            // So only drop PHONE queued items; keep CAR items.
            if (pendingQueue.isNotEmpty()) {
                val kept = ArrayList<PendingUtterance>(pendingQueue.size)
                while (true) {
                    val it = pendingQueue.poll() ?: break
                    if (it.source == VoiceGuidanceSource.CAR || it.bypassSoundMode) {
                        kept.add(it)
                    } else {
                        finishTracked(it.token)
                    }
                }
                for (k in kept) pendingQueue.add(k)
                Log.d(TAG, "flushPendingQueue pruned PHONE items (sound_mode=$desiredSoundMode), kept=${kept.size}")
            }

            // If nothing to speak for CAR, stop here.
            if (pendingQueue.isEmpty()) return
        }

        applyEngineSettingsIfReady()

        if (pendingQueue.isEmpty()) return

        val now = android.os.SystemClock.uptimeMillis()
        val maxAgeMs = 4000L // tolerant for AA

        Log.d(TAG, "Flushing pending queue, size=${pendingQueue.size}")
        var first = true
        while (true) {
            val item = pendingQueue.poll() ?: break

            // Drop stale items to avoid random late playback
            if (now - item.createdAtMs > maxAgeMs) {
                Log.d(TAG, "Dropped stale queued utterance age=${now - item.createdAtMs}ms text=\"${item.text}\"")
                finishTracked(item.token)
                continue
            }

            if (!canSpeakPreview(item.text)) {
                Log.d(TAG, "Dropped queued preview (no explicit request): text=\"${item.text}\"")
                finishTracked(item.token)
                continue
            }

            if (!isSourceEnabled(item.source)) {
                Log.d(TAG, "Dropped queued utterance (source disabled): source=${item.source} text=\"${item.text}\"")
                finishTracked(item.token)
                continue
            }

            // If we're still speaking and this item isn't a flush, stop flushing now.
            if (isSpeakingNow && !item.flush) {
                pendingQueue.add(item)
                Log.d(TAG, "flushPendingQueue paused (still speaking)")
                break
            }

            val queueMode =
                if (first || item.flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            first = false

            val utteranceId = "nav-queued-${System.currentTimeMillis()}-${UUID.randomUUID()}"

            // Request transient navigation audio focus for queued items too (AA hosts can be strict)
            requestNavAudioFocus()

            if (item.token != null) utteranceTokens[utteranceId] = item.token
            val r = engine.speak(item.text, queueMode, null, utteranceId)
            Log.d(TAG, "queued speak result=$r, queueMode=$queueMode, text=\"${item.text}\"")

            if (r != TextToSpeech.SUCCESS) {
                utteranceTokens.remove(utteranceId)
                finishTracked(item.token)
            }
            if (r == TextToSpeech.SUCCESS) {
                isSpeakingNow = true
                // Arm the stuck watchdog here too: if the engine never reports onStart/onDone
                // (e.g. missing voice data), the queue would otherwise stay "speaking" forever.
                lastUtteranceStartMs = SystemClock.uptimeMillis()
                lastUtteranceId = utteranceId
                scheduleStuckWatchdog(utteranceId)
                if (isPreviewText(item.text)) allowPreviewOnce = false
                // Wait for onDone to continue; don't spam speaks on AA hosts
                break
            }
        }
    }

    private fun shutdown() {
        Log.d(TAG, "Shutting down TTS")
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (t: Throwable) {
            Log.w(TAG, "Error while shutting down TTS: ${t.message}")
        } finally {
            abandonNavAudioFocus()
            tts = null
            isReady = false
            isSpeakingNow = false
            lastUtteranceId = null
            lastUtteranceStartMs = 0L
            pendingQueue.clear()
            finishAllTracked()
        }
    }

    private fun isSourceEnabled(source: VoiceGuidanceSource): Boolean =
        when (source) {
            VoiceGuidanceSource.PHONE -> phoneEnabled
            VoiceGuidanceSource.CAR -> carEnabled
        }


    private fun formatDistanceForSpeech(distance: Double, source: VoiceGuidanceSource): String {
        // Geçersiz mesafe kontrolü
        if (distance.isNaN() || distance < 0) return ""
        
        val isCar = source == VoiceGuidanceSource.CAR

        // Araç içi kullanımda 50m altı mesafe anonsu kaldırıldı
        if (isCar && distance < 50.0) {
            return ""
        }

        // 1 km ve üzeri: Kilometre cinsinden seslendir (Araç ve Mobil)
        if (distance >= 1000.0) {
            val roundedKm = (kotlin.math.round(distance / 100.0) / 10.0)
            return if (roundedKm % 1.0 == 0.0) {
                "${roundedKm.toInt()} kilometre sonra"
            } else {
                "$roundedKm kilometre sonra"
            }
        }

        // Metre cinsinden seslendir
        val normalizedDistance = ((distance / 10.0).toInt() * 10).coerceAtLeast(10)
        return "$normalizedDistance metre sonra"
    }

    private fun buildTextFromCommand(command: NavigationCommand, source: VoiceGuidanceSource): String {
        // SDK'nın cümlesi, uygulama dilinde (Localization API; çeviri yoksa Türkçe). Arabada 50 m altında yol adı söylenmez.
        val includeRoadName = !(source == VoiceGuidanceSource.CAR && command.distanceToCommand < 50.0)
        val sdkText = LocalizationManager.resolveInAppLanguage(MyApplication.instance) { NavigationTextResolver.getManeuverSpeech(it, command, includeRoadName) }
        if (sdkText.isNotEmpty()) return sdkText

        val rawDistance = command.distanceToCommand
        val distanceText = formatDistanceForSpeech(rawDistance, source)
 
        val roadPart = if (source == VoiceGuidanceSource.CAR && rawDistance < 50.0) {
            // 50m altında sadece manevra söylensin, yol ismi anonsu kalabalık yapmasın
            ""
        } else if (!command.nextRoadName.isNullOrBlank()) {
            " ${command.nextRoadName} yönünde"
        } else {
            ""
        }

        val selectedCommandName: String? = run {
            val cmds = command.commands
            if (cmds == null || cmds.size() == 0L) {
                null
            } else {
                var turnLike: String? = null
                var fallback: String? = null
                val size = cmds.size().toInt()
                for (i in 0 until size) {
                    val name = cmds.get(i).name ?: continue

                    if (name.startsWith("TURN_", ignoreCase = true) ||
                        name.startsWith("KEEP_", ignoreCase = true) ||
                        name.contains("ROUNDABOUT", ignoreCase = true) ||
                        name.contains("UTURN", ignoreCase = true)
                    ) {
                        turnLike = name
                        break
                    }

                    if (fallback == null) fallback = name
                }
                turnLike ?: fallback
            }
        }

        val lowerName = selectedCommandName?.lowercase(Locale.ROOT)

        val actionPart = when {
            lowerName == null -> " düz git"

            // Roundabout exits
            lowerName.contains("take_first_exit_on_roundabout") -> " dönel kavşaktan birinci çıkıştan çık"
            lowerName.contains("take_second_exit_on_roundabout") -> " dönel kavşaktan ikinci çıkıştan çık"
            lowerName.contains("take_third_exit_on_roundabout") -> " dönel kavşaktan üçüncü çıkıştan çık"
            lowerName.contains("take_fourth_exit_on_roundabout") -> " dönel kavşaktan dördüncü çıkıştan çık"
            lowerName.contains("take_fifth_exit_on_roundabout") -> " dönel kavşaktan beşinci çıkıştan çık"
            lowerName.contains("take_sixth_exit_on_roundabout") -> " dönel kavşaktan altıncı çıkıştan çık"
            lowerName.contains("roundabout") && lowerName.contains("enter") -> " dönel kavşağa gir"
            lowerName.contains("roundabout") && lowerName.contains("exit") -> " dönel kavşaktan çık"
            lowerName.contains("roundabout") -> " dönel kavşakta devam et"

            // Right turns
            lowerName.contains("turn_right_sharp") -> " sağa keskin dön"
            lowerName.contains("turn_far_right") -> " en sağa dön"
            lowerName.contains("turn_second_right") -> " ikinci sağa dön"
            lowerName.contains("turn_third_right") -> " üçüncü sağa dön"
            lowerName.contains("turn_right_at_the_end_of_road") -> " yolun sonunda sağa dön"
            lowerName.contains("turn_right_onto_accomodation") -> " konaklama noktasına doğru sağa dön"
            lowerName.contains("stay_right") || (lowerName.contains("keep") && lowerName.contains("right")) -> " sağda kal"
            lowerName.contains("continue_right") -> " sağdan devam et"
            lowerName.contains("turn_right") -> " sağa dön"

            // Left turns
            lowerName.contains("turn_left_sharp") -> " sola keskin dön"
            lowerName.contains("turn_far_left") -> " en sola dön"
            lowerName.contains("turn_second_left") -> " ikinci sola dön"
            lowerName.contains("turn_third_left") -> " üçüncü sola dön"
            lowerName.contains("turn_left_at_the_end_of_road") -> " yolun sonunda sola dön"
            lowerName.contains("turn_left_onto_accomodation") -> " konaklama noktasına doğru sola dön"
            lowerName.contains("stay_left") || (lowerName.contains("keep") && lowerName.contains("left")) -> " solda kal"
            lowerName.contains("continue_left") -> " soldan devam et"
            lowerName.contains("turn_left") -> " sola dön"

            // Straight / middle
            lowerName.contains("continue_middle") -> " ortadan devam et"
            lowerName.contains("go_straight") ||
                    lowerName.contains("straight") ||
                    lowerName.contains("continue") ||
                    lowerName.contains("forward") -> " düz git"

            // Other guidance
            lowerName.contains("uturn") || lowerName.contains("u_turn") -> " u dönüşü yap"
            lowerName.contains("service_road") -> " servis yolundan devam et"
            lowerName.contains("underpass") -> " alt geçitten geç"
            lowerName.contains("overpass") -> " üst geçitten geç"
            lowerName.contains("about_the_enter_tunnel") -> " tünele gir"
            lowerName.contains("in_tunnel") -> " tüneldesin"
            lowerName.contains("after_tunnel") -> " tünelden sonra devam et"
            lowerName.contains("exceeded_the_speed_limit") -> " hızın limitin üzerindedir"
            lowerName.contains("will_reach_your_destination") -> " hedefine ulaşacaksın"
            lowerName.contains("reached_your_destination") -> " hedefine vardın"

            else -> " düz git"
        }

        return (distanceText + roadPart + actionPart).trim()
    }
}
