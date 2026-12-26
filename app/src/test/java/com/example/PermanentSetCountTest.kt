package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PermanentSetCountTest {
    private val today = LocalDate.of(2026, 12, 26)
    private val plan = SportPlan(today.toString(), "PULL — dom", false,
        listOf(PlannedExercise("Przysiad sumo", 4, 10, 60), PlannedExercise("Wiosło", 3, 12, 60)),
        sessionId = "current")

    @Test fun appendPersistsBothSessionAndRecurringRoutineWithoutTouchingHistory() {
        val prior = plan.copy(date = today.minusWeeks(1).toString(), sessionId = "prior")
        val future = plan.copy(date = today.plusWeeks(1).toString(), sessionId = "future")
        val unrelated = future.copy(title = "PUSH — dom", sessionId = "unrelated")
        val differentRoutine = future.copy(exercises = future.exercises.reversed(), sessionId = "different")
        val alreadyDone = future.copy(date = today.plusWeeks(2).toString(), sessionId = "completed")
        val historySession = WorkoutSessionStore.create(alreadyDone, alreadyDone.date, 1000).copy(ended = 2000)
        val workout = WorkoutSessionStore.create(plan, plan.date, 2000)
        val active = workout.copy(entries = workout.entries.mapIndexed { i, entry ->
            if (i == 0) entry.copy(done = true, kg = 15.0) else entry
        })
        val completeSet = SportSet("record", prior.date, "Przysiad sumo", 10, 12.0, 1000)
        val data = SportsData(plans = listOf(prior, plan, future, unrelated, differentRoutine, alreadyDone),
            sets = listOf(completeSet))
        val appended = WorkoutSessionStore.appendSet(active, "Przysiad sumo")
        val revised = PermanentSetCounts.save(data, appended, "Przysiad sumo", listOf(active, historySession), today)
        assertEquals(listOf(4,5,5,4,3,4), revised.plans.map { it.exercises.first().sets })
        assertEquals(data.sets, revised.sets)
        assertEquals(active.entries, appended.entries.dropLast(1))
        assertEquals(5, appended.entries.last().number)
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        SportsSupport.write(context, data)
        WorkoutSessionStore.write(context, listOf(historySession, active))
        WorkoutSessionStore.writeWithSports(context, listOf(historySession, appended), revised)
        val reloaded = SportsSupport.read(context)
        assertEquals(revised, reloaded)
        assertEquals(listOf(historySession, appended), WorkoutSessionStore.read(context))
        val newTemplate = ImportedWorkoutTemplate(plan.title, plan.exercises)
        val savedTemplate = PermanentSetCounts.applyTemplates(reloaded.permanentSetCounts, listOf(newTemplate)).single()
        assertEquals(5, savedTemplate.exercises.first().sets)
        val preview = TrainingTemplateWeeks.preview(listOf(savedTemplate), today.plusWeeks(3), 1, reloaded.plans)
        val futurePlan = TrainingTemplateWeeks.apply(reloaded, preview).plans.last()
        assertEquals(5, WorkoutSessionStore.create(futurePlan, futurePlan.date)
            .entries.count { it.exercise == "Przysiad sumo" })
    }

    @Test fun changedExerciseDoesNotModifyAnUnrelatedPlanAndOldDataStillDecodes() {
        val active = WorkoutSessionStore.create(plan, plan.date, 2000)
        val renamed = active.copy(entries = active.entries.map {
            if (it.exercise == "Przysiad sumo") it.copy(exercise = "Inne ćwiczenie") else it
        })
        val data = SportsData(plans = listOf(plan))
        val extra = WorkoutSessionStore.appendSet(renamed, "Inne ćwiczenie")
        assertEquals(data, PermanentSetCounts.save(data, extra, "Inne ćwiczenie", listOf(renamed), today))
        assertTrue(SportsSupport.decode("""{"plans":[]}""").permanentSetCounts.isEmpty())
        assertFalse(PermanentSetCounts.canSave(data, renamed, "Inne ćwiczenie"))
    }
}
