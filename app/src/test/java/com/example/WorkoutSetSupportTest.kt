package com.example

import com.example.viewmodel.PlannedExercise
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportSet
import com.example.viewmodel.SportsData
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
