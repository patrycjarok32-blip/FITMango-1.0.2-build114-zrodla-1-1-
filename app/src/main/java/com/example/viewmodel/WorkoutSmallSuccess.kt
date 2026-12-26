package com.example.viewmodel

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/** Facts taken only from a persisted completed strength session and earlier strength records. */
internal sealed interface WorkoutSmallSuccess {
    data class HigherLoad(
        val exercise: String,
        val reps: Int,
        val previousHundredthsKg: Int,
        val currentHundredthsKg: Int,
        val previousDate: LocalDate
    ) : WorkoutSmallSuccess

    data class ReturnToStrength(val daysSincePreviousRecord: Long, val previousDate: LocalDate) : WorkoutSmallSuccess
}

internal object WorkoutSmallSuccessSupport {
    private data class StrengthRecord(val date: LocalDate, val exercise: String, val reps: Int, val hundredthsKg: Int)

    private fun validKg(kg: Double) = kg.isFinite() && kg in 0.0..2000.0
    private fun asDate(date: String) = runCatching { LocalDate.parse(date) }.getOrNull()
    private fun validEntry(entry: WorkoutEntry) =
        entry.done && entry.exercise.isNotBlank() && entry.reps in 1..1000 && validKg(entry.kg)

    fun evaluate(
        finished: WorkoutSession,
        workouts: List<WorkoutSession>,
        sports: SportsData
    ): WorkoutSmallSuccess? {
        if (finished.started <= 0L || finished.ended < finished.started || finished !in workouts) return null
        val today = asDate(finished.date) ?: return null
        val done = finished.entries.filter(::validEntry)
        if (done.isEmpty()) return null

        val previous = buildList {
            workouts.forEach { old ->
                val date = asDate(old.date) ?: return@forEach
                if (old.id != finished.id && old.started > 0L && old.ended >= old.started &&
                    old.ended < finished.started && date <= today) {
                    old.entries.filter(::validEntry).forEach { add(StrengthRecord(date, it.exercise.trim(), it.reps, (it.kg * 100).roundToInt())) }
                }
            }
            sports.sets.forEach { old ->
                val date = asDate(old.date) ?: return@forEach
                if ((date < today || (date == today && old.time in 1L until finished.started)) &&
                    old.exercise.isNotBlank() && old.reps in 1..1000 && validKg(old.kg)) {
                    add(StrengthRecord(date, old.exercise.trim(), old.reps, (old.kg * 100).roundToInt()))
                }
            }
        }
        if (previous.isEmpty()) return null

        val higherLoad = done.filterNot { WorkoutCompletionSupport.timed(it.exercise) }.mapNotNull { entry ->
            val same = previous.filter { it.exercise.equals(entry.exercise.trim(), ignoreCase = true) && it.reps == entry.reps }
            val last = same.maxOfOrNull { it.date } ?: return@mapNotNull null
            val before = same.filter { it.date == last }.maxOf { it.hundredthsKg }
            val now = (entry.kg * 100).roundToInt()
            if (before > 0 && now > before) WorkoutSmallSuccess.HigherLoad(entry.exercise.trim(), entry.reps, before, now, last)
            else null
        }.maxByOrNull { it.currentHundredthsKg - it.previousHundredthsKg }
        if (higherLoad != null) return higherLoad

        val lastDay = previous.maxOf { it.date }
        val gap = ChronoUnit.DAYS.between(lastDay, today)
        return if (gap >= 14) WorkoutSmallSuccess.ReturnToStrength(gap, lastDay) else null
    }
}
