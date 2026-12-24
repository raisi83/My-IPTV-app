package com.example.network

import com.example.model.Channel
import com.example.model.PlaylistLoadResult
import com.example.model.PlaylistNetworkErrorKind
import com.example.model.StreamType
import com.example.model.XtreamAuthErrorKind
import com.example.model.XtreamCredentials
import com.example.parser.M3uParser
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
) {
    suspend fun loadLiveChannels(credentials: XtreamCredentials): PlaylistLoadResult {
        val normalizedServer = credentials.serverUrl.trim().trimEnd('/')
        if (!M3uParser.isValidHttpUrl(normalizedServer)) {
            return PlaylistLoadResult.InvalidUrl
        }
        val baseUrl = normalizedServer.toHttpUrlOrNull()
            ?: return PlaylistLoadResult.InvalidUrl
        if (credentials.username.isBlank() || credentials.password.isBlank()) {
            return PlaylistLoadResult.XtreamError(XtreamAuthErrorKind.WRONG_CREDENTIALS)
        }

        val authResult = withContext(Dispatchers.IO) {
            fetchJson(buildApiUrl(baseUrl, credentials, action = null))
        }
        val authBody = when (authResult) {
            is ApiFetchResult.Success -> authResult.body
            is ApiFetchResult.Failure -> return authResult.error
        }

        val authInfo = withContext(Dispatchers.Default) {
            parseAuthResponse(authBody)
        }
        val extension = when (authInfo) {
            is AuthParseResult.Authorized -> authInfo.preferredExtension
            is AuthParseResult.Error -> return PlaylistLoadResult.XtreamError(authInfo.kind)
        }

        val categoriesBody = withContext(Dispatchers.IO) {
            when (val res = fetchJson(buildApiUrl(baseUrl, credentials, ACTION_GET_LIVE_CATEGORIES))) {
                is ApiFetchResult.Success -> res.body
                is ApiFetchResult.Failure -> null
            }
        }

        val streamsResult = withContext(Dispatchers.IO) {
            fetchJson(buildApiUrl(baseUrl, credentials, ACTION_GET_LIVE_STREAMS))
        }
        val streamsBody = when (streamsResult) {
            is ApiFetchResult.Success -> streamsResult.body
            is ApiFetchResult.Failure -> return streamsResult.error
        }

        val (channels, groups) = withContext(Dispatchers.Default) {
            val categoryMap = categoriesBody?.let(::parseCategories).orEmpty()
            val parsed = parseLiveStreams(
                body = streamsBody,
                baseUrl = baseUrl,
                credentials = credentials,
                categoryNames = categoryMap,
                extension = extension,
            )
            parsed to M3uParser.groupChannels(parsed)
        }

        if (channels.isEmpty()) {
            return PlaylistLoadResult.EmptyPlaylist
        }

        return PlaylistLoadResult.Success(
            playlistUrl = normalizedServer,
            channels = channels,
            groups = groups,
            epgUrl = buildXmltvUrl(credentials),
        )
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
