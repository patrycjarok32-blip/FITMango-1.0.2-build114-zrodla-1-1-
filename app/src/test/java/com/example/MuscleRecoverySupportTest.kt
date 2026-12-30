package com.example

import com.example.ui.components.MuscleRecoverySupport
import com.example.ui.components.TrainingMapGroup
import com.example.viewmodel.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class MuscleRecoverySupportTest {
    private val today = LocalDate.parse("2026-12-28")
    private val now = Instant.parse("2026-12-28T20:00:00Z")
    private fun atHours(hoursAgo: Long) = now.minusSeconds(hoursAgo * 3600)
    private fun saved(id: String, hoursAgo: Long, entries: List<WorkoutEntry>, planId: String = ""): WorkoutSession {
        val time = atHours(hoursAgo)
        return WorkoutSession(id, time.atOffset(ZoneOffset.UTC).toLocalDate().toString(), "Zapis", time.minusSeconds(1800).toEpochMilli(),
            entries, ended = time.toEpochMilli(), plannedSessionId = planId)
    }
    private fun set(name: String, done: Boolean = true) = WorkoutEntry(name, 1, 10, 0.0, done)
    private fun evaluate(data: SportsData = SportsData(), workouts: List<WorkoutSession> = emptyList()) =
        MuscleRecoverySupport.build(data, workouts, today, now, ZoneOffset.UTC)
    private fun MuscleRecoverySupport.MapData.row(group: TrainingMapGroup) = rows.first { it.group == group }

    @Test fun onlyActualRecognizedCompletedSetsAreEvidenceAndDuplicatesDoNotChangeRecency() {
        val complete = saved("done", 4, listOf(set("Pompki"), set("Goblet squat", false), set("Moje ćwiczenie")))
        val newerIncomplete = saved("in-progress", 2, listOf(set("Goblet squat"))).copy(ended = 0)
        val future = saved("future", -3, listOf(set("Goblet squat")))
        val invalid = saved("invalid", 1, listOf(set("Goblet squat").copy(reps = 0)))
        val old = saved("old", 360, listOf(set("Goblet squat")))
        val journalMirror = SportSet("mirror", today.toString(), "Pompki", 10, 0.0, complete.ended)
        val r = evaluate(SportsData(sets = listOf(journalMirror)), listOf(complete, complete, newerIncomplete, future, invalid, old))
        assertEquals(atHours(4), r.row(TrainingMapGroup.CHEST).lastRecorded)
        assertEquals("4 h", r.row(TrainingMapGroup.CHEST).elapsed(now))
        assertNull(r.row(TrainingMapGroup.THIGHS).lastRecorded)
        assertEquals(1, r.recorded.size)
        assertTrue(r.hasUnmappedHistory)
    }

    @Test fun actualNamedSetsAndUpcomingExerciseCategoriesFindCloseOverlapNotWorkoutTitle() {
        val latest = saved("done", 5, listOf(set("Goblet squat"), set("Floor press")), planId = "previous")
        val cancelledOrFinished = SportPlan(today.toString(), "Wczesny", false,
            exercises = listOf(PlannedExercise("Floor press", 2, 8)), sessionId = "previous")
        val rest = SportPlan(today.toString(), "Regeneracja", true)
        val cardio = SportPlan(today.toString(), "Long run", false, category = "Cardio")
        val next = SportPlan(today.plusDays(1).toString(), "PULL", false,
            exercises = listOf(PlannedExercise("Goblet squat", 2, 10), PlannedExercise("Moje ćwiczenie", 1, 8)), sessionId = "next")
        val r = evaluate(SportsData(plans = listOf(cancelledOrFinished, rest, cardio, next)), listOf(latest))
        assertEquals(next, r.nextPlan)
        assertEquals(listOf(TrainingMapGroup.THIGHS), r.closeRepeats.map { it.group })
        assertFalse(r.row(TrainingMapGroup.BACK).inNextPlan)
        assertFalse(r.row(TrainingMapGroup.CHEST).inNextPlan)
        assertTrue(r.hasUnmappedPlan)
    }

    @Test fun futurePlanDoesNotPretendThatAnExactTrainingHourOrRecoveryIsKnown() {
        val latest = saved("done", 23, listOf(set("Goblet squat")))
        val plan = SportPlan(today.plusDays(2).toString(), "LEGS", false,
            exercises = listOf(PlannedExercise("Goblet squat", 3, 8)))
        val r = evaluate(SportsData(plans = listOf(plan)), listOf(latest))
        assertTrue(r.row(TrainingMapGroup.THIGHS).inNextPlan)
        assertFalse(r.row(TrainingMapGroup.THIGHS).closeRepeat)
        assertEquals("23 h", r.row(TrainingMapGroup.THIGHS).elapsed(now))
    }

    @Test fun watchOnlyAndPlannedExercisesDoNotInventMuscleLoad() {
        val watch = SportSession("watch", "LEGS", atHours(5).toString(), atHours(4).toString(), "Health Connect")
        val planned = SportPlan(today.toString(), "LEGS", false,
            exercises = listOf(PlannedExercise("Goblet squat", 3, 8)))
        val r = evaluate(SportsData(history = listOf(watch), plans = listOf(planned)))
        assertTrue(r.recorded.isEmpty())
        assertTrue(r.closeRepeats.isEmpty())
        assertTrue(r.row(TrainingMapGroup.THIGHS).inNextPlan)
        assertEquals("brak zapisu", r.row(TrainingMapGroup.THIGHS).elapsed(now))
    }

    @Test fun historicalJournalEntrySavedLaterCannotBecomeTodaysExerciseTimestamp() {
        val oldDate = today.minusDays(4).toString()
        val backdated = SportSet("old", oldDate, "Pompki", 10, 5.0, atHours(1).toEpochMilli())
        val real = SportSet("real", oldDate, "Goblet squat", 10, 15.0, atHours(96).toEpochMilli())
        val future = SportSet("future", today.toString(), "Floor press", 10, 10.0, atHours(-1).toEpochMilli())
        val r = evaluate(SportsData(sets = listOf(backdated, real, future)))
        assertNull(r.row(TrainingMapGroup.CHEST).lastRecorded)
        assertEquals("4 d", r.row(TrainingMapGroup.THIGHS).elapsed(now))
    }

    @Test fun mirroredSetsCountOnceAndDistinctIdenticalSetsInOneSessionRemainSeparate() {
        val latest = saved("two", 4, listOf(set("Goblet squat"), set("Goblet squat").copy(number = 2))).copy(title = "LEGS")
        val date = today.toString()
        val mirror = listOf(
            SportSet("a", date, "Goblet squat", 10, 0.0, latest.ended),
            SportSet("b", date, "Goblet squat", 10, 0.0, latest.ended),
            SportSet("c", date, "Goblet squat", 7, 5.0, atHours(8).toEpochMilli()))
        val row = evaluate(SportsData(sets = mirror), listOf(latest, latest)).row(TrainingMapGroup.THIGHS)
        assertEquals(3, row.recentSets)
        assertEquals(2, row.latestSets)
        assertEquals("LEGS", row.latestSession)
        assertEquals(listOf("Goblet squat"), row.latestExercises)
        assertEquals("Niedawno trenowane • oceń zmęczenie", row.readiness(now))
    }

    @Test fun differentSpecificCategoriesRemainDistinct() {
        val latest = saved("done", 4, listOf(set("Uginanie na biceps")))
        val next = SportPlan(today.toString(), "Triceps", false,
            exercises = listOf(PlannedExercise("Prostowanie na triceps", 2, 10)))
        val r = evaluate(SportsData(plans = listOf(next)), listOf(latest))
        assertTrue(r.row(TrainingMapGroup.TRICEPS).inNextPlan)
        assertFalse(r.row(TrainingMapGroup.TRICEPS).closeRepeat)
        assertNull(r.row(TrainingMapGroup.TRICEPS).lastRecorded)
        assertNotNull(r.row(TrainingMapGroup.BICEPS).lastRecorded)
    }
}
