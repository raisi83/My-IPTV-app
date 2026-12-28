package com.example.util

import android.util.Log

/**
 * Lightweight structured logger safe for both Android runtime and pure JVM unit tests.
 * Callers must never pass raw passwords, tokens, keys, or credential-bearing URLs.
 */
object AppLogger {
    private const val PREFIX = "MyIPTV/"

    fun d(tag: String, message: String) {
        safeLog { Log.d(PREFIX + tag, message) }
    }

    fun i(tag: String, message: String) {
        safeLog { Log.i(PREFIX + tag, message) }
    }

    fun w(tag: String, message: String, error: Throwable? = null) {
        safeLog {
            if (error != null) {
                Log.w(PREFIX + tag, "$message (${error.javaClass.simpleName})")
            } else {
                Log.w(PREFIX + tag, message)
            }
        }
    }

    fun e(tag: String, message: String, error: Throwable? = null) {
        safeLog {
            if (error != null) {
                Log.e(PREFIX + tag, "$message (${error.javaClass.simpleName})")
            } else {
                Log.e(PREFIX + tag, message)
            }
        }
    }

    private inline fun safeLog(block: () -> Unit) {
        runCatching(block)
    }
}
