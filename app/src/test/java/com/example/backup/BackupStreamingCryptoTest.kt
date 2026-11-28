package com.example.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Test
import org.junit.Assert.*

class BackupStreamingCryptoTest {
    private val key = ByteArray(32) { it.toByte() }
    private val nonce = ByteArray(12) { (it + 1).toByte() }
    private fun encrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        return cipher.doFinal(data)
    }
    @Test fun legacyLargeArchive() {
        val data = ByteArray(60 * 1024 * 1024) { (it % 251).toByte() }
        val output = ByteArrayOutputStream()
        BackupService.decryptLegacyStream(ByteArrayInputStream(encrypt(data)), output, key.copyOf(), nonce)
        assertArrayEquals(data, output.toByteArray())
    }
    @Test(expected = IllegalArgumentException::class)
    fun corruptedTagRejected() {
        val encrypted = encrypt(ByteArray(100000))
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 1).toByte()
        BackupService.decryptLegacyStream(ByteArrayInputStream(encrypted), ByteArrayOutputStream(), key.copyOf(), nonce)
    }
    @Test(expected = IllegalArgumentException::class)
    fun wrongKeyRejected() {
        BackupService.decryptLegacyStream(ByteArrayInputStream(encrypt(ByteArray(100))), ByteArrayOutputStream(), ByteArray(32), nonce)
    }
}
