package com.example.data

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale

enum class AppLanguage(val storageValue: String) {
    SYSTEM("system"),
    PERSIAN("fa"),
    ENGLISH("en"),
    ;

    companion object {
        fun fromStorage(value: String?): AppLanguage =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

object LocaleHelper {
    private const val PREFS_NAME = "my_iptv_locale_prefs"
    private const val KEY_APP_LANGUAGE = "app_language"

    fun getSavedLanguage(context: Context): AppLanguage {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return AppLanguage.fromStorage(prefs.getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.storageValue))
    }

    fun saveLanguageSync(context: Context, language: AppLanguage) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_LANGUAGE, language.storageValue)
            .commit()
    }

    fun wrapContext(base: Context): Context {
        val selected = getSavedLanguage(base)
        if (selected == AppLanguage.SYSTEM) {
            return base
        }

        val targetLocale = Locale.forLanguageTag(selected.storageValue)
        val config = Configuration(base.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(targetLocale))
        } else {
            @Suppress("DEPRECATION")
            config.locale = targetLocale
        }
        config.setLayoutDirection(targetLocale)
        return base.createConfigurationContext(config)
    }
}
