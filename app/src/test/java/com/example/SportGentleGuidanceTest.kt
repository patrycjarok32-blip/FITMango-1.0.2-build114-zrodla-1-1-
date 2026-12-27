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
    private fun night(daysAgo: Long, minutes: Long = 300) =
        ActivityDay(today.minusDays(daysAgo).toString(), sleepMinutes = minutes)
    private fun completed(daysAgo: Long, effort: Int, done: Boolean = true): WorkoutSession {
        val started = today.minusDays(daysAgo).atTime(9, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return WorkoutSession("done-$daysAgo-$effort", today.minusDays(daysAgo).toString(),
            "Trening", started, listOf(WorkoutEntry("Pompki", 1, 8, 0.0, done)), ended = started + 1800000, effort = effort)
    }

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

    @Test fun repeatedCurrentShortNightsCanSuggestLighterWeekWithoutChangingPlans() {
        val data = SportsData(plans = listOf(plan("Pompki")), daily = listOf(night(0), night(2), night(6)))
        val before = data.copy()
        val suggestion = SportRecoveryAssessment.lighterWeek(data, today)!!
        assertTrue(suggestion.evidence.contains("3 z 3"))
        assertTrue(suggestion.advice.contains("Plan pozostaje bez zmian"))
        assertEquals(before, data)
        // A newer positive note and old/future adverse observations do not mean fatigue now.
        assertNull(SportRecoveryAssessment.lighterWeek(data.copy(
            daily = listOf(night(0, 480), night(2), night(3), night(5))), today))
        assertNull(SportRecoveryAssessment.lighterWeek(data.copy(
            daily = listOf(night(2), night(3), night(5), night(-1))), today))
        assertNull(SportRecoveryAssessment.lighterWeek(data.copy(daily = listOf(night(0))), today))
    }

    @Test fun currentShortNightsAndRecordedHardEffortAreBothNeededForShorterEvidenceWindow() {
        val notes = SportsData(daily = listOf(night(0), night(1)))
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
