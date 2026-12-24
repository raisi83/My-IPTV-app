package com.example.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import com.example.model.BufferMode
import com.example.model.Channel
import com.example.model.PlaybackError
import com.example.model.PlaybackErrorKind
import com.example.model.PlaybackStatus
import com.example.model.StreamType
import com.example.network.HttpClientProvider
import com.example.parser.M3uParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@OptIn(UnstableApi::class)
class PlayerController(
    private val context: Context,
    private val bufferMode: BufferMode = BufferMode.NORMAL,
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

    private val dataSourceFactory by lazy {
        val okHttpDataSourceFactory = OkHttpDataSource.Factory(HttpClientProvider.client)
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
            _playbackStatus.value = PlaybackStatus.Error(mapPlaybackError(error))
        }
    }

    fun prepareAndPlay(channel: Channel) {
        currentChannel = channel
        _videoResolution.value = null

        if (!M3uParser.isValidHttpUrl(channel.streamUrl)) {
            _playbackStatus.value = PlaybackStatus.Error(
                PlaybackError(
                    kind = PlaybackErrorKind.INVALID_URL,
                    detail = channel.streamUrl,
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

    fun retry() {
        val channel = currentChannel ?: return
        prepareAndPlay(channel)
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

    fun toggleMute() {
        val nextMuted = !_isMuted.value
        _isMuted.value = nextMuted
        _exoPlayer?.volume = if (nextMuted) 0f else 1f
    }

    fun pauseForBackground() {
        _exoPlayer?.pause()
    }

    fun ensurePlayer(): ExoPlayer {
        val existing = _exoPlayer
        if (existing != null) return existing

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val loadControl = when (bufferMode) {
            BufferMode.LOW -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 5_000,
                    /* maxBufferMs = */ 15_000,
                    /* bufferForPlaybackMs = */ 1_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 2_000,
                )
                .build()

            BufferMode.NORMAL -> DefaultLoadControl.Builder().build()

            BufferMode.HIGH -> DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 30_000,
                    /* maxBufferMs = */ 60_000,
                    /* bufferForPlaybackMs = */ 3_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 8_000,
                )
                .build()
        }

        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(defaultMediaSourceFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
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

    private fun updatePlaybackStatus() {
        val player = _exoPlayer ?: run {
            _playbackStatus.value = PlaybackStatus.Idle
            return
        }
        if (player.playerError != null) return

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

    private fun mapPlaybackError(error: PlaybackException): PlaybackError {
        val cause = error.cause
        val kind = when {
            cause is SocketTimeoutException ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> {
                PlaybackErrorKind.TIMEOUT
            }

            cause is UnknownHostException ||
                cause is HttpDataSource.HttpDataSourceException ||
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

        val httpStatusCode = if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
            val httpCause = cause as? HttpDataSource.InvalidResponseCodeException
            httpCause?.responseCode
        } else {
            null
        }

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
