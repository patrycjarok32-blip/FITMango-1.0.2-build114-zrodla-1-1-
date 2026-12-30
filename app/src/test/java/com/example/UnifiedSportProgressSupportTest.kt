package com.example

import com.example.data.BodyMeasurementEntity
import com.example.data.WeightLogEntity
import com.example.ui.components.UnifiedSportProgressSupport as Progress
import com.example.viewmodel.*
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class UnifiedSportProgressSupportTest {
    private val today = LocalDate.parse("2026-12-28")
    private val now = Instant.parse("2026-12-28T20:00:00Z")
    private val start = today.minusDays(29)
    private fun series(metric: Progress.Metric, weights: List<WeightLogEntity> = emptyList(),
        body: List<BodyMeasurementEntity> = emptyList(), scales: List<ScaleMeasurement> = emptyList(),
        sports: SportsData = SportsData(), workouts: List<WorkoutSession> = emptyList(), exercise: String? = null) =
        Progress.build(metric, weights, body, scales, Progress.strengthRows(sports, workouts, today, now), exercise, start, today)

    @Test fun weightPriorityAndValidDatedBodyAndScaleReadingsAreNotFabricated() {
        val first = today.minusDays(10).toString()
        val middle = today.minusDays(5).toString()
        val body = listOf(BodyMeasurementEntity(1, first, 60f, waistCm = 70f),
            BodyMeasurementEntity(2, middle, 61f, waistCm = 0f),
            BodyMeasurementEntity(3, today.toString(), 62f, waistCm = 71f))
        val scales = listOf(ScaleMeasurement("a", first, 5, "Renpho", mapOf("weight" to 62.0)),
            ScaleMeasurement("b", today.minusDays(2).toString(), 6, "Renpho", mapOf("weight" to 60.0)),
            ScaleMeasurement("c", today.plusDays(1).toString(), 7, "Renpho", mapOf("weight" to 90.0)))
        val weights = listOf(WeightLogEntity(3, first, 63f), WeightLogEntity(4, first, 64f),
            WeightLogEntity(5, "bad-date", 65f), WeightLogEntity(6, middle, Float.NaN))
        val points = series(Progress.Metric.WEIGHT, weights, body, scales).points
        assertEquals(listOf(64.0, 61.0, 60.0, 62.0), points.map { it.value })
        assertEquals(listOf("Dziennik wagi", "Zapisany pomiar", "Renpho", "Zapisany pomiar"), points.map { it.source })
        val waist = series(Progress.Metric.WAIST, body = body).points
        assertEquals(listOf(today.minusDays(10), today), waist.map { it.date })
        assertEquals(listOf(70.0, 71.0), waist.map { it.value })
        val axis = Progress.axis(waist, start, today)!!
        assertTrue(axis.x(waist.first().date) > .5f)
        assertEquals(1f, axis.x(today), .0001f)
    }

    @Test fun sameDayVolumeCountsActualMatchedJournalAndSessionOnceAndExcludesTimedOrUnloaded() {
        val end = now.minusSeconds(3600).toEpochMilli()
        val date = today.toString()
        val session = WorkoutSession("saved", date, "LEGS", end - 1_800_000L, listOf(
            WorkoutEntry("Goblet squat", 1, 10, 15.0, true),
            WorkoutEntry("Goblet squat", 2, 10, 15.0, true),
            WorkoutEntry("Goblet squat", 3, 10, 30.0, false),
            WorkoutEntry("Deska 30 sekund", 1, 30, 5.0, true),
            WorkoutEntry("Pompki", 1, 15, 0.0, true)),
            ended = end)
        val mirror = listOf(SportSet("mirror1", date, "Goblet squat", 10, 15.0, end),
            SportSet("mirror2", date, "Goblet squat", 10, 15.0, end),
            SportSet("mirror3", date, "Deska 30 sekund", 30, 5.0, end),
            SportSet("mirror4", date, "Pompki", 15, 0.0, end))
        val data = SportsData(sets = mirror + SportSet("other", date, "Wiosłowanie", 8, 20.0, end - 10_000L))
        val volume = series(Progress.Metric.VOLUME, sports = data, workouts = listOf(session, session))
        assertEquals(460.0, volume.points.single().value, .001)
        assertEquals("3 serie z zapisanym ciężarem", volume.points.single().source)
        val strength = series(Progress.Metric.STRENGTH, sports = data, workouts = listOf(session), exercise = "Goblet squat")
        assertEquals(15.0, strength.points.single().value, .001)
        val reps = series(Progress.Metric.STRENGTH, sports = data, workouts = listOf(session), exercise = "Pompki")
        assertEquals("powt.", reps.unit)
        assertEquals(15.0, reps.points.single().value, .001)
    }

    @Test fun rangeAndAxisKeepActualDatesGapsAndNoZeroForUnknown() {
        val dates = listOf(today.minusDays(45), today.minusDays(10), today.minusDays(2), today)
        val data = SportsData(sets = dates.mapIndexed { i, day ->
            SportSet("s$i", day.toString(), "Pompki", 8+i, 0.0, now.minusSeconds(3600).toEpochMilli())
        })
        assertTrue(series(Progress.Metric.VOLUME, sports = data).points.isEmpty())
        val plot = series(Progress.Metric.STRENGTH, sports = data, exercise = "Pompki")
        assertEquals(dates.drop(1), plot.points.map { it.date })
        val axis = Progress.axis(plot.points, start, today)!!
        assertTrue(axis.x(dates[2]) - axis.x(dates[1]) > axis.x(today) - axis.x(dates[2]))
        assertTrue(Progress.axis(listOf(plot.points.last()), start, today)!!.max >
            Progress.axis(listOf(plot.points.last()), start, today)!!.min)
        assertNull(Progress.axis(emptyList(), start, today))
    }
}
