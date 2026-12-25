package com.example.network

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import com.example.storage.XtreamListCache
import com.example.model.Channel
import com.example.model.PlaylistLoadResult
import com.example.model.PlaylistNetworkErrorKind
import com.example.model.StreamType
import com.example.model.XtreamAuthErrorKind
import com.example.model.XtreamCredentials
import com.example.parser.M3uParser
import com.example.util.StartupTiming
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import javax.net.ssl.SSLException

/**
 * Fetches live TV categories and channels from an Xtream Codes compatible
 * player_api.php endpoint. Credentials and tokenized URLs are never logged or
 * included in returned error messages.
 */
class XtreamApiClient(
    private val httpClient: OkHttpClient = HttpClientProvider.client,
    private val listCache: XtreamListCache? = null,
) {
    suspend fun loadLiveChannels(
        credentials: XtreamCredentials,
        useCache: Boolean = false,
    ): PlaylistLoadResult {
        val normalizedServer = credentials.serverUrl.trim().trimEnd('/')
        if (!M3uParser.isValidHttpUrl(normalizedServer)) {
            return PlaylistLoadResult.InvalidUrl
        }
        val baseUrl = normalizedServer.toHttpUrlOrNull()
            ?: return PlaylistLoadResult.InvalidUrl
        if (credentials.username.isBlank() || credentials.password.isBlank()) {
            return PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.WRONG_CREDENTIALS)
        }

        val fetchStartNs = StartupTiming.startMs()
        val cached = if (useCache) {
            withContext(Dispatchers.IO) { listCache?.read(credentials) }
        } else {
            null
        }
        val entry = if (cached != null) {
            StartupTiming.setSourceInfo(sourceType = "Xtream", usedCache = true)
            StartupTiming.log(
                stage = "xtream_cache_read",
                durationMs = StartupTiming.elapsedMs(fetchStartNs),
                details = "hit=true, catChars=${cached.categories.length}, streamChars=${cached.streams.length}",
            )
            cached
        } else {
            val fetched = when (val res = fetchLiveData(baseUrl, credentials)) {
                is LiveFetch.Success -> res.entry
                is LiveFetch.Failure -> return res.error
            }
            StartupTiming.setSourceInfo(sourceType = "Xtream", usedCache = false)
            StartupTiming.log(
                stage = "xtream_download",
                durationMs = StartupTiming.elapsedMs(fetchStartNs),
                details = "useCache=$useCache, catChars=${fetched.categories.length}, streamChars=${fetched.streams.length}",
            )
            fetched
        }

        val parseStartNs = StartupTiming.startMs()
        val (channels, groups) = withContext(Dispatchers.Default) {
            val categoryMap = parseCategories(entry.categories)
            val parsed = parseLiveStreams(
                body = entry.streams,
                baseUrl = baseUrl,
                credentials = credentials,
                categoryNames = categoryMap,
                extension = entry.extension,
            )
            parsed to M3uParser.groupChannels(parsed)
        }
        StartupTiming.log(
            stage = "xtream_parse",
            durationMs = StartupTiming.elapsedMs(parseStartNs),
            details = "fromCache=${cached != null}, channels=${channels.size}, groups=${groups.size}",
        )

        if (channels.isEmpty()) {
            return PlaylistLoadResult.EmptyPlaylist
        }

        if (cached == null) {
            withContext(Dispatchers.IO) { listCache?.write(credentials, entry) }
        }

        return PlaylistLoadResult.Success(
            playlistUrl = normalizedServer,
            channels = channels,
            groups = groups,
            epgUrl = buildXmltvUrl(credentials),
        )
    }

    /** Downloads the current list for the next start. The list on screen is left as it is. */
    suspend fun refreshCache(credentials: XtreamCredentials) {
        val baseUrl = credentials.serverUrl.trim().trimEnd('/').toHttpUrlOrNull() ?: return
        when (val fetched = fetchLiveData(baseUrl, credentials)) {
            is LiveFetch.Success -> withContext(Dispatchers.IO) {
                listCache?.write(credentials, fetched.entry)
            }
            // A rejected account must not keep opening from the cache.
            is LiveFetch.Failure -> if (fetched.error is PlaylistLoadResult.XtreamError &&
                fetched.error.kind != XtreamAuthErrorKind.SERVER_UNREACHABLE
            ) {
                listCache?.clear()
            }
        }
    }

    private sealed interface LiveFetch {
        data class Success(val entry: XtreamListCache.Entry) : LiveFetch
        data class Failure(val error: PlaylistLoadResult) : LiveFetch
    }

    /** Sends the three requests at once instead of one after another. */
    private suspend fun fetchLiveData(baseUrl: HttpUrl, credentials: XtreamCredentials): LiveFetch =
        coroutineScope {
            val auth = async(Dispatchers.IO) { fetchJson(buildApiUrl(baseUrl, credentials, action = null)) }
            val categories = async(Dispatchers.IO) {
                fetchJson(buildApiUrl(baseUrl, credentials, ACTION_GET_LIVE_CATEGORIES))
            }
            val streams = async(Dispatchers.IO) {
                fetchJson(buildApiUrl(baseUrl, credentials, ACTION_GET_LIVE_STREAMS))
            }

            val authBody = when (val result = auth.await()) {
                is ApiFetchResult.Success -> result.body
                is ApiFetchResult.Failure -> return@coroutineScope LiveFetch.Failure(result.error)
            }
            val extension = when (val info = withContext(Dispatchers.Default) { parseAuthResponse(authBody) }) {
                is AuthParseResult.Authorized -> info.preferredExtension
                is AuthParseResult.Error ->
                    return@coroutineScope LiveFetch.Failure(PlaylistLoadResult.XtreamError(info.kind))
            }
            val categoriesBody = (categories.await() as? ApiFetchResult.Success)?.body.orEmpty()
            when (val result = streams.await()) {
                is ApiFetchResult.Success ->
                    LiveFetch.Success(XtreamListCache.Entry(extension, categoriesBody, result.body))
                is ApiFetchResult.Failure -> LiveFetch.Failure(result.error)
            }
        }

    /**
     * Builds the standard Xtream Codes XMLTV endpoint URL with safe query encoding.
     * Never log the returned string because it contains credentials.
     */
    fun buildXmltvUrl(credentials: XtreamCredentials): String? {
        val normalizedServer = credentials.serverUrl.trim().trimEnd('/')
        if (!M3uParser.isValidHttpUrl(normalizedServer)) return null
        val baseUrl = normalizedServer.toHttpUrlOrNull() ?: return null
        if (credentials.username.isBlank() || credentials.password.isBlank()) return null
        return baseUrl.newBuilder()
            .addPathSegment("xmltv.php")
            .addQueryParameter("username", credentials.username)
            .addQueryParameter("password", credentials.password)
            .build()
            .toString()
    }

    private fun buildApiUrl(
        baseUrl: HttpUrl,
        credentials: XtreamCredentials,
        action: String?,
    ): HttpUrl {
        return baseUrl.newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", credentials.username)
            .addQueryParameter("password", credentials.password)
            .apply {
                if (action != null) {
                    addQueryParameter("action", action)
                }
            }
            .build()
    }

    private fun buildLiveStreamUrl(
        baseUrl: HttpUrl,
        credentials: XtreamCredentials,
        streamId: String,
        extension: String,
    ): String {
        return baseUrl.newBuilder()
            .addPathSegment("live")
            .addPathSegment(credentials.username)
            .addPathSegment(credentials.password)
            .addPathSegment("$streamId.$extension")
            .build()
            .toString()
    }

    private fun fetchJson(url: HttpUrl): ApiFetchResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", HttpClientProvider.USER_AGENT)
            .header("Accept", "application/json, */*")
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return ApiFetchResult.Failure(
                        when (response.code) {
                            401, 403 -> PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.WRONG_CREDENTIALS)
                            else -> PlaylistLoadResult.NetworkError(
                                kind = PlaylistNetworkErrorKind.HTTP_STATUS,
                                httpCode = response.code,
                                httpMessage = response.message.takeIf { it.isNotBlank() },
                            )
                        }
                    )
                }

                val body = response.body
                    ?: return ApiFetchResult.Failure(
                        PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE)
                    )

                if (body.contentLength() > MAX_API_BYTES) {
                    return ApiFetchResult.Failure(
                        PlaylistLoadResult.NetworkError(kind = PlaylistNetworkErrorKind.FILE_TOO_LARGE)
                    )
                }

                val bytes = body.source().use { source ->
                    source.request(MAX_API_BYTES + 1)
                    if (source.buffer.size > MAX_API_BYTES) {
                        return ApiFetchResult.Failure(
                            PlaylistLoadResult.NetworkError(kind = PlaylistNetworkErrorKind.FILE_TOO_LARGE)
                        )
                    }
                    source.readByteArray()
                }
                ApiFetchResult.Success(bytes.toString(Charsets.UTF_8))
            }
        } catch (_: UnknownHostException) {
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (_: ConnectException) {
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (_: NoRouteToHostException) {
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (_: SocketTimeoutException) {
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (_: SSLException) {
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (_: IOException) {
            // Do not forward IOException messages because they may contain the request URL with credentials
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        }
    }

    internal fun parseAuthResponse(
        body: String,
        nowSeconds: Long = System.currentTimeMillis() / 1000L,
    ): AuthParseResult {
        val root = try {
            JSONObject(body)
        } catch (_: Exception) {
            return AuthParseResult.Error(XtreamAuthErrorKind.SERVER_UNREACHABLE)
        }

        val userInfo = root.optJSONObject("user_info")
            ?: return AuthParseResult.Error(XtreamAuthErrorKind.WRONG_CREDENTIALS)

        val authValue = userInfo.opt("auth")
        val isAuthenticated = when (authValue) {
            is Number -> authValue.toInt() == 1
            is String -> authValue.trim() == "1"
            is Boolean -> authValue
            else -> false
        }
        if (!isAuthenticated) {
            return AuthParseResult.Error(XtreamAuthErrorKind.WRONG_CREDENTIALS)
        }

        val status = userInfo.optString("status").trim().lowercase(Locale.ROOT)
        if (status == "expired" || status == "disabled" || status == "banned") {
            return AuthParseResult.Error(XtreamAuthErrorKind.EXPIRED_ACCOUNT)
        }

        val expDateRaw = userInfo.optString("exp_date").trim()
        if (expDateRaw.isNotEmpty() && !expDateRaw.equals("null", ignoreCase = true)) {
            val expSeconds = expDateRaw.toLongOrNull()
            if (expSeconds != null && expSeconds > 0L && expSeconds <= nowSeconds) {
                return AuthParseResult.Error(XtreamAuthErrorKind.EXPIRED_ACCOUNT)
            }
        }

        val allowedFormats = userInfo.optJSONArray("allowed_output_formats")
        val formats = buildSet {
            if (allowedFormats != null) {
                for (i in 0 until allowedFormats.length()) {
                    val fmt = allowedFormats.optString(i).trim().lowercase(Locale.ROOT)
                    if (fmt.isNotEmpty()) add(fmt)
                }
            }
        }
        val preferredExtension = when {
            "m3u8" in formats -> "m3u8"
            "ts" in formats -> "ts"
            else -> "m3u8"
        }

        return AuthParseResult.Authorized(preferredExtension = preferredExtension)
    }

    internal fun parseCategories(body: String): Map<String, String> {
        val array = try {
            JSONArray(body)
        } catch (_: Exception) {
            return emptyMap()
        }
        val map = LinkedHashMap<String, String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val id = obj.optString("category_id").trim()
            val name = obj.optString("category_name").trim()
            if (id.isNotEmpty() && name.isNotEmpty()) {
                map[id] = name
            }
        }
        return map
    }

    internal fun parseLiveStreams(
        body: String,
        baseUrl: HttpUrl,
        credentials: XtreamCredentials,
        categoryNames: Map<String, String>,
        extension: String,
    ): List<Channel> {
        val array = try {
            JSONArray(body)
        } catch (_: Exception) {
            return emptyList()
        }

        val streamType = if (extension == "m3u8") StreamType.HLS else StreamType.MPEG_TS
        val channels = ArrayList<Channel>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val streamId = obj.optString("stream_id").trim().takeIf { it.isNotEmpty() && it != "null" }
                ?: continue
            val rawName = obj.optString("name").trim().takeIf { it.isNotEmpty() && it != "null" }
            val fallbackIndex = if (rawName == null) i + 1 else null
            val name = rawName ?: "Channel ${i + 1}"
            val rawIcon = obj.optString("stream_icon").trim()
            val logoUrl = rawIcon.takeIf { M3uParser.isValidHttpUrl(it) }
            val categoryId = obj.optString("category_id").trim()
            val groupTitle = categoryNames[categoryId]?.takeIf { it.isNotBlank() }
                ?: M3uParser.DEFAULT_GROUP
            val epgChannelId = obj.optString("epg_channel_id").trim()
                .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            val hasArchive = obj.optInt("tv_archive", 0) == 1 ||
                obj.optString("tv_archive").trim() == "1"
            val archiveDays = if (hasArchive) {
                obj.optInt("tv_archive_duration", 0).coerceAtLeast(0)
            } else {
                0
            }

            channels.add(
                Channel(
                    id = "xtream_$streamId",
                    name = name,
                    streamUrl = buildLiveStreamUrl(baseUrl, credentials, streamId, extension),
                    logoUrl = logoUrl,
                    groupTitle = groupTitle,
                    streamType = streamType,
                    fallbackIndex = fallbackIndex,
                    tvgId = epgChannelId,
                    tvArchiveDurationDays = archiveDays,
                )
            )
        }
        return channels
    }

    internal sealed interface AuthParseResult {
        data class Authorized(val preferredExtension: String) : AuthParseResult
        data class Error(val kind: XtreamAuthErrorKind) : AuthParseResult
    }

    private sealed interface ApiFetchResult {
        data class Success(val body: String) : ApiFetchResult
        data class Failure(val error: PlaylistLoadResult) : ApiFetchResult
    }

    companion object {
        private const val ACTION_GET_LIVE_CATEGORIES = "get_live_categories"
        private const val ACTION_GET_LIVE_STREAMS = "get_live_streams"
        private const val MAX_API_BYTES = 25L * 1024L * 1024L
    }
}
