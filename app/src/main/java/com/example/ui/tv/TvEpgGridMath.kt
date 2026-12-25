package com.example.ui.tv

import com.example.model.EpgProgramme

/**
 * Pure timeline calculation helpers for the Android TV EPG grid.
 */
object TvEpgGridMath {

    const val HALF_HOUR_MS = 30L * 60_000L
    const val DEFAULT_WINDOW_HOURS = 12

    data class ClampedProgrammeBlock(
        val programme: EpgProgramme,
        val startOffsetMinutes: Float,
        val durationMinutes: Float,
        val isLive: Boolean,
    )

    /** Rounds [nowMs] down to the start of its 30-minute slot. */
    fun floorToHalfHour(nowMs: Long): Long =
        (nowMs / HALF_HOUR_MS) * HALF_HOUR_MS

    /** Generates 30-minute slot timestamps covering [windowHours] starting at [windowStartMs]. */
    fun timelineSlots(windowStartMs: Long, windowHours: Int = DEFAULT_WINDOW_HOURS): List<Long> {
        val count = (windowHours * 2).coerceAtLeast(2)
        return List(count) { idx -> windowStartMs + idx * HALF_HOUR_MS }
    }

    /**
     * Clips [programmes] to the visible window `[windowStartMs, windowEndMs]` and returns
     * sorted blocks with offset & duration in minutes.
     */
    fun clampProgrammes(
        programmes: List<EpgProgramme>?,
        windowStartMs: Long,
        windowEndMs: Long,
        nowMs: Long,
    ): List<ClampedProgrammeBlock> {
        if (programmes.isNullOrEmpty() || windowEndMs <= windowStartMs) return emptyList()
        return programmes
            .asSequence()
            .filter { it.stopMs > windowStartMs && it.startMs < windowEndMs }
            .sortedBy { it.startMs }
            .map { prog ->
                val clampedStart = prog.startMs.coerceAtLeast(windowStartMs)
                val clampedStop = prog.stopMs.coerceAtMost(windowEndMs)
                val offsetMin = (clampedStart - windowStartMs) / 60_000f
                val durationMin = ((clampedStop - clampedStart) / 60_000f).coerceAtLeast(1f)
                val isLive = nowMs >= prog.startMs && nowMs < prog.stopMs
                ClampedProgrammeBlock(
                    programme = prog,
                    startOffsetMinutes = offsetMin,
                    durationMinutes = durationMin,
                    isLive = isLive,
                )
            }
            .toList()
    }
}
