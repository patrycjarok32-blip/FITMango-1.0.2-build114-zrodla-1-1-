package com.example

import com.example.sleep.MangoSleepInsightsSupport
import com.example.sleep.MangoSleepSettings
import com.example.viewmodel.ActivityDay
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportSession
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class MangoSleepInsightsSupportTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 30)
    private val now = today.atTime(12, 0).atZone(zone).toInstant()
    private val settings = MangoSleepSettings("00:20", "08:00")
    private fun night(day: LocalDate, minutes: Long = 420, estimated: Boolean = false): ActivityDay =
        ActivityDay(day.toString(), sleepMinutes = minutes, sleepEstimated = estimated,
            sleepStartMillis = day.atTime(0, 20).atZone(zone).toInstant().toEpochMilli(),
            sleepEndMillis = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli())
    private fun trainingBefore(row: ActivityDay, id: String, endMinutesBefore: Long = 15): SportSession {
        val end = Instant.ofEpochMilli(row.sleepStartMillis!!).minusSeconds(endMinutesBefore * 60)
        return SportSession(id, "Siłowy", end.minusSeconds(3600).toString(), end.toString(), "watch")
    }
    private fun report(data: SportsData, workouts: List<WorkoutSession> = emptyList()) =
        MangoSleepInsightsSupport.report(data, today, workouts, settings, now, zone)

    @Test fun trainingWindowRespectsMidnightAndCountsEachNightOnce() {
        // A workout ending at 00:05 belongs to the interval before the
        // 00:20 sleep session, not one assigned to yesterday by date alone.
        val nights = (0L..5L).map { night(today.minusDays(it), if (it < 3) 420 else 450) }
        val records = nights.take(3).mapIndexed { i, row -> trainingBefore(row, "watch|$i") }
        val sameWorkoutOtherSource = records[0].copy(id = "other|xyz", source = "other")
        val result = report(SportsData(daily = nights, history = records + sameWorkoutOtherSource))
        assertEquals(6, result.observedNights)
        assertEquals(6, result.measuredTimedNights)
        assertTrue(result.comparisonReady)
        assertEquals(3, result.withTraining.nights)
        assertEquals(3, result.withoutRecord.nights)
        assertEquals(420, result.withTraining.averageMinutes)
        assertEquals(450, result.withoutRecord.averageMinutes)
        assertEquals(3, result.withTraining.startsWithinPlan)
        assertEquals(3, result.withoutRecord.endsWithinPlan)
        assertTrue(result.withTraining.description().contains("7 h 0 min"))
        assertTrue(result.coverageText().contains("6/14"))
    }

    @Test fun noTrainingIsNotInferredFromPlansManualOrFutureWorkouts() {
        val n = night(today)
        val manual = trainingBefore(n, "manual|x")
        val markedManual = trainingBefore(n, "older").copy(source = "Wpis ręczny")
        val afterSleepStart = trainingBefore(n, "watch|after", -5)
        val future = SportSession("watch|future", "Siłowy",
            now.plusSeconds(234).toString(), now.plusSeconds(1234).toString(), "watch")
        val invalid = manual.copy(id = "watch|invalid", source = "watch", end = "not a time")
        val pastEnd = Instant.ofEpochMilli(n.sleepStartMillis!!).minusSeconds(3600)
        val completedLocal = WorkoutSession("local", today.toString(), "Siła",
            pastEnd.minusSeconds(3600).toEpochMilli(), listOf(WorkoutEntry("Przysiad", 1, 8, 20.0, true)),
            ended = pastEnd.toEpochMilli())
        val result = report(SportsData(daily = listOf(n), history = listOf(manual, markedManual, afterSleepStart, future, invalid),
            plans = listOf(SportPlan(today.minusDays(1).toString(), "Legs", false))), listOf(completedLocal))
        assertEquals(0, result.withTraining.nights)
        assertEquals(1, result.withoutRecord.nights)
        assertFalse(result.comparisonReady)
        assertNull(result.withTraining.averageMinutes)
        assertNull(result.withoutRecord.averageMinutes)
        assertNull(result.withoutRecord.startsWithinPlan)
    }

    @Test fun missingEstimatedInvalidAndFutureNightTimesDoNotInventComparison() {
        val n = night(today)
        val data = SportsData(daily = listOf(
            n.copy(readAt = 2),
            n.copy(sleepMinutes = 300, readAt = 1),
            night(today.minusDays(1), estimated = true),
            night(today.minusDays(2)).copy(sleepStartMillis = null),
            night(today.minusDays(3)).copy(sleepEndMillis = now.plusSeconds(3600).toEpochMilli()),
            night(today.minusDays(4)).copy(sleepMinutes = 1000),
            night(today.minusDays(5)).copy(readAt = now.plusSeconds(30).toEpochMilli()),
            night(today.plusDays(1))
        ), history = listOf(trainingBefore(n, "watch|1")))
        val result = report(data)
        assertEquals(5, result.observedNights)
        assertEquals(1, result.measuredTimedNights)
        assertEquals(1, result.withTraining.nights)
        assertFalse(result.comparisonReady)
        assertNull(result.withTraining.averageMinutes)
    }

    @Test fun eveningTipUsesObservedLateTrainingAcrossMidnight() {
        val evening = Instant.parse("2026-12-30T23:40:00Z")
        val record = SportSession("watch|late", "Siłowy", "2026-12-30T21:45:00Z", "2026-12-30T22:45:00Z", "watch")
        val future = record.copy(id = "watch|future", start = "2026-12-30T23:45:00Z", end = "2026-12-31T00:20:00Z")
        val result = MangoSleepInsightsSupport.report(SportsData(history = listOf(record, future)), today,
            emptyList(), settings, evening, zone)
        assertTrue(result.eveningTip.contains("22:45"))
        assertFalse(result.eveningTip.contains("00:20"))
        assertTrue(result.eveningTip.contains("blisko planu"))
        assertEquals(0, result.observedNights)
    }

    @Test fun eveningTipUsesEnoughRecentRegularityAndIsHonestWithoutRecords() {
        val blank = report(SportsData())
        assertTrue(blank.eveningTip.contains("Za mało"))
        val irregular = (0L..3L).map { i ->
            val day = today.minusDays(i)
            night(day, 300).copy(sleepStartMillis = day.atTime(2, 30).atZone(zone).toInstant().toEpochMilli())
        }
        val result = report(SportsData(daily = irregular))
        assertTrue(result.eveningTip.contains("0 z 4"))
        assertTrue(result.eveningTip.contains("23:20"))
        assertNull(result.withoutRecord.averageMinutes)
        assertFalse(result.comparisonReady)
    }
}
