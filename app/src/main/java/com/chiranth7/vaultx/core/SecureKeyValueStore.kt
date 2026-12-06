package com.chiranth7.vaultx.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface KeyValueStore {
    fun getItem(key: String): String?
    fun setItem(key: String, value: String)
    fun setItemCommitted(key: String, value: String) = setItem(key, value)
    fun deleteItem(key: String)
    fun deleteItemCommitted(key: String) = deleteItem(key)
    fun hasStoredItem(key: String): Boolean = getItem(key) != null
    fun clearVaultAuthItems()
}

/**
 * Drop-in 100% compatible replacement for `expo-secure-store` on Android.
 * Reads and writes SharedPreferences("SecureStore") with key format `key_v1-<key>`
 * (falling back to `<key>`), and AndroidKeyStore aliases
 * `AES/GCM/NoPadding:key_v1:keystoreUnauthenticated` / `keystoreAuthenticated`.
 */
class SecureKeyValueStore(private val context: Context) : KeyValueStore {
    private val keyStoreLock = Any()
    private val prefs: SharedPreferences by lazy {
        context.applicationContext.getSharedPreferences(SHARED_PREFERENCES_NAME, Context.MODE_PRIVATE)
    }

    private fun loadKeyStore(): KeyStore =
        KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }

    private fun keychainAwareKey(key: String, keychainService: String = DEFAULT_KEYSTORE_ALIAS): String =
        "$keychainService-$key"

    private fun unauthenticatedAlias(keychainService: String = DEFAULT_KEYSTORE_ALIAS): String =
        "$AES_CIPHER:$keychainService:$UNAUTHENTICATED_KEYSTORE_SUFFIX"

    private fun authenticatedAlias(keychainService: String = DEFAULT_KEYSTORE_ALIAS): String =
        "$AES_CIPHER:$keychainService:$AUTHENTICATED_KEYSTORE_SUFFIX"

    private fun legacyAlias(keychainService: String = DEFAULT_KEYSTORE_ALIAS): String =
        "$AES_CIPHER:$keychainService"

    private fun getOrCreateSecretKey(
        keyStore: KeyStore,
        alias: String,
        requireAuthentication: Boolean
    ): SecretKey = synchronized(keyStoreLock) {
        keyStore.load(null)
        if (keyStore.containsAlias(alias)) {
            val entry = keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry
            if (entry != null) return@synchronized entry.secretKey
        }
        val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        val builder = KeyGenParameterSpec.Builder(alias, purposes)
            .setKeySize(AES_KEY_SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(requireAuthentication)
        if (requireAuthentication && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(builder.build())
        generator.generateKey()
    }

    private fun resolveSecretKey(
        keyStore: KeyStore,
        keychainService: String,
        requireAuthentication: Boolean,
        usesKeystoreSuffix: Boolean
    ): SecretKey? {
        val alias = if (usesKeystoreSuffix) {
            if (requireAuthentication) authenticatedAlias(keychainService) else unauthenticatedAlias(keychainService)
        } else {
            legacyAlias(keychainService)
        }
        if (!keyStore.containsAlias(alias)) return null
        return (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    override fun getItem(key: String): String? {
        val prefKey = keychainAwareKey(key)
        val raw = prefs.getString(prefKey, null) ?: prefs.getString(key, null) ?: return null
        return try {
            val item = JSONObject(raw)
            val scheme = item.optString(SCHEME_PROPERTY, AES_SCHEME_NAME)
            if (scheme != AES_SCHEME_NAME) return null
            val requireAuth = item.optBoolean(REQUIRE_AUTH_PROPERTY, false)
            if (requireAuth) return null // Authenticated items must be decrypted via BiometricPrompt.CryptoObject
            val usesSuffix = item.optBoolean(USES_KEYSTORE_SUFFIX_PROPERTY, false)
            val keychainService = item.optString(KEYSTORE_ALIAS_PROPERTY, DEFAULT_KEYSTORE_ALIAS)
                .ifEmpty { DEFAULT_KEYSTORE_ALIAS }
            val keyStore = loadKeyStore()
            val secretKey = resolveSecretKey(keyStore, keychainService, requireAuthentication = false, usesKeystoreSuffix = usesSuffix)
                ?: return null
            val ct = Base64.decode(item.getString(CIPHERTEXT_PROPERTY), Base64.DEFAULT)
            val iv = Base64.decode(item.getString(IV_PROPERTY), Base64.DEFAULT)
            val tLen = item.getInt(TLEN_PROPERTY)
            if (tLen < MIN_GCM_TAG_BITS) return null
            val cipher = Cipher.getInstance(AES_CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(tLen, iv))
            String(cipher.doFinal(ct), StandardCharsets.UTF_8)
        } catch (_: KeyPermanentlyInvalidatedException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun defaultPrefs(): SharedPreferences =
        context.applicationContext.getSharedPreferences(
            "${context.packageName}_preferences",
            Context.MODE_PRIVATE
        )

    override fun hasStoredItem(key: String): Boolean {
        val prefKey = keychainAwareKey(key)
        return prefs.contains(prefKey) || prefs.contains(key) || defaultPrefs().contains(key)
    }

    override fun setItem(key: String, value: String) {
        writeEncryptedItem(key, value, commit = false)
    }

    override fun setItemCommitted(key: String, value: String) {
        writeEncryptedItem(key, value, commit = true)
    }

    private fun writeEncryptedItem(key: String, value: String, commit: Boolean) {
        val prefKey = keychainAwareKey(key)
        val keyStore = loadKeyStore()
        val alias = unauthenticatedAlias()
        val secretKey = getOrCreateSecretKey(keyStore, alias, requireAuthentication = false)
        val cipher = Cipher.getInstance(AES_CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val gcmSpec = cipher.parameters.getParameterSpec(GCMParameterSpec::class.java)
        val ctBytes = cipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))

        val obj = JSONObject()
            .put(CIPHERTEXT_PROPERTY, Base64.encodeToString(ctBytes, Base64.NO_WRAP))
            .put(IV_PROPERTY, Base64.encodeToString(gcmSpec.iv, Base64.NO_WRAP))
            .put(TLEN_PROPERTY, gcmSpec.tLen)
            .put(SCHEME_PROPERTY, AES_SCHEME_NAME)
            .put(USES_KEYSTORE_SUFFIX_PROPERTY, true)
            .put(KEYSTORE_ALIAS_PROPERTY, DEFAULT_KEYSTORE_ALIAS)
            .put(REQUIRE_AUTH_PROPERTY, false)

        val editor = prefs.edit().putString(prefKey, obj.toString())
        if (prefs.contains(key)) {
            editor.remove(key)
        }
        if (commit) {
            check(editor.commit()) { "Failed to persist secure item '$key'" }
        } else {
            editor.apply()
        }
    }

    override fun deleteItem(key: String) {
        removeStoredItem(key, commit = false)
    }

    override fun deleteItemCommitted(key: String) {
        removeStoredItem(key, commit = true)
    }

    private fun removeStoredItem(key: String, commit: Boolean) {
        val prefKey = keychainAwareKey(key)
        val editor = prefs.edit().remove(prefKey).remove(key)
        if (commit) {
            check(editor.commit()) { "Failed to delete secure item '$key'" }
        } else {
            editor.apply()
        }
        val defaultPrefs = defaultPrefs()
        if (defaultPrefs.contains(key)) {
            val defaultEditor = defaultPrefs.edit().remove(key)
            if (commit) {
                check(defaultEditor.commit()) { "Failed to delete legacy item '$key'" }
            } else {
                defaultEditor.apply()
            }
        }
    }

    override fun clearVaultAuthItems() {
        listOf(
            AuthEngine.KEY_META,
            AuthEngine.KEY_WRAP_PASSWORD,
            AuthEngine.KEY_WRAP_PIN,
            AuthEngine.KEY_WRAP_RECOVERY,
            AuthEngine.KEY_BIO_KEY,
            AuthEngine.KEY_BIO_ENABLED,
            AuthEngine.KEY_LOCKOUT,
            AuthEngine.KEY_LOCK_ON_BACKGROUND,
            AuthEngine.KEY_SELECT_WORKSPACE_ON_LOGIN
        ).forEach { deleteItemCommitted(it) }
        synchronized(keyStoreLock) {
            runCatching {
                val keyStore = loadKeyStore()
                listOf(unauthenticatedAlias(), authenticatedAlias(), legacyAlias()).forEach { alias ->
                    runCatching {
                        if (keyStore.containsAlias(alias)) {
                            keyStore.deleteEntry(alias)
                        }
                    }
                }
            }
        }
    }

    /**
     * Prepares an ENCRYPT cipher backed by `key_v1:keystoreAuthenticated` for BiometricPrompt.
     * Deletes and regenerates any invalidated keystore entry before returning.
     */
    fun prepareBiometricEncryptCipher(): Cipher = synchronized(keyStoreLock) {
        val keyStore = loadKeyStore()
        val alias = authenticatedAlias()
        fun buildCipher(): Cipher {
            val secretKey = getOrCreateSecretKey(keyStore, alias, requireAuthentication = true)
            return Cipher.getInstance(AES_CIPHER).apply {
                init(Cipher.ENCRYPT_MODE, secretKey)
            }
        }
        return@synchronized try {
            buildCipher()
        } catch (_: KeyPermanentlyInvalidatedException) {
            runCatching { keyStore.deleteEntry(alias) }
            buildCipher()
        }
    }

    fun finishBiometricEncrypt(key: String, value: String, unlockedCipher: Cipher) {
        val prefKey = keychainAwareKey(key)
        val gcmSpec = unlockedCipher.parameters.getParameterSpec(GCMParameterSpec::class.java)
        val ctBytes = unlockedCipher.doFinal(value.toByteArray(StandardCharsets.UTF_8))

        val obj = JSONObject()
            .put(CIPHERTEXT_PROPERTY, Base64.encodeToString(ctBytes, Base64.NO_WRAP))
            .put(IV_PROPERTY, Base64.encodeToString(gcmSpec.iv, Base64.NO_WRAP))
            .put(TLEN_PROPERTY, gcmSpec.tLen)
            .put(SCHEME_PROPERTY, AES_SCHEME_NAME)
            .put(USES_KEYSTORE_SUFFIX_PROPERTY, true)
            .put(KEYSTORE_ALIAS_PROPERTY, DEFAULT_KEYSTORE_ALIAS)
            .put(REQUIRE_AUTH_PROPERTY, true)

        prefs.edit(commit = true) {
            putString(prefKey, obj.toString())
            if (prefs.contains(key)) {
                remove(key)
            }
        }
    }

    sealed interface BiometricCipherResult {
        data class Ready(val cipher: Cipher, val ciphertextBytes: ByteArray) : BiometricCipherResult
        data object PermanentlyInvalidated : BiometricCipherResult
        data object LegacyUnauthenticated : BiometricCipherResult
        data object NotConfigured : BiometricCipherResult
        data object Unavailable : BiometricCipherResult
    }

    fun inspectAndPrepareBiometricDecryptCipher(
        key: String = AuthEngine.KEY_BIO_KEY
    ): BiometricCipherResult {
        val prefKey = keychainAwareKey(key)
        val raw = prefs.getString(prefKey, null) ?: prefs.getString(key, null)
            ?: return BiometricCipherResult.NotConfigured
        val parsedJson = try {
            JSONObject(raw)
        } catch (_: Exception) {
            return BiometricCipherResult.Unavailable
        }
        val item = parseAuthenticatedBiometricEntry(raw)
            ?: return if (parsedJson.has(CIPHERTEXT_PROPERTY)) {
                BiometricCipherResult.LegacyUnauthenticated
            } else {
                BiometricCipherResult.Unavailable
            }

        val usesSuffix = item.optBoolean(USES_KEYSTORE_SUFFIX_PROPERTY, false)
        val requireAuth = item.optBoolean(REQUIRE_AUTH_PROPERTY, false)
        val keychainService = item.optString(KEYSTORE_ALIAS_PROPERTY, DEFAULT_KEYSTORE_ALIAS)
            .ifEmpty { DEFAULT_KEYSTORE_ALIAS }

        return try {
            val keyStore = loadKeyStore()
            val secretKey = resolveSecretKey(keyStore, keychainService, requireAuth, usesSuffix)
                ?: return BiometricCipherResult.PermanentlyInvalidated
            val ct = Base64.decode(item.getString(CIPHERTEXT_PROPERTY), Base64.DEFAULT)
            val iv = Base64.decode(item.getString(IV_PROPERTY), Base64.DEFAULT)
            val tLen = item.getInt(TLEN_PROPERTY)
            if (tLen < MIN_GCM_TAG_BITS) return BiometricCipherResult.Unavailable

            val cipher = Cipher.getInstance(AES_CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(tLen, iv))
            BiometricCipherResult.Ready(cipher, ct)
        } catch (_: KeyPermanentlyInvalidatedException) {
            runCatching {
                val ks = loadKeyStore()
                val alias = authenticatedAlias(keychainService)
                if (ks.containsAlias(alias)) ks.deleteEntry(alias)
            }
            BiometricCipherResult.PermanentlyInvalidated
        } catch (_: Exception) {
            BiometricCipherResult.Unavailable
        }
    }

    /**
     * Prepares a DECRYPT cipher for a `requireAuthentication: true` SecureStore entry (`vault_key_bio_v1`)
     * so BiometricPrompt can unlock the exact hardware KeyStore key written by v1.4.5/v1.4.6.
     */
    fun prepareBiometricDecryptCipher(key: String): Pair<Cipher, ByteArray>? =
        (inspectAndPrepareBiometricDecryptCipher(key) as? BiometricCipherResult.Ready)
            ?.let { it.cipher to it.ciphertextBytes }

    fun hasBiometricKeyEntry(key: String = AuthEngine.KEY_BIO_KEY): Boolean {
        val prefKey = keychainAwareKey(key)
        return prefs.contains(prefKey) || prefs.contains(key)
    }

    fun finishBiometricDecrypt(ciphertextBytes: ByteArray, unlockedCipher: Cipher): String =
        String(unlockedCipher.doFinal(ciphertextBytes), StandardCharsets.UTF_8)

    companion object {
        private const val SHARED_PREFERENCES_NAME = "SecureStore"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val AES_CIPHER = "AES/GCM/NoPadding"
        private const val AES_SCHEME_NAME = "aes"
        private const val AES_KEY_SIZE_BITS = 256
        private const val DEFAULT_KEYSTORE_ALIAS = "key_v1"
        private const val AUTHENTICATED_KEYSTORE_SUFFIX = "keystoreAuthenticated"
        private const val UNAUTHENTICATED_KEYSTORE_SUFFIX = "keystoreUnauthenticated"
        private const val SCHEME_PROPERTY = "scheme"
        private const val KEYSTORE_ALIAS_PROPERTY = "keystoreAlias"
        private const val USES_KEYSTORE_SUFFIX_PROPERTY = "usesKeystoreSuffix"
        private const val REQUIRE_AUTH_PROPERTY = "requireAuthentication"
        private const val CIPHERTEXT_PROPERTY = "ct"
        private const val IV_PROPERTY = "iv"
        private const val TLEN_PROPERTY = "tlen"
        private const val MIN_GCM_TAG_BITS = 96

        internal fun parseAuthenticatedBiometricEntry(raw: String): JSONObject? = try {
            JSONObject(raw).takeIf {
                it.optBoolean(REQUIRE_AUTH_PROPERTY, false) &&
                    it.optBoolean(USES_KEYSTORE_SUFFIX_PROPERTY, false)
            }
        } catch (_: Exception) {
            null
        }
    }
}
