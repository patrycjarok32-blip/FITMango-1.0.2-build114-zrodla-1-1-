package com.example

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.viewmodel.PlannedActivityMatching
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
}
