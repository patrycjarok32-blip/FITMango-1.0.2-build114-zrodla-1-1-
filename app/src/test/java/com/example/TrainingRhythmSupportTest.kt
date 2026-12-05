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
        assertEquals(start, weeks.first().from)
        assertEquals(start.plusDays(6), weeks.first().through)
        assertEquals(listOf(2, 1, 0, 0, 0, 1), weeks.map { it.sessions })
        assertEquals(1, weeks.last().counts[CompletedSportKind.MOBILITY])
        assertFalse(weeks.first().current)
        assertTrue(weeks.last().current)
        assertEquals(LocalDate.parse("2025-12-29"), weeks.last().from)
    }

    @Test fun pulseOnlyTargetsAnExistingWeekThatGainsASavedSession() {
        val previous = TrainingRhythmSupport.weeks(today, emptyList())
        val current = TrainingRhythmSupport.weeks(today, listOf(fact(today, CompletedSportKind.STRENGTH)))
        assertNull(TrainingRhythmSupport.addedWeek(previous, previous))
        assertNull(TrainingRhythmSupport.addedWeek(current, current))
        assertNull(TrainingRhythmSupport.addedWeek(current, previous))
        assertEquals(current.last().from, TrainingRhythmSupport.addedWeek(previous, current))
        val monday = today.plusDays(3)
        assertNull(TrainingRhythmSupport.addedWeek(current, TrainingRhythmSupport.weeks(monday,
            listOf(fact(monday, CompletedSportKind.STRENGTH)))))
    }
}
