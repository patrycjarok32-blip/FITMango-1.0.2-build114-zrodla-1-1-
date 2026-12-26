package com.example.viewmodel

/** Explicit edits affect only a session that is still in progress. */
enum class WorkoutSessionEdit { MOVE_EARLIER, MOVE_LATER, REMOVE_LAST_PENDING, SKIP_PENDING }

internal object WorkoutSessionAdjustments {
    private fun movable(session: WorkoutSession): List<String> =
        session.entries.map { it.exercise }.distinct().filter { exercise ->
            session.entries.none { it.exercise == exercise && it.done }
        }

    fun canApply(session: WorkoutSession, exercise: String, edit: WorkoutSessionEdit): Boolean {
        if (session.ended != 0L) return false
        val pending = session.entries.filter { it.exercise == exercise && !it.done }
        if (pending.isEmpty()) return false
        return when (edit) {
            WorkoutSessionEdit.MOVE_EARLIER -> movable(session).indexOf(exercise) > 0
            WorkoutSessionEdit.MOVE_LATER -> {
                val order = movable(session)
                val position = order.indexOf(exercise)
                position >= 0 && position < order.lastIndex
            }
            WorkoutSessionEdit.REMOVE_LAST_PENDING -> session.entries.size > 1
            WorkoutSessionEdit.SKIP_PENDING -> session.entries.size > pending.size
        }
    }

    fun apply(session: WorkoutSession, exercise: String, edit: WorkoutSessionEdit): WorkoutSession {
        require(canApply(session, exercise, edit)) { "Nie można wykonać tej zmiany w bieżącej sesji." }
        val entries = when (edit) {
            WorkoutSessionEdit.REMOVE_LAST_PENDING -> {
                val index = session.entries.withIndex()
                    .filter { it.value.exercise == exercise && !it.value.done }
                    .maxBy { it.value.number }.index
                session.entries.filterIndexed { i, _ -> i != index }
            }
            WorkoutSessionEdit.SKIP_PENDING ->
                session.entries.filterNot { it.exercise == exercise && !it.done }
            WorkoutSessionEdit.MOVE_EARLIER, WorkoutSessionEdit.MOVE_LATER -> {
                val order = movable(session)
                val direction = if (edit == WorkoutSessionEdit.MOVE_EARLIER) -1 else 1
                val other = order[order.indexOf(exercise) + direction]
                val left = session.entries.filter { it.exercise == exercise }
                val right = session.entries.filter { it.exercise == other }
                // Swap only not-started exercise groups, preserving the exact relative order of all
                // other entries, including a completed extra set appended at the end.
                var emittedLeft = false
                var emittedRight = false
                buildList {
                    session.entries.forEach { entry ->
                        when (entry.exercise) {
                            exercise -> if (!emittedLeft) { addAll(right); emittedLeft = true }
                            other -> if (!emittedRight) { addAll(left); emittedRight = true }
                            else -> add(entry)
                        }
                    }
                }
            }
        }
        check(entries.isNotEmpty() && entries.filter { it.done } == session.entries.filter { it.done })
        return session.copy(entries = entries)
    }
}
