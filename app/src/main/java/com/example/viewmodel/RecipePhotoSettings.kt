package com.example.viewmodel

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Credentials use Android Keystore locally and travel only in a password-encrypted manual backup. */
class RecipePhotoSettings internal constructor(context: Context, private val secretKey: () -> SecretKey) {
    constructor(context: Context) : this(context, { Companion.photoKey() })
    val prefs = context.applicationContext.getSharedPreferences("RecipePhotoSettings", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(value) { prefs.edit().putBoolean("enabled", value).apply() }
    fun blocked(provider: String) = prefs.getLong("blocked_$provider", 0) > System.currentTimeMillis()
    fun block(provider: String, millis: Long) {
        prefs.edit().putLong("blocked_$provider", System.currentTimeMillis() + millis).commit()
    }
    fun status(message: String) { prefs.edit().putString("status", message).apply() }
    fun token(provider: String): String = synchronized(tokenLock) {
        try {
            val fields = prefs.all
            val bytes = fields["token_$provider"] as? String
            val iv = fields["iv_$provider"] as? String
            if (bytes == null || iv == null) "" else {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
                String(cipher.doFinal(Base64.decode(bytes, Base64.NO_WRAP)), Charsets.UTF_8)
            }
        } catch (_: Exception) { "" }
    }

    fun saveToken(provider: String, value: String) = writeTokens(mapOf(provider to value))

    /** Old and automatic backups don't contain secrets. An omitted token is not a deletion. */
    internal fun restoreTokens(pixabay: String, hf: String) =
        writeTokens(mapOf("pixabay" to pixabay, "hf" to hf).filterValues { it.isNotBlank() })

    private fun writeTokens(tokens: Map<String, String>) = synchronized(tokenLock) {
        if (tokens.isEmpty()) return@synchronized
        val editor = prefs.edit()
        for ((provider, raw) in tokens) {
            val value = raw.trim()
            editor.remove("blocked_$provider")
            if (value.isEmpty()) editor.remove("token_$provider").remove("iv_$provider")
            else {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, secretKey())
                editor.putString("token_$provider", Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP))
                    .putString("iv_$provider", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            }
        }
        val previous = prefs.all
        if (!editor.commit()) {
            // SharedPreferences can publish its in-memory changes even when the disk write fails.
            val rollback = prefs.edit()
            for (provider in tokens.keys) {
                for (field in listOf("token_$provider", "iv_$provider", "blocked_$provider")) {
                    when (val old = previous[field]) {
                        is String -> rollback.putString(field, old)
                        is Long -> rollback.putLong(field, old)
                        else -> rollback.remove(field)
                    }
                }
            }
            rollback.commit()
            error("Nie udało się bezpiecznie zapisać klucza zdjęć.")
        }
    }

    companion object {
        private val tokenLock = Any()
        private fun photoKey(): SecretKey {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getKey("FITMangoPhotoTokens", null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder("FITMangoPhotoTokens", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            }.generateKey()
        }
    }
}
