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
        val (key, extension) = meta.readText().split('\n')
        if (key != accountKey(credentials)) return null
        Entry(extension, categoriesFile.readText(), streamsFile.readText())
    }.getOrNull()

    @Synchronized
    fun write(credentials: XtreamCredentials, entry: Entry) {
        runCatching {
            dir.mkdirs()
            // meta goes first and comes back last, so a half-written cache is never read.
            meta.delete()
            categoriesFile.writeText(entry.categories)
            streamsFile.writeText(entry.streams)
            meta.writeText(accountKey(credentials) + "\n" + entry.extension)
        }
    }

    @Synchronized
    fun clear() {
        meta.delete()
        categoriesFile.delete()
        streamsFile.delete()
    }

    private fun accountKey(c: XtreamCredentials): String =
        MessageDigest.getInstance("SHA-256")
            .digest("${c.serverUrl.trim().trimEnd('/')}|${c.username}|${c.password}".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
