package com.example

import android.graphics.SurfaceTexture
import android.media.AudioManager
import android.view.Surface
import com.example.player.MpvController
import com.example.player.MpvEngine
import com.example.player.MpvStatus
import dev.jdtech.mpv.MPVLib
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MpvControllerTest {

    private lateinit var surfaceTexture: SurfaceTexture
    private lateinit var surface: Surface
    private lateinit var fakeEngine: FakeMpvEngine
    private lateinit var controller: MpvController

    @Before
    fun setUp() {
        surfaceTexture = SurfaceTexture(0)
        surface = Surface(surfaceTexture)
        fakeEngine = FakeMpvEngine()
        controller = MpvController(
            mpv = fakeEngine,
            requestAudioFocus = {},
            abandonAudioFocus = {},
        )
    }

    @After
    fun tearDown() {
        surface.release()
        surfaceTexture.release()
    }

    @Test
    fun transientFocusLossResumesOnGain() {
        controller.play("https://example.test/live.ts")
        controller.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(controller.paused)
        controller.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(controller.paused)
    }

    @Test
    fun focusGainKeepsUserPause() {
        controller.play("https://example.test/live.ts")
        controller.pause(true)
        controller.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        controller.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(controller.paused)
    }

    @Test
    fun vodAttachResumesFromLastPositionAndGuardsNearZeroReads() {
        fakeEngine.durationSec = 3600.0
        controller.playVod("https://example.test/movie.mp4", startPositionMs = 0L)
        controller.attach(surface)
        controller.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)

        // Advance playback to 5 minutes (300_000 ms)
        fakeEngine.timePosSec = 300.0
        assertEquals(300_000L, controller.getPositionMs())

        // Leave app: surface destroyed -> detach
        controller.detach()
        assertEquals("stop", fakeEngine.commands.last().first())
        // mpv resets time-pos to 0 after stop
        fakeEngine.timePosSec = 0.0

        // Return to app: surface recreated -> attach
        fakeEngine.commands.clear()
        controller.attach(surface)

        assertTrue(controller.isResumeSeekPending)
        assertEquals(300_000L, controller.getPositionMs())
        assertTrue(fakeEngine.commands.any { it[0] == "loadfile" })

        // Before playback restart completes, near-zero time-pos must not clobber lastPositionMs
        controller.event(MPVLib.MpvEvent.MPV_EVENT_START_FILE)
        fakeEngine.timePosSec = 0.2
        assertEquals(300_000L, controller.getPositionMs())
        assertTrue(controller.isResumeSeekPending)

        // PLAYBACK_RESTART dispatches absolute seek to 300.0s
        controller.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        assertTrue(fakeEngine.commands.any { it[0] == "seek" && it[1] == "300.0" && it[2] == "absolute" })

        // While mpv is still near 0s right after issuing seek, position remains guarded
        fakeEngine.timePosSec = 0.5
        assertEquals(300_000L, controller.getPositionMs())
        assertTrue(controller.isResumeSeekPending)

        // Once mpv settles near the target, guard clears and normal tracking resumes
        fakeEngine.timePosSec = 299.5
        assertEquals(299_500L, controller.getPositionMs())
        assertFalse(controller.isResumeSeekPending)
    }

    @Test
    fun vodPausedBeforeDetachStaysPausedOnAttach() {
        controller.playVod("https://example.test/movie.mp4", startPositionMs = 0L)
        controller.attach(surface)
        controller.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)

        fakeEngine.timePosSec = 120.0
        controller.getPositionMs()
        controller.pause(true)
        assertTrue(controller.paused)

        controller.detach()
        fakeEngine.boolProps.clear()
        fakeEngine.commands.clear()

        controller.attach(surface)
        assertTrue(controller.paused)
        assertEquals(true, fakeEngine.boolProps["pause"])
        assertTrue(controller.isResumeSeekPending)
        assertEquals(120_000L, controller.getPositionMs())
    }

    @Test
    fun vodPlayingBeforeDetachStaysPlayingOnAttach() {
        controller.playVod("https://example.test/movie.mp4", startPositionMs = 0L)
        controller.attach(surface)
        controller.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)

        fakeEngine.timePosSec = 45.0
        controller.getPositionMs()
        assertFalse(controller.paused)

        controller.detach()
        fakeEngine.boolProps.clear()

        controller.attach(surface)
        assertFalse(controller.paused)
        assertEquals(false, fakeEngine.boolProps["pause"])
        assertEquals(45_000L, controller.getPositionMs())
    }

    @Test
    fun manualSeekClearsPendingResumeGuardImmediately() {
        fakeEngine.durationSec = 1000.0
        controller.playVod("https://example.test/movie.mp4", startPositionMs = 200_000L)
        controller.attach(surface)
        assertTrue(controller.isResumeSeekPending)

        controller.seekTo(10_000L)
        assertFalse(controller.isResumeSeekPending)
        fakeEngine.timePosSec = 10.0
        assertEquals(10_000L, controller.getPositionMs())
    }

    @Test
    fun endedVodDoesNotRestartOrLoseCompletedStateOnAttach() {
        fakeEngine.durationSec = 600.0
        controller.playVod("https://example.test/movie.mp4", startPositionMs = 0L)
        controller.attach(surface)
        controller.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)

        fakeEngine.timePosSec = 599.0
        controller.getPositionMs()
        fakeEngine.eofReached = true
        controller.event(MPVLib.MpvEvent.MPV_EVENT_END_FILE)
        assertEquals(MpvStatus.ENDED, controller.status)

        controller.detach()
        fakeEngine.commands.clear()
        fakeEngine.timePosSec = 0.0

        controller.attach(surface)
        assertEquals(MpvStatus.ENDED, controller.status)
        assertEquals(599_000L, controller.getPositionMs())
        assertTrue("Ended VOD must not call loadfile on re-attach", fakeEngine.commands.none { it[0] == "loadfile" })
    }

    @Test
    fun liveTvDetachAndAttachBehaviorUnchanged() {
        controller.play("https://example.test/live.m3u8")
        controller.attach(surface)
        controller.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)

        fakeEngine.timePosSec = 60.0
        controller.getPositionMs()
        controller.pause(true)

        controller.detach()
        fakeEngine.commands.clear()
        fakeEngine.boolProps.clear()

        controller.attach(surface)
        assertFalse(controller.paused)
        assertFalse(controller.isResumeSeekPending)
        assertEquals(false, fakeEngine.boolProps["pause"])
        assertTrue(fakeEngine.commands.any { it[0] == "loadfile" })

        controller.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        assertTrue("Live TV must not issue resume seek", fakeEngine.commands.none { it[0] == "seek" })
    }

    @Test
    fun eventsDispatchThroughMainRunnerAndIgnoreAfterRelease() {
        val queued = mutableListOf<Runnable>()
        val deferredEngine = FakeMpvEngine()
        val deferredController = MpvController(
            mpv = deferredEngine,
            requestAudioFocus = {},
            abandonAudioFocus = {},
            runOnMain = { queued.add(it) },
        )
        deferredController.play("https://example.test/live.ts")
        deferredController.attach(surface)

        deferredController.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)
        assertEquals(MpvStatus.LOADING, deferredController.status)
        assertEquals(1, queued.size)

        queued.removeAt(0).run()
        assertEquals(MpvStatus.PLAYING, deferredController.status)

        deferredController.event(MPVLib.MpvEvent.MPV_EVENT_END_FILE)
        deferredController.release()
        queued.removeAt(0).run()
        assertEquals(MpvStatus.PLAYING, deferredController.status)
    }

    @Test
    fun muteResizeLanguagesAndStopForSwitchApplyToEngine() {
        controller.mute(true)
        assertTrue(controller.isMuted)
        assertEquals(true, fakeEngine.boolProps["mute"])

        controller.setResizeMode(com.example.model.VideoResizeMode.RATIO_16_9)
        assertEquals("yes", fakeEngine.stringProps["keepaspect"])
        assertEquals("0.0", fakeEngine.stringProps["panscan"])
        assertEquals("16:9", fakeEngine.stringProps["video-aspect-override"])

        controller.setPreferredLanguages("fa", "en")
        assertEquals("fa,fas,per", fakeEngine.stringProps["alang"])
        assertEquals("en,eng", fakeEngine.stringProps["slang"])

        controller.play("https://example.test/ch1.ts")
        controller.attach(surface)
        controller.event(MPVLib.MpvEvent.MPV_EVENT_END_FILE)
        assertEquals(MpvStatus.ERROR, controller.status)

        controller.stopForSwitch()
        assertEquals(MpvStatus.LOADING, controller.status)
        assertEquals(null, controller.currentUrl)
        assertEquals("stop", fakeEngine.commands.last().first())
    }

    @Test
    fun vodDisconnectNearEndWithoutEofReportsErrorAndBufferingTracksCache() {
        fakeEngine.durationSec = 600.0
        controller.playVod("https://example.test/movie.mp4", startPositionMs = 0L)
        controller.attach(surface)
        controller.event(MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART)

        fakeEngine.stringProps["paused-for-cache"] = "yes"
        controller.readHealthSnapshot()
        assertTrue(controller.isBuffering)

        fakeEngine.stringProps["paused-for-cache"] = "no"
        controller.readHealthSnapshot()
        assertFalse(controller.isBuffering)

        fakeEngine.timePosSec = 598.0
        controller.getPositionMs()
        fakeEngine.eofReached = false
        controller.event(MPVLib.MpvEvent.MPV_EVENT_END_FILE)
        assertEquals(MpvStatus.ERROR, controller.status)

        controller.setDeinterlace(true)
        assertEquals("mediacodec-copy", fakeEngine.stringProps["hwdec"])
        assertEquals("yes", fakeEngine.stringProps["deinterlace"])

        controller.setDeinterlace(false)
        assertEquals("no", fakeEngine.stringProps["deinterlace"])
        assertEquals("mediacodec-copy", fakeEngine.stringProps["hwdec"])

        controller.setHwDecode(false)
        assertEquals("no", fakeEngine.stringProps["hwdec"])
        controller.setDeinterlace(true)
        assertEquals("no", fakeEngine.stringProps["hwdec"])
        assertEquals("yes", fakeEngine.stringProps["deinterlace"])
        controller.setHwDecode(true)
        assertEquals("mediacodec-copy", fakeEngine.stringProps["hwdec"])

        controller.detach()
        fakeEngine.stringProps.remove("android-surface-size")
        controller.resize(1920, 1080)
        fakeEngine.stringProps.remove("android-surface-size")
        controller.attach(surface)
        assertEquals("1920x1080", fakeEngine.stringProps["android-surface-size"])
    }

    private class FakeMpvEngine : MpvEngine {
        var timePosSec: Double? = 0.0
        var durationSec: Double? = 0.0
        var eofReached: Boolean = false
        val boolProps = mutableMapOf<String, Boolean>()
        val stringProps = mutableMapOf<String, String>()
        val options = mutableMapOf<String, String>()
        val commands = mutableListOf<List<String>>()

        override fun attachSurface(surface: Surface) = Unit
        override fun detachSurface() = Unit
        override fun setOptionString(name: String, value: String) {
            options[name] = value
        }

        override fun setPropertyString(name: String, value: String) {
            stringProps[name] = value
        }

        override fun setPropertyBoolean(name: String, value: Boolean) {
            boolProps[name] = value
        }

        override fun getPropertyString(name: String): String? = when (name) {
            "time-pos" -> timePosSec?.toString()
            "duration" -> durationSec?.toString()
            "eof-reached" -> if (eofReached) "yes" else "no"
            else -> stringProps[name]
        }

        override fun command(cmd: Array<String>) {
            commands.add(cmd.toList())
        }

        override fun removeObserver(observer: MPVLib.EventObserver) = Unit
        override fun destroy() = Unit
    }
}
