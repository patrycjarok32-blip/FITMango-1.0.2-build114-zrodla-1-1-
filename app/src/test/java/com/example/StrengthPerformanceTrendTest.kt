package com.example

import com.example.viewmodel.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class StrengthPerformanceTrendTest {
    private val today = LocalDate.parse("2026-12-26")
    private val now = Instant.parse("2026-12-26T12:00:00Z")

    private fun session(offset: Long, reps: Int, kg: Double = 20.0, effort: Int = 0,
        rir: Int? = null, name: String = "Wiosłowanie", sets: Int = 3): WorkoutSession {
        val date = today.minusDays(offset)
        val start = date.atTime(9, 0).toInstant(ZoneOffset.UTC)
        return WorkoutSession("id-$offset", date.toString(), "PULL — dom", start.toEpochMilli(),
            (1..sets).map { WorkoutEntry(name, it, reps, kg, true, rir) },
            ended = start.plusSeconds(2400).toEpochMilli(), effort = effort, plannedSessionId = "plan-$offset")
    }
    private fun sessions() = listOf(session(21, 10), session(14, 10), session(7, 8), session(1, 7))
    private fun plans(rows: List<WorkoutSession>, target: Int = 10) = rows.map {
        SportPlan(it.date, it.title, false, listOf(PlannedExercise("Wiosłowanie", 3, target)),
            sessionId = it.plannedSessionId)
    }
    private fun data(rows: List<WorkoutSession>, sleep: Long = 390L) = SportsData(
        plans = plans(rows), daily = listOf(ActivityDay(today.toString(), sleepMinutes = sleep, readAt = now.toEpochMilli())))
    private fun trend(data: SportsData, rows: List<WorkoutSession>) =
        StrengthPerformanceTrend.declines(data, today, rows, now, ZoneOffset.UTC)
    private fun advice(data: SportsData, rows: List<WorkoutSession>) =
        SportRecoveryAssessment.lighterWeek(data, today, rows, now = now, zone = ZoneOffset.UTC)

    @Test fun twiceLowerAtSamePlanAndWeightsWithShortSleepShowsRealRepsAndOptionalAdvice() {
        val rows = sessions()
        val recorded = data(rows)
        val decline = trend(recorded, rows).single()
        assertEquals(30, decline.referenceReps)
        assertEquals(24, decline.previousReps)
        assertEquals(21, decline.latestReps)
        val suggestion = advice(recorded, rows)!!
        assertTrue(suggestion.evidence.contains("Wiosłowanie: 30 → 24 → 21 powt."))
        assertTrue(suggestion.evidence.contains("sen", ignoreCase = true) ||
            suggestion.evidence.contains("snu", ignoreCase = true))
        assertTrue(suggestion.advice.contains("Plan pozostaje bez zmian"))
        assertEquals(plans(rows), recorded.plans)
        assertEquals(sessions(), rows)
    }

    @Test fun performanceAloneWithNoRecoverySignalDoesNotSuggestLighterWeek() {
        val rows = sessions()
        assertEquals(1, trend(data(rows, 480L), rows).size)
        assertNull(advice(data(rows, 480L), rows))
        assertNull(advice(SportsData(plans = plans(rows)), rows))
    }

    @Test fun oneBadSessionOrImprovingResultOrVariableEarlierBaselineDoesNotFlag() {
        val one = listOf(session(21, 10), session(14, 10), session(7, 10), session(1, 7))
        val improving = listOf(session(21, 10), session(14, 10), session(7, 7), session(1, 8))
        val unstable = listOf(session(21, 13), session(14, 10), session(7, 8), session(1, 7))
        for (rows in listOf(one, improving, unstable)) {
            assertTrue(trend(data(rows), rows).isEmpty())
            assertNull(advice(data(rows), rows))
        }
    }

    @Test fun changedWeightsOrFewerSetsOrIncompleteRowsOrReplacementExercisesAreNotComparable() {
        val first = sessions().dropLast(1)
        val incomplete = session(1, 7).let { it.copy(entries = it.entries.mapIndexed { i, e ->
            if (i == 2) e.copy(done = false) else e
        }) }
        for (latest in listOf(session(1, 7, kg = 15.0), session(1, 7, sets = 2),
            incomplete, session(1, 7, name = "Wiosłowanie jednorącz"))) {
            val rows = first + latest
            assertTrue(trend(data(rows), rows).isEmpty())
            assertNull(advice(data(rows), rows))
        }
    }

    @Test fun plannedDeloadChangedRepTargetOrDeliberatePacingIsNotLossOfForm() {
        val rows = sessions()
        val changedTarget = plans(rows).mapIndexed { i, plan ->
            if (i == 3) plan.copy(exercises = listOf(PlannedExercise("Wiosłowanie", 3, 7))) else plan
        }
        val changedRest = plans(rows).mapIndexed { i, plan ->
            if (i == 3) plan.copy(exercises = listOf(PlannedExercise("Wiosłowanie", 3, 10, 45))) else plan
        }
        val explicitDeload = plans(rows).mapIndexed { i, plan ->
            if (i == 3) plan.copy(description = "Deload") else plan
        }
        val pacing = plans(rows, target = 7)
        for (plan in listOf(changedTarget, changedRest, explicitDeload, pacing)) {
            val recorded = data(rows).copy(plans = plan)
            assertTrue(trend(recorded, rows).isEmpty())
            assertNull(advice(recorded, rows))
        }
    }

    @Test fun deliberatelyLowerEffortOrLargeReserveDoesNotFlagEvenIfSleepIsShort() {
        val reduced = listOf(session(21, 10, effort = 8), session(14, 10, effort = 8),
            session(7, 8, effort = 5), session(1, 7, effort = 5))
        val reserved = sessions().mapIndexed { index, row ->
            if (index >= 2) row.copy(entries = row.entries.map { it.copy(rir = 4) }) else row
        }
        for (rows in listOf(reduced, reserved)) {
            assertTrue(trend(data(rows), rows).isEmpty())
            assertNull(advice(data(rows), rows))
        }
    }

    @Test fun noHistoricalPlanRequiresTwoConcreteHighEffortRecordsRatherThanGuessingTargets() {
        val rows = sessions()
        assertTrue(trend(SportsData(), rows).isEmpty())
        val one = rows.dropLast(1) + session(1, 7, effort = 9)
        assertTrue(trend(SportsData(), one).isEmpty())
        val hard = rows.take(2) + listOf(session(7, 8, effort = 9), session(1, 7, rir = 1))
        assertTrue(trend(SportsData(), hard).single().recentHighEffort)
        assertTrue(advice(SportsData(), hard)!!.evidence.contains("duży wysiłek lub mały zapas"))
    }

    @Test fun futureUnfinishedOldAndSameDayDuplicateWorkoutsDoNotSupplySecondBadDay() {
        val rows = sessions()
        val base = rows.take(2) + session(7, 10)
        val future = session(-1, 7)
        val open = session(1, 7).copy(ended = 0L)
        assertTrue(trend(data(base), base + future + open).isEmpty())
        val old = listOf(session(60, 10), session(50, 10), session(7, 8), session(1, 7))
        assertTrue(trend(data(old), old).isEmpty())
        val duplicate = listOf(rows[0], rows[1], rows[3], rows[3].copy(id = "second"))
        assertTrue(trend(data(rows), duplicate).isEmpty())
        assertEquals(trend(data(rows), rows), trend(data(rows), rows + rows.last()))
    }

    @Test fun unweightedExerciseAndInvalidRepeatedSetNumberDoNotFlag() {
        val bodyweight = sessions().map { row -> row.copy(entries = row.entries.map { it.copy(kg = 0.0) }) }
        val invalid = sessions().mapIndexed { i, row ->
            if (i == 3) row.copy(entries = row.entries.map { it.copy(number = 1) }) else row
        }
        assertTrue(trend(data(bodyweight), bodyweight).isEmpty())
        assertTrue(trend(data(invalid), invalid).isEmpty())
    }

    @Test fun previousIndependentSleepRuleIsPreserved() {
        val tired = SportsData(daily = (0L..2L).map {
            ActivityDay(today.minusDays(it).toString(), sleepMinutes = 300L)
        })
        assertTrue(advice(tired, emptyList())!!.evidence.contains("krótki sen w 3"))
    }
}
