package com.example.ai

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecureKeyStorage {
    private const val ANDROID_KEY_STORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "MangoFitGeminiKeyAlias"
    private const val PREFS_NAME = "MangoFitSecurePrefs"

    private val _revision = MutableStateFlow(0L)
    val revision = _revision.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    // Isolated test-only hook
    private var testStoredKey: String? = null
    private var isTestingMode = false

    fun setTestingMode(enabled: Boolean) {
        isTestingMode = enabled
        if (!enabled) {
            testStoredKey = null
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun localOnly(): Boolean = appContext?.getSharedPreferences("FITMangoCostControl", Context.MODE_PRIVATE)?.getBoolean("localOnly", true) ?: true
    fun setLocalOnly(enabled: Boolean) {
        appContext?.getSharedPreferences("FITMangoCostControl", Context.MODE_PRIVATE)?.edit()?.putBoolean("localOnly", enabled)?.apply()
    }

    private fun getSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE)
        keyStore.load(null)
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            val keyGenerator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES,
                ANDROID_KEY_STORE
            )
            keyGenerator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            keyGenerator.generateKey()
        }
        return keyStore.getKey(KEY_ALIAS, null) as SecretKey
    }

    private fun preferences(context: Context) =
        GeminiKeyPreferences(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE), ::getSecretKey)

    // One ordered operation for the ciphertext and nonce, including saves during backup restore.
    @Synchronized
    fun saveKey(key: String) {
        val value = key.trim()
        if (isTestingMode) {
            testStoredKey = value.takeIf { it.isNotEmpty() }
        } else if (value.isEmpty()) {
            deleteKey()
            return
        } else {
            val context = checkNotNull(appContext) { "SecureKeyStorage is not initialized" }
            preferences(context).save(value)
        }
        _revision.value++
    }

    @Synchronized
    fun getKey(): String? = if (isTestingMode) testStoredKey else appContext?.let { preferences(it).read() }

    @Synchronized
    fun deleteKey() {
        if (isTestingMode) {
            testStoredKey = null
        } else {
            val context = checkNotNull(appContext) { "SecureKeyStorage is not initialized" }
            preferences(context).delete()
        }
        _revision.value++
    }

    fun hasKey(): Boolean = !getKey().isNullOrBlank()
}

/** Same preference file, encryption and Keystore alias as earlier releases. */
internal class GeminiKeyPreferences(
    private val prefs: SharedPreferences,
    private val secretKey: () -> SecretKey,
) {
    fun save(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
        check(prefs.edit().putString(ENCRYPTED_KEY_PREF, encrypted).putString(IV_PREF, iv).commit()) {
            "Could not persist the encrypted Gemini key"
        }
    }

    fun read(): String? = try {
        val fields = prefs.all
        val encrypted = fields[ENCRYPTED_KEY_PREF] as? String
        val iv = fields[IV_PREF] as? String
        if (encrypted == null || iv == null) null else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.DEFAULT)))
            cipher.doFinal(Base64.decode(encrypted, Base64.DEFAULT)).toString(Charsets.UTF_8)
        }
    } catch (_: Exception) {
        null
    }

    fun delete() {
        check(prefs.edit().remove(ENCRYPTED_KEY_PREF).remove(IV_PREF).commit()) {
            "Could not delete the encrypted Gemini key"
        }
    }

    private companion object {
        const val ENCRYPTED_KEY_PREF = "encrypted_gemini_api_key"
        const val IV_PREF = "gemini_api_key_iv"
    }
}
