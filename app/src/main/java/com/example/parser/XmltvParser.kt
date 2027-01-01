package com.example.parser

import com.example.model.Channel
import com.example.model.EpgProgramme
import com.example.util.AppLogger
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale

/**
 * Low-memory streaming XMLTV parser designed for large guide files on weak TV boxes.
 * - Reads sequentially via XmlPullParser without loading the DOM into memory.
 * - Disables external entities / DTD processing.
 * - Keeps only programmes overlapping [nowMs, nowMs + 24h] that match loaded channels.
 * - Matches by tvg-id first, then by normalized channel / display name.
 */
object XmltvParser {

    const val WINDOW_HOURS = 24L
    const val WINDOW_MS = WINDOW_HOURS * 60L * 60L * 1000L
    private const val MAX_PROGRAMMES_PER_CHANNEL = 120
    internal const val MAX_TOTAL_PROGRAMMES = 60_000
    private const val MAX_TITLE_LENGTH = 200
    private const val MAX_XMLTV_CHANNEL_MAPPINGS = 25_000

    private val DIACRITICS_REGEX = Regex("[\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]")
    private val WHITESPACE_REGEX = Regex("\\s+")

    data class ParseResult(
        val programmesByChannelId: Map<String, List<EpgProgramme>>,
        val totalProgrammes: Int,
    )

    fun parseStream(
        inputStream: InputStream,
        channels: List<Channel>,
        nowMs: Long = System.currentTimeMillis(),
        windowMs: Long = WINDOW_MS,
        maxTotalProgrammes: Int = MAX_TOTAL_PROGRAMMES,
        shouldContinue: () -> Boolean = { true },
    ): ParseResult {
        val effectiveMaxProgrammes = maxTotalProgrammes.coerceIn(0, MAX_TOTAL_PROGRAMMES)
        if (channels.isEmpty() || effectiveMaxProgrammes == 0) {
            return ParseResult(emptyMap(), 0)
        }

        val matcher = ChannelMatcher.from(channels)
        val windowEndMs = nowMs + windowMs

        // Map of XMLTV channel id (normalized) -> app channel IDs matched via <channel><display-name>
        val xmltvIdToNameMatches = HashMap<String, MutableList<String>>()
        val matchedByTvgId = HashMap<String, MutableList<EpgProgramme>>()
        val matchedByName = HashMap<String, MutableList<EpgProgramme>>()
        var totalKept = 0

        val parser = createSafePullParser()
        parser.setInput(inputStream, null)

        var eventType = parser.eventType
        var insideChannelId: String? = null
        var readingDisplayName = false
        val textBuffer = StringBuilder(128)

        var currentProgXmltvId: String? = null
        var currentProgStartMs: Long? = null
        var currentProgStopMs: Long? = null
        var currentProgTitle: String? = null
        var readingTitle = false
        var keepCurrentProgramme = false

        var eventCounter = 0
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if ((++eventCounter and 0xFF) == 0 && !shouldContinue()) {
                return ParseResult(emptyMap(), 0)
            }
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (parser.name?.lowercase(Locale.ROOT)) {
                        "channel" -> {
                            insideChannelId = parser.getAttributeValue(null, "id")
                                ?.let(::normalizeKey)
                                ?.takeIf { it.isNotEmpty() }
                            readingDisplayName = false
                        }

                        "display-name" -> {
                            if (insideChannelId != null) {
                                readingDisplayName = true
                                textBuffer.setLength(0)
                            }
                        }

                        "programme" -> {
                            val rawChannel = parser.getAttributeValue(null, "channel")
                            val normalizedXmltvId = rawChannel?.let(::normalizeKey).orEmpty()
                            val startMs = parser.getAttributeValue(null, "start")?.let(::parseXmltvTimestamp)
                            val stopMs = parser.getAttributeValue(null, "stop")?.let(::parseXmltvTimestamp)

                            val inWindow = startMs != null && stopMs != null &&
                                stopMs > startMs && stopMs > nowMs && startMs < windowEndMs

                            if (inWindow && normalizedXmltvId.isNotEmpty() && totalKept < effectiveMaxProgrammes) {
                                val hasPotentialMatch =
                                    normalizedXmltvId in matcher.byTvgId ||
                                        normalizedXmltvId in xmltvIdToNameMatches ||
                                        normalizedXmltvId in matcher.byName
                                keepCurrentProgramme = hasPotentialMatch
                                if (hasPotentialMatch) {
                                    currentProgXmltvId = normalizedXmltvId
                                    currentProgStartMs = startMs
                                    currentProgStopMs = stopMs
                                    currentProgTitle = null
                                }
                            } else {
                                keepCurrentProgramme = false
                            }
                            readingTitle = false
                        }

                        "title" -> {
                            if (keepCurrentProgramme && currentProgTitle == null) {
                                readingTitle = true
                                textBuffer.setLength(0)
                            }
                        }
                    }
                }

