package com.example.storage

import com.example.model.XtreamCredentials
import java.io.File
import java.security.MessageDigest

/**
 * Keeps the last live channel responses of one Xtream account in app-private cache,
 * so the list can open without waiting for the server. Stream URLs are not stored.
 */
class XtreamListCache(private val dir: File) {

    data class Entry(val extension: String, val categories: String, val streams: String)

    private val meta = File(dir, "meta")
    private val categoriesFile = File(dir, "categories.json")
    private val streamsFile = File(dir, "streams.json")

    @Synchronized
    fun has(credentials: XtreamCredentials): Boolean =
        runCatching { meta.readText().substringBefore('\n') == accountKey(credentials) }.getOrDefault(false)

    @Synchronized
    fun read(credentials: XtreamCredentials): Entry? = runCatching {
        val metaLines = meta.readText().split('\n')
        if (metaLines.size != 2 || metaLines[0] != accountKey(credentials)) return null
        if (categoriesFile.length() > MAX_CACHE_BYTES || streamsFile.length() > MAX_CACHE_BYTES) {
            clear()
            return null
        }
        val categories = categoriesFile.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val streams = streamsFile.bufferedReader(Charsets.UTF_8).use { it.readText() }
        Entry(metaLines[1], categories, streams)
    }.getOrNull()

    @Synchronized
    fun write(credentials: XtreamCredentials, entry: Entry) {
        val categoriesTmp = File(dir, "categories.json.tmp")
        val streamsTmp = File(dir, "streams.json.tmp")
        runCatching {
            dir.mkdirs()
            // meta goes first and comes back last, so a half-written cache is never read.
            meta.delete()
            categoriesTmp.bufferedWriter(Charsets.UTF_8).use { it.write(entry.categories) }
            streamsTmp.bufferedWriter(Charsets.UTF_8).use { it.write(entry.streams) }
            replaceFile(categoriesTmp, categoriesFile)
            replaceFile(streamsTmp, streamsFile)
            meta.writeText(accountKey(credentials) + "\n" + entry.extension)
        }.onFailure {
            runCatching { categoriesTmp.delete() }
            runCatching { streamsTmp.delete() }
        }
    }

    @Synchronized
    fun clear() {
        meta.delete()
        categoriesFile.delete()
        streamsFile.delete()
        runCatching { File(dir, "categories.json.tmp").delete() }
        runCatching { File(dir, "streams.json.tmp").delete() }
    }

    private fun replaceFile(temp: File, target: File) {
        if (temp.renameTo(target)) return
        val backup = File(dir, "${target.name}.bak")
        runCatching { if (backup.exists()) backup.delete() }
        val hadTarget = target.exists()
        val backedUp = !hadTarget || target.renameTo(backup)
        if (backedUp && temp.renameTo(target)) {
            runCatching { if (backup.exists()) backup.delete() }
        } else {
            if (hadTarget && backup.exists() && !target.exists()) backup.renameTo(target)
            runCatching { temp.delete() }
            error("Failed to replace cache file")
        }
    }

    private fun accountKey(c: XtreamCredentials): String =
        MessageDigest.getInstance("SHA-256")
            .digest("${c.serverUrl.trim().trimEnd('/')}|${c.username}|${c.password}".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    companion object {
        private const val MAX_CACHE_BYTES = 25L * 1024L * 1024L
    }
}
