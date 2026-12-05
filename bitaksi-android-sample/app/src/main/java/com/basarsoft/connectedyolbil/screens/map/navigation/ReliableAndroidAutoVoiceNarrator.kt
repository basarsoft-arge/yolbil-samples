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
import com.basarsoft.yolbil.core.BinaryDataVector
import com.basarsoft.yolbil.core.StringVector
import com.basarsoft.yolbil.navigation.AndroidAutoVoiceNarrator
import com.basarsoft.yolbil.navigation.CommandPriorityEnum
import com.basarsoft.yolbil.utils.ZippedAssetPackage
import java.util.ArrayDeque
import kotlin.math.min

/**
 * Android Auto voice player that serializes every MediaPlayer transition on the main thread.
 * A fresh player is used per WAV clip so a failed/interrupting clip cannot leave the queue stuck.
 */
class ReliableAndroidAutoVoiceNarrator(
    context: Context,
    voiceAssets: ZippedAssetPackage
) : AndroidAutoVoiceNarrator(context.applicationContext, voiceAssets) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val pendingAudio = ArrayDeque<ByteArray>()

    @Volatile private var mediaPlayer: MediaPlayer? = null
    private var voicesFinished: Runnable? = null
    private var mediaDataSource: ByteArrayMediaDataSource? = null
    @Volatile private var currentPriority = CommandPriorityEnum.COMMAND_PRIORITY_TRIVIAL
    private var generation = 0L
    @Volatile private var outputEnabled = true
    private var hasAudioFocus = false
    @Volatile private var waitingForAudioFocus = false
    private var audioFocusRequest: AudioFocusRequest? = null

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        mainHandler.post {
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    hasAudioFocus = true
                    if (waitingForAudioFocus) {
                        waitingForAudioFocus = false
                        playNext(generation)
                    }
                }

                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    hasAudioFocus = false
                    waitingForAudioFocus = false
                    generation++
                    pendingAudio.clear()
                    releaseCurrentPlayer()
                    notifyVoicesFinished()
                }
            }
        }
    }

    override fun playAudioQueue(
        audios: BinaryDataVector,
        priority: CommandPriorityEnum
    ) {
        val copiedAudio = ArrayList<ByteArray>(audios.size().toInt())
        for (index in 0 until audios.size().toInt()) {
            copiedAudio.add(audios.get(index).data.clone())
        }
        if (copiedAudio.isEmpty()) return

        mainHandler.post {
            if (!outputEnabled) return@post
            val isBusy = mediaPlayer != null || waitingForAudioFocus
            if (isBusy && priority.swigValue() > currentPriority.swigValue()) return@post

            generation++
            val requestedGeneration = generation
            currentPriority = priority
            pendingAudio.clear()
            copiedAudio.forEach(pendingAudio::addLast)
            releaseCurrentPlayer()
            notifyVoicesFinished()
            playNext(requestedGeneration)
        }
    }

    /** The radar and corridor clips: this player replaces the base one, so the queue lives here too. */
    override fun playVoices(names: StringVector, priority: CommandPriorityEnum, onFinished: Runnable): Boolean {
        val audios = loadVoices(names)
        val copiedAudio = ArrayList<ByteArray>(audios.size().toInt())
        for (index in 0 until audios.size().toInt()) {
            copiedAudio.add(audios.get(index).data.clone())
        }
        if (copiedAudio.isEmpty() || !outputEnabled) return false
        val busy = mediaPlayer != null || waitingForAudioFocus
        if (busy && priority.swigValue() > currentPriority.swigValue()) return false

        mainHandler.post {
            if (!outputEnabled) {
                onFinished.run()
                return@post
            }
            generation++
            val requestedGeneration = generation
            currentPriority = priority
            pendingAudio.clear()
            copiedAudio.forEach(pendingAudio::addLast)
            releaseCurrentPlayer()
            notifyVoicesFinished()
            voicesFinished = onFinished
            playNext(requestedGeneration)
        }
        return true
    }

    override fun cancelVoices() {
        mainHandler.post {
            if (voicesFinished == null) return@post
            generation++
            pendingAudio.clear()
            releaseCurrentPlayer()
            currentPriority = CommandPriorityEnum.COMMAND_PRIORITY_TRIVIAL
            abandonAudioFocus()
            notifyVoicesFinished()
        }
    }

    private fun notifyVoicesFinished() {
        val finished = voicesFinished
        voicesFinished = null
        finished?.run()
    }

    fun shutdown() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            shutdownOnMain()
        } else {
            mainHandler.post(::shutdownOnMain)
        }
    }

    private fun shutdownOnMain() {
        outputEnabled = false
        generation++
        pendingAudio.clear()
        waitingForAudioFocus = false
        releaseCurrentPlayer()
        notifyVoicesFinished()
        abandonAudioFocus()
        setOutputActive(false)
    }

    private fun playNext(requestedGeneration: Long) {
        if (!outputEnabled || requestedGeneration != generation || mediaPlayer != null) return

        val audio = pendingAudio.pollFirst()
        if (audio == null) {
            currentPriority = CommandPriorityEnum.COMMAND_PRIORITY_TRIVIAL
            abandonAudioFocus()
            notifyVoicesFinished()
            return
        }

        if (!requestAudioFocus()) {
            pendingAudio.addFirst(audio)
            return
        }

        val dataSource = ByteArrayMediaDataSource(audio)
        val player = MediaPlayer()
        mediaDataSource = dataSource
        mediaPlayer = player

        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        )
        player.setOnPreparedListener { preparedPlayer ->
            if (!isCurrentPlayer(preparedPlayer, requestedGeneration)) {
                runCatching { preparedPlayer.release() }
                return@setOnPreparedListener
            }
            runCatching { preparedPlayer.start() }
                .onFailure { handlePlayerFailure(preparedPlayer, requestedGeneration, it) }
        }
        player.setOnCompletionListener { completedPlayer ->
            completeCurrentPlayer(completedPlayer, requestedGeneration)
        }
        player.setOnErrorListener { failedPlayer, what, extra ->
            Log.w(TAG, "MediaPlayer error what=$what extra=$extra; continuing voice queue")
            completeCurrentPlayer(failedPlayer, requestedGeneration)
            true
        }

        runCatching {
            player.setDataSource(dataSource)
            player.prepareAsync()
        }.onFailure {
            handlePlayerFailure(player, requestedGeneration, it)
        }
    }

    private fun completeCurrentPlayer(player: MediaPlayer, requestedGeneration: Long) {
        mainHandler.post {
            if (!isCurrentPlayer(player, requestedGeneration)) return@post
            releaseCurrentPlayer()
            playNext(requestedGeneration)
        }
    }

    private fun handlePlayerFailure(
        player: MediaPlayer,
        requestedGeneration: Long,
        error: Throwable
    ) {
        Log.w(TAG, "Voice clip failed; continuing queue", error)
        completeCurrentPlayer(player, requestedGeneration)
    }

    private fun isCurrentPlayer(player: MediaPlayer, requestedGeneration: Long): Boolean {
        return outputEnabled && requestedGeneration == generation && mediaPlayer === player
    }

    private fun releaseCurrentPlayer() {
        val player = mediaPlayer
        mediaPlayer = null
        if (player != null) {
            runCatching { player.setOnPreparedListener(null) }
            runCatching { player.setOnCompletionListener(null) }
            runCatching { player.setOnErrorListener(null) }
            runCatching { player.stop() }
            runCatching { player.reset() }
            runCatching { player.release() }
        }
        runCatching { mediaDataSource?.close() }
        mediaDataSource = null
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true

        val request = audioFocusRequest ?: AudioFocusRequest.Builder(
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
        )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAcceptsDelayedFocusGain(true)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
            .build()
            .also { audioFocusRequest = it }

        return when (audioManager.requestAudioFocus(request)) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> {
                hasAudioFocus = true
                waitingForAudioFocus = false
                true
            }

            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> {
                waitingForAudioFocus = true
                false
            }

            else -> {
                waitingForAudioFocus = false
                false
            }
        }
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { request ->
            runCatching { audioManager.abandonAudioFocusRequest(request) }
        }
        hasAudioFocus = false
        waitingForAudioFocus = false
    }

    private class ByteArrayMediaDataSource(
        private val bytes: ByteArray
    ) : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position < 0 || position >= bytes.size) return -1
            val available = bytes.size - position.toInt()
            val readSize = min(size, available)
            bytes.copyInto(
                destination = buffer,
                destinationOffset = offset,
                startIndex = position.toInt(),
                endIndex = position.toInt() + readSize
            )
            return readSize
        }

        override fun getSize(): Long = bytes.size.toLong()

        override fun close() = Unit
    }

    private companion object {
        const val TAG = "ReliableAAVoice"
    }
}
