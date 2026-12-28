package com.example.storage

import com.example.util.AppLogger
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-based authenticated encryption for sensitive backup entries (M3U URLs,
 * Xtream credentials, and EPG URLs).
 *
 * Envelope format (big-endian):
 * - 8 bytes magic: "MYIPTVB1"
 * - 1 byte version: 0x01
 * - 4 bytes PBKDF2 iteration count
 * - 16 bytes random salt
 * - 12 bytes random GCM IV
 * - N bytes AES-256-GCM ciphertext + 16-byte authentication tag
 */
object BackupCrypto {

    const val DEFAULT_ITERATIONS = 120_000
    const val MIN_PASSWORD_LENGTH = 4

    private val MAGIC = byteArrayOf(
        'M'.code.toByte(),
        'Y'.code.toByte(),
        'I'.code.toByte(),
        'P'.code.toByte(),
        'T'.code.toByte(),
        'V'.code.toByte(),
        'B'.code.toByte(),
        '1'.code.toByte(),
    )
    private const val VERSION: Byte = 1
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128
    private const val MIN_ITERATIONS = 10_000
    private const val MAX_ITERATIONS = 1_000_000
    private const val HEADER_BYTES = 8 + 1 + 4 + SALT_BYTES + IV_BYTES
    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"

    private val secureRandom = SecureRandom()

    sealed interface DecryptResult {
        data class Success(val plaintext: ByteArray) : DecryptResult
        data object WrongPassword : DecryptResult
        data object CorruptedEnvelope : DecryptResult
    }

    fun encrypt(
        plaintext: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
    ): ByteArray {
        require(password.size >= MIN_PASSWORD_LENGTH) { "Password too short" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Invalid iteration count" }

        val salt = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)
        val iv = ByteArray(IV_BYTES).also(secureRandom::nextBytes)
        val keyBytes = deriveKeyBytes(password, salt, iterations)
        return try {
            val secretKey = SecretKeySpec(keyBytes, "AES")
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(headerBytesForAad(iterations, salt, iv))
            val ciphertext = cipher.doFinal(plaintext)

            ByteBuffer.allocate(HEADER_BYTES + ciphertext.size)
                .put(MAGIC)
                .put(VERSION)
                .putInt(iterations)
                .put(salt)
                .put(iv)
                .put(ciphertext)
                .array()
        } finally {
            Arrays.fill(keyBytes, 0.toByte())
        }
    }

    fun decrypt(
        envelope: ByteArray,
        password: CharArray,
    ): DecryptResult {
        if (envelope.size < HEADER_BYTES + (GCM_TAG_BITS / 8)) {
            return DecryptResult.CorruptedEnvelope
        }
        val buffer = ByteBuffer.wrap(envelope)
        val magic = ByteArray(MAGIC.size)
        buffer.get(magic)
        if (!magic.contentEquals(MAGIC)) {
            return DecryptResult.CorruptedEnvelope
        }
        val version = buffer.get()
        if (version != VERSION) {
            return DecryptResult.CorruptedEnvelope
        }
        val iterations = buffer.int
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            return DecryptResult.CorruptedEnvelope
        }
        val salt = ByteArray(SALT_BYTES)
        buffer.get(salt)
        val iv = ByteArray(IV_BYTES)
        buffer.get(iv)
        val ciphertext = ByteArray(buffer.remaining())
        buffer.get(ciphertext)

        val keyBytes = deriveKeyBytes(password, salt, iterations)
        return try {
            val secretKey = SecretKeySpec(keyBytes, "AES")
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(headerBytesForAad(iterations, salt, iv))
            val plaintext = cipher.doFinal(ciphertext)
            DecryptResult.Success(plaintext)
        } catch (e: AEADBadTagException) {
            AppLogger.w("BackupCrypto", "Backup decryption failed authentication check", e)
            DecryptResult.WrongPassword
        } catch (e: Exception) {
            AppLogger.w("BackupCrypto", "Backup envelope decryption failed", e)
            DecryptResult.CorruptedEnvelope
        } finally {
            Arrays.fill(keyBytes, 0.toByte())
        }
    }

    private fun headerBytesForAad(iterations: Int, salt: ByteArray, iv: ByteArray): ByteArray {
        return ByteBuffer.allocate(HEADER_BYTES)
            .put(MAGIC)
            .put(VERSION)
            .putInt(iterations)
            .put(salt)
            .put(iv)
            .array()
    }

    private fun deriveKeyBytes(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
