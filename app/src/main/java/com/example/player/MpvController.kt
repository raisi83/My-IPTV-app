package com.example.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.R
import com.example.model.BufferMode
import com.example.model.MediaTrackKind
import com.example.model.MediaTrackOption
import com.example.model.VideoResizeMode
import com.example.network.HttpClientProvider
import com.example.storage.LocaleHelper
import com.example.storage.PlaybackPreferences
import com.example.util.AppLogger
import dev.jdtech.mpv.MPVLib

enum class MpvStatus { LOADING, PLAYING, ENDED, ERROR }

data class MpvHealthSnapshot(
    val timePosMs: Long? = null,
    val pausedForCache: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
)

internal interface MpvEngine {
    fun attachSurface(surface: Surface)
    fun detachSurface()
    fun setOptionString(name: String, value: String)
    fun setPropertyString(name: String, value: String)
    fun setPropertyBoolean(name: String, value: Boolean)
    fun getPropertyString(name: String): String?
    fun command(cmd: Array<String>)
    fun removeObserver(observer: MPVLib.EventObserver)
    fun removeLogObserver(observer: MPVLib.LogObserver) = Unit
    fun destroy()
}

private class LibMpvEngine(private val lib: MPVLib) : MpvEngine {
    override fun attachSurface(surface: Surface) = lib.attachSurface(surface)
    override fun detachSurface() = lib.detachSurface()
    override fun setOptionString(name: String, value: String) {
        lib.setOptionString(name, value)
    }

    override fun setPropertyString(name: String, value: String) {
        lib.setPropertyString(name, value)
    }

    override fun setPropertyBoolean(name: String, value: Boolean) {
        lib.setPropertyBoolean(name, value)
    }

    override fun getPropertyString(name: String): String? = lib.getPropertyString(name)
    override fun command(cmd: Array<String>) {
        lib.command(cmd)
    }

    override fun removeObserver(observer: MPVLib.EventObserver) = lib.removeObserver(observer)
    override fun removeLogObserver(observer: MPVLib.LogObserver) = lib.removeLogObserver(observer)
    override fun destroy() = lib.destroy()
}

