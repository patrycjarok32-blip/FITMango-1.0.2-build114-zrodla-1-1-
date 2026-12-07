package com.example.backup

import android.content.Context
import android.database.sqlite.SQLiteException
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.RecipeEntity
import com.example.viewmodel.RecipePhotoSettings
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PixabayBackupTest {
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var directory: File
    private lateinit var service: BackupService
    private val localKey = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    private val recipe = RecipeEntity(11, "Zupa", "", "", "", 120, 2, 3, 4, "Obiad")
    private val password = "test-backup-password"

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        directory = File(context.cacheDir, "pixabay-backup-test-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        service = BackupService(context, database, ::settings)
        settings(context).prefs.edit().clear().commit()
    }

    @After fun tearDown() {
        settings(context).prefs.edit().clear().commit()
        service.automaticFile.delete()
        service.recoveryFile.delete()
        database.close()
        directory.deleteRecursively()
    }

    private fun settings(context: Context): RecipePhotoSettings = RecipePhotoSettings(context) { localKey }

    @Test fun encryptedRoundTripRestoresPixabayAndLocalStoreOnlyContainsCiphertext() = runBlocking {
        val token = "synthetic-pixabay-token-123"
        val saved = settings(context)
        saved.saveToken("pixabay", " $token ")
        assertEquals(token, settings(context).token("pixabay"))
        val cipher = saved.prefs.getString("token_pixabay", null)
        assertNotNull(cipher)
        assertFalse(cipher.orEmpty().contains(token))

        database.dietaDao().insertRecipe(recipe)
        val file = File(directory, "encrypted.mango")
        service.export(Uri.fromFile(file), password)
        assertEquals("FMB2", file.readBytes().copyOfRange(0, 4).toString(Charsets.US_ASCII))
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains(token))

        saved.saveToken("pixabay", "")
        assertEquals("", settings(context).token("pixabay"))
        val prepared = service.prepare(Uri.fromFile(file), password)
        try {
            assertTrue(prepared.passwordAuthenticated)
            assertFalse(prepared.archive.toString().contains(token))
            assertFalse(File(prepared.directory, "backup.json").exists())
            service.restore(prepared)
        } finally { prepared.dispose() }
        assertEquals(token, settings(context).token("pixabay"))
    }

    @Test fun automaticAndUnencryptedLegacyRestoreDoNotCarryOrReplacePixabay() = runBlocking {
        val current = "synthetic-current-pixabay"
        settings(context).saveToken("pixabay", current)
        database.dietaDao().insertRecipe(recipe)
        service.saveAutomatic()
        val legacy = File(directory, "old.zip")
        ZipFile(service.automaticFile).use { zip ->
            val manifest = zip.getInputStream(zip.getEntry("backup.json")).reader().use { it.readText() }
            assertFalse(manifest.contains(current))
            ZipOutputStream(legacy.outputStream()).use { out ->
                out.putNextEntry(ZipEntry("backup.json"))
                out.write(JSONObject(manifest).put("pixabayKey", "untrusted-unencrypted-value").toString().toByteArray())
                out.closeEntry()
            }
        }
        database.dietaDao().updateRecipe(recipe.copy(title = "Zmieniona"))
        val prepared = service.prepare(Uri.fromFile(legacy))
        try {
            assertFalse(prepared.passwordAuthenticated)
            assertEquals("", prepared.archive.pixabayKey)
            service.restore(prepared)
        } finally { prepared.dispose() }
        assertEquals(recipe, database.dietaDao().recipeById(11))
        assertEquals(current, settings(context).token("pixabay"))
    }

    @Test fun failedRoomRestoreAndOmittedEncryptedCredentialsKeepCurrentPixabay() = runBlocking {
        database.dietaDao().insertRecipe(recipe)
        val secretFile = File(directory, "with.mango")
        val oldFile = File(directory, "omitted.mango")
        service.export(Uri.fromFile(oldFile), password)
        settings(context).saveToken("pixabay", "synthetic-backup-pixabay")
        service.export(Uri.fromFile(secretFile), password)
        settings(context).saveToken("pixabay", "synthetic-kept-pixabay")

        val old = service.prepare(Uri.fromFile(oldFile), password)
        try { service.restore(old) } finally { old.dispose() }
        assertEquals("synthetic-kept-pixabay", settings(context).token("pixabay"))

        database.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_pixabay_restore BEFORE INSERT ON recipes BEGIN SELECT RAISE(ABORT, 'forced rollback'); END")
        val prepared = service.prepare(Uri.fromFile(secretFile), password)
        try {
            try { service.restore(prepared); fail("Restore should fail") }
            catch (_: SQLiteException) { }
        } finally { prepared.dispose() }
        assertEquals("synthetic-kept-pixabay", settings(context).token("pixabay"))
        assertEquals(recipe, database.dietaDao().recipeById(11))
    }
}
