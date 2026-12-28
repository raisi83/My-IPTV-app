package com.example.parser

import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.StreamType
import com.example.util.AppLogger
import java.net.URI
import java.util.Locale

object M3uParser {

    const val DEFAULT_GROUP = "Uncategorized"
    private val ATTR_REGEX = Regex("""([a-zA-Z0-9_-]+)\s*=\s*"([^"]*)"""")
    private val UNQUOTED_ATTR_REGEX = Regex("""([a-zA-Z0-9_-]+)\s*=\s*([^\s,"]+)""")

    fun isValidHttpUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        return try {
            val uri = URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
        } catch (e: Exception) {
            AppLogger.d("M3uParser", "Rejected malformed HTTP URL (${e.javaClass.simpleName})")
            false
        }
    }

    fun detectStreamType(url: String): StreamType {
        val cleanPath = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        val lowerUrl = url.lowercase(Locale.ROOT)
        return when {
            cleanPath.endsWith(".m3u8") ||
                cleanPath.endsWith(".m3u") ||
                lowerUrl.contains("output=m3u8") ||
                lowerUrl.contains("type=m3u8") ||
                lowerUrl.contains("/hls/") -> StreamType.HLS

            cleanPath.endsWith(".ts") ||
                cleanPath.endsWith(".mpegts") ||
                cleanPath.endsWith(".mpeg") ||
                cleanPath.endsWith(".m2ts") ||
                lowerUrl.contains("output=ts") ||
                lowerUrl.contains("type=mpegts") ||
                lowerUrl.contains("extension=ts") -> StreamType.MPEG_TS

            else -> StreamType.UNKNOWN
        }
    }

    data class ParsedM3uPlaylist(
        val channels: List<Channel>,
        val epgUrl: String?,
    )

    fun parse(content: String, basePlaylistUrl: String? = null): List<Channel> {
        return parsePlaylist(content, basePlaylistUrl).channels
    }

    fun parsePlaylist(content: String, basePlaylistUrl: String? = null): ParsedM3uPlaylist =
        parsePlaylist(content.lineSequence(), basePlaylistUrl)

    /** Streaming variant, so a large playlist never has to be held in memory as one String. */
    fun parsePlaylist(lines: Sequence<String>, basePlaylistUrl: String? = null): ParsedM3uPlaylist {

        val channels = mutableListOf<Channel>()
        var headerEpgUrl: String? = null
        var pendingExtInf: PendingChannelInfo? = null
        var pendingExtGrp: String? = null
        var index = 0

        for (rawLine in lines) {
            val line = rawLine.removePrefix("\uFEFF").trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    if (headerEpgUrl == null) {
                        headerEpgUrl = parseHeaderEpgUrl(line, basePlaylistUrl)
                    }
                }

                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    pendingExtInf = parseExtInfLine(line)
                    pendingExtGrp = null
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    val grp = line.substringAfter(':').trim()
                    if (grp.isNotEmpty()) {
                        pendingExtGrp = grp
                    }
                }

                line.startsWith("#") -> {
                    // Ignore other directive lines (#EXTVLCOPT, #KODIPROP, comments, etc.)
                }

