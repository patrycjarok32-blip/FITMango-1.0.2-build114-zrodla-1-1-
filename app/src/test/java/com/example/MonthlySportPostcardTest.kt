package com.example

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class MonthlySportPostcardTest {
    private val day = LocalDate.parse("2026-12-03")
    private val start = Instant.parse("2026-12-03T10:00:00Z")
    private val now = start.plusSeconds(7200)

    private fun record(id: String, title: String, type: Int?, distance: Double? = null, offset: Long = 0) =
        SportSession(id, title, start.plusSeconds(offset).toString(), start.plusSeconds(offset + 1800).toString(),
            "watch-private-source", activeKcal = 489.0, distanceKm = distance, activityType = type)

    private fun completed(workouts: List<WorkoutSession>, sports: SportsData) =
        CompletedSportFacts.rows(sports, workouts, day, day, ZoneOffset.UTC, now)

    @Test fun actualWorkoutsAndImportsDeduplicateAndExcludePlansAndIncompleteSessions() {
        val finished = WorkoutSession("internal-id", day.toString(), "private-name", start.toEpochMilli(),
            listOf(WorkoutEntry("Private move", 1, 8, 50.0, true)), start.plusSeconds(1800).toEpochMilli())
        val sports = SportsData(
            plans = listOf(SportPlan(day.toString(), "Not performed", false)),
            history = listOf(
                record("strength-duplicate", "gym", ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING),
                record("run", "Private run", ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, 5.3),
                record("run-copy", "Different title", ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, 5.3, 30),
                record("in-future", "Future", ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, 9.9, 7000),
                record("walk", "Misleading run title", ExerciseSessionRecord.EXERCISE_TYPE_WALKING, 7.0)
            )
        )
        val rows = completed(listOf(finished, finished.copy(id = "unfinished", ended = 0)), sports)
        val model = MonthlySportPostcard.from(YearMonth.from(day), rows)
        assertEquals(1, model.runCount)
        assertEquals(1, model.strengthCount)
        assertEquals(5.3, requireNotNull(model.runDistanceKm), 0.001)
        assertEquals(1, model.runsWithDistance)
        assertEquals(3, rows.size)
        val text = model.metrics().joinToString()
        listOf("Private", "489", "watch", "internal-id").forEach { assertFalse(text.contains(it)) }
    }

    @Test fun explicitLinkCountsLocalAndGenericWatchWorkoutOnlyOnce() {
        val finished = WorkoutSession("id", day.toString(), "private", start.toEpochMilli(),
            listOf(WorkoutEntry("Exercise", 1, 8, 50.0, true)), start.plusSeconds(1800).toEpochMilli(),
            plannedSessionId = "linked")
        val watch = record("watch", "Trening", null, offset = 1200)
        val rows = completed(listOf(finished), SportsData(history = listOf(watch), linkedActivities = mapOf("linked" to "watch")))
        assertEquals(listOf(CompletedSportKind.STRENGTH), rows.map { it.kind })
        assertEquals(30L, rows.single().minutes)
    }

    @Test fun treadmillRunCountsAsRunButIsDistinctInRhythm() {
        val treadmill = record("belt", " trening", ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL, 4.0)
        val rows = completed(emptyList(), SportsData(history = listOf(treadmill)))
        assertEquals(CompletedSportKind.TREADMILL, rows.single().kind)
        val collage = MonthlySportPostcard.from(YearMonth.from(day), rows)
        assertEquals(1, collage.runCount)
        assertEquals(4.0, requireNotNull(collage.runDistanceKm), 0.001)
    }

    @Test fun distanceCoverageIsVisibleAndUnknownValuesAreNeverInvented() {
        val month = YearMonth.from(day)
        val unknown = CompletedSportFact(day, CompletedSportKind.RUN, 20, null)
        val absent = MonthlySportPostcard.from(month, listOf(unknown))
        assertEquals(2, absent.metrics().size)
        assertNull(absent.runDistanceKm)
        val known = MonthlySportPostcard.from(month, listOf(unknown, unknown.copy(distanceKm = 4.0),
            unknown.copy(date = day.minusMonths(1), distanceKm = 999.0)))
        assertEquals(2, known.runCount)
        assertTrue(known.metrics().last().first.contains("1/2"))
        assertTrue(known.metrics().last().second.contains("4,0 km"))
    }
}
