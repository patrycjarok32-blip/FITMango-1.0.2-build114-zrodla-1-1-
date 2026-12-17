package com.example.viewmodel

import com.example.ai.SecureKeyStorage
import org.junit.Assert.*
import org.junit.Test

class GeminiKeyTransferTest {
    @Test
    fun restoresOnlyTheGeminiKeyAfterFreshInstall() {
        val password = "testowe-haslo-098"
        val key = "synthetic-gemini-for-test-only"
        SecureKeyStorage.setTestingMode(true)
        try {
            SecureKeyStorage.saveKey(key)
            val file = GeminiKeyTransfer.encrypt(SecureKeyStorage.getKey().orEmpty(), password)
            assertFalse(file.toString(Charsets.UTF_8).contains(key))
            SecureKeyStorage.deleteKey()
            assertNull(SecureKeyStorage.getKey())
            assertTrue(runCatching { SecureKeyStorage.saveKey(GeminiKeyTransfer.decrypt(file, "inne-dobre-haslo")) }.isFailure)
            assertNull(SecureKeyStorage.getKey())
            SecureKeyStorage.saveKey(GeminiKeyTransfer.decrypt(file, password))
            assertEquals(key, SecureKeyStorage.getKey())
        } finally {
            SecureKeyStorage.setTestingMode(false)
        }
    }

    @Test
    fun doesNotAcceptPixabayFilesOrDamagedGeminiFiles() {
        val password = "testowe-haslo-098"
        val gemini = GeminiKeyTransfer.encrypt("synthetic-gemini", password)
        assertTrue(runCatching { PixabayKeyTransfer.decrypt(gemini, password) }.isFailure)
        val pixabay = PixabayKeyTransfer.encrypt("synthetic-pixabay", password)
        assertTrue(runCatching { GeminiKeyTransfer.decrypt(pixabay, password) }.isFailure)
        gemini[gemini.lastIndex] = (gemini.last().toInt() xor 1).toByte()
        assertTrue(runCatching { GeminiKeyTransfer.decrypt(gemini, password) }.isFailure)
    }
}
