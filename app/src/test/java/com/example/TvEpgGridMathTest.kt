package com.example

import com.example.model.EpgProgramme
import com.example.ui.tv.TvEpgGridMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvEpgGridMathTest {

    private val halfHour = TvEpgGridMath.HALF_HOUR_MS
    private val minute = 60_000L

    @Test
    fun floorToHalfHour_roundsDownToSlotBoundary() {
        val base = 1_700_000_400_000L // exact 30m multiple? compute safely:
        val slotStart = (base / halfHour) * halfHour
        assertEquals(slotStart, TvEpgGridMath.floorToHalfHour(slotStart))
        assertEquals(slotStart, TvEpgGridMath.floorToHalfHour(slotStart + 14 * minute))
        assertEquals(slotStart, TvEpgGridMath.floorToHalfHour(slotStart + 29 * minute + 59_000L))
        assertEquals(slotStart + halfHour, TvEpgGridMath.floorToHalfHour(slotStart + halfHour))
    }

    @Test
    fun timelineSlots_producesExpectedCountAndSpacing() {
        val start = 3_600_000L
        val slots = TvEpgGridMath.timelineSlots(start, windowHours = 4)
        assertEquals(8, slots.size)
        assertEquals(start, slots.first())
        assertEquals(start + 7 * halfHour, slots.last())
    }

    @Test
    fun clampProgrammes_clipsPastAndFutureAndMarksLive() {
        val windowStart = 100 * minute
        val windowEnd = windowStart + 120 * minute
        val now = windowStart + 20 * minute

        val programmes = listOf(
            // Completely before window
            EpgProgramme(title = "Old", startMs = windowStart - 60 * minute, stopMs = windowStart),
            // Starts before, ends inside (live)
            EpgProgramme(title = "Live Show", startMs = windowStart - 15 * minute, stopMs = windowStart + 45 * minute),
            // Inside and extends past end
            EpgProgramme(title = "Late Movie", startMs = windowStart + 60 * minute, stopMs = windowEnd + 40 * minute),
            // Completely after window
            EpgProgramme(title = "Tomorrow", startMs = windowEnd, stopMs = windowEnd + 60 * minute),
        )

        val blocks = TvEpgGridMath.clampProgrammes(programmes, windowStart, windowEnd, now)
        assertEquals(2, blocks.size)

        assertEquals("Live Show", blocks[0].programme.title)
        assertEquals(0f, blocks[0].startOffsetMinutes, 0.001f)
        assertEquals(45f, blocks[0].durationMinutes, 0.001f)
        assertTrue(blocks[0].isLive)

        assertEquals("Late Movie", blocks[1].programme.title)
        assertEquals(60f, blocks[1].startOffsetMinutes, 0.001f)
        assertEquals(60f, blocks[1].durationMinutes, 0.001f)
        assertFalse(blocks[1].isLive)
    }

    @Test
    fun clampProgrammes_handlesEmptyAndInvalidWindow() {
        assertTrue(TvEpgGridMath.clampProgrammes(null, 0L, 1000L, 500L).isEmpty())
        assertTrue(TvEpgGridMath.clampProgrammes(emptyList(), 0L, 1000L, 500L).isEmpty())
        val prog = listOf(EpgProgramme("Show", 0L, 1000L))
        assertTrue(TvEpgGridMath.clampProgrammes(prog, 1000L, 1000L, 1000L).isEmpty())
    }
}
