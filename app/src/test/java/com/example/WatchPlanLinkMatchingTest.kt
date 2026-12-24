package com.example

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.viewmodel.*
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportSession
import com.example.viewmodel.SportsData
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WatchPlanLinkMatchingTest {
    private val day = LocalDate.of(2026, 11, 16)
    private val start = day.atTime(18, 0).atZone(ZoneId.systemDefault()).toInstant()
    private val recording = SportSession("record", "Long Run", start.toString(),
        start.plusSeconds(55 * 60).toString(), "Health Connect", activityType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING)
    private fun plan(title: String, id: String) = SportPlan(day.toString(), title, false, category = "Cardio", sessionId = id)

    @Test fun ambiguousRunRequiresExplicitSelectionAndOffersOnlyCompatibleUnfinishedSessions() {
        val long = plan("Long Run", "long")
        val easy = plan("Easy Run", "easy")
        val bike = plan("Rower", "bike")
        val tomorrow = long.copy(date = day.plusDays(1).toString(), sessionId = "tomorrow")
        val data = SportsData(plans = listOf(long, easy, bike, tomorrow), history = listOf(recording))
        assertNull(PlannedActivityMatching.planForRecord(recording, data))
        assertEquals(listOf(long, easy), PlannedActivityMatching.linkOptions(recording, data, emptyList()))
        val linked = data.copy(linkedActivities = mapOf(long.sessionId to recording.id))
        assertEquals(long, PlannedActivityMatching.planForRecord(recording, linked))
        assertNull(PlannedActivityMatching.match(easy, linked))
        assertTrue(PlannedActivityMatching.linkOptions(recording, linked, emptyList()).isEmpty())
    }

    @Test fun explicitAssociationPreventsDuplicateRecordingCompletingAnotherPlan() {
        val first = plan("Long Run", "first")
        val second = plan("Easy Run", "second")
        val duplicate = recording.copy(id = "duplicate")
        val data = SportsData(plans = listOf(first, second), history = listOf(recording, duplicate),
            linkedActivities = mapOf(first.sessionId to recording.id))
        assertEquals(first, PlannedActivityMatching.planForRecord(duplicate, data))
        assertNull(PlannedActivityMatching.match(second, data))
        assertTrue(PlannedActivityMatching.linkOptions(duplicate, data, emptyList()).isEmpty())
    }

    @Test fun officialExerciseTypeOverridesTheCustomTitle() {
        val run = plan("Long Run", "long")
        val bike = plan("Rower", "bike")
        val typedBike = recording.copy(activityType = ExerciseSessionRecord.EXERCISE_TYPE_BIKING)
        val data = SportsData(plans = listOf(run, bike), history = listOf(typedBike))
        assertNull(PlannedActivityMatching.match(run, data))
        assertEquals(bike, PlannedActivityMatching.planForRecord(typedBike, data))
    }

    @Test fun calisthenicsCanBeLinkedManuallyToSameDayStrengthButNeverAutocompletesIt() {
        val strength = plan("Góra ciała", "strength").copy(category = "Siłowy")
        val calisthenics = plan("Kalistenika", "calisthenics").copy(category = "Inne")
        val run = plan("Bieg", "run")
        val tomorrow = strength.copy(date = day.plusDays(1).toString(), sessionId = "tomorrow")
        val typed = recording.copy(title = "Workout", activityType = ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS)
        val titleOnly = typed.copy(title = "Kalistenika", activityType = null)
        val data = SportsData(plans = listOf(strength, calisthenics, run, tomorrow), history = listOf(typed))
        assertEquals(listOf(strength, calisthenics), PlannedActivityMatching.linkOptions(typed, data, emptyList()))
        assertEquals(listOf(strength, calisthenics),
            PlannedActivityMatching.linkOptions(titleOnly, data.copy(history = listOf(titleOnly)), emptyList()))
        assertNull(PlannedActivityMatching.match(strength, data))
        assertNull(PlannedActivityMatching.match(calisthenics, data))
        val linked = data.copy(linkedActivities = mapOf(strength.sessionId to typed.id))
        assertEquals(strength, PlannedActivityMatching.planForRecord(typed, linked))
        assertNull(PlannedActivityMatching.match(calisthenics, linked))
        assertTrue(PlannedActivityMatching.linkOptions(typed, linked, emptyList()).isEmpty())
    }
    @Test fun finishedLegsCanBeLinkedExplicitlyWithoutChangingSetsOrCountingTwice() {
        val legs = plan("LEGS — dom", "legs").copy(category = "Siłowy", exercises = listOf(PlannedExercise("Przysiad", 3, 10)))
        val push = plan("PUSH — dom", "push").copy(category = "Siłowy")
        val run = plan("Bieg", "run")
        val tomorrow = legs.copy(date = day.plusDays(1).toString(), sessionId = "tomorrow")
        val saved = WorkoutSession("saved", day.toString(), legs.title, start.minusSeconds(1200).toEpochMilli(),
            listOf(WorkoutEntry("Przysiad", 1, 10, 15.0, true)), ended = start.plusSeconds(1800).toEpochMilli(),
            plannedSessionId = legs.sessionId)
        val watch = recording.copy(title = "Trening", activityType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING)
        val baseline = SportsData(plans = listOf(legs, push, run, tomorrow), history = listOf(watch))
        assertEquals("✓ Wykonany", MangoWorkoutInsights.plannedStatus(legs, baseline, listOf(saved)))
        val targets = PlannedActivityMatching.linkTargets(watch, baseline, listOf(saved))
        assertEquals(listOf("workout:saved", "push"), targets.map { it.key })
        assertTrue(targets.first().saved)
        assertNull(PlannedActivityMatching.targetForRecord(watch, baseline, listOf(saved)))
        assertEquals(listOf(watch), PlannedActivityMatching.watchChoices(legs, baseline, listOf(saved)))

        val linked = PlannedActivityMatching.applyLink("workout:saved", watch.id, baseline, listOf(saved))
        assertEquals(baseline.history, linked.history)
        assertEquals(baseline.plans, linked.plans)
        assertEquals(mapOf(saved.id to watch.id), linked.linkedWorkouts)
        assertEquals(legs.title, PlannedActivityMatching.targetForRecord(watch, linked, listOf(saved))?.title)
        assertTrue(PlannedActivityMatching.linkTargets(watch, linked, listOf(saved)).isEmpty())
        val rows = CompletedSportFacts.rows(linked, listOf(saved), day, day, ZoneId.systemDefault(), start.plusSeconds(7200))
        assertEquals(listOf(CompletedSportKind.STRENGTH), rows.map { it.kind })
        assertEquals(15.0, saved.entries.single().kg, 0.001)
        assertTrue(PlannedActivityMatching.unlink("workout:saved", linked).linkedWorkouts.isEmpty())
    }

    @Test fun standaloneSavedStrengthAndRepeatedSameNamedWorkoutsCanBeChosenByExactId() {
        val watch = recording.copy(title = "LEGS", activityType = ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT)
        val entry = WorkoutEntry("Przysiad", 1, 10, 15.0, true)
        val local = WorkoutSession("one", day.toString(), "LEGS", start.minusSeconds(1200).toEpochMilli(),
            listOf(entry), ended = start.plusSeconds(1800).toEpochMilli())
        val other = local.copy(id = "two", started = start.minusSeconds(5400).toEpochMilli(),
            ended = start.minusSeconds(3600).toEpochMilli())
        val tomorrow = local.copy(id = "tomorrow", date = day.plusDays(1).toString())
        val active = local.copy(id = "unfinished", ended = 0)
        val duplicate = watch.copy(id = "watch-copy")
        val data = SportsData(history = listOf(watch, duplicate))
        val workouts = listOf(local, other, tomorrow, active)
        assertEquals(listOf("workout:one", "workout:two"),
            PlannedActivityMatching.linkTargets(watch, data, workouts).map { it.key })
        val linked = PlannedActivityMatching.applyLink("workout:one", watch.id, data, workouts)
        assertEquals(mapOf(local.id to watch.id), linked.linkedWorkouts)
        assertEquals(local.id, PlannedActivityMatching.targetForRecord(duplicate, linked, workouts)?.workoutId)
        assertTrue(PlannedActivityMatching.linkTargets(duplicate, linked, workouts).isEmpty())
        val rows = CompletedSportFacts.rows(linked, listOf(local, other), day, day, ZoneId.systemDefault(), start.plusSeconds(7200))
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.kind == CompletedSportKind.STRENGTH })
        assertTrue(PlannedActivityMatching.unlink("workout:one", linked).linkedWorkouts.isEmpty())
        val bike = watch.copy(activityType = ExerciseSessionRecord.EXERCISE_TYPE_BIKING)
        assertTrue(PlannedActivityMatching.linkTargets(bike, data.copy(history = listOf(bike)), workouts).isEmpty())
    }
}
