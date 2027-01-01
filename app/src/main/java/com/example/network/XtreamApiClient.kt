package com.example.network

import com.example.storage.CategoryFilterStore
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
import com.example.util.AppLogger
import com.example.util.StartupTiming
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.util.JsonReader
import android.util.JsonToken
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.io.StringReader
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
    private val categoryFilter: CategoryFilterStore? = null,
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
            categoryFilter?.onCategoriesLoaded(credentials.serverUrl, credentials.username, categoryMap)
            val parsed = parseLiveStreams(
                hiddenCategoryIds = categoryFilter?.hiddenIds().orEmpty(),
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

    /** Authenticates first so invalid accounts fail fast without sending extra requests or waiting on timeouts. */
    private suspend fun fetchLiveData(baseUrl: HttpUrl, credentials: XtreamCredentials): LiveFetch =
        coroutineScope {
            val authBody = when (val result = withContext(Dispatchers.IO) {
                fetchJson(buildApiUrl(baseUrl, credentials, action = null))
            }) {
                is ApiFetchResult.Success -> result.body
                is ApiFetchResult.Failure -> return@coroutineScope LiveFetch.Failure(result.error)
            }
            val extension = when (val info = withContext(Dispatchers.Default) { parseAuthResponse(authBody) }) {
                is AuthParseResult.Authorized -> info.preferredExtension
                is AuthParseResult.Error ->
                    return@coroutineScope LiveFetch.Failure(PlaylistLoadResult.XtreamError(info.kind))
            }

            val categories = async(Dispatchers.IO) {
                fetchJson(buildApiUrl(baseUrl, credentials, ACTION_GET_LIVE_CATEGORIES))
            }
            val streams = async(Dispatchers.IO) {
                fetchJson(buildApiUrl(baseUrl, credentials, ACTION_GET_LIVE_STREAMS))
            }

            when (val result = streams.await()) {
                is ApiFetchResult.Success -> {
                    val categoriesBody = (categories.await() as? ApiFetchResult.Success)?.body.orEmpty()
                    LiveFetch.Success(XtreamListCache.Entry(extension, categoriesBody, result.body))
                }
                is ApiFetchResult.Failure -> {
                    categories.cancel()
                    LiveFetch.Failure(result.error)
                }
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
        } catch (e: UnknownHostException) {
            AppLogger.w("XtreamApiClient", "Xtream server host not found", e)
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (e: ConnectException) {
            AppLogger.w("XtreamApiClient", "Xtream server connection refused", e)
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (e: NoRouteToHostException) {
            AppLogger.w("XtreamApiClient", "No route to Xtream server", e)
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (e: SocketTimeoutException) {
            AppLogger.w("XtreamApiClient", "Xtream server request timed out", e)
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (e: SSLException) {
            AppLogger.w("XtreamApiClient", "Xtream server TLS error", e)
            ApiFetchResult.Failure(PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.SERVER_UNREACHABLE))
        } catch (e: IOException) {
            AppLogger.w("XtreamApiClient", "Xtream server I/O error", e)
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
        } catch (e: Exception) {
            AppLogger.w("XtreamApiClient", "Failed to parse Xtream auth response", e)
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
        if (body.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        return try {
            JsonReader(StringReader(body)).use { reader ->
                reader.isLenient = true
                if (reader.peek() != JsonToken.BEGIN_ARRAY) return emptyMap()
                reader.beginArray()
                while (reader.hasNext()) {
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    var id: String? = null
                    var name: String? = null
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "category_id" -> id = readNullableScalar(reader)
                            "category_name" -> name = readNullableScalar(reader)
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                    if (!id.isNullOrEmpty() && !name.isNullOrEmpty()) {
                        map[id] = name
                    }
                }
                reader.endArray()
            }
            map
        } catch (e: Exception) {
            AppLogger.w("XtreamApiClient", "Failed to parse Xtream categories", e)
            emptyMap()
        }
    }

    internal fun parseLiveStreams(
        body: String,
        baseUrl: HttpUrl,
        credentials: XtreamCredentials,
        categoryNames: Map<String, String>,
        extension: String,
        hiddenCategoryIds: Set<String> = emptySet(),
    ): List<Channel> {
        if (body.isBlank()) return emptyList()
        val urlPrefix = baseUrl.newBuilder()
            .addPathSegment("live")
            .addPathSegment(credentials.username)
            .addPathSegment(credentials.password)
            .build()
            .toString()
            .trimEnd('/') + "/"
        val streamType = if (extension == "m3u8") StreamType.HLS else StreamType.MPEG_TS
        val estimatedCapacity = (body.length / 260).coerceIn(16, 32_768)
        val channels = ArrayList<Channel>(estimatedCapacity)
        var index = 0

        return try {
            JsonReader(StringReader(body)).use { reader ->
                reader.isLenient = true
                if (reader.peek() != JsonToken.BEGIN_ARRAY) return emptyList()
                reader.beginArray()
                while (reader.hasNext()) {
                    if (reader.peek() != JsonToken.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    index++
                    var streamId: String? = null
                    var rawName: String? = null
                    var rawIcon: String? = null
                    var categoryId: String? = null
                    var epgChannelId: String? = null
                    var hasArchive = false
                    var archiveDays = 0

                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "stream_id" -> streamId = readNullableScalar(reader)
                            "name" -> rawName = readNullableScalar(reader)
                            "stream_icon" -> rawIcon = readNullableScalar(reader)
                            "category_id" -> categoryId = readNullableScalar(reader)
                            "epg_channel_id" -> epgChannelId = readNullableScalar(reader)
                            "tv_archive" -> hasArchive = readNullableScalar(reader) == "1"
                            "tv_archive_duration" -> {
                                archiveDays = readNullableScalar(reader)?.toIntOrNull() ?: 0
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()

                    val validStreamId = streamId ?: continue
                    if (categoryId != null && categoryId in hiddenCategoryIds) continue
                    val fallbackIndex = if (rawName == null) index else null
                    val name = rawName ?: "Channel $index"
                    val logoUrl = rawIcon?.takeIf(::isFastHttpLogoUrl)
                    val groupTitle = categoryId?.let { categoryNames[it] }?.takeIf { it.isNotBlank() }
                        ?: M3uParser.DEFAULT_GROUP
                    val streamUrl = if (isSimplePathSegment(validStreamId)) {
                        "$urlPrefix$validStreamId.$extension"
                    } else {
                        buildLiveStreamUrl(baseUrl, credentials, validStreamId, extension)
                    }

                    channels.add(
                        Channel(
                            id = "xtream_$validStreamId",
                            name = name,
                            streamUrl = streamUrl,
                            logoUrl = logoUrl,
                            groupTitle = groupTitle,
                            streamType = streamType,
                            fallbackIndex = fallbackIndex,
                            tvgId = epgChannelId,
                            tvArchiveDurationDays = if (hasArchive) archiveDays.coerceAtLeast(0) else 0,
                        )
                    )
                }
                reader.endArray()
            }
            channels
        } catch (e: Exception) {
            AppLogger.w("XtreamApiClient", "Failed to parse Xtream live streams", e)
            emptyList()
        }
    }

    private fun readNullableScalar(reader: JsonReader): String? = when (reader.peek()) {
        JsonToken.NULL -> {
            reader.nextNull()
            null
        }
        JsonToken.STRING -> {
            val raw = reader.nextString().trim()
            if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) null else raw
        }
        JsonToken.NUMBER -> {
            val raw = reader.nextString().trim()
            if (raw.isEmpty()) null else raw
        }
        JsonToken.BOOLEAN -> if (reader.nextBoolean()) "1" else "0"
        else -> {
            reader.skipValue()
            null
        }
    }

    private fun isSimplePathSegment(value: String): Boolean {
        if (value.isEmpty()) return false
        for (i in value.indices) {
            val c = value[i]
            val ok = (c in '0'..'9') || (c in 'A'..'Z') || (c in 'a'..'z') || c == '_' || c == '-'
            if (!ok) return false
        }
        return true
    }

    private fun isFastHttpLogoUrl(url: String): Boolean {
        val schemeLen = when {
            url.startsWith("https://", ignoreCase = true) -> 8
            url.startsWith("http://", ignoreCase = true) -> 7
            else -> return false
        }
        if (url.length <= schemeLen) return false
        var hasHostChar = false
        for (i in schemeLen until url.length) {
            val c = url[i]
            if (c.isWhitespace()) return false
            if (!hasHostChar) {
                if (c == '/' || c == '?' || c == '#') return false
                hasHostChar = true
            }
        }
        return hasHostChar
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
