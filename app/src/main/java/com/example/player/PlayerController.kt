package com.example.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import com.example.R
import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.MediaTrackKind
import com.example.model.MediaTrackOption
import com.example.model.PlaybackError
import com.example.model.PlaybackErrorKind
import com.example.model.PlaybackStatus
import com.example.model.StreamType
import com.example.network.HttpClientProvider
import com.example.parser.M3uParser
import com.example.storage.LocaleHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@OptIn(UnstableApi::class)
class PlayerController(
    private val context: Context,
    private val bufferMode: BufferMode = BufferMode.NORMAL,
    /** For preview and multi-view panes: only an unmuted player may hold audio focus. */
    private val audioFocusFollowsMute: Boolean = false,
    private val decoderFallbackEnabled: Boolean = true,
) {
    private val _playbackStatus = MutableStateFlow<PlaybackStatus>(PlaybackStatus.Idle)
    val playbackStatus: StateFlow<PlaybackStatus> = _playbackStatus.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _videoResolution = MutableStateFlow<String?>(null)
    val videoResolution: StateFlow<String?> = _videoResolution.asStateFlow()

    private var _exoPlayer: ExoPlayer? = null
    val exoPlayer: ExoPlayer?
        get() = _exoPlayer

    private var currentChannel: Channel? = null
    private var currentVodUrl: String? = null
    private var currentVodStartMs: Long = 0L
    private var behindLiveWindowRetries: Int = 0

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()

    private val handlesAudioFocus: Boolean
        get() = !audioFocusFollowsMute || !_isMuted.value

    private val dataSourceFactory by lazy {
        val okHttpDataSourceFactory = OkHttpDataSource.Factory(HttpClientProvider.streamingClient)
            .setUserAgent(HttpClientProvider.USER_AGENT)
        DefaultDataSource.Factory(context, okHttpDataSourceFactory)
    }

    private val extractorsFactory by lazy {
        DefaultExtractorsFactory()
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
            )
            .setTsExtractorMode(TsExtractor.MODE_MULTI_PMT)
    }

    private val defaultMediaSourceFactory by lazy {
        DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
    }

    private val hlsMediaSourceFactory by lazy {
        HlsMediaSource.Factory(dataSourceFactory)
            .setAllowChunklessPreparation(true)
    }

    private val progressiveTsMediaSourceFactory by lazy {
        ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            updatePlaybackStatus()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePlaybackStatus()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            updatePlaybackStatus()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                _videoResolution.value = "${videoSize.width}×${videoSize.height}"
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // A live HLS stream moved past our position: jump back to the live edge (capped).
            if (consumeBehindLiveWindowRetry(error.errorCode)) {
                _exoPlayer?.let { player ->
                    player.seekToDefaultPosition()
                    player.prepare()
                    return
                }
            }
            _playbackStatus.value = PlaybackStatus.Error(mapPlaybackError(error))
        }
    }

    fun prepareAndPlay(channel: Channel) {
        currentChannel = channel
        currentVodUrl = null
        currentVodStartMs = 0L
        behindLiveWindowRetries = 0
        _videoResolution.value = null

        if (!M3uParser.isValidHttpUrl(channel.streamUrl)) {
            _playbackStatus.value = PlaybackStatus.Error(
                PlaybackError(
                    kind = PlaybackErrorKind.INVALID_URL,
                    detail = "",
                )
            )
            return
        }

        val player = ensurePlayer()
        _playbackStatus.value = PlaybackStatus.Buffering

        val mediaSource = buildMediaSource(channel)
        player.setMediaSource(mediaSource)
        player.volume = if (_isMuted.value) 0f else 1f
        player.playWhenReady = true
        player.prepare()
    }

    fun prepareAndPlayVod(
        streamUrl: String,
        startPositionMs: Long = 0L,
        playWhenReady: Boolean = true,
    ) {
        currentChannel = null
        currentVodUrl = streamUrl
        currentVodStartMs = startPositionMs.coerceAtLeast(0L)
        behindLiveWindowRetries = 0
        _videoResolution.value = null

        if (!M3uParser.isValidHttpUrl(streamUrl)) {
            _playbackStatus.value = PlaybackStatus.Error(
                PlaybackError(
                    kind = PlaybackErrorKind.INVALID_URL,
                    detail = "",
                )
            )
            return
        }

        val player = ensurePlayer()
        _playbackStatus.value = if (playWhenReady) PlaybackStatus.Buffering else PlaybackStatus.Paused

        val mediaSource = buildVodMediaSource(streamUrl)
        if (currentVodStartMs > 0L) {
            player.setMediaSource(mediaSource, currentVodStartMs)
        } else {
            player.setMediaSource(mediaSource)
        }
        player.volume = if (_isMuted.value) 0f else 1f
        player.playWhenReady = playWhenReady
        player.prepare()
    }

    /** Stops the active stream cleanly before probing/switching to a new channel on a reused engine. */
    fun stopForSwitch() {
        behindLiveWindowRetries = 0
        _videoResolution.value = null
        _playbackStatus.value = PlaybackStatus.Buffering
        _exoPlayer?.let { player ->
            player.stop()
            player.clearMediaItems()
        }
    }

    fun retry() {
        val vodUrl = currentVodUrl
        if (vodUrl != null) {
            val resumePos = getCurrentPositionMs().takeIf { it > 0L } ?: currentVodStartMs
            prepareAndPlayVod(vodUrl, resumePos)
            return
        }
        val channel = currentChannel ?: return
        prepareAndPlay(channel)
    }

    fun getCurrentPositionMs(): Long = (_exoPlayer?.currentPosition ?: 0L).coerceAtLeast(0L)

    fun getDurationMs(): Long {
        val d = _exoPlayer?.duration ?: C.TIME_UNSET
        return if (d == C.TIME_UNSET || d < 0L) 0L else d
    }

    fun seekTo(positionMs: Long) {
        val player = _exoPlayer ?: return
        val duration = getDurationMs()
        val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        player.seekTo(target)
    }

    fun seekBy(deltaMs: Long) {
        seekTo(getCurrentPositionMs() + deltaMs)
    }

    fun getAudioTracks(): List<MediaTrackOption> = readTracks(C.TRACK_TYPE_AUDIO, MediaTrackKind.AUDIO)

    fun getSubtitleTracks(): List<MediaTrackOption> = readTracks(C.TRACK_TYPE_TEXT, MediaTrackKind.SUBTITLE)

    fun selectAudioTrack(option: MediaTrackOption) {
        val player = _exoPlayer ?: return
        val groups = player.currentTracks.groups
        val group = groups.getOrNull(option.groupIndex) ?: return
        val builder = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .addOverride(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
        player.trackSelectionParameters = builder.build()
    }

    fun selectSubtitleTrack(option: MediaTrackOption?) {
        val player = _exoPlayer ?: return
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (option == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val group = player.currentTracks.groups.getOrNull(option.groupIndex) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .addOverride(TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex)))
        }
        player.trackSelectionParameters = builder.build()
    }

    private fun readTracks(trackType: Int, kind: MediaTrackKind): List<MediaTrackOption> {
        val player = _exoPlayer ?: return emptyList()
        val groups = player.currentTracks.groups
        val result = mutableListOf<MediaTrackOption>()
        var trackNumber = 1
        groups.forEachIndexed { groupIdx, group ->
            if (group.type != trackType) return@forEachIndexed
            for (trackIdx in 0 until group.length) {
                if (!group.isTrackSupported(trackIdx)) continue
                val format = group.getTrackFormat(trackIdx)
                val lang = format.language?.takeIf { it.isNotBlank() && it != "und" }
                val label = format.label?.takeIf { it.isNotBlank() }
                    ?: lang?.uppercase()
                    ?: LocaleHelper.wrapContext(context).getString(R.string.track_numbered, trackNumber)
                val detail = if (lang != null && !label.contains(lang, ignoreCase = true)) {
                    "$label ($lang)"
                } else {
                    label
                }
                result.add(
                    MediaTrackOption(
                        id = "${kind.name}_${groupIdx}_$trackIdx",
                        kind = kind,
                        label = detail,
                        language = lang,
                        isSelected = group.isTrackSelected(trackIdx),
                        groupIndex = groupIdx,
                        trackIndex = trackIdx,
                    )
                )
                trackNumber++
            }
        }
        return result
    }

    fun togglePlayPause() {
        val player = _exoPlayer ?: return
        if (player.playbackState == Player.STATE_ENDED) {
            retry()
            return
        }
        if (player.playWhenReady) {
            player.pause()
        } else {
            player.play()
        }
        updatePlaybackStatus()
    }

    fun setPaused(paused: Boolean) {
        val player = _exoPlayer ?: return
        if (paused) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                retry()
                return
            }
            player.play()
        }
        updatePlaybackStatus()
    }

    fun toggleMute() {
        setMuted(!_isMuted.value)
    }

    fun setMuted(muted: Boolean) {
        _isMuted.value = muted
        val player = _exoPlayer ?: return
        player.volume = if (muted) 0f else 1f
        if (audioFocusFollowsMute) {
            player.setAudioAttributes(audioAttributes, handlesAudioFocus)
        }
    }

    fun pauseForBackground() {
        _exoPlayer?.pause()
    }

    fun ensurePlayer(): ExoPlayer {
        val existing = _exoPlayer
        if (existing != null) return existing

        val loadControl = when (bufferMode) {
            BufferMode.LOW -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 5_000,
                    /* maxBufferMs = */ 15_000,
                    /* bufferForPlaybackMs = */ 1_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 2_000,
                )
                .setBackBuffer(/* backBufferDurationMs = */ 5_000, /* retainBackBufferFromKeyframe = */ true)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()

            BufferMode.NORMAL -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 15_000,
                    /* maxBufferMs = */ 35_000,
                    /* bufferForPlaybackMs = */ 2_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 4_000,
                )
                .setBackBuffer(/* backBufferDurationMs = */ 15_000, /* retainBackBufferFromKeyframe = */ true)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()

            BufferMode.HIGH -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 30_000,
                    /* maxBufferMs = */ 60_000,
                    /* bufferForPlaybackMs = */ 3_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 8_000,
                )
                .setBackBuffer(/* backBufferDurationMs = */ 30_000, /* retainBackBufferFromKeyframe = */ true)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build()
        }

        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(decoderFallbackEnabled)

        return ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(defaultMediaSourceFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ handlesAudioFocus)
            .setHandleAudioBecomingNoisy(true)
            .setLoadControl(loadControl)
            .build()
            .apply {
                addListener(playerListener)
                volume = if (_isMuted.value) 0f else 1f
                _exoPlayer = this
            }
    }

    fun release() {
        behindLiveWindowRetries = 0
        val player = _exoPlayer ?: return
        _exoPlayer = null
        player.removeListener(playerListener)
        player.stop()
        player.clearMediaItems()
        player.release()
        _videoResolution.value = null
        _playbackStatus.value = PlaybackStatus.Idle
    }

    private fun buildMediaSource(channel: Channel): MediaSource {
        val pathOnly = channel.streamUrl.substringBefore('?').substringBefore('#').lowercase()
        val mediaItemBuilder = MediaItem.Builder().setUri(channel.streamUrl)

        return when {
            pathOnly.endsWith(".m3u8") || channel.streamType == StreamType.HLS -> {
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                hlsMediaSourceFactory.createMediaSource(mediaItemBuilder.build())
            }

            pathOnly.endsWith(".ts") ||
                pathOnly.endsWith(".mpegts") ||
                pathOnly.endsWith(".m2ts") ||
                pathOnly.endsWith(".mpeg") -> {
                mediaItemBuilder.setMimeType(MimeTypes.VIDEO_MP2T)
                progressiveTsMediaSourceFactory.createMediaSource(mediaItemBuilder.build())
            }

            else -> {
                // Extensionless IPTV endpoints: let Media3 sniff HLS vs MPEG-TS vs progressive
                defaultMediaSourceFactory.createMediaSource(mediaItemBuilder.build())
            }
        }
    }

    private fun buildVodMediaSource(streamUrl: String): MediaSource {
        val pathOnly = streamUrl.substringBefore('?').substringBefore('#').lowercase()
        val mediaItemBuilder = MediaItem.Builder().setUri(streamUrl)
        return when {
            pathOnly.endsWith(".m3u8") -> {
                mediaItemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                hlsMediaSourceFactory.createMediaSource(mediaItemBuilder.build())
            }

            else -> {
                defaultMediaSourceFactory.createMediaSource(mediaItemBuilder.build())
            }
        }
    }

    private fun updatePlaybackStatus() {
        val player = _exoPlayer ?: run {
            _playbackStatus.value = PlaybackStatus.Idle
            return
        }
        if (player.playerError != null) return

        if (player.playbackState == Player.STATE_READY) {
            behindLiveWindowRetries = 0
        }

        _playbackStatus.value = when (player.playbackState) {
            Player.STATE_IDLE -> PlaybackStatus.Idle
            Player.STATE_BUFFERING -> PlaybackStatus.Buffering
            Player.STATE_ENDED -> PlaybackStatus.Ended
            Player.STATE_READY -> {
                if (player.playWhenReady) PlaybackStatus.Playing else PlaybackStatus.Paused
            }
            else -> PlaybackStatus.Idle
        }
    }

    internal fun consumeBehindLiveWindowRetry(errorCode: Int): Boolean {
        if (errorCode != PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) return false
        if (behindLiveWindowRetries >= MAX_BEHIND_LIVE_WINDOW_RETRIES) return false
        behindLiveWindowRetries++
        return true
    }

    internal companion object {
        const val MAX_BEHIND_LIVE_WINDOW_RETRIES = 3

        internal fun collectCauses(root: Throwable?, maxDepth: Int = 8): List<Throwable> {
            if (root == null) return emptyList()
            val visited = HashSet<Throwable>()
            val result = mutableListOf<Throwable>()
            var current: Throwable? = root
            while (current != null && result.size < maxDepth && visited.add(current)) {
                result.add(current)
                current = current.cause
            }
            return result
        }

        internal fun mapPlaybackError(error: PlaybackException): PlaybackError {
            val causes = collectCauses(error.cause)
            val httpStatusCause = causes.firstOrNull {
                it is HttpDataSource.InvalidResponseCodeException
            } as? HttpDataSource.InvalidResponseCodeException
            val hasTimeout = causes.any { it is SocketTimeoutException }
            val hasNetworkCause = causes.any {
                it is UnknownHostException ||
                    it is HttpDataSource.CleartextNotPermittedException ||
                    it is HttpDataSource.HttpDataSourceException
            }

            val kind = when {
                hasTimeout ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> {
                    PlaybackErrorKind.TIMEOUT
                }

                hasNetworkCause ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
                    PlaybackErrorKind.NETWORK
                }

                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED -> {
                    PlaybackErrorKind.INVALID_SOURCE
                }

                error.errorCode == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ||
                    error.errorCode == PlaybackException.ERROR_CODE_DECODING_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> {
                    PlaybackErrorKind.CODEC
                }

                else -> PlaybackErrorKind.UNKNOWN
            }

            val httpStatusCode = httpStatusCause?.responseCode

            val detail = if (httpStatusCode != null) {
                ""
            } else {
                error.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: error.errorCodeName
            }

            return PlaybackError(
                kind = kind,
                detail = detail,
                errorCodeName = error.errorCodeName,
                httpStatusCode = httpStatusCode,
            )
        }
    }
}
