package com.example.viewmodel

import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek

internal data class TrainingRhythmWeek(
    val from: LocalDate,
    val through: LocalDate,
    val current: Boolean,
    val counts: Map<CompletedSportKind, Int>,
) {
    val sessions: Int get() = counts.values.sum()
}

internal object TrainingRhythmSupport {
    fun startOfWeek(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun startOfPath(today: LocalDate): LocalDate = startOfWeek(today).minusWeeks(5)

    fun weeks(today: LocalDate, facts: List<CompletedSportFact>): List<TrainingRhythmWeek> {
        val start = startOfPath(today)
        val grouped = facts.asSequence()
            .filter { it.date in start..today }
            .groupBy { startOfWeek(it.date) }
        return (0L..5L).map { index ->
            val monday = start.plusWeeks(index)
            TrainingRhythmWeek(monday, monday.plusDays(6), index == 5L,
                grouped[monday].orEmpty().groupingBy { it.kind }.eachCount())
        }
    }

    /** Initial snapshots, tab reopen, a date rollover, or a removal are not new progress. */
    fun addedWeek(previous: List<TrainingRhythmWeek>, current: List<TrainingRhythmWeek>): LocalDate? {
        if (previous.lastOrNull()?.from != current.lastOrNull()?.from) return null
        val prior = previous.associateBy { it.from }
        return current.lastOrNull { week ->
            prior[week.from]?.let { week.sessions > it.sessions } == true
        }?.from
    }
}
