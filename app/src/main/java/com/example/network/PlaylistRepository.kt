package com.example.network

import com.example.model.PlaylistLoadResult
import com.example.model.PlaylistNetworkErrorKind
import com.example.parser.M3uParser
import com.example.storage.PlaylistPreferences
import com.example.util.StartupTiming
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class PlaylistRepository(
    private val httpClient: OkHttpClient = HttpClientProvider.client,
    private val preferences: PlaylistPreferences,
) {
    val lastPlaylistUrlFlow = preferences.lastPlaylistUrl

    suspend fun saveLastPlaylistUrl(url: String) {
        preferences.saveLastPlaylistUrl(url)
    }

    suspend fun fetchAndParsePlaylist(rawUrl: String): PlaylistLoadResult {
        val url = rawUrl.trim()
        if (!M3uParser.isValidHttpUrl(url)) {
            return PlaylistLoadResult.InvalidUrl
        }

        val downloadStartNs = StartupTiming.startMs()
        val downloadResult = withContext(Dispatchers.IO) {
            downloadAndParsePlaylist(url)
        }

        val parsed = when (downloadResult) {
            is DownloadResult.Success -> downloadResult.playlist
            is DownloadResult.Failure -> return downloadResult.error
        }
        val channels = parsed.channels
        val epgUrl = parsed.epgUrl
        val groups = withContext(Dispatchers.Default) { M3uParser.groupChannels(channels) }
        StartupTiming.setSourceInfo(sourceType = "M3U", usedCache = false)
        StartupTiming.log(
            stage = "m3u_download_parse",
            durationMs = StartupTiming.elapsedMs(downloadStartNs),
            details = "channels=${channels.size}, groups=${groups.size}",
        )

        if (channels.isEmpty()) {
            return PlaylistLoadResult.EmptyPlaylist
        }

        preferences.saveLastPlaylistUrl(url)
        return PlaylistLoadResult.Success(
            playlistUrl = url,
            channels = channels,
            groups = groups,
            epgUrl = epgUrl,
        )
    }

    private fun downloadAndParsePlaylist(url: String): DownloadResult {
        val request = try {
            Request.Builder()
                .url(url)
                .header("User-Agent", HttpClientProvider.USER_AGENT)
                .header("Accept", "*/*")
                .build()
        } catch (_: IllegalArgumentException) {
            return DownloadResult.Failure(PlaylistLoadResult.InvalidUrl)
        }

        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return DownloadResult.Failure(
                        PlaylistLoadResult.NetworkError(
                            kind = PlaylistNetworkErrorKind.HTTP_STATUS,
                            httpCode = response.code,
                            httpMessage = response.message.takeIf { it.isNotBlank() },
                        )
                    )
                }

                val body = response.body
                    ?: return DownloadResult.Failure(PlaylistLoadResult.EmptyPlaylist)

                // Guard against accidentally pointing at a huge binary file
                val contentLength = body.contentLength()
                if (contentLength > MAX_PLAYLIST_BYTES) {
                    return tooLarge()
                }

                // Servers often omit Content-Length, so the limit is also enforced while reading.
                val limited = SizeLimitedInputStream(body.byteStream(), MAX_PLAYLIST_BYTES)
                val playlist = limited.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    M3uParser.parsePlaylist(lines, basePlaylistUrl = url)
                }
                DownloadResult.Success(playlist)
            }
        } catch (_: PlaylistTooLargeException) {
            tooLarge()
        } catch (_: OutOfMemoryError) {
            tooLarge()
        } catch (_: UnknownHostException) {
            DownloadResult.Failure(
                PlaylistLoadResult.NetworkError(kind = PlaylistNetworkErrorKind.UNKNOWN_HOST)
            )
        } catch (_: SocketTimeoutException) {
            DownloadResult.Failure(
                PlaylistLoadResult.NetworkError(kind = PlaylistNetworkErrorKind.TIMEOUT)
            )
        } catch (e: IOException) {
            DownloadResult.Failure(
                PlaylistLoadResult.NetworkError(
                    kind = PlaylistNetworkErrorKind.IO_ERROR,
                    detail = e.localizedMessage?.takeIf { it.isNotBlank() },
                )
            )
        } catch (_: IllegalArgumentException) {
            DownloadResult.Failure(PlaylistLoadResult.InvalidUrl)
        }
    }

    private fun tooLarge() = DownloadResult.Failure(
        PlaylistLoadResult.NetworkError(kind = PlaylistNetworkErrorKind.FILE_TOO_LARGE)
    )

    private class PlaylistTooLargeException : IOException()

    private class SizeLimitedInputStream(
        input: InputStream,
        private val limit: Long,
    ) : FilterInputStream(input) {
        private var total = 0L

        override fun read(): Int = super.read().also { if (it >= 0) count(1) }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            super.read(b, off, len).also { if (it > 0) count(it) }

        private fun count(n: Int) {
            total += n
            if (total > limit) throw PlaylistTooLargeException()
        }
    }

    private sealed interface DownloadResult {
        data class Success(val playlist: M3uParser.ParsedM3uPlaylist) : DownloadResult
        data class Failure(val error: PlaylistLoadResult) : DownloadResult
    }

    companion object {
        private const val MAX_PLAYLIST_BYTES = 80L * 1024L * 1024L
    }
}
