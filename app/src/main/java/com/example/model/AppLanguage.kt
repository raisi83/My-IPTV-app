package com.example.model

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
