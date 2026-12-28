package com.example
import com.example.viewmodel.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test
class SportRecoveryAssessmentTest {
    private val today = LocalDate.parse("2026-12-26")
    private val now = Instant.parse("2026-12-26T12:00:00Z")
    private fun evaluate(data: SportsData) = SportRecoveryAssessment.estimate(data, today, now = now, zone = ZoneOffset.UTC)
    @Test fun missingSleepDoesNotProducePositiveReadinessOrAskForCheckin() {
        val r = evaluate(SportsData(recovery = listOf(RecoveryCheck(today.toString(), 5, 1))))
        assertEquals(SportRecoveryAssessment.Level.LIMITED, r.level)
        assertTrue(r.sleepEvidence.contains("brak odczytu"))
        assertFalse(r.message.contains("uzupełnij"))
    }
    @Test fun shortCurrentSleepTakesPriorityWithoutManualInput() {
        val r = evaluate(SportsData(daily = listOf(ActivityDay(today.toString(), sleepMinutes = 300))))
        assertEquals(SportRecoveryAssessment.Level.CAUTION, r.level)
        assertTrue(r.message.contains("odpoczynek"))
    }
    @Test fun historicalSleepIsNotPresentedAsTodaysOrAFreshAssessment() {
        val r = evaluate(SportsData(daily = listOf(ActivityDay(today.minusDays(1).toString(), sleepMinutes = 480)),
            healthUpdated = now.toEpochMilli()))
        assertEquals(SportRecoveryAssessment.Level.LIMITED, r.level)
        assertTrue(r.sleepEvidence.contains("Brak snu dziś"))
        assertTrue(r.sleepEvidence.contains("2026-12-25"))
    }
    @Test fun datedCurrentSleepAndFreshReadCanSupportLimitedPositiveObservation() {
        val r = evaluate(SportsData(daily = listOf(ActivityDay(today.toString(), sleepMinutes = 480, readAt = now.toEpochMilli()))))
        assertEquals(SportRecoveryAssessment.Level.NO_CLEAR_WARNING, r.level)
        assertEquals(now.toEpochMilli(), r.readAt)
        val stale = evaluate(SportsData(daily = listOf(ActivityDay(today.toString(), sleepMinutes = 480))))
        assertEquals(SportRecoveryAssessment.Level.LIMITED, stale.level)
    }
    @Test fun shorterThanPersonalBaselineUsesOnlyRepeatedKnownObservations() {
        val usual = (7L..10L).map { ActivityDay(today.minusDays(it).toString(), sleepMinutes = 510L) }
        val recent = listOf(ActivityDay(today.toString(), sleepMinutes = 420L, readAt = now.toEpochMilli()),
            ActivityDay(today.minusDays(1).toString(), sleepMinutes = 425L))
        val r = evaluate(SportsData(daily = usual + recent))
        assertEquals(SportRecoveryAssessment.Level.CAUTION, r.level)
        assertTrue(r.cautionReason!!.contains("poprzedniej średniej"))
        assertEquals(SportRecoveryAssessment.Level.NO_CLEAR_WARNING,
            evaluate(SportsData(daily = usual.take(2) + recent)).level)
        assertEquals(SportRecoveryAssessment.Level.NO_CLEAR_WARNING,
            evaluate(SportsData(daily = usual + recent.map { it.copy(sleepEstimated = true) })).level)
    }

    @Test fun ordinaryWalkingOnThreeDaysDoesNotTriggerCaution() {
        val sessions = (1L..3L).map {
            val day = today.minusDays(it)
            SportSession("walk-$it", "Spacer", "${day}T09:00:00Z", "${day}T09:30:00Z", "Health Connect",
                activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_WALKING)
        }
        val r = evaluate(SportsData(history = sessions,
            daily = listOf(ActivityDay(today.toString(), sleepMinutes = 480, readAt = now.toEpochMilli()))))
        assertEquals(3, r.activeDays)
        assertEquals(SportRecoveryAssessment.Level.NO_CLEAR_WARNING, r.level)
    }
    @Test fun repeatedActualTrainingDaysAreNotCountedTwiceAndFutureExcluded() {
        fun session(day: LocalDate, id: String) = SportSession(id, "Trening siłowy",
            "${day}T09:00:00Z", "${day}T09:30:00Z", "Health Connect")
        val sessions = (1L..3L).map { session(today.minusDays(it), "session-$it") }
        val r = evaluate(SportsData(history = sessions + sessions.first() + session(today.plusDays(1), "future")))
        assertEquals(3, r.activeDays)
        assertEquals(SportRecoveryAssessment.Level.CAUTION, r.level)
    }

    private fun daily(usualSteps: Long = 8000, latestSteps: Long = usualSteps, sleep: Long = 480,
        todaySteps: Long = 1200): List<ActivityDay> = (0L..14L).map { offset ->
        ActivityDay(today.minusDays(offset).toString(),
            steps = when { offset == 0L -> todaySteps; offset in 1L..3L -> latestSteps; else -> usualSteps },
            sleepMinutes = sleep, readAt = now.toEpochMilli())
    }
    private fun recorded(offset: Long, minutes: Long, id: String = "run-$offset",
        startHour: Int = 9, activity: Int = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_RUNNING): SportSession {
        val start = today.minusDays(offset).atTime(startHour, 0).toInstant(ZoneOffset.UTC)
        return SportSession(id, "Trening", start.toString(), start.plusSeconds(minutes * 60).toString(), "Health Connect",
            activityType = activity)
    }

