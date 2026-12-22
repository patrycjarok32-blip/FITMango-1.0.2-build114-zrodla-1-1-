package com.example

import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SportTodaySupportTest {
    private val today = LocalDate.parse("2026-12-04")
    private val pull = SportPlan(today.toString(), "PULL", false,
        listOf(PlannedExercise("Wiosłowanie", 3, 10)), sessionId = "pull")
    private val run = SportPlan(today.toString(), "Long Run", false, category = "Cardio", sessionId = "run")
    private val stretch = SportPlan(today.toString(), "Stretching", false, category = "Mobilność i stretching")
    private val rest = SportPlan(today.toString(), "Odpoczynek", true)

    @Test fun nextSessionSkipsCompletedButAllTodaySessionsRemainInOrder() {
        val finished = WorkoutSession("w1", today.toString(), pull.title, 1, emptyList(), 2, plannedSessionId = "pull")
        val otherDay = run.copy(date = today.plusDays(1).toString())
        val view = SportTodaySupport.build(today, SportsData(plans = listOf(rest, pull, run, stretch, otherDay)), listOf(finished))
        assertEquals(listOf("pull", "run", "legacy:2"), view.sessions.map { it.key })
        assertEquals(listOf(TodaySessionKind.STRENGTH, TodaySessionKind.RUN, TodaySessionKind.MOBILITY), view.sessions.map { it.kind })
        assertEquals(listOf(TodaySessionStatus.COMPLETE, TodaySessionStatus.PLANNED, TodaySessionStatus.PLANNED), view.sessions.map { it.status })
        assertEquals("run", view.nextSession?.key)
    }

    @Test fun keepsAnUnfinishedWorkoutAvailableEvenAcrossMidnight() {
        val startedYesterday = WorkoutSession("w1", today.minusDays(1).toString(), "PUSH", 1, emptyList())
        val view = SportTodaySupport.build(today, SportsData(plans = listOf(run)), listOf(startedYesterday))
        assertEquals(startedYesterday, view.activeWorkout)
        assertEquals("run", view.nextSession?.key)
    }

    @Test fun exposesRestWithoutPresentingItAsATrainableSession() {
        val view = SportTodaySupport.build(today, SportsData(plans = listOf(rest)), emptyList())
        assertTrue(view.isRestDay)
        assertTrue(view.sessions.isEmpty())
        assertNull(view.nextSession)
    }

    @Test fun postStrengthShortcutRequiresTheLatestCompletedSessionWithRecordedSetsToday() {
        val record = WorkoutSession("done", today.toString(), "PULL", 10,
            listOf(WorkoutEntry("Floor press", 1, 8, 20.0, true)), ended = 100)
        val newer = record.copy(id = "latest", ended = 200)
        val history = listOf(record, newer, record.copy(id = "yesterday", date = today.minusDays(1).toString(), ended = 400),
            record.copy(id = "unfinished", ended = 0), record.copy(id = "empty", ended = 300, entries = emptyList()),
            record.copy(id = "undone", ended = 500, entries = record.entries.map { it.copy(done = false) }))
        assertEquals(newer, SportTodaySupport.latestCompletedStrength(today, history))
        assertNull(SportTodaySupport.latestCompletedStrength(today.plusDays(1), history))
    }

}
