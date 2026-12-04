package com.example.viewmodel

internal object WorkoutSetSupport {
    fun lastKnownSet(sports: SportsData, exercise: String, session: WorkoutSession): SportSet? =
        sports.sets.asSequence()
            .filter { it.exercise.trim().equals(exercise.trim(), ignoreCase = true) }
            .filter { it.kg.isFinite() && it.kg >= 0 && it.reps > 0 }
            .filter { it.date < session.date || (it.date == session.date && it.time in 1L until session.started) }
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
