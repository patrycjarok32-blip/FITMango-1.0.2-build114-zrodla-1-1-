package com.example

import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class TrainingRhythmSupportTest {
    private val today = LocalDate.parse("2026-01-02")
    private val start = LocalDate.parse("2025-11-24")
    private fun fact(date: LocalDate, kind: CompletedSportKind) =
        CompletedSportFact(date = date, kind = kind, minutes = null, distanceKm = null)

    @Test fun sixLocalCalendarWeeksKeepUnrecordedWeeksAndIgnoreFutureSessions() {
        val weeks = TrainingRhythmSupport.weeks(today, listOf(
            fact(start.minusDays(1), CompletedSportKind.RUN),
            fact(start, CompletedSportKind.STRENGTH),
            fact(start.plusDays(6), CompletedSportKind.RUN),
            fact(start.plusDays(7), CompletedSportKind.RUN),
            fact(today, CompletedSportKind.MOBILITY),
            fact(today.plusDays(1), CompletedSportKind.RUN),
        ))
        assertEquals(6, weeks.size)
        assertEquals(start, weeks.last().from)
        assertEquals(start.plusDays(6), weeks.last().through)
        assertEquals(listOf(1, 0, 0, 0, 1, 2), weeks.map { it.sessions })
        assertEquals(1, weeks.first().counts[CompletedSportKind.MOBILITY])
        assertFalse(weeks.last().current)
        assertTrue(weeks.first().current)
        assertEquals(LocalDate.parse("2025-12-29"), weeks.first().from)
    }

    @Test fun weeklySummaryUsesDistinctActiveDaysAndOnlyKnownDurationInLatestFirstOrder() {
        val early = CompletedSportFact(today.minusDays(1), CompletedSportKind.RUN, 20, 2.0, 10, "Bieg")
        val first = CompletedSportFact(today, CompletedSportKind.STRENGTH, 40, null, 20, "PUSH")
        val later = CompletedSportFact(today, CompletedSportKind.WALK, null, null, 30, "Spacer")
        val week = TrainingRhythmSupport.weeks(today, listOf(first, early, later)).first()
        assertEquals(3, week.sessions)
        assertEquals(2, week.activeDays)
        assertEquals(2, week.timedSessions)
        assertEquals(60L, week.minutes)
        assertEquals(listOf(later, first, early), week.activities)
    }

    @Test fun linkedWatchAndCompletedWorkoutAppearOnceInWeekAndDetails() {
        val zone = java.time.ZoneOffset.UTC
        val start = today.atTime(10, 0).toInstant(zone)
        val finished = WorkoutSession("local", today.toString(), "PULL — dom", start.toEpochMilli(),
            listOf(WorkoutEntry("Wiosłowanie", 1, 8, 15.0, true)), start.plusSeconds(1800).toEpochMilli())
        val watch = SportSession("watch", "Trening siłowy", start.toString(), start.plusSeconds(1800).toString(),
            "watch", activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING)
        val row = CompletedSportFacts.rows(SportsData(history = listOf(watch), linkedWorkouts = mapOf("local" to "watch")),
            listOf(finished), today, today, zone, start.plusSeconds(3600))
        val week = TrainingRhythmSupport.weeks(today, row).first()
        assertEquals(1, week.sessions)
        assertEquals(1, week.activeDays)
        assertEquals(30L, week.minutes)
        assertEquals("PULL — dom", week.activities.single().title)
    }

    @Test fun pulseOnlyTargetsAnExistingWeekThatGainsASavedSession() {
        val previous = TrainingRhythmSupport.weeks(today, emptyList())
        val current = TrainingRhythmSupport.weeks(today, listOf(fact(today, CompletedSportKind.STRENGTH)))
        assertNull(TrainingRhythmSupport.addedWeek(previous, previous))
        assertNull(TrainingRhythmSupport.addedWeek(current, current))
        assertNull(TrainingRhythmSupport.addedWeek(current, previous))
        assertEquals(current.first().from, TrainingRhythmSupport.addedWeek(previous, current))
        val monday = today.plusDays(3)
        assertNull(TrainingRhythmSupport.addedWeek(current, TrainingRhythmSupport.weeks(monday,
            listOf(fact(monday, CompletedSportKind.STRENGTH)))))
    }
}
