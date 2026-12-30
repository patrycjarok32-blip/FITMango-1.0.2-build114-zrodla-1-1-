package com.example.viewmodel

internal object WorkoutSetSupport {
    /** A real, completed historical set; workout history wins timestamp ties with journal exports. */
    data class PreviousLoad(val date: String, val time: Long, val kg: Double, val reps: Int,
                            val workoutId: String? = null, val rir: Int? = null)

    fun previousActualLoad(sports: SportsData, workouts: List<WorkoutSession>, exercise: String,
                           active: WorkoutSession): PreviousLoad? =
        previousActualLoadBefore(sports, workouts, exercise, active.date, active.started, active.id)

    /** Preparation view can inspect the same actual history without manufacturing an active session. */
    fun previousActualLoadBefore(sports: SportsData, workouts: List<WorkoutSession>, exercise: String,
                                 date: String, before: Long, excludingId: String? = null): PreviousLoad? {
        val journal = lastKnownSetBefore(sports, exercise, date, before)?.let {
            PreviousLoad(it.date, it.time, it.kg, it.reps)
        }
        val history = workouts.asSequence()
            .filter { it.id != excludingId && it.ended > 0L && it.ended <= before && it.date <= date }
            .mapNotNull { workout ->
                val last = workout.entries.filter {
                    it.done && it.exercise.trim().equals(exercise.trim(), ignoreCase = true) &&
                        it.kg.isFinite() && it.kg in 0.0..2000.0 && it.reps in 1..1000
                }.maxByOrNull { it.number } ?: return@mapNotNull null
                PreviousLoad(workout.date, workout.ended, last.kg, last.reps, workout.id, last.rir)
            }.maxWithOrNull(compareBy<PreviousLoad> { it.date }.thenBy { it.time })
        return listOfNotNull(journal, history).maxWithOrNull(
            compareBy<PreviousLoad> { it.date }.thenBy { it.time }.thenBy { it.workoutId != null })
    }

    /** Use the active exercise and its actual number of planned sets, including added sets.
     * A matching saved routine supplies the repetition target; other routines never do. */
    fun activeGoal(sports: SportsData, active: WorkoutSession, exercise: String): PlannedExercise {
        val entries = active.entries.filter { it.exercise == exercise }
        val plan = sports.plans.filter { candidate ->
            !candidate.rest && candidate.date == active.date &&
                (if (active.plannedSessionId.isNotBlank()) candidate.sessionId == active.plannedSessionId
                    else candidate.sessionId.isBlank() && candidate.title == active.title)
        }.singleOrNull()
        val original = plan?.exercises?.filter { it.name == exercise }?.singleOrNull()
        val reps = original?.reps ?: entries.filterNot { it.done }.map { it.reps }.distinct().singleOrNull() ?: 0
        return PlannedExercise(exercise, entries.size, reps)
    }

    fun lastKnownSet(sports: SportsData, exercise: String, session: WorkoutSession): SportSet? =
        lastKnownSetBefore(sports, exercise, session.date, session.started)

    private fun lastKnownSetBefore(sports: SportsData, exercise: String, date: String, before: Long): SportSet? =
        sports.sets.asSequence()
            .filter { it.exercise.trim().equals(exercise.trim(), ignoreCase = true) }
            .filter { it.kg.isFinite() && it.kg >= 0 && it.reps > 0 }
            .filter { it.date < date || (it.date == date && it.time in 1L until before) }
            .maxWithOrNull(compareBy<SportSet> { it.date }.thenBy { it.time })

    fun restSeconds(sports: SportsData, session: WorkoutSession, exercise: String): Int {
        val plan = if (session.plannedSessionId.isNotBlank()) {
            sports.plans.firstOrNull { it.sessionId == session.plannedSessionId }
        } else {
            sports.plans.filter { it.date == session.date && it.title == session.title }.singleOrNull()
        }
        return plan?.exercises?.firstOrNull { it.name.equals(exercise, true) }
            ?.restSeconds?.coerceIn(0, 900) ?: 60
    }

    fun remainingSeconds(deadlineMillis: Long, nowMillis: Long): Int =
        ((deadlineMillis - nowMillis).coerceAtLeast(0L).plus(999L) / 1000L).toInt()
}
