package com.example.viewmodel

import org.junit.Assert.*
import org.junit.Test

class PixabayKeyTransferTest {
    @Test fun encryptedFileCanRecoverWithPasswordWithoutDeviceKey() {
        val token = "synthetic-pixabay-token"
        val password = "test-password"
        val file = PixabayKeyTransfer.encrypt(token, password)
        assertFalse(file.toString(Charsets.UTF_8).contains(token))
        assertFalse(file.contentEquals(PixabayKeyTransfer.encrypt(token, password)))
        assertEquals(token, PixabayKeyTransfer.decrypt(file, password))
        assertTrue(runCatching { PixabayKeyTransfer.decrypt(file, "wrong-password") }.isFailure)
        file[file.lastIndex] = (file.last().toInt() xor 1).toByte()
        assertTrue(runCatching { PixabayKeyTransfer.decrypt(file, password) }.isFailure)
        assertTrue(runCatching { PixabayKeyTransfer.decrypt(token.toByteArray(), password) }.isFailure)
    }
}
