package com.example.model

enum class LoginSourceMode(val storageValue: String) {
    M3U_URL("m3u"),
    XTREAM("xtream"),
    ;

    companion object {
        fun fromStorage(value: String?): LoginSourceMode =
            entries.firstOrNull { it.storageValue == value } ?: M3U_URL
    }
}

/**
 * Credentials for an Xtream Codes live TV account.
 * [toString] is intentionally redacted so credentials are never accidentally logged.
 */
data class XtreamCredentials(
    val serverUrl: String,
    val username: String,
    val password: String,
) {
    override fun toString(): String =
        "XtreamCredentials(serverUrl=***, username=***, password=***)"
}

enum class XtreamAuthErrorKind {
    WRONG_CREDENTIALS,
    EXPIRED_ACCOUNT,
    SERVER_UNREACHABLE,
}
