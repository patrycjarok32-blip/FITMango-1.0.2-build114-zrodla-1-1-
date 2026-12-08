package com.example.viewmodel

import com.example.data.BodyMeasurementEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class PlateauComparisonSupportTest {
    @Test fun highApprovalCoverageDoesNotMakeIncompleteIntakeComparable() {
        val enough = PlateauComparisonSupport.Period(28, 28, 22, 2000.0, 0, null, 0, 0, null)
        val sparse = enough.copy(completeFoodDays = 9, averageCompleteKcal = 1550.0)
        assertNull(PlateauComparisonSupport.intakeDifference(enough, sparse))
        assertEquals(100.0, PlateauComparisonSupport.intakeDifference(enough,
            enough.copy(averageCompleteKcal = 2100.0))!!, .001)
    }

    @Test fun respectsCurrentApprovalsAndKeepsSeparateEvidenceCounts() {
        val from = LocalDate.parse("2026-10-05")
        val through = from.plusDays(2)
        val one = from.toString()
        val two = from.plusDays(1).toString()
        fun day(date: String, kcal: Int) = HabitDay(date, kcal, 100, 150, 60, 1000, 2000, 300, 1800, listOf("Danie"), emptyList())
        val approved = day(one, 1950)
        val changed = day(two, 2400)
        val confirmations = listOf(
            EnergyConfirmation(one, WeeklyEnergySupport.fingerprint(approved), 0.0, "food"),
            EnergyConfirmation(two, WeeklyEnergySupport.fingerprint(changed.copy(calories = 2100)), 0.0, "food")
        )
        val sport = SportsData(daily = listOf(ActivityDay(one, 9000, readAt = 2), ActivityDay(one, 8000, readAt = 1),
            ActivityDay(two, null), ActivityDay(through.toString(), 5000)),
            history = listOf(SportSession("watch", "Bieg", one + "T08:00:00Z", one + "T09:00:00Z", "Health Connect")))
        val active = WorkoutSession("still-going", one, "Góra", 1000, emptyList())
        val strong = WorkoutSession("saved", one, "Dół", 2000, listOf(WorkoutEntry("Przysiad", 1, 8, 30.0, true)), 3000)
        val body = listOf(BodyMeasurementEntity(date = one, weightKg = 0f, waistCm = 80f),
            BodyMeasurementEntity(date = two, weightKg = 0f, waistCm = 79f))
        val result = PlateauComparisonSupport.period(from, through, listOf(approved, changed), confirmations, sport,
            listOf(active, strong), body, ZoneId.of("UTC"))
        assertEquals(1, result.approvedFoodDays)
        assertEquals(1950.0, result.averageCompleteKcal!!, .1)
        assertEquals(2, result.stepsDays)
        assertEquals(7000.0, result.averageDailySteps!!, .1)
        assertEquals(1, result.recordedActivities)
        assertEquals(1, result.completedStrengthWorkouts)
        assertEquals(-1.0, result.waist!!.changeCm, .01)
    }
}
