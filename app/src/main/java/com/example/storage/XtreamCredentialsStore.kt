package com.example.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.model.XtreamCredentials
import com.example.util.AppLogger
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts and stores Xtream Codes credentials locally using an AES-256-GCM key
 * held exclusively inside the Android Keystore. Credentials are never written in
 * plaintext and are never logged.
 */
class XtreamCredentialsStore(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun load(): XtreamCredentials? {
        val ciphertextB64 = prefs.getString(KEY_CIPHERTEXT, null) ?: return null
        val ivB64 = prefs.getString(KEY_IV, null) ?: return null
        return try {
            val secretKey = getExistingKey() ?: run {
                clear()
                return null
            }
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val ciphertext = Base64.decode(ciphertextB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plaintextBytes = cipher.doFinal(ciphertext)
            val json = try {
                JSONObject(String(plaintextBytes, Charsets.UTF_8))
            } finally {
                plaintextBytes.fill(0)
            }

            val serverUrl = json.optString("s").trim()
            val username = json.optString("u")
            val password = json.optString("p")
            if (serverUrl.isEmpty() || username.isEmpty() || password.isEmpty()) {
                clear()
                null
            } else {
                XtreamCredentials(
                    serverUrl = serverUrl,
                    username = username,
                    password = password,
                )
            }
        } catch (e: Exception) {
            AppLogger.w("XtreamCredentialsStore", "Failed to decrypt stored credentials; clearing", e)
            // Fail closed and remove unreadable ciphertext if keystore key was invalidated
            clear()
            null
        }
    }

    fun save(credentials: XtreamCredentials): Boolean {
        return try {
            val secretKey = getOrCreateKey()
            val payload = JSONObject()
                .put("s", credentials.serverUrl.trim())
                .put("u", credentials.username)
                .put("p", credentials.password)
                .toString()
            val plaintextBytes = payload.toByteArray(Charsets.UTF_8)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = try {
                cipher.doFinal(plaintextBytes)
            } finally {
                plaintextBytes.fill(0)
            }

            prefs.edit()
                .putString(KEY_CIPHERTEXT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .commit()
        } catch (e: Exception) {
            AppLogger.e("XtreamCredentialsStore", "Failed to encrypt and save credentials", e)
            false
        }
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_CIPHERTEXT)
            .remove(KEY_IV)
            .commit()
    }

    /** Reads the already Keystore-encrypted ciphertext/IV pair for local-only safety snapshots. */
    internal fun readEncryptedEnvelope(): Pair<String, String>? {
        val ct = prefs.getString(KEY_CIPHERTEXT, null) ?: return null
        val iv = prefs.getString(KEY_IV, null) ?: return null
        return ct to iv
    }

    /** Restores a Keystore-encrypted ciphertext/IV pair produced on this device during rollback. */
    internal fun writeEncryptedEnvelope(ciphertextB64: String, ivB64: String): Boolean {
        return prefs.edit()
            .putString(KEY_CIPHERTEXT, ciphertextB64)
            .putString(KEY_IV, ivB64)
            .commit()
    }

    private fun getExistingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_SIZE_BITS)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "my_iptv_xtream_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_SIZE_BITS = 256
        private const val GCM_TAG_BITS = 128
        private const val PREFS_NAME = "my_iptv_xtream_secure"
        private const val KEY_CIPHERTEXT = "ct"
        private const val KEY_IV = "iv"
    }
}
