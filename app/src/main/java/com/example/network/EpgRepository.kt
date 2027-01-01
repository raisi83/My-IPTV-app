package com.example.network

import com.example.model.Channel
import com.example.model.EpgErrorKind
import com.example.model.EpgProgramme
import com.example.model.EpgSourceStatus
import com.example.model.EpgSourceStatusKind
import com.example.model.EpgUrlList
import com.example.parser.M3uParser
import com.example.parser.XmltvParser
import com.example.storage.EpgCacheStore
import com.example.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParserException
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

sealed interface EpgLoadResult {
    data class Success(
        val programmesByChannelId: Map<String, List<EpgProgramme>>,
        val totalProgrammes: Int,
        val fetchedAtMs: Long,
        val fromCache: Boolean,
    ) : EpgLoadResult

    data class Failure(
        val kind: EpgErrorKind,
    ) : EpgLoadResult
}

data class EpgMultiProgress(
    val completedSources: Int,
    val totalSources: Int,
    val sourceStatuses: List<EpgSourceStatus>,
    val mergedProgrammes: Map<String, List<EpgProgramme>>? = null,
    val totalProgrammes: Int = 0,
    val matchedChannels: Int = 0,
)

data class EpgMultiLoadResult(
    val programmesByChannelId: Map<String, List<EpgProgramme>>,
    val totalProgrammes: Int,
    val fetchedAtMs: Long,
    val allFromCache: Boolean,
    val activeSourceCount: Int,
    val failedSourceCount: Int,
    val sourceStatuses: List<EpgSourceStatus>,
    val firstErrorKind: EpgErrorKind? = null,
)

/**
 * Downloads and streams XMLTV (plain or .gz) EPG guides off the main thread.
 * Processes multiple URLs sequentially with per-source disk caching, cooperative
 * cancellation, a shared global programme cap, and incremental UI progress so
 * weak TV boxes stay responsive without memory spikes or lag.
 * Never logs EPG URLs and never exposes URLs or raw IOException messages in errors.
 */
