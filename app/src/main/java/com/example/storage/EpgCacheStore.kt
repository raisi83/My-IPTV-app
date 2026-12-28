package com.example.storage

import android.content.Context
import com.example.model.EpgProgramme
import com.example.parser.XmltvParser
import com.example.util.AppLogger
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.security.MessageDigest

/**
 * Lightweight streaming disk cache for parsed 24-hour EPG programmes.
 * Stores only a SHA-256 hash of the EPG URL (never the plaintext URL) and
 * writes atomically via a temp file so weak TV boxes never hold large JSON in RAM.
 */
class EpgCacheStore(
    private val cacheDir: File,
) {
    constructor(context: Context) : this(context.cacheDir)

    private val cacheFile = File(cacheDir, CACHE_FILE_NAME)
    private val tempFile = File(cacheDir, "$CACHE_FILE_NAME.tmp")

    data class CachedEpg(
        val programmesByChannelId: Map<String, List<EpgProgramme>>,
        val totalProgrammes: Int,
        val fetchedAtMs: Long,
    )

    fun read(
        sourceUrl: String,
        validChannelIds: Set<String>,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = DEFAULT_TTL_MS,
    ): CachedEpg? {
        if (!cacheFile.exists() || validChannelIds.isEmpty()) return null
        val expectedHash = hashSource(sourceUrl)
        val windowEndMs = nowMs + XmltvParser.WINDOW_MS

        return try {
            BufferedReader(InputStreamReader(FileInputStream(cacheFile), Charsets.UTF_8), 8 * 1024).use { reader ->
                val header = reader.readLine()?.split('\t') ?: return null
                if (header.size != 3 || header[0] != FORMAT_VERSION) return null
                if (header[1] != expectedHash) return null
                val fetchedAtMs = header[2].toLongOrNull() ?: return null
                if (nowMs - fetchedAtMs > maxAgeMs || fetchedAtMs > nowMs + 60_000L) return null

                val map = HashMap<String, MutableList<EpgProgramme>>()
                var total = 0

                while (true) {
                    val line = reader.readLine() ?: break
                    val parts = line.split('\t')
                    if (parts.size != 4) continue
                    val channelId = unescape(parts[0])
                    if (channelId !in validChannelIds) continue
                    val startMs = parts[1].toLongOrNull() ?: continue
                    val stopMs = parts[2].toLongOrNull() ?: continue
                    if (stopMs <= nowMs || startMs >= windowEndMs || stopMs <= startMs) continue
                    val title = unescape(parts[3])
                    if (title.isEmpty()) continue
                    map.getOrPut(channelId) { ArrayList(12) }
                        .add(EpgProgramme(title = title, startMs = startMs, stopMs = stopMs))
                    total++
                }

                if (total == 0) return null
                CachedEpg(
                    programmesByChannelId = map.mapValues { (_, list) -> list.sortedBy { it.startMs } },
                    totalProgrammes = total,
                    fetchedAtMs = fetchedAtMs,
                )
            }
        } catch (e: Exception) {
            AppLogger.w("EpgCacheStore", "Failed to read EPG cache", e)
            null
        }
    }

    fun write(
        sourceUrl: String,
        programmesByChannelId: Map<String, List<EpgProgramme>>,
        fetchedAtMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val sourceHash = hashSource(sourceUrl)
        return try {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            BufferedWriter(OutputStreamWriter(FileOutputStream(tempFile), Charsets.UTF_8), 8 * 1024).use { writer ->
                writer.write(FORMAT_VERSION)
                writer.write("\t")
                writer.write(sourceHash)
                writer.write("\t")
                writer.write(fetchedAtMs.toString())
                writer.newLine()

                for ((channelId, programmes) in programmesByChannelId) {
                    val escapedChannelId = escape(channelId)
                    for (prog in programmes) {
                        writer.write(escapedChannelId)
                        writer.write("\t")
                        writer.write(prog.startMs.toString())
                        writer.write("\t")
                        writer.write(prog.stopMs.toString())
                        writer.write("\t")
                        writer.write(escape(prog.title))
                        writer.newLine()
                    }
                }
            }
            if (cacheFile.exists()) cacheFile.delete()
            tempFile.renameTo(cacheFile)
        } catch (e: Exception) {
            AppLogger.w("EpgCacheStore", "Failed to write EPG cache", e)
            runCatching { tempFile.delete() }
            false
        }
    }

    fun clear() {
        runCatching { cacheFile.delete() }
        runCatching { tempFile.delete() }
    }

    private fun hashSource(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(url.trim().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private fun escape(value: String): String {
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '\t' -> sb.append("\\t")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unescape(value: String): String {
        val sb = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> sb.append('\\')
                    't' -> sb.append('\t')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    else -> sb.append(value[i + 1])
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    companion object {
        const val DEFAULT_TTL_MS = 6L * 60L * 60L * 1000L // 6 hours
        private const val CACHE_FILE_NAME = "epg_guide_v1.cache"
        private const val FORMAT_VERSION = "V1"
    }
}
