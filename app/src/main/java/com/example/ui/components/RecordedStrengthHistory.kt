package com.example.ui.components

import com.example.viewmodel.SportSet
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import java.time.Instant
import java.time.LocalDate

/** Only actually recorded completed sets. The journal created by finishWorkout mirrors
 * the workout entries with the exact end timestamp; match multiplicities, not distinct reps,
 * so two legitimately identical completed sets still count twice. */
internal object RecordedStrengthHistory {
    data class Entry(val day: LocalDate, val exercise: String, val reps: Int, val kg: Double,
        val time: Long, val sessionTitle: String?, val sessionId: String?)
    private data class Mirror(val date: LocalDate, val name: String, val reps: Int, val kg: Double, val time: Long)
    private fun valid(name: String, reps: Int, kg: Double) =
        name.isNotBlank() && reps in 1..1000 && kg.isFinite() && kg in 0.0..2000.0
    private fun day(value: String) = runCatching { LocalDate.parse(value) }.getOrNull()
    fun rows(sets: List<SportSet>, workouts: List<WorkoutSession>, today: LocalDate, now: Instant,
        from: LocalDate = LocalDate.MIN): List<Entry> {
        val cap = now.toEpochMilli()
        val rows = mutableListOf<Entry>()
        val mirrored = mutableMapOf<Mirror, Int>()
        workouts.filter { it.started > 0 && it.ended >= it.started && it.ended <= cap }
            .distinctBy { it.id }.forEach { session ->
                val date = day(session.date)?.takeIf { it in from..today } ?: return@forEach
                session.entries.filter { it.done && valid(it.exercise, it.reps, it.kg) }.forEach { set ->
                    val key = Mirror(date, set.exercise.trim(), set.reps, set.kg, session.ended)
                    mirrored[key] = (mirrored[key] ?: 0) + 1
                    rows += Entry(date, key.name, key.reps, key.kg, key.time, session.title, session.id)
                }
            }
        sets.distinctBy { it.id }.forEach { set ->
            val date = day(set.date)?.takeIf { it in from..today } ?: return@forEach
            if (!valid(set.exercise, set.reps, set.kg) || set.time > cap) return@forEach
            val key = Mirror(date, set.exercise.trim(), set.reps, set.kg, set.time)
            val count = mirrored[key] ?: 0
            if (count > 0) mirrored[key] = count - 1
            else rows += Entry(date, key.name, key.reps, key.kg, key.time, null, null)
        }
        return rows
    }
}
