package ar.com.dimensiontech.gestion.data.session

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.util.UUID
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class TokenStore(context: Context) {
    private val preferences = context.getSharedPreferences("dimension-tech-session", Context.MODE_PRIVATE)
    private val idempotencyPreferences = context.getSharedPreferences("dimension-tech-idempotency", Context.MODE_PRIVATE)

    @Synchronized
    fun save(token: String, accountScope: String? = null) {
        require(token.isNotBlank())
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        preferences.edit()
            .putString(KEY_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply { if (accountScope.isNullOrBlank()) remove(KEY_SCOPE) else putString(KEY_SCOPE, stableHash(accountScope)) }
            .apply()
    }

    @Synchronized
    fun deviceFingerprint(): String {
        val ciphertext = preferences.getString(KEY_DEVICE_CIPHERTEXT, null)
        val iv = preferences.getString(KEY_DEVICE_IV, null)
        if (ciphertext != null && iv != null) {
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    secretKey(),
                    GCMParameterSpec(GCM_TAG_BITS, Base64.decode(iv, Base64.NO_WRAP))
                )
                val value = String(
                    cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)),
                    Charsets.UTF_8
                )
                if (value.isNotBlank()) return value
            } catch (_: Exception) {
                preferences.edit().remove(KEY_DEVICE_CIPHERTEXT).remove(KEY_DEVICE_IV).apply()
            }
        }
        val bytes = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val value = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        preferences.edit()
            .putString(KEY_DEVICE_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(KEY_DEVICE_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
        return value
    }

    @Synchronized
    fun read(): String? {
        val ciphertext = preferences.getString(KEY_CIPHERTEXT, null) ?: return null
        val iv = preferences.getString(KEY_IV, null) ?: return clearAndReturnNull()
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(GCM_TAG_BITS, Base64.decode(iv, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(ciphertext, Base64.NO_WRAP)), Charsets.UTF_8)
                .takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            clearAndReturnNull()
        }
    }

    @Synchronized
    fun scopeIdentity(): String? = preferences.getString(KEY_SCOPE, null) ?: read()?.let { stableHash(it) }

    @Synchronized
    fun getOrCreateIdempotencyKey(namespace: String, fingerprint: String): String {
        val storageKey = "request_${stableHash(namespace)}"
        val fingerprintHash = stableHash(fingerprint)
        val current = idempotencyPreferences.getString(storageKey, null)
        val parts = current?.split("|", limit = 2)
        if (parts?.size == 2 && parts[0] == fingerprintHash) return parts[1]
        val key = UUID.randomUUID().toString()
        idempotencyPreferences.edit().putString(storageKey, "$fingerprintHash|$key").apply()
        return key
    }

    @Synchronized
    fun clearIdempotencyKey(namespace: String, fingerprint: String) {
        val storageKey = "request_${stableHash(namespace)}"
        val fingerprintHash = stableHash(fingerprint)
        val current = idempotencyPreferences.getString(storageKey, null)
        if (current?.substringBefore("|") == fingerprintHash) {
            idempotencyPreferences.edit().remove(storageKey).apply()
        }
    }


    private fun stableHash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.trim().lowercase().toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    @Synchronized
    fun clear() {
        preferences.edit()
            .remove(KEY_CIPHERTEXT)
            .remove(KEY_IV)
            .remove(KEY_SCOPE)
            .apply()
    }

    private fun clearAndReturnNull(): String? {
        clear()
        return null
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val KEY_ALIAS = "dimension-tech-session-key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val KEY_CIPHERTEXT = "token_ciphertext"
        const val KEY_IV = "token_iv"
        const val KEY_SCOPE = "account_scope_hash"
        const val KEY_DEVICE_CIPHERTEXT = "device_fingerprint_ciphertext"
        const val KEY_DEVICE_IV = "device_fingerprint_iv"
    }
}
