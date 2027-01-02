package com.example

import com.example.viewmodel.*
import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReelWorkoutLibraryTest {
    private val day = LocalDate.parse("2027-01-02")
    private val draft = requireNotNull(InstagramWorkoutImport.treadmill("Marsz 10 min",
        InstagramTreadmillImport.Scheme(listOf(
            InstagramTreadmillImport.Stage(1, 5, InstagramTreadmillImport.Range(0.0, 1.0), InstagramTreadmillImport.Range(3.0, 4.0)),
            InstagramTreadmillImport.Stage(6, 10, InstagramTreadmillImport.Range(1.0, 3.0), InstagramTreadmillImport.Range(3.0, 4.0))
        ), 10, "https://www.instagram.com/reel/example/")))

    @Test fun libraryOnlyAndCalendarImportAreIndependentAndDeduplicateExactSchemes() {
        val source = SportsData(plans = listOf(SportPlan(day.toString(), "PULL", false, sessionId = "other")))
        val only = ReelWorkoutLibrary.save(source, draft)
        assertEquals(source.plans, only.plans)
        assertTrue(only.history.isEmpty() && only.sets.isEmpty())
        val both = InstagramWorkoutImport.append(only, day, draft)
        assertEquals(1, both.reelLibrary.size)
        assertEquals(2, both.plans.size)
        assertEquals(only.reelLibrary, both.reelLibrary)
        val id = both.reelLibrary.single().id
        val (already, scheduled) = ReelWorkoutLibrary.use(both, id, day)
        assertEquals(both, already)
        assertEquals(both.plans.last(), scheduled)
        val linked = both.copy(linkedActivities = mapOf(scheduled.sessionId to "watch"))
        val (repeat, newPlan) = ReelWorkoutLibrary.use(linked, id, day)
        assertNotEquals(scheduled.sessionId, newPlan.sessionId)
        assertEquals(linked.linkedActivities, repeat.linkedActivities)
        assertEquals(linked.plans + newPlan, repeat.plans)
        assertEquals(1, repeat.reelLibrary.size)
    }

    @Test fun existingImportedPlansBackfillOnceAndLibrarySurvivesCalendarDeletionRenameAndBackup() {
        val withPlan = InstagramWorkoutImport.append(SportsData(), day, draft)
        val legacy = JSONObject(SportsSupport.encode(withPlan)).apply { remove("reelLibrary") }.toString()
        val restored = SportsSupport.decode(legacy)
        assertEquals(1, restored.reelLibrary.size)
        assertEquals(restored.reelLibrary, SportsSupport.decode(legacy).reelLibrary)
        val id = restored.reelLibrary.single().id
        val renamed = ReelWorkoutLibrary.rename(restored.copy(plans = emptyList()), id, "Mój marsz")
        val reloaded = SportsSupport.decode(SportsSupport.encode(renamed))
        assertEquals("Mój marsz", reloaded.reelLibrary.single().title)
        assertTrue(reloaded.plans.isEmpty())
        val (updated, plan) = ReelWorkoutLibrary.use(reloaded, id, day.plusDays(2))
        assertEquals("Mój marsz", plan.title)
        assertEquals(day.plusDays(2).toString(), plan.date)
        assertEquals(draft.description, plan.description)
        val deleted = ReelWorkoutLibrary.remove(updated, id)
        assertEquals(updated.plans, deleted.plans)
        assertTrue(SportsSupport.decode(SportsSupport.encode(deleted)).reelLibrary.isEmpty())
    }

    @Test fun allImportedKindsCanBeSavedAndReusedWithoutInventingTrainingData() {
        val strength = requireNotNull(InstagramWorkoutImport.strengthDraft("Siła",
            InstagramWorkoutImport.strength("Przysiady – 3×12"), 60, InstagramWorkoutImport.Source(null)))
        val mobility = requireNotNull(InstagramWorkoutImport.timedDraft("Mobilność", InstagramWorkoutImport.Kind.MOBILITY,
            InstagramWorkoutImport.timed("Rozciąganie — 45 s"), InstagramWorkoutImport.Source(null)))
        val cardio = requireNotNull(InstagramWorkoutImport.timedDraft("Cardio", InstagramWorkoutImport.Kind.CARDIO,
            InstagramWorkoutImport.timed("Pajacyki — 30 s"), InstagramWorkoutImport.Source(null)))
        val all = listOf(draft, strength, mobility, cardio).fold(SportsData(), ReelWorkoutLibrary::save)
        val decoded = SportsSupport.decode(SportsSupport.encode(all))
        assertEquals(4, decoded.reelLibrary.size)
        assertEquals(InstagramWorkoutImport.Kind.entries.toSet(), decoded.reelLibrary.mapNotNull(ReelWorkoutLibrary::kind).toSet())
        var current = decoded
        decoded.reelLibrary.forEach { t ->
            val (next, plan) = ReelWorkoutLibrary.use(current, t.id, day)
            assertEquals(t.exercises, plan.exercises)
            assertEquals(t.minutes, plan.targetMinutes)
            assertNull(plan.targetDistanceKm)
            current = next
        }
        assertEquals(4, current.plans.size)
        assertTrue(current.history.isEmpty() && current.sets.isEmpty())
    }
}
