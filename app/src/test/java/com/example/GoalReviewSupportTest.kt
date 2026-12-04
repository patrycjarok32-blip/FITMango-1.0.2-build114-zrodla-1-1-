package com.example

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.data.BodyMeasurementEntity
import com.example.viewmodel.*
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class GoalReviewSupportTest {
    private val today = LocalDate.parse("2026-12-04")
    private val dates = listOf("2026-11-08", "2026-11-14", "2026-11-21", "2026-11-29")
    private val steady = dates.map { WeightPoint(it, 61.0) }
    private fun review(weights: List<WeightPoint> = steady, body: List<BodyMeasurementEntity> = emptyList(),
        sports: SportsData = SportsData(), settings: EffectsSettings = EffectsSettings(), goal: String? = "Redukcja",
        date: LocalDate = today) =
        GoalReviewSupport.build(date, weights, body, sports, settings, goal, ZoneOffset.UTC)

    @Test fun sparseOrOldDataDoesNotDriveADecision() {
        val sparse = review(steady.takeLast(2) + WeightPoint("2026-11-29", 57.0) +
            WeightPoint("2026-12-02", 57.0))
        assertEquals(LocalDate.parse("2026-11-29"), sparse.until)
        assertEquals(2, sparse.weightCount)
        assertNull(sparse.weightKgPerWeek)
        assertEquals(GoalNextStep.ADD_WEIGH_IN, sparse.next)
        val old = review(steady.dropLast(1) + WeightPoint("2026-11-04", 61.0))
        assertNull(old.weightKgPerWeek)
    }

    @Test fun weeklySnapshotWaitsForSundayToFinish() {
        val sun = review(date = LocalDate.parse("2026-11-29"))
        val mon = review(date = LocalDate.parse("2026-11-30"))
        assertEquals(LocalDate.parse("2026-11-22"), sun.until)
        assertEquals(LocalDate.parse("2026-11-29"), mon.until)
        assertEquals(mon, review())
    }

    @Test fun gradualDecreaseKeepsPlanAndRecentAdjustmentsTakePriority() {
        val decreasing = dates.zip(listOf(62.0, 61.8, 61.6, 61.3)).map { WeightPoint(it.first, it.second) }
        val result = review(decreasing)
        assertTrue(result.weightKgPerWeek!! < -.1)
        assertEquals(GoalNextStep.KEEP_PLAN, result.next)
        assertEquals(GoalNextStep.CHECK_AFTER_CHANGE,
            review(decreasing, settings = EffectsSettings(lastAdjustment = "2026-12-01")).next)
        assertEquals(GoalNextStep.REVIEW_LOGS, review(goal = null).next)
    }

    @Test fun freshWaistPairCanExplainKeepingPlanDespiteStableWeight() {
        val body = listOf(
            BodyMeasurementEntity(date = "10.11.2026", weightKg = 61f, waistCm = 77f, timestamp = 1),
            BodyMeasurementEntity(date = "2026-11-29", weightKg = 61f, waistCm = 76f, timestamp = 2),
            BodyMeasurementEntity(date = "29.11.2026", weightKg = 61f, waistCm = 75f, timestamp = 3),
            BodyMeasurementEntity(date = "2026-11-29", weightKg = 61f, waistCm = 0f, timestamp = 4),
            BodyMeasurementEntity(date = "2026-12-04", weightKg = 60f, waistCm = 70f, timestamp = 5)
        )
        val result = review(body = body)
        assertEquals(-2.0, result.waist!!.delta, .001)
        assertEquals(GoalNextStep.KEEP_BECAUSE_WAIST, result.next)
        assertEquals(GoalNextStep.REVIEW_LOGS, review(body = body.take(1)).next)
    }

    @Test fun onlyComparesSameExerciseAndRepsOnDifferentDates() {
        fun set(id: String, d: String, name: String, reps: Int, kg: Double) = SportSet(id, d, name, reps, kg, 0)
        val comparison = review(sports = SportsData(sets = listOf(
            set("a", "2026-11-12", " Wyciskanie  hantli ", 8, 20.0),
            set("b", "2026-11-20", "Inne ćwiczenie", 8, 30.0),
            set("c", "2026-11-27", "wyciskanie hantli", 8, 22.0),
            set("d", "2026-11-27", "wyciskanie hantli", 2, 28.0)
        ))).lifts.single()
        assertEquals(8, comparison.reps)
        assertEquals(2.0, comparison.change.delta, .001)
    }

    @Test fun paceExcludesTreadmillWhenLatestIsRunningAndRejectsDifferentDistances() {
        val running = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
        val treadmill = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL
        fun run(date: String, km: Double?, end: String, type: Int = running) =
            SportSession(date, "Bieganie", "${date}T09:00:00Z", "${date}T$end:00Z", "Zegarek",
                distanceKm = km, activityType = type)
        val similar = run("2026-11-15", 5.0, "09:30")
        val others = listOf(run("2026-11-20", 5.0, "09:31", treadmill), run("2026-11-22", 10.0, "09:52"),
            run("2026-11-27", null, "09:31"), run("2026-11-28", 5.0, "09:28"))
        val result = review(sports = SportsData(history = listOf(similar) + others)).run!!
        assertEquals(LocalDate.parse("2026-11-15"), result.pace.previous.date)
        assertEquals(-24.0, result.pace.delta, .001)
        assertNull(review(sports = SportsData(history = others)).run)
    }

    @Test fun cycleUsesEquivalentDayWindowAndNeedsBothSamples() {
        val settings = EffectsSettings(cycleStarts = listOf("2026-10-25", "2026-11-22"))
        val points = listOf(WeightPoint("2026-10-27", 62.0), WeightPoint("2026-10-31", 62.2),
            WeightPoint("2026-11-10", 80.0), WeightPoint("2026-11-24", 61.0), WeightPoint("2026-11-28", 61.2))
        val result = review(points, settings = settings)
        assertTrue(result.cycleTracked)
        val cycle = result.cycle!!
        assertEquals(2, cycle.fromDay)
        assertEquals(8, cycle.toDay)
        assertEquals(-1.0, cycle.deltaKg, .001)
        assertNull(review(points.dropLast(1), settings = settings).cycle)
        assertFalse(review(points).cycleTracked)
    }
}
