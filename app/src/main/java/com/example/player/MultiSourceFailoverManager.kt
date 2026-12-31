package com.example.player

import com.example.model.BufferMode
import com.example.model.StreamSourceDefaults
import com.example.model.StreamSourceEntry

enum class FailoverReason {
    CONNECTION_ERROR,
    INITIAL_TIMEOUT,
    ABNORMAL_BUFFERING,
    FRAME_FREEZE,
}

data class PlaybackHealthSample(
    val status: MpvStatus,
    val paused: Boolean,
    val timePosMs: Long?,
    val pausedForCache: Boolean,
    val videoWidth: Int,
    val videoHeight: Int,
    val timestampMs: Long,
)

sealed interface FailoverDecision {
    data object None : FailoverDecision

    data class MarkStable(
        val source: StreamSourceEntry,
        val detectedQuality: String?,
        val connectLatencyMs: Long?,
    ) : FailoverDecision

    data class RetrySame(
        val source: StreamSourceEntry,
        val reason: FailoverReason,
    ) : FailoverDecision

    data class SwitchTo(
        val fromSource: StreamSourceEntry,
        val toSource: StreamSourceEntry,
        val reason: FailoverReason,
    ) : FailoverDecision

    data class Exhausted(
        val lastSource: StreamSourceEntry,
        val reason: FailoverReason,
    ) : FailoverDecision
}

/**
 * Pure, deterministic state machine for Smart Multi-Source Live Playback failover.
 * - Ignores brief normal buffering so healthy streams never flap between servers.
 * - Detects real frame freezes (`time-pos` stalled while playing), abnormal prolonged buffering,
 *   initial load timeouts, and hard playback errors.
 * - Enforces bounded retry & switch limits so failover can never loop infinitely.
 */
