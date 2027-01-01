package com.example

import com.example.viewmodel.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecoveryDayPlanningTest {
    private val day = LocalDate.parse("2027-01-01")
    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2027-01-02T12:00:00Z")

    @Test fun addingAndRemovingMarkerKeepsEveryOtherPlanSetWatchRecordAndReading() {
        val strength = SportPlan(day.toString(), "PULL", false,
            listOf(PlannedExercise("Wiosłowanie", 3, 10)), sessionId = "existing")
        val cardio = SportPlan(day.toString(), "Bieg", false, category = "Cardio", sessionId = "run")
        val other = SportPlan(day.plusDays(1).toString(), "Odpoczynek", true)
        val record = SportSession("watch", "PULL", "2027-01-01T10:00:00Z",
            "2027-01-01T11:00:00Z", "Health Connect")
        val set = SportSet("set", day.toString(), "Wiosłowanie", 12, 18.0, now.toEpochMilli())
        val data = SportsData(plans = listOf(strength, cardio, other), history = listOf(record),
            sets = listOf(set), daily = listOf(ActivityDay(day.toString(), steps = 7000)),
            linkedActivities = mapOf("existing" to "watch"))
        val added = RecoveryDayPlanning.set(data, day, true)
        assertTrue(RecoveryDayPlanning.isMarked(added, day))
        assertEquals(data, added.copy(plans = added.plans.filterNot { it.date == day.toString() && it.rest }))
        assertEquals(added, RecoveryDayPlanning.set(added, day, true))
        val decoded = SportsSupport.decode(SportsSupport.encode(added))
        assertEquals(added, decoded)
        assertEquals(data, RecoveryDayPlanning.set(decoded, day, false))
        assertTrue(RecoveryDayPlanning.isMarked(RecoveryDayPlanning.set(decoded, day, false), day.plusDays(1)))
    }

    @Test fun legacyRestDayIsNotDuplicatedAndRemovingItDoesNotRemoveAnotherDate() {
        val original = SportsData(plans = listOf(SportPlan(day.toString(), "Odpoczynek", true),
            SportPlan(day.minusDays(1).toString(), "PUSH", false)))
        assertEquals(original, RecoveryDayPlanning.set(original, day, true))
        val removed = RecoveryDayPlanning.set(original, day, false)
        assertFalse(RecoveryDayPlanning.isMarked(removed, day))
        assertEquals(original.plans.drop(1), removed.plans)
        val future = day.plusWeeks(5)
        assertTrue(RecoveryDayPlanning.isMarked(RecoveryDayPlanning.set(removed, future, true), future))
        assertFalse(RecoveryDayPlanning.isMarked(removed, future))
    }

    @Test fun calendarMarkerNeverChangesActualActivityOrAutomaticReadiness() {
        val record = SportSession("watch", "Trening siłowy", "2027-01-01T10:00:00Z",
            "2027-01-01T11:00:00Z", "Health Connect")
        val data = SportsData(history = listOf(record), daily = listOf(ActivityDay(day.toString(), steps = 8000)))
        val marked = RecoveryDayPlanning.set(data, day, true)
        assertEquals(ActivityRecoverySupport.summary(data, day, day, now, zone),
            ActivityRecoverySupport.summary(marked, day, day, now, zone))
        assertEquals(SportRecoveryAssessment.estimate(data, day.plusDays(1), now = now, zone = zone),
            SportRecoveryAssessment.estimate(marked, day.plusDays(1), now = now, zone = zone))
    }
}