                else -> {
                    val resolvedUrl = resolveStreamUrl(line, basePlaylistUrl)
                    if (resolvedUrl != null && isValidHttpUrl(resolvedUrl)) {
                        val info = pendingExtInf
                        val explicitOrUrlName = info?.name?.takeIf { it.isNotBlank() }
                            ?: deriveChannelNameFromUrl(resolvedUrl)
                        val isFallback = explicitOrUrlName == null
                        val name = explicitOrUrlName ?: "Channel ${index + 1}"
                        val group = info?.groupTitle?.takeIf { it.isNotBlank() }
                            ?: pendingExtGrp?.takeIf { it.isNotBlank() }
                            ?: DEFAULT_GROUP
                        val logo = info?.logoUrl?.takeIf { isValidHttpUrl(it) }
                        val id = "${index}_${resolvedUrl.hashCode()}"

                        channels.add(
                            Channel(
                                id = id,
                                name = name,
                                streamUrl = resolvedUrl,
                                logoUrl = logo,
                                groupTitle = group,
                                streamType = detectStreamType(resolvedUrl),
                                fallbackIndex = if (isFallback) index + 1 else null,
                                tvgId = info?.tvgId,
                                tvgName = info?.tvgName,
                            )
                        )
                        index++
                    }
                    pendingExtInf = null
                    pendingExtGrp = null
                }
            }
        }

        return ParsedM3uPlaylist(
            channels = channels,
            epgUrl = headerEpgUrl,
        )
    }

    private fun parseHeaderEpgUrl(line: String, basePlaylistUrl: String?): String? {
        val attrs = parseAttributes(line)
        val rawValue = attrs["url-tvg"]
            ?: attrs["x-tvg-url"]
            ?: attrs["tvg-url"]
            ?: attrs["epg-url"]
            ?: return null

        // Some playlists provide comma-separated EPG URLs; pick the first valid HTTP/HTTPS URL
        return rawValue
            .split(',')
            .mapNotNull { candidate -> resolveStreamUrl(candidate, basePlaylistUrl) }
            .firstOrNull { isValidHttpUrl(it) }
    }

    fun groupChannels(channels: List<Channel>): List<ChannelGroup> {
        val grouped = LinkedHashMap<String, MutableList<Channel>>()
        for (channel in channels) {
            grouped.getOrPut(channel.groupTitle) { mutableListOf() }.add(channel)
        }
        return grouped.entries.map { (title, list) ->
            ChannelGroup(title = title, channels = list)
        }
    }

    private fun parseAttributes(headerPart: String): HashMap<String, String> {
        val attrs = HashMap<String, String>()
        ATTR_REGEX.findAll(headerPart).forEach { match ->
            attrs[match.groupValues[1].lowercase(Locale.ROOT)] = match.groupValues[2].trim()
        }
        // Fallback for unquoted attribute values like group-title=News
        val withoutQuoted = ATTR_REGEX.replace(headerPart, "")
        UNQUOTED_ATTR_REGEX.findAll(withoutQuoted).forEach { match ->
            val key = match.groupValues[1].lowercase(Locale.ROOT)
            if (key !in attrs) {
                attrs[key] = match.groupValues[2].trim()
            }
        }
        return attrs
    }

    private fun parseExtInfLine(line: String): PendingChannelInfo {
        val commaIndex = findHeaderCommaIndex(line)
        val headerPart = if (commaIndex != -1) line.substring(0, commaIndex) else line
        val displayName = if (commaIndex != -1) line.substring(commaIndex + 1).trim() else ""

        val attrs = parseAttributes(headerPart)

        val tvgId = attrs["tvg-id"]
            ?: attrs["tvg_id"]
            ?: attrs["channel-id"]
        val tvgName = attrs["tvg-name"]
            ?: attrs["tvg_name"]

        val name = displayName
            .ifBlank { tvgName.orEmpty() }
            .ifBlank { tvgId.orEmpty() }

        val logoUrl = attrs["tvg-logo"]
            ?: attrs["logo"]
            ?: attrs["tvg_logo"]

        val groupTitle = attrs["group-title"]
            ?: attrs["group_title"]
            ?: attrs["group"]

        return PendingChannelInfo(
            name = name,
            logoUrl = logoUrl?.takeIf { it.isNotBlank() },
            groupTitle = groupTitle?.takeIf { it.isNotBlank() },
            tvgId = tvgId?.takeIf { it.isNotBlank() },
            tvgName = tvgName?.takeIf { it.isNotBlank() },
        )
    }

    /**
     * Finds the comma separating #EXTINF attributes from the channel display name,
     * ignoring commas inside double-quoted attribute values.
     */
    private fun findHeaderCommaIndex(line: String): Int {
        var inQuotes = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) return i
            }
        }
        return -1
    }

    private fun resolveStreamUrl(raw: String, basePlaylistUrl: String?): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        // Do not try to play non-http schemes like rtmp/udp/file as web URLs
        if (trimmed.contains("://")) {
            return null
        }
        if (basePlaylistUrl.isNullOrBlank()) return null
        return try {
            URI(basePlaylistUrl).resolve(trimmed).toString()
        } catch (e: Exception) {
            AppLogger.d("M3uParser", "Failed to resolve relative playlist URL (${e.javaClass.simpleName})")
            null
        }
    }

    private fun deriveChannelNameFromUrl(url: String): String? {
        return try {
            val path = URI(url).path.orEmpty().trimEnd('/')
            val segment = path.substringAfterLast('/').substringBeforeLast('.')
            segment.takeIf { it.isNotBlank() }?.replace('_', ' ')?.replace('-', ' ')
        } catch (e: Exception) {
            AppLogger.d("M3uParser", "Failed to derive channel name from URI (${e.javaClass.simpleName})")
            null
        }
    }

    private data class PendingChannelInfo(
        val name: String,
        val logoUrl: String?,
        val groupTitle: String?,
        val tvgId: String?,
        val tvgName: String?,
    )
}