/** Small wrapper around libmpv for live streams and VOD playback. All calls are ignored after [release]. */
class MpvController internal constructor(
    private var mpv: MpvEngine?,
    private val requestAudioFocus: () -> Unit,
    private val abandonAudioFocus: () -> Unit,
    private val runOnMain: (Runnable) -> Unit = { it.run() },
) : MPVLib.EventObserver, MPVLib.LogObserver {
    var status by mutableStateOf(if (mpv == null) MpvStatus.ERROR else MpvStatus.LOADING)
        private set
    var paused by mutableStateOf(false)
        private set
    var isMuted by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set

    /** True while a VOD resume seek has not yet been applied and settled by mpv. */
    val isResumeSeekPending: Boolean
        get() = isVod && (pendingSeekMs > 0L || resumeSeekAwaitingTarget)

    @Volatile
    private var released = false
    private var surfaceAttached = false
    private var url: String? = null
    private var isVod = false
    private var pendingSeekMs: Long = 0L
    private var resumeSeekAwaitingTarget = false
    private var lastPositionMs: Long = 0L
    private var lastDurationMs: Long = 0L
    private var currentResizeMode: VideoResizeMode = VideoResizeMode.FIT
    private var currentDeinterlace: Boolean = false
    private var currentHwDecode: Boolean = true
    private var lastSurfaceWidth: Int = 0
    private var lastSurfaceHeight: Int = 0
    private var preferredAudioLang: String? = null
    private var preferredSubtitleLang: String? = null

    private var resumeOnFocusGain = false
    private var trackLabel: (Int) -> String = { "Track $it" }

    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null

    constructor(
        context: Context,
        bufferMode: BufferMode = BufferMode.NORMAL,
    ) : this(
        mpv = null,
        requestAudioFocus = {},
        abandonAudioFocus = {},
        runOnMain = mainThreadDispatcher(),
    ) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            .setOnAudioFocusChangeListener(::onAudioFocusChange)
            .build()
        trackLabel = { number ->
            LocaleHelper.wrapContext(context).getString(R.string.track_numbered, number)
        }
        val savedPlayback = PlaybackPreferences(context).load()
        val deinterlaceEnabled = savedPlayback.mpvDeinterlace
        val hwDecodeEnabled = savedPlayback.mpvHwDecode
        currentDeinterlace = deinterlaceEnabled
        currentHwDecode = hwDecodeEnabled
        audioManager = manager
        focusRequest = request

        mpv = try {
            MPVLib.create(context)?.apply {
                setOptionString("config", "no")
                setOptionString("profile", "fast")
                setOptionString("vo", "gpu")
                setOptionString("gpu-context", "android")
                setOptionString("opengl-es", "yes")
                // Prevent green checkerboard/stride corruption common on Android TV Mali/MediaTek/Amlogic drivers
                setOptionString("opengl-pbo", "no")
                setOptionString("vd-lavc-dr", "no")
                setOptionString("hwdec-codecs", "h264,hevc,vp9,av1,mpeg2video")
                setOptionString("hwdec-software-fallback", "yes")
                val hwdecMode = resolveHwdecMode(hwDecodeEnabled)
                setOptionString("hwdec", hwdecMode)
                setOptionString("deinterlace", if (deinterlaceEnabled) "yes" else "no")
                setOptionString("ao", "audiotrack,opensles")
                setOptionString("user-agent", HttpClientProvider.USER_AGENT)
                setOptionString("network-timeout", "20")
                setOptionString("cache-secs", bufferMode.mpvCacheSecs.toString())
                setOptionString("demuxer-max-bytes", bufferMode.mpvDemuxerMaxBytes)
                setOptionString("demuxer-max-back-bytes", "8MiB")
                setOptionString("msg-level", "all=error")
                setOptionString("force-window", "no")
                setOptionString("idle", "yes")
                init()
                addObserver(this@MpvController)
                addLogObserver(this@MpvController)
            }?.let(::LibMpvEngine)
        } catch (e: Throwable) {
            AppLogger.e("MpvController", "Failed to initialize libmpv", e)
            null
        }
        status = if (mpv == null) MpvStatus.ERROR else MpvStatus.LOADING
    }

    /** Resumes after a temporary interruption, but never overrides a pause chosen elsewhere. */
    internal fun onAudioFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> if (resumeOnFocusGain) pause(false)
            AudioManager.AUDIOFOCUS_LOSS -> pause(true)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> if (!paused) {
                pause(true)
                resumeOnFocusGain = true
            }
        }
    }

    private fun acquireAudioFocus() {
        val manager = audioManager
        val request = focusRequest
        if (manager != null && request != null) {
            manager.requestAudioFocus(request)
        } else {
            requestAudioFocus()
        }
    }

    private fun releaseAudioFocus() {
        val manager = audioManager
        val request = focusRequest
        if (manager != null && request != null) {
            manager.abandonAudioFocusRequest(request)
        } else {
            abandonAudioFocus()
        }
    }

    fun play(streamUrl: String) {
        isVod = false
        pendingSeekMs = 0L
        resumeSeekAwaitingTarget = false
        lastPositionMs = 0L
        lastDurationMs = 0L
        paused = false
        resumeOnFocusGain = false
        url = streamUrl
        acquireAudioFocus()
        if (surfaceAttached) load(preservePause = false) else if (mpv != null) status = MpvStatus.LOADING
    }

    fun playVod(streamUrl: String, startPositionMs: Long = 0L) {
        isVod = true
        val startMs = startPositionMs.coerceAtLeast(0L)
        pendingSeekMs = startMs
        resumeSeekAwaitingTarget = startMs > 0L
        lastPositionMs = startMs
        lastDurationMs = 0L
        paused = false
        resumeOnFocusGain = false
        url = streamUrl
        acquireAudioFocus()
        if (surfaceAttached) load(preservePause = false) else if (mpv != null) status = MpvStatus.LOADING
    }

    fun retry() {
        val current = url ?: return
        if (isVod) {
            val resume = getPositionMs().takeIf { it > 0L } ?: pendingSeekMs
            playVod(current, resume)
        } else {
            play(current)
        }
    }

    fun pause(value: Boolean) {
        val player = mpv ?: return
        resumeOnFocusGain = false
        paused = value
        runCatching { player.setPropertyBoolean("pause", value) }
    }

    fun mute(value: Boolean) {
        isMuted = value
        val player = mpv ?: return
        runCatching { player.setPropertyBoolean("mute", value) }
    }

    fun setResizeMode(mode: VideoResizeMode) {
        currentResizeMode = mode
        applyResizeMode(mpv ?: return, mode)
    }

    fun setPreferredLanguages(audioIso: String?, subtitleIso: String?) {
        preferredAudioLang = audioIso
        preferredSubtitleLang = subtitleIso
        applyPreferredLanguages(mpv ?: return, audioIso, subtitleIso)
    }

    fun setDeinterlace(enabled: Boolean) {
        if (currentDeinterlace == enabled) return
        currentDeinterlace = enabled
        applyVideoDecodeOptions(mpv ?: return)
    }

    fun setHwDecode(enabled: Boolean) {
        if (currentHwDecode == enabled) return
        currentHwDecode = enabled
        applyVideoDecodeOptions(mpv ?: return)
    }

    private fun applyVideoDecodeOptions(player: MpvEngine) {
        val hwdecMode = resolveHwdecMode(currentHwDecode)
        runCatching {
            player.setPropertyString("hwdec", hwdecMode)
            player.setPropertyString("deinterlace", if (currentDeinterlace) "yes" else "no")
        }
    }

    /** Stops the active stream cleanly before probing/switching to a new channel on a reused engine. */
    fun stopForSwitch() {
        val player = mpv ?: return
        isVod = false
        pendingSeekMs = 0L
        resumeSeekAwaitingTarget = false
        lastPositionMs = 0L
        lastDurationMs = 0L
        paused = false
        isBuffering = false
        resumeOnFocusGain = false
        url = null
        status = MpvStatus.LOADING
        runCatching { player.command(arrayOf("stop")) }
    }

    private fun applyResizeMode(player: MpvEngine, mode: VideoResizeMode) {
        val (keepAspect, panscan, aspectOverride) = when (mode) {
            VideoResizeMode.FIT -> Triple("yes", "0.0", "-1")
            VideoResizeMode.ZOOM -> Triple("yes", "1.0", "-1")
            VideoResizeMode.FILL -> Triple("no", "0.0", "-1")
            VideoResizeMode.RATIO_16_9 -> Triple("yes", "0.0", "16:9")
        }
        runCatching {
            player.setPropertyString("keepaspect", keepAspect)
            player.setPropertyString("panscan", panscan)
            player.setPropertyString("video-aspect-override", aspectOverride)
        }
    }

    private fun applyPreferredLanguages(player: MpvEngine, audioIso: String?, subtitleIso: String?) {
        runCatching {
            player.setPropertyString("alang", mpvLanguagePreference(audioIso))
            player.setPropertyString("slang", mpvLanguagePreference(subtitleIso))
        }
    }

    fun getPositionMs(): Long {
        val player = mpv ?: return lastPositionMs
        if (isVod && (pendingSeekMs > 0L || status == MpvStatus.ENDED)) {
            return lastPositionMs
        }
        val posSec = runCatching { player.getPropertyString("time-pos")?.toDoubleOrNull() }.getOrNull()
        if (posSec != null && posSec >= 0.0) {
            val reportedMs = (posSec * 1000.0).toLong()
            if (isVod && resumeSeekAwaitingTarget) {
                val tolerance = minOf(RESUME_SETTLE_TOLERANCE_MS, lastPositionMs / 2L)
                val settleThreshold = (lastPositionMs - tolerance).coerceAtLeast(0L)
                if (lastPositionMs > 0L && reportedMs < settleThreshold) {
                    return lastPositionMs
                }
                resumeSeekAwaitingTarget = false
            }
            lastPositionMs = reportedMs
        }
        return lastPositionMs
    }

    fun getDurationMs(): Long {
        val player = mpv ?: return lastDurationMs
        val durSec = runCatching { player.getPropertyString("duration")?.toDoubleOrNull() }.getOrNull()
        if (durSec != null && durSec > 0.0) {
            lastDurationMs = (durSec * 1000.0).toLong()
        }
        return lastDurationMs
    }

    val currentUrl: String?
        get() = url

    /** Lightweight read-only telemetry snapshot for playback health monitoring. */
    fun readHealthSnapshot(): MpvHealthSnapshot {
        val player = mpv ?: return MpvHealthSnapshot()
        val timePosMs = runCatching {
            player.getPropertyString("time-pos")?.toDoubleOrNull()?.takeIf { it >= 0.0 }?.times(1000.0)?.toLong()
        }.getOrNull()
        val pausedForCache = runCatching {
            player.getPropertyString("paused-for-cache") == "yes"
        }.getOrDefault(false)
        isBuffering = pausedForCache
        val width = runCatching {
            player.getPropertyString("width")?.toIntOrNull() ?: 0
        }.getOrDefault(0)
        val height = runCatching {
            player.getPropertyString("height")?.toIntOrNull() ?: 0
        }.getOrDefault(0)
        return MpvHealthSnapshot(
            timePosMs = timePosMs,
            pausedForCache = pausedForCache,
            videoWidth = width,
            videoHeight = height,
        )
    }

    fun refreshBufferingState() {
        val player = mpv ?: return
        isBuffering = runCatching {
            player.getPropertyString("paused-for-cache") == "yes"
        }.getOrDefault(false)
    }

    fun seekTo(positionMs: Long) {
        if (mpv == null) return
        val duration = getDurationMs()
        val targetMs = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        pendingSeekMs = 0L
        resumeSeekAwaitingTarget = false
        lastPositionMs = targetMs
        performSeekTo(targetMs)
    }

    private fun performSeekTo(targetMs: Long) {
        val player = mpv ?: return
        val targetSec = targetMs / 1000.0
        runCatching { player.command(arrayOf("seek", targetSec.toString(), "absolute")) }
    }

    fun seekBy(deltaMs: Long) {
        val player = mpv ?: return
        val nextMs = (getPositionMs() + deltaMs).coerceAtLeast(0L)
        val duration = getDurationMs()
        pendingSeekMs = 0L
        resumeSeekAwaitingTarget = false
        lastPositionMs = if (duration > 0L) nextMs.coerceIn(0L, duration) else nextMs
        val deltaSec = deltaMs / 1000.0
        runCatching { player.command(arrayOf("seek", deltaSec.toString(), "relative")) }
    }

    fun getAudioTracks(): List<MediaTrackOption> = readMpvTracks("audio", MediaTrackKind.AUDIO)

    fun getSubtitleTracks(): List<MediaTrackOption> = readMpvTracks("sub", MediaTrackKind.SUBTITLE)

    fun selectAudioTrack(option: MediaTrackOption) {
        val player = mpv ?: return
        if (option.mpvTrackId <= 0) return
        runCatching { player.setPropertyString("aid", option.mpvTrackId.toString()) }
    }

    fun selectSubtitleTrack(option: MediaTrackOption?) {
        val player = mpv ?: return
        val value = if (option == null || option.mpvTrackId <= 0) "no" else option.mpvTrackId.toString()
        runCatching { player.setPropertyString("sid", value) }
    }

    private fun readMpvTracks(mpvType: String, kind: MediaTrackKind): List<MediaTrackOption> {
        val player = mpv ?: return emptyList()
        val count = runCatching { player.getPropertyString("track-list/count")?.toIntOrNull() }.getOrNull() ?: 0
        val result = mutableListOf<MediaTrackOption>()
        var indexLabel = 1
        for (i in 0 until count) {
            val type = runCatching { player.getPropertyString("track-list/$i/type") }.getOrNull()
            if (type != mpvType) continue
            val id = runCatching { player.getPropertyString("track-list/$i/id")?.toIntOrNull() }.getOrNull() ?: continue
            val lang = runCatching { player.getPropertyString("track-list/$i/lang") }.getOrNull()
                ?.takeIf { it.isNotBlank() && it != "und" }
            val title = runCatching { player.getPropertyString("track-list/$i/title") }.getOrNull()
                ?.takeIf { it.isNotBlank() }
            val selected = runCatching { player.getPropertyString("track-list/$i/selected") }.getOrNull() == "yes"
            val baseLabel = title ?: lang?.uppercase() ?: trackLabel(indexLabel)
            val displayLabel = if (lang != null && !baseLabel.contains(lang, ignoreCase = true)) {
                "$baseLabel ($lang)"
            } else {
                baseLabel
            }
            result.add(
                MediaTrackOption(
                    id = "${kind.name}_mpv_$id",
                    kind = kind,
                    label = displayLabel,
                    language = lang,
                    isSelected = selected,
                    mpvTrackId = id,
                )
            )
            indexLabel++
        }
        return result
    }

    fun attach(surface: Surface) {
        val player = mpv ?: return
        player.attachSurface(surface)
        player.setPropertyString("force-window", "yes")
        player.setPropertyString("vo", "gpu")
        if (lastSurfaceWidth > 0 && lastSurfaceHeight > 0) {
            player.setPropertyString("android-surface-size", "${lastSurfaceWidth}x$lastSurfaceHeight")
        }
        surfaceAttached = true
        if (isVod && status == MpvStatus.ENDED) {
            return
        }
        if (isVod && lastPositionMs > 0L) {
            pendingSeekMs = lastPositionMs
            resumeSeekAwaitingTarget = true
        }
        load(preservePause = isVod && paused)
    }

    fun resize(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            lastSurfaceWidth = width
            lastSurfaceHeight = height
            mpv?.setPropertyString("android-surface-size", "${width}x$height")
        }
    }

    fun detach() {
        val player = mpv ?: return
        if (!surfaceAttached) return
        if (isVod && status != MpvStatus.ENDED) {
            getPositionMs()
        }
        surfaceAttached = false
        isBuffering = false
        player.command(arrayOf("stop"))
        player.setPropertyString("vo", "null")
        player.setPropertyString("force-window", "no")
        player.detachSurface()
    }

    fun release() {
        released = true
        detach()
        val player = mpv ?: return
        mpv = null
        runCatching { player.removeLogObserver(this) }
        runCatching { player.removeObserver(this) }
        runCatching { player.destroy() }
        releaseAudioFocus()
    }

    private fun load(preservePause: Boolean) {
        val player = mpv ?: return
        val target = url ?: return
        status = MpvStatus.LOADING
        val shouldPause = preservePause && paused
        paused = shouldPause
        runCatching {
            player.setPropertyBoolean("mute", isMuted)
            applyResizeMode(player, currentResizeMode)
            applyPreferredLanguages(player, preferredAudioLang, preferredSubtitleLang)
            player.setPropertyBoolean("pause", shouldPause)
            player.command(arrayOf("loadfile", target, "replace"))
        }
    }

    override fun event(eventId: Int) {
        if (released) return
        runOnMain {
            if (released || mpv == null) return@runOnMain
            when (eventId) {
                MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
                    if (!(isVod && status == MpvStatus.ENDED)) {
                        status = MpvStatus.LOADING
                    }
                }

                MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                    status = MpvStatus.PLAYING
                    if (isVod && pendingSeekMs > 0L) {
                        val seekTarget = pendingSeekMs
                        pendingSeekMs = 0L
                        lastPositionMs = seekTarget
                        resumeSeekAwaitingTarget = true
                        performSeekTo(seekTarget)
                    }
                }

                MPVLib.MpvEvent.MPV_EVENT_END_FILE -> if (surfaceAttached && !released) {
                    isBuffering = false
                    if (isVod) {
                        if (status == MpvStatus.ENDED) return@runOnMain
                        val eof = runCatching { mpv?.getPropertyString("eof-reached") }.getOrNull() == "yes"
                        status = if (eof) MpvStatus.ENDED else MpvStatus.ERROR
                    } else {
                        status = MpvStatus.ERROR
                    }
                }
            }
        }
    }

    override fun logMessage(prefix: String, level: Int, text: String) {
        if (released) return
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) {
            AppLogger.e("libmpv/$prefix", trimmed)
        }
    }

    override fun eventProperty(property: String) = Unit
    override fun eventProperty(property: String, value: Long) = Unit
    override fun eventProperty(property: String, value: Double) = Unit
    override fun eventProperty(property: String, value: Boolean) = Unit
    override fun eventProperty(property: String, value: String) = Unit

    companion object {
        private const val RESUME_SETTLE_TOLERANCE_MS = 3_000L

        /**
         * Uses mediacodec-copy instead of zero-copy mediacodec by default to avoid
         * green checkerboard/stride corruption on Android TV OpenGL ES drivers.
         */
        internal fun resolveHwdecMode(hwDecodeEnabled: Boolean): String =
            if (hwDecodeEnabled) "mediacodec-copy" else "no"

        private fun mainThreadDispatcher(): (Runnable) -> Unit {
            val handler = Handler(Looper.getMainLooper())
            return { runnable ->
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    runnable.run()
                } else {
                    handler.post(runnable)
                }
            }
        }

        private fun mpvLanguagePreference(iso: String?): String = when (iso?.lowercase()) {
            "fa" -> "fa,fas,per"
            "en" -> "en,eng"
            "ar" -> "ar,ara"
            "tr" -> "tr,tur"
            null, "" -> ""
            else -> iso.lowercase()
        }
    }
}
