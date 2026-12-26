package com.example.viewmodel

import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/** Read-only facts from a saved local strength workout. Imported watch sessions never
 * contribute sets, repetitions or load. Journal rows are only comparison evidence. */
internal data class WorkoutCompletionSummary(
    val activeMillis: Long,
    val completedSets: Int,
    val totalSets: Int,
    val repetitions: Int,
    val timedSets: Int,
    val recordedVolumeKg: Double?,
    val setsWithoutExternalLoad: Int,
    val comparableExercises: Int,
    val recordExercises: Int
)

internal object WorkoutCompletionSupport {
    private fun day(raw: String) = runCatching { LocalDate.parse(raw) }.getOrNull()
    private fun exercise(raw: String) = raw.trim().lowercase(Locale.ROOT)
    private fun valid(name: String, reps: Int, kg: Double) =
        name.isNotBlank() && reps in 1..1000 && kg.isFinite() && kg in 0.0..2000.0
    // The imported routine marks timed planks explicitly. Do not count stated seconds as reps
    // (or kg × seconds as training volume). No duration is inferred from an ambiguous name.
    private val timeMarker = Regex("""\b(?:sekund\w*|seconds?)\b|\b\d+\s*s\b""", RegexOption.IGNORE_CASE)
    internal fun timed(name: String) = timeMarker.containsMatchIn(name)
    internal fun volume(entries: List<WorkoutEntry>): Double? = entries.filter {
        it.done && valid(it.exercise, it.reps, it.kg) && !timed(it.exercise) && it.kg > 0.0
    }.takeIf { it.isNotEmpty() }?.sumOf { it.kg * it.reps }
    private fun positiveLoad(value: Double) = (value * 100).roundToInt().takeIf { it > 0 }
    private data class Key(val name: String, val repetitions: Int)

    fun evaluate(finished: WorkoutSession, workouts: List<WorkoutSession>, sports: SportsData): WorkoutCompletionSummary? {
        if (finished.started <= 0L || finished.ended <= 0L || finished.ended < finished.started || finished !in workouts) return null
        val date = day(finished.date) ?: return null
        val completed = finished.entries.filter { it.done && valid(it.exercise, it.reps, it.kg) }
        val repEntries = completed.filterNot { timed(it.exercise) }
        val previousBest = mutableMapOf<Key, Int>()
        fun evidence(name: String, reps: Int, kg: Double) {
            if (!valid(name, reps, kg) || timed(name)) return
            val weight = positiveLoad(kg) ?: return
            val key = Key(exercise(name), reps)
            previousBest[key] = maxOf(previousBest[key] ?: 0, weight)
        }
        workouts.filter { old ->
            old.id != finished.id && old.started > 0 && old.ended >= old.started &&
                old.ended < finished.started && day(old.date)?.let { it <= date } == true
        }.distinctBy { it.id }.forEach { old ->
            old.entries.filter { it.done }.forEach { evidence(it.exercise, it.reps, it.kg) }
        }
        sports.sets.forEach { old ->
            val oldDay = day(old.date) ?: return@forEach
            if (oldDay < date || (oldDay == date && old.time in 1L until finished.started))
                evidence(old.exercise, old.reps, old.kg)
        }
        // The same stored set may occur in both local history and the journal.
        // A maximum keyed by exact exercise + repetitions is immune to that duplication.
        val comparisons = repEntries.filter { positiveLoad(it.kg) != null &&
            Key(exercise(it.exercise), it.reps) in previousBest }
        val records = comparisons.filter { entry ->
            positiveLoad(entry.kg)!! > previousBest.getValue(Key(exercise(entry.exercise), entry.reps))
        }
        return WorkoutCompletionSummary(
            activeMillis = WorkoutSessionStore.activeDurationMillis(finished),
            completedSets = completed.size,
            totalSets = finished.entries.size,
            repetitions = repEntries.sumOf { it.reps },
            timedSets = completed.size - repEntries.size,
            recordedVolumeKg = volume(completed),
            setsWithoutExternalLoad = completed.count { it.kg == 0.0 },
            comparableExercises = comparisons.map { exercise(it.exercise) }.distinct().size,
            recordExercises = records.map { exercise(it.exercise) }.distinct().size
        )
    }
}
