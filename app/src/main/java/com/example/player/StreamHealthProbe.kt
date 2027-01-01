package com.example.player

import android.os.SystemClock
import com.example.model.StreamSourceDefaults
import com.example.model.StreamSourceEntry
import com.example.model.StreamSourceHealth
import com.example.model.StreamSourceProbeResult
import com.example.network.HttpClientProvider
import com.example.parser.M3uParser
import com.example.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Lightweight HTTP reachability and stream-header probe.
 * Reads at most 4 KB (with a Range header) and closes the connection immediately so live streams
 * are never buffered or downloaded during health checks.
 */
class StreamHealthProbe(
    private val client: OkHttpClient = defaultProbeClient,
    private val elapsedClockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val wallClockMs: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun probe(source: StreamSourceEntry): StreamSourceProbeResult =
        withContext(Dispatchers.IO) {
            val checkedAt = wallClockMs()
            val trimmedUrl = source.url.trim()
            if (!M3uParser.isValidHttpUrl(trimmedUrl)) {
                return@withContext StreamSourceProbeResult(
                    sourceId = source.id,
                    status = StreamSourceHealth.ERROR,
                    latencyMs = null,
                    checkedAtMs = checkedAt,
                )
            }
            val startMs = elapsedClockMs()
            try {
                executeProbeRequest(trimmedUrl, sourceId = source.id, startMs = startMs, checkedAt = checkedAt)
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnknownHostException) {
                logFailure(trimmedUrl, "unknown_host")
                StreamSourceProbeResult(source.id, StreamSourceHealth.OFFLINE, elapsed(startMs), checkedAtMs = checkedAt)
            } catch (e: ConnectException) {
                logFailure(trimmedUrl, "connect_failed")
                StreamSourceProbeResult(source.id, StreamSourceHealth.OFFLINE, elapsed(startMs), checkedAtMs = checkedAt)
            } catch (e: SocketTimeoutException) {
                logFailure(trimmedUrl, "timeout")
                StreamSourceProbeResult(source.id, StreamSourceHealth.ERROR, elapsed(startMs), checkedAtMs = checkedAt)
            } catch (e: IOException) {
                logFailure(trimmedUrl, "io_error")
                StreamSourceProbeResult(source.id, StreamSourceHealth.ERROR, elapsed(startMs), checkedAtMs = checkedAt)
            } catch (e: Exception) {
                logFailure(trimmedUrl, "probe_error")
                StreamSourceProbeResult(source.id, StreamSourceHealth.ERROR, elapsed(startMs), checkedAtMs = checkedAt)
            }
        }

    private fun executeProbeRequest(
        url: String,
        sourceId: String,
        startMs: Long,
        checkedAt: Long,
    ): StreamSourceProbeResult {
        var useRange = true
        while (true) {
            val builder = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Accept", "*/*")
            if (useRange) {
                builder.header("Range", "bytes=0-$MAX_PEEK_BYTES")
            }
            val retryWithoutRange = client.newCall(builder.build()).execute().use { response ->
                val code = response.code
                // Some IPTV servers reject Range headers on live streams with 416; close first, then retry once.
                if (useRange && code == 416) {
                    true
                } else {
                    val latencyMs = elapsed(startMs)
                    return classifyResponse(response, sourceId, code, latencyMs, checkedAt)
                }
            }
            if (retryWithoutRange) {
                useRange = false
            }
        }
    }

    private fun classifyResponse(
        response: Response,
        sourceId: String,
        code: Int,
        latencyMs: Long,
        checkedAt: Long,
    ): StreamSourceProbeResult {
        if (code in 200..299) {
            val snippet = peekSnippet(response)
            val detectedQuality = extractQualityFromSnippet(snippet)
            val health = if (latencyMs >= StreamSourceDefaults.SLOW_LATENCY_THRESHOLD_MS) {
                StreamSourceHealth.SLOW
            } else {
                StreamSourceHealth.ONLINE
            }
            return StreamSourceProbeResult(
                sourceId = sourceId,
                status = health,
                latencyMs = latencyMs,
                detectedQuality = detectedQuality,
                httpStatusCode = code,
                checkedAtMs = checkedAt,
            )
        }
        val status = when (code) {
            404, 410 -> StreamSourceHealth.OFFLINE
            else -> StreamSourceHealth.ERROR
        }
        return StreamSourceProbeResult(
            sourceId = sourceId,
            status = status,
            latencyMs = latencyMs,
            httpStatusCode = code,
            checkedAtMs = checkedAt,
        )
    }

    private fun peekSnippet(response: Response): String {
        val body = response.body ?: return ""
        val contentType = response.header("Content-Type").orEmpty().lowercase()
        val looksText = contentType.contains("mpegurl") ||
            contentType.contains("text") ||
            contentType.contains("plain") ||
            contentType.isEmpty()
        return runCatching {
            val stream = body.byteStream()
            val buffer = ByteArray(MAX_PEEK_BYTES)
            val read = stream.read(buffer)
            if (read > 0 && looksText) {
                String(buffer, 0, read, Charsets.UTF_8)
            } else {
                ""
            }
        }.getOrDefault("")
    }

    private fun elapsed(startMs: Long): Long = (elapsedClockMs() - startMs).coerceAtLeast(0L)

    private fun logFailure(url: String, kind: String) {
        AppLogger.d("StreamHealthProbe", "Probe $kind for host=${StreamSourceDefaults.hostForLog(url)}")
    }

    /**
     * Probes multiple sources with bounded concurrency so the UI and network stay responsive.
     */
    suspend fun probeAll(
        sources: List<StreamSourceEntry>,
        maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
        onResult: suspend (StreamSourceProbeResult) -> Unit = {},
    ): Map<String, StreamSourceProbeResult> = coroutineScope {
        val semaphore = Semaphore(maxConcurrency.coerceIn(1, 6))
        val deferreds = sources.map { source ->
            async {
                semaphore.withPermit {
                    coroutineContext.ensureActive()
                    val result = probe(source)
                    onResult(result)
                    source.id to result
                }
            }
        }
        deferreds.awaitAll().toMap()
    }

    companion object {
        private const val MAX_PEEK_BYTES = 4096
        private const val DEFAULT_MAX_CONCURRENCY = 3
        private val RESOLUTION_REGEX = Regex("""RESOLUTION=(\d{2,5})x(\d{2,5})""", RegexOption.IGNORE_CASE)

        val defaultProbeClient: OkHttpClient by lazy {
            HttpClientProvider.client.newBuilder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(5, TimeUnit.SECONDS)
                .writeTimeout(4, TimeUnit.SECONDS)
                .callTimeout(7, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(false)
                .build()
        }

        internal fun extractQualityFromSnippet(snippet: String): String? {
            if (!snippet.contains("#EXTM3U", ignoreCase = true)) return null
            var bestPixels = 0
            var bestLabel: String? = null
            for (match in RESOLUTION_REGEX.findAll(snippet)) {
                val w = match.groupValues[1].toIntOrNull() ?: continue
                val h = match.groupValues[2].toIntOrNull() ?: continue
                val pixels = w * h
                if (pixels > bestPixels) {
                    bestPixels = pixels
                    bestLabel = StreamSourceDefaults.resolutionToQualityLabel(w, h)
                }
            }
            return bestLabel
        }
    }
}
