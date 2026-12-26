package com.example

import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test

class PostWorkoutCoachSupportTest {
    private val name = "Wiosłowanie"
    private val earlier = WorkoutSession("earlier", "2026-12-22", "PULL", 100L,
        listOf(WorkoutEntry(name, 1, 9, 20.0, true, rir = 2)), ended = 200L, effort = 5)
    private val current = WorkoutSession("saved", "2026-12-26", "PULL", 300L,
        listOf(WorkoutEntry(name, 1, 9, 20.0, true, rir = 2)), ended = 400L, effort = 6,
        plannedSessionId = "plan")
    private val plan = SportPlan(current.date, current.title, false,
        listOf(PlannedExercise(name, 1, 8)), sessionId = "plan")
    private val data = SportsData(plans = listOf(plan),
        availableExerciseLoads = mapOf("wiosłowanie" to listOf(20.0, 20.5, 25.0)))

    @Test fun exactComparableLoadAndAvailableStepUseJustSavedSessionNotFutureHistory() {
        val unrelated = earlier.copy(id = "different", entries = listOf(WorkoutEntry("Wiosłowanie sztangą", 1, 9, 40.0, true)))
        val differentReps = earlier.copy(id = "reps", date = "2026-12-19", started = 20L, ended = 50L, entries = listOf(WorkoutEntry(name, 1, 8, 50.0, true)))
        val future = earlier.copy(id = "future", started = 500, ended = 600,
            entries = listOf(WorkoutEntry(name, 1, 9, 80.0, true)))
        val history = listOf(earlier, current, unrelated, differentReps, future)
        val result = requireNotNull(PostWorkoutCoachSupport.evaluate(current, history, data))
        val comparison = result.comparisons.single()
        assertEquals(9, comparison.reps)
        assertEquals(20.0, comparison.previousKg, 0.0)
        assertEquals(20.0, comparison.currentKg, 0.0)
        assertEquals(20.5, result.advice.single().hint.ceilingKg!!, 0.0)
        assertEquals(listOf(current.date, earlier.date), result.advice.single().hint.evidence.map { it.day })
        assertNull(PostWorkoutCoachSupport.evaluate(current.copy(ended = 0), history, data))
    }

    @Test fun guardNeverIncreasesWithMissingGoalLowReserveHardEffortOrUnavailableStep() {
        fun ceiling(saved: WorkoutSession, sports: SportsData = data) =
            requireNotNull(PostWorkoutCoachSupport.evaluate(saved, listOf(earlier, saved), sports)).advice.single().hint.ceilingKg

        assertNull(ceiling(current, data.copy(plans = emptyList())))
        val ambiguous = requireNotNull(PostWorkoutCoachSupport.evaluate(current,
            listOf(earlier, earlier.copy(id = "other", entries = earlier.entries.map { it.copy(kg = 30.0) }), current), data))
        assertNull(ambiguous.advice.single().hint.ceilingKg)
        assertNull(ceiling(current.copy(entries = current.entries.map { it.copy(rir = 1) })))
        assertNull(ceiling(current.copy(effort = 8)))
        assertNull(ceiling(current.copy(effort = 0)))
        assertNull(ceiling(current, data.copy(availableExerciseLoads = mapOf("wiosłowanie" to listOf(20.0, 25.0)))))
        assertNull(ceiling(current, data.copy(plans = listOf(plan.copy(exercises = listOf(PlannedExercise(name, 2, 8)))))))
        val goalMet = current.copy(entries = current.entries.map { it.copy(reps = 8) })
        val advice = requireNotNull(PostWorkoutCoachSupport.evaluate(goalMet, listOf(earlier, goalMet), data)).advice.single().hint
        assertNull(advice.ceilingKg)
        assertTrue(advice.quickAdvice.contains("+1 powt."))
    }

    @Test fun timedUnknownLoadAndCurrentJournalAreNeverMisrepresentedAsProgress() {
        val saved = current.copy(entries = listOf(
            WorkoutEntry(name, 1, 9, 15.0, true),
            WorkoutEntry("Plank (60 sekund)", 1, 60, 10.0, true),
            WorkoutEntry("Pompki", 1, 8, 0.0, true)))
        val currentJournal = SportSet("just-saved", current.date, name, 9, 10.0, current.ended)
        val old = earlier.copy(entries = earlier.entries + WorkoutEntry("Plank (60 sekund)", 1, 60, 5.0, true) +
            WorkoutEntry("Pompki", 1, 8, 0.0, true))
        val result = requireNotNull(PostWorkoutCoachSupport.evaluate(saved, listOf(old, saved),
            data.copy(sets = listOf(currentJournal))))
        assertEquals(name, result.comparisons.single().exercise)
        assertEquals(20.0, result.comparisons.single().previousKg, 0.0)
        assertEquals(15.0, result.comparisons.single().currentKg, 0.0)
        assertTrue(result.advice.none { it.hint.ceilingKg != null || it.exercise.contains("Plank") })
    }
}
