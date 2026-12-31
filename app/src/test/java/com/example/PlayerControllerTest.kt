package com.example

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.test.core.app.ApplicationProvider
import com.example.model.Channel
import com.example.model.PlaybackErrorKind
import com.example.model.PlaybackSettings
import com.example.model.PlaybackStatus
import com.example.model.StreamType
import com.example.network.HttpClientProvider
import com.example.player.PlayerController
import com.example.storage.AndroidBackupStorageAdapter
import com.example.storage.BackupPlaybackData
import com.example.storage.PlaybackPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlayerControllerTest {

    private lateinit var controller: PlayerController

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        controller = PlayerController(context)
    }

    @After
    fun tearDown() {
        controller.release()
    }

    @Test
    fun streamingClientIsIsolatedFromApiClient() {
        assertNotSame(HttpClientProvider.client, HttpClientProvider.streamingClient)
        assertNotSame(HttpClientProvider.client.dispatcher, HttpClientProvider.streamingClient.dispatcher)
        assertNotSame(HttpClientProvider.client.connectionPool, HttpClientProvider.streamingClient.connectionPool)
    }

    @Test
    fun behindLiveWindowRetryIsCappedAndResetsOnSwitchOrRelease() {
        repeat(PlayerController.MAX_BEHIND_LIVE_WINDOW_RETRIES) {
            assertTrue(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))
        }
        assertFalse(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))
        assertFalse(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))

        controller.stopForSwitch()
        assertTrue(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))

        repeat(PlayerController.MAX_BEHIND_LIVE_WINDOW_RETRIES - 1) {
            assertTrue(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))
        }
        assertFalse(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))

        controller.release()
        assertTrue(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))
    }

    @Test
    fun behindLiveWindowRetryResetsOnNewChannelOrVodCall() {
        repeat(PlayerController.MAX_BEHIND_LIVE_WINDOW_RETRIES) {
            controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW)
        }
        assertFalse(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))

        // Even an invalid URL call resets retry state for the next media item
        controller.prepareAndPlay(
            Channel(
                id = "invalid",
                name = "Invalid",
                streamUrl = "not-a-url",
                logoUrl = null,
                groupTitle = "Test",
                streamType = StreamType.HLS,
            )
        )
        assertEquals(
            PlaybackErrorKind.INVALID_URL,
            (controller.playbackStatus.value as PlaybackStatus.Error).error.kind,
        )
        assertTrue(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))

        repeat(PlayerController.MAX_BEHIND_LIVE_WINDOW_RETRIES - 1) {
            controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW)
        }
        assertFalse(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))

        controller.prepareAndPlayVod("ftp://invalid.example/video.mp4")
        assertEquals(
            PlaybackErrorKind.INVALID_URL,
            (controller.playbackStatus.value as PlaybackStatus.Error).error.kind,
        )
        assertTrue(controller.consumeBehindLiveWindowRetry(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW))
    }

    @Test
    fun mapPlaybackErrorInspectsNestedCausesAndCleartextCode() {
        val nestedTimeout = PlaybackException(
            "Wrapped timeout",
            IOException("outer", SocketTimeoutException("read timed out")),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
        assertEquals(PlaybackErrorKind.TIMEOUT, PlayerController.mapPlaybackError(nestedTimeout).kind)

        val nestedUnknownHost = PlaybackException(
            "Wrapped DNS",
            IOException("outer", UnknownHostException("no such host")),
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )
        assertEquals(PlaybackErrorKind.NETWORK, PlayerController.mapPlaybackError(nestedUnknownHost).kind)

        val dataSpec = DataSpec.Builder().setUri("https://example.test/live.m3u8").build()
        val nestedHttp = PlaybackException(
            "Bad HTTP",
            IOException(
                "outer",
                HttpDataSource.InvalidResponseCodeException(
                    404,
                    "Not Found",
                    null,
                    emptyMap(),
                    dataSpec,
                    ByteArray(0),
                ),
            ),
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        )
        val mappedHttp = PlayerController.mapPlaybackError(nestedHttp)
        assertEquals(PlaybackErrorKind.NETWORK, mappedHttp.kind)
        assertEquals(404, mappedHttp.httpStatusCode)
        assertEquals("", mappedHttp.detail)

        val cleartext = PlaybackException(
            "Cleartext HTTP traffic not permitted",
            HttpDataSource.CleartextNotPermittedException(IOException("cleartext"), dataSpec),
            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        )
        val mappedCleartext = PlayerController.mapPlaybackError(cleartext)
        assertEquals(PlaybackErrorKind.NETWORK, mappedCleartext.kind)
        assertNull(mappedCleartext.httpStatusCode)

        val cleartextNoCause = PlaybackException(
            "Cleartext blocked",
            null,
            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
        )
        assertEquals(PlaybackErrorKind.NETWORK, PlayerController.mapPlaybackError(cleartextNoCause).kind)
    }

    @Test
    fun mapPlaybackErrorHandlesCodecSourceUnknownAndCyclicCauses() {
        val malformed = PlaybackException(
            "Malformed manifest",
            null,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        )
        assertEquals(PlaybackErrorKind.INVALID_SOURCE, PlayerController.mapPlaybackError(malformed).kind)

        val codec = PlaybackException(
            "Decoder init failed",
            null,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        )
        assertEquals(PlaybackErrorKind.CODEC, PlayerController.mapPlaybackError(codec).kind)

        val root = IOException("loop-a")
        val child = IOException("loop-b", root)
        root.initCause(child)
        val cyclic = PlaybackException("Cyclic error", root, PlaybackException.ERROR_CODE_UNSPECIFIED)
        assertEquals(PlaybackErrorKind.UNKNOWN, PlayerController.mapPlaybackError(cyclic).kind)
        assertEquals(2, PlayerController.collectCauses(root).size)
    }

    @Test
    fun muteToggleUpdatesStateFlowWithoutInitializedPlayer() {
        assertFalse(controller.isMuted.value)
        controller.toggleMute()
        assertTrue(controller.isMuted.value)
        controller.setMuted(false)
        assertFalse(controller.isMuted.value)
    }

    @Test
    fun playbackSettingsPersistAndRoundTripThroughBackup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PlaybackPreferences(context)
        val custom = PlaybackSettings(
            useMpv = true,
            startOnLastChannel = true,
            showStartupTiming = true,
            mpvDeinterlace = true,
            decoderFallbackEnabled = false,
            autoFailoverEnabled = false,
            mpvHwDecode = false,
        )
        prefs.save(custom)
        assertEquals(custom, prefs.load())

        val encoded = AndroidBackupStorageAdapter.encodePlayback(
            BackupPlaybackData(
                settings = custom,
                livePreviewEnabled = false,
                lastChannelHash = "abc123",
            )
        )
        val decoded = AndroidBackupStorageAdapter.decodePlayback(encoded)
        assertEquals(custom, decoded.settings)
        assertFalse(decoded.livePreviewEnabled)
        assertEquals("abc123", decoded.lastChannelHash)
    }
}
