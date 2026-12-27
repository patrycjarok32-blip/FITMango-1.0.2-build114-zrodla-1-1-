package com.example.viewmodel

import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.DayOfWeek

internal data class TrainingRhythmWeek(
    val from: LocalDate,
    val through: LocalDate,
    val current: Boolean,
    val counts: Map<CompletedSportKind, Int>,
    val activities: List<CompletedSportFact>,
) {
    val sessions: Int get() = counts.values.sum()
    val activeDays: Int get() = activities.map { it.date }.distinct().size
    val timedSessions: Int get() = activities.count { it.minutes != null && it.minutes > 0 }
    val minutes: Long get() = activities.mapNotNull { it.minutes?.takeIf { value -> value > 0 } }.sum()
}

internal object TrainingRhythmSupport {
    fun startOfWeek(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun startOfPath(today: LocalDate): LocalDate = startOfWeek(today).minusWeeks(5)

    fun weeks(today: LocalDate, facts: List<CompletedSportFact>): List<TrainingRhythmWeek> {
        val start = startOfPath(today)
        val grouped = facts.asSequence()
            .filter { it.date in start..today }
            .groupBy { startOfWeek(it.date) }
        // Latest calendar week first, including empty weeks. No future entries.
        return (5L downTo 0L).map { index ->
            val monday = start.plusWeeks(index)
            val activities = grouped[monday].orEmpty()
                .sortedWith(compareByDescending<CompletedSportFact> { it.date }.thenByDescending { it.startedAtMillis })
            TrainingRhythmWeek(monday, monday.plusDays(6), index == 5L,
                activities.groupingBy { it.kind }.eachCount(), activities)
        }
    }

    /** Initial snapshots, tab reopen, a date rollover, or a removal are not new progress. */
    fun addedWeek(previous: List<TrainingRhythmWeek>, current: List<TrainingRhythmWeek>): LocalDate? {
        if (previous.firstOrNull()?.from != current.firstOrNull()?.from) return null
        val prior = previous.associateBy { it.from }
        return current.firstOrNull { week ->
            prior[week.from]?.let { week.sessions > it.sessions } == true
        }?.from
    }
}
