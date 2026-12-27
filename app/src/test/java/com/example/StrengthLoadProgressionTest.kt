package com.example

import com.example.viewmodel.StrengthLoadProgression
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import com.example.viewmodel.WorkoutSetSupport
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class StrengthLoadProgressionTest {
    private val day = LocalDate.parse("2026-12-20")
    private val exercise = "Floor press"

    private fun session(n: Int, kg: Double = 20.0, reps: Int = 9, effort: Int = 6, complete: Boolean = true) =
        WorkoutSession("id$n", day.minusDays((4 - n).toLong()).toString(), "PUSH", n * 10L,
            (1..3).map { WorkoutEntry(exercise, it, reps, kg, complete || it < 3) },
            ended = n * 12L, effort = effort)

    private fun hint(vararg sessions: WorkoutSession, before: Long = Long.MAX_VALUE) =
        StrengthLoadProgression.evaluate(exercise, 3, 8, sessions.toList(), day, before)

    @Test fun twoRecentComparableSessionsWithRepReserveAllowOnlySmallIncrease() {
        val result = hint(session(1), session(2))
        assertEquals(listOf("2026-12-18", "2026-12-17"),
            result.evidence.map { it.day })
        assertEquals(20.0, requireNotNull(result.currentKg), 0.001)
        assertEquals(21.0, requireNotNull(result.ceilingKg), 0.001)
        assertNull(hint(session(1), session(2, reps = 8)).ceilingKg)
        assertNull(hint(session(1), session(2, kg = 25.0)).ceilingKg)
    }

    @Test fun quickAdviceDistinguishesWeightRepProgressionAndHolding() {
        val increase = hint(session(1), session(2))
        assertTrue(increase.quickAdvice.contains("maks. 21 kg"))
        assertTrue(increase.quickAdvice.contains("bez bólu"))
        val repetitions = hint(session(1, reps = 8), session(2, reps = 8))
        assertTrue(repetitions.quickAdvice.contains("+1 powt."))
        assertNull(repetitions.ceilingKg)
        val maintain = hint(session(1), session(2, effort = 8))
        assertTrue(maintain.quickAdvice.contains("Utrzymaj"))
        assertFalse(maintain.quickAdvice.contains("+1"))
        assertNull(maintain.ceilingKg)
        val insufficient = hint(session(1))
        assertTrue(insufficient.quickAdvice.contains("dwa porównywalne"))
        assertNull(insufficient.ceilingKg)
    }

    @Test fun aNewerStandaloneSetBlocksAdviceFromOlderWorkoutHistory() {
        val result = StrengthLoadProgression.evaluate(exercise, 3, 8, listOf(session(1), session(2)), day,
            latestActual = WorkoutSetSupport.PreviousLoad("2026-12-19", 50, 24.0, 9))
        assertEquals("Sprawdź najnowszy zapis", result.action)
        assertNull(result.ceilingKg)
        assertTrue(result.quickAdvice.contains("Utrzymaj"))
        assertFalse(result.quickAdvice.contains("+1"))
        assertTrue(StrengthLoadProgression.aiDraft(exercise, 3, 8, result).contains("Nie proponuj zwiększenia"))
    }

    @Test fun latestHardIncompleteOrUnratedSessionBlocksIncreaseWithoutCherryPicking() {
        for (blocker in listOf(session(3, effort = 8), session(3, effort = 0), session(3, complete = false))) {
            val result = hint(session(1), session(2), blocker)
            assertNull(result.ceilingKg)
            assertEquals(blocker.date, result.evidence.first().day)
        }
        assertNull(hint(session(1, kg = 0.0), session(2, kg = 0.0)).ceilingKg)
        assertNull(hint(session(1), session(2).copy(date = session(1).date)).ceilingKg)
        assertNull(hint(session(1).copy(date = "2026-10-01"), session(2)).ceilingKg)
    }

    @Test fun recoveryWarningCanOnlyVetoProgression() {
        val warning = com.example.viewmodel.SportRecoveryAssessment.Result(
            com.example.viewmodel.SportRecoveryAssessment.Level.CAUTION, "Rozważ odpoczynek.", 3,
            "Sen: krótki", "", 0L, "Krótki sen.")
        val high = hint(session(1), session(2))
        val hold = StrengthLoadProgression.withRecovery(high, warning)
        assertNull(hold.ceilingKg)
        assertTrue(hold.quickAdvice.contains("regenerację"))
        assertTrue(hold.reason.contains("Krótki sen"))
        assertTrue(StrengthLoadProgression.aiDraft(exercise, 3, 8, hold).contains("Nie proponuj zwiększenia"))
        val reps = hint(session(1, reps = 8), session(2, reps = 8))
        assertFalse(StrengthLoadProgression.withRecovery(reps, warning).quickAdvice.contains("+1"))
        val alreadyHold = hint(session(1))
        assertEquals(alreadyHold, StrengthLoadProgression.withRecovery(alreadyHold, warning))
        assertEquals(high, StrengthLoadProgression.withRecovery(high, warning.copy(
            level = com.example.viewmodel.SportRecoveryAssessment.Level.LIMITED)))
    }

    @Test fun fullRecordedRirCanReplaceMissingSessionEffortButUnknownCannot() {
        fun rated(n: Int) = session(n, effort = 0).let { it.copy(entries = it.entries.map { e -> e.copy(rir = 3) }) }
        assertNotNull(hint(rated(1), rated(2)).ceilingKg)
        val partial = rated(2).let { it.copy(entries = it.entries.mapIndexed { i, e -> if (i == 1) e.copy(rir = null) else e }) }
        assertNull(hint(rated(1), partial).ceilingKg)
        assertNull(hint(rated(1), rated(2).copy(effort = 9)).ceilingKg)
    }

    @Test fun activeFutureAndOtherVariantsDoNotCreateProgressionEvidence() {
        val other = session(3).copy(entries = session(3).entries.map { it.copy(exercise = "Wyciskanie młotkowe") })
        val upcoming = session(3).copy(id = "active", ended = 0)
        val tooLate = session(3).copy(id = "late", ended = 999)
        val result = hint(session(1), session(2), other, upcoming, tooLate, before = 40)
        assertEquals(21.0, requireNotNull(result.ceilingKg), 0.001)
        assertEquals(2, result.evidence.size)
        val draft = StrengthLoadProgression.aiDraft(exercise, 3, 8, result)
        assertTrue(draft.contains("20 kg × 9"))
        assertTrue(draft.contains("Nie proponuj więcej niż 21 kg"))
        assertFalse(draft.contains("młotkowe"))
        assertTrue(StrengthLoadProgression.aiDraft(exercise, 3, 8, hint(session(1)))
            .contains("Nie proponuj zwiększenia"))
    }
    @Test fun lowReportedRirBlocksBothWeightAndRepProgressionWhileUnknownRemainsUnknown() {
        val low = session(2).let { it.copy(entries = it.entries.map { row -> row.copy(rir = 1) }) }
        val blocked = hint(session(1), low)
        assertNull(blocked.ceilingKg)
        assertTrue(blocked.reason.contains("mały zapas"))
        assertFalse(blocked.quickAdvice.contains("+1"))
        assertTrue(StrengthLoadProgression.aiDraft(exercise, 3, 8, blocked).contains("RIR 1"))
        val unknown = hint(session(1), session(2))
        assertEquals(21.0, requireNotNull(unknown.ceilingKg), 0.001)
        assertTrue(StrengthLoadProgression.aiDraft(exercise, 3, 8, unknown).contains("RIR nie oceniono"))
        val current = StrengthLoadProgression.evaluate(exercise, 3, 8, listOf(session(1), session(2)), day, currentRir = 0)
        assertNull(current.ceilingKg)
        assertTrue(current.quickAdvice.contains("Mały zapas w tej sesji"))
        val first = StrengthLoadProgression.evaluate(exercise, 3, 8, emptyList(), day)
        assertTrue(first.reason.contains("Nie testuj maksymalnego ciężaru"))
        assertNull(first.ceilingKg)
    }

}
