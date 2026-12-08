package com.example.viewmodel

import com.example.data.WeightLogEntity
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PlateauTrendSupportTest {
    private val start = LocalDate.parse("2026-10-05") // Monday
    private val today = start.plusDays(55) // Sunday
    private fun log(offset: Int, weight: Double) = WeightLogEntity(
        id = offset.toLong() + 1,
        date = start.plusDays(offset.toLong()).toString(),
        weightKg = weight.toFloat()
    )

    private fun sparseWeights(weight: (Int) -> Double): List<WeightLogEntity> =
        (0..55).filter { it % 7 == 2 || it % 7 == 5 }.map { log(it, weight(it)) }

    @Test fun detectsPriorLossAndRecentFlatTrendWithTwoWeighInsAWeek() {
        val weights = sparseWeights { day ->
            78.6 - minOf(day, 28) * .06 + if (day % 7 == 2) .06 else -.03
        }
        val result = PlateauTrendSupport.analyze(weights, today)
        assertEquals(PlateauTrendSupport.Status.DETECTED, result.status)
        val before = requireNotNull(result.before)
        val after = requireNotNull(result.after)
        assertEquals(before.through.plusDays(1), after.from)
        assertTrue(after.from in start.plusDays(23)..start.plusDays(33))
        assertEquals(today, after.through)
        assertTrue(before.slopeKgPerWeek < -.25)
        assertTrue(kotlin.math.abs(after.slopeKgPerWeek) <= .10)
        assertEquals(16, result.measurementCount)
    }

    @Test fun isolatedOutlierAndRepeatedSameDayDoNotDriveTheResult() {
        val weights = sparseWeights { day -> 78.6 - minOf(day, 28) * .06 }.map {
            if (it.date == start.plusDays(44).toString()) it.copy(weightKg = it.weightKg + 4) else it
        }
        val extra = listOf(weights.last(), weights.last().copy(id = 400), log(90, 20.0),
            WeightLogEntity(id = 401, date = "bad date", weightKg = 200f))
        val result = PlateauTrendSupport.analyze((weights + extra).reversed(), today)
        assertEquals(PlateauTrendSupport.Status.DETECTED, result.status)
        assertEquals(16, result.measurementCount)
    }

    @Test fun absentOrUnbalancedCoverageIsInsufficientDespiteSameDayDuplicates() {
        val sparse = (0..10).map { log(2, 77.3) } + listOf(log(27, 74.0), log(55, 74.0))
        val result = PlateauTrendSupport.analyze(sparse, today)
        assertEquals(PlateauTrendSupport.Status.INSUFFICIENT, result.status)
        assertEquals(3, result.measurementCount)
        assertNull(result.before)
        assertNull(result.after)
    }

    @Test fun oldMeasurementsCannotSubstituteForRecentCoverage() {
        val weights = sparseWeights { 78.6 - minOf(it, 28) * .06 }.dropLast(4)
        val result = PlateauTrendSupport.analyze(weights, today)
        assertEquals(PlateauTrendSupport.Status.INSUFFICIENT, result.status)
        assertEquals(12, result.measurementCount)
    }

    @Test fun continuingLossConsistentlyFlatAndNewRiseAreNotLabeledPlateaus() {
        val ongoing = sparseWeights { 78.6 - it * .06 }
        val flat = sparseWeights { 78.6 + if (it % 7 == 2) .05 else -.03 }
        val rise = sparseWeights { 78.6 - minOf(it, 28) * .06 + maxOf(0, it - 28) * .06 }
        for (weights in listOf(ongoing, flat, rise)) {
            val result = PlateauTrendSupport.analyze(weights, today)
            assertEquals(PlateauTrendSupport.Status.UNCLEAR, result.status)
            assertNull(result.before)
            assertNull(result.after)
        }
    }
}