class EpgRepository(
    private val cacheStore: EpgCacheStore,
    private val httpClient: OkHttpClient = HttpClientProvider.client.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun loadEpg(
        epgUrl: String,
        channels: List<Channel>,
        forceRefresh: Boolean = false,
    ): EpgLoadResult = loadSingleSource(
        epgUrl = epgUrl,
        channels = channels,
        forceRefresh = forceRefresh,
        usePerSourceCache = false,
        readChannelIdsOverride = null,
        maxTotalProgrammes = XmltvParser.MAX_TOTAL_PROGRAMMES,
    )

    /**
     * Loads multiple EPG sources sequentially (concurrency = 1) to avoid RAM spikes and UI jank.
     * - Existing cached sources load in milliseconds without network traffic.
     * - Earlier sources take priority per channel; later sources fill only missing channels.
     * - If all playlist channels are matched (or the global RAM cap is reached), remaining links
     *   are skipped immediately without touching the network.
     */
    suspend fun loadMultipleEpg(
        epgUrls: List<String>,
        channels: List<Channel>,
        forceRefreshAll: Boolean = false,
        forceRefreshUrls: Set<String> = emptySet(),
        onProgress: (EpgMultiProgress) -> Unit = {},
    ): EpgMultiLoadResult = withContext(Dispatchers.IO) {
        val urls = EpgUrlList.normalize(epgUrls)
        if (urls.isEmpty() || channels.isEmpty()) {
            return@withContext EpgMultiLoadResult(
                programmesByChannelId = emptyMap(),
                totalProgrammes = 0,
                fetchedAtMs = System.currentTimeMillis(),
                allFromCache = false,
                activeSourceCount = 0,
                failedSourceCount = 0,
                sourceStatuses = emptyList(),
                firstErrorKind = if (urls.isEmpty()) EpgErrorKind.INVALID_URL else EpgErrorKind.EMPTY_GUIDE,
            )
        }

        val allChannelIds = channels.mapTo(HashSet(channels.size)) { it.id }
        val unmatchedChannelIds = HashSet(allChannelIds)
        val merged = HashMap<String, List<EpgProgramme>>()
        var totalMergedProgrammes = 0
        var latestFetchedAtMs = 0L
        var activeSourceCount = 0
        var failedSourceCount = 0
        var allFromCache = true
        var firstError: EpgErrorKind? = null

        val statuses = MutableList(urls.size) { index ->
            EpgSourceStatus(url = urls[index], kind = EpgSourceStatusKind.IDLE)
        }

        for (index in urls.indices) {
            currentCoroutineContext().ensureActive()
            val url = urls[index]
            val remainingBudget = (XmltvParser.MAX_TOTAL_PROGRAMMES - totalMergedProgrammes).coerceAtLeast(0)

            // Stop early if every channel already has EPG data or global RAM cap is full.
            if (unmatchedChannelIds.isEmpty() || remainingBudget == 0) {
                statuses[index] = EpgSourceStatus(url = url, kind = EpgSourceStatusKind.SKIPPED)
                onProgress(
                    EpgMultiProgress(
                        completedSources = index + 1,
                        totalSources = urls.size,
                        sourceStatuses = statuses.toList(),
                        totalProgrammes = totalMergedProgrammes,
                        matchedChannels = merged.size,
                    ),
                )
                continue
            }

            statuses[index] = EpgSourceStatus(url = url, kind = EpgSourceStatusKind.LOADING)
            onProgress(
                EpgMultiProgress(
                    completedSources = index,
                    totalSources = urls.size,
                    sourceStatuses = statuses.toList(),
                    totalProgrammes = totalMergedProgrammes,
                    matchedChannels = merged.size,
                ),
            )

            val shouldForce = forceRefreshAll || url in forceRefreshUrls
            val result = loadSingleSource(
                epgUrl = url,
                channels = channels,
                forceRefresh = shouldForce,
                usePerSourceCache = true,
                readChannelIdsOverride = unmatchedChannelIds,
                maxTotalProgrammes = remainingBudget,
            )

            var newlyAddedCount = 0
            when (result) {
                is EpgLoadResult.Success -> {
                    var sourceMatchedChannels = 0
                    var sourceMatchedProgrammes = 0

                    for ((channelId, programmes) in result.programmesByChannelId) {
                        if (channelId !in unmatchedChannelIds || programmes.isEmpty()) continue
                        val budgetLeft = XmltvParser.MAX_TOTAL_PROGRAMMES - totalMergedProgrammes
                        if (budgetLeft <= 0) break
                        val slice = if (programmes.size <= budgetLeft) {
                            programmes
                        } else {
                            programmes.subList(0, budgetLeft)
                        }
                        merged[channelId] = slice
                        unmatchedChannelIds.remove(channelId)
                        totalMergedProgrammes += slice.size
                        sourceMatchedChannels++
                        sourceMatchedProgrammes += slice.size
                        newlyAddedCount++
                    }

                    if (sourceMatchedProgrammes > 0) {
                        activeSourceCount++
                        if (!result.fromCache) allFromCache = false
                        if (result.fetchedAtMs > latestFetchedAtMs) {
                            latestFetchedAtMs = result.fetchedAtMs
                        }
                        statuses[index] = EpgSourceStatus(
                            url = url,
                            kind = EpgSourceStatusKind.LOADED,
                            channelCount = sourceMatchedChannels,
                            programmeCount = sourceMatchedProgrammes,
                            fromCache = result.fromCache,
                        )
                    } else {
                        statuses[index] = EpgSourceStatus(
                            url = url,
                            kind = EpgSourceStatusKind.SKIPPED,
                        )
                    }
                }

                is EpgLoadResult.Failure -> {
                    failedSourceCount++
                    if (firstError == null) firstError = result.kind
                    statuses[index] = EpgSourceStatus(
                        url = url,
                        kind = EpgSourceStatusKind.ERROR,
                        errorKind = result.kind,
                    )
                }
            }

            onProgress(
                EpgMultiProgress(
                    completedSources = index + 1,
                    totalSources = urls.size,
                    sourceStatuses = statuses.toList(),
                    mergedProgrammes = if (newlyAddedCount > 0) HashMap(merged) else null,
                    totalProgrammes = totalMergedProgrammes,
                    matchedChannels = merged.size,
                ),
            )

            // Yield between sources so UI and player threads keep priority on weak TV boxes.
            if (index < urls.lastIndex) yield()
        }

        EpgMultiLoadResult(
            programmesByChannelId = merged,
            totalProgrammes = totalMergedProgrammes,
            fetchedAtMs = if (latestFetchedAtMs > 0L) latestFetchedAtMs else System.currentTimeMillis(),
            allFromCache = activeSourceCount > 0 && allFromCache,
            activeSourceCount = activeSourceCount,
            failedSourceCount = failedSourceCount,
            sourceStatuses = statuses.toList(),
            firstErrorKind = firstError,
        )
    }

    private suspend fun loadSingleSource(
        epgUrl: String,
        channels: List<Channel>,
        forceRefresh: Boolean,
        usePerSourceCache: Boolean,
        readChannelIdsOverride: Set<String>?,
        maxTotalProgrammes: Int,
    ): EpgLoadResult = withContext(Dispatchers.IO) {
        val url = epgUrl.trim()
        if (!M3uParser.isValidHttpUrl(url)) {
            return@withContext EpgLoadResult.Failure(EpgErrorKind.INVALID_URL)
        }
        if (channels.isEmpty()) {
            return@withContext EpgLoadResult.Failure(EpgErrorKind.EMPTY_GUIDE)
        }

        val nowMs = System.currentTimeMillis()
        val cacheChannelIds = readChannelIdsOverride ?: channels.mapTo(HashSet(channels.size)) { it.id }

        if (!forceRefresh) {
            val cached = if (usePerSourceCache) {
                cacheStore.readForSource(
                    sourceUrl = url,
                    validChannelIds = cacheChannelIds,
                    nowMs = nowMs,
                    maxTotalProgrammes = maxTotalProgrammes,
                )
            } else {
                cacheStore.read(url, cacheChannelIds, nowMs)
            }
            if (cached != null) {
                return@withContext EpgLoadResult.Success(
                    programmesByChannelId = cached.programmesByChannelId,
                    totalProgrammes = cached.totalProgrammes,
                    fetchedAtMs = cached.fetchedAtMs,
                    fromCache = true,
                )
            }
        }

        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Accept", "application/xml, text/xml, application/gzip, */*")
                .build()
        } catch (e: IllegalArgumentException) {
            AppLogger.w("EpgRepository", "Invalid EPG request URL", e)
            return@withContext EpgLoadResult.Failure(EpgErrorKind.INVALID_URL)
        }

        val callerContext = currentCoroutineContext()
        try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext EpgLoadResult.Failure(EpgErrorKind.NETWORK_ERROR)
                }
                val body = response.body
                    ?: return@withContext EpgLoadResult.Failure(EpgErrorKind.EMPTY_GUIDE)

                if (body.contentLength() > MAX_DOWNLOAD_BYTES) {
                    return@withContext EpgLoadResult.Failure(EpgErrorKind.FILE_TOO_LARGE)
                }

                val parseResult = body.byteStream().use { rawStream ->
                    val boundedDownload = BoundedInputStream(rawStream, MAX_DOWNLOAD_BYTES)
                    val buffered = BufferedInputStream(boundedDownload, STREAM_BUFFER_BYTES)
                    val maybeDecompressed = wrapIfGzip(buffered)
                    maybeDecompressed.use { xmlStream ->
                        val boundedXml = BoundedInputStream(xmlStream, MAX_XML_BYTES)
                        XmltvParser.parseStream(
                            inputStream = boundedXml,
                            channels = channels,
                            nowMs = nowMs,
                            maxTotalProgrammes = maxTotalProgrammes,
                            shouldContinue = { callerContext.isActive },
                        )
                    }
                }

                callerContext.ensureActive()

                if (parseResult.totalProgrammes == 0) {
                    return@withContext EpgLoadResult.Failure(EpgErrorKind.EMPTY_GUIDE)
                }

                if (usePerSourceCache) {
                    cacheStore.writeForSource(url, parseResult.programmesByChannelId, nowMs)
                } else {
                    cacheStore.write(url, parseResult.programmesByChannelId, nowMs)
                }
                EpgLoadResult.Success(
                    programmesByChannelId = parseResult.programmesByChannelId,
                    totalProgrammes = parseResult.totalProgrammes,
                    fetchedAtMs = nowMs,
                    fromCache = false,
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SizeLimitExceededException) {
            AppLogger.w("EpgRepository", "EPG payload exceeded size limit", e)
            EpgLoadResult.Failure(EpgErrorKind.FILE_TOO_LARGE)
        } catch (e: XmlPullParserException) {
            AppLogger.w("EpgRepository", "Failed to parse XMLTV guide", e)
            EpgLoadResult.Failure(EpgErrorKind.PARSE_ERROR)
        } catch (e: IOException) {
            AppLogger.w("EpgRepository", "EPG download I/O error", e)
            // Do not include IOException messages because they may contain the credentialed EPG URL
            EpgLoadResult.Failure(EpgErrorKind.NETWORK_ERROR)
        } catch (e: IllegalArgumentException) {
            AppLogger.w("EpgRepository", "Invalid EPG URL", e)
            EpgLoadResult.Failure(EpgErrorKind.INVALID_URL)
        }
    }

    private fun wrapIfGzip(buffered: BufferedInputStream): InputStream {
        buffered.mark(2)
        val b1 = buffered.read()
        val b2 = buffered.read()
        buffered.reset()
        return if (b1 == 0x1F && b2 == 0x8B) {
            GZIPInputStream(buffered, STREAM_BUFFER_BYTES)
        } else {
            buffered
        }
    }

    private class SizeLimitExceededException : IOException()

    private class BoundedInputStream(
        input: InputStream,
        private val maxBytes: Long,
    ) : FilterInputStream(input) {
        private var bytesRead = 0L

        override fun read(): Int {
            val value = super.read()
            if (value != -1) {
                bytesRead++
                if (bytesRead > maxBytes) throw SizeLimitExceededException()
            }
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = super.read(b, off, len)
            if (count > 0) {
                bytesRead += count
                if (bytesRead > maxBytes) throw SizeLimitExceededException()
            }
            return count
        }
    }

    companion object {
        private const val STREAM_BUFFER_BYTES = 16 * 1024
        private const val MAX_DOWNLOAD_BYTES = 100L * 1024L * 1024L // 100 MB raw/compressed
        private const val MAX_XML_BYTES = 250L * 1024L * 1024L // 250 MB decompressed XML
    }
}
