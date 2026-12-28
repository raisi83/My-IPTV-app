package com.example.storage

import android.content.Context
import java.security.MessageDigest

/**
 * Which Xtream live categories the user switched off, per account. Hidden categories are
 * skipped while parsing, so their channels are never built. Holds only ids and names.
 */
class CategoryFilterStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("category_filter", Context.MODE_PRIVATE)

    /** Remembers the account in use and its categories, in server order. */
    fun onCategoriesLoaded(serverUrl: String, username: String, categories: Map<String, String>) {
        val encoded = categories.entries.joinToString("\n") { (id, name) ->
            "$id\t${name.replace('\n', ' ').replace('\t', ' ')}"
        }
        prefs.edit()
            .putString(KEY_ACCOUNT, accountKey(serverUrl, username))
            .putString(KEY_CATEGORIES, encoded)
            .apply()
    }

    fun categories(): List<Pair<String, String>> =
        prefs.getString(KEY_CATEGORIES, null).orEmpty().lineSequence()
            .filter { '\t' in it }
            .map { it.substringBefore('\t') to it.substringAfter('\t') }
            .toList()

    fun hiddenIds(): Set<String> =
        prefs.getStringSet(hiddenKey(), null)?.toSet().orEmpty()

    fun saveHiddenIds(ids: Set<String>) {
        prefs.edit().putStringSet(hiddenKey(), ids).apply()
    }

    private fun hiddenKey() = "hidden_" + prefs.getString(KEY_ACCOUNT, "").orEmpty()

    private fun accountKey(serverUrl: String, username: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("${serverUrl.trim().trimEnd('/')}|${username.trim()}".toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private companion object {
        const val KEY_ACCOUNT = "account"
        const val KEY_CATEGORIES = "categories"
    }
}
