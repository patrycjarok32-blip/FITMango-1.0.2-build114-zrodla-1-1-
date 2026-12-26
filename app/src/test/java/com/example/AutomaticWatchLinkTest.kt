package com.example

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AutomaticWatchLinkTest {
    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.of(2026, 11, 16)
    private val start = day.atTime(18, 0).atZone(zone).toInstant()
    private val end = start.plusSeconds(45 * 60L)
    private val now = end.plusSeconds(3600)
    private val plan = SportPlan(day.toString(), "LEGS — dom", false,
        listOf(PlannedExercise("Przysiad", 3, 10)), sessionId = "legs-plan")
    private val workout = WorkoutSession("saved-legs", day.toString(), plan.title,
        start.toEpochMilli(), listOf(WorkoutEntry("Przysiad", 1, 10, 15.0, true)),
        ended = end.toEpochMilli(), plannedSessionId = plan.sessionId)
    private val watch = SportSession("watch|legs", "Trening", start.plusSeconds(60).toString(),
        end.plusSeconds(60).toString(), "watch", activeKcal = 160.0,
        activityType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING)
    private val baseline = SportsData(plans = listOf(plan))

    private fun auto(data: SportsData, workouts: List<WorkoutSession> = listOf(workout)) =
        PlannedActivityMatching.autoLinkSavedWorkouts(data, workouts, now, zone)

    @Test fun uniqueTimedWatchAndSavedWorkoutLinkAfterRefreshAndDeduplicateReportsWithoutEditingHistory() {
        val duplicate = watch.copy(id = "watch|same")
        val merged = ActivityRecoverySupport.mergeImported(baseline, listOf(watch, duplicate), null, now.toEpochMilli(), "")
        val linked = auto(merged)
        assertEquals(mapOf(workout.id to watch.id), linked.linkedWorkouts)
        assertEquals(setOf(workout.id), linked.automaticWorkoutLinks)
        assertEquals(merged.history, linked.history)
        assertEquals(merged.plans, linked.plans)
        assertEquals(merged.sets, linked.sets)
        assertEquals(160.0, linked.history.first().activeKcal!!, 0.001)
        assertEquals(workout.id, PlannedActivityMatching.targetForRecord(duplicate, linked, listOf(workout))?.workoutId)
        assertEquals(linked, auto(linked))
        assertEquals(1, ActivityRecoverySupport.duplicateCount(linked.history))
        assertEquals(1, CompletedSportFacts.rows(linked, listOf(workout), day, day, zone, now).size)
        assertEquals(15.0, workout.entries.single().kg, 0.001)
    }

    @Test fun uncertainUntypedShortIncompleteOrNonOverlappingSessionsStayManual() {
        val unknown = watch.copy(title = "LEGS", activityType = null)
        val incompatible = watch.copy(activityType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING)
        val manual = watch.copy(id = "manual|1")
        val far = watch.copy(start = start.minusSeconds(7200).toString(), end = end.minusSeconds(7200).toString())
        for (record in listOf(unknown, incompatible, manual, far)) {
            assertTrue(auto(baseline.copy(history = listOf(record))).linkedWorkouts.isEmpty())
        }
        val recorded = baseline.copy(history = listOf(watch))
        assertTrue(auto(recorded, listOf(workout.copy(ended = 0))).linkedWorkouts.isEmpty())
        assertTrue(auto(recorded, listOf(workout.copy(entries = emptyList()))).linkedWorkouts.isEmpty())
        assertTrue(auto(recorded, listOf(workout.copy(date = day.minusDays(1).toString()))).linkedWorkouts.isEmpty())
        assertTrue(auto(recorded, emptyList()).linkedWorkouts.isEmpty())
        assertNull(PlannedActivityMatching.match(plan, recorded)) // watch alone never completes a strength plan
        assertTrue(auto(recorded.copy(history = listOf(watch, unknown.copy(id = "uncertain")))).linkedWorkouts.isEmpty())
    }

    @Test fun oneToOneAndExplicitLinksTakePrecedenceOverAutomaticMatching() {
        val plausibleOtherWatch = watch.copy(id = "second", start = start.plusSeconds(260).toString(),
            end = end.plusSeconds(260).toString())
        assertFalse(ActivityRecoverySupport.duplicate(watch, plausibleOtherWatch))
        assertTrue(auto(baseline.copy(history = listOf(watch, plausibleOtherWatch))).linkedWorkouts.isEmpty())
        val otherWorkout = workout.copy(id = "saved-other", plannedSessionId = "")
        assertTrue(auto(baseline.copy(history = listOf(watch)), listOf(workout, otherWorkout)).linkedWorkouts.isEmpty())
        val existing = baseline.copy(history = listOf(watch), linkedWorkouts = mapOf(otherWorkout.id to watch.id))
        assertEquals(existing, auto(existing, listOf(workout, otherWorkout)))
    }

    @Test fun undoSurvivesBackupRoundTripAndRefreshButExplicitRelinkingRemainsAvailable() {
        val linked = auto(baseline.copy(history = listOf(watch)))
        val undone = PlannedActivityMatching.unlink("workout:${workout.id}", linked)
        assertTrue(undone.linkedWorkouts.isEmpty())
        assertTrue(undone.automaticWorkoutLinks.isEmpty())
        val restored = SportsSupport.decode(SportsSupport.encode(undone))
        assertEquals(undone, restored)
        val merged = ActivityRecoverySupport.mergeImported(restored, listOf(watch), null, now.toEpochMilli(), "")
        assertTrue(auto(merged).linkedWorkouts.isEmpty())
        assertNull(PlannedActivityMatching.targetForRecord(watch, merged, listOf(workout)))
        val intentional = PlannedActivityMatching.applyLink("workout:${workout.id}", watch.id, merged, listOf(workout))
        assertEquals(watch.id, intentional.linkedWorkouts[workout.id])
        assertTrue(intentional.automaticWorkoutLinks.isEmpty())
        assertTrue(intentional.declinedAutoLinks.isEmpty())
        assertTrue(intentional.declinedWatchRecords.isEmpty())
        assertTrue(SportsSupport.decode("{}").declinedAutoLinks.isEmpty())
    }

    @Test fun staleReadAndDeclinedRecordAliasCannotBeReassignedAutomatically() {
        val data = baseline.copy(history = listOf(watch))
        assertTrue(PlannedActivityMatching.autoLinkSavedWorkouts(data, listOf(workout), now, zone,
            freshRecordIds = emptySet()).linkedWorkouts.isEmpty())
        assertTrue(PlannedActivityMatching.autoLinkSavedWorkouts(data, listOf(workout), now.plusSeconds(31 * 24 * 3600L), zone).linkedWorkouts.isEmpty())
        val undone = PlannedActivityMatching.unlink("workout:${workout.id}", auto(data))
        val alias = watch.copy(id = "watch|alias", start = start.toString(), end = end.toString())
        val next = WorkoutSession("other", day.toString(), "Other", workout.started, workout.entries, workout.ended)
        val merged = ActivityRecoverySupport.mergeImported(undone, listOf(alias), null, now.toEpochMilli(), "")
        val restored = SportsSupport.decode(SportsSupport.encode(merged))
        assertTrue(PlannedActivityMatching.autoLinkSavedWorkouts(restored, listOf(next), now, zone,
            freshRecordIds = setOf(alias.id)).linkedWorkouts.isEmpty())
        assertTrue(PlannedActivityMatching.autoLinkSavedWorkouts(data, listOf(workout), now, zone,
            eligibleWorkoutIds = setOf("unrelated")).linkedWorkouts.isEmpty())
    }

    @Test fun undoOfExistingAutomaticCardioProjectionStaysUndoneAndCanBeRelinked() {
        val run = SportPlan(day.toString(), "Long Run", false, category = "Cardio", targetMinutes = 40,
            sessionId = "run-plan")
        val record = watch.copy(title = "Bieg", activityType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING)
        val original = SportsData(plans = listOf(run), history = listOf(record))
        assertEquals(record, PlannedActivityMatching.match(run, original))
        val undone = PlannedActivityMatching.unlink(run.sessionId, original)
        assertNull(PlannedActivityMatching.match(run, undone))
        val restored = SportsSupport.decode(SportsSupport.encode(undone))
        assertNull(PlannedActivityMatching.match(run, restored))
        val linked = PlannedActivityMatching.applyLink(run.sessionId, record.id, restored, emptyList())
        assertEquals(record, PlannedActivityMatching.match(run, linked))
        assertTrue(linked.declinedAutoLinks.isEmpty())
    }
}
