package com.example

import com.example.viewmodel.WeeklyGuidanceSupport
import com.example.viewmodel.WeightPoint
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WeeklyGuidanceSupportTest {
    private val today = LocalDate.parse("2026-12-04")

    @Test fun sparseConfirmedFoodGetsOnePracticalAction() {
        val result = WeeklyGuidanceSupport.build(today, 2, emptyList(), emptyList())
        assertTrue(result.action.contains("zatwierdzaj dzień"))
        assertTrue(result.evidence.contains("2 z ostatnich 7"))
        assertNull(result.cycle)
    }

    @Test fun countsOnlyValidDistinctWeightsFromSevenCompletedDays() {
        val points = listOf(
            WeightPoint("2026-11-26", 60.0), WeightPoint("2026-11-27", 60.0), WeightPoint("2026-11-27", 59.0),
            WeightPoint("2026-12-02", Double.NaN), WeightPoint("2026-12-04", 60.0), WeightPoint("not-a-date", 60.0)
        )
        val result = WeeklyGuidanceSupport.build(today, 6, points, emptyList())
        assertTrue(result.action.contains("dwa ważenia"))
        assertTrue(result.evidence.contains("7 dni: 1"))
        val full = WeeklyGuidanceSupport.build(today, 6, points + WeightPoint("2026-12-03", 60.0), emptyList())
        assertTrue(full.action.contains("kolejnym tygodniu"))
    }

    @Test fun reportsOnlyComparableCycleDaysUsingExistingMeasurements() {
        val starts = listOf("2026-11-01", "2026-11-29", "2026-12-04")
        val points = listOf(
            WeightPoint("2026-11-02", 61.0), WeightPoint("2026-11-04", 61.0), WeightPoint("2026-11-30", 60.0),
            WeightPoint("2026-12-02", 60.0), WeightPoint("2026-12-03", 60.0), WeightPoint("2026-12-04", 99.0)
        )
        val compare = WeeklyGuidanceSupport.build(today, 7, points, starts).cycle.orEmpty()
        assertTrue(compare.contains("dni 2–5"))
        assertTrue(compare.contains("-1,00 kg"))
        assertTrue(compare.contains("nie potwierdzenie fazy"))
        val incomplete = WeeklyGuidanceSupport.build(today, 7, points.drop(1), starts).cycle.orEmpty()
        assertTrue(incomplete.contains("1 w poprzednim"))
        assertFalse(incomplete.contains("kg"))
    }

    @Test fun unpairedWeighInsCannotBeComparedAsSameCycleDays() {
        val starts = listOf("2026-11-01", "2026-11-29")
        val points = listOf(
            WeightPoint("2026-11-02", 61.0), WeightPoint("2026-11-03", 60.0),
            WeightPoint("2026-12-02", 60.0), WeightPoint("2026-12-03", 61.0)
        )
        val result = WeeklyGuidanceSupport.build(today, 7, points, starts)
        assertTrue(result.cycle.orEmpty().contains("wspólnych dni: 0"))
        assertFalse(result.cycle.orEmpty().contains("kg"))
    }

    @Test fun singleKnownStartDoesNotPredictCyclePhaseOrDates() {
        val result = WeeklyGuidanceSupport.build(today, 7, emptyList(), listOf("2026-12-01"))
        assertTrue(result.cycle.orEmpty().contains("dwóch początków cyklu"))
        assertFalse(result.cycle.orEmpty().contains("owulacja"))
    }
}
