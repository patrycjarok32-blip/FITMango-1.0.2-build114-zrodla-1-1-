package com.example

import com.example.viewmodel.*
import com.example.ui.components.TrainingMapGroup
import com.example.ui.components.TrainingMapSupport
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WorkoutCompletionSupportTest {
    private fun entry(name: String, reps: Int, kg: Double, done: Boolean = true) =
        WorkoutEntry(name, 1, reps, kg, done)

    @Test fun savedWorkoutUsesActiveTimeAndOnlyCompletedRepsAndExternalVolume() {
        val current = WorkoutSession("current", "2026-12-26", "PULL", 1_000L, listOf(
            entry("Wiosłowanie", 8, 20.0), entry("Pompki", 10, 0.0),
            entry("Plank (60 sekund)", 60, 0.0), entry("Przysiad", 10, 30.0, false)
        ), ended = 1_831_000L, pausedMillis = 300_000L)
        val summary = requireNotNull(WorkoutCompletionSupport.evaluate(current, listOf(current), SportsData()))
        assertEquals(1_530_000L, summary.activeMillis)
        assertEquals(3, summary.completedSets)
        assertEquals(4, summary.totalSets)
        assertEquals(18, summary.repetitions)
        assertEquals(1, summary.timedSets)
        assertEquals(2, summary.setsWithoutExternalLoad)
        assertEquals(160.0, summary.recordedVolumeKg!!, 0.001)
        assertEquals(0, summary.recordExercises)
        assertEquals(0, summary.comparableExercises)
        val weekly = MangoWorkoutInsights.summary(current, listOf(current))
        assertEquals(weekly.volumeKg, summary.recordedVolumeKg!!, 0.001)
    }

    @Test fun comparesOnlyEarlierExactExerciseAndSameRepetitionsAndDoesNotDuplicateJournalCopies() {
        val past = WorkoutSession("past", "2026-12-24", "PULL", 100L, listOf(
            entry("Wiosłowanie", 8, 15.0), entry("Uginanie", 8, 8.0),
            entry("Wiosłowanie", 10, 100.0), entry("Wiosłowanie sztangą", 8, 100.0)
        ), ended = 200L)
        val latest = WorkoutSession("latest", "2026-12-26", "PULL", 300L, listOf(
            entry("WIOSŁOWANIE", 8, 20.0), entry("Wiosłowanie", 8, 20.0),
            entry("Uginanie", 8, 8.0), entry("Przysiad", 8, 30.0)
        ), ended = 400L)
        val currentJournal = SportSet("new", latest.date, "Wiosłowanie", 8, 20.0, 400L)
        val pastJournal = SportSet("old", past.date, "Wiosłowanie", 8, 15.0, 200L)
        val future = past.copy(id = "future", date = "2026-12-27", started = 500L, ended = 600L,
            entries = listOf(entry("Wiosłowanie", 8, 100.0)))
        val summary = requireNotNull(WorkoutCompletionSupport.evaluate(latest, listOf(past, latest, future), SportsData(sets = listOf(currentJournal, pastJournal))))
        assertEquals(2, summary.comparableExercises)
        assertEquals(1, summary.recordExercises)
    }

    @Test fun noKnownLoadNoFabricatedVolumeOrRecordAndNoUnsavedReport() {
        val active = WorkoutSession("active", "2026-12-26", "PULL", 100L,
            listOf(entry("Pompki", 10, 0.0)))
        val saved = active.copy(ended = 500L)
        assertNull(WorkoutCompletionSupport.evaluate(active, listOf(active), SportsData()))
        assertNull(WorkoutCompletionSupport.evaluate(saved, emptyList(), SportsData()))
        val summary = requireNotNull(WorkoutCompletionSupport.evaluate(saved, listOf(saved), SportsData()))
        assertNull(summary.recordedVolumeKg)
        assertEquals(0, summary.comparableExercises)
        assertEquals(0, summary.recordExercises)
    }
    @Test fun weeklyGroupsCountEachRecordedSetOnceAndNeverAssignUnknownOrFutureSetsToMuscles() {
        val row = SportSet("row", "2026-12-22", "Wiosłowanie hantlami", 8, 20.0, 100L)
        val push = SportSet("push", "2026-12-26", "Pompki", 12, 0.0, 200L)
        val plank = SportSet("plank", "2026-12-26", "Plank (60 sekund)", 60, 2.0, 300L)
        val unknown = SportSet("unknown", "2026-12-23", "Inne ćwiczenie", 10, 5.0, 400L)
        val rows = TrainingMapSupport.weeklySets(listOf(row, row, push, plank, unknown,
            row.copy(id = "last-week", date = "2026-12-20"),
            row.copy(id = "future", date = "2026-12-27")), LocalDate.parse("2026-12-26"))
        assertEquals(4, rows.size)
        val groups = TrainingMapSupport.weeklyGroups(rows).associateBy { it.group }
        assertEquals(4, groups.values.sumOf { it.sets })
        assertEquals(160.0, groups.getValue(TrainingMapGroup.BACK).volumeKg!!, 0.001)
        assertNull(groups.getValue(TrainingMapGroup.CHEST).volumeKg)
        assertNull(groups.getValue(TrainingMapGroup.CORE).volumeKg)
        assertEquals(1, groups.getValue(TrainingMapGroup.UNKNOWN).sets)
        assertEquals(50.0, groups.getValue(TrainingMapGroup.UNKNOWN).volumeKg!!, 0.001)
    }
}
