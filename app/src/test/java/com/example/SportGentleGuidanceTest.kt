package com.example

import com.example.ui.components.WarmupGuideSupport
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SportGentleGuidanceTest {
    private val today = LocalDate.parse("2026-12-26")
    private fun plan(vararg names: String) = SportPlan(today.toString(), "Własny trening", false,
        names.map { PlannedExercise(it, 3, 10) }, sessionId = "workout")
    private fun note(daysAgo: Long, energy: Int = 2, fatigue: Int = 4) =
        RecoveryCheck(today.minusDays(daysAgo).toString(), energy, fatigue)
    private fun completed(daysAgo: Long, effort: Int, done: Boolean = true) =
        WorkoutSession("done-$daysAgo-$effort", today.minusDays(daysAgo).toString(),
            "Trening", 100, listOf(WorkoutEntry("Pompki", 1, 8, 0.0, done)), ended = 200, effort = effort)

    @Test fun warmupFollowsActualExercisesRatherThanTheSessionTitle() {
        val legs = WarmupGuideSupport.guide(plan("Goblet squat", "Glute bridge").copy(title = "PUSH"))!!
        val upper = WarmupGuideSupport.guide(plan("Floor press", "Wiosłowanie hantlami").copy(title = "LEGS"))!!
        val mixed = WarmupGuideSupport.guide(plan("Pompki", "Przysiad"))!!
        val unknown = WarmupGuideSupport.guide(plan("Własna nieznana nazwa"))!!
        assertEquals(WarmupGuideSupport.Focus.LOWER, legs.focus)
        assertEquals(WarmupGuideSupport.Focus.UPPER, upper.focus)
        assertEquals(WarmupGuideSupport.Focus.GENERAL, mixed.focus)
        assertEquals(WarmupGuideSupport.Focus.GENERAL, unknown.focus)
        listOf(legs, upper, mixed, unknown).forEach { guide ->
            assertEquals(5, guide.minutes)
            assertEquals(3, guide.steps.size)
        }
        assertNull(WarmupGuideSupport.guide(plan().copy(rest = true)))
        assertEquals(WarmupGuideSupport.Focus.CARDIO, WarmupGuideSupport.guide(
            SportPlan(today.toString(), "Bieg spokojny", false, category = "Cardio"))!!.focus)
        assertEquals(WarmupGuideSupport.Focus.MOBILITY, WarmupGuideSupport.guide(
            SportPlan(today.toString(), "Stretching", false, category = "Mobilność i stretching"))!!.focus)
    }

    @Test fun repeatedCurrentAdverseNotesCanSuggestLighterWeekWithoutChangingPlans() {
        val data = SportsData(plans = listOf(plan("Pompki")), recovery = listOf(note(0), note(2), note(6)))
        val before = data.copy()
        val suggestion = SportRecoveryAssessment.lighterWeek(data, today)!!
        assertTrue(suggestion.evidence.contains("3 z 3"))
        assertTrue(suggestion.advice.contains("plan pozostaje bez zmian"))
        assertEquals(before, data)
        // A newer positive note and old/future adverse observations do not mean fatigue now.
        assertNull(SportRecoveryAssessment.lighterWeek(data.copy(
            recovery = listOf(note(0, 5, 1), note(2), note(3), note(5))), today))
        assertNull(SportRecoveryAssessment.lighterWeek(data.copy(
            recovery = listOf(note(2), note(3), note(5), note(-1))), today))
        assertNull(SportRecoveryAssessment.lighterWeek(data.copy(recovery = listOf(note(0))), today))
    }

    @Test fun currentNotesAndRecordedHardEffortAreBothNeededForShorterEvidenceWindow() {
        val notes = SportsData(recovery = listOf(note(0), note(1)))
        val hard = listOf(completed(1, 8), completed(2, 9))
        val suggestion = SportRecoveryAssessment.lighterWeek(notes, today, hard)!!
        assertTrue(suggestion.evidence.contains("8–10/10"))
        assertTrue(suggestion.evidence.contains("2 dniach"))
        assertNull(SportRecoveryAssessment.lighterWeek(SportsData(), today, hard))
        assertNull(SportRecoveryAssessment.lighterWeek(notes, today, listOf(
            completed(1, 8), completed(2, 9, done = false), completed(3, 0), completed(-1, 10))))
        assertNull(SportRecoveryAssessment.lighterWeek(notes, today, listOf(completed(1, 8), completed(1, 9))))
    }
}
