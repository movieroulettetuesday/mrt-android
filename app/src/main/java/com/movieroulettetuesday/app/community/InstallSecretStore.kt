package com.movieroulettetuesday.app.community

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.movieroulettetuesday.app.data.KeyValueStore
import com.movieroulettetuesday.app.data.PrefsKeyValueStore
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts/decrypts the per-install community secret before writing it to private SharedPreferences. */
interface SecretCipher {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(blob: ByteArray): ByteArray
}

/**
 * AES-256/GCM cipher storing `12-byte IV || ciphertext || 16-byte tag`.
 * Production passes an Android Keystore key provider; unit tests can pass an in-memory [SecretKey].
 */
class AesGcmSecretCipher(
    private val keyProvider: () -> SecretKey,
    private val random: SecureRandom = SecureRandom(),
) : SecretCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // Android Keystore requires Keystore-generated IVs when randomizedEncryptionRequired is true (default).
        // When using a non-Keystore key in JVM tests, Cipher.init(ENCRYPT_MODE, key) also generates a fresh 12-byte IV.
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider(), random)
        val iv = cipher.iv
        require(iv != null && iv.size == IV_BYTES) { "Unexpected GCM IV size: ${iv?.size}" }
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(IV_BYTES + ciphertext.size).also { out ->
            System.arraycopy(iv, 0, out, 0, IV_BYTES)
            System.arraycopy(ciphertext, 0, out, IV_BYTES, ciphertext.size)
        }
    }

    override fun decrypt(blob: ByteArray): ByteArray {
        require(blob.size > IV_BYTES + TAG_BYTES) { "Encrypted blob too short" }
        val iv = blob.copyOfRange(0, IV_BYTES)
        val ciphertext = blob.copyOfRange(IV_BYTES, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val TAG_BYTES = TAG_BITS / 8
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "mrt_install_secret_aes_key"

        fun androidKeyStoreKey(alias: String = KEY_ALIAS): SecretKey {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            (ks.getKey(alias, null) as? SecretKey)?.let { return it }
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            gen.init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            return gen.generateKey()
        }
    }
}

/**
 * Generates and stores the 32-byte per-install community secret (64 lowercase hex chars), encrypted
 * with Keystore-wrapped AES/GCM in `mrt_install_secret.xml` (excluded from Android Auto Backup
 * and device transfer via backup_rules.xml and data_extraction_rules.xml).
 */
class InstallSecretStore(
    private val storage: KeyValueStore,
    private val cipher: SecretCipher,
    private val random: SecureRandom = SecureRandom(),
) {
    @Volatile
    private var cachedSecret: String? = null

    @Synchronized
    fun hasSecret(): Boolean = cachedSecret != null || storage.getString(KEY_SECRET_BLOB) != null

    /** Returns the existing 64-char lowercase hex secret, or creates and encrypts a new 32-byte one. */
    @Synchronized
    fun getOrCreate(): String {
        cachedSecret?.let { return it }
        val existing = storage.getString(KEY_SECRET_BLOB)?.let { encoded ->
            runCatching {
                val decoded = Base64.getDecoder().decode(encoded)
                val plain = cipher.decrypt(decoded).toString(Charsets.UTF_8)
                plain.takeIf { isValidHexSecret(it) }
            }.getOrNull()
        }
        if (existing != null) {
            cachedSecret = existing
            return existing
        }
        return generateAndStore()
    }

    /** Lowercase SHA-256 hex of the current install secret, sent to `POST /v1/register`. */
    fun installHash(): String = Sha256.hex(getOrCreate())

    @Synchronized
    fun isRegistered(): Boolean = storage.getBoolean(KEY_REGISTERED, false)

    @Synchronized
    fun markRegistered() {
        storage.putBoolean(KEY_REGISTERED, true)
    }

    @Synchronized
    fun clearRegistered() {
        storage.putBoolean(KEY_REGISTERED, false)
    }

    /** Wipes the local install secret and registration flag (called after `DELETE /v1/me`). */
    @Synchronized
    fun clear() {
        cachedSecret = null
        storage.putString(KEY_SECRET_BLOB, null)
        storage.putString(KEY_REGISTERED, null)
    }

    /** Rotates to a brand-new 32-byte secret and marks it unregistered. */
    @Synchronized
    fun rotate(): String {
        clear()
        return generateAndStore()
    }

    private fun generateAndStore(): String {
        val bytes = ByteArray(SECRET_BYTES).also { random.nextBytes(it) }
        val hex = bytes.joinToString("") { "%02x".format(it) }
        val encrypted = cipher.encrypt(hex.toByteArray(Charsets.UTF_8))
        storage.putString(KEY_SECRET_BLOB, Base64.getEncoder().encodeToString(encrypted))
        storage.putBoolean(KEY_REGISTERED, false)
        cachedSecret = hex
        return hex
    }

    companion object {
        /** Dedicated SharedPreferences name excluded in backup_rules.xml and data_extraction_rules.xml. */
        const val PREFS_NAME = "mrt_install_secret"
        const val SECRET_BYTES = 32
        const val SECRET_HEX_LENGTH = 64
        const val KEY_SECRET_BLOB = "community.installSecret.v1"
        const val KEY_REGISTERED = "community.installRegistered.v1"

        private val HEX_64 = Regex("^[0-9a-f]{64}$")

        fun isValidHexSecret(value: String): Boolean = HEX_64.matches(value)

        fun create(context: Context): InstallSecretStore {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cipher = AesGcmSecretCipher(keyProvider = { AesGcmSecretCipher.androidKeyStoreKey() })
            return InstallSecretStore(PrefsKeyValueStore(prefs), cipher)
        }
    }
}
