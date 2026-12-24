package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

object HttpClientProvider {
    const val USER_AGENT = "MyIPTV/1.0 (Android; Media3)"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}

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

        val bodyResult = withContext(Dispatchers.IO) {
            downloadPlaylist(url)
        }

        val bodyText = when (bodyResult) {
            is DownloadResult.Success -> bodyResult.body
            is DownloadResult.Failure -> return bodyResult.error
        }

        if (bodyText.isBlank()) {
            return PlaylistLoadResult.EmptyPlaylist
        }

        val (channels, groups) = withContext(Dispatchers.Default) {
            val parsed = M3uParser.parse(bodyText, basePlaylistUrl = url)
            parsed to M3uParser.groupChannels(parsed)
        }

        if (channels.isEmpty()) {
            return PlaylistLoadResult.EmptyPlaylist
        }

        preferences.saveLastPlaylistUrl(url)
        return PlaylistLoadResult.Success(
            playlistUrl = url,
            channels = channels,
            groups = groups,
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
                            message = "Server returned HTTP ${response.code}${response.message.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""}.",
                            httpCode = response.code,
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
                            message = "Playlist file is too large (over 25 MB). Please check the URL.",
                        )
                    )
                }

                val bytes = body.source().use { source ->
                    source.request(MAX_PLAYLIST_BYTES + 1)
                    if (source.buffer.size > MAX_PLAYLIST_BYTES) {
                        return DownloadResult.Failure(
                            PlaylistLoadResult.NetworkError(
                                message = "Playlist file is too large (over 25 MB). Please check the URL.",
                            )
                        )
                    }
                    source.readByteArray()
                }
                DownloadResult.Success(bytes.toString(Charsets.UTF_8))
            }
        } catch (_: UnknownHostException) {
            DownloadResult.Failure(
                PlaylistLoadResult.NetworkError(
                    message = "Host could not be resolved. Check the URL and your internet connection.",
                )
            )
        } catch (_: SocketTimeoutException) {
            DownloadResult.Failure(
                PlaylistLoadResult.NetworkError(
                    message = "Connection timed out while downloading the playlist.",
                )
            )
        } catch (e: IOException) {
            DownloadResult.Failure(
                PlaylistLoadResult.NetworkError(
                    message = e.localizedMessage?.takeIf { it.isNotBlank() }
                        ?: "Network error while downloading the playlist.",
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
