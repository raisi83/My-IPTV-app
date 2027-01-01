package com.example.network

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

object HttpClientProvider {
    const val USER_AGENT = "MyIPTV/1.0 (Android; Media3)"

    sealed interface BoundedReadResult {
        data class Success(val text: String) : BoundedReadResult
        data object TooLarge : BoundedReadResult
    }

    private class ResponseTooLargeException : IOException()

    /** Reads a UTF-8 response body incrementally with a strict byte cap to avoid triple-buffering in RAM. */
    fun readBoundedUtf8(body: ResponseBody, maxBytes: Long): BoundedReadResult {
        val declaredLen = body.contentLength()
        if (declaredLen > maxBytes) return BoundedReadResult.TooLarge
        val initialChars = if (declaredLen > 0L) {
            declaredLen.coerceAtMost(2L * 1024L * 1024L).toInt()
        } else {
            16 * 1024
        }
        val sb = StringBuilder(initialChars)
        var bytesRead = 0L
        val limited = object : FilterInputStream(body.byteStream()) {
            override fun read(): Int {
                val value = super.read()
                if (value >= 0) {
                    bytesRead++
                    if (bytesRead > maxBytes) throw ResponseTooLargeException()
                }
                return value
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val count = super.read(b, off, len)
                if (count > 0) {
                    bytesRead += count
                    if (bytesRead > maxBytes) throw ResponseTooLargeException()
                }
                return count
            }
        }
        return try {
            InputStreamReader(limited, Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8 * 1024)
                while (true) {
                    val read = reader.read(buffer)
                    if (read < 0) break
                    sb.append(buffer, 0, read)
                }
            }
            BoundedReadResult.Success(sb.toString())
        } catch (_: ResponseTooLargeException) {
            BoundedReadResult.TooLarge
        }
    }

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    /** Dedicated pool and dispatcher so live/VOD streaming sockets never starve API requests. */
    val streamingClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dispatcher(Dispatcher())
            .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}
