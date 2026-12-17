package com.example.viewmodel

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Single-key, user-owned recovery file; independent of the Android Keystore and the diary. */
internal object PixabayKeyTransfer {
    const val MAX_FILE = ApiKeyTransfer.MAX_FILE
    private val format = ApiKeyTransfer("Pixabay", 88)
    fun encrypt(key: String, password: String): ByteArray = format.encrypt(key, password)
    fun decrypt(file: ByteArray, password: String): String = format.decrypt(file, password)
}

internal object GeminiKeyTransfer {
    private val format = ApiKeyTransfer("Gemini", 71)
    fun encrypt(key: String, password: String): ByteArray = format.encrypt(key, password)
    fun decrypt(file: ByteArray, password: String): String = format.decrypt(file, password)
}

internal object HuggingFaceKeyTransfer {
    private val format = ApiKeyTransfer("Hugging Face", 72)
    fun encrypt(token: String, password: String): ByteArray = format.encrypt(token, password)
    fun decrypt(file: ByteArray, password: String): String = format.decrypt(file, password)
}

internal class ApiKeyTransfer(private val provider: String, marker: Byte) {
    private val header = byteArrayOf(70, 77, 80, marker, 1)
    companion object {
        private const val SALT = 16
        private const val NONCE = 12
        private const val TAG = 16
        private const val PREFIX = 5 + SALT + NONCE
        const val MAX_FILE = PREFIX + TAG + 1024
    }
    private val random = SecureRandom()

    fun encrypt(key: String, password: String): ByteArray {
        require(password.length in 10..256) { "Ustaw hasło od 10 do 256 znaków." }
        val plain = key.trim().toByteArray(Charsets.UTF_8)
        require(plain.size in 1..1024) { "Najpierw zapisz klucz $provider." }
        try {
            val salt = ByteArray(SALT).also(random::nextBytes)
            val nonce = ByteArray(NONCE).also(random::nextBytes)
            val prefix = header + salt + nonce
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, derive(password, salt), GCMParameterSpec(TAG * 8, nonce))
            cipher.updateAAD(prefix)
            return prefix + cipher.doFinal(plain)
        } finally {
            plain.fill(0)
        }
    }

    fun decrypt(file: ByteArray, password: String): String {
        require(file.size in (PREFIX + TAG + 1)..MAX_FILE && file.copyOfRange(0, header.size).contentEquals(header)) {
            "To nie jest poprawny plik odzyskiwania klucza $provider."
        }
        require(password.length in 10..256) { "Podaj hasło pliku odzyskiwania." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val salt = file.copyOfRange(header.size, header.size + SALT)
        val nonce = file.copyOfRange(header.size + SALT, PREFIX)
        cipher.init(Cipher.DECRYPT_MODE, derive(password, salt), GCMParameterSpec(TAG * 8, nonce))
        cipher.updateAAD(file, 0, PREFIX)
        val plain = try { cipher.doFinal(file, PREFIX, file.size - PREFIX) }
            catch (_: javax.crypto.AEADBadTagException) { error("Nieprawidłowe hasło lub uszkodzony plik.") }
        return try {
            val key = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(plain)).toString()
            require(key.isNotBlank() && key.none { it.isISOControl() }) { "Plik nie zawiera poprawnego klucza." }
            key
        } finally { plain.fill(0) }
    }

    private fun derive(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, 310_000, 256)
        val bytes = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
            finally { spec.clearPassword() }
        return try { SecretKeySpec(bytes, "AES") } finally { bytes.fill(0) }
    }
}
