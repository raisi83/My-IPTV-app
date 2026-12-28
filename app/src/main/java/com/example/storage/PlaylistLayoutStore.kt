package com.example.storage

import android.content.Context
import com.example.model.ChannelPlayerEngine
import com.example.model.ChannelSortMode
import com.example.model.GroupSortMode
import com.example.model.LoginSourceMode
import com.example.model.PlaylistLayout
import com.example.model.SelectionEntry
import com.example.util.AppLogger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Stores per-playlist category/channel order, custom categories, renames, sort options,
 * moves, and hidden items locally. Playlist filenames are SHA-256 hashes of the source
 * identifier and channels are keyed exclusively by SHA-256 hashes so no stream or
 * playlist URL is ever written in plain text.
 */
class PlaylistLayoutStore(
    private val baseDir: File,
) {
    constructor(context: Context) : this(File(context.filesDir, DIR_NAME))

    private val fileLock = Any()

    fun computePlaylistKey(sourceMode: LoginSourceMode, playlistUrl: String): String {
        val normalized = "${sourceMode.storageValue}:${playlistUrl.trim()}"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun load(playlistKey: String): PlaylistLayout = synchronized(fileLock) {
        val file = layoutFileFor(playlistKey) ?: return PlaylistLayout()
        if (!file.exists()) return PlaylistLayout()
        return try {
            val json = JSONObject(file.readText(Charsets.UTF_8))

            val categoryOrder = readStringList(json, KEY_CATEGORY_ORDER)
            val hiddenCategories = readStringList(json, KEY_HIDDEN_CATEGORIES).toSet()
            val customCategories = readStringList(json, KEY_CUSTOM_CATEGORIES)

            val channelOrderByCategory = buildMap {
                val obj = json.optJSONObject(KEY_CHANNEL_ORDER)
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val group = keys.next()
                        val arr = obj.optJSONArray(group) ?: continue
                        val list = ArrayList<String>(arr.length())
                        for (i in 0 until arr.length()) {
                            val hash = arr.optString(i)
                            if (hash.startsWith(HASH_PREFIX)) list.add(hash)
                        }
                        if (list.isNotEmpty()) put(group, list)
                    }
                }
            }

            val hiddenChannels = readStringList(json, KEY_HIDDEN_CHANNELS)
                .filter { it.startsWith(HASH_PREFIX) }
                .toSet()

            val overrides = buildMap {
                val obj = json.optJSONObject(KEY_CATEGORY_OVERRIDES)
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val hash = keys.next()
                        val targetGroup = obj.optString(hash)
                        if (hash.startsWith(HASH_PREFIX) && targetGroup.isNotBlank()) {
                            put(hash, targetGroup)
                        }
                    }
                }
            }

            val categoryRenames = readStringMap(json, KEY_CATEGORY_RENAMES)
            val channelRenames = readStringMap(json, KEY_CHANNEL_RENAMES)
                .filterKeys { it.startsWith(HASH_PREFIX) }
            val selectionOrderEntries = readSelectionOrderEntries(json, KEY_SELECTION_ORDER)
            val channelPlayerEngines = readEngineMap(json, KEY_CHANNEL_ENGINES)
                .filterKeys { it.startsWith(HASH_PREFIX) }
            val categoryPlayerEngines = readEngineMap(json, KEY_CATEGORY_ENGINES)
            val deletedChannels = readStringList(json, KEY_DELETED_CHANNELS)
                .filter { it.startsWith(HASH_PREFIX) }
                .toSet()
            val deletedCategories = readStringList(json, KEY_DELETED_CATEGORIES).toSet()

            PlaylistLayout(
                categoryOrder = categoryOrder,
                hiddenCategories = hiddenCategories,
                channelOrderByCategory = channelOrderByCategory,
                hiddenChannels = hiddenChannels,
                channelCategoryOverrides = overrides,
                customCategories = customCategories,
                categoryRenames = categoryRenames,
                channelRenames = channelRenames,
                channelSortMode = ChannelSortMode.fromStorage(json.optString(KEY_CHANNEL_SORT_MODE, null)),
                groupSortMode = GroupSortMode.fromStorage(json.optString(KEY_GROUP_SORT_MODE, null)),
                removeNamePrefixes = json.optBoolean(KEY_REMOVE_PREFIXES, false),
                selectionOrderEntries = selectionOrderEntries,
                channelPlayerEngines = channelPlayerEngines,
                categoryPlayerEngines = categoryPlayerEngines,
                deletedChannels = deletedChannels,
                deletedCategories = deletedCategories,
            )
        } catch (e: Exception) {
            AppLogger.w("PlaylistLayoutStore", "Failed to load playlist layout", e)
            PlaylistLayout()
        }
    }

    fun save(playlistKey: String, layout: PlaylistLayout): Boolean = synchronized(fileLock) {
        val file = layoutFileFor(playlistKey) ?: return false
        if (!layout.isCustomized) {
            return clearLocked(file)
        }
        val tempFile = File(baseDir, "${file.name}.tmp")
        return try {
            if (!baseDir.exists()) baseDir.mkdirs()
            val json = JSONObject().apply {
                put(KEY_CATEGORY_ORDER, JSONArray(layout.categoryOrder))
                put(KEY_HIDDEN_CATEGORIES, JSONArray(layout.hiddenCategories.toList()))
                put(KEY_CUSTOM_CATEGORIES, JSONArray(layout.customCategories))
                put(
                    KEY_CHANNEL_ORDER,
                    JSONObject().apply {
                        for ((group, hashes) in layout.channelOrderByCategory) {
                            put(group, JSONArray(hashes.filter { it.startsWith(HASH_PREFIX) }))
                        }
                    },
                )
                put(KEY_HIDDEN_CHANNELS, JSONArray(layout.hiddenChannels.filter { it.startsWith(HASH_PREFIX) }))
                put(
                    KEY_CATEGORY_OVERRIDES,
                    JSONObject().apply {
                        for ((hash, targetGroup) in layout.channelCategoryOverrides) {
                            if (hash.startsWith(HASH_PREFIX) && targetGroup.isNotBlank()) {
                                put(hash, targetGroup)
                            }
                        }
                    },
                )
                put(
                    KEY_CATEGORY_RENAMES,
                    JSONObject().apply {
                        for ((key, value) in layout.categoryRenames) {
                            if (key.isNotBlank() && value.isNotBlank()) put(key, value)
                        }
                    },
                )
                put(
                    KEY_CHANNEL_RENAMES,
                    JSONObject().apply {
                        for ((hash, value) in layout.channelRenames) {
                            if (hash.startsWith(HASH_PREFIX) && value.isNotBlank()) put(hash, value)
                        }
                    },
                )
                put(KEY_CHANNEL_SORT_MODE, layout.channelSortMode.storageValue)
                put(KEY_GROUP_SORT_MODE, layout.groupSortMode.storageValue)
                put(KEY_REMOVE_PREFIXES, layout.removeNamePrefixes)
                if (layout.selectionOrderEntries.isNotEmpty()) {
                    put(KEY_SELECTION_ORDER, writeSelectionOrderEntries(layout.selectionOrderEntries))
                }
                if (layout.channelPlayerEngines.isNotEmpty()) {
                    put(
                        KEY_CHANNEL_ENGINES,
                        JSONObject().apply {
                            for ((hash, engine) in layout.channelPlayerEngines) {
                                if (hash.startsWith(HASH_PREFIX) && engine != ChannelPlayerEngine.DEFAULT) {
                                    put(hash, engine.storageValue)
                                }
                            }
                        },
                    )
                }
                if (layout.categoryPlayerEngines.isNotEmpty()) {
                    put(
                        KEY_CATEGORY_ENGINES,
                        JSONObject().apply {
                            for ((group, engine) in layout.categoryPlayerEngines) {
                                if (group.isNotBlank() && engine != ChannelPlayerEngine.DEFAULT) {
                                    put(group, engine.storageValue)
                                }
                            }
                        },
                    )
                }
                if (layout.deletedChannels.isNotEmpty()) {
                    put(KEY_DELETED_CHANNELS, JSONArray(layout.deletedChannels.filter { it.startsWith(HASH_PREFIX) }))
                }
                if (layout.deletedCategories.isNotEmpty()) {
                    put(KEY_DELETED_CATEGORIES, JSONArray(layout.deletedCategories.toList()))
                }
            }
            tempFile.writeText(json.toString(), Charsets.UTF_8)
            replaceFileSafely(tempFile, file)
        } catch (e: Exception) {
            AppLogger.e("PlaylistLayoutStore", "Failed to save playlist layout", e)
            runCatching { tempFile.delete() }
            false
        }
    }

    fun clear(playlistKey: String): Boolean = synchronized(fileLock) {
        val file = layoutFileFor(playlistKey) ?: return false
        return clearLocked(file)
    }

    private fun clearLocked(file: File): Boolean {
        val tempFile = File(baseDir, "${file.name}.tmp")
        runCatching { tempFile.delete() }
        return !file.exists() || runCatching { file.delete() }.getOrDefault(false)
    }

    private fun replaceFileSafely(tempFile: File, targetFile: File): Boolean {
        if (targetFile.exists()) targetFile.delete()
        if (tempFile.renameTo(targetFile)) return true
        return try {
            tempFile.copyTo(targetFile, overwrite = true)
            runCatching { tempFile.delete() }
            true
        } catch (e: Exception) {
            AppLogger.e("PlaylistLayoutStore", "Failed to replace playlist layout file", e)
            runCatching { tempFile.delete() }
            false
        }
    }

    /** Lists all stored layout files keyed by validated SHA-256 playlist key. */
    fun listAllRaw(): Map<String, String> = synchronized(fileLock) {
        if (!baseDir.exists() || !baseDir.isDirectory) return emptyMap()
        val files = baseDir.listFiles() ?: return emptyMap()
        return buildMap {
            for (file in files) {
                if (!file.isFile || !file.name.endsWith(".json")) continue
                val key = file.name.removeSuffix(".json")
                if (!SHA256_HEX_REGEX.matches(key)) continue
                val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
                put(key, text)
            }
        }
    }

    /** Atomically writes a validated JSON layout file for [playlistKey]. */
    fun writeRaw(playlistKey: String, jsonText: String): Boolean = synchronized(fileLock) {
        val file = layoutFileFor(playlistKey) ?: return false
        // Validate JSON syntax before touching disk
        if (runCatching { JSONObject(jsonText) }.isFailure) return false
        val tempFile = File(baseDir, "${file.name}.tmp")
        return try {
            if (!baseDir.exists()) baseDir.mkdirs()
            tempFile.writeText(jsonText, Charsets.UTF_8)
            replaceFileSafely(tempFile, file)
        } catch (e: Exception) {
            AppLogger.e("PlaylistLayoutStore", "Failed to write raw playlist layout", e)
            runCatching { tempFile.delete() }
            false
        }
    }

    fun clearAll() {
        synchronized(fileLock) {
            if (!baseDir.exists() || !baseDir.isDirectory) return
            baseDir.listFiles()?.forEach { file ->
                if (file.isFile && (file.name.endsWith(".json") || file.name.endsWith(".tmp"))) {
                    runCatching { file.delete() }
                }
            }
        }
    }

    private fun readStringList(json: JSONObject, key: String): List<String> = buildList {
        val arr = json.optJSONArray(key)
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i)
                if (value.isNotEmpty()) add(value)
            }
        }
    }

    private fun readStringMap(json: JSONObject, key: String): Map<String, String> = buildMap {
        val obj = json.optJSONObject(key)
        if (obj != null) {
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) put(k, v)
            }
        }
    }

    private fun layoutFileFor(playlistKey: String): File? {
        if (!SHA256_HEX_REGEX.matches(playlistKey)) return null
        val candidate = File(baseDir, "$playlistKey.json")
        return try {
            val baseCanonical = baseDir.canonicalPath + File.separator
            val fileCanonical = candidate.canonicalPath
            if (fileCanonical.startsWith(baseCanonical)) candidate else null
        } catch (e: Exception) {
            AppLogger.w("PlaylistLayoutStore", "Failed to resolve layout file path", e)
            null
        }
    }

    private fun readSelectionOrderEntries(json: JSONObject, key: String): List<SelectionEntry> = buildList {
        val arr = json.optJSONArray(key) ?: return@buildList
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            when (obj.optString(KEY_ENTRY_TYPE)) {
                ENTRY_TYPE_CATEGORY -> {
                    val group = obj.optString(KEY_ENTRY_GROUP)
                    if (group.isNotBlank()) add(SelectionEntry.CategoryItem(groupTitle = group))
                }
                ENTRY_TYPE_CHANNEL -> {
                    val hash = obj.optString(KEY_ENTRY_HASH)
                    val group = obj.optString(KEY_ENTRY_GROUP)
                    if (hash.startsWith(HASH_PREFIX) && group.isNotBlank()) {
                        add(SelectionEntry.ChannelItem(channelHash = hash, channelId = "", groupTitle = group))
                    }
                }
            }
        }
    }

    private fun writeSelectionOrderEntries(entries: List<SelectionEntry>): JSONArray = JSONArray().apply {
        for (entry in entries) {
            when (entry) {
                is SelectionEntry.CategoryItem -> {
                    if (entry.groupTitle.isNotBlank()) {
                        put(
                            JSONObject().apply {
                                put(KEY_ENTRY_TYPE, ENTRY_TYPE_CATEGORY)
                                put(KEY_ENTRY_GROUP, entry.groupTitle)
                            }
                        )
                    }
                }
                is SelectionEntry.ChannelItem -> {
                    if (entry.channelHash.startsWith(HASH_PREFIX) && entry.groupTitle.isNotBlank()) {
                        put(
                            JSONObject().apply {
                                put(KEY_ENTRY_TYPE, ENTRY_TYPE_CHANNEL)
                                put(KEY_ENTRY_HASH, entry.channelHash)
                                put(KEY_ENTRY_GROUP, entry.groupTitle)
                            }
                        )
                    }
                }
            }
        }
    }

    private fun readEngineMap(json: JSONObject, key: String): Map<String, ChannelPlayerEngine> = buildMap {
        val obj = json.optJSONObject(key) ?: return@buildMap
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val engine = ChannelPlayerEngine.fromStorage(obj.optString(k, null))
            if (k.isNotBlank() && engine != ChannelPlayerEngine.DEFAULT) {
                put(k, engine)
            }
        }
    }

    companion object {
        private const val DIR_NAME = "playlist_layout"
        private const val HASH_PREFIX = "sha256:"
        private const val KEY_CATEGORY_ORDER = "category_order"
        private const val KEY_HIDDEN_CATEGORIES = "hidden_categories"
        private const val KEY_CUSTOM_CATEGORIES = "custom_categories"
        private const val KEY_CHANNEL_ORDER = "channel_order"
        private const val KEY_HIDDEN_CHANNELS = "hidden_channels"
        private const val KEY_CATEGORY_OVERRIDES = "category_overrides"
        private const val KEY_CATEGORY_RENAMES = "category_renames"
        private const val KEY_CHANNEL_RENAMES = "channel_renames"
        private const val KEY_CHANNEL_SORT_MODE = "channel_sort_mode"
        private const val KEY_GROUP_SORT_MODE = "group_sort_mode"
        private const val KEY_REMOVE_PREFIXES = "remove_name_prefixes"
        private const val KEY_SELECTION_ORDER = "selection_order_entries"
        private const val KEY_CHANNEL_ENGINES = "channel_player_engines"
        private const val KEY_CATEGORY_ENGINES = "category_player_engines"
        private const val KEY_DELETED_CHANNELS = "deleted_channels"
        private const val KEY_DELETED_CATEGORIES = "deleted_categories"
        private const val KEY_ENTRY_TYPE = "t"
        private const val KEY_ENTRY_HASH = "h"
        private const val KEY_ENTRY_GROUP = "g"
        private const val ENTRY_TYPE_CATEGORY = "cat"
        private const val ENTRY_TYPE_CHANNEL = "ch"
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    }
}