class MultiSourceFailoverManager(
    initialSources: List<StreamSourceEntry>,
    initialActiveSourceId: String? = null,
    bufferMode: BufferMode = BufferMode.NORMAL,
    private val freezeThresholdMs: Long = DEFAULT_FREEZE_THRESHOLD_MS,
    private val initialLoadTimeoutMs: Long = DEFAULT_INITIAL_LOAD_TIMEOUT_MS,
    private val stablePlaybackResetMs: Long = DEFAULT_STABLE_PLAYBACK_MS,
    private val abnormalBufferThresholdMs: Long = abnormalBufferThresholdFor(bufferMode),
) {
    private var orderedSources: List<StreamSourceEntry> = initialSources
    private var activeId: String = initialActiveSourceId?.takeIf { id ->
        orderedSources.any { it.id == id }
    } ?: orderedSources.firstOrNull()?.id.orEmpty()

    private val attemptedInCycle = mutableSetOf<String>()
    private var retriesOnActive = 0
    private var switchesInCycle = 0
    private var isExhausted = false

    private var sourceStartedAtMs: Long? = null
    private var firstFrameAtMs: Long? = null
    private var loadingStartedAtMs: Long? = null
    private var bufferingStartedAtMs: Long? = null
    private var lastTimePosMs: Long? = null
    private var lastPosAdvancedAtMs: Long? = null
    private var stableSinceMs: Long? = null
    private var reportedStableForId: String? = null

    val sources: List<StreamSourceEntry>
        get() = orderedSources

    val activeSource: StreamSourceEntry?
        get() = orderedSources.firstOrNull { it.id == activeId }

    val exhausted: Boolean
        get() = isExhausted

    val maxTotalSwitches: Int
        get() = if (orderedSources.size <= 1) 0 else (orderedSources.size * 2).coerceIn(2, MAX_SWITCHES_CAP)

    fun updateSources(newOrderedSources: List<StreamSourceEntry>) {
        orderedSources = newOrderedSources
        if (orderedSources.none { it.id == activeId }) {
            activeId = orderedSources.firstOrNull()?.id.orEmpty()
            resetTimers(nowMs = null)
        }
    }

    fun startCycle(sourceId: String, nowMs: Long) {
        if (orderedSources.any { it.id == sourceId }) {
            activeId = sourceId
        }
        attemptedInCycle.clear()
        retriesOnActive = 0
        switchesInCycle = 0
        isExhausted = false
        reportedStableForId = null
        resetTimers(nowMs)
    }

    fun onManualSelect(sourceId: String, nowMs: Long): StreamSourceEntry? {
        val target = orderedSources.firstOrNull { it.id == sourceId } ?: return null
        startCycle(target.id, nowMs)
        return target
    }

    fun markSourceUnreachable(sourceId: String) {
        attemptedInCycle.add(sourceId)
    }

    fun pickNextCandidate(excludeIds: Set<String> = emptySet()): StreamSourceEntry? {
        val blocked = attemptedInCycle + excludeIds + activeId
        return orderedSources.firstOrNull { it.id !in blocked }
    }

    fun evaluate(sample: PlaybackHealthSample): FailoverDecision {
        val current = activeSource ?: return FailoverDecision.None
        if (isExhausted) return FailoverDecision.None
        val now = sample.timestampMs
        if (sourceStartedAtMs == null) sourceStartedAtMs = now

        if (sample.paused) {
            // Do not mistake user pause (or background pause) for a freeze or abnormal buffer.
            loadingStartedAtMs = null
            bufferingStartedAtMs = null
            lastPosAdvancedAtMs = now
            stableSinceMs = null
            return FailoverDecision.None
        }

        if (sample.status == MpvStatus.ERROR) {
            return handleFailure(current, FailoverReason.CONNECTION_ERROR, now)
        }

        if (sample.status == MpvStatus.LOADING) {
            stableSinceMs = null
            bufferingStartedAtMs = null
            val started = loadingStartedAtMs ?: now.also { loadingStartedAtMs = it }
            if (now - started >= initialLoadTimeoutMs) {
                return handleFailure(current, FailoverReason.INITIAL_TIMEOUT, now)
            }
            return FailoverDecision.None
        }

        if (sample.status == MpvStatus.PLAYING) {
            loadingStartedAtMs = null
            if (firstFrameAtMs == null) {
                firstFrameAtMs = now
            }

            // 1) Check buffering (brief buffering is completely ignored until threshold).
            if (sample.pausedForCache) {
                stableSinceMs = null
                val bufStart = bufferingStartedAtMs ?: now.also { bufferingStartedAtMs = it }
                if (now - bufStart >= abnormalBufferThresholdMs) {
                    return handleFailure(current, FailoverReason.ABNORMAL_BUFFERING, now)
                }
                return FailoverDecision.None
            } else {
                bufferingStartedAtMs = null
            }

            // 2) Check frame / timeline freeze when actively playing and NOT paused for cache.
            val pos = sample.timePosMs
            if (pos != null) {
                val prev = lastTimePosMs
                if (prev == null || pos > prev || pos + 5_000L < prev) {
                    lastTimePosMs = pos
                    lastPosAdvancedAtMs = now
                    val stableStart = stableSinceMs ?: now.also { stableSinceMs = it }
                    if (reportedStableForId != current.id && now - stableStart >= stablePlaybackResetMs) {
                        reportedStableForId = current.id
                        attemptedInCycle.clear()
                        retriesOnActive = 0
                        switchesInCycle = 0
                        val latency = sourceStartedAtMs?.let { started ->
                            firstFrameAtMs?.let { first -> (first - started).coerceAtLeast(0L) }
                        }
                        val quality = StreamSourceDefaults.resolutionToQualityLabel(
                            sample.videoWidth,
                            sample.videoHeight,
                        )
                        return FailoverDecision.MarkStable(
                            source = current,
                            detectedQuality = quality,
                            connectLatencyMs = latency,
                        )
                    }
                } else {
                    val lastAdvance = lastPosAdvancedAtMs ?: now.also { lastPosAdvancedAtMs = it }
                    if (now - lastAdvance >= freezeThresholdMs) {
                        return handleFailure(current, FailoverReason.FRAME_FREEZE, now)
                    }
                }
            } else {
                // Live TS/HLS streams may not report time-pos promptly while frames play smoothly.
                val graceMs = if (sample.videoWidth > 0 && sample.videoHeight > 0) {
                    maxOf(freezeThresholdMs * 2L, 20_000L)
                } else {
                    freezeThresholdMs
                }
                val lastAdvance = lastPosAdvancedAtMs ?: now.also { lastPosAdvancedAtMs = it }
                if (now - lastAdvance >= graceMs) {
                    return handleFailure(current, FailoverReason.FRAME_FREEZE, now)
                }
            }
        }
        return FailoverDecision.None
    }

    private fun handleFailure(
        current: StreamSourceEntry,
        reason: FailoverReason,
        nowMs: Long,
    ): FailoverDecision {
        // Single-source channel: keep bounded transient retry behavior (up to 3 retries).
        if (orderedSources.size <= 1) {
            if (retriesOnActive < SINGLE_SOURCE_MAX_RETRIES) {
                retriesOnActive++
                resetTimers(nowMs)
                return FailoverDecision.RetrySame(current, reason)
            }
            isExhausted = true
            return FailoverDecision.Exhausted(current, reason)
        }

        // Allow 1 quick retry on the current source for transient drops/freezes before switching.
        val maxRetriesBeforeSwitch = if (reason == FailoverReason.CONNECTION_ERROR) 0 else 1
        if (retriesOnActive < maxRetriesBeforeSwitch) {
            retriesOnActive++
            resetTimers(nowMs)
            return FailoverDecision.RetrySame(current, reason)
        }

        attemptedInCycle.add(current.id)
        val next = pickNextCandidate()
        if (next != null && switchesInCycle < maxTotalSwitches) {
            switchesInCycle++
            activeId = next.id
            retriesOnActive = 0
            reportedStableForId = null
            resetTimers(nowMs)
            return FailoverDecision.SwitchTo(fromSource = current, toSource = next, reason = reason)
        }

        isExhausted = true
        return FailoverDecision.Exhausted(current, reason)
    }

    private fun resetTimers(nowMs: Long?) {
        sourceStartedAtMs = nowMs
        firstFrameAtMs = null
        loadingStartedAtMs = nowMs
        bufferingStartedAtMs = null
        lastTimePosMs = null
        lastPosAdvancedAtMs = nowMs
        stableSinceMs = null
    }

    companion object {
        const val DEFAULT_FREEZE_THRESHOLD_MS = 10_000L
        const val DEFAULT_INITIAL_LOAD_TIMEOUT_MS = 15_000L
        const val DEFAULT_STABLE_PLAYBACK_MS = 15_000L
        private const val SINGLE_SOURCE_MAX_RETRIES = 3
        private const val MAX_SWITCHES_CAP = 6

        fun abnormalBufferThresholdFor(bufferMode: BufferMode): Long = when (bufferMode) {
            BufferMode.LOW -> 10_000L
            BufferMode.NORMAL -> 12_000L
            BufferMode.HIGH -> 18_000L
        }
    }
}
