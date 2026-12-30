package com.example

import com.example.ui.components.MangoStrengthSessionCue
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class MangoStrengthSessionCueTest {
    private val day = LocalDate.parse("2026-12-28")
    private val exercise = "Floor press"
    private val plan = SportPlan(day.toString(), "PUSH", false, listOf(PlannedExercise(exercise, 2, 8)))
    private fun session(id: String, offset: Long, time: Long, kg: Double, done: Boolean = true) =
        WorkoutSession(id, day.minusDays(offset).toString(), "PUSH", time - 1,
            (1..2).map { WorkoutEntry(exercise, it, 9, kg, done) }, ended = time, effort = 5)

    private fun recovery(choice: SportRecoveryAssessment.Recommendation) =
        SportRecoveryAssessment.Result(
            when (choice) {
                SportRecoveryAssessment.Recommendation.LIGHT, SportRecoveryAssessment.Recommendation.REST ->
                    SportRecoveryAssessment.Level.CAUTION
                SportRecoveryAssessment.Recommendation.UNKNOWN -> SportRecoveryAssessment.Level.LIMITED
                else -> SportRecoveryAssessment.Level.NO_CLEAR_WARNING
            }, choice.advice, 0, "Sen", "Trening", 1,
            cautionReason = if (choice == SportRecoveryAssessment.Recommendation.REST) "Krótki zapis snu." else null,
            recommendation = choice)

    @Test fun noRecoveryDoesNotInventWeightOrSuggestIncrease() {
        val unknown = recovery(SportRecoveryAssessment.Recommendation.UNKNOWN)
        val noHistory = MangoStrengthSessionCue.before(plan, day, day, emptyList(), SportsData(), unknown, 1000)!!
        assertTrue(noHistory.contains("Brak pełnych danych"))
        val history = listOf(session("older", 3, 100, 12.5), session("not-done", 1, 300, 99.0, false))
        val withHistory = MangoStrengthSessionCue.before(plan, day, day, history, SportsData(), unknown, 1000)!!
        assertTrue(withHistory.contains("ostatnio 12,5 kg × 9"))
        assertTrue(withHistory.contains("bez podwyżki"))
        assertFalse(withHistory.contains("99"))
    }

    @Test fun recoveryWarningVetoesProgressEvenWithComparableSessions() {
        val history = listOf(session("a", 4, 100, 20.0), session("b", 2, 200, 20.0))
        val rest = MangoStrengthSessionCue.before(plan, day, day, history, SportsData(),
            recovery(SportRecoveryAssessment.Recommendation.REST), 1000)!!
        val light = MangoStrengthSessionCue.before(plan, day, day, history, SportsData(),
            recovery(SportRecoveryAssessment.Recommendation.LIGHT), 1000)!!
        assertTrue(rest.contains("Rozważ odpoczynek"))
        assertTrue(rest.contains("Krótki zapis snu."))
        assertTrue(light.contains("bez zwiększania"))
        assertFalse(rest.contains("21 kg"))
        assertFalse(light.contains("21 kg"))
    }

    @Test fun normalRecoveryUsesExistingConservativeRulesAndNewerJournalCannotBeIgnored() {
        val history = listOf(session("a", 4, 100, 20.0), session("b", 2, 200, 20.0))
        val normal = recovery(SportRecoveryAssessment.Recommendation.NORMAL)
        val cue = MangoStrengthSessionCue.before(plan, day, day, history, SportsData(), normal, 1000)!!
        assertTrue(cue.contains("maks. 21 kg"))
        val data = SportsData(sets = listOf(SportSet("new", day.minusDays(1).toString(), exercise, 8, 18.0, 300)))
        val newer = MangoStrengthSessionCue.before(plan, day, day, history, data, normal, 1000)!!
        assertTrue(newer.contains("najnowszy zapis wymaga porównania"))
        assertFalse(newer.contains("maks. 21 kg"))
    }

    @Test fun oldOrRestPlansAndPostStrengthAdviceKeepRestOptionalWithoutPrecisePercentages() {
        assertNull(MangoStrengthSessionCue.before(plan.copy(rest = true), day, day, emptyList(), SportsData(), null))
        assertTrue(MangoStrengthSessionCue.before(plan, day.plusDays(1), day, emptyList(), SportsData(), null)!!
            .contains("w dniu treningu"))
        val hard = PostStrengthTreadmill.suggestGuided(PostStrengthTreadmill.Focus.LOWER_OR_FULL, 9)
        val easy = PostStrengthTreadmill.suggestGuided(PostStrengthTreadmill.Focus.UPPER, 3)
        assertTrue(MangoStrengthSessionCue.after(hard).contains("odpoczynek"))
        assertTrue(MangoStrengthSessionCue.after(easy).contains("Możesz też odpocząć"))
        assertFalse(MangoStrengthSessionCue.after(hard).contains("%"))
    }
}
