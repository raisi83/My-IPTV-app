package com.example.util

import android.os.Process
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight startup timing logger & in-app report for TASK 13 Step 1.
 * Logs/displays ONLY durations, byte counts, cache flags, build type, and channel/group counts.
 * Never logs or displays URLs, usernames, passwords, or channel names.
 */
object StartupTiming {
    const val TAG = "StartupTiming"

    data class Entry(
        val stage: String,
        val durationMs: Long,
        val totalMs: Long,
        val details: String,
    )

    data class Report(
        val sourceType: String,
        val usedCache: Boolean,
        val channelCount: Int,
        val groupCount: Int,
        val buildType: String,
        val totalFromProcessStartMs: Long,
        val totalFromInitMs: Long,
        val entries: List<Entry>,
    ) {
        fun formatText(): String = buildString {
            appendLine("Startup Timing ($buildType)")
            appendLine("Source: $sourceType")
            appendLine("Cache used: ${if (usedCache) "Yes" else "No"}")
            appendLine("Channels: $channelCount (groups: $groupCount)")
            appendLine("Total from process start: ${totalFromProcessStartMs} ms")
            appendLine("Total from app init: ${totalFromInitMs} ms")
            appendLine("---")
            entries.forEach { entry ->
                val extra = if (entry.details.isNotEmpty()) " (${entry.details})" else ""
                appendLine("${entry.stage}: ${entry.durationMs} ms [t=${entry.totalMs} ms]$extra")
            }
        }.trimEnd()
    }

    private val originNs = AtomicLong(0L)
    private val firstFrameLogged = AtomicBoolean(false)
    private val entries = CopyOnWriteArrayList<Entry>()
    @Volatile private var lastSourceType: String = "Unknown"
    @Volatile private var lastUsedCache: Boolean = false

    private val _report = MutableStateFlow<Report?>(null)
    val report: StateFlow<Report?> = _report.asStateFlow()

    fun markAppStartIfUnset(): Long {
        val now = System.nanoTime()
        originNs.compareAndSet(0L, now)
        return originNs.get()
    }

    fun startMs(): Long {
        markAppStartIfUnset()
        return System.nanoTime()
    }

    fun elapsedMs(startNs: Long): Long = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)

    fun totalSinceStartMs(): Long {
        val origin = markAppStartIfUnset()
        return ((System.nanoTime() - origin) / 1_000_000L).coerceAtLeast(0L)
    }

    fun totalFromProcessStartMs(): Long = runCatching {
        (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()).coerceAtLeast(0L)
    }.getOrElse { totalSinceStartMs() }

    fun setSourceInfo(sourceType: String, usedCache: Boolean) {
        lastSourceType = sourceType
        lastUsedCache = usedCache
    }

    fun log(stage: String, durationMs: Long, details: String = "") {
        val total = totalSinceStartMs()
        if (!firstFrameLogged.get()) {
            entries.add(Entry(stage = stage, durationMs = durationMs, totalMs = total, details = details))
        }
        val suffix = if (details.isNotEmpty()) " ($details)" else ""
        val msg = "$stage: ${durationMs}ms [total=${total}ms]$suffix"
        runCatching { Log.i(TAG, msg) }
    }

    fun logFirstLoadedFrame(
        channelCount: Int,
        groupCount: Int,
        fallbackSourceType: String,
        buildType: String,
    ) {
        if (firstFrameLogged.compareAndSet(false, true)) {
            val totalInit = totalSinceStartMs()
            val totalProcess = totalFromProcessStartMs()
            val source = lastSourceType.takeIf { it != "Unknown" } ?: fallbackSourceType
            val entry = Entry(
                stage = "first_frame_loaded",
                durationMs = totalInit,
                totalMs = totalInit,
                details = "channels=$channelCount, groups=$groupCount, processMs=$totalProcess",
            )
            entries.add(entry)
            val msg = "${entry.stage}: ${entry.durationMs}ms [total=${entry.totalMs}ms] (${entry.details})"
            runCatching { Log.i(TAG, msg) }
            _report.value = Report(
                sourceType = source,
                usedCache = lastUsedCache,
                channelCount = channelCount,
                groupCount = groupCount,
                buildType = buildType,
                totalFromProcessStartMs = totalProcess,
                totalFromInitMs = totalInit,
                entries = entries.toList(),
            )
        }
    }

    fun dismissReport() {
        _report.value = null
    }
}
