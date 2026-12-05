package com.basarsoft.connectedyolbil.screens.map.navigation

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.basarsoft.connectedyolbil.MapVMProvider
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.core.prefs.SharedPreferencesManager
import com.basarsoft.yolbil.core.BinaryData
import com.basarsoft.yolbil.navigation.AnnouncementLevel
import com.basarsoft.yolbil.navigation.GuidanceSoundStyle
import com.basarsoft.yolbil.navigation.NavigationCommand
import com.basarsoft.yolbil.navigation.NavigationSpeechItem
import com.basarsoft.yolbil.navigation.VoiceNarrator
import com.basarsoft.yolbil.utils.AssetUtils
import kotlin.math.min

/** Bip ile yönlendirmenin ses dosyasını, SDK oynatıcı ayarını ve ayar ekranı önizlemesini yönetir. */
object GuidanceBeep {
    private const val TAG = "GuidanceBeep"

    /** CommandVoices.zip ile aynı klasördeki, çift bip içeren ses dosyasıdır. */
    private const val BEEP_ASSET = "maneuver_beep.wav"

    /** Aynı manevra anı bu süre içinde tekrar gelirse bip yeniden çalınmaz. */
    private const val REPEAT_WINDOW_MS = 10_000L

    @Volatile private var beepSound: BinaryData? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    /** Bip bittiğinde tamamlanma ya da hata bildirimi gelmezse ses odağı en geç bu süre sonunda bırakılır. */
    private const val MAX_PLAYBACK_MS = 5_000L

    // Aşağıdaki oynatıcı durumu yalnızca ana thread'de okunur ve yazılır.
    private var previewPlayer: MediaPlayer? = null
    private var previewFocusRequest: AudioFocusRequest? = null
    private var playbackGeneration = 0L
    /** Android Auto arka plana geçerken yalnızca araç bipini durdurmak için son araç bipinin numarasıdır. */
    private var carPlaybackGeneration = -1L

    /** Kullanıcının seçtiği yönlendirme türü bip ise true döner. */
    fun isSelected(): Boolean {
        val type = runCatching { MyApplication.instance.mapSettingsViewModel.guidanceSoundType.value }.getOrNull()
            ?: runCatching { SharedPreferencesManager.get().getString(GuidanceSoundType.PREF_KEY, GuidanceSoundType.VOICE) }.getOrNull()
        return GuidanceSoundType.isBeep(type)
    }

    /** Bip sesini ilk kullanımda assets klasöründen bir kez yükler. */
    private fun loadBeep(): BinaryData? {
        beepSound?.let { return it }
        return runCatching { AssetUtils.loadAsset(BEEP_ASSET) }
            .onFailure { Log.w(TAG, "$BEEP_ASSET yüklenemedi: ${it.message}") }
            .getOrNull()
            ?.takeIf { it.size() > 0 }
            ?.also { beepSound = it }
    }

    /** SDK oynatıcısını bip modunda 1. derece bip ve 2. derece sessiz, sesli modda iki derece sesli olacak şekilde ayarlar. */
    fun configure(narrator: VoiceNarrator) {
        runCatching {
            if (isSelected()) {
                narrator.setBeepSound(loadBeep())
                narrator.setSoundStyle(AnnouncementLevel.ANNOUNCEMENT_LEVEL_PRIMARY, GuidanceSoundStyle.GUIDANCE_SOUND_STYLE_BEEP)
                narrator.setSoundStyle(AnnouncementLevel.ANNOUNCEMENT_LEVEL_SECONDARY, GuidanceSoundStyle.GUIDANCE_SOUND_STYLE_SILENT)
            } else {
                narrator.setSoundStyle(AnnouncementLevel.ANNOUNCEMENT_LEVEL_PRIMARY, GuidanceSoundStyle.GUIDANCE_SOUND_STYLE_VOICE)
                narrator.setSoundStyle(AnnouncementLevel.ANNOUNCEMENT_LEVEL_SECONDARY, GuidanceSoundStyle.GUIDANCE_SOUND_STYLE_VOICE)
            }
        }.onFailure { Log.w(TAG, "Yönlendirme türü oynatıcıya uygulanamadı: ${it.message}") }
    }

    /** Komut bip çalınacak manevra anıysa true döner; karar SDK oynatıcısıyla aynı kuraldan gelir. */
    fun isManeuverMoment(command: NavigationCommand): Boolean = VoiceNarrator.isManeuverMoment(command)

    /** Bip modunda TTS yolunda aynı manevra için bipin bir kez çalması için kaynak başına son bipin manevrasını tutar. */
    private val lastBeepKeys = java.util.concurrent.ConcurrentHashMap<VoiceGuidanceSource, Pair<String, Long>>()

    /** Bu manevra anı için kaynakta yakın zamanda bip çalınmadıysa kaydeder ve true döner. */
    fun claimManeuverBeep(source: VoiceGuidanceSource, command: NavigationCommand): Boolean {
        val codes = command.commands
        val names = if (codes == null) "" else (0 until codes.size().toInt()).joinToString(",") { codes.get(it).name }
        val key = "${command.staticManifestCommandIndex}|$names"
        val now = android.os.SystemClock.elapsedRealtime()
        val last = lastBeepKeys[source]
        if (last != null && last.first == key && now - last.second < REPEAT_WINDOW_MS) return false
        lastBeepKeys[source] = key to now
        return true
    }