    @Test fun completeComparableReadsAllowNormalTrainingButPartialTodayStepsDoNotChangeTrend() {
        val data = SportsData(daily = daily(todaySteps = 25000), updated = now.toEpochMilli(),
            history = listOf(recorded(9, 40), recorded(12, 40), recorded(3, 40), recorded(6, 40)))
        val r = evaluate(data)
        assertEquals(SportRecoveryAssessment.Recommendation.NORMAL, r.recommendation)
        assertTrue(r.stepsEvidence.contains("średnio 8000"))
        assertTrue(r.stepsEvidence.contains("dziś: 25000 (niepełny dzień)"))
        assertFalse(r.stepsEvidence.contains("więcej niż zwykle"))
        assertEquals(r.recommendation, evaluate(data.copy(daily = daily(todaySteps = 100))).recommendation)
    }

    @Test fun repeatedHigherStepsWithTrainingAndShorterSleepSuggestRest() {
        val data = SportsData(daily = daily(latestSteps = 12000, sleep = 390), updated = now.toEpochMilli(),
            history = listOf(recorded(1, 45), recorded(2, 45), recorded(9, 45), recorded(12, 45)))
        val r = evaluate(data)
        assertEquals(SportRecoveryAssessment.Recommendation.REST, r.recommendation)
        assertEquals(SportRecoveryAssessment.Level.CAUTION, r.level)
        assertTrue(r.stepsEvidence.contains("więcej niż zwykle"))
        assertTrue(r.cautionReason!!.contains("kroków"))
    }

    @Test fun sameHigherStepCountsWithoutTrainingDoNotMeanRest() {
        val r = evaluate(SportsData(daily = daily(latestSteps = 14000), updated = now.toEpochMilli(),
            history = listOf(recorded(1, 30, activity = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_WALKING),
                recorded(2, 30, activity = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_WALKING))))
        assertEquals(SportRecoveryAssessment.Recommendation.NORMAL, r.recommendation)
        assertTrue(r.stepsEvidence.contains("więcej niż zwykle"))
    }

    @Test fun unusuallyHighTrainingTimeWithGoodSleepSuggestsLighterOptionNotAutomaticRest() {
        val data = SportsData(daily = daily(), updated = now.toEpochMilli(),
            history = listOf(recorded(9, 35), recorded(12, 35), recorded(1, 70), recorded(4, 70)))
        val r = evaluate(data)
        assertEquals(SportRecoveryAssessment.Recommendation.LIGHT, r.recommendation)
        assertTrue(r.trainingEvidence.contains("140 min"))
        assertTrue(r.trainingEvidence.contains("70 min"))
    }

    @Test fun missingOrZeroStepsAndStaleTrainingReadDoNotIndicateReadiness() {
        val rows = daily().map { if (it.date >= today.minusDays(7).toString()) it.copy(steps = 0L) else it }
        val missing = evaluate(SportsData(daily = rows, updated = now.toEpochMilli()))
        assertEquals(SportRecoveryAssessment.Recommendation.UNKNOWN, missing.recommendation)
        assertTrue(missing.stepsEvidence.contains("0/7"))
        val stale = evaluate(SportsData(daily = daily(), updated = now.minusSeconds(86400).toEpochMilli()))
        assertEquals(SportRecoveryAssessment.Recommendation.UNKNOWN, stale.recommendation)
        val estimated = evaluate(SportsData(daily = daily().map { it.copy(sleepEstimated = true) }, updated = now.toEpochMilli()))
        assertEquals(SportRecoveryAssessment.Recommendation.UNKNOWN, estimated.recommendation)
    }

    @Test fun trainingComparisonDeduplicatesOverlapsAndExcludesFutureAndUnfinishedPlans() {
        val record = recorded(1, 60)
        val overlap = recorded(1, 60, id = "another-kind",
            activity = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE)
        val data = SportsData(daily = daily(), updated = now.toEpochMilli(),
            history = listOf(record, record, overlap, recorded(-1, 60)),
            plans = listOf(SportPlan(today.minusDays(2).toString(), "PULL", false)))
        val r = evaluate(data)
        assertTrue(r.trainingEvidence.contains("60 min (1 dni)"))
        assertFalse(r.trainingEvidence.contains("120 min"))
    }

    @Test fun futureReadAndNewestMissingReadingCannotProducePositiveResult() {
        val rows = daily().filterNot { it.date == today.toString() } + listOf(
            ActivityDay(today.toString(), steps = 1000, sleepMinutes = 480, readAt = now.minusSeconds(10).toEpochMilli()),
            ActivityDay(today.toString(), steps = 1000, sleepMinutes = null, readAt = now.toEpochMilli()),
            ActivityDay(today.toString(), steps = 1000, sleepMinutes = 480, readAt = now.plusSeconds(60).toEpochMilli()))
        val r = evaluate(SportsData(daily = rows, updated = now.toEpochMilli()))
        assertEquals(SportRecoveryAssessment.Recommendation.UNKNOWN, r.recommendation)
        assertTrue(r.sleepEvidence.contains("Brak snu dziś"))
    }

    @Test fun highStepsAlreadyTodayCanReinforceRecordedTrainingAndPoorSleep() {
        val data = SportsData(daily = daily(sleep = 390, todaySteps = 16000), updated = now.toEpochMilli(),
            history = listOf(recorded(0, 45), recorded(1, 45), recorded(9, 45), recorded(12, 45)))
        val r = evaluate(data)
        assertEquals(SportRecoveryAssessment.Recommendation.REST, r.recommendation)
        assertTrue(r.stepsEvidence.contains("dziś już ponad typową pełną dobę"))
        assertTrue(r.cautionReason!!.contains("kroków"))
    }
}
