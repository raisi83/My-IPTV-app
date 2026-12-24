package com.example.storage

import android.content.Context
import com.example.model.LoginSourceMode
import com.example.model.PlaylistLayout
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Stores per-playlist category/channel order, moves, and hidden items locally.
 * Playlist filenames are SHA-256 hashes of the source identifier and channels
 * are keyed exclusively by SHA-256 hashes so no stream or playlist URL is ever
 * written in plain text.
 */
class PlaylistLayoutStore(
    private val baseDir: File,
) {
    constructor(context: Context) : this(File(context.filesDir, DIR_NAME))

    fun computePlaylistKey(sourceMode: LoginSourceMode, playlistUrl: String): String {
        val normalized = "${sourceMode.storageValue}:${playlistUrl.trim()}"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun load(playlistKey: String): PlaylistLayout {
        val file = layoutFileFor(playlistKey) ?: return PlaylistLayout()
        if (!file.exists()) return PlaylistLayout()
        return try {
            val json = JSONObject(file.readText(Charsets.UTF_8))

            val categoryOrder = buildList {
                val arr = json.optJSONArray(KEY_CATEGORY_ORDER)
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val value = arr.optString(i)
                        if (value.isNotEmpty()) add(value)
                    }
                }
            }

            val hiddenCategories = buildSet {
                val arr = json.optJSONArray(KEY_HIDDEN_CATEGORIES)
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val value = arr.optString(i)
                        if (value.isNotEmpty()) add(value)
                    }
                }
            }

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

            val hiddenChannels = buildSet {
                val arr = json.optJSONArray(KEY_HIDDEN_CHANNELS)
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val hash = arr.optString(i)
                        if (hash.startsWith(HASH_PREFIX)) add(hash)
                    }
                }
            }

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

            PlaylistLayout(
                categoryOrder = categoryOrder,
                hiddenCategories = hiddenCategories,
                channelOrderByCategory = channelOrderByCategory,
                hiddenChannels = hiddenChannels,
                channelCategoryOverrides = overrides,
            )
        } catch (_: Exception) {
            PlaylistLayout()
        }
    }

    fun save(playlistKey: String, layout: PlaylistLayout): Boolean {
        val file = layoutFileFor(playlistKey) ?: return false
        if (!layout.isCustomized) {
            return clear(playlistKey)
        }
        val tempFile = File(baseDir, "${file.name}.tmp")
        return try {
            if (!baseDir.exists()) baseDir.mkdirs()
            val json = JSONObject().apply {
                put(KEY_CATEGORY_ORDER, JSONArray(layout.categoryOrder))
                put(KEY_HIDDEN_CATEGORIES, JSONArray(layout.hiddenCategories.toList()))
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
            }
            tempFile.writeText(json.toString(), Charsets.UTF_8)
            if (file.exists()) file.delete()
            tempFile.renameTo(file)
        } catch (_: Exception) {
            runCatching { tempFile.delete() }
            false
        }
    }

    fun clear(playlistKey: String): Boolean {
        val file = layoutFileFor(playlistKey) ?: return false
        val tempFile = File(baseDir, "${file.name}.tmp")
        runCatching { tempFile.delete() }
        return !file.exists() || runCatching { file.delete() }.getOrDefault(false)
    }

    private fun layoutFileFor(playlistKey: String): File? {
        if (!SHA256_HEX_REGEX.matches(playlistKey)) return null
        val candidate = File(baseDir, "$playlistKey.json")
        return try {
            val baseCanonical = baseDir.canonicalPath + File.separator
            val fileCanonical = candidate.canonicalPath
            if (fileCanonical.startsWith(baseCanonical)) candidate else null
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val DIR_NAME = "playlist_layout"
        private const val HASH_PREFIX = "sha256:"
        private const val KEY_CATEGORY_ORDER = "category_order"
        private const val KEY_HIDDEN_CATEGORIES = "hidden_categories"
        private const val KEY_CHANNEL_ORDER = "channel_order"
        private const val KEY_HIDDEN_CHANNELS = "hidden_channels"
        private const val KEY_CATEGORY_OVERRIDES = "category_overrides"
        private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    }
}