    /** Önceki navigasyonun ya da rotanın bip kaydı yeni rotanın ilk manevra bipini engellemesin diye kaynağın kaydını siler. */
    fun resetManeuverBeeps(source: VoiceGuidanceSource) {
        lastBeepKeys.remove(source)
    }

    /** Bip modunda konuşma kuyruğundaki 2. derece uyarılar (radar, koridor, trafik olayı) seslendirilmez. */
    fun silences(item: NavigationSpeechItem): Boolean =
        isSelected() && runCatching { item.level == AnnouncementLevel.ANNOUNCEMENT_LEVEL_SECONDARY }.getOrDefault(true)

    /** Android Auto'da TTS seçiliyken bipi ses paketi yüklemeden navigasyon ses kanalında bir kez çalar; ses odağı verilmezse çalmaz. */
    fun playOnCar(): Boolean {
        // Android Auto ekranı arka plandayken Dilan/Çağla bipi gibi bu bip de çalınmaz.
        if (!isCarForeground()) return true
        if (loadBeep() == null) return false
        playOnNavigationChannel(MyApplication.instance.applicationContext, AudioAttributes.CONTENT_TYPE_SPEECH, forCar = true)
        return true
    }

    /** Android Auto arka plana geçerken çalan araç bipini, Dilan/Çağla oynatıcısının atılması gibi hemen durdurur. */
    fun stopOnCar() {
        mainHandler.post {
            if (carPlaybackGeneration == playbackGeneration) releasePreview(MyApplication.instance.applicationContext)
        }
    }

    private fun isCarForeground(): Boolean = MapVMProvider.get()?.isCarMode?.value == true

    /** TTS seçiliyken bipi telefonda TTS ile aynı navigasyon ses kanalında, müziği kısa süre kısarak bir kez çalar. */
    fun playOnPhone(): Boolean {
        // Araç modunda yönlendirmeyi Android Auto yaptığı için telefon ne bip ne konuşma üretir.
        if (MapVMProvider.get()?.isCarMode?.value == true) return true
        if (loadBeep() == null) return false
        playOnNavigationChannel(MyApplication.instance.applicationContext, AudioAttributes.CONTENT_TYPE_SPEECH)
        return true
    }

    /** Ayar ekranındaki ses denemesinde bipi navigasyon sesi olarak bir kez çalar. */
    fun playPreview(context: Context) {
        playOnNavigationChannel(context, AudioAttributes.CONTENT_TYPE_SONIFICATION)
    }

    /** Bipi navigasyon ses kanalında, müziği kısan geçici ses odağıyla bir kez çalar ve çalan önceki bipi keser. */
    private fun playOnNavigationChannel(context: Context, contentType: Int, forCar: Boolean = false) {
        val appContext = context.applicationContext
        mainHandler.post {
            // Araç bipi sırada beklerken Android Auto arka plana geçtiyse çalınmaz.
            if (forCar && !isCarForeground()) return@post
            releasePreview(appContext)
            val bytes = loadBeep()?.data ?: return@post
            val generation = ++playbackGeneration
            if (forCar) carPlaybackGeneration = generation
            runCatching {
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(contentType)
                    .build()
                val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                // Gecikmeli odak kabul edilmez; böylece görüşme gibi bir kesintiden sonra geçmiş manevra için bip çalmaz.
                val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener({ change ->
                        // Odak kaybedilirse bip durdurulur ve odak bırakılır.
                        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                            releaseIfCurrent(appContext, generation)
                        }
                    }, mainHandler)
                    .build()
                previewFocusRequest = focus
                val granted = audioManager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                // Araç bipinde odak verilmediyse (ör. görüşme sırasında) bip çalınmaz.
                if (forCar && !granted) {
                    releasePreview(appContext)
                    return@post
                }
                previewPlayer = MediaPlayer().apply {
                    setAudioAttributes(attributes)
                    setDataSource(BytesDataSource(bytes))
                    setOnCompletionListener { releaseIfCurrent(appContext, generation) }
                    setOnErrorListener { _, _, _ -> releaseIfCurrent(appContext, generation); true }
                    prepare()
                    start()
                }
                // Tamamlanma bildirimi hiç gelmezse odağın açık kalmaması için güvenlik süresi.
                mainHandler.postDelayed({ releaseIfCurrent(appContext, generation) }, MAX_PLAYBACK_MS)
            }.onFailure {
                Log.w(TAG, "Bip çalınamadı: ${it.message}")
                releasePreview(appContext)
            }
        }
    }

    /** Yalnızca hâlâ çalan bip bu oynatmaya aitse oynatıcıyı ve ses odağını bırakır. */
    private fun releaseIfCurrent(context: Context, generation: Long) {
        if (generation == playbackGeneration) releasePreview(context)
    }

    private fun releasePreview(context: Context) {
        previewPlayer?.let { player -> runCatching { player.release() } }
        previewPlayer = null
        previewFocusRequest?.let { request ->
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            runCatching { audioManager.abandonAudioFocusRequest(request) }
        }
        previewFocusRequest = null
    }

    /** Bellekteki WAV içeriğini MediaPlayer'a dosya gibi okutur. */
    private class BytesDataSource(private val bytes: ByteArray) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position < 0 || position >= bytes.size) return -1
            val count = min(size, bytes.size - position.toInt())
            bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + count)
            return count
        }

        override fun getSize(): Long = bytes.size.toLong()

        override fun close() = Unit
    }
}
