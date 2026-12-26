package com.example

import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WorkoutSessionAdjustmentsTest {
    private val completed = WorkoutEntry("Przysiad", 1, 10, 15.0, true)
    private val active = WorkoutSession("active", "2026-12-26", "LEGS", 1000L, listOf(
        completed,
        WorkoutEntry("Przysiad", 2, 10, 15.0, false),
        WorkoutEntry("Most", 1, 8, 12.0, false),
        WorkoutEntry("Wykrok", 1, 10, 10.0, false),
        completed.copy(number = 3),
        WorkoutEntry("Wykrok", 2, 10, 10.0, false),
    ), plannedSessionId = "plan")

    @Test fun movesOnlyUnstartedExerciseGroupsAndKeepsActualSetOrder() {
        val adjusted = WorkoutSessionAdjustments.apply(active, "Wykrok", WorkoutSessionEdit.MOVE_EARLIER)
        assertEquals(listOf("Przysiad", "Wykrok", "Most"), adjusted.entries.map { it.exercise }.distinct())
        assertEquals(active.entries.toSet(), adjusted.entries.toSet())
        assertEquals(active.entries.filter { it.done }, adjusted.entries.filter { it.done })
        assertFalse(WorkoutSessionAdjustments.canApply(active, "Przysiad", WorkoutSessionEdit.MOVE_LATER))
        assertEquals("plan", adjusted.plannedSessionId)
        assertEquals(active.started, adjusted.started)
    }

    @Test fun shorteningKeepsActualSetsAndNeverAllowsAnEmptySessionOrFinishedEdit() {
        val adjusted = WorkoutSessionAdjustments.apply(active, "Wykrok", WorkoutSessionEdit.REMOVE_LAST_PENDING)
        assertEquals(listOf(1), adjusted.entries.filter { it.exercise == "Wykrok" }.map { it.number })
        val skipped = WorkoutSessionAdjustments.apply(adjusted, "Przysiad", WorkoutSessionEdit.SKIP_PENDING)
        assertEquals(active.entries.filter { it.done }, skipped.entries.filter { it.done })
        assertTrue(skipped.entries.none { it.exercise == "Przysiad" && !it.done })
        val last = active.copy(entries = listOf(active.entries[1]))
        assertFalse(WorkoutSessionAdjustments.canApply(last, "Przysiad", WorkoutSessionEdit.SKIP_PENDING))
        assertFalse(WorkoutSessionAdjustments.canApply(last, "Przysiad", WorkoutSessionEdit.REMOVE_LAST_PENDING))
        assertFalse(WorkoutSessionAdjustments.canApply(active.copy(ended = 2000L), "Most", WorkoutSessionEdit.SKIP_PENDING))
    }

    @Test fun adjustedSessionRoundTripsWithoutChangingPlanOrHistory() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("FITMangoUsability", 0)
        prefs.edit().clear().commit()
        val plan = SportPlan(active.date, active.title, false,
            listOf(PlannedExercise("Przysiad", 3, 10), PlannedExercise("Most", 1, 8),
                PlannedExercise("Wykrok", 2, 10)), sessionId = "plan")
        val data = SportsData(plans = listOf(plan))
        SportsSupport.write(context, data)
        val history = active.copy(id = "history", ended = 2_000L, entries = listOf(completed))
        val adjusted = WorkoutSessionAdjustments.apply(active, "Wykrok", WorkoutSessionEdit.SKIP_PENDING)
        WorkoutSessionStore.write(context, listOf(history, adjusted))
        assertEquals(listOf(history, adjusted), WorkoutSessionStore.read(context))
        assertEquals(data, SportsSupport.read(context))
    }
}