                XmlPullParser.TEXT -> {
                    if (readingDisplayName || readingTitle) {
                        val remaining = MAX_TITLE_LENGTH - textBuffer.length
                        if (remaining > 0) {
                            val chunk = parser.text
                            if (!chunk.isNullOrEmpty()) {
                                textBuffer.append(
                                    if (chunk.length <= remaining) chunk else chunk.substring(0, remaining)
                                )
                            }
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    when (parser.name?.lowercase(Locale.ROOT)) {
                        "display-name" -> {
                            if (readingDisplayName && insideChannelId != null) {
                                val normName = normalizeKey(textBuffer.toString())
                                val nameMatched = matcher.byName[normName]
                                if (nameMatched != null && xmltvIdToNameMatches.size < MAX_XMLTV_CHANNEL_MAPPINGS) {
                                    val existing = xmltvIdToNameMatches.getOrPut(insideChannelId) {
                                        ArrayList(nameMatched.size)
                                    }
                                    for (chId in nameMatched) {
                                        if (chId !in existing) existing.add(chId)
                                    }
                                }
                            }
                            readingDisplayName = false
                            textBuffer.setLength(0)
                        }

                        "channel" -> {
                            insideChannelId = null
                            readingDisplayName = false
                        }

                        "title" -> {
                            if (readingTitle && keepCurrentProgramme && currentProgTitle == null) {
                                val cleaned = textBuffer.toString().trim()
                                if (cleaned.isNotEmpty()) {
                                    currentProgTitle = cleaned
                                }
                            }
                            readingTitle = false
                            textBuffer.setLength(0)
                        }

                        "programme" -> {
                            if (keepCurrentProgramme) {
                                val xmltvId = currentProgXmltvId
                                val start = currentProgStartMs
                                val stop = currentProgStopMs
                                val title = currentProgTitle
                                if (xmltvId != null && start != null && stop != null && title != null) {
                                    val prog = EpgProgramme(title = title, startMs = start, stopMs = stop)
                                    val tvgMatches = matcher.byTvgId[xmltvId]
                                    if (tvgMatches != null) {
                                        for (appChId in tvgMatches) {
                                            if (totalKept >= effectiveMaxProgrammes) break
                                            val list = matchedByTvgId.getOrPut(appChId) { ArrayList(16) }
                                            if (list.size < MAX_PROGRAMMES_PER_CHANNEL) {
                                                list.add(prog)
                                                totalKept++
                                                // tvg-id takes priority over any earlier name match
                                                matchedByName.remove(appChId)
                                            }
                                        }
                                    } else {
                                        val nameMatches = xmltvIdToNameMatches[xmltvId] ?: matcher.byName[xmltvId]
                                        if (nameMatches != null) {
                                            for (appChId in nameMatches) {
                                                if (totalKept >= effectiveMaxProgrammes) break
                                                if (appChId in matchedByTvgId) continue
                                                val list = matchedByName.getOrPut(appChId) { ArrayList(16) }
                                                if (list.size < MAX_PROGRAMMES_PER_CHANNEL) {
                                                    list.add(prog)
                                                    totalKept++
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            keepCurrentProgramme = false
                            currentProgXmltvId = null
                            currentProgStartMs = null
                            currentProgStopMs = null
                            currentProgTitle = null
                            readingTitle = false
                        }
                    }
                }
            }
            eventType = parser.next()
        }

        val combined = HashMap<String, List<EpgProgramme>>(matchedByTvgId.size + matchedByName.size)
        var finalCount = 0

        for ((channelId, list) in matchedByName) {
            if (channelId !in matchedByTvgId && list.isNotEmpty()) {
                val sorted = list.sortedBy { it.startMs }
                combined[channelId] = sorted
                finalCount += sorted.size
            }
        }
        for ((channelId, list) in matchedByTvgId) {
            if (list.isNotEmpty()) {
                val sorted = list.sortedBy { it.startMs }
                combined[channelId] = sorted
                finalCount += sorted.size
            }
        }

        return ParseResult(
            programmesByChannelId = combined,
            totalProgrammes = finalCount,
        )
    }

    /**
     * Parses XMLTV timestamps such as "20261224143000 +0330", "20261224143000 Z",
     * "202612241430 +0000", or "20261224143000" (assumed UTC) without regex/SimpleDateFormat allocations.
     */
    fun parseXmltvTimestamp(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.length < 12) return null

        val year = parseDigits(trimmed, 0, 4) ?: return null
        val month = parseDigits(trimmed, 4, 2) ?: return null
        val day = parseDigits(trimmed, 6, 2) ?: return null
        val hour = parseDigits(trimmed, 8, 2) ?: return null
        val minute = parseDigits(trimmed, 10, 2) ?: return null

        var cursor = 12
        val second = if (trimmed.length >= 14 && trimmed[12].isDigit() && trimmed[13].isDigit()) {
            cursor = 14
            parseDigits(trimmed, 12, 2) ?: return null
        } else {
            0
        }

        while (cursor < trimmed.length && trimmed[cursor].isWhitespace()) cursor++

        val offsetSeconds = if (cursor >= trimmed.length || trimmed[cursor] == 'Z' || trimmed[cursor] == 'z') {
            0
        } else {
            val sign = when (trimmed[cursor]) {
                '+' -> 1
                '-' -> -1
                else -> return null
            }
            cursor++
            val offHour = parseDigits(trimmed, cursor, 2) ?: return null
            cursor += 2
            val offMinute = if (cursor + 2 <= trimmed.length && trimmed[cursor].isDigit()) {
                parseDigits(trimmed, cursor, 2) ?: 0
            } else {
                0
            }
            if (offHour > 18 || offMinute > 59) return null
            sign * (offHour * 3600 + offMinute * 60)
        }

        return try {
            val offset = ZoneOffset.ofTotalSeconds(offsetSeconds)
            LocalDateTime.of(year, month, day, hour, minute, second)
                .toInstant(offset)
                .toEpochMilli()
        } catch (e: Exception) {
            AppLogger.d("XmltvParser", "Invalid XMLTV timestamp skipped (${e.javaClass.simpleName})")
            null
        }
    }

    private fun parseDigits(text: String, start: Int, length: Int): Int? {
        if (start + length > text.length) return null
        var value = 0
        for (i in start until start + length) {
            val ch = text[i]
            if (ch < '0' || ch > '9') return null
            value = value * 10 + (ch - '0')
        }
        return value
    }

    fun normalizeKey(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val mapped = when (ch) {
                '\u064A' -> '\u06CC' // Arabic Yeh -> Persian Yeh
                '\u0643' -> '\u06A9' // Arabic Kaf -> Persian Kaf
                '\u0629' -> '\u0647' // Teh Marbuta -> Heh
                '\u200C', '\u200D' -> ' ' // ZWNJ / ZWJ -> space for flexible matching
                '\u200E', '\u200F', '\uFEFF' -> continue // Strip bidi marks & BOM
                else -> ch
            }
            sb.append(mapped)
        }
        return DIACRITICS_REGEX.replace(sb.toString(), "")
            .trim()
            .lowercase(Locale.ROOT)
            .let { WHITESPACE_REGEX.replace(it, " ") }
    }

    private fun createSafePullParser(): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        runCatching { factory.setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
        runCatching { factory.setFeature("http://xmlpull.org/v1/doc/features.html#validation", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        return factory.newPullParser()
    }

    private class ChannelMatcher private constructor(
        val byTvgId: Map<String, List<String>>,
        val byName: Map<String, List<String>>,
    ) {
        companion object {
            fun from(channels: List<Channel>): ChannelMatcher {
                val tvgMap = HashMap<String, MutableList<String>>()
                val nameMap = HashMap<String, MutableList<String>>()

                for (channel in channels) {
                    val tvgIdKey = channel.tvgId?.let(::normalizeKey).orEmpty()
                    if (tvgIdKey.isNotEmpty()) {
                        tvgMap.getOrPut(tvgIdKey) { ArrayList(1) }.add(channel.id)
                    }
                    val nameKey = normalizeKey(channel.name)
                    if (nameKey.isNotEmpty()) {
                        nameMap.getOrPut(nameKey) { ArrayList(1) }.add(channel.id)
                    }
                    val tvgNameKey = channel.tvgName?.let(::normalizeKey).orEmpty()
                    if (tvgNameKey.isNotEmpty() && tvgNameKey != nameKey) {
                        nameMap.getOrPut(tvgNameKey) { ArrayList(1) }.add(channel.id)
                    }
                }
                return ChannelMatcher(tvgMap, nameMap)
            }
        }
    }
}
