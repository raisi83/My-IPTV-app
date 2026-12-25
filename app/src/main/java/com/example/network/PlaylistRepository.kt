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
import java.io.IOException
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
        val bodyResult = withContext(Dispatchers.IO) {
            downloadPlaylist(url)
        }

        val bodyText = when (bodyResult) {
            is DownloadResult.Success -> bodyResult.body
            is DownloadResult.Failure -> return bodyResult.error
        }
        StartupTiming.setSourceInfo(sourceType = "M3U", usedCache = false)
        StartupTiming.log(
            stage = "m3u_download",
            durationMs = StartupTiming.elapsedMs(downloadStartNs),
            details = "chars=${bodyText.length}",
        )

        if (bodyText.isBlank()) {
            return PlaylistLoadResult.EmptyPlaylist
        }

        val parseStartNs = StartupTiming.startMs()
        val (channels, groups, epgUrl) = withContext(Dispatchers.Default) {
            val parsed = M3uParser.parsePlaylist(bodyText, basePlaylistUrl = url)
            Triple(parsed.channels, M3uParser.groupChannels(parsed.channels), parsed.epgUrl)
        }
        StartupTiming.log(
            stage = "m3u_parse",
            durationMs = StartupTiming.elapsedMs(parseStartNs),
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

    private fun downloadPlaylist(url: String): DownloadResult {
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
                    return DownloadResult.Failure(
                        PlaylistLoadResult.NetworkError(
                            kind = PlaylistNetworkErrorKind.FILE_TOO_LARGE,
                        )
                    )
                }

                val bytes = body.source().use { source ->
                    source.request(MAX_PLAYLIST_BYTES + 1)
                    if (source.buffer.size > MAX_PLAYLIST_BYTES) {
                        return DownloadResult.Failure(
                            PlaylistLoadResult.NetworkError(
                                kind = PlaylistNetworkErrorKind.FILE_TOO_LARGE,
                            )
                        )
                    }
                    source.readByteArray()
                }
                DownloadResult.Success(bytes.toString(Charsets.UTF_8))
            }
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

    private sealed interface DownloadResult {
        data class Success(val body: String) : DownloadResult
        data class Failure(val error: PlaylistLoadResult) : DownloadResult
    }

    companion object {
        private const val MAX_PLAYLIST_BYTES = 25L * 1024L * 1024L
    }
}
