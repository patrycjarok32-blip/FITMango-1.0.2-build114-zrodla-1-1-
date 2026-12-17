package com.example.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HuggingFaceKeyTransferTest {
    @Test
    fun restoresOnlyHuggingFaceIntoNewStorageWithoutAnOldKeystoreKey() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val password = "synthetic-password-only"
        val hf = "synthetic-hf-token"
        val pixabay = "synthetic-pixabay-token"
        val old = RecipePhotoSettings(context) { SecretKeySpec(ByteArray(32) { 1 }, "AES") }
        old.prefs.edit().clear().commit()
        try {
            old.saveToken("hf", hf)
            val file = HuggingFaceKeyTransfer.encrypt(old.token("hf"), password)
            assertFalse(file.toString(Charsets.UTF_8).contains(hf))
            old.prefs.edit().clear().commit()
            val fresh = RecipePhotoSettings(context) { SecretKeySpec(ByteArray(32) { 2 }, "AES") }
            fresh.saveToken("pixabay", pixabay)
            fresh.enabled = false
            assertTrue(runCatching { fresh.saveToken("hf", HuggingFaceKeyTransfer.decrypt(file, "other-test-password")) }.isFailure)
            assertEquals("", fresh.token("hf"))
            fresh.saveToken("hf", HuggingFaceKeyTransfer.decrypt(file, password))
            assertEquals(hf, fresh.token("hf"))
            assertEquals(pixabay, fresh.token("pixabay"))
            assertFalse(fresh.enabled)
            assertTrue(runCatching { PixabayKeyTransfer.decrypt(file, password) }.isFailure)
            assertTrue(runCatching { GeminiKeyTransfer.decrypt(file, password) }.isFailure)
        } finally {
            old.prefs.edit().clear().commit()
        }
    }
}
