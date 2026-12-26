package com.example

import com.example.viewmodel.PlannedExercise
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportSet
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import com.example.viewmodel.WorkoutSetSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutSetSupportTest {
    private val session = WorkoutSession("workout", "2026-12-04", "PULL", 500L, emptyList(), plannedSessionId = "exact")

    @Test fun lastLoadReadsEarlierSameDayAndDoesNotUseCurrentOrFutureWorkout() {
        fun row(id: String, date: String, time: Long, exercise: String = "Wiosłowanie") =
            SportSet(id, date, exercise, 10, 24.0, time)
        val earlierSameDay = row("same-day", session.date, 450)
        val data = SportsData(sets = listOf(
            row("yesterday", "2026-12-03", 430),
            earlierSameDay,
            row("other-exercise", session.date, 470, "Przysiad"),
            row("current", session.date, 500),
            row("later", session.date, 800)
        ))
        assertEquals(earlierSameDay, WorkoutSetSupport.lastKnownSet(data, " wiosłowanie ", session))
        assertNull(WorkoutSetSupport.lastKnownSet(data, "Wyciskanie", session))
    }

    @Test fun lastActualLoadUsesCompletedExactExerciseAndLastSetWhenExportTimestampsTie() {
        val workout = session.copy(id = "past", date = "2026-12-03", started = 100, ended = 300,
            entries = listOf(WorkoutEntry("Wiosłowanie", 1, 10, 20.0, true),
                WorkoutEntry("Wiosłowanie", 2, 9, 24.0, true),
                WorkoutEntry("Wiosłowanie", 3, 10, 28.0, false),
                WorkoutEntry("Wiosłowanie sztangą", 1, 10, 30.0, true)))
        val journal = SportsData(sets = listOf(SportSet("journal", workout.date, "Wiosłowanie", 10, 20.0, 300)))
        val prior = WorkoutSetSupport.previousActualLoad(journal, listOf(workout, session, workout.copy(id = "future",
            started = 600, ended = 800)), "Wiosłowanie", session)
        assertEquals(24.0, requireNotNull(prior).kg, 0.0)
        assertEquals(9, prior?.reps)
        assertEquals("past", prior?.workoutId)
        assertNull(WorkoutSetSupport.previousActualLoad(journal, listOf(workout), "Wiosłowanie hantlami", session))
        val newer = journal.copy(sets = journal.sets + SportSet("new", session.date, "Wiosłowanie", 8, 25.0, 450))
        val latest = WorkoutSetSupport.previousActualLoad(newer, listOf(workout), "Wiosłowanie", session)
        assertEquals(25.0, requireNotNull(latest).kg, 0.0)
        assertNull(latest?.workoutId)
    }

    @Test fun activeGoalKeepsExactRoutineRepsAndCurrentExtraSets() {
        val exact = SportPlan(session.date, session.title, false, listOf(PlannedExercise("Wiosłowanie", 3, 8)), sessionId = "exact")
        val other = exact.copy(sessionId = "other", exercises = listOf(PlannedExercise("Wiosłowanie", 3, 12)))
        val active = session.copy(entries = (1..4).map {
            WorkoutEntry("Wiosłowanie", it, 10, 20.0, it == 1)
        })
        val goal = WorkoutSetSupport.activeGoal(SportsData(plans = listOf(other, exact)), active, "Wiosłowanie")
        assertEquals(4, goal.sets)
        assertEquals(8, goal.reps)
        assertEquals(10, WorkoutSetSupport.activeGoal(SportsData(plans = listOf(other)), active, "Wiosłowanie").reps)
    }

    @Test fun restUsesExactSessionInsteadOfOtherWorkoutOnSameDay() {
        val plans = listOf(
            SportPlan(session.date, session.title, false, listOf(PlannedExercise("Wiosłowanie", 3, 10, 45)), sessionId = "other"),
            SportPlan(session.date, session.title, false, listOf(PlannedExercise("Wiosłowanie", 3, 10, 90)), sessionId = "exact")
        )
        val sports = SportsData(plans = plans)
        assertEquals(90, WorkoutSetSupport.restSeconds(sports, session, "Wiosłowanie"))
        assertEquals(60, WorkoutSetSupport.restSeconds(sports, session.copy(plannedSessionId = ""), "Wiosłowanie"))
        assertEquals(60, WorkoutSetSupport.restSeconds(sports, session, "Przysiad"))
    }

    @Test fun deadlineAccountsForTimeElapsedWhileScreenWasNotComposed() {
        assertEquals(90, WorkoutSetSupport.remainingSeconds(91_000, 1_000))
        assertEquals(30, WorkoutSetSupport.remainingSeconds(91_000, 61_100))
        assertEquals(1, WorkoutSetSupport.remainingSeconds(91_000, 90_999))
        assertEquals(0, WorkoutSetSupport.remainingSeconds(91_000, 94_000))
    }
}
