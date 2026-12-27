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
}
