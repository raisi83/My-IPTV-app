package com.example.network

import com.example.model.Channel
import com.example.model.EpgErrorKind
import com.example.model.EpgProgramme
import com.example.parser.M3uParser
import com.example.parser.XmltvParser
import com.example.storage.EpgCacheStore
import com.example.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/**
 * Downloads and streams XMLTV (plain or .gz) EPG guides off the main thread.
 * Never logs EPG URLs and never exposes URLs or raw IOException messages in errors.
 */
class EpgRepository(
    private val cacheStore: EpgCacheStore,
    private val httpClient: OkHttpClient = HttpClientProvider.client.newBuilder()
        .readTimeout(45, TimeUnit.SECONDS)
        .build(),
) {
    suspend fun loadEpg(
        epgUrl: String,
        channels: List<Channel>,
        forceRefresh: Boolean = false,
    ): EpgLoadResult = withContext(Dispatchers.IO) {
        val url = epgUrl.trim()
        if (!M3uParser.isValidHttpUrl(url)) {
            return@withContext EpgLoadResult.Failure(EpgErrorKind.INVALID_URL)
        }
        if (channels.isEmpty()) {
            return@withContext EpgLoadResult.Failure(EpgErrorKind.EMPTY_GUIDE)
        }

        val nowMs = System.currentTimeMillis()
        val channelIds = channels.mapTo(HashSet(channels.size)) { it.id }

        if (!forceRefresh) {
            cacheStore.read(url, channelIds, nowMs)?.let { cached ->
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
                        )
                    }
                }

                if (parseResult.totalProgrammes == 0) {
                    return@withContext EpgLoadResult.Failure(EpgErrorKind.EMPTY_GUIDE)
                }

                cacheStore.write(url, parseResult.programmesByChannelId, nowMs)
                EpgLoadResult.Success(
                    programmesByChannelId = parseResult.programmesByChannelId,
                    totalProgrammes = parseResult.totalProgrammes,
                    fetchedAtMs = nowMs,
                    fromCache = false,
                )
            }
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
