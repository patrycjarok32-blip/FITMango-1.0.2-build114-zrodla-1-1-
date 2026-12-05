package com.example.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import javax.crypto.KeyGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeminiKeyPreferencesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "GeminiKeyPreferencesTest"
    // The real app supplies a non-exportable Android Keystore key. Use JCA here so
    // the same AES-GCM and SharedPreferences implementation is exercised in the JVM.
    private val key = KeyGenerator.getInstance("AES").apply { init(128) }.generateKey()

    private fun open() = GeminiKeyPreferences(context.getSharedPreferences(name, Context.MODE_PRIVATE)) { key }

    @Test
    fun encryptedKeySurvivesReopeningAndCanBeChangedAndDeleted() {
        val initial = "synthetic-gemini-test-credential"
        val replacement = "synthetic-replacement-credential"
        open().delete()
        open().save(initial)
        val file = context.filesDir.parentFile!!.resolve("shared_prefs/$name.xml")
        val stored = file.readText()
        assertFalse(stored.contains(initial))
        assertEquals(initial, open().read())

        open().save(replacement)
        assertEquals(replacement, open().read())
        assertFalse(file.readText().contains(replacement))

        open().delete()
        assertNull(open().read())
    }

    @Test
    fun invalidCiphertextIsNotTreatedAsASavedKey() {
        open().save("synthetic-key")
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        check(prefs.edit().putString("encrypted_gemini_api_key", "AAAAAAAAAAAAAAAAAAAAAAAA").commit())
        assertNull(open().read())
    }
}
