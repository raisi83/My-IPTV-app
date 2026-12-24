package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.model.BufferMode
import com.example.network.HttpClientProvider
import dev.jdtech.mpv.MPVLib

enum class MpvStatus { LOADING, PLAYING, ERROR }

/** Small wrapper around libmpv for live streams. All calls are ignored after [release]. */
class MpvController(
    context: Context,
    bufferMode: BufferMode = BufferMode.NORMAL,
) : MPVLib.EventObserver {
    var status by mutableStateOf(MpvStatus.LOADING)
        private set
    var paused by mutableStateOf(false)
        private set

    private var mpv: MPVLib? = null
    private var surfaceAttached = false
    private var url: String? = null

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
        )
        .setOnAudioFocusChangeListener { change ->
            if (change < 0) pause(true)
        }
        .build()

    init {
        try {
            mpv = MPVLib.create(context)?.apply {
                setOptionString("config", "no")
                setOptionString("profile", "fast")
                setOptionString("vo", "gpu")
                setOptionString("gpu-context", "android")
                setOptionString("opengl-es", "yes")
                setOptionString("hwdec", "mediacodec,mediacodec-copy")
                setOptionString("ao", "audiotrack,opensles")
                setOptionString("user-agent", HttpClientProvider.USER_AGENT)
                setOptionString("network-timeout", "20")
                setOptionString("cache-secs", bufferMode.mpvCacheSecs.toString())
                setOptionString("demuxer-max-bytes", bufferMode.mpvDemuxerMaxBytes)
                setOptionString("demuxer-max-back-bytes", "8MiB")
                setOptionString("msg-level", "all=no")
                init()
                setOptionString("force-window", "no")
                setOptionString("idle", "yes")
                addObserver(this@MpvController)
            }
        } catch (_: Throwable) {
            mpv = null
        }
        if (mpv == null) status = MpvStatus.ERROR
    }

    fun play(streamUrl: String) {
        url = streamUrl
        audioManager.requestAudioFocus(focusRequest)
        if (surfaceAttached) load() else if (mpv != null) status = MpvStatus.LOADING
    }

    fun retry() {
        url?.let(::play)
    }

    fun pause(value: Boolean) {
        val player = mpv ?: return
        paused = value
        player.setPropertyBoolean("pause", value)
    }

    fun attach(surface: Surface) {
        val player = mpv ?: return
        player.attachSurface(surface)
        player.setOptionString("force-window", "yes")
        player.setPropertyString("vo", "gpu")
        surfaceAttached = true
        load()
    }

    fun resize(width: Int, height: Int) {
        mpv?.setPropertyString("android-surface-size", "${width}x$height")
    }

    fun detach() {
        val player = mpv ?: return
        if (!surfaceAttached) return
        surfaceAttached = false
        player.command(arrayOf("stop"))
        player.setPropertyString("vo", "null")
        player.setOptionString("force-window", "no")
        player.detachSurface()
    }

    fun release() {
        detach()
        val player = mpv ?: return
        mpv = null
        player.removeObserver(this)
        player.destroy()
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    private fun load() {
        val player = mpv ?: return
        val target = url ?: return
        status = MpvStatus.LOADING
        paused = false
        player.setPropertyBoolean("pause", false)
        player.command(arrayOf("loadfile", target, "replace"))
    }

    override fun event(eventId: Int) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_START_FILE -> status = MpvStatus.LOADING
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> status = MpvStatus.PLAYING
            // A live stream should not end. When a new file replaces it, START_FILE follows.
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> if (surfaceAttached) status = MpvStatus.ERROR
        }
    }

    override fun eventProperty(property: String) = Unit
    override fun eventProperty(property: String, value: Long) = Unit
    override fun eventProperty(property: String, value: Double) = Unit
    override fun eventProperty(property: String, value: Boolean) = Unit
    override fun eventProperty(property: String, value: String) = Unit
}
