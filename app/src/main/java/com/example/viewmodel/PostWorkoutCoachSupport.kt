package com.example.viewmodel

import java.time.LocalDate
import java.util.Locale

/** Guidance derived from the just-saved session; never edits plans or logs. */
internal object PostWorkoutCoachSupport {
    internal data class Comparison(val exercise: String, val reps: Int, val previousKg: Double,
        val currentKg: Double, val previousDate: LocalDate)
    internal data class Advice(val exercise: String, val hint: StrengthLoadProgression.Hint)
    internal data class Result(val comparisons: List<Comparison>, val advice: List<Advice>)

    private data class Record(val exercise: String, val reps: Int, val kg: Double,
                              val date: LocalDate, val time: Long)

    private fun key(name: String) = name.trim().lowercase(Locale.ROOT)
    private fun date(raw: String) = runCatching { LocalDate.parse(raw) }.getOrNull()
    private fun valid(name: String, reps: Int, kg: Double) =
        name.isNotBlank() && reps in 1..1000 && kg.isFinite() && kg in 0.0..2000.0 &&
            !WorkoutCompletionSupport.timed(name)
    private fun valid(entry: WorkoutEntry) = entry.done && valid(entry.exercise, entry.reps, entry.kg)

    fun evaluate(finished: WorkoutSession, workouts: List<WorkoutSession>, sports: SportsData): Result? {
        val day = date(finished.date) ?: return null
        if (finished.started <= 0 || finished.ended < finished.started || finished !in workouts) return null
        val done = finished.entries.filter(::valid)
        val earlier = workouts.filter { old ->
            old.id != finished.id && old.started > 0 && old.ended >= old.started &&
                old.ended < finished.started && date(old.date)?.let { it <= day } == true
        }.distinctBy { it.id }
        val previous = buildList {
            earlier.forEach { old ->
                val oldDay = date(old.date) ?: return@forEach
                old.entries.filter(::valid).filter { it.kg > 0 }.forEach { set ->
                    add(Record(key(set.exercise), set.reps, set.kg, oldDay, old.ended))
                }
            }
            sports.sets.forEach { set ->
                val oldDay = date(set.date) ?: return@forEach
                if (valid(set.exercise, set.reps, set.kg) && set.kg > 0 &&
                    (oldDay < day || (oldDay == day && set.time in 1L until finished.started))) {
                    add(Record(key(set.exercise), set.reps, set.kg, oldDay, set.time))
                }
            }
        }.groupBy { it.exercise to it.reps }
        val comparisons = done.filter { it.kg > 0 }.groupBy { key(it.exercise) to it.reps }.mapNotNull { (k, today) ->
            val before = previous[k]?.maxWithOrNull(compareBy<Record> { it.date }.thenBy { it.time }.thenBy { it.kg })
                ?: return@mapNotNull null
            val current = today.maxByOrNull { it.kg } ?: return@mapNotNull null
            // Only the latest exact repetition match is compared, not unlike rep ranges.
            Comparison(current.exercise.trim(), current.reps, before.kg, current.kg, before.date)
        }.sortedWith(compareByDescending<Comparison> { it.currentKg - it.previousKg }
            .thenByDescending { it.previousDate }).distinctBy { key(it.exercise) }

        val routine = sports.plans.filter { plan ->
            !plan.rest && plan.date == finished.date &&
                (if (finished.plannedSessionId.isNotBlank()) plan.sessionId == finished.plannedSessionId
                else plan.sessionId.isBlank() && plan.title == finished.title)
        }.singleOrNull()
        val evidence = earlier + finished
        val recovery = SportRecoveryAssessment.estimate(sports, day, evidence)
        val advice = done.groupBy { it.exercise }.map { (name, sets) ->
            val last = sets.maxByOrNull { it.number }!!
            val rir = sets.mapNotNull { it.rir }.minOrNull()
            val goal = routine?.exercises?.filter { it.name == name }?.singleOrNull()
            val entries = finished.entries.filter { it.exercise == name }
            val actual = WorkoutSetSupport.PreviousLoad(finished.date, finished.ended, last.kg, last.reps, finished.id, last.rir)
            val priorForExercise = earlier.filter { old ->
                old.entries.any { key(it.exercise) == key(name) }
            }
            val latestTime = priorForExercise.maxOfOrNull { it.ended }
            val ambiguousLatest = latestTime != null && priorForExercise.count { it.ended == latestTime } > 1
            val raw = StrengthLoadProgression.evaluate(name, goal?.sets?.takeIf { it == entries.size } ?: 0,
                goal?.reps ?: 0, evidence, day, before = finished.ended, latestActual = actual, currentRir = rir)
            val guarded = when {
                rir != null && rir in 0..1 -> raw // keep the conservative reserve warning
                ambiguousLatest -> raw.copy(ceilingKg = null, action = "Sprawdź wcześniejsze zapisy",
                    reason = "Dwa wcześniejsze zapisy kończą się w tym samym momencie. Nie zakładam, który jest porównywalny.",
                    quickAdvice = "Nie zwiększaj obciążenia — wcześniejsze zapisy wymagają porównania.")
                goal == null -> raw.copy(quickAdvice = "Zachowaj komfortowy ciężar — brak stałego celu serii i powtórzeń.")
                else -> raw
            }
            val hint = AvailableStrengthLoads.adjustHint(StrengthLoadProgression.withRecovery(guarded, recovery),
                AvailableStrengthLoads.forExercise(sports, name))
            Advice(name, hint)
        }.sortedByDescending { next ->
            when {
                next.hint.currentRir?.let { it in 0..1 } == true -> 4
                next.hint.ceilingKg != null -> 3
                next.hint.quickAdvice.contains("+1 powt.") -> 2
                else -> 1
            }
        }
        return Result(comparisons, advice)
    }
}
