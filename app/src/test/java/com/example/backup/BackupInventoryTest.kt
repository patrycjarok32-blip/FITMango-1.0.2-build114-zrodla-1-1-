package com.example.backup

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.SecureKeyStorage
import com.example.data.*
import com.example.viewmodel.*
import java.io.File
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupInventoryTest {
    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var directory: File
    private lateinit var service: BackupService
    private val localKey = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    private val day = "2026-12-15"
    private val password = "test-inventory-password"

    private fun photos(context: Context) = RecipePhotoSettings(context) { localKey }

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        directory = File(context.cacheDir, "inventory-${java.util.UUID.randomUUID()}").apply { mkdirs() }
        service = BackupService(context, database, ::photos)
        context.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        photos(context).prefs.edit().clear().commit()
        SecureKeyStorage.init(context)
        SecureKeyStorage.setTestingMode(true)
    }
    @After fun tearDown() {
        SecureKeyStorage.setTestingMode(false)
        photos(context).prefs.edit().clear().commit()
        context.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        service.automaticFile.delete()
        service.recoveryFile.delete()
        database.close()
        directory.deleteRecursively()
    }

    private suspend fun seed() {
        val dao = database.dietaDao()
        val image = File(directory, "photo.jpg").apply { writeText("image bytes") }
        val absent = Uri.fromFile(File(directory, "missing.pdf")).toString()
        dao.insertRecipe(RecipeEntity(11, "Owsianka", "", "", "", 120, 2, 3, 4, "Śniadanie",
            imageUrl = Uri.fromFile(image).toString()))
        dao.insertMealPlan(MealPlanEntity(id = 21, dayOfWeek = day, mealType = "Śniadanie", recipeId = 11,
            recipeTitle = "Owsianka", calories = 120, isCompleted = true, completedDate = day))
        dao.insertBodyMeasurement(BodyMeasurementEntity(id = 41, date = day, weightKg = 60f))
        dao.insertWeightLog(WeightLogEntity(id = 42, date = day, weightKg = 60f))
        dao.insertBodyPhoto(BodyPhotoEntity(id = 81, date = day, frontUri = Uri.fromFile(image).toString(), sideUri = "", backUri = ""))
        dao.insertDocument(DocumentEntity(id = 71, title = "Plan", uriString = absent, extractedText = "Tekst zachowany", dateAdded = day))
        dao.saveHealthConnectSync(HealthConnectSyncEntity(isConnected = true))
        SportsSupport.write(context, SportsData(
            sets = listOf(SportSet("s", day, "Przysiad", 10, 12.0, 10)),
            plans = listOf(SportPlan(day, "PULL", false), SportPlan("2026-12-16", "Odpoczynek", true)),
            history = listOf(SportSession("hc", "Bieg", "${day}T10:00:00Z", "${day}T10:30:00Z", "Health Connect"),
                SportSession("manual|1", "Spacer", "${day}T12:00:00Z", "${day}T12:10:00Z", "Ręczne")),
            daily = listOf(ActivityDay(day, 1234))
        ))
        WorkoutSessionStore.write(context, listOf(WorkoutSession("w", day, "PULL", 1000,
            listOf(WorkoutEntry("Przysiad", 1, 10, 12.0, true), WorkoutEntry("Przysiad", 2, 10, 12.0, false)), ended = 2000)))
    }

    @Test fun encryptedExportAndRestoreShowActualArchiveCountsAndNeverExposeKeys() = runBlocking {
        seed()
        val gemini = "synthetic-gemini-test"
        val pixabay = "synthetic-pixabay-test"
        val hf = "synthetic-hf-test"
        SecureKeyStorage.saveKey(gemini)
        photos(context).saveToken("pixabay", pixabay)
        photos(context).saveToken("hf", hf)
        val file = File(directory, "encrypted.zip")
        val message = service.export(Uri.fromFile(file), password)
        database.dietaDao().insertRecipe(RecipeEntity(12, "Nie w kopii", "", "", "", 100, 1, 1, 1, "Obiad"))
        val prepared = service.prepare(Uri.fromFile(file), password)
        try {
            with(prepared.inventory) {
                assertEquals(1, recipes)
                assertEquals(1, mealEntries)
                assertEquals(1, eatenMeals)
                assertEquals(1, measurements)
                assertEquals(1, weightEntries)
                assertEquals(1, photoEntries)
                assertEquals(1, documents)
                assertEquals(1, assets)
                assertEquals(1, missingAssets)
                assertEquals(1, workoutSessions)
                assertEquals(1, finishedWorkouts)
                assertEquals(1, completedWorkoutSets)
                assertEquals(1, journalSets)
                assertEquals(1, plannedSessions)
                assertEquals(1, importedActivities)
                assertEquals(1, dailyActivityEntries)
                assertEquals(1, healthSummaries)
                assertTrue(encrypted && geminiIncluded && pixabayIncluded && huggingFaceIncluded)
                assertTrue(message.contains(describe()))
                for (secret in listOf(gemini, pixabay, hf)) {
                    assertFalse(describe().contains(secret))
                    assertFalse(message.contains(secret))
                    assertFalse(toString().contains(secret))
                }
            }
            val result = service.restore(prepared)
            assertTrue(result.contains(prepared.inventory.describe()))
            assertTrue(result.contains("Health Connect połącz ponownie"))
            assertEquals(1, database.backupDao().snapshot().recipes.size)
            assertEquals("Tekst zachowany", database.backupDao().snapshot().documents.single().extractedText)
            val restoredPhoto = database.backupDao().snapshot().photos.single()
            assertEquals(day, restoredPhoto.date)
            assertEquals("image bytes", File(requireNotNull(Uri.parse(restoredPhoto.frontUri).path)).readText())
            assertTrue(restoredPhoto.sideUri.isBlank() && restoredPhoto.backUri.isBlank())
            assertEquals(gemini, SecureKeyStorage.getKey())
            assertEquals(pixabay, photos(context).token("pixabay"))
            assertEquals(hf, photos(context).token("hf"))
        } finally { prepared.dispose() }
    }

    @Test fun legacyOptionalSectionsDoNotInventRecordsAndLegacyDoneFlagsAreCounted() = runBlocking {
        service.saveAutomatic()
        val prepared = service.prepare(Uri.fromFile(service.automaticFile))
        try {
            val legacy = prepared.archive.copy(schema = 8, usability = "",
                geminiKey = "synthetic-untrusted", pixabayKey = "synthetic-untrusted", photoAiKey = "synthetic-untrusted")
            BackupService.validate(legacy)
            val missing = BackupInventory.from(legacy, encrypted = false)
            assertNull(missing.workoutSessions)
            assertNull(missing.journalSets)
            assertFalse(missing.geminiIncluded || missing.pixabayIncluded || missing.huggingFaceIncluded)
            val raw = """[{"id":"legacy","date":"2026-12-15","title":"PULL","started":10,"ended":20,
                "entries":[{"exercise":"Squat","number":1,"reps":10,"kg":12.0,"done":true},
                    {"exercise":"Squat","number":2,"reps":10,"kg":12.0,"done":false}]}]"""
            val withLegacyWorkout = legacy.copy(usability = org.json.JSONObject()
                .put("strength_workouts_v1", raw)
                .put(SportsSupport.KEY, SportsSupport.encode(SportsData())).toString())
            BackupService.validate(withLegacyWorkout)
            val inventory = BackupInventory.from(withLegacyWorkout, encrypted = false)
            assertEquals(1, inventory.workoutSessions)
            assertEquals(1, inventory.finishedWorkouts)
            assertEquals(1, inventory.completedWorkoutSets)
            assertEquals(0, inventory.journalSets)
            assertEquals(0, inventory.importedActivities)
            val noWorkouts = withLegacyWorkout.copy(usability = org.json.JSONObject()
                .put("strength_workouts_v1", "[]").toString())
            BackupService.validate(noWorkouts)
            assertEquals(0, BackupInventory.from(noWorkouts, false).workoutSessions)
        } finally { prepared.dispose() }
    }

    @Test fun keylessExportInventoryComesFromSavedFileNotCurrentDiaryAndDoesNotExposeKeys() = runBlocking {
        seed()
        photos(context).saveToken("pixabay", "synthetic-existing")
        SecureKeyStorage.saveKey("synthetic-existing-gemini")
        val saved = service.saveAutomaticWithInventory()
        database.dietaDao().insertRecipe(RecipeEntity(12, "Dodano później", "", "", "", 100, 1, 1, 1, "Obiad"))
        val exported = File(directory, "keyless.zip")
        val exportInventory = service.exportAutomaticWithInventory(Uri.fromFile(exported))
        assertEquals(saved, exportInventory)
        assertEquals(1, exportInventory.recipes)
        assertFalse(exportInventory.encrypted)
        assertFalse(exportInventory.geminiIncluded || exportInventory.pixabayIncluded || exportInventory.huggingFaceIncluded)
        assertTrue(exportInventory.describe().contains("bez kluczy API"))
        assertFalse(exportInventory.describe().contains("synthetic"))
        val prepared = service.prepare(Uri.fromFile(exported))
        try {
            assertEquals(exportInventory, prepared.inventory)
            service.restore(prepared)
            assertEquals("synthetic-existing", photos(context).token("pixabay"))
            assertEquals("synthetic-existing-gemini", SecureKeyStorage.getKey())
        } finally { prepared.dispose() }
    }
}
