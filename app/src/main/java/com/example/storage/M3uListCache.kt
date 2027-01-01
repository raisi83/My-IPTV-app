package com.example.storage

import com.example.util.AppLogger
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Keeps the last downloaded M3U playlist so the next start does not wait for the server.
 * Stream URLs can contain credentials, so the file is encrypted: a random AES key does the
 * bulk work in software (Keystore is too slow for tens of MB) and is itself stored wrapped.
 */
class M3uListCache(
    private val dir: File,
    private val wrapKey: (String) -> String? = UrlCipher::encrypt,
    private val unwrapKey: (String) -> String = UrlCipher::decrypt,
) {
    private val file = File(dir, "playlist.bin")

    /** Decrypted content of the cache for [url], or null. The caller closes the stream. */
    fun open(url: String): InputStream? {
        var input: InputStream? = null
        return try {
            input = file.inputStream().buffered()
            val owner = readLine(input)
            val wrapped = readLine(input)
            val iv = Base64.getDecoder().decode(readLine(input))
            if (owner != keyOf(url)) {
                input.close()
                return null
            }
            val key = Base64.getDecoder().decode(unwrapKey(wrapped))
            CipherInputStream(input, cipher(Cipher.DECRYPT_MODE, key, iv))
        } catch (e: Exception) {
            AppLogger.w("M3uListCache", "Failed to open cached playlist", e)
            input?.close()
            null
        }
    }

    /** Starts a new copy; nothing is replaced until [Writer.commit]. Returns null if unavailable. */
    fun newWriter(url: String): Writer? = try {
        val random = SecureRandom()
        val key = ByteArray(32).also(random::nextBytes)
        val iv = ByteArray(16).also(random::nextBytes)
        val wrapped = wrapKey(Base64.getEncoder().encodeToString(key))
        if (wrapped == null) {
            null
        } else {
            dir.mkdirs()
            val temp = File.createTempFile("playlist", ".tmp", dir)
            val raw = temp.outputStream().buffered()
            val header = "${keyOf(url)}\n$wrapped\n${Base64.getEncoder().encodeToString(iv)}\n"
            raw.write(header.toByteArray())
            Writer(temp, CipherOutputStream(raw, cipher(Cipher.ENCRYPT_MODE, key, iv)))
        }
    } catch (e: Exception) {
        AppLogger.w("M3uListCache", "Failed to initialize playlist cache writer", e)
        null
    }

    fun clear() {
        file.delete()
        runCatching {
            dir.listFiles { entry ->
                entry.isFile && entry.name.startsWith("playlist") && entry.name.endsWith(".tmp")
            }?.forEach { it.delete() }
        }
    }

    inner class Writer internal constructor(
        private val temp: File,
        private val out: OutputStream,
    ) {
        private var failed = false

        /** Copies everything read from [source] into the cache. A disk error never breaks loading. */
        fun tee(source: InputStream): InputStream = object : FilterInputStream(source) {
            override fun read(): Int {
                val one = ByteArray(1)
                return if (read(one, 0, 1) == -1) -1 else one[0].toInt() and 0xff
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = super.read(b, off, len)
                if (n > 0 && !failed) failed = runCatching { out.write(b, off, n) }.isFailure
                return n
            }
        }

        fun commit() {
            val closed = runCatching { out.close() }.isSuccess
            if (!closed || failed || !temp.renameTo(file)) temp.delete()
        }

        /** Safe to call after [commit]. */
        fun discard() {
            runCatching { out.close() }
            temp.delete()
        }
    }

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray): Cipher =
        Cipher.getInstance("AES/CTR/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        }

    private fun readLine(input: InputStream): String {
        val line = StringBuilder()
        while (true) {
            val c = input.read()
            if (c == '\n'.code) return line.toString()
            check(c >= 0 && line.length < 1_000)
            line.append(c.toChar())
        }
    }

    private fun keyOf(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.trim().toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
